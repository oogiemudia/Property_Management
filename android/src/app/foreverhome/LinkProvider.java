package app.foreverhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

/**
 * Hands this app's summary to the family's other apps, and to nothing else: every call checks the caller is one of
 * them and is signed with its key (Link.callerOk). Safe Keeping alone may also collect the documents sealed for it
 * (SkOutbox). There is nothing to write, query or delete here.
 */
public class LinkProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if ("get".equals(method)) {
            if (!Link.callerOk(getContext(), Binder.getCallingUid())) throw new SecurityException("Not the family's other app");
            Bundle out = new Bundle();
            out.putString("json", Link.mine(getContext()));
            return out;
        }
        // documents sealed for Safe Keeping: only Safe Keeping, signed with its key, may collect them (they're ciphertext anyway)
        if (!"drops".equals(method) && !"dropPart".equals(method) && !"dropDone".equals(method)) return null;
        if (!Link.isSafeKeeping(getContext(), Binder.getCallingUid())) throw new SecurityException("Not Safe Keeping");
        Bundle out = new Bundle();
        if ("drops".equals(method)) out.putString("json", SkOutbox.list(getContext()));
        else if ("dropPart".equals(method)) { byte[] b = SkOutbox.piece(getContext(), arg); if (b == null) return null; out.putByteArray("d", b); }
        else out.putString("ok", SkOutbox.done(getContext(), arg) ? "ok" : "gone");
        return out;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
