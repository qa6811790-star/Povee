# POLYFORGE 3D ↔ POLYFORGE POWER ENGINE Integration Guide

Both applications remain **completely separate Android APKs** communicating over authenticated Android Binder/AIDL IPC.

## 1. Shared AIDL & Parcelable Contract

Copy these files identically into the separate **POLYFORGE 3D** project (`com.polyforge.studio3d`):

- `app/src/main/aidl/com/polyforge/ipc/ConnectionIdentity.aidl`
- `app/src/main/aidl/com/polyforge/ipc/PolyforgeTelemetry.aidl`
- `app/src/main/aidl/com/polyforge/ipc/DiagnosticReport.aidl`
- `app/src/main/aidl/com/polyforge/ipc/OptimizationDirective.aidl`
- `app/src/main/aidl/com/polyforge/ipc/IPolyforgeCallback.aidl`
- `app/src/main/aidl/com/polyforge/ipc/IPowerEngineService.aidl`
- `app/src/main/java/com/polyforge/ipc/ConnectionIdentity.kt`
- `app/src/main/java/com/polyforge/ipc/PolyforgeTelemetry.kt`
- `app/src/main/java/com/polyforge/ipc/DiagnosticReport.kt`
- `app/src/main/java/com/polyforge/ipc/OptimizationDirective.kt`
- `polyforge_client_kit/PowerEngineClient.kt` (drop into `com.polyforge.studio3d.ipc`)

## 2. Gradle Setup in POLYFORGE 3D

In POLYFORGE 3D's `app/build.gradle.kts`:

```kotlin
android {
    buildFeatures {
        aidl = true
    }
}
```

## 3. AndroidManifest.xml Changes in POLYFORGE 3D

```xml
<uses-permission android:name="com.polyforge.permission.BIND_POWER_ENGINE" />

<queries>
    <package android:name="com.aistudio.polyforgepower.engine" />
    <intent>
        <action android:name="com.polyforge.action.POWER_ENGINE_SERVICE" />
    </intent>
</queries>
```

## 4. Security & Signing Verification

1. **Recommended (same signing key):** Sign both APKs with the same upload/debug keystore. Android enforces `protectionLevel="signature"` on `com.polyforge.permission.BIND_POWER_ENGINE`, and both sides verify identical SHA-256 certificates at runtime.
2. **Separate signing keys:** Copy Power Engine's SHA-256 fingerprint from the **Link** tab into `PowerEngineClient(pinnedEngineSha256 = "...")`, and pin POLYFORGE 3D's SHA-256 fingerprint in Power Engine's **Link → Trusted Peer Policy** panel.
3. **Fail-closed:** Unknown caller UIDs, mismatched package names, protocol mismatches, empty nonces, or invalid session tokens are rejected with `SecurityException` and logged in Diagnostics.

## 5. Building the APKs

```bash
# Build Power Engine Debug APK
./gradlew :app:assembleDebug

# Build Power Engine Release APK (requires KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD env vars)
./gradlew :app:assembleRelease

# Run JVM + Robolectric tests
./gradlew :app:testDebugUnitTest
```

## 6. Device API Honesty Notes

- **Available public APIs:** System RAM (`ActivityManager.getMemoryInfo`), app heap/PSS, battery level/charging/voltage/temp (`BatteryManager`), thermal status (Android 10+ `PowerManager.getCurrentThermalStatus`), thermal headroom (Android 11+ when HAL supports it), GPU vendor/renderer/GLES version (`EGL14` offscreen probe), process CPU ratio (`Process.getElapsedCpuTime`), and ADPF hints (Android 12+ `PerformanceHintManager`).
- **Restricted / unavailable public APIs:** Live GPU utilization %, `/proc/stat` system CPU % (SELinux-restricted on Android 8+), and per-core sysfs CPU frequencies on locked-down OEM builds. Power Engine displays these honestly as restricted/unavailable rather than fabricating values.
- **Crash diagnostic boundary:** External companion apps only receive OOM, mesh, import, renderer, and texture reports explicitly pushed over IPC by POLYFORGE 3D. Native `SIGSEGV` crashes that kill the process before IPC transmission cannot be captured externally.
