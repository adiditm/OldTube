package com.oldtube.app.auth;

import android.content.Context;
import android.content.SharedPreferences;

import com.oldtube.app.BuildConfig;

/**
 * Persists Google OAuth 2.0 credentials, tokens, user profile, and player preferences.
 */
public class AuthPrefs {

    private static final String PREF_NAME = "oldtube_auth_prefs";

    private static final String KEY_CLIENT_ID = "oauth_client_id";
    private static final String KEY_CLIENT_SECRET = "oauth_client_secret";
    private static final String KEY_ACCESS_TOKEN = "access_token";
    private static final String KEY_REFRESH_TOKEN = "refresh_token";
    private static final String KEY_EXPIRES_AT = "expires_at";

    public static final String AUDIO_LANG_ORIGINAL = "original";
    public static final String AUDIO_LANG_ID = "id";
    public static final String AUDIO_LANG_EN = "en";

    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_USER_EMAIL = "user_email";
    private static final String KEY_USER_AVATAR = "user_avatar";
    private static final String KEY_HISTORY_PAUSED = "history_paused";
    private static final String KEY_PREFERRED_QUALITY = "preferred_quality";
    private static final String KEY_PREFERRED_AUDIO_LANG = "preferred_audio_lang";
    private static final String KEY_KEEP_PLAYING_SCREEN_OFF = "keep_playing_screen_off";

    private final SharedPreferences prefs;

    public AuthPrefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public String getClientId() {
        String saved = prefs.getString(KEY_CLIENT_ID, "");
        if (saved.contains("@")) {
            // Clear mistakenly entered email/password
            prefs.edit().remove(KEY_CLIENT_ID).remove(KEY_CLIENT_SECRET).apply();
            return "";
        }
        if (!saved.isEmpty()) return saved;
        return BuildConfig.DEFAULT_OAUTH_CLIENT_ID != null ? BuildConfig.DEFAULT_OAUTH_CLIENT_ID : "";
    }

    public String getClientSecret() {
        String saved = prefs.getString(KEY_CLIENT_SECRET, "");
        if (!saved.isEmpty()) return saved;
        return BuildConfig.DEFAULT_OAUTH_CLIENT_SECRET != null ? BuildConfig.DEFAULT_OAUTH_CLIENT_SECRET : "";
    }

    public void saveOAuthClient(String clientId, String clientSecret) {
        String id = clientId != null ? clientId.trim() : "";
        String secret = clientSecret != null ? clientSecret.trim() : "";
        if (id.contains("@")) {
            id = "";
            secret = "";
        }
        prefs.edit()
                .putString(KEY_CLIENT_ID, id)
                .putString(KEY_CLIENT_SECRET, secret)
                .apply();
    }

    public boolean hasOAuthClientConfigured() {
        return !getClientId().isEmpty() && !getClientSecret().isEmpty();
    }

    public void saveTokens(String accessToken, String refreshToken, long expiresInSeconds) {
        long expiresAt = System.currentTimeMillis() + Math.max(60L, expiresInSeconds) * 1000L;
        SharedPreferences.Editor ed = prefs.edit()
                .putString(KEY_ACCESS_TOKEN, accessToken != null ? accessToken : "")
                .putLong(KEY_EXPIRES_AT, expiresAt);
        if (refreshToken != null && !refreshToken.isEmpty()) {
            ed.putString(KEY_REFRESH_TOKEN, refreshToken);
        }
        ed.apply();
    }

    public void saveUserProfile(String name, String email, String avatarUrl) {
        prefs.edit()
                .putString(KEY_USER_NAME, name != null ? name : "")
                .putString(KEY_USER_EMAIL, email != null ? email : "")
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

    public String getUserEmail() {
        return prefs.getString(KEY_USER_EMAIL, "");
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
                .remove(KEY_USER_EMAIL)
                .remove(KEY_USER_AVATAR)
                .apply();
    }

    public boolean isHistoryPaused() {
        return prefs.getBoolean(KEY_HISTORY_PAUSED, false);
    }

    public void setHistoryPaused(boolean paused) {
        prefs.edit().putBoolean(KEY_HISTORY_PAUSED, paused).apply();
    }

    public int getPreferredQualityHeight() {
        return prefs.getInt(KEY_PREFERRED_QUALITY, 480);
    }

    public void setPreferredQualityHeight(int height) {
        prefs.edit().putInt(KEY_PREFERRED_QUALITY, height).apply();
    }

    public String getPreferredAudioLang() {
        return prefs.getString(KEY_PREFERRED_AUDIO_LANG, AUDIO_LANG_ORIGINAL);
    }

    public void setPreferredAudioLang(String lang) {
        prefs.edit().putString(KEY_PREFERRED_AUDIO_LANG,
                lang != null && !lang.isEmpty() ? lang : AUDIO_LANG_ORIGINAL).apply();
    }

    public boolean isKeepPlayingScreenOff() {
        return prefs.getBoolean(KEY_KEEP_PLAYING_SCREEN_OFF, false);
    }

    public void setKeepPlayingScreenOff(boolean enabled) {
        prefs.edit().putBoolean(KEY_KEEP_PLAYING_SCREEN_OFF, enabled).apply();
    }
}
