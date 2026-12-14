package com.resilia.app

import android.app.Application
import com.resilia.app.data.auth.AndroidSessionStore
import com.resilia.app.data.auth.AuthClient
import com.resilia.app.data.auth.SessionRepository
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitCancellation
import com.resilia.app.data.local.ResiliaDatabase
import com.resilia.app.data.local.ReportPhotos
import com.resilia.app.data.local.CampusLocationCatalog
import com.resilia.app.data.network.NetworkMonitor
import com.resilia.app.data.repository.MessageRepository
import com.resilia.app.p2p.transport.GoogleNearbyTransportManager
import com.resilia.app.p2p.transport.PeerIdentity
import com.resilia.app.core.p2p.domain.*
import com.resilia.app.data.p2p.RoomMessageStore
import com.resilia.app.data.p2p.ResourcePolicy
import com.resilia.app.data.p2p.StoredTrustUpdater
import com.resilia.app.data.preferences.OfflinePreferencesRepository
import com.resilia.app.data.preferences.MobileSettingsStore
import com.resilia.app.data.preferences.ReportLocation
import com.resilia.app.data.preferences.EmergencyNotifications
import com.resilia.app.data.sync.*
import com.resilia.app.domain.creation.CreateLocalMessageUseCase
import com.resilia.app.ui.sos.SosPosition
import com.resilia.app.domain.trust.*
import com.resilia.app.p2p.*
import java.io.File
import java.time.Clock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update

class ResiliaApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val sessions by lazy {
        val client = AuthClient(BuildConfig.AUTH_BASE_URL)
        SessionRepository(AndroidSessionStore(this), client::login, client::logout,
            client::profile, client::saveProfile)
    }
    val database by lazy { ResiliaDatabase.getInstance(this) }
    val messages by lazy { MessageRepository(database.messageDao()) }
    val transport by lazy { GoogleNearbyTransportManager(this, peerIdentity = peerIdentity) }
    val network by lazy { NetworkMonitor(this) }
    val preferences by lazy { OfflinePreferencesRepository(this) }
    val mobileSettings by lazy { MobileSettingsStore(this) }
    private val reportLocation by lazy { ReportLocation(this, mobileSettings) }
    private val campusCatalog by lazy {
        assets.open("resilia-catalogo-unmsm-2km.geojson").bufferedReader().use {
            CampusLocationCatalog(it.readText())
        }
    }
    @Volatile private var lastSosPosition: SosPosition? = null
    val reportPhotos by lazy { ReportPhotos(this) }
    val senderId by lazy { InstallationIdentity.read(this) }
    private val trustedKeys by lazy { FileTrustedKeyStore(File(noBackupFilesDir, "trusted-keys.json")) }
    private val peerIdentity by lazy { PeerIdentity(File(noBackupFilesDir, "nearby-certificate.json"), trustedKeys) }
    private val _meshIdentity by lazy { MutableStateFlow(peerIdentity.current?.let { it.peer_id to it.issued_at } ?: (senderId to 0L)) }
    val meshIdentity by lazy { _meshIdentity.asStateFlow() }
    val trust by lazy { MobileTrustVerifier(trustedKeys) }
    private val _trustReady = MutableStateFlow(false)
    val trustReady = _trustReady.asStateFlow()
    val trustRefresh by lazy { applicationScope.async {
        StoredTrustUpdater(database, messages, trust).refresh()
        _trustReady.value = true
    } }
    val creation by lazy {
        CreateLocalMessageUseCase(messages, { sessions.current.value?.user?.id.orEmpty() },
            locationProvider = { reportLocation.read() })
    }

    /**
     * Obtiene la ubicación que se puede adjuntar al SOS.
     *
     * @param waitMillis Tiempo máximo de espera para una lectura, en milisegundos.
     * @param refresh Indica si se debe buscar una lectura más reciente.
     * @return Las coordenadas y una referencia del campus si se puede calcular, o `null` si no hay
     *     una lectura válida.
     */
    suspend fun findSosPosition(waitMillis: Long, refresh: Boolean): SosPosition? {
        val fix = reportLocation.read(waitMillis, refresh) ?: return null
        lastSosPosition?.takeIf { it.coordinates == fix }?.let { return it }
        val reference = withContext(Dispatchers.IO) { runCatching { campusCatalog.findReference(fix) }.getOrNull() }
        return SosPosition(fix, reference).also { lastSosPosition = it }
    }
    private val nodeApi by lazy { NodeSyncApi(BuildConfig.AUTH_BASE_URL) }
    internal val laptop by lazy { LaptopBluetooth(this, nodeApi, sessions) }
    internal val photoSync by lazy {
        ReportPhotoSync(reportPhotos, database, nodeApi, BuildConfig.AUTH_BASE_URL.trimEnd('/')) { sessions.current.value }
    }
    val communityAlerts by lazy { CommunityAlertSync(database, nodeApi, BuildConfig.AUTH_BASE_URL.trimEnd('/')) }
    val synchronizer by lazy {
        HttpSynchronizer(database, messages, sessions, nodeApi, trust,
            preferences, senderId, BuildConfig.AUTH_BASE_URL.trimEnd('/'),
            deliver = laptop::upload,
            scheduleUploadRetry = scheduler::retryUploadAt, requestPhotos = { owner, enabled ->
                photoSync.advertise(owner, enabled)
                if (enabled) scheduler.requestPhotos()
            }, renewNearby = { session ->
                if (peerIdentity.renew) {
                    try {
                        val enrollment = withContext(Dispatchers.IO) { peerIdentity.enrollment() }
                        val certificate = nodeApi.enrollNearby(session.access_token, enrollment)
                        if (sessions.current.value?.access_token == session.access_token) {
                            withContext(Dispatchers.IO) { peerIdentity.install(certificate) }
                            _meshIdentity.value = certificate.peer_id to certificate.issued_at
                        }
                    } catch (_: IOException) {
                        // El certificado local se conserva para el siguiente encuentro.
                    } catch (_: java.security.GeneralSecurityException) {
                        // Un fallo del almacén de claves no interrumpe la subida HTTP.
                    }
                }
            }, installTrust = { keys ->
                withContext(Dispatchers.IO) { trustedKeys.install(keys) }
                StoredTrustUpdater(database, messages, trust).refresh()
            })
    }
    val scheduler by lazy { SyncScheduler(this) }
    private val storedMessageChanges by lazy {
        database.integrationDao().observeMessageRevision().distinctUntilChanged()
            .shareIn(applicationScope, SharingStarted.WhileSubscribed(), replay = 1)
    }
    val mesh by lazy {
        val store = RoomMessageStore(database, messages, mayRelay = ResourcePolicy(preferences)::mayRelay)
        val clock = Clock.systemUTC()
        MeshCoordinator(transport, { id ->
            P2pEngine(id, store, NearbyEngineTransport(transport), InventoryPlanner(), MessagePrioritizer(),
                PropagationPolicy(clock), ReceiveMessageUseCase(store, ContentHasher(), PacketValidator(clock)) {
                    trust.verificationFor(it)
                }, announceReceiptsOnReceive = false)
        }, applicationScope, storedMessageChanges)
    }

    private val communityObservers = MutableStateFlow(0)

    /**
     * Mantiene activa la consulta de alertas mientras una pantalla o el servicio P2P la necesiten.
     * Al cancelar la llamada, deja de contar a ese solicitante.
     */
    suspend fun watchCommunityAlerts() {
        communityObservers.update { it + 1 }
        try { awaitCancellation() }
        finally { communityObservers.update { it - 1 } }
    }

    private suspend fun pollCommunityAlerts() {
        combine(sessions.current, network.activeNetwork, communityObservers.map { it > 0 }.distinctUntilChanged()) {
            session, active, watching -> if (watching) session to active else null to null
        }
            .distinctUntilChanged { first, second ->
                first.first?.access_token == second.first?.access_token && first.second == second.second
            }.collectLatest { (session, active) ->
                if (session != null && active != null) communityAlerts.watch(session)
            }
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { pollCommunityAlerts() }
        applicationScope.launch { runCatching { trustRefresh.await() } }
        applicationScope.launch {
            retryRevocations()
            network.isOnline.collect { online -> if (online) retryRevocations() }
        }
        applicationScope.launch {
            try { sessions.restore() } catch (_: IOException) { return@launch }
            sessions.current.map { it?.user?.id }.distinctUntilChanged().collect { owner ->
                if (owner == null) {
                    scheduler.stop()
                    MeshService.stop(this@ResiliaApplication)
                } else scheduler.start()
            }
        }
        applicationScope.launch {
            sessions.current.distinctUntilChanged { first, second -> first?.access_token == second?.access_token }
                .collectLatest { session ->
                    if (session == null) return@collectLatest
                    storedMessageChanges.conflate().collect {
                        scheduler.requestUpload()
                        if (synchronizer.uploadPending(session).isFailure) scheduler.retry()
                    }
                }
        }
        applicationScope.launch {
            network.changes.collect {
                if (sessions.current.value != null) {
                    scheduler.request(force = true)
                    retryRevocations()
                }
            }
        }
        applicationScope.launch {
            val notifier = EmergencyNotifications(this@ResiliaApplication, mobileSettings)
            sessions.current.map { it?.user?.id }.distinctUntilChanged().collectLatest { owner ->
                if (owner == null) return@collectLatest
                notifier.observe(owner, communityAlerts.observeEmergencyNotices(owner))
            }
        }
    }

    private suspend fun retryRevocations() {
        try {
            sessions.flushPendingRevocations()
        } catch (_: IOException) {
            // Un fallo de almacenamiento o red no impide restaurar la sesión local.
        }
    }
}
