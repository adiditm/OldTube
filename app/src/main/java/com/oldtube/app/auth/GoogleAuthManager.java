package com.oldtube.app.auth;

import android.content.Context;

import com.oldtube.app.OldTubeApp;
import com.oldtube.app.R;
import com.oldtube.app.net.NetworkClient;

import org.json.JSONObject;

import java.io.IOException;

import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Handles Google OAuth 2.0 Device Code Flow (TVs and Limited Input devices)
 * so Android 4.4 KitKat devices can sign into Google without Play Services or WebView.
 */
public class GoogleAuthManager {

    private static final String DEVICE_CODE_URL = "https://oauth2.googleapis.com/device/code";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo";
    private static final String REVOKE_URL = "https://oauth2.googleapis.com/revoke";

    private static final String SCOPE =
            "https://www.googleapis.com/auth/youtube " +
            "https://www.googleapis.com/auth/userinfo.profile " +
            "https://www.googleapis.com/auth/userinfo.email";

    private final AuthPrefs prefs;
    private final OkHttpClient client;

    public GoogleAuthManager(Context context) {
        this.prefs = new AuthPrefs(context);
        this.client = NetworkClient.getClient();
    }

    public static class DeviceCodeResult {
        public final String deviceCode;
        public final String userCode;
        public final String verificationUrl;
        public final int expiresInSec;
        public final int intervalSec;

        public DeviceCodeResult(String deviceCode, String userCode, String verificationUrl, int expiresInSec, int intervalSec) {
            this.deviceCode = deviceCode;
            this.userCode = userCode;
            this.verificationUrl = verificationUrl;
            this.expiresInSec = expiresInSec;
            this.intervalSec = intervalSec;
        }
    }

    public enum PollStatus {
        SUCCESS,
        PENDING,
        SLOW_DOWN,
        EXPIRED,
        DENIED,
        ERROR
    }

    public static class PollResult {
        public final PollStatus status;
        public final String errorMessage;

        public PollResult(PollStatus status, String errorMessage) {
            this.status = status;
            this.errorMessage = errorMessage;
        }
    }

