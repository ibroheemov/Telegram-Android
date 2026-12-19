package org.telegram.jamgram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

public final class JamgramSession {

    private static final String PREFS = "jamgram_session";

    private JamgramSession() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized void save(String access, String refresh, int expiresInSeconds, long userId) {
        prefs().edit()
                .putString("access", access)
                .putString("refresh", refresh)
                .putLong("access_expires_at", System.currentTimeMillis() + expiresInSeconds * 1000L)
                .putLong("user_id", userId)
                .apply();
    }

    public static synchronized void saveTokens(String access, String refresh, int expiresInSeconds) {
        prefs().edit()
                .putString("access", access)
                .putString("refresh", refresh)
                .putLong("access_expires_at", System.currentTimeMillis() + expiresInSeconds * 1000L)
                .apply();
    }

    /** Whether the signed-in account is the admin. Only decides what the app shows; the server checks every request. */
    public static boolean isAdmin() {
        return isLoggedIn() && prefs().getBoolean("admin", false);
    }

    public static synchronized void setAdmin(boolean admin) {
        prefs().edit().putBoolean("admin", admin).apply();
    }

    public static synchronized void clear() {
        prefs().edit().clear().apply();
    }

    public static String accessToken() {
        return prefs().getString("access", null);
    }

    public static String refreshToken() {
        return prefs().getString("refresh", null);
    }

    public static long accessExpiresAt() {
        return prefs().getLong("access_expires_at", 0);
    }

    public static long userId() {
        return prefs().getLong("user_id", 0);
    }

    public static boolean isLoggedIn() {
        return refreshToken() != null && userId() != 0;
    }
}
