package com.polyforge.studio3d.ipc

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import com.polyforge.ipc.ConnectionIdentity
import com.polyforge.ipc.DiagnosticReport
import com.polyforge.ipc.IPolyforgeCallback
import com.polyforge.ipc.IPowerEngineService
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
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Drop-in companion client for the SEPARATE POLYFORGE 3D APK.
 *
 * Discovers, verifies (package + SHA-256 certificate), and connects to
 * POLYFORGE POWER ENGINE over authenticated Binder/AIDL without ever crashing
 * on service absence, permission errors, or Binder deaths.
 */
class PowerEngineClient(
    private val context: Context,
    private val enginePackage: String = DEFAULT_ENGINE_PACKAGE,
    private val pinnedEngineSha256: String = "",
    private val onDirective: (OptimizationDirective) -> Unit
) {
    enum class State { CONNECTED, CONNECTING, DISCONNECTED, RECONNECTING, CONNECTION_ERROR }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(State.DISCONNECTED)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _statusDetail = MutableStateFlow("Not connected")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    @Volatile private var service: IPowerEngineService? = null
    @Volatile private var sessionToken: String? = null
    private var bound = false
    private var reconnectAttempts = 0
    private var reconnectJob: Job? = null

    private val callback = object : IPolyforgeCallback.Stub() {
        override fun onDirectiveReceived(directive: OptimizationDirective?) {
            if (directive != null) {
                onDirective(directive)
            }
        }

        override fun onConnectionStateChanged(state: String?, reason: String?) {
            _statusDetail.value = reason ?: state.orEmpty()
            if (state == "DISCONNECTED") {
                _state.value = State.DISCONNECTED
            }
        }

        override fun onHeartbeatAck(timestampMs: Long) {
            // Optional RTT measurement hook
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val resolvedPkg = name?.packageName ?: enginePackage
            if (!verifyEngineSignature(resolvedPkg)) {
                _state.value = State.CONNECTION_ERROR
                _statusDetail.value = "Rejected unverified Power Engine signature for $resolvedPkg"
                safeUnbind()
                return
            }

            val remote = IPowerEngineService.Stub.asInterface(binder) ?: run {
                _state.value = State.CONNECTION_ERROR
                _statusDetail.value = "Null AIDL interface returned"
                safeUnbind()
                return
            }

            service = remote
            scope.launch {
                try {
                    val nonceBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                    val nonce = nonceBytes.joinToString("") { "%02x".format(it) }
                    val token = remote.authenticateAndRegister(buildLocalIdentity(), nonce, callback)
                    sessionToken = token
                    reconnectAttempts = 0
                    _state.value = State.CONNECTED
                    _statusDetail.value = "Authenticated with $resolvedPkg"

                    // Fetch current active directive immediately after registration
                    remote.getCurrentDirective(token)?.let(onDirective)
                } catch (se: SecurityException) {
                    _state.value = State.CONNECTION_ERROR
                    _statusDetail.value = "Authentication rejected: ${se.message}"
                    safeUnbind()
                } catch (re: RemoteException) {
                    scheduleReconnect("Handshake RemoteException: ${re.message}")
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            scheduleReconnect("Power Engine service disconnected")
        }

        override fun onBindingDied(name: ComponentName?) {
            scheduleReconnect("Power Engine binding died")
        }

        override fun onNullBinding(name: ComponentName?) {
            _state.value = State.CONNECTION_ERROR
            _statusDetail.value = "Power Engine returned null Binder"
            safeUnbind()
        }
    }

    fun connect() {
        reconnectJob?.cancel()
        if (!verifyEngineSignature(enginePackage)) {
            _state.value = State.DISCONNECTED
            _statusDetail.value = "Power Engine ($enginePackage) not installed or unverified"
            return
        }
        _state.value = State.CONNECTING
        _statusDetail.value = "Binding to $enginePackage..."
        val intent = Intent(ACTION_POWER_ENGINE_SERVICE).setPackage(enginePackage)
        try {
            bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            if (!bound) {
                _state.value = State.CONNECTION_ERROR
                _statusDetail.value = "bindService returned false"
            }
        } catch (se: SecurityException) {
            _state.value = State.CONNECTION_ERROR
            _statusDetail.value = "Permission denied: ${se.message}"
        }
    }

    fun disconnect() {
        reconnectJob?.cancel()
        val svc = service
        val tok = sessionToken
        if (svc != null && tok != null) {
            try {
                svc.unregisterClient(tok, callback)
            } catch (_: RemoteException) {
            }
        }
        sessionToken = null
        service = null
        safeUnbind()
        _state.value = State.DISCONNECTED
        _statusDetail.value = "Disconnected cleanly"
    }

    fun pushTelemetry(telemetry: PolyforgeTelemetry) {
        val svc = service ?: return
        val tok = sessionToken ?: return
        try {
            svc.pushTelemetry(tok, telemetry)
        } catch (re: RemoteException) {
            scheduleReconnect("Telemetry push failed: ${re.message}")
        } catch (_: SecurityException) {
            _state.value = State.CONNECTION_ERROR
            _statusDetail.value = "Session token rejected during telemetry push"
        }
    }

    fun reportDiagnostic(report: DiagnosticReport) {
        val svc = service ?: return
        val tok = sessionToken ?: return
        try {
            svc.reportDiagnosticEvent(tok, report)
        } catch (_: Exception) {
            // Never crash POLYFORGE 3D while reporting diagnostics
        }
    }

    fun sendHeartbeat() {
        val svc = service ?: return
        val tok = sessionToken ?: return
        try {
            svc.sendHeartbeat(tok, System.currentTimeMillis())
        } catch (re: RemoteException) {
            scheduleReconnect("Heartbeat failed: ${re.message}")
        }
    }

    private fun scheduleReconnect(reason: String) {
        sessionToken = null
        service = null
        safeUnbind()
        reconnectAttempts++
        if (reconnectAttempts > 4) {
            _state.value = State.DISCONNECTED
            _statusDetail.value = "$reason (max retries reached)"
            return
        }
        _state.value = State.RECONNECTING
        _statusDetail.value = "$reason — retry #$reconnectAttempts"
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay((1500L * reconnectAttempts).coerceAtMost(8000L))
            connect()
        }
    }

    private fun safeUnbind() {
        if (bound) {
            try {
                context.unbindService(connection)
            } catch (_: IllegalArgumentException) {
            }
            bound = false
        }
    }

    private fun verifyEngineSignature(pkg: String): Boolean {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
            }
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION") pm.getPackageInfo(pkg, flags)
            }
            val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val s = info.signingInfo ?: return false
                if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION") info.signatures
            } ?: return false
            val md = MessageDigest.getInstance("SHA-256")
            val peerDigests = sigs.map { md.digest(it.toByteArray()).joinToString("") { b -> "%02X".format(b) } }
            val normPin = pinnedEngineSha256.replace(":", "").replace(" ", "").uppercase()
            if (normPin.isNotEmpty()) {
                peerDigests.any { MessageDigest.isEqual(it.toByteArray(), normPin.toByteArray()) }
            } else {
                // Fail-closed: require same signing key if no explicit pin supplied
                val localInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, flags)
                }
                val localSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val ls = localInfo.signingInfo ?: return false
                    if (ls.hasMultipleSigners()) ls.apkContentsSigners else ls.signingCertificateHistory
                } else {
                    @Suppress("DEPRECATION") localInfo.signatures
                } ?: return false
                val localDigests = localSigs.map { md.digest(it.toByteArray()).joinToString("") { b -> "%02X".format(b) } }
                peerDigests.any { p -> localDigests.any { l -> MessageDigest.isEqual(p.toByteArray(), l.toByteArray()) } }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun buildLocalIdentity(): ConnectionIdentity {
        val pm = context.packageManager
        val info = pm.getPackageInfo(context.packageName, 0)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
        return ConnectionIdentity(
            packageName = context.packageName,
            appName = "POLYFORGE 3D",
            versionName = info.versionName ?: "1.0.0",
            versionCode = versionCode,
            protocolVersion = ConnectionIdentity.CURRENT_PROTOCOL_VERSION,
            signatureSha256 = "", // Server verifies directly from Binder.getCallingUid()
            timestampMs = System.currentTimeMillis()
        )
    }

    companion object {
        const val DEFAULT_ENGINE_PACKAGE = "com.aistudio.polyforgepower.engine"
        const val ACTION_POWER_ENGINE_SERVICE = "com.polyforge.action.POWER_ENGINE_SERVICE"
    }
}
