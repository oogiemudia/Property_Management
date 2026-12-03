package app.foreverhome;

import org.json.JSONObject;

/**
 * The rules for the link between Golden Nest and Forever Home, kept apart from Android so they can be tested on a
 * computer. Each app keeps one small summary for the other (its "outbox") and reads the other app's summary when it
 * needs it. Nothing is ever written into the other app.
 */
final class LinkRules {
    static final int MAX = 200000;   // characters: a summary is a few KB; anything far bigger is a mistake

    /** A certificate fingerprint written any way (colons, spaces, capitals) as plain lower-case hex. */
    static String norm(String fp) { return fp == null ? "" : fp.replaceAll("[^0-9A-Fa-f]", "").toLowerCase(); }

    /** Is this the fingerprint we expect? Both must be a full SHA-256 (64 hex digits). */
    static boolean same(String a, String b) {
        String x = norm(a), y = norm(b);
        return x.length() == 64 && x.equals(y);
    }

    /** Hex back to bytes (for PackageManager.hasSigningCertificate); null unless it's a full SHA-256. */
    static byte[] unhex(String fp) {
        String x = norm(fp);
        if (x.length() != 64) return null;
        byte[] b = new byte[32];
        for (int i = 0; i < 32; i++) b[i] = (byte) Integer.parseInt(x.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    /** The page's summary checked and stamped before it's kept for the other app; null if it isn't a JSON object. */
    static String outgoing(String json, long now, String from, String version) {
        if (json == null || json.length() > MAX) return null;
        try {
            JSONObject o = new JSONObject(json);
            o.put("at", now);
            o.put("from", from);
            o.put("app", version);
            return o.toString();
        } catch (Exception e) { return null; }
    }

    /**
     * What the page is told after asking for the other app's summary:
     *   {"ok":true,"data":{...}}  or  {"ok":false,"why":"missing"|"untrusted"|"old"|"empty"|"refused"|"error","peer":"Golden Nest"}
     * missing: not on this phone; untrusted: an app with that name but not signed with its key (ignored);
     * old: installed but too old to share; empty: it hasn't made a summary yet (open it once).
     */
    static String status(String peer, boolean installed, boolean trusted, String json, String error) {
        try {
            JSONObject o = new JSONObject();
            o.put("peer", peer);
            String why = !installed ? "missing" : !trusted ? "untrusted" : error != null ? error : json == null || json.isEmpty() ? "empty" : null;
            if (why == null) {
                try { o.put("data", new JSONObject(json)); } catch (Exception e) { why = "error"; }
            }
            o.put("ok", why == null);
            if (why != null) o.put("why", why);
            return o.toString();
        } catch (Exception e) { return "{\"ok\":false,\"why\":\"error\"}"; }
    }
}
