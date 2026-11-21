package com.resilia.app.domain.trust

import com.google.crypto.tink.BinaryKeysetReader
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeyVerify
import com.google.crypto.tink.proto.Ed25519PublicKey
import com.google.crypto.tink.proto.KeyData
import com.google.crypto.tink.proto.KeyStatusType
import com.google.crypto.tink.proto.Keyset
import com.google.crypto.tink.proto.OutputPrefixType
import com.google.crypto.tink.signature.SignatureConfig
import com.google.crypto.tink.shaded.protobuf.ByteString
import java.security.PublicKey

/** La implementación JCA de Android solo ofrece Ed25519 desde API 33. */
object Ed25519Verification {
    private val x509Prefix = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00)
    private val registered by lazy { SignatureConfig.register(); true }

    fun publicKey(raw: ByteArray): PublicKey {
        require(raw.size == 32)
        val encoded = x509Prefix + raw
        return object : PublicKey {
            override fun getAlgorithm() = "Ed25519"
            override fun getFormat() = "X.509"
            override fun getEncoded(): ByteArray = encoded.clone()
        }
    }

    @Suppress("DEPRECATION")
    fun verify(key: PublicKey, signature: ByteArray, content: ByteArray): Boolean = runCatching {
        check(registered)
        val encoded = key.encoded
        require(encoded.size == 44 && encoded.copyOfRange(0, 12).contentEquals(x509Prefix))
        val public = Ed25519PublicKey.newBuilder().setVersion(0)
            .setKeyValue(ByteString.copyFrom(encoded.copyOfRange(12, 44))).build()
        val data = KeyData.newBuilder().setTypeUrl("type.googleapis.com/google.crypto.tink.Ed25519PublicKey")
            .setKeyMaterialType(KeyData.KeyMaterialType.ASYMMETRIC_PUBLIC).setValue(public.toByteString()).build()
        val keyset = Keyset.newBuilder().setPrimaryKeyId(1).addKey(Keyset.Key.newBuilder()
            .setKeyId(1).setStatus(KeyStatusType.ENABLED).setOutputPrefixType(OutputPrefixType.RAW).setKeyData(data)).build()
        KeysetHandle.readNoSecret(BinaryKeysetReader.withBytes(keyset.toByteArray()))
            .getPrimitive(PublicKeyVerify::class.java).verify(signature, content)
        true
    }.getOrDefault(false)
}
