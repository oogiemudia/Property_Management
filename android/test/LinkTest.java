package app.foreverhome;

import org.json.JSONObject;

/** JVM checks for LinkRules. */
public class LinkTest {
    static int pass, fail;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }
    public static void main(String[] a) throws Exception {
        String fp = "28:9D:8B:28:CE:92:73:2D:7D:F3:9A:EA:21:B6:B0:E9:D9:22:1E:85:2B:28:6C:F7:8D:AB:C5:2B:2E:3A:58:AF";
        ok(LinkRules.same(fp, "289d8b28ce92732d7df39aea21b6b0e9d9221e852b286cf78dabc52b2e3a58af"), "colons and capitals don't matter");
        ok(!LinkRules.same(fp, "69c5d9905dbb16cfedd58abff4c44192a46ec5f76fea97f6abb10567a337447a"), "a different key is refused");
        ok(!LinkRules.same("", "") && !LinkRules.same(null, null) && !LinkRules.same("abc", "abc"), "empty or short fingerprints never match");
        String out = LinkRules.outgoing("{\"v\":1,\"x\":2}", 1234L, "Golden Nest", "1.3.0");
        JSONObject o = new JSONObject(out);
        ok(o.getLong("at") == 1234L && o.getString("from").equals("Golden Nest") && o.getString("app").equals("1.3.0") && o.getInt("x") == 2, "outgoing summary stamped");
        ok(LinkRules.outgoing("[1,2]", 1, "a", "b") == null && LinkRules.outgoing("nope", 1, "a", "b") == null && LinkRules.outgoing(null, 1, "a", "b") == null, "only a JSON object goes out");
        StringBuilder big = new StringBuilder("{\"x\":\""); for (int i = 0; i < 210000; i++) big.append('a'); big.append("\"}");
        ok(LinkRules.outgoing(big.toString(), 1, "a", "b") == null, "an oversized summary is refused");
        JSONObject s = new JSONObject(LinkRules.status("Golden Nest", true, true, out, null));
        ok(s.getBoolean("ok") && s.getJSONObject("data").getInt("x") == 2, "a good read");
        ok(new JSONObject(LinkRules.status("Golden Nest", false, false, null, null)).getString("why").equals("missing"), "not installed");
        ok(new JSONObject(LinkRules.status("Golden Nest", true, false, null, null)).getString("why").equals("untrusted"), "wrong key");
        ok(new JSONObject(LinkRules.status("Golden Nest", true, true, null, "old")).getString("why").equals("old"), "too old to share");
        ok(new JSONObject(LinkRules.status("Golden Nest", true, true, null, null)).getString("why").equals("empty"), "nothing shared yet");
        ok(new JSONObject(LinkRules.status("Golden Nest", true, true, "garbage", null)).getString("why").equals("error"), "a broken summary");
        byte[] b = LinkRules.unhex(fp);
        ok(b != null && b.length == 32 && (b[0] & 0xff) == 0x28 && (b[31] & 0xff) == 0xaf, "fingerprint to bytes");
        ok(LinkRules.unhex("abc") == null && LinkRules.unhex(null) == null, "a short fingerprint gives no bytes");
        System.out.println("LinkTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
