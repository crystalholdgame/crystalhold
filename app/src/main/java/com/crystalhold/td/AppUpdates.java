package com.crystalhold.td;

import android.content.SharedPreferences;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;

/**
 * Google Play in-app updates (flexible): when a newer version is on Google Play, Play shows its own small
 * "Update?" window; the download runs in the background while the player keeps playing, and the game then
 * shows a small "Update ready - tap to restart" button. Asked at most once a day.
 */
class AppUpdates {
    private static final long DAY = 24L * 3600 * 1000;
    private final ComponentActivity activity;
    private final MainActivity.JsSink sink;
    private final SharedPreferences prefs;
    private final ActivityResultLauncher<IntentSenderRequest> launcher;
    private AppUpdateManager manager;
    private final InstallStateUpdatedListener listener = state -> {
        if (state.installStatus() == InstallStatus.DOWNLOADED) ready();
    };

    AppUpdates(ComponentActivity activity, MainActivity.JsSink sink) {
        this.activity = activity;
        this.sink = sink;
        this.prefs = activity.getSharedPreferences("updates", ComponentActivity.MODE_PRIVATE);
        // must be registered before the activity is started
        this.launcher = activity.registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), r -> { });
        try {
            manager = AppUpdateManagerFactory.create(activity);
            manager.registerListener(listener);
        } catch (Exception e) {
            manager = null;
        }
    }

    /** Called a few seconds after start: offer the update if there is one (once a day at most). */
    void check() {
        if (manager == null) return;
        try {
            manager.getAppUpdateInfo().addOnSuccessListener(info -> {
                if (info.installStatus() == InstallStatus.DOWNLOADED) { ready(); return; }
                if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return;
                if (!info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) return;
                long now = System.currentTimeMillis();
                if (now - prefs.getLong("asked", 0) < DAY) return;
                prefs.edit().putLong("asked", now).apply();
                start(info);
            });
        } catch (Exception ignored) { }
    }

    /** When the player comes back to the game: a finished download still waiting to be installed shows the button again. */
    void resume() {
        if (manager == null) return;
        try {
            manager.getAppUpdateInfo().addOnSuccessListener(info -> {
                if (info.installStatus() == InstallStatus.DOWNLOADED) ready();
            });
        } catch (Exception ignored) { }
    }

    private void start(AppUpdateInfo info) {
        try {
            manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build());
        } catch (Exception ignored) { }
    }

    private void ready() {
        sink.js("window.__updReady&&__updReady()");
    }

    /** The player tapped "restart": Play installs the downloaded version and reopens the game. */
    void complete() {
        try { if (manager != null) manager.completeUpdate(); } catch (Exception ignored) { }
    }

    void destroy() {
        try { if (manager != null) manager.unregisterListener(listener); } catch (Exception ignored) { }
    }
}
