package com.oldtube.app.spotify;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists Spotify OAuth PKCE credentials, tokens, and user profile.
 */
public class SpotifyPrefs {

    private static final String PREF_NAME = "oldtube_spotify_prefs";

    private static final String KEY_CLIENT_ID = "spotify_client_id";
    private static final String KEY_CODE_VERIFIER = "spotify_code_verifier";
    private static final String KEY_ACCESS_TOKEN = "spotify_access_token";
    private static final String KEY_REFRESH_TOKEN = "spotify_refresh_token";
    private static final String KEY_EXPIRES_AT = "spotify_expires_at";
    private static final String KEY_USER_NAME = "spotify_user_name";
    private static final String KEY_USER_PRODUCT = "spotify_user_product";
    private static final String KEY_USER_AVATAR = "spotify_user_avatar";

    private final SharedPreferences prefs;

    public SpotifyPrefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public String getClientId() {
        String saved = prefs.getString(KEY_CLIENT_ID, "");
        if (saved.contains("@")) {
            prefs.edit().remove(KEY_CLIENT_ID).apply();
            return "";
        }
        return saved;
    }

    public void saveClientId(String clientId) {
        String id = clientId != null ? clientId.trim() : "";
        if (id.contains("@")) id = "";
        prefs.edit().putString(KEY_CLIENT_ID, id).apply();
    }

    public boolean hasClientId() {
        return !getClientId().isEmpty();
    }

    public void saveCodeVerifier(String verifier) {
        prefs.edit().putString(KEY_CODE_VERIFIER, verifier).apply();
    }

    public String getCodeVerifier() {
        return prefs.getString(KEY_CODE_VERIFIER, "");
    }

    public void saveTokens(String accessToken, String refreshToken, long expiresInSec) {
        long expiresAt = System.currentTimeMillis() + Math.max(60L, expiresInSec) * 1000L;
        SharedPreferences.Editor ed = prefs.edit()
                .putString(KEY_ACCESS_TOKEN, accessToken != null ? accessToken : "")
                .putLong(KEY_EXPIRES_AT, expiresAt);
        if (refreshToken != null && !refreshToken.isEmpty()) {
            ed.putString(KEY_REFRESH_TOKEN, refreshToken);
        }
        ed.apply();
    }

    public void saveProfile(String name, String product, String avatarUrl) {
        prefs.edit()
                .putString(KEY_USER_NAME, name != null ? name : "Pengguna Spotify")
                .putString(KEY_USER_PRODUCT, product != null ? product : "free")
                .putString(KEY_USER_AVATAR, avatarUrl != null ? avatarUrl : "")
                .apply();
    }

    public String getAccessToken() {
        return prefs.getString(KEY_ACCESS_TOKEN, "");
    }

    public String getRefreshToken() {
        return prefs.getString(KEY_REFRESH_TOKEN, "");
    }

    public long getExpiresAt() {
        return prefs.getLong(KEY_EXPIRES_AT, 0L);
    }

    public boolean isLoggedIn() {
        return !getRefreshToken().isEmpty() || !getAccessToken().isEmpty();
    }

    public boolean isTokenExpired() {
        return System.currentTimeMillis() >= (getExpiresAt() - 60_000L);
    }

    public String getUserName() {
        return prefs.getString(KEY_USER_NAME, "");
    }

    public String getUserProduct() {
        return prefs.getString(KEY_USER_PRODUCT, "free");
    }

    public String getUserAvatar() {
        return prefs.getString(KEY_USER_AVATAR, "");
    }

    public void clearSession() {
        prefs.edit()
                .remove(KEY_ACCESS_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_EXPIRES_AT)
                .remove(KEY_USER_NAME)
                .remove(KEY_USER_PRODUCT)
                .remove(KEY_USER_AVATAR)
                .apply();
    }
}
