package com.polyforge.ipc;

import com.polyforge.ipc.ConnectionIdentity;
import com.polyforge.ipc.DiagnosticReport;
import com.polyforge.ipc.IPolyforgeCallback;
import com.polyforge.ipc.OptimizationDirective;
import com.polyforge.ipc.PolyforgeTelemetry;

interface IPowerEngineService {
    String authenticateAndRegister(
        in ConnectionIdentity clientIdentity,
        String clientNonce,
        IPolyforgeCallback callback
    );
    void unregisterClient(String sessionToken, IPolyforgeCallback callback);
    void pushTelemetry(String sessionToken, in PolyforgeTelemetry telemetry);
    void reportDiagnosticEvent(String sessionToken, in DiagnosticReport report);
    OptimizationDirective getCurrentDirective(String sessionToken);
    ConnectionIdentity getEngineIdentity(String sessionToken);
    void sendHeartbeat(String sessionToken, long timestampMs);
}
