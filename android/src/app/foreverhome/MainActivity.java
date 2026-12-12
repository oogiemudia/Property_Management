package app.foreverhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Pattern;

/**
 * Forever Home, in the the family car-care app house style. Two ways to run, same screens:
 *  - Connected: the live Forever Home page on claude.ai, signed in to your Claude account. Records are kept in Claude,
 *    Check a listing runs on your Claude plan (no API key), and page updates arrive the next time the app opens.
 *  - Offline: a copy of the same page kept on the phone, reading the last synced records; changes wait in an outbox.
 * Either way the page reaches the phone through window.HomeApp: reminders, sharing in, files, updates.
 * Android gives that bridge to every frame, so it works inside claude.ai's page too. Messages to the page wait in a
 * queue the page collects with HomeApp.poll().
 */
public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";
    static final String LOCAL = "https://" + HOST + "/index.html";
    static final String CLOUD = "https://claude.ai/artifact/M2Sx1Xe93qwxj7fxejethc";
    /** The page's id in its claude.ai address, and its slug: the bridge only answers a page whose address has one. */
    static final String ARTIFACT_ID = CLOUD.substring(CLOUD.lastIndexOf('/') + 1), ARTIFACT_SLUG = "a22a821d-4f75-4dbe-99d5-63707a14b0a7";
    static final String CLAUDE_APP = "com.anthropic.claude";
    static final Pattern CLAUDE_HOSTS = Pattern.compile("(?i)(^|\\.)(claude\\.ai|claude\\.com|anthropic\\.com|claudeusercontent\\.com|claudemcpcontent\\.com)$");
    static final int PICK_FILE = 41, REQ_NOTIFY = 8;

    /** For the update checker: is the app on screen (then it never installs on its own), and the live screen. */
    static volatile boolean visible;
    static volatile MainActivity live;

    private WebView web;
    private Button offlineBtn;
    private ValueCallback<Uri[]> fileCallback;
    private SharedPreferences prefs;
    private final ConcurrentLinkedQueue<String> events = new ConcurrentLinkedQueue<String>();
    private volatile long lastPoll;
    private volatile boolean cloudPage;
    private long bounceStart, navAt;
    private int bounces;
    private boolean wasAlive;
    private String btnAction = "offline";
    private volatile String currentUrl = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean renderGone;

    /**
     * Android gives the bridge to every page the WebView shows, frames included. So it only answers while the screen
     * shows this app's own page: the Forever Home artifact on claude.ai (any frame inside it) or the offline copy.
     * Another artifact or claude.ai page opened inside the app gets nothing: no records, no files, no phone features.
     */
    boolean ours() {
        return PageRules.ours(currentUrl, cloudPage, HOST, ARTIFACT_ID, ARTIFACT_SLUG);
    }
    private volatile long refusedAt;
    /** Notes a refused call in the background log (at most once a minute), so a change to claude.ai's addresses shows up. */
    boolean refuse(String what) {
        long now = System.currentTimeMillis();
        if (now - refusedAt > 60000) { refusedAt = now; Log.add(this, "Bridge: refused " + what + " for " + pathOf(currentUrl)); }
        return true;
    }

    /** The page is running when it's collecting messages, whatever address claude.ai shows. */
    private boolean alive() { return System.currentTimeMillis() - lastPoll < 2500; }

    // ------------------------------------------------------------------ where we are on claude.ai
    static String pathOf(String url) {
        try { Uri u = Uri.parse(url); return u.getPath() == null ? "/" : u.getPath(); } catch (Exception e) { return "/"; }
    }
    static boolean isClaude(String url) {
        try { String h = Uri.parse(url).getHost(); return h != null && CLAUDE_HOSTS.matcher(h).find(); } catch (Exception e) { return false; }
    }
    static boolean isArtifactPath(String p) { return p.startsWith("/artifact") || p.contains("/artifact/"); }
    /** Signing in, verifying, first-time setup: leave these alone. */
    static boolean isAuthPath(String p) {
        return p.matches("^/(login|logout|magic-link|verify|signup|sign-up|onboarding|auth|oauth|sso|invite|accept|select|create|legal|age|phone).*");
    }
    /** Where Claude sends you after signing in: go back to the app page. */
    static boolean isChatPath(String p) {
        return p.equals("/") || p.equals("") || p.matches("^/(new|chat|chats|project|projects|recents|code|home|cowork|starred).*");
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        live = this;
        prefs = getSharedPreferences("app", Context.MODE_PRIVATE);
        Reminders.channel(this);
        Reminders.schedule(this);
        Updates.channel(this);
        Updates.schedule(this);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSupportMultipleWindows(false);
        // claude.ai sees an ordinary Chrome browser rather than an embedded one
        s.setUserAgentString(s.getUserAgentString().replace("; wv)", ")").replaceAll("Version/\\d+\\.\\d+ ", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        web.addJavascriptInterface(new Bridge(), "HomeApp");
        web.setDownloadListener(new DownloadListener() {
            @Override public void onDownloadStart(String url, String ua, String disposition, String mime, long length) { download(url, ua, disposition, mime); }
        });

        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        offlineBtn = new Button(this);
        offlineBtn.setText("Use the offline version");
        offlineBtn.setAllCaps(false);
        offlineBtn.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#3454D9"));
        bg.setCornerRadius(40f);
        offlineBtn.setBackground(bg);
        offlineBtn.setVisibility(View.GONE);
        offlineBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if ("home".equals(btnAction)) { bounces = 0; openCloud(); }
                else { prefs.edit().putString("mode", "local").apply(); openLocal(); }
            }
        });
        float dp = getResources().getDisplayMetrics().density;
        offlineBtn.setTextSize(14);
        offlineBtn.setPadding((int) (16 * dp), (int) (6 * dp), (int) (16 * dp), (int) (6 * dp));
        offlineBtn.setMinHeight(0);
        offlineBtn.setMinimumHeight(0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = (int) (64 * dp);
        root.addView(offlineBtn, lp);
        setContentView(root);

        handleIntent(getIntent());
        if (state != null) web.restoreState(state);
        if (web.getUrl() == null) start();
        else { currentUrl = web.getUrl(); cloudPage = isClaude(currentUrl); }
        ui.postDelayed(watcher, 1000);
    }

    /** Connected if chosen and online, otherwise the copy on the phone. */
    private void start() {
        boolean cloud = "cloud".equals(prefs.getString("mode", "cloud"));
        if (cloud && online()) openCloud(); else openLocal();
    }

    void openCloud() { runOnUiThread(new Runnable() { @Override public void run() { if (web == null) return; cloudPage = true; currentUrl = CLOUD; navAt = System.currentTimeMillis(); offlineBtn.setVisibility(View.GONE); web.loadUrl(CLOUD); } }); }

    void openLocal() { runOnUiThread(new Runnable() { @Override public void run() { if (web == null) return; cloudPage = false; currentUrl = LOCAL; offlineBtn.setVisibility(View.GONE); web.loadUrl(LOCAL); } }); }

    private void showButton(String action) {
        btnAction = action;
        offlineBtn.setText("home".equals(action) ? "Back to Forever Home" : "Use the offline version");
        offlineBtn.setVisibility(View.VISIBLE);
    }

    private void route(String url) {
        if (url == null) return;
        if (!url.equals(currentUrl)) navAt = System.currentTimeMillis();
        currentUrl = url;
        watch();
    }

    /**
     * Checked every second. While the page is running, nothing shows. On a sign-in page, offer the offline version.
     * On any other claude.ai page (your latest chat after signing in), show Back to Forever Home, and go back on our own
     * after a few seconds if the page hasn't started.
     */
    private void watch() {
        String url = currentUrl;
        if (!cloudPage || url == null || !isClaude(url)) { offlineBtn.setVisibility(View.GONE); return; }
        if (alive()) {
            wasAlive = true; offlineBtn.setVisibility(View.GONE);
            if (isArtifactPath(pathOf(url)) && !prefs.getBoolean("claudeBar", false)) { String b = barScript(); if (b != null) js(b); }
            return;
        }
        String p = pathOf(url);
        if (isAuthPath(p)) { wasAlive = false; showButton("offline"); return; }
        if (wasAlive) { wasAlive = false; bounces = 0; openCloud(); return; }
        long now = System.currentTimeMillis(), waited = now - navAt;
        if (waited < 3000) { offlineBtn.setVisibility(View.GONE); return; }
        showButton("home");
        if (isChatPath(p) && waited > 8000) {
            if (now - bounceStart > 120000) { bounceStart = now; bounces = 0; }
            if (bounces < 2) { bounces++; openCloud(); }
        }
    }

    private String barJs;
    /** web/claude-bar.js, bundled: hides Claude's own top bar around the app page, so it fills the screen. */
    String barScript() {
        if (barJs == null) {
            try { barJs = readStream(getAssets().open("claude-bar.js")); } catch (Exception e) { barJs = ""; }
        }
        return barJs.isEmpty() ? null : barJs;
    }

    private final Runnable watcher = new Runnable() {
        @Override public void run() { if (web != null) { watch(); ui.postDelayed(this, 1000); } }
    };

    boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo n = cm.getActiveNetworkInfo();
            return n != null && n.isConnected();
        } catch (Exception e) { return true; }
    }

    // ------------------------------------------------------------------ messages to the page
    private void pushObj(JSONObject o) {
        events.add(o.toString());
        while (events.size() > 200) events.poll();
    }

    private void push(String type) {
        try { JSONObject o = new JSONObject(); o.put("t", type); pushObj(o); } catch (Exception e) { /* ignore */ }
    }

    void pushUpdateState() {
        try { JSONObject o = new JSONObject(); o.put("t", "update"); o.put("s", Updates.stateJson(this)); pushObj(o); } catch (Exception e) { /* ignore */ }
    }

    /** A newer version has been downloaded while the app is open: the page offers Install now. */
    void updateReady() { pushUpdateState(); }

    private void handleIntent(Intent i) {
        if (i == null) return;
        try {
            String v = i.getStringExtra("view");
            Uri d = i.getData();
            if (v == null && d != null && "foreverhome".equals(d.getScheme())) v = d.getHost();
            if ("update".equals(v)) {   // "update ready: tap to install"
                new Thread(new Runnable() { @Override public void run() { toast(Updates.install(MainActivity.this, true)); } }).start();
                v = "settings";
            } else if ("allow".equals(v)) {
                launch(Updates.allowIntent(this));
                v = "settings";
            }
            if (v != null && v.matches("[a-z]+")) { JSONObject o = new JSONObject(); o.put("t", "nav"); o.put("view", v); pushObj(o); }
            String a = i.getAction();
            if (Intent.ACTION_SEND.equals(a) || Intent.ACTION_SEND_MULTIPLE.equals(a)) takeShare(i);
        } catch (Exception e) { /* ignore */ }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        live = this;
        lastPoll = System.currentTimeMillis();
        push("resume");
        if (!cloudPage) theme();
        // the app page itself updates on its own; the app checks for a new version at most every 3 hours when opened
        if (online() && UpdateRules.due(Updates.prefs(this).getLong("checked", 0), System.currentTimeMillis(), UpdateRules.OPEN_CHECK_EVERY)) {
            new Thread(new Runnable() { @Override public void run() { Updates.check(MainActivity.this, false); } }).start();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        try { CookieManager.getInstance().flush(); } catch (Exception e) { /* ignore */ }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (!cloudPage) theme();
    }

    private void theme() {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        js("document.documentElement.setAttribute('data-theme','" + (night ? "dark" : "light") + "')");
    }

    void js(final String code) {
        runOnUiThread(new Runnable() { @Override public void run() { if (web != null) web.evaluateJavascript(code, null); } });
    }

    /** Something shared into the app: a listing link or its text from Rightmove, Zoopla or OnTheMarket, or screenshots. */
    private void takeShare(final Intent i) {
        final String text = i.getStringExtra(Intent.EXTRA_TEXT);
        final String subject = i.getStringExtra(Intent.EXTRA_SUBJECT);
        final ArrayList<Uri> uris = new ArrayList<Uri>();
        if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            ArrayList<Uri> got = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (got != null) uris.addAll(got);
        } else {
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) uris.add(u);
        }
        final String type = i.getType() == null ? "" : i.getType();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    JSONObject d = new JSONObject();
                    if (text != null) d.put("text", text);
                    if (subject != null) d.put("subject", subject);
                    JSONArray imgs = new JSONArray();
                    if (type.startsWith("image")) for (int k = 0; k < uris.size() && k < 8; k++) {
                        try {
                            JSONObject im = new JSONObject();
                            im.put("b64", jpeg(uris.get(k)));
                            im.put("type", "image/jpeg");
                            im.put("name", "screenshot " + (k + 1));
                            imgs.put(im);
                        } catch (Exception e) { /* skip that picture */ }
                    }
                    d.put("images", imgs);
                    JSONObject o = new JSONObject();
                    o.put("t", "shared");
                    o.put("data", d);
                    pushObj(o);
                } catch (Exception e) { toast("Couldn't read what was shared"); }
            }
        }).start();
    }

    /** Another app could share a file:// address pointing at this app's own records; only files outside /data are read. */
    static boolean outside(Uri uri) {
        if (!"file".equals(uri.getScheme())) return true;
        try { String p = new File(uri.getPath()).getCanonicalPath(); return !p.startsWith("/data"); } catch (Exception e) { return false; }
    }

    /** A picture as JPEG base64, at most 1568 px (what Claude reads best), turned the right way up. */
    private String jpeg(Uri uri) throws IOException {
        File src;
        if ("file".equals(uri.getScheme()) && !outside(uri)) throw new IOException("That file can't be read");
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) src = new File(uri.getPath());
        else {
            src = new File(new File(getCacheDir(), "shared"), "picked.jpg");
            File dir = src.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) throw new IOException("Nothing to read");
            OutputStream out = new FileOutputStream(src);
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
        }
        int deg = 0;
        try {
            int o = new android.media.ExifInterface(src.getAbsolutePath()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
            deg = o == android.media.ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == android.media.ExifInterface.ORIENTATION_ROTATE_180 ? 180 : o == android.media.ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (Exception e) { /* no rotation recorded */ }
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(src.getAbsolutePath(), b);
        int sample = 1;
        while (Math.max(b.outWidth, b.outHeight) / (sample * 2) >= 1568) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap bmp = BitmapFactory.decodeFile(src.getAbsolutePath(), o);
        if (bmp == null) throw new IOException("Not a picture");
        float k = Math.min(1f, 1568f / Math.max(bmp.getWidth(), bmp.getHeight()));
        android.graphics.Matrix m = new android.graphics.Matrix();
        if (k < 1f) m.postScale(k, k);
        if (deg != 0) m.postRotate(deg);
        if (k < 1f || deg != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    // ------------------------------------------------------------------ activity results
    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null && !renderGone) web.saveState(out);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK_FILE && fileCallback != null) {
            Uri[] got = null;
            if (result == RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null && clip.getItemCount() > 0) {
                    got = new Uri[clip.getItemCount()];
                    for (int k = 0; k < got.length; k++) got[k] = clip.getItemAt(k).getUri();
                } else if (data.getData() != null) got = new Uri[]{data.getData()};
            }
            fileCallback.onReceiveValue(got);
            fileCallback = null;
            return;
        }
        super.onActivityResult(request, result, data);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] perms, int[] results) {
        if (request == REQ_NOTIFY) push("notify");
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        if (System.currentTimeMillis() - lastPoll < 2500) { push("back"); return; }
        String url = web.getUrl();
        if (cloudPage && url != null && isClaude(url) && !isAuthPath(pathOf(url))) { bounces = 0; openCloud(); return; }
        if (web.canGoBack()) web.goBack(); else finish();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(watcher);
        if (live == this) live = null;
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    // ------------------------------------------------------------------ serving the offline page
    private WebResourceResponse asset(String path) {
        if (path == null || path.equals("/") || path.isEmpty()) path = "/index.html";
        try {
            InputStream in;
            File copy = new File(getFilesDir(), "offline.html");
            if (path.equals("/index.html") && copy.exists() && prefs.getInt("copyBuild", 0) == build()) in = new FileInputStream(copy);
            else in = getAssets().open("www" + path);
            WebResourceResponse r = new WebResourceResponse(mime(path), "UTF-8", in);
            Map<String, String> h = new HashMap<String, String>();
            h.put("Cache-Control", "no-cache");
            r.setResponseHeaders(h);
            return r;
        } catch (IOException e) {
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not found", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        }
    }

    private int build() { return Updates.myCode(this); }

    private static String mime(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".js")) return "text/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".woff2")) return "font/woff2";
        if (p.endsWith(".json")) return "application/json";
        return "application/octet-stream";
    }

    private class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Uri u = req.getUrl();
            if (HOST.equals(u.getHost())) return asset(u.getPath());
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            Uri u = Uri.parse(url);
            String h = u.getHost() == null ? "" : u.getHost();
            if (HOST.equals(h)) return false;
            if (("https".equals(u.getScheme()) || "http".equals(u.getScheme())) && CLAUDE_HOSTS.matcher(h).find() && cloudPage) return false;
            // everything else (listings, GOV.UK, phone numbers, Google sign-in) opens in the right app
            try { startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (ActivityNotFoundException e) { toast("No app can open that link"); }
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            route(url);
            if (!isClaude(url)) theme();
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) { route(url); }

        /**
         * Android 8+: when the system stops WebView's page process (often for memory) or it crashes, the app would close
         * with it. Instead the dead view is thrown away and the screen starts again, as if just opened.
         */
        public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
            Log.add(MainActivity.this, "The page stopped (" + (detail != null && detail.didCrash() ? "crashed" : "closed by Android for memory") + "): reopening");
            renderGone = true;
            ui.removeCallbacks(watcher);
            if (view.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) view.getParent()).removeView(view);
            view.destroy();
            if (view == web) web = null;
            recreate();
            return true;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
            if (req.isForMainFrame() && cloudPage) { toast("No connection to Claude. Opening the offline version."); openLocal(); }
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = cb;
            try {
                String[] accept = params.getAcceptTypes();
                boolean images = false;
                if (accept != null) for (String t : accept) if (t != null && t.startsWith("image")) images = true;
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType(images ? "image/*" : "*/*");
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(Intent.createChooser(pick, images ? "Choose screenshots" : "Choose a file"), PICK_FILE);
            } catch (Exception e) {
                fileCallback = null;
                toast("Couldn't open the file picker");
                return false;
            }
            return true;
        }
    }

    /** Files from claude.ai go to Downloads (signed in, like the page). */
    void download(String url, String ua, String disposition, String mime) {
        if (url == null || !(url.startsWith("https:") || url.startsWith("http:"))) { toast("That file can't be saved from here. Use Copy instead."); return; }
        try {
            String name = URLUtil.guessFileName(url, disposition, mime);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            if (mime != null) r.setMimeType(mime);
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null) r.addRequestHeader("Cookie", cookie);
            if (ua != null) r.addRequestHeader("User-Agent", ua);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
            toast("Downloading " + name + " to Downloads");
        } catch (Exception e) { toast("Couldn't download that file"); }
    }

    private void toast(final String msg) {
        runOnUiThread(new Runnable() { @Override public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show(); } });
    }

    private boolean launch(Intent i) {
        try { startActivity(i); return true; } catch (Exception e) { return false; }
    }

    boolean installed(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------------ small files the page keeps on the phone
    static String readStream(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toString("UTF-8");
    }

    private synchronized String readFile(String name) {
        File f = new File(getFilesDir(), name);
        if (!f.exists()) return null;
        try { return readStream(new FileInputStream(f)); } catch (IOException e) { return null; }
    }

    private synchronized boolean writeFile(String name, String data) {
        try {
            File tmp = new File(getFilesDir(), name + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(data.getBytes("UTF-8"));
            out.close();
            return tmp.renameTo(new File(getFilesDir(), name));
        } catch (IOException e) { return false; }
    }

    /** What the page can ask the phone to do. Runs on WebView's bridge thread. */
    private class Bridge {
        @JavascriptInterface public String platform() { return "android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"; }
        @JavascriptInterface public String version() { return Updates.myName(MainActivity.this); }
        @JavascriptInterface public int versionCode() { return Updates.myCode(MainActivity.this); }

        // ---------------- messages, connection, navigation
        @JavascriptInterface public String poll() { if (!ours() && refuse("poll")) return null;
            lastPoll = System.currentTimeMillis();
            JSONArray a = new JSONArray();
            String s;
            int n = 0;
            while (n < 20 && (s = events.poll()) != null) { try { a.put(new JSONObject(s)); } catch (Exception e) { /* skip */ } n++; }
            return a.toString();
        }
        @JavascriptInterface public String mode() { if (!ours() && refuse("mode")) return null; return cloudPage ? "cloud" : "local"; }
        @JavascriptInterface public String pagePath() { if (!ours() && refuse("pagePath")) return null; return pathOf(currentUrl); }
        @JavascriptInterface public String preferredMode() { if (!ours() && refuse("preferredMode")) return null; return prefs.getString("mode", "cloud"); }
        @JavascriptInterface public boolean online() { if (!ours() && refuse("online")) return false; return MainActivity.this.online(); }
        @JavascriptInterface public void barReport(String s) { if (!ours() && refuse("barReport")) return; if (s != null && s.length() < 300) Log.add(MainActivity.this, "Claude's top bar: " + s); }
        @JavascriptInterface public boolean claudeBarShown() { if (!ours() && refuse("claudeBarShown")) return false; return prefs.getBoolean("claudeBar", false); }
        @JavascriptInterface public void showClaudeBar(boolean show) { if (!ours() && refuse("showClaudeBar")) return;
            prefs.edit().putBoolean("claudeBar", show).apply();
            js(show ? "window.__fhbar&&window.__fhbar.off()" : (barScript() == null ? "0" : barScript()));
        }
        @JavascriptInterface public void goCloud() { if (!ours() && refuse("goCloud")) return; prefs.edit().putString("mode", "cloud").apply(); openCloud(); }
        @JavascriptInterface public void goLocal() { if (!ours() && refuse("goLocal")) return; prefs.edit().putString("mode", "local").apply(); openLocal(); }
        @JavascriptInterface public void finish() { if (!ours() && refuse("finish")) return; runOnUiThread(new Runnable() { @Override public void run() { MainActivity.this.finish(); } }); }
        @JavascriptInterface public void reload() { if (!ours() && refuse("reload")) return; runOnUiThread(new Runnable() { @Override public void run() { if (web != null) web.reload(); } }); }
        @JavascriptInterface public String log() { if (!ours() && refuse("log")) return null; return Log.get(MainActivity.this); }

        // ---------------- records kept on the phone: last synced copy + changes waiting to sync
        @JavascriptInterface public String loadMirror() { if (!ours() && refuse("loadMirror")) return null; return readFile("mirror.json"); }
        @JavascriptInterface public boolean saveMirror(String json) { if (!ours() && refuse("saveMirror")) return false; return json != null && json.length() < 5000000 && writeFile("mirror.json", json); }
        @JavascriptInterface public synchronized String peekOutbox() { if (!ours() && refuse("peekOutbox")) return null; String s = readFile("outbox.json"); return s == null ? "[]" : s; }
        @JavascriptInterface public synchronized boolean outboxPush(String opJson) { if (!ours() && refuse("outboxPush")) return false;
            try {
                String s = readFile("outbox.json");
                JSONArray a = s == null ? new JSONArray() : new JSONArray(s);
                a.put(new JSONObject(opJson));
                return writeFile("outbox.json", a.toString());
            } catch (Exception e) { return false; }
        }
        /** Removes the first n changes once they've been saved to Claude. */
        @JavascriptInterface public synchronized boolean ackOutbox(int n) { if (!ours() && refuse("ackOutbox")) return false;
            try {
                String s = readFile("outbox.json");
                JSONArray a = s == null ? new JSONArray() : new JSONArray(s), rest = new JSONArray();
                for (int i = n; i < a.length(); i++) rest.put(a.get(i));
                return writeFile("outbox.json", rest.toString());
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public String prefGet(String k) { if (!ours() && refuse("prefGet")) return null; return prefs.getString("p:" + k, null); }
        @JavascriptInterface public void prefSet(String k, String v) { if (!ours() && refuse("prefSet")) return;
            if (v == null) prefs.edit().remove("p:" + k).apply(); else prefs.edit().putString("p:" + k, v).apply();
        }

        // ---------------- keeping the offline copy up to date
        @JavascriptInterface public String offlineVersion() { if (!ours() && refuse("offlineVersion")) return null; return prefs.getInt("copyBuild", 0) == build() ? prefs.getString("copyVersion", "") : ""; }
        @JavascriptInterface public boolean saveOfflineCopy(String src, String ver) { if (!ours() && refuse("saveOfflineCopy")) return false;
            if (src == null || src.length() < 20000 || !src.contains("HomeApp") || !src.trim().toLowerCase().startsWith("<!doctype")) return false;
            if (!writeFile("offline.html", src)) return false;
            prefs.edit().putString("copyVersion", ver).putInt("copyBuild", build()).apply();
            Log.add(MainActivity.this, "Offline copy saved: page " + ver);
            return true;
        }

        // ---------------- reminders
        @JavascriptInterface public void setReminders(String json) { if (!ours() && refuse("setReminders")) return; Reminders.save(MainActivity.this, json); }
        @JavascriptInterface public String testReminder() { if (!ours() && refuse("testReminder")) return null; return Reminders.post(MainActivity.this, Reminders.TEST); }
        @JavascriptInterface public boolean notificationsAllowed() { if (!ours() && refuse("notificationsAllowed")) return false; return Reminders.enabled(MainActivity.this); }
        @JavascriptInterface public void requestNotifications() { if (!ours() && refuse("requestNotifications")) return;
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFY);
            else openAppSettings();
        }
        @JavascriptInterface public void openAppSettings() { if (!ours() && refuse("openAppSettings")) return;
            launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }

        // ---------------- updates of the app itself (the page updates on its own)
        @JavascriptInterface public String updateState() { if (!ours() && refuse("updateState")) return null; return Updates.stateJson(MainActivity.this).toString(); }
        @JavascriptInterface public void updateCheck() { if (!ours() && refuse("updateCheck")) return;
            new Thread(new Runnable() { @Override public void run() { Updates.check(MainActivity.this, true); pushUpdateState(); } }).start();
        }
        @JavascriptInterface public void updateInstall() { if (!ours() && refuse("updateInstall")) return;
            new Thread(new Runnable() { @Override public void run() { Updates.install(MainActivity.this, true); pushUpdateState(); } }).start();
        }
        @JavascriptInterface public boolean installAllowed() { if (!ours() && refuse("installAllowed")) return false; return Updates.allowed(MainActivity.this); }
        @JavascriptInterface public void openInstallSettings() { if (!ours() && refuse("openInstallSettings")) return; launch(Updates.allowIntent(MainActivity.this)); }

        // ---------------- Golden Nest, the family's money app on this phone (see Link.java)
        @JavascriptInterface public boolean linkPut(String json) { if (!ours() && refuse("linkPut")) return false; return Link.put(MainActivity.this, json, Updates.myName(MainActivity.this)); }
        @JavascriptInterface public String linkGet() { if (!ours() && refuse("linkGet")) return null; return Link.read(MainActivity.this); }
        @JavascriptInterface public String linkPeerVersion() { if (!ours() && refuse("linkPeerVersion")) return null; return Link.peerVersion(MainActivity.this); }
        @JavascriptInterface public boolean linkOpen() { if (!ours() && refuse("linkOpen")) return false; return Link.open(MainActivity.this); }
        // Safe Keeping, the family's document vault (see Link.java)
        @JavascriptInterface public String linkGetFrom(String pkg) { if (!ours() && refuse("linkGetFrom")) return null; return Link.SK_PKG.equals(pkg) ? Link.readSafe(MainActivity.this) : Link.read(MainActivity.this); }
        // documents sealed for Safe Keeping (see SkOutbox): the page hands over ciphertext only
        @JavascriptInterface public String skOutBegin(String item) { if (!ours() && refuse("skOutBegin")) return null; return SkOutbox.begin(MainActivity.this, item); }
        @JavascriptInterface public boolean skOutPart(String h, String b64) { if (!ours() && refuse("skOutPart")) return false; return SkOutbox.part(MainActivity.this, h, b64); }
        @JavascriptInterface public boolean skOutEnd(String h) { if (!ours() && refuse("skOutEnd")) return false; return SkOutbox.end(MainActivity.this, h); }
        @JavascriptInterface public String skOutList() { if (!ours() && refuse("skOutList")) return null; return SkOutbox.waiting(MainActivity.this); }
        @JavascriptInterface public boolean skOutCancel(String id) { if (!ours() && refuse("skOutCancel")) return false; return SkOutbox.cancel(MainActivity.this, id); }
        @JavascriptInterface public boolean linkOpenApp(String pkg) { if (!ours() && refuse("linkOpenApp")) return false; return Link.openPkg(MainActivity.this, pkg); }

        // ---------------- other apps and links
        @JavascriptInterface public boolean openUrl(String url) { if (!ours() && refuse("openUrl")) return false;
            if (url == null || !(url.startsWith("https://") || url.startsWith("http://") || url.startsWith("tel:") || url.startsWith("mailto:"))) return false;
            return launch(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        @JavascriptInterface public boolean hasApp(String pkg) { if (!ours() && refuse("hasApp")) return false; return installed(pkg); }
        @JavascriptInterface public boolean openApp(String pkg) { if (!ours() && refuse("openApp")) return false;
            Intent go = getPackageManager().getLaunchIntentForPackage(pkg);
            return go != null && launch(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        @JavascriptInterface public boolean copy(String text) { if (!ours() && refuse("copy")) return false;
            try { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Forever Home", text)); return true; } catch (Exception e) { return false; }
        }
        @JavascriptInterface public void share(final String title, final String text) { if (!ours() && refuse("share")) return;
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType("text/plain");
                    i.putExtra(Intent.EXTRA_SUBJECT, title);
                    i.putExtra(Intent.EXTRA_TEXT, text);
                    try { startActivity(Intent.createChooser(i, title)); } catch (Exception e) { toast("No app can share that"); }
                }
            });
        }

        // ---------------- files
        @JavascriptInterface public String saveFile(String name, String type, String data) { if (!ours() && refuse("saveFile")) return null;
            String safe = name.replaceAll("[^A-Za-z0-9._ -]", "_");
            try {
                byte[] bytes = data.getBytes("UTF-8");
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put("_display_name", safe);
                    cv.put("mime_type", type);
                    cv.put("relative_path", Environment.DIRECTORY_DOWNLOADS + "/Forever Home");
                    Uri item = getContentResolver().insert(Uri.parse("content://media/external/downloads"), cv);
                    if (item == null) throw new IOException("Downloads isn't available");
                    OutputStream os = getContentResolver().openOutputStream(item);
                    os.write(bytes);
                    os.close();
                    return "Saved " + safe + " to Downloads › Forever Home";
                }
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) throw new IOException("Storage isn't available");
                FileOutputStream os = new FileOutputStream(new File(dir, safe));
                os.write(bytes);
                os.close();
                return "Saved " + safe + " in the app's Downloads folder";
            } catch (Exception e) {
                return "Couldn't save the file: " + e.getMessage();
            }
        }
    }
}
