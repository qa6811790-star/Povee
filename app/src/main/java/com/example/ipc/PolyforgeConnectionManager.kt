package com.example.ipc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import com.example.core.ConnectionState
import com.example.core.IpcConstants
import com.example.data.DiagnosticEventEntity
import com.example.data.TelemetryRepository
import com.polyforge.ipc.ConnectionIdentity
import com.polyforge.ipc.DiagnosticReport
import com.polyforge.ipc.IPolyforgeCallback
import com.polyforge.ipc.OptimizationDirective
import com.polyforge.ipc.PolyforgeTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PeerLinkStatus(
    val state: ConnectionState = ConnectionState.DISCONNECTED,
    val statusDetail: String = "POLYFORGE 3D not connected",
    val peerInstalled: Boolean = false,
    val peerIdentity: ConnectionIdentity? = null,
    val verifiedSignature: Boolean = false,
    val verificationMessage: String = "Awaiting peer handshake",
    val lastHeartbeatMs: Long? = null,
    val reconnectAttempts: Int = 0,
    val sessionActiveSinceMs: Long? = null
)

/**
 * Coordinates the real two-way Binder/AIDL session state machine between
 * Power Engine and the separate POLYFORGE 3D APK.
 */
class PolyforgeConnectionManager(
    private val context: Context,
    private val securityManager: IpcSecurityManager,
    private val telemetryRepository: TelemetryRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _linkStatus = MutableStateFlow(PeerLinkStatus())
    val linkStatus: StateFlow<PeerLinkStatus> = _linkStatus.asStateFlow()

    private val _latestWorkload = MutableStateFlow<PolyforgeTelemetry?>(null)
    val latestWorkload: StateFlow<PolyforgeTelemetry?> = _latestWorkload.asStateFlow()

    @Volatile
    private var activeSessionToken: String? = null

    @Volatile
    private var activeCallback: IPolyforgeCallback? = null

    @Volatile
    private var trustedPeerPackage: String = IpcConstants.DEFAULT_PEER_PACKAGE

    @Volatile
    private var pinnedPeerSha256: String = ""

    @Volatile
    private var currentDirectiveProvider: () -> OptimizationDirective = {
        OptimizationDirective(
            profileId = "BALANCED",
            displayName = "BALANCED MODE",
            targetFrameTimeMs = 16.6f,
            lodBiasLevel = 1,
            maxTextureDimension = 2048,
            maxConcurrentMeshWorkers = 2,
            trimAssetCacheRequested = false,
            throttleBackgroundTasks = true,
            thermalReductionActive = false,
            telemetryIntervalMs = 2500L,
            issuedAtMs = System.currentTimeMillis(),
            reason = "Default startup policy"
        )
    }

    private var outboundBound = false
    private var reconnectJob: Job? = null
    private var currentDeathRecipient: IBinder.DeathRecipient? = null
    private var registeredBinder: IBinder? = null

    private val outboundConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val pkg = name?.packageName ?: trustedPeerPackage
            val verification = securityManager.verifyPackageSignature(pkg, pinnedPeerSha256)
            if (!verification.isVerified) {
                logIpcEvent("CRITICAL", "Peer Signature Verification Failed", verification.reason)
                _linkStatus.value = _linkStatus.value.copy(
                    state = ConnectionState.CONNECTION_ERROR,
                    peerInstalled = true,
                    verifiedSignature = false,
                    verificationMessage = verification.reason,
                    statusDetail = "Rejected unverified peer service: $pkg"
                )
                safeUnbindOutbound()
                return
            }
            // Outbound discovery succeeded and service is bound; await mutual register callback on PowerEngineService
            _linkStatus.value = _linkStatus.value.copy(
                state = if (activeSessionToken != null) ConnectionState.CONNECTED else ConnectionState.CONNECTING,
                peerInstalled = true,
                verifiedSignature = true,
                verificationMessage = verification.reason,
                statusDetail = if (activeSessionToken != null) {
                    "Authenticated two-way link active with $pkg"
                } else {
                    "Bound to $pkg — awaiting mutual AIDL registration"
                }
            )
            logIpcEvent("INFO", "Bound to POLYFORGE Service", "Verified package $pkg (${verification.reason})")
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            handlePeerLost("Peer service disconnected unexpectedly", shouldReconnect = true)
        }

        override fun onBindingDied(name: ComponentName?) {
            handlePeerLost("Peer binding died", shouldReconnect = true)
        }

        override fun onNullBinding(name: ComponentName?) {
            _linkStatus.value = _linkStatus.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "Peer service returned null Binder"
            )
            logIpcEvent("ERROR", "Null Binder Returned", "Target service returned null onBind()")
        }
    }

    fun setDirectiveProvider(provider: () -> OptimizationDirective) {
        currentDirectiveProvider = provider
    }

    fun updateTrustPolicy(peerPackage: String, pinnedSha256: String) {
        trustedPeerPackage = peerPackage.trim().ifBlank { IpcConstants.DEFAULT_PEER_PACKAGE }
        pinnedPeerSha256 = pinnedSha256.trim()
        discoverPeer()
    }

    fun getTrustedPeerPackage(): String = trustedPeerPackage
    fun getPinnedPeerSha256(): String = pinnedPeerSha256

    fun discoverPeer(): Boolean {
        val intent = Intent(IpcConstants.ACTION_TELEMETRY_SERVICE).setPackage(trustedPeerPackage)
        val pm = context.packageManager
        val installed = isPackageInstalled(trustedPeerPackage)
        val services = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }
        val verification = if (installed) {
            securityManager.verifyPackageSignature(trustedPeerPackage, pinnedPeerSha256)
        } else {
            PeerVerificationResult(
                false,
                trustedPeerPackage,
                null,
                "Separate APK '$trustedPeerPackage' is not installed on this device."
            )
        }

        val current = _linkStatus.value
        val nextState = if (activeSessionToken != null) ConnectionState.CONNECTED else {
            if (current.state == ConnectionState.CONNECTING || current.state == ConnectionState.RECONNECTING) {
                current.state
            } else {
                ConnectionState.DISCONNECTED
            }
        }
        val detail = when {
            activeSessionToken != null -> "Authenticated two-way link active"
            !installed -> "Separate APK '$trustedPeerPackage' not installed"
            services.isEmpty() -> "Installed, but telemetry service action not exposed"
            !verification.isVerified -> verification.reason
            else -> "Peer discovered and verified. Ready to connect."
        }
        _linkStatus.value = current.copy(
            state = nextState,
            peerInstalled = installed,
            verifiedSignature = verification.isVerified,
            verificationMessage = verification.reason,
            statusDetail = detail
        )
        return installed && services.isNotEmpty()
    }

    fun connect() {
        reconnectJob?.cancel()
        val installed = isPackageInstalled(trustedPeerPackage)
        if (!installed) {
            _linkStatus.value = _linkStatus.value.copy(
                state = ConnectionState.DISCONNECTED,
                peerInstalled = false,
                verifiedSignature = false,
                statusDetail = "POLYFORGE 3D APK ($trustedPeerPackage) is not installed on this device."
            )
            logIpcEvent(
                "WARN",
                "Peer APK Not Found",
                "Could not bind to $trustedPeerPackage because it is not installed."
            )
            return
        }

        val verification = securityManager.verifyPackageSignature(trustedPeerPackage, pinnedPeerSha256)
        if (!verification.isVerified) {
            _linkStatus.value = _linkStatus.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                peerInstalled = true,
                verifiedSignature = false,
                verificationMessage = verification.reason,
                statusDetail = verification.reason
            )
            logIpcEvent("CRITICAL", "Outbound Trust Check Failed", verification.reason)
            return
        }

        _linkStatus.value = _linkStatus.value.copy(
            state = ConnectionState.CONNECTING,
            peerInstalled = true,
            verifiedSignature = true,
            verificationMessage = verification.reason,
            statusDetail = "Binding to $trustedPeerPackage..."
        )

        val intent = Intent(IpcConstants.ACTION_TELEMETRY_SERVICE).setPackage(trustedPeerPackage)
        try {
            val bound = context.bindService(intent, outboundConnection, Context.BIND_AUTO_CREATE)
            outboundBound = bound
            if (!bound) {
                _linkStatus.value = _linkStatus.value.copy(
                    state = ConnectionState.CONNECTION_ERROR,
                    statusDetail = "bindService() returned false for $trustedPeerPackage"
                )
                logIpcEvent("ERROR", "Service Bind Refused", "Android bindService returned false for $trustedPeerPackage")
            }
        } catch (se: SecurityException) {
            _linkStatus.value = _linkStatus.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "SecurityException binding to peer: ${se.message}"
            )
            logIpcEvent("CRITICAL", "Service Bind SecurityException", se.message.orEmpty())
        }
    }

    fun disconnect(userInitiated: Boolean = true) {
        reconnectJob?.cancel()
        val cb = activeCallback
        if (cb != null) {
            try {
                cb.onConnectionStateChanged(
                    ConnectionState.DISCONNECTED.label,
                    if (userInitiated) "Disconnected by Power Engine user" else "Engine closing"
                )
            } catch (_: RemoteException) {
            }
        }
        unlinkDeathRecipient()
        activeSessionToken = null
        activeCallback = null
        _latestWorkload.value = null
        safeUnbindOutbound()
        _linkStatus.value = _linkStatus.value.copy(
            state = ConnectionState.DISCONNECTED,
            peerIdentity = null,
            lastHeartbeatMs = null,
            sessionActiveSinceMs = null,
            reconnectAttempts = 0,
            statusDetail = if (userInitiated) "Disconnected by user" else "Disconnected"
        )
        if (userInitiated) {
            logIpcEvent("INFO", "IPC Disconnected", "Power Engine closed active Binder session")
        }
    }

    fun reconnect() {
        disconnect(userInitiated = false)
        _linkStatus.value = _linkStatus.value.copy(
            state = ConnectionState.RECONNECTING,
            statusDetail = "Reconnecting to $trustedPeerPackage..."
        )
        connect()
    }

    /**
     * Called by PowerEngineService after UID/package/SHA-256 verification succeeds.
     */
    fun registerIncomingSession(
        clientIdentity: ConnectionIdentity,
        callback: IPolyforgeCallback,
        verification: PeerVerificationResult
    ): String {
        unlinkDeathRecipient()
        val token = securityManager.generateSessionToken()
        activeSessionToken = token
        activeCallback = callback
        val binder = callback.asBinder()
        registeredBinder = binder
        val deathRecipient = IBinder.DeathRecipient {
            handlePeerLost("POLYFORGE 3D Binder died", shouldReconnect = true)
        }
        currentDeathRecipient = deathRecipient
        try {
            binder.linkToDeath(deathRecipient, 0)
        } catch (_: RemoteException) {
            handlePeerLost("Peer Binder already dead during registration", shouldReconnect = false)
            throw SecurityException("Peer Binder already dead")
        }

        val now = System.currentTimeMillis()
        _linkStatus.value = _linkStatus.value.copy(
            state = ConnectionState.CONNECTED,
            peerInstalled = true,
            peerIdentity = clientIdentity,
            verifiedSignature = true,
            verificationMessage = verification.reason,
            lastHeartbeatMs = now,
            sessionActiveSinceMs = now,
            reconnectAttempts = 0,
            statusDetail = "Authenticated with ${clientIdentity.packageName} v${clientIdentity.versionName}"
        )

        try {
            callback.onConnectionStateChanged(
                ConnectionState.CONNECTED.label,
                "Authenticated by POLYFORGE POWER ENGINE"
            )
            callback.onDirectiveReceived(currentDirectiveProvider())
        } catch (_: RemoteException) {
        }

        logIpcEvent(
            "INFO",
            "POLYFORGE Connected & Verified",
            "${clientIdentity.packageName} v${clientIdentity.versionName} (${verification.reason})"
        )
        return token
    }

    fun validateSessionToken(presentedToken: String?): Boolean {
        val current = activeSessionToken ?: return false
        if (presentedToken.isNullOrBlank()) return false
        return securityManager.constantTimeEquals(current, presentedToken)
    }

    fun unregisterIncomingSession(sessionToken: String) {
        if (!validateSessionToken(sessionToken)) return
        unlinkDeathRecipient()
        activeSessionToken = null
        activeCallback = null
        _latestWorkload.value = null
        _linkStatus.value = _linkStatus.value.copy(
            state = ConnectionState.DISCONNECTED,
            peerIdentity = null,
            sessionActiveSinceMs = null,
            statusDetail = "POLYFORGE 3D unregistered cleanly"
        )
        logIpcEvent("INFO", "Peer Unregistered", "POLYFORGE 3D cleanly terminated IPC session")
    }

    fun onTelemetryReceived(telemetry: PolyforgeTelemetry) {
        val clean = telemetry.sanitized()
        _latestWorkload.value = clean
        _linkStatus.value = _linkStatus.value.copy(lastHeartbeatMs = clean.timestampMs)
    }

    fun onDiagnosticReportReceived(report: DiagnosticReport) {
        val clean = report.sanitized()
        scope.launch {
            telemetryRepository.recordEvent(
                DiagnosticEventEntity(
                    timestampMs = clean.timestampMs,
                    severity = clean.severity,
                    category = clean.category,
                    source = "POLYFORGE",
                    title = clean.title,
                    details = clean.details,
                    stackSummary = clean.stackSummary
                )
            )
        }
    }

    fun onHeartbeatReceived(timestampMs: Long) {
        val now = if (timestampMs > 0L) timestampMs else System.currentTimeMillis()
        _linkStatus.value = _linkStatus.value.copy(lastHeartbeatMs = now)
        try {
            activeCallback?.onHeartbeatAck(System.currentTimeMillis())
        } catch (_: RemoteException) {
            handlePeerLost("Heartbeat ack failed (DeadObject)", shouldReconnect = true)
        }
    }

    fun dispatchDirective(directive: OptimizationDirective): Boolean {
        val cb = activeCallback ?: return false
        return try {
            cb.onDirectiveReceived(directive)
            true
        } catch (e: RemoteException) {
            logIpcEvent("ERROR", "Directive Dispatch Failed", "RemoteException: ${e.message}")
            handlePeerLost("Lost link while sending directive", shouldReconnect = true)
            false
        }
    }

    fun logIpcEvent(severity: String, title: String, details: String) {
        scope.launch {
            telemetryRepository.recordEvent(
                DiagnosticEventEntity(
                    timestampMs = System.currentTimeMillis(),
                    severity = severity,
                    category = "IPC",
                    source = "POWER_ENGINE",
                    title = title,
                    details = details,
                    stackSummary = ""
                )
            )
        }
    }

    private fun handlePeerLost(reason: String, shouldReconnect: Boolean) {
        unlinkDeathRecipient()
        activeSessionToken = null
        activeCallback = null
        _latestWorkload.value = null
        safeUnbindOutbound()

        val attempts = _linkStatus.value.reconnectAttempts + 1
        _linkStatus.value = _linkStatus.value.copy(
            state = if (shouldReconnect && isPackageInstalled(trustedPeerPackage) && attempts <= 3) {
                ConnectionState.RECONNECTING
            } else {
                ConnectionState.DISCONNECTED
            },
            peerIdentity = null,
            sessionActiveSinceMs = null,
            reconnectAttempts = if (shouldReconnect) attempts else 0,
            statusDetail = reason
        )
        logIpcEvent("WARN", "IPC Link Lost", reason)

        if (shouldReconnect && isPackageInstalled(trustedPeerPackage) && attempts <= 3) {
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                val backoffMs = (1500L * attempts).coerceAtMost(8000L)
                delay(backoffMs)
                connect()
            }
        }
    }

    private fun unlinkDeathRecipient() {
        val binder = registeredBinder
        val recipient = currentDeathRecipient
        if (binder != null && recipient != null) {
            try {
                binder.unlinkToDeath(recipient, 0)
            } catch (_: NoSuchElementException) {
            }
        }
        registeredBinder = null
        currentDeathRecipient = null
    }

    private fun safeUnbindOutbound() {
        if (outboundBound) {
            try {
                context.unbindService(outboundConnection)
            } catch (_: IllegalArgumentException) {
            }
            outboundBound = false
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
