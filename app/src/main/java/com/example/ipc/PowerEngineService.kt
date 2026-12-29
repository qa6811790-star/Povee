package com.example.ipc

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import com.example.PowerEngineApplication
import com.polyforge.ipc.ConnectionIdentity
import com.polyforge.ipc.DiagnosticReport
import com.polyforge.ipc.IPolyforgeCallback
import com.polyforge.ipc.IPowerEngineService
import com.polyforge.ipc.OptimizationDirective
import com.polyforge.ipc.PolyforgeTelemetry

/**
 * Exported AIDL service enabling real, authenticated two-way Binder IPC with
 * the separate POLYFORGE 3D application APK.
 */
class PowerEngineService : Service() {

    private val binder = object : IPowerEngineService.Stub() {

        private fun app(): PowerEngineApplication = application as PowerEngineApplication

        private fun requireValidSession(sessionToken: String?) {
            val manager = app().container.connectionManager
            if (!manager.validateSessionToken(sessionToken)) {
                manager.logIpcEvent(
                    "CRITICAL",
                    "Unauthorized Binder Call",
                    "Rejected IPC call with invalid or expired session token from UID ${Binder.getCallingUid()}"
                )
                throw SecurityException("Invalid or expired Power Engine session token")
            }
        }

        override fun authenticateAndRegister(
            clientIdentity: ConnectionIdentity?,
            clientNonce: String?,
            callback: IPolyforgeCallback?
        ): String {
            val container = app().container
            val manager = container.connectionManager
            val security = container.securityManager

            if (clientIdentity == null || callback == null || clientNonce.isNullOrBlank()) {
                throw SecurityException("Incomplete authentication handshake payload")
            }
            if (clientIdentity.protocolVersion != ConnectionIdentity.CURRENT_PROTOCOL_VERSION) {
                manager.logIpcEvent(
                    "ERROR",
                    "Protocol Version Mismatch",
                    "Client sent v${clientIdentity.protocolVersion}, engine requires v${ConnectionIdentity.CURRENT_PROTOCOL_VERSION}"
                )
                throw SecurityException("Unsupported IPC protocol version")
            }

            val callingUid = Binder.getCallingUid()
            val verification = security.verifyCallerUid(
                callingUid = callingUid,
                expectedPackage = manager.getTrustedPeerPackage(),
                pinnedSha256Normalized = manager.getPinnedPeerSha256(),
                claimedPackage = clientIdentity.packageName
            )
            if (!verification.isVerified) {
                manager.logIpcEvent(
                    "CRITICAL",
                    "Rejected Unverified Caller",
                    "UID=$callingUid claimed=${clientIdentity.packageName}: ${verification.reason}"
                )
                throw SecurityException("Peer authentication failed: ${verification.reason}")
            }

            return manager.registerIncomingSession(clientIdentity, callback, verification)
        }

        override fun unregisterClient(sessionToken: String?, callback: IPolyforgeCallback?) {
            val manager = app().container.connectionManager
            if (sessionToken != null) {
                manager.unregisterIncomingSession(sessionToken)
            }
        }

        override fun pushTelemetry(sessionToken: String?, telemetry: PolyforgeTelemetry?) {
            requireValidSession(sessionToken)
            if (telemetry != null) {
                app().container.connectionManager.onTelemetryReceived(telemetry)
            }
        }

        override fun reportDiagnosticEvent(sessionToken: String?, report: DiagnosticReport?) {
            requireValidSession(sessionToken)
            if (report != null) {
                app().container.connectionManager.onDiagnosticReportReceived(report)
            }
        }

        override fun getCurrentDirective(sessionToken: String?): OptimizationDirective {
            requireValidSession(sessionToken)
            val optimizer = app().container.optimizer
            val active = optimizer.state.value.activeMode
            return optimizer.state.value.lastDirective
                ?: optimizer.buildDirective(active, "Active Power Engine policy")
        }

        override fun getEngineIdentity(sessionToken: String?): ConnectionIdentity {
            requireValidSession(sessionToken)
            return app().container.securityManager.getLocalIdentity()
        }

        override fun sendHeartbeat(sessionToken: String?, timestampMs: Long) {
            requireValidSession(sessionToken)
            app().container.connectionManager.onHeartbeatReceived(timestampMs)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
