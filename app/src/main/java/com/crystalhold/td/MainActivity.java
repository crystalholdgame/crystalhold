package com.crystalhold.td;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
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
        }

        /** The menu is on screen: start-up worked. */
        @JavascriptInterface
        public void bootOk() {
            booted = true;
            bootPrefs().edit().putInt("fails", 0).apply();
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
