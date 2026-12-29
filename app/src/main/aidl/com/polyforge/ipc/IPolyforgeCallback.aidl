package com.polyforge.ipc;

import com.polyforge.ipc.OptimizationDirective;

interface IPolyforgeCallback {
    void onDirectiveReceived(in OptimizationDirective directive);
    void onConnectionStateChanged(String state, String reason);
    void onHeartbeatAck(long timestampMs);
}
