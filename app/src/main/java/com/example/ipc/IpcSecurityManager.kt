package com.example.ipc

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.polyforge.ipc.ConnectionIdentity
import java.security.MessageDigest
import java.security.SecureRandom

data class PeerVerificationResult(
    val isVerified: Boolean,
    val resolvedPackage: String?,
    val actualSha256: String?,
    val reason: String
)

/**
 * Enforces fail-closed package identity and SHA-256 signing certificate verification
 * for cross-APK Binder/AIDL IPC between POLYFORGE POWER ENGINE and POLYFORGE 3D.
 */
class IpcSecurityManager(private val context: Context) {

    private val secureRandom = SecureRandom()

    fun generateSessionToken(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun constantTimeEquals(expected: String, actual: String): Boolean {
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8)
        )
    }

    fun getLocalIdentity(): ConnectionIdentity {
        val pkgName = context.packageName
        val pkgInfo = getPackageInfoWithSignatures(pkgName)
        val versionName = pkgInfo?.versionName ?: "1.0.0"
        val versionCode = if (pkgInfo != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
            else @Suppress("DEPRECATION") pkgInfo.versionCode.toLong()
        } else {
            1L
        }
        val sha = getSigningSha256Digests(pkgName).firstOrNull().orEmpty()
        return ConnectionIdentity(
            packageName = pkgName,
            appName = "POLYFORGE POWER ENGINE",
            versionName = versionName,
            versionCode = versionCode,
            protocolVersion = ConnectionIdentity.CURRENT_PROTOCOL_VERSION,
            signatureSha256 = sha,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun getLocalSha256Formatted(): String {
        val raw = getSigningSha256Digests(context.packageName).firstOrNull()
        return raw?.let(::formatFingerprintColon) ?: "Unavailable"
    }

    /**
     * Verifies an incoming Binder caller UID against the configured trusted package name
     * and SHA-256 certificate pin (or same-app-signing-cert fallback when no explicit pin is set
     * and the manifest signature permission is held).
     */
    fun verifyCallerUid(
        callingUid: Int,
        expectedPackage: String,
        pinnedSha256Normalized: String,
        claimedPackage: String
    ): PeerVerificationResult {
        val pm = context.packageManager
        val packages = pm.getPackagesForUid(callingUid)
        if (packages.isNullOrEmpty()) {
            return PeerVerificationResult(false, null, null, "No package resolved for calling UID $callingUid")
        }
        if (expectedPackage.isBlank()) {
            return PeerVerificationResult(false, null, null, "No trusted peer package configured")
        }
        if (claimedPackage != expectedPackage || expectedPackage !in packages) {
            return PeerVerificationResult(
                false,
                packages.firstOrNull(),
                null,
                "Caller package mismatch (expected $expectedPackage, resolved ${packages.joinToString()})"
            )
        }
        return verifyPackageSignature(expectedPackage, pinnedSha256Normalized)
    }

    /**
     * Verifies an installed peer package's signing certificate before or during outbound binding.
     */
    fun verifyPackageSignature(
        targetPackage: String,
        pinnedSha256Normalized: String
    ): PeerVerificationResult {
        if (!isValidPackageName(targetPackage)) {
            return PeerVerificationResult(false, targetPackage, null, "Invalid target package name")
        }
        val digests = getSigningSha256Digests(targetPackage)
        if (digests.isEmpty()) {
            return PeerVerificationResult(
                false,
                targetPackage,
                null,
                "Package $targetPackage is not installed or signing certificates are unavailable"
            )
        }
        val normalizedPin = normalizeFingerprint(pinnedSha256Normalized)
        val firstDigestFormatted = formatFingerprintColon(digests.first())

        if (normalizedPin.isNotEmpty()) {
            val matched = digests.any { constantTimeEquals(normalizedPin, normalizeFingerprint(it)) }
            return if (matched) {
                PeerVerificationResult(true, targetPackage, firstDigestFormatted, "Pinned SHA-256 signature verified")
            } else {
                PeerVerificationResult(
                    false,
                    targetPackage,
                    firstDigestFormatted,
                    "Signing certificate mismatch against pinned SHA-256"
                )
            }
        }

        // Strict fail-closed default when no custom pin is configured: require matching this app's signing cert.
        val localDigests = getSigningSha256Digests(context.packageName)
        if (localDigests.isEmpty()) {
            return PeerVerificationResult(false, targetPackage, firstDigestFormatted, "Local signing certificate unavailable")
        }
        val sameKey = digests.any { peer -> localDigests.any { local -> constantTimeEquals(local, peer) } }
        return if (sameKey) {
            PeerVerificationResult(
                true,
                targetPackage,
                firstDigestFormatted,
                "Matched Power Engine signing key (signature-level trust)"
            )
        } else {
            PeerVerificationResult(
                false,
                targetPackage,
                firstDigestFormatted,
                "Peer uses a different signing key. Pin its SHA-256 fingerprint in Trust Policy to authorize."
            )
        }
    }

    fun getSigningSha256Digests(packageName: String): List<String> {
        val pkgInfo = getPackageInfoWithSignatures(packageName) ?: return emptyList()
        val rawSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pkgInfo.signingInfo ?: return emptyList()
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures
        } ?: return emptyList()

        val md = MessageDigest.getInstance("SHA-256")
        return rawSignatures.mapNotNull { sig ->
            val bytes = sig.toByteArray() ?: return@mapNotNull null
            md.digest(bytes).joinToString("") { "%02X".format(it) }
        }
    }

    private fun getPackageInfoWithSignatures(packageName: String): PackageInfo? {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    companion object {
        private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
        private val HEX64_REGEX = Regex("^[0-9A-F]{64}$")

        fun isValidPackageName(value: String): Boolean = PACKAGE_REGEX.matches(value.trim())

        fun normalizeFingerprint(value: String): String =
            value.trim().replace(":", "").replace(" ", "").uppercase()

        fun isValidFingerprintOrEmpty(value: String): Boolean {
            val norm = normalizeFingerprint(value)
            return norm.isEmpty() || HEX64_REGEX.matches(norm)
        }

        fun formatFingerprintColon(hex64: String): String {
            val norm = normalizeFingerprint(hex64)
            return if (norm.length == 64) norm.chunked(2).joinToString(":") else hex64
        }
    }
}