    public DeviceCodeResult requestDeviceCode() throws Exception {
        String clientId = prefs.getClientId();
        if (clientId.isEmpty()) {
            throw new IllegalStateException(OldTubeApp.str(R.string.error_google_oauth_not_set));
        }

        FormBody body = new FormBody.Builder()
                .add("client_id", clientId)
                .add("scope", SCOPE)
                .build();

        Request req = new Request.Builder()
                .url(DEVICE_CODE_URL)
                .post(body)
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            JSONObject json = new JSONObject(raw);
            if (!resp.isSuccessful()) {
                String desc = json.optString("error_description", json.optString("error", "HTTP " + resp.code()));
                throw new IOException(OldTubeApp.str(R.string.error_google_device_code, desc));
            }

            String verificationUrl = json.optString("verification_url",
                    json.optString("verification_uri", "https://www.google.com/device"));
            return new DeviceCodeResult(
                    json.getString("device_code"),
                    json.getString("user_code"),
                    verificationUrl,
                    json.optInt("expires_in", 1800),
                    Math.max(5, json.optInt("interval", 5))
            );
        }
    }

    public PollResult pollForToken(String deviceCode) throws Exception {
        String clientId = prefs.getClientId();
        String clientSecret = prefs.getClientSecret();

        FormBody body = new FormBody.Builder()
                .add("client_id", clientId)
                .add("client_secret", clientSecret)
                .add("device_code", deviceCode)
                .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                .build();

        Request req = new Request.Builder()
                .url(TOKEN_URL)
                .post(body)
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            JSONObject json = new JSONObject(raw);

            if (resp.isSuccessful() && json.has("access_token")) {
                String accessToken = json.getString("access_token");
                String refreshToken = json.optString("refresh_token", "");
                long expiresIn = json.optLong("expires_in", 3600L);
                prefs.saveTokens(accessToken, refreshToken, expiresIn);
                fetchUserProfileSafe(accessToken);
                return new PollResult(PollStatus.SUCCESS, null);
            }

            String err = json.optString("error", "unknown_error");
            switch (err) {
                case "authorization_pending":
                    return new PollResult(PollStatus.PENDING, null);
                case "slow_down":
                    return new PollResult(PollStatus.SLOW_DOWN, null);
                case "expired_token":
                    return new PollResult(PollStatus.EXPIRED, OldTubeApp.str(R.string.error_google_code_expired));
                case "access_denied":
                    return new PollResult(PollStatus.DENIED, OldTubeApp.str(R.string.error_google_access_denied));
                default:
                    String desc = json.optString("error_description", err);
                    return new PollResult(PollStatus.ERROR, desc);
            }
        }
    }

    public synchronized String getValidAccessToken() throws IOException {
        if (!prefs.isLoggedIn()) {
            return "";
        }
        if (!prefs.getAccessToken().isEmpty() && !prefs.isTokenExpired()) {
            return prefs.getAccessToken();
        }
        String refreshToken = prefs.getRefreshToken();
        if (refreshToken.isEmpty()) {
            return "";
        }
        return refreshAccessToken(refreshToken);
    }

    private String refreshAccessToken(String refreshToken) throws IOException {
        FormBody body = new FormBody.Builder()
                .add("client_id", prefs.getClientId())
                .add("client_secret", prefs.getClientSecret())
                .add("refresh_token", refreshToken)
                .add("grant_type", "refresh_token")
                .build();

        Request req = new Request.Builder()
                .url(TOKEN_URL)
                .post(body)
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            try {
                JSONObject json = new JSONObject(raw);
                if (!resp.isSuccessful() || !json.has("access_token")) {
                    String err = json.optString("error", "");
                    if ("invalid_grant".equals(err)) {
                        prefs.clearSession();
                    }
                    return "";
                }
                String newAccess = json.getString("access_token");
                long expiresIn = json.optLong("expires_in", 3600L);
                prefs.saveTokens(newAccess, refreshToken, expiresIn);
                return newAccess;
            } catch (Exception e) {
                throw new IOException(OldTubeApp.str(R.string.error_google_refresh_token), e);
            }
        }
    }

    public void fetchUserProfileSafe(String accessToken) {
        if (accessToken == null || accessToken.isEmpty()) return;
        Request req = new Request.Builder()
                .url(USERINFO_URL)
                .addHeader("Authorization", "Bearer " + accessToken)
                .get()
                .build();
        try (Response resp = client.newCall(req).execute()) {
            if (resp.isSuccessful() && resp.body() != null) {
                JSONObject json = new JSONObject(resp.body().string());
                prefs.saveUserProfile(
                        json.optString("name", OldTubeApp.str(R.string.default_google_user)),
                        json.optString("email", ""),
                        json.optString("picture", "")
                );
            }
        } catch (Exception ignored) {
        }
    }

    public void logout() {
        String token = prefs.getRefreshToken();
        if (token.isEmpty()) token = prefs.getAccessToken();
        if (!token.isEmpty()) {
            try {
                FormBody body = new FormBody.Builder().add("token", token).build();
                Request req = new Request.Builder().url(REVOKE_URL).post(body).build();
                client.newCall(req).execute().close();
            } catch (Exception ignored) {
            }
        }
        prefs.clearSession();
    }

    /**
     * Parses a Google Cloud downloaded OAuth JSON string (installed or web) and extracts client_id & client_secret.
     */
    public static String[] parseOAuthJson(String jsonText) throws Exception {
        JSONObject root = new JSONObject(jsonText.trim());
        JSONObject inner = root.has("installed") ? root.getJSONObject("installed")
                : (root.has("web") ? root.getJSONObject("web") : root);
        String clientId = inner.getString("client_id");
        String clientSecret = inner.optString("client_secret", "");
        return new String[]{clientId, clientSecret};
    }
}
