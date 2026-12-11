package com.crystalhold.td;

import android.app.Application;
import android.webkit.WebView;

/**
 * Only in the CI test variants (r8test, plain), never in release: lets the emulator test reach the game page
 * through Chrome DevTools so it can call the JavaScript bridge from inside the real WebView.
 */
public class TestApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        WebView.setWebContentsDebuggingEnabled(true);
    }
}
