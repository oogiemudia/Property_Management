package app.foreverhome;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Documents this app checked and sealed for Safe Keeping, the family's document vault. The page seals each file with
 * Safe Keeping's public key before handing it over, so this only ever holds ciphertext that Safe Keeping alone can open.
 * Each one waits in files/sk-out/ until Safe Keeping collects it through LinkProvider ("drops", "dropPart", "dropDone"),
 * then it is deleted. Rules that don't need Android are in SkOutboxRules (tested on a computer).
 */
final class SkOutbox {
    private static final Object LOCK = new Object();
    private static String openId = null;
    private static FileOutputStream openOut = null;
    private static long openSize = 0, openWant = 0;
    private static String openJson = null;

    static File dir(Context c) { File d = new File(c.getFilesDir(), "sk-out"); if (!d.exists()) d.mkdirs(); return d; }

    /** Starts one sealed document: the item (id, key, eph, salt, iv, miv, meta, size, at) as the page made it. */
    static String begin(Context c, String itemJson) {
        synchronized (LOCK) {
            abortOpen(c);
            JSONObject item = SkOutboxRules.item(itemJson);
            if (item == null) return null;
            File[] have = dir(c).listFiles();
            int waiting = 0;
            if (have != null) for (File f : have) if (f.getName().endsWith(".json")) waiting++;
            if (waiting >= SkOutboxRules.MAX_WAITING) return null;
            try {
                openId = item.getString("id"); openWant = item.getLong("size"); openSize = 0; openJson = item.toString();
                openOut = new FileOutputStream(new File(dir(c), openId + ".ct.tmp"));
                return openId;
            } catch (Exception e) { abortOpen(c); return null; }
        }
    }
    static boolean part(Context c, String h, String b64) {
        synchronized (LOCK) {
            if (h == null || !h.equals(openId) || openOut == null || b64 == null) return false;
            try {
                byte[] b = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP);
                if (openSize + b.length > openWant) { abortOpen(c); return false; }
                openOut.write(b); openSize += b.length;
                return true;
            } catch (Exception e) { abortOpen(c); return false; }
        }
    }
    static boolean end(Context c, String h) {
        synchronized (LOCK) {
            if (h == null || !h.equals(openId) || openOut == null) return false;
            try {
                openOut.close(); openOut = null;
                if (openSize != openWant) { abortOpen(c); return false; }
                File tmp = new File(dir(c), openId + ".ct.tmp");
                if (!tmp.renameTo(new File(dir(c), openId + ".ct"))) { abortOpen(c); return false; }
                FileOutputStream j = new FileOutputStream(new File(dir(c), openId + ".json"));
                j.write(openJson.getBytes("UTF-8")); j.close();
                Log.add(c, "Sealed a document for Safe Keeping");
                openId = null; openJson = null;
                return true;
            } catch (Exception e) { abortOpen(c); return false; }
        }
    }
    private static void abortOpen(Context c) {
        try { if (openOut != null) openOut.close(); } catch (Exception e) { /* gone anyway */ }
        if (openId != null) new File(dir(c), openId + ".ct.tmp").delete();
        openOut = null; openId = null; openJson = null; openSize = 0; openWant = 0;
    }

    /** The sealed documents waiting, as the items the page made (nothing readable: names and checks are sealed too). */
    static String list(Context c) {
        synchronized (LOCK) {
            JSONArray out = new JSONArray();
            File[] fs = dir(c).listFiles();
            if (fs != null) for (File f : fs) {
                String n = f.getName();
                if (!n.endsWith(".json")) continue;
                String id = n.substring(0, n.length() - 5);
                File ct = new File(dir(c), id + ".ct");
                if (!SkOutboxRules.validId(id) || !ct.exists()) continue;
                try {
                    byte[] b = new byte[(int) Math.min(f.length(), 16384)];
                    RandomAccessFile r = new RandomAccessFile(f, "r"); r.readFully(b); r.close();
                    JSONObject item = SkOutboxRules.item(new String(b, "UTF-8"));
                    if (item != null && item.getLong("size") == ct.length()) out.put(item);
                } catch (Exception e) { /* skip a damaged one */ }
            }
            return out.toString();
        }
    }
    /** One piece of a sealed document (SkOutboxRules.PART bytes of ciphertext), or null. */
    static byte[] piece(Context c, String arg) {
        String[] p = SkOutboxRules.pieceArg(arg);
        if (p == null) return null;
        synchronized (LOCK) {
            File ct = new File(dir(c), p[0] + ".ct");
            if (!ct.exists()) return null;
            long off = (long) Integer.parseInt(p[1]) * SkOutboxRules.PART;
            if (off >= ct.length()) return null;
            try {
                byte[] b = new byte[(int) Math.min(SkOutboxRules.PART, ct.length() - off)];
                RandomAccessFile r = new RandomAccessFile(ct, "r"); r.seek(off); r.readFully(b); r.close();
                return b;
            } catch (Exception e) { return null; }
        }
    }
    /** Safe Keeping has it (or gave up on it): delete this copy. */
    static boolean done(Context c, String id) {
        if (!SkOutboxRules.validId(id)) return false;
        synchronized (LOCK) {
            boolean a = new File(dir(c), id + ".ct").delete(), b = new File(dir(c), id + ".json").delete();
            if (a || b) Log.add(c, "Safe Keeping collected a sealed document");
            return a || b;
        }
    }
    /** For the page: how many are waiting, and their ids and times (to match its own list of what it sent). */
    static String waiting(Context c) { return list(c); }
    /** The page can take back one it sent (before Safe Keeping collects it). */
    static boolean cancel(Context c, String id) { return done(c, id); }
}
