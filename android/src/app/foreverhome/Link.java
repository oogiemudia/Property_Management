package app.foreverhome;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Bundle;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * The link between the family's two apps on this phone: Golden Nest (money) and Forever Home (the house hunt).
 * Each app keeps a small summary for the other in its own storage and shares it through LinkProvider. Before
 * reading, this app checks the other app is signed with that app's own key, and the other app's provider checks the
 * same of us, so no other app on the phone can read the summaries or pass off a fake one (Android's advice:
 * verify the calling app's signature with PackageManager). Works offline: it never leaves the phone.
 */
final class Link {
    static final String ME = "Forever Home";
    static final String PEER = "Golden Nest";
    static final String PEER_PKG = "app.goldennest";
    static final String PEER_AUTHORITY = "app.goldennest.link";
    /** SHA-256 of the other app's signing certificate. */
    static final String PEER_CERT = "69c5d9905dbb16cfedd58abff4c44192a46ec5f76fea97f6abb10567a337447a";
    static final String OUT = "link-out.json";
    /** Safe Keeping, the family's document vault: it may read this app's summary, and this app reads its own. */
    static final String SK = "Safe Keeping";
    static final String SK_PKG = "app.safekeeping";
    static final String SK_AUTHORITY = "app.safekeeping.link";
    static final String SK_CERT = "f5cf6c0823c3a8334f7050326810f4dc3ef9a52bfeec26c2f8e1cd347a442f79";

    /** SHA-256 of an installed app's signing certificate, or null if it isn't installed. */
    @SuppressWarnings("deprecation")
    static String certOf(Context c, String pkg) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
            if (pi.signatures == null || pi.signatures.length != 1) return "";   // exactly one signer, as both apps have
            Signature s = pi.signatures[0];
            return hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        } catch (Exception e) {
            return "";
        }
    }

    static boolean installed(Context c) { return certOf(c, PEER_PKG) != null; }

    static boolean trusted(Context c, String pkg) { return (PEER_PKG.equals(pkg) && signedBy(c, pkg, PEER_CERT)) || (SK_PKG.equals(pkg) && signedBy(c, pkg, SK_CERT)); }

    /**
     * Is this app signed with that certificate? Android 9+ answers itself (PackageManager.hasSigningCertificate, which
     * also follows a key that was rotated); older phones compare the single signing certificate.
     */
    static boolean signedBy(Context c, String pkg, String cert) {
        byte[] want = LinkRules.unhex(cert);
        if (want == null) return false;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                return (Boolean) PackageManager.class.getMethod("hasSigningCertificate", String.class, byte[].class, int.class)
                    .invoke(c.getPackageManager(), pkg, want, 1 /* CERT_INPUT_SHA256 */);
            } catch (Exception e) { /* fall back below */ }
        }
        return LinkRules.same(certOf(c, pkg), cert);
    }

    /** For LinkProvider: is the app asking (by its Linux user id) the other app, signed with its key? */
    static boolean callerOk(Context c, int uid) {
        String[] pkgs = c.getPackageManager().getPackagesForUid(uid);
        if (pkgs == null) return false;
        for (String p : pkgs) if (trusted(c, p)) return true;
        return false;
    }

    /** Is the caller (by its Linux user id) Safe Keeping, signed with Safe Keeping's key? */
    static boolean isSafeKeeping(Context c, int uid) {
        String[] pkgs = c.getPackageManager().getPackagesForUid(uid);
        if (pkgs == null) return false;
        for (String p : pkgs) if (SK_PKG.equals(p) && signedBy(c, p, SK_CERT)) return true;
        return false;
    }

    /** The page's summary for the other app, kept until the next one replaces it. */
    static synchronized boolean put(Context c, String json, String version) {
        String out = LinkRules.outgoing(json, System.currentTimeMillis(), ME, version);
        if (out == null) return false;
        try {
            File tmp = new File(c.getFilesDir(), OUT + ".tmp");
            FileOutputStream f = new FileOutputStream(tmp);
            f.write(out.getBytes("UTF-8"));
            f.close();
            return tmp.renameTo(new File(c.getFilesDir(), OUT));
        } catch (Exception e) { return false; }
    }

    static synchronized String mine(Context c) {
        File f = new File(c.getFilesDir(), OUT);
        if (!f.exists()) return null;
        try {
            InputStream in = new FileInputStream(f);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            in.close();
            return b.toString("UTF-8");
        } catch (Exception e) { return null; }
    }

    /** The other app's summary, as the status JSON in LinkRules.status. Runs a quick call into the other app. */
    static String read(Context c) { return readFrom(c, PEER, PEER_PKG, PEER_AUTHORITY, PEER_CERT); }
    /** Safe Keeping's summary: what documents are on file, how ready the mortgage pack is, right to live in the UK. */
    static String readSafe(Context c) { return readFrom(c, SK, SK_PKG, SK_AUTHORITY, SK_CERT); }
    static String readFrom(Context c, String name, String pkg, String authority, String certWanted) {
        String cert = certOf(c, pkg);
        boolean have = cert != null, ok = have && signedBy(c, pkg, certWanted);
        if (!ok) return LinkRules.status(name, have, false, null, null);
        try {
            Bundle b = c.getContentResolver().call(Uri.parse("content://" + authority), "get", null, null);
            if (b == null) return LinkRules.status(name, true, true, null, "old");
            return LinkRules.status(name, true, true, b.getString("json"), null);
        } catch (SecurityException e) {
            return LinkRules.status(name, true, true, null, "refused");
        } catch (IllegalArgumentException e) {   // "Unknown authority": a version from before the link
            return LinkRules.status(name, true, true, null, "old");
        } catch (Exception e) {
            return LinkRules.status(name, true, true, null, "error");
        }
    }

    static String peerVersion(Context c) {
        try { return c.getPackageManager().getPackageInfo(PEER_PKG, 0).versionName; } catch (Exception e) { return ""; }
    }

    static boolean open(Context c) { return openPkg(c, PEER_PKG); }
    static boolean openPkg(Context c, String pkg) {
        if (!PEER_PKG.equals(pkg) && !SK_PKG.equals(pkg)) return false;
        try {
            android.content.Intent go = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (go == null) return false;
            c.startActivity(go.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) { return false; }
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }
}
