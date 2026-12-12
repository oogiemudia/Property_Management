package app.foreverhome;

import org.json.JSONObject;

/** The rules for documents sealed for Safe Keeping. Run with the other tests (README). */
public class SkOutboxTest {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String what) { if (c) pass++; else { fail++; System.out.println("FAIL: " + what); } }
    public static void main(String[] a) throws Exception {
        String id = "0123456789abcdef01234567", key = "abcdefabcdefabcdefabcdef";
        JSONObject good = new JSONObject().put("v", 1).put("id", id).put("key", key).put("size", 5000).put("at", 1L)
            .put("eph", new JSONObject().put("kty", "EC").put("crv", "P-256").put("x", "abc").put("y", "def"))
            .put("salt", "AAAAAAAAAAAAAAAAAAAAAA==").put("iv", "AAAAAAAAAAAAAAAA").put("miv", "AAAAAAAAAAAAAAAA").put("meta", "QUJDRA==");
        JSONObject it = SkOutboxRules.item(good.toString());
        ok(it != null && it.getString("id").equals(id) && it.getLong("size") == 5000, "the page's sealed item is accepted");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("extra", "<script>").toString()).optString("extra").isEmpty(), "unknown fields are dropped");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("id", "../../etc").toString()) == null, "an id that could name another file is refused");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("size", 30L * 1024 * 1024).toString()) == null, "over 20 MB is refused");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("size", 5).toString()) == null, "too small to be sealed is refused");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("eph", new JSONObject().put("kty", "RSA")).toString()) == null, "a key that isn't P-256 is refused");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("meta", "not base64!").toString()) == null, "sealed fields must be base64");
        ok(SkOutboxRules.item(new JSONObject(good.toString()).put("v", 2).toString()) == null && SkOutboxRules.item("nonsense") == null && SkOutboxRules.item(null) == null, "other versions and junk are refused");
        ok(SkOutboxRules.pieceArg(id + ":3")[1].equals("3") && SkOutboxRules.pieceArg(id + ":x") == null && SkOutboxRules.pieceArg("../a:1") == null && SkOutboxRules.pieceArg(id) == null, "pieces are asked for as id:n only");
        ok(SkOutboxRules.PART == 131072, "pieces are 128 KiB, as Safe Keeping expects");
        System.out.println("SkOutboxTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
