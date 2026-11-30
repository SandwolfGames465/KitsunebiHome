package com.android.cts.kitsunebihome;

import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.HashSet;
import java.util.Set;

/** Cryptographic signer gate only. Does not install, parse network metadata or authorize a path.
 * Caller must separately check package/version and stream the same privately owned verified bytes.
 * Installed certificates must be CURRENT APK content signers, never signing history/lineage.
 */
final class ApkTrustVerifier {
    enum Verdict { VERIFIED, PLAY_SKIPPED, SIGNER_MISMATCH, INVALID_APK }
    private ApkTrustVerifier() {}

    static Verdict verify(File apk, int deviceSdk, byte[][] installedCurrentSigners,
                          String installedInstaller) {
        // Installer must come from PackageManager, not the source descriptor.
        if ("com.android.vending".equals(installedInstaller)) return Verdict.PLAY_SKIPPED;
        if (deviceSdk < 21 || installedCurrentSigners == null
                || installedCurrentSigners.length == 0) return Verdict.INVALID_APK;
        try {
            ApkVerifier.Result result = new ApkVerifier.Builder(apk)
                    .setMinCheckedPlatformVersion(deviceSdk)
                    .setMaxCheckedPlatformVersion(deviceSdk).build().verify();
            if (!result.isVerified()) return Verdict.INVALID_APK;
            // Legacy JAR signatures are permitted only on platforms which need them.
            if (deviceSdk >= 24 && !result.isVerifiedUsingV2Scheme()
                    && !result.isVerifiedUsingV3Scheme() && !result.isVerifiedUsingV31Scheme()) {
                return Verdict.INVALID_APK;
            }
            Set<String> installed = new HashSet<>(), candidate = new HashSet<>();
            for (byte[] der : installedCurrentSigners) {
                if (der == null || der.length == 0) return Verdict.INVALID_APK;
                installed.add(fingerprint(der));
            }
            for (X509Certificate signer : result.getSignerCertificates()) {
                candidate.add(fingerprint(signer.getEncoded()));
            }
            if (candidate.isEmpty()) return Verdict.INVALID_APK;
            return installed.equals(candidate) ? Verdict.VERIFIED : Verdict.SIGNER_MISMATCH;
        } catch (Exception | LinkageError failure) {
            // Unsupported runtime/provider must never silently downgrade to archive metadata.
            return Verdict.INVALID_APK;
        }
    }

    private static String fingerprint(byte[] der) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(der);
        StringBuilder out = new StringBuilder(64);
        for (byte b : digest) out.append("0123456789abcdef".charAt((b & 255) >>> 4))
                .append("0123456789abcdef".charAt(b & 15));
        return out.toString();
    }
}
