package com.resilia.app.data.sync

import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngineResult.HandshakeStatus
import javax.net.ssl.SSLEngineResult.Status
import javax.net.ssl.TrustManagerFactory

/** Solo se aceptan certificados distribuidos por la universidad junto con la aplicación. */
internal class NearbyNode(val address: String, val certificate: X509Certificate) {
    val service: UUID = MessageDigest.getInstance("SHA-256").digest(certificate.encoded).let {
        // Mismo UUID que windows/identidad.py. El anuncio solo sirve para descubrir el servicio.
        it[6] = ((it[6].toInt() and 15) or 64).toByte()
        it[8] = ((it[8].toInt() and 63) or 128).toByte()
        ByteBuffer.wrap(it).let { bytes -> UUID(bytes.long, bytes.long) }
    }

    val tls by lazy {
        val store = KeyStore.getInstance(KeyStore.getDefaultType())
        store.load(null, null)
        store.setCertificateEntry("nodo", certificate)
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        trust.init(store)
        SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
    }

    companion object {
        fun parse(directory: String): List<NearbyNode> = directory.split(';').filter(String::isNotBlank).map {
            val (address, encoded) = it.split(' ')
            val bytes = Base64.getDecoder().decode(encoded)
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream())
            NearbyNode(address, cert as X509Certificate)
        }
    }
}

/** TLS 1.3 sobre los flujos de RFCOMM. BluetoothSocket no es un socket TCP. */
internal class NodeTls(
    private val node: NearbyNode,
    source: InputStream,
    private val sink: OutputStream,
) {
    private val engine = node.tls.createSSLEngine().apply {
        useClientMode = true
        enabledProtocols = arrayOf("TLSv1.3")
    }
    private val wire = DataInputStream(source)
    private val network = ByteBuffer.allocate(engine.session.packetBufferSize)
    private val plain = ByteBuffer.allocate(engine.session.applicationBufferSize).apply { limit(0) }
    private val empty = ByteBuffer.allocate(0)

    /** Antes de escribir el permiso o el SOS se verifica el certificado de este Nodo concreto. */
    fun connect() {
        engine.beginHandshake()
        handshake()
        val peer = engine.session.peerCertificates.firstOrNull()
        if (peer != node.certificate) throw IOException("Certificado inesperado del Nodo")
        node.certificate.checkValidity()
    }

    private fun handshake() {
        while (true) {
            when (engine.handshakeStatus) {
                HandshakeStatus.NEED_TASK -> engine.delegatedTask.run()
                HandshakeStatus.NEED_WRAP -> send(empty)
                HandshakeStatus.NEED_UNWRAP -> receive()
                HandshakeStatus.FINISHED, HandshakeStatus.NOT_HANDSHAKING -> return
                else -> throw IOException("Estado TLS inesperado")
            }
        }
    }

    private fun send(bytes: ByteBuffer) {
        network.clear()
        val result = engine.wrap(bytes, network)
        if (result.status != Status.OK || result.bytesProduced() == 0) throw IOException("Error de envío TLS")
        sink.write(network.array(), 0, network.position())
        sink.flush()
    }

    private fun receive() {
        // Lee un registro TLS completo, incluso si Bluetooth lo dividió en varios paquetes.
        val bytes = network.array()
        wire.readFully(bytes, 0, 5)
        val size = (bytes[3].toInt() and 255) * 256 + (bytes[4].toInt() and 255)
        if (size !in 1..(bytes.size - 5)) throw IOException("Longitud TLS inválida")
        wire.readFully(bytes, 5, size)
        network.clear().limit(size + 5)
        plain.compact()
        val result = engine.unwrap(network, plain)
        plain.flip()
        if (result.status != Status.OK || network.hasRemaining()) throw IOException("Registro TLS inválido")
    }

    val output = object : OutputStream() {
        override fun write(value: Int) = write(byteArrayOf(value.toByte()))
        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            val pending = ByteBuffer.wrap(bytes, offset, length)
            while (pending.hasRemaining()) {
                handshake()
                send(pending)
            }
        }
    }

    val input = object : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            read(one, 0, 1)
            return one[0].toInt() and 255
        }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            while (!plain.hasRemaining()) {
                handshake()
                if (!plain.hasRemaining()) receive()
            }
            val count = minOf(plain.remaining(), length)
            plain.get(bytes, offset, count)
            return count
        }
    }
}
