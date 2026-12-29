# POLYFORGE POWER ENGINE

Android Performance Monitoring, Thermal Protection, and Secure Two-Way AIDL Optimization Companion for the separate **POLYFORGE 3D** application.

- **Application ID:** `com.aistudio.polyforgepower.engine`
- **Minimum SDK:** API 24 (Android 7.0)
- **Target / Compile SDK:** API 37
- **Language / UI:** Kotlin, Jetpack Compose, Material 3
- **IPC Architecture:** Android Bound Service & AIDL (`com.polyforge.ipc`)

> **Separate APK architecture:** POLYFORGE POWER ENGINE and POLYFORGE 3D remain two completely separate Android APKs communicating over authenticated Binder/AIDL IPC.

---

## Features

- **Two-Way Authenticated IPC (`PowerEngineService`):**
  - Protected by signature-level permission `com.polyforge.permission.BIND_POWER_ENGINE`.
  - Fail-closed runtime verification of calling UID, expected package name, protocol version, and constant-time SHA-256 signing certificate comparison.
  - Exposes live state transitions on both apps: `CONNECTED`, `CONNECTING`, `DISCONNECTED`, `RECONNECTING`, `CONNECTION ERROR`.
  - Uses `IBinder.DeathRecipient` for instant disconnect detection and bounded exponential-backoff reconnection.
- **Live Device Monitoring (Real APIs Only):**
  - System RAM & memory pressure (`ActivityManager.getMemoryInfo`, `ComponentCallbacks2`), app heap & PSS (`Debug.MemoryInfo`).
  - Battery percentage, charging state, plugged source, voltage, health, and temperature (`BatteryManager`).
  - Android thermal status (API 29+) and thermal headroom forecast (API 30+ when supported by HAL).
  - CPU info (SoC, cores, ABIs), process CPU ratio (`Process.getElapsedCpuTime`), and OS-restricted sysfs/`/proc/stat` handling without fabricated numbers.
  - GPU vendor, renderer, and OpenGL ES version via an offscreen `EGL14` probe (GPU utilization % is reported honestly as unavailable via public Android APIs).
- **POLYFORGE 3D Workload Dashboard:**
  - Displays live active operation, model name, import/export progress, vertex/triangle counts, mesh processing, texture loading, active texture count, memory consumption, rendering workload, FPS/frame time, operation duration, LOD level, and error count reported over AIDL.
- **Performance Profiles & Safe Optimization:**
  - `BALANCED MODE`, `PERFORMANCE MODE`, `3D RENDERING MODE`, and `THERMAL PROTECTION MODE`.
  - Safe app-level controls only: adaptive polling interval, `PerformanceHintManager` (ADPF, API 31+), asset cache trim hints, thermal-aware auto-protection, and structured `OptimizationDirective` dispatch to POLYFORGE 3D.
- **Crash & Diagnostic Reports:**
  - Captures POLYFORGE-reported `OOM`, `MESH`, `IMPORT`, `RENDERER`, `TEXTURE`, `SERVICE`, `IPC`, and `THERMAL` events locally in Room and exports a plain-text report via the Android share sheet.
- **Companion Client Kit & Integration Guide:**
  - See `polyforge_client_kit/PowerEngineClient.kt` and `docs/POLYFORGE_INTEGRATION.md`.

---

## Project Structure

```text
.
├── .github/workflows/android-apk.yml   # GitHub Actions CI workflow (tests, debug APK, optional signed release APK)
├── app/
│   ├── build.gradle.kts                # App module config (AIDL enabled, Room, DataStore, Compose, Coil)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml     # Permissions, <queries>, exported PowerEngineService
│       │   ├── aidl/com/polyforge/ipc/ # 6 shared AIDL interfaces & parcelable declarations
│       │   ├── java/com/polyforge/ipc/ # 4 Kotlin Parcelable IPC data contracts
│       │   ├── java/com/example/       # Service, security verifier, monitoring, optimizer, Room, Compose UI
│       │   └── res/                    # Adaptive icon, custom bundled fonts, hero artwork, strings, colors
│       └── test/                       # JUnit + Robolectric test suites
├── docs/POLYFORGE_INTEGRATION.md       # Separate-APK setup & security pinning guide
├── polyforge_client_kit/
│   └── PowerEngineClient.kt            # Drop-in authenticated client for POLYFORGE 3D
├── gradle/
│   ├── libs.versions.toml              # Version catalog
│   └── wrapper/                        # Gradle Wrapper (Gradle 9.3.1)
├── gradlew
├── build.gradle.kts
└── settings.gradle.kts
```

---

## Local Setup & Build

### Prerequisites
- **JDK 21** (or JDK 17+)
- **Android SDK** with `platform-tools` and `platforms;android-37.0` (matching `compileSdk = 37`)
- Set `ANDROID_HOME` or `ANDROID_SDK_ROOT` in your environment (or use Android Studio).

### Debug Keystore (Local)
Because keystores are excluded from Git for security, generate a local debug keystore once before running `assembleDebug`:

```bash
keytool -genkeypair -v \
  -keystore debug.keystore \
  -storepass android \
  -alias androiddebugkey \
  -keypass android \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

### Build & Test Commands

```bash
# Run unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug

# Output: app/build/outputs/apk/debug/app-debug.apk
```

### Signed Release APK (Local)

```bash
export KEYSTORE_PATH=/path/to/your-upload-key.jks
export STORE_PASSWORD='your-store-password'
export KEY_PASSWORD='your-key-password'
./gradlew :app:assembleRelease

# Output: app/build/outputs/apk/release/app-release.apk
```

*(Release keystore alias in `app/build.gradle.kts` is `upload`.)*

---

## GitHub Actions CI & Release Secrets

The workflow at `.github/workflows/android-apk.yml` runs automatically on pushes/PRs to `main`/`master` and on manual dispatch:

1. Sets up JDK 21, Gradle caching, and Android SDK.
2. Runs `./gradlew :app:testDebugUnitTest` and uploads test reports.
3. Generates an ephemeral CI-only debug keystore and builds **Debug APK** (`polyforge-power-engine-debug-apk` artifact).
4. Conditionally builds a signed **Release APK** (`polyforge-power-engine-release-apk` artifact) **only** when these repository secrets are configured under **Settings → Secrets and variables → Actions**:
   - `RELEASE_KEYSTORE_BASE64`: Base64-encoded contents of your `.jks` upload keystore (alias `upload`).
   - `STORE_PASSWORD`: Keystore password.
   - `KEY_PASSWORD`: Key password.
5. Cleans up temporary keystores in an `always()` step.

---

## Installing the APK on Android

Via `adb`:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or download the `polyforge-power-engine-debug-apk` artifact from GitHub Actions, unzip it on your Android device, and install the `.apk` (allowing "Install unknown apps" for your browser/file manager).

---

## Security Notes

- **No committed credentials:** Keystores (`.jks`, `.keystore`, `.keystore.base64`), `.env`, and local paths are ignored via `.gitignore`.
- **No root or hidden APIs:** Only public Android APIs and safe application-level hints are used.
- **External crash boundary:** Companion apps can only inspect crash/error reports sent over IPC by POLYFORGE 3D; native crashes that kill the peer process before IPC transmission cannot be captured externally.
