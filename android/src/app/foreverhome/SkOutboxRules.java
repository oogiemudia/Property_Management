package app.foreverhome;

import org.json.JSONObject;

/** Pure rules for SkOutbox, kept apart from Android so a computer can test them (android/test/SkOutboxTest.java). */
final class SkOutboxRules {
    static final int PART = 128 * 1024;                 // ciphertext bytes per piece handed to Safe Keeping
    static final long MAX_SIZE = 20L * 1024 * 1024 + 16; // a 20 MB document plus its tag
    static final int MAX_WAITING = 8;

    static boolean validId(String id) { return id != null && id.matches("[0-9a-f]{24}"); }

    /** Accepts only the item shape the page's seal makes; anything else is refused. */
    static JSONObject item(String json) {
        if (json == null || json.length() > 8192) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("v") != 1 || !validId(o.optString("id")) || !validId(o.optString("key"))) return null;
            long size = o.optLong("size", -1);
            if (size <= 16 || size > MAX_SIZE) return null;
            JSONObject e = o.optJSONObject("eph");
            if (e == null || !"EC".equals(e.optString("kty")) || !"P-256".equals(e.optString("crv")) || e.optString("x").isEmpty() || e.optString("y").isEmpty()) return null;
            for (String k : new String[]{"salt", "iv", "miv", "meta"}) if (!o.optString(k).matches("[A-Za-z0-9+/=]{4,6000}")) return null;
            JSONObject out = new JSONObject();
            out.put("v", 1); out.put("id", o.getString("id")); out.put("key", o.getString("key")); out.put("size", size); out.put("at", o.optLong("at"));
            JSONObject eph = new JSONObject(); eph.put("kty", "EC"); eph.put("crv", "P-256"); eph.put("x", e.getString("x")); eph.put("y", e.getString("y"));
            out.put("eph", eph);
            for (String k : new String[]{"salt", "iv", "miv", "meta"}) out.put(k, o.getString(k));
            return out;
        } catch (Exception x) { return null; }
    }
    /** "id:n" → {id, n}, or null. */
    static String[] pieceArg(String arg) {
        if (arg == null || !arg.matches("[0-9a-f]{24}:[0-9]{1,4}")) return null;
        return arg.split(":");
    }
}
