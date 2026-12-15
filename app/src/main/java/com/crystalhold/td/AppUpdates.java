package com.crystalhold.td;

import android.app.Activity;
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
 *
 * Required update (1.9.9): when a player has been on an old version for FORCE_AFTER_DAYS days while a newer one was
 * available, or when the release was marked priority 4-5 in Play, Play's full-screen "immediate" update is used instead:
 * the game does not start until the update is installed. Declining closes the game. Both rules are Play's own data,
 * nothing here can be switched on from inside the game.
 */
class AppUpdates {
    private static final long DAY = 24L * 3600 * 1000;
    private static final int FORCE_AFTER_DAYS = 30; // an available update that was ignored this long becomes required
    private static final int FORCE_PRIORITY = 4;    // Play update priority 0-5 (set when the release is published)
    private boolean forcing;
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
        this.launcher = activity.registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), r -> {
            // required update: the player declined or it failed -> close the game (it must not be played on the old version)
            if (forcing && r.getResultCode() != Activity.RESULT_OK) {
                forcing = false;
                try { activity.finishAffinity(); } catch (Exception ignored) { }
            }
        });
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
                if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) { startRequired(info); return; }
                if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return;
                if (mustUpdate(info) && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) { startRequired(info); return; }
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
                // a required update that was started and interrupted (the player left the game or Play) must be finished
                else if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) startRequired(info);
            });
        } catch (Exception ignored) { }
    }

    private static boolean mustUpdate(AppUpdateInfo info) {
        Integer days = info.clientVersionStalenessDays();
        return info.updatePriority() >= FORCE_PRIORITY || (days != null && days >= FORCE_AFTER_DAYS);
    }

    private void startRequired(AppUpdateInfo info) {
        try {
            forcing = true;
            manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build());
        } catch (Exception e) { forcing = false; }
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
