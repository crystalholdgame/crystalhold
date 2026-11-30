package com.crystalhold.td;

import android.app.Activity;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.appcheck.FirebaseAppCheck;
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

/**
 * Leaderboard support: an anonymous Firebase sign-in (no account, no personal data) and an App Check token
 * from Play Integrity, so the server only accepts scores from the real app installed from Google Play.
 * The game sends the scores itself (Firestore REST) with these tokens. Also shows Google Play's in-app review.
 */
class Leaderboard {
    private final Activity activity;
    private final MainActivity.JsSink sink;
    private boolean ready;

    Leaderboard(Activity activity, MainActivity.JsSink sink) {
        this.activity = activity;
        this.sink = sink;
        try {
            if (!FirebaseApp.getApps(activity).isEmpty()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance());
                FirebaseAppCheck.getInstance().setTokenAutoRefreshEnabled(true);
                ready = true;
            }
        } catch (Exception e) {
            ready = false;
        }
    }

    void tokens(String cbId) {
        final String id = cbId == null ? "" : cbId.replaceAll("[^A-Za-z0-9]", "");
        if (!ready) { reply(id, "", "", ""); return; }
        try {
            final FirebaseAuth auth = FirebaseAuth.getInstance();
            Task<FirebaseUser> user = auth.getCurrentUser() != null
                    ? Tasks.forResult(auth.getCurrentUser())
                    : auth.signInAnonymously().continueWith(t -> t.getResult().getUser());
            user.continueWithTask(t -> t.getResult().getIdToken(false)).addOnCompleteListener(t1 -> {
                if (!t1.isSuccessful() || t1.getResult() == null || auth.getCurrentUser() == null) { reply(id, "", "", ""); return; }
                final String idToken = t1.getResult().getToken();
                final String uid = auth.getCurrentUser().getUid();
                FirebaseAppCheck.getInstance().getAppCheckToken(false).addOnCompleteListener(t2 -> {
                    String ac = t2.isSuccessful() && t2.getResult() != null ? t2.getResult().getToken() : "";
                    reply(id, uid, idToken, ac);
                });
            });
        } catch (Exception e) {
            reply(id, "", "", "");
        }
    }

    private void reply(String id, String uid, String tok, String ac) {
        sink.js("window.__lbTok&&__lbTok('" + id + "','" + safe(uid) + "','" + safe(tok) + "','" + safe(ac) + "')");
    }

    /** Tokens are base64url / JWT text; anything else is dropped so the JavaScript string stays valid. */
    private static String safe(String s) {
        return s == null ? "" : s.replaceAll("[^A-Za-z0-9._\\-]", "");
    }

    /** Google Play's own rating window inside the game (Google decides if and when it really appears). */
    void askReview() {
        try {
            ReviewManager rm = ReviewManagerFactory.create(activity);
            rm.requestReviewFlow().addOnCompleteListener(task -> {
                if (task.isSuccessful()) rm.launchReviewFlow(activity, task.getResult());
            });
        } catch (Exception ignored) { }
    }
}
