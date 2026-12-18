package com.oldtube.app.spotify;

import android.content.Context;
import android.net.Uri;
import android.util.Base64;

import com.oldtube.app.OldTubeApp;
import com.oldtube.app.R;
import com.oldtube.app.net.NetworkClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Handles Spotify OAuth 2.0 Authorization Code with PKCE over Conscrypt HTTPS.
 */
public class SpotifyAuthManager {

    public static final String REDIRECT_URI = "oldtube://spotify-callback";
    private static final String AUTH_URL = "https://accounts.spotify.com/authorize";
    private static final String TOKEN_URL = "https://accounts.spotify.com/api/token";
    private static final String ME_URL = "https://api.spotify.com/v1/me";

    private static final String SCOPES =
            "user-read-private user-read-email " +
            "playlist-read-private playlist-read-collaborative " +
            "playlist-modify-public playlist-modify-private " +
            "user-library-read " +
            "user-read-playback-state user-modify-playback-state user-read-currently-playing";

    private final SpotifyPrefs prefs;
    private final OkHttpClient client;

    public SpotifyAuthManager(Context context) {
        this.prefs = new SpotifyPrefs(context);
        this.client = NetworkClient.getClient();
    }

    public String buildAuthorizeUrl() throws Exception {
        String clientId = prefs.getClientId();
        if (clientId.isEmpty()) {
            throw new IllegalStateException(OldTubeApp.str(R.string.error_spotify_client_id_empty));
        }
        String verifier = generateCodeVerifier();
        prefs.saveCodeVerifier(verifier);
        String challenge = generateCodeChallenge(verifier);

        HttpUrl url = HttpUrl.parse(AUTH_URL).newBuilder()
                .addQueryParameter("client_id", clientId)
                .addQueryParameter("response_type", "code")
                .addQueryParameter("redirect_uri", REDIRECT_URI)
                .addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("code_challenge", challenge)
                .addQueryParameter("scope", SCOPES)
                .build();
        return url.toString();
    }

    public void exchangeCodeOrUrl(String codeOrUrl) throws Exception {
        String code = extractCode(codeOrUrl);
        if (code.isEmpty()) {
            throw new IOException(OldTubeApp.str(R.string.error_spotify_code_missing));
        }
        String clientId = prefs.getClientId();
        String verifier = prefs.getCodeVerifier();
        if (clientId.isEmpty() || verifier.isEmpty()) {
            throw new IllegalStateException(OldTubeApp.str(R.string.error_spotify_pkce_not_started));
        }

        FormBody body = new FormBody.Builder()
                .add("client_id", clientId)
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", REDIRECT_URI)
                .add("code_verifier", verifier)
                .build();

        Request req = new Request.Builder()
                .url(TOKEN_URL)
                .post(body)
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            JSONObject json = new JSONObject(raw);
            if (!resp.isSuccessful() || !json.has("access_token")) {
                String msg = json.optString("error_description", json.optString("error", "HTTP " + resp.code()));
                throw new IOException(OldTubeApp.str(R.string.error_spotify_login_failed, msg));
            }
            prefs.saveTokens(
                    json.getString("access_token"),
                    json.optString("refresh_token", ""),
                    json.optLong("expires_in", 3600L)
            );
            fetchUserProfileSafe(json.getString("access_token"));
        }
    }

    public synchronized String getValidAccessToken() throws IOException {
        if (!prefs.isLoggedIn()) return "";
        if (!prefs.getAccessToken().isEmpty() && !prefs.isTokenExpired()) {
            return prefs.getAccessToken();
        }
        String refresh = prefs.getRefreshToken();
        if (refresh.isEmpty()) return "";

        FormBody body = new FormBody.Builder()
                .add("client_id", prefs.getClientId())
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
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
                    if ("invalid_grant".equals(json.optString("error", ""))) {
                        prefs.clearSession();
                    }
                    return "";
                }
                String newAccess = json.getString("access_token");
                String newRefresh = json.optString("refresh_token", refresh);
                prefs.saveTokens(newAccess, newRefresh, json.optLong("expires_in", 3600L));
                return newAccess;
            } catch (Exception e) {
                throw new IOException(OldTubeApp.str(R.string.error_spotify_refresh), e);
            }
        }
    }

    public void fetchUserProfileSafe(String token) {
        if (token == null || token.isEmpty()) return;
        Request req = new Request.Builder()
                .url(ME_URL)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();
        try (Response resp = client.newCall(req).execute()) {
            if (resp.isSuccessful() && resp.body() != null) {
                JSONObject json = new JSONObject(resp.body().string());
                String name = json.optString("display_name",
                        json.optString("id", OldTubeApp.str(R.string.default_spotify_user)));
                String product = json.optString("product", "free");
                String avatar = "";
                JSONArray imgs = json.optJSONArray("images");
                if (imgs != null && imgs.length() > 0) {
                    avatar = imgs.getJSONObject(0).optString("url", "");
                }
                prefs.saveProfile(name, product, avatar);
            }
        } catch (Exception ignored) {
        }
    }

    public void logout() {
        prefs.clearSession();
    }

    private static String extractCode(String input) {
        if (input == null) return "";
        String trimmed = input.trim();
        if (trimmed.contains("code=")) {
            Uri uri = Uri.parse(trimmed);
            String code = uri.getQueryParameter("code");
            if (code != null) return code.trim();
        }
        return trimmed;
    }

    private static String generateCodeVerifier() {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
        SecureRandom rng = new SecureRandom();
        StringBuilder sb = new StringBuilder(64);
        for (int i = 0; i < 64; i++) {
            sb.append(chars.charAt(rng.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private static String generateCodeChallenge(String verifier) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(verifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.encodeToString(hash, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }
}
