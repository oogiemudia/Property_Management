package app.foreverhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

/**
 * Hands this app's summary to the family's other app, and to nothing else: every call checks the caller is that
 * app and is signed with its key (Link.callerOk). There is nothing to write, query or delete here.
 */
public class LinkProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!"get".equals(method)) return null;
        if (!Link.callerOk(getContext(), Binder.getCallingUid())) throw new SecurityException("Not the family's other app");
        Bundle out = new Bundle();
        out.putString("json", Link.mine(getContext()));
        return out;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
