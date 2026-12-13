package com.crystalhold.td;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.RequiresApi;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.WebViewAssetLoader;
import com.google.firebase.FirebaseApp;
import com.google.firebase.analytics.FirebaseAnalytics;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;

/**
 * Hosts the game (assets/www) in a full-screen WebView and exposes a small
 * JavaScript bridge, window.AndroidApp, for rewarded/interstitial ads and the
 * "remove ads" purchase.
 */
public class MainActivity extends ComponentActivity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String START_URL = "https://" + HOST + "/assets/www/index.html";

    /* Start-up watchdog. The game page reports each start-up step (bootStep) and, when the menu is up, bootOk.
       If the page makes no progress for BOOT_STALL_MS (frozen, or stuck on a damaged saved state), the app repairs it
       by itself: 1st time clear the web cache and reload, 2nd time also wipe the page's stored data, 3rd time the
       same without restoring the progress copy. After that it leaves the page alone. Slow phones are not touched:
       as long as steps keep arriving, nothing happens. */
    private static final long BOOT_STALL_MS = 60_000, BOOT_TICK_MS = 5_000, BOOT_MAX_MS = 300_000;
    private volatile boolean booted;
    private volatile long lastProgress;
    private volatile int bootStepSeen;
    private long pageStart;
    private final Runnable bootWatch = new Runnable() {
        @Override
        public void run() {
            if (booted || isFinishing() || isDestroyed() || web == null) return;
            long now = SystemClock.elapsedRealtime();
            /* app in the background, or a consent form / ad on top: the page is throttled, not stuck */
            if (!hasWindowFocus()) { lastProgress = now; pageStart = Math.max(pageStart, now - BOOT_MAX_MS / 2); }
            if (now - lastProgress > BOOT_STALL_MS || now - pageStart > BOOT_MAX_MS) recoverBoot();
            else web.postDelayed(this, BOOT_TICK_MS);
        }
    };

    private SharedPreferences bootPrefs() {
        return getSharedPreferences("boot", MODE_PRIVATE);
    }

    /* Start-up crash tracking and safe graphics mode (1.9.4).
       "live" is 1 from a fresh process start until the menu is up (bootOk). If the next fresh start finds it still 1, the last run
       died before the menu: a crash in the phone's graphics driver, or the system killed the game. After such a death at the main
       start-up step (or two in a row), the game starts in safe graphics mode (low quality, no custom shaders). Safe mode stays on until
       the player picks a higher graphics level in the settings (safeOff). The player's progress is never touched. */
    private static boolean launched; // true once this process has started: later onCreate calls only re-create the screen
    private volatile int lastNoted;

    private void logEv(String name, Bundle b) {
        try { if (analytics != null) analytics.logEvent(name, b); } catch (Exception ignored) { }
    }

    /** How the previous process of this app ended, as recorded by Android 11+: {reason, rss in MB, importance, time}. Null on older
        phones or when unknown. The Android 11 classes are only touched inside lastExit30, which never runs on older phones. */
    private long[] lastExit() {
        if (Build.VERSION.SDK_INT < 30) return null;
        try { return lastExit30(); } catch (Exception e) { return null; }
    }

    @RequiresApi(30)
    private long[] lastExit30() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        List<ApplicationExitInfo> l = am == null ? null : am.getHistoricalProcessExitReasons(getPackageName(), 0, 1);
        if (l == null || l.isEmpty()) return null;
        ApplicationExitInfo x = l.get(0);
        return new long[]{x.getReason(), x.getRss() / 1024, x.getImportance(), x.getTimestamp()};
    }

    private void noteLaunch() {
        if (launched) return;
        launched = true;
        try {
            SharedPreferences p = bootPrefs();
            int deaths = p.getInt("deaths", 0), last = p.getInt("laststep", 0), safe = p.getInt("safe", 0);
            long[] x = lastExit();
            int why = x == null ? -1 : (int) x[0];
            // 1 = the game closed itself, 10 and 11 = the player closed it: not a crash
            if (p.getInt("live", 0) == 1 && why != 1 && why != 10 && why != 11) {
                deaths++;
                Bundle b = new Bundle();
                b.putLong("n", deaths);
                b.putLong("step", last);
                b.putLong("why", why);
                if (x != null) b.putLong("rss_mb", x[1]);
                logEv("boot_dead", b);
                if (safe == 0 && (deaths >= 2 || last >= 4)) {
                    safe = 1;
                    Bundle s = new Bundle();
                    s.putString("why", "dead");
                    logEv("safe_on", s);
                }
            }
            p.edit().putInt("live", 1).putInt("laststep", 0).putInt("deaths", deaths).putInt("safe", safe).commit();
            // other kinds of endings (crash, native crash, not responding, out of memory), also after the menu was up
            if (x != null && x[3] > p.getLong("exitts", 0)) {
                p.edit().putLong("exitts", x[3]).apply();
                if (why == 2 || why == 3 || why == 4 || why == 5 || why == 6 || why == 7 || why == 9) {
                    Bundle b = new Bundle();
                    b.putLong("why", why);
                    b.putLong("rss_mb", x[1]);
                    b.putLong("imp", x[2]);
                    logEv("last_exit", b);
                }
            }
        } catch (Exception ignored) { }
    }

    private boolean safeOn() {
        return bootPrefs().getInt("safe", 0) == 1;
    }

    private void setSafe(boolean on, String why) {
        SharedPreferences p = bootPrefs();
        if ((p.getInt("safe", 0) == 1) == on) return;
        p.edit().putInt("safe", on ? 1 : 0).putInt("deaths", 0).commit();
        Bundle b = new Bundle();
        b.putString("why", why);
        logEv(on ? "safe_on" : "safe_off", b);
    }

    private void armBootWatch() {
        booted = false;
        pageStart = lastProgress = SystemClock.elapsedRealtime();
        bootStepSeen = 0;
        web.removeCallbacks(bootWatch);
        web.postDelayed(bootWatch, BOOT_TICK_MS);
    }

    private void recoverBoot() {
        int fails = bootPrefs().getInt("fails", 0);
        if (fails >= 3) return;
        bootPrefs().edit().putInt("fails", fails + 1).apply();
        try {
            if (analytics != null) {
                Bundle b = new Bundle();
                b.putLong("stage", fails + 1);
                b.putLong("step", bootStepSeen);
                analytics.logEvent("boot_wd", b);
            }
        } catch (Exception ignored) { }
        // a page that froze before the menu: the graphics driver is the usual cause, so the reload starts in safe graphics mode
        try { setSafe(true, "stall"); } catch (Exception ignored) { }
        try {
            web.stopLoading();
            web.clearCache(true);
            // the web storage holds the player's progress: only clear it when a copy exists to restore it
            if (fails >= 1 && hasCopy()) WebStorage.getInstance().deleteAllData();
        } catch (Exception ignored) { }
        armBootWatch();
        web.loadUrl(START_URL);
    }

    /** The progress copy lives in the app's files folder: Android's cloud backup keeps it (the WebView profile is excluded),
        so a reinstall or a new phone brings the progress back. */
    private File saveCopyFile() {
        return new File(getFilesDir(), "save.json");
    }

    /** Copy written by 1.9.2 (outside backup); still read once, then replaced. */
    private File legacyCopyFile() {
        return new File(getNoBackupFilesDir(), "save.json");
    }

    private boolean hasCopy() {
        try { File f = saveCopyFile(); if (f.exists() && f.length() > 2) return true; File l = legacyCopyFile(); return l.exists() && l.length() > 2; }
        catch (Exception e) { return false; }
    }

    private WebView web;
    private AdsManager ads;
    private BillingManager billing;
    private FirebaseAnalytics analytics;
    private Leaderboard leaderboard;
    private AppUpdates updates;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try { if (!FirebaseApp.getApps(this).isEmpty() || FirebaseApp.initializeApp(this) != null) analytics = FirebaseAnalytics.getInstance(this); } catch (Exception e) { analytics = null; }
        noteLaunch();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#15100B"));
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                lastProgress = SystemClock.elapsedRealtime();
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            /** The WebView's drawing process died (out of memory, or a crash in the graphics driver). Without this handler Android
                closes the whole app with "keeps stopping". Instead: note it, switch on safe graphics mode if it happened before the
                menu, and rebuild the screen in a fresh WebView. After 3 deaths in a row it stops and closes the app quietly. */
            @RequiresApi(Build.VERSION_CODES.O)
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                try {
                    SharedPreferences p = bootPrefs();
                    int n = p.getInt("rgone", 0) + 1;
                    p.edit().putInt("rgone", n).commit();
                    Bundle b = new Bundle();
                    b.putLong("crash", detail != null && detail.didCrash() ? 1 : 0);
                    b.putLong("step", bootStepSeen);
                    b.putLong("booted", booted ? 1 : 0);
                    b.putLong("n", n);
                    logEv("render_gone", b);
                    if (!booted) setSafe(true, "render");
                    // the dead WebView must not be used any more: detach and destroy it, then build the screen again
                    WebView dead = web;
                    web = null;
                    if (dead != null) {
                        try { if (dead.getParent() instanceof ViewGroup) ((ViewGroup) dead.getParent()).removeView(dead); } catch (Exception ignored) { }
                        try { dead.removeJavascriptInterface("AndroidApp"); } catch (Exception ignored) { }
                        try { dead.destroy(); } catch (Exception ignored) { }
                    }
                    if (n <= 3 && !isFinishing() && !isDestroyed()) recreate();
                    else finish();
                } catch (Exception e) {
                    finish();
                }
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (HOST.equals(uri.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        setContentView(web);
        hideSystemBars();
        web.loadUrl(START_URL);
        armBootWatch();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (web == null) {
                    finish();
                    return;
                }
                web.evaluateJavascript("(window.__appBack&&window.__appBack())?'1':'0'", value -> {
                    if (value == null || !value.contains("1")) finish();
                });
            }
        });

        billing = new BillingManager(this, this::js);
        ads = new AdsManager(this, this::js, () -> billing.isAdFree());
        leaderboard = new Leaderboard(this, this::js);
        updates = new AppUpdates(this, this::js);
        web.postDelayed(() -> { if (updates != null && !isFinishing()) updates.check(); }, 6000);
        /* start the ads (consent check + SDK) a little after the game page has begun loading, so the first
           seconds - when the phone is busiest - are not shared with the ads SDK */
        web.postDelayed(() -> { if (ads != null && !isFinishing()) ads.start(); }, 2500);
    }

    /** Runs JavaScript in the game page on the UI thread. */
    void js(String code) {
        runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript(code, null);
        });
    }

    private void hideSystemBars() {
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onPause() {
        if (web != null) {
            web.evaluateJavascript("window.__appPause&&window.__appPause()", null);
            web.onPause(); // stop drawing while the game is not on screen
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        hideSystemBars();
        if (billing != null) billing.refresh();
        if (updates != null) updates.resume();
    }

    @Override
    protected void onDestroy() {
        if (billing != null) billing.destroy();
        if (updates != null) updates.destroy();
        if (web != null) {
            web.removeJavascriptInterface("AndroidApp");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Methods callable from the game as window.AndroidApp.xxx(). They run on a background thread. */
    private class Bridge {
        @JavascriptInterface
        public boolean isAdFree() {
            return billing != null && billing.isAdFree();
        }

        @JavascriptInterface
        public String removeAdsPrice() {
            return billing != null ? billing.price() : "";
        }

        @JavascriptInterface
        public void rewarded(String tag) {
            runOnUiThread(() -> ads.showRewarded(tag));
        }

        @JavascriptInterface
        public void interstitial() {
            runOnUiThread(() -> ads.showInterstitial());
        }

        @JavascriptInterface
        public void gameMuted(boolean muted) {
            if (ads != null) ads.setGameMuted(muted);
        }

        @JavascriptInterface
        public void buyRemoveAds() {
            runOnUiThread(() -> billing.buyRemoveAds());
        }

        @JavascriptInterface
        public void buy(String productId) {
            runOnUiThread(() -> billing.buy(productId));
        }

        @JavascriptInterface
        public String prices() {
            return billing != null ? billing.pricesJson() : "{}";
        }

        /** Running store discounts as JSON, e.g. {"gems_s":{"pct":50,"was":"$1.99"}}; "{}" when there are none. */
        @JavascriptInterface
        public String sales() {
            return billing != null ? billing.salesJson() : "{}";
        }

        @JavascriptInterface
        public String owned() {
            return billing != null ? billing.ownedJson() : "[]";
        }

        @JavascriptInterface
        public int takeGems() {
            return billing != null ? billing.takeGems() : 0;
        }

        @JavascriptInterface
        public boolean privacyRequired() {
            return ads != null && ads.privacyOptionsRequired();
        }

        /** Start-up progress from the page (1..6). Proves the page is alive. */
        @JavascriptInterface
        public void bootStep(int n) {
            bootStepSeen = n;
            lastProgress = SystemClock.elapsedRealtime();
            // kept on disk (only when it changes, 6 times at most) so a crash can be traced to the step it happened in
            if (n != lastNoted) {
                lastNoted = n;
                try { bootPrefs().edit().putInt("laststep", n).commit(); } catch (Exception ignored) { }
            }
        }

        /** The menu is on screen: start-up worked. */
        @JavascriptInterface
        public void bootOk() {
            booted = true;
            bootPrefs().edit().putInt("fails", 0).putInt("live", 0).putInt("deaths", 0).putInt("rgone", 0).apply();
        }

        /** True when the game must start in safe graphics mode (it crashed or froze while starting before). */
        @JavascriptInterface
        public boolean safeMode() {
            return safeOn();
        }

        /** The player chose a higher graphics level: leave safe mode. If the phone crashes again, it comes back by itself. */
        @JavascriptInterface
        public void safeOff() {
            setSafe(false, "player");
        }

        /** A short technical line for the loading screen, so a stuck start can be reported with a screenshot. */
        @JavascriptInterface
        public String diag() {
            try {
                SharedPreferences p = bootPrefs();
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                if (am != null) am.getMemoryInfo(mi);
                return "v" + getPackageManager().getPackageInfo(getPackageName(), 0).versionName
                        + " step " + bootStepSeen + " dead " + p.getInt("deaths", 0) + " gone " + p.getInt("rgone", 0)
                        + " safe " + p.getInt("safe", 0) + " api " + Build.VERSION.SDK_INT + " ram " + (mi.totalMem >> 20) + "MB";
            } catch (Exception e) { return ""; }
        }

        /** A copy of the player's save, kept outside the web storage, so a repair of the page's data (or a reinstall,
            through Android's cloud backup) does not cost the progress. An empty text deletes the copy. */
        @JavascriptInterface
        public void saveCopy(String json) {
            try {
                File f = saveCopyFile();
                if (json == null || json.length() < 2) { f.delete(); legacyCopyFile().delete(); return; }
                if (json.length() > 400_000) return;
                File t = new File(f.getPath() + ".tmp");
                try (FileOutputStream o = new FileOutputStream(t)) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
                if (!t.renameTo(f)) { f.delete(); t.renameTo(f); }
                legacyCopyFile().delete();
            } catch (Exception ignored) { }
        }

        /** The saved copy, or "" when there is none. */
        @JavascriptInterface
        public String loadCopy() {
            try {
                File f = saveCopyFile();
                if (!f.exists()) f = legacyCopyFile();
                if (!f.exists() || f.length() > 400_000) return "";
                byte[] b = new byte[(int) f.length()];
                try (FileInputStream in = new FileInputStream(f)) { int n = 0, r; while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r; }
                return new String(b, StandardCharsets.UTF_8);
            } catch (Exception e) { return ""; }
        }

        /** "Repair game", second tap: empty the WebView's cache (never the saved progress). */
        @JavascriptInterface
        public void clearWebCache() {
            runOnUiThread(() -> { try { web.clearCache(true); } catch (Exception ignored) { } });
        }

        /** Anonymous gameplay statistics (level results) - no personal data. */
        @JavascriptInterface
        public void logEvent(String name, String json) {
            if (analytics == null) return;
            try {
                Bundle b = new Bundle();
                JSONObject o = new JSONObject(json);
                for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String k = it.next(); Object v = o.get(k);
                    if (v instanceof Integer || v instanceof Long) b.putLong(k, ((Number) v).longValue());
                    else if (v instanceof Number) b.putDouble(k, ((Number) v).doubleValue());
                    else if (v instanceof Boolean) b.putLong(k, ((Boolean) v) ? 1 : 0);
                    else b.putString(k, String.valueOf(v));
                }
                analytics.logEvent(name, b);
            } catch (Exception ignored) { }
        }

        /** Tokens for the leaderboard; the answer comes back as window.__lbTok(id, uid, idToken, appCheckToken). */
        @JavascriptInterface
        public void lbTokens(String cbId) {
            if (leaderboard != null) leaderboard.tokens(cbId);
        }

        @JavascriptInterface
        public void requestReview() {
            runOnUiThread(() -> { if (leaderboard != null) leaderboard.askReview(); });
        }

        /** Country of the mobile network (or SIM), e.g. "NO"; "" if unknown (Wi-Fi-only tablets). Used only for the leaderboard flag. */
        @JavascriptInterface
        public String country() {
            try {
                android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);
                String c = tm != null ? tm.getNetworkCountryIso() : null;
                if (c == null || c.length() != 2) c = tm != null ? tm.getSimCountryIso() : null;
                if (c == null || c.length() != 2) c = java.util.Locale.getDefault().getCountry();
                return c == null ? "" : c.toUpperCase(java.util.Locale.ROOT);
            } catch (Exception e) {
                return "";
            }
        }

        /** "Update ready - tap to restart" was tapped. */
        @JavascriptInterface
        public void completeUpdate() {
            runOnUiThread(() -> { if (updates != null) updates.complete(); });
        }

        @JavascriptInterface
        public void privacyOptions() {
            runOnUiThread(() -> ads.showPrivacyOptions());
        }
    }

    /** Small functional interfaces shared by the managers. */
    interface JsSink {
        void js(String code);
    }

    interface AdFreeCheck {
        boolean isAdFree();
    }

    static String quote(String s) {
        if (s == null) return "''";
        StringBuilder b = new StringBuilder("'");
        for (char ch : s.toCharArray()) {
            if (ch == '\'' || ch == '\\') b.append('\\').append(ch);
            else if (ch == '\n' || ch == '\r') b.append(' ');
            else if (ch == '<' || ch == '>') b.append(' ');
            else b.append(ch);
        }
        return b.append("'").toString();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        View v = getWindow().getDecorView();
        v.post(this::hideSystemBars);
    }
}
