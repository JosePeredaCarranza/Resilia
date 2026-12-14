package com.resilia.app.data.sync

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.resilia.app.BuildConfig
import com.resilia.app.data.auth.LoginResponse
import com.resilia.app.data.auth.SessionRepository
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.retryWhen

/** Descubre receptores institucionales sin pedir al usuario que vincule un equipo. */
@SuppressLint("MissingPermission")
internal class LaptopBluetooth(
    private val context: Context,
    private val api: NodeSyncApi,
    private val sessions: SessionRepository,
) {
    private val nodes by lazy { NearbyNode.parse(BuildConfig.NEARBY_NODES) }
    private val settings = context.getSharedPreferences("resilia_bluetooth", Context.MODE_PRIVATE)
    val configured get() = BuildConfig.NEARBY_NODES.isNotEmpty()
    fun enabled(owner: String) = configured && settings.getBoolean("auto:$owner", true)
    fun enable(owner: String, enabled: Boolean) {
        settings.edit { putBoolean("auto:$owner", enabled); remove(owner) }
    }
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    @Volatile private var nearby: NearbyNode? = null

    private fun allowed(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun canConnect() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        allowed(Manifest.permission.BLUETOOTH_CONNECT)

    /** Un anuncio adelanta los reintentos. La conexión también funciona si Windows no anuncia BLE. */
    fun encounters() = callbackFlow<Unit> {
        if (nodes.isEmpty()) {
            close()
            return@callbackFlow
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (!allowed(Manifest.permission.BLUETOOTH_CONNECT) || !allowed(Manifest.permission.BLUETOOTH_SCAN))) {
            throw IOException("Faltan permisos Bluetooth")
        }
        val scanner = adapter?.bluetoothLeScanner ?: throw IOException("Bluetooth apagado")
        val directory = nodes.associateBy { ParcelUuid(it.service) }
        val filters = directory.keys.map { ScanFilter.Builder().setServiceUuid(it).build() }
        val callback = object : ScanCallback() {
            private val lastRetry = mutableMapOf<NearbyNode, Long>()
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val services = result.scanRecord?.serviceUuids ?: return
                val node = services.firstNotNullOfOrNull(directory::get) ?: return
                val now = SystemClock.elapsedRealtime()
                if (now - (lastRetry[node] ?: -30_000L) >= 30_000L) {
                    nearby = node
                    lastRetry[node] = now
                    trySend(Unit)
                }
            }
            override fun onScanFailed(errorCode: Int) { close(IOException("Búsqueda BLE interrumpida")) }
        }
        val radioChanges = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED &&
                    intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_OFF) {
                    close(IOException("Bluetooth apagado"))
                }
            }
        }
        ContextCompat.registerReceiver(context, radioChanges, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED)
        try {
            scanner.startScan(filters, ScanSettings.Builder().build(), callback)
            awaitClose()
        } finally {
            context.unregisterReceiver(radioChanges)
            runCatching { scanner.stopScan(callback) }
        }
    }.conflate().retryWhen { cause, _ ->
        if (cause is CancellationException) return@retryWhen false
        delay(15_000)
        true
    }

    suspend fun upload(session: LoginResponse, batch: UploadBatch): UploadResponse {
        checkSession(session)
        if (!enabled(session.user.id)) return api.upload(session.access_token, batch)
        val network = context.getSystemService(ConnectivityManager::class.java)
        val online = network.getNetworkCapabilities(network.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        return deliverBatch(online, http = {
            currentCoroutineContext().ensureActive()
            checkSession(session)
            api.upload(session.access_token, batch)
        }, bluetooth = {
            if (!canConnect() || runCatching { adapter?.isEnabled }.getOrNull() != true || nodes.isEmpty()) {
                throw IOException("Sin receptor Bluetooth disponible")
            }
            val preferred = nearby
            val ordered = nodes.sortedByDescending { it == preferred }
            withTimeoutOrNull(10_000L) {
                for (node in ordered) {
                    checkSession(session)
                    try {
                        val answer = withTimeoutOrNull(if (nodes.size == 1) 9_000L else 4_500L) {
                            exchange(node, session, batch)
                        } ?: continue
                        val result = api.validateUpload(batch, answer)
                        checkSession(session)
                        return@withTimeoutOrNull result
                    } catch (_: IOException) {
                        // Si este Nodo no puede confirmar, queda disponible la siguiente ruta.
                    }
                }
                null
            } ?: throw IOException("Ningún Nodo cercano confirmó el envío")
        })
    }

    private fun checkSession(session: LoginResponse) {
        if (sessions.current.value?.access_token != session.access_token) throw IOException("La sesión cambió")
    }

    private suspend fun exchange(node: NearbyNode, session: LoginResponse, batch: UploadBatch): String =
        suspendCancellableCoroutine { continuation ->
            Dispatchers.IO.dispatch(continuation.context) {
                try {
                    if (!continuation.isActive) return@dispatch
                    val target = adapter?.getRemoteDevice(node.address) ?: throw IOException("Sin Bluetooth")
                    // No se usa la vinculación del sistema. TLS autentica al Nodo antes de enviar datos.
                    target.createInsecureRfcommSocketToServiceRecord(node.service).use { socket ->
                        continuation.invokeOnCancellation { runCatching { socket.close() } }
                        socket.connect()
                        val channel = NodeTls(node, socket.inputStream, socket.outputStream)
                        channel.connect()
                        continuation.context.ensureActive()
                        checkSession(session)
                        if (!enabled(session.user.id)) throw IOException("Envío directo desactivado")
                        val reply = LaptopProtocol.exchange(session.access_token, batch, channel.input, channel.output)
                        if (continuation.isActive) continuation.resume(reply)
                    }
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(IOException("Sin enlace con el Nodo", error))
                }
            }
        }
}
