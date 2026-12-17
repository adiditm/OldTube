package com.oldtube.app.spotify;

import android.content.Context;

import com.oldtube.app.model.SpotifyDevice;
import com.oldtube.app.model.SpotifyPlaylist;
import com.oldtube.app.model.SpotifyTrack;
import com.oldtube.app.net.NetworkClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Spotify Web API client for track search, user playlists, liked songs,
 * and Spotify Connect playback control.
 */
public class SpotifyApiClient {

    private static final String BASE = "https://api.spotify.com/v1";
    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");

    private final SpotifyAuthManager authManager;
    private final OkHttpClient client;

    public SpotifyApiClient(Context context) {
        this.authManager = new SpotifyAuthManager(context);
        this.client = NetworkClient.getClient();
    }

    public static class PlaybackState {
        public String trackTitle;
        public String artistName;
        public String deviceName;
        public boolean isPlaying;
    }

    private String requireToken() throws IOException {
        String token = authManager.getValidAccessToken();
        if (token.isEmpty()) {
            throw new IOException("Akun Spotify belum terhubung atau sesi berakhir.");
        }
        return token;
    }

    public List<SpotifyTrack> searchTracks(String query) throws Exception {
        String token = requireToken();
        HttpUrl url = HttpUrl.parse(BASE + "/search").newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("type", "track")
                .addQueryParameter("limit", "25")
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException(extractError(resp.code(), raw));
            }
            JSONObject root = new JSONObject(raw);
            JSONArray items = root.getJSONObject("tracks").optJSONArray("items");
            List<SpotifyTrack> list = new ArrayList<>();
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    SpotifyTrack t = parseTrack(items.getJSONObject(i));
                    if (t != null) list.add(t);
                }
            }
            return list;
        }
    }

    public List<SpotifyPlaylist> getMyPlaylists() throws Exception {
        String token = requireToken();
        HttpUrl url = HttpUrl.parse(BASE + "/me/playlists").newBuilder()
                .addQueryParameter("limit", "50")
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException(extractError(resp.code(), raw));
            }
            JSONObject root = new JSONObject(raw);
            JSONArray items = root.optJSONArray("items");
            List<SpotifyPlaylist> list = new ArrayList<>();
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject obj = items.getJSONObject(i);
                    SpotifyPlaylist pl = new SpotifyPlaylist();
                    pl.id = obj.getString("id");
                    pl.uri = obj.optString("uri", "");
                    pl.name = obj.optString("name", "Playlist");
                    JSONObject owner = obj.optJSONObject("owner");
                    pl.ownerName = owner != null ? owner.optString("display_name", "") : "";
                    pl.imageUrl = pickImage(obj.optJSONArray("images"));
                    JSONObject tracksObj = obj.optJSONObject("tracks");
                    pl.trackCount = tracksObj != null ? tracksObj.optInt("total", 0) : 0;
                    list.add(pl);
                }
            }
            return list;
        }
    }

    public List<SpotifyTrack> getLikedTracks() throws Exception {
        String token = requireToken();
        HttpUrl url = HttpUrl.parse(BASE + "/me/tracks").newBuilder()
                .addQueryParameter("limit", "50")
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException(extractError(resp.code(), raw));
            }
            JSONObject root = new JSONObject(raw);
            JSONArray items = root.optJSONArray("items");
            List<SpotifyTrack> list = new ArrayList<>();
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject trackObj = items.getJSONObject(i).optJSONObject("track");
                    SpotifyTrack t = parseTrack(trackObj);
                    if (t != null) list.add(t);
                }
            }
            return list;
        }
    }

    public List<SpotifyTrack> getPlaylistTracks(String playlistId) throws Exception {
        String token = requireToken();
        HttpUrl url = HttpUrl.parse(BASE + "/playlists/" + playlistId + "/tracks").newBuilder()
                .addQueryParameter("limit", "50")
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException(extractError(resp.code(), raw));
            }
            JSONObject root = new JSONObject(raw);
            JSONArray items = root.optJSONArray("items");
            List<SpotifyTrack> list = new ArrayList<>();
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject trackObj = items.getJSONObject(i).optJSONObject("track");
                    SpotifyTrack t = parseTrack(trackObj);
                    if (t != null) list.add(t);
                }
            }
            return list;
        }
    }

    public List<SpotifyDevice> getDevices() throws Exception {
        String token = requireToken();
        Request req = new Request.Builder()
                .url(BASE + "/me/player/devices")
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException(extractError(resp.code(), raw));
            }
            JSONArray arr = new JSONObject(raw).optJSONArray("devices");
            List<SpotifyDevice> list = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    SpotifyDevice d = new SpotifyDevice();
                    d.id = o.optString("id", "");
                    d.name = o.optString("name", "Perangkat Spotify");
                    d.type = o.optString("type", "");
                    d.isActive = o.optBoolean("is_active", false);
                    d.volumePercent = o.optInt("volume_percent", 100);
                    list.add(d);
                }
            }
            return list;
        }
    }

    public PlaybackState getCurrentPlayback() throws Exception {
        String token = requireToken();
        Request req = new Request.Builder()
                .url(BASE + "/me/player")
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            if (resp.code() == 204) {
                return null;
            }
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                return null;
            }
            JSONObject obj = new JSONObject(raw);
            PlaybackState st = new PlaybackState();
            st.isPlaying = obj.optBoolean("is_playing", false);
            JSONObject dev = obj.optJSONObject("device");
            st.deviceName = dev != null ? dev.optString("name", "") : "";
            JSONObject item = obj.optJSONObject("item");
            if (item != null) {
                SpotifyTrack t = parseTrack(item);
                if (t != null) {
                    st.trackTitle = t.title;
                    st.artistName = t.artist;
                }
            }
            return st;
        }
    }

    public void playOnConnect(String deviceId, String contextUri, List<String> trackUris) throws Exception {
        String token = requireToken();
        HttpUrl.Builder ub = HttpUrl.parse(BASE + "/me/player/play").newBuilder();
        if (deviceId != null && !deviceId.isEmpty()) {
            ub.addQueryParameter("device_id", deviceId);
        }
        JSONObject payload = new JSONObject();
        if (contextUri != null && !contextUri.isEmpty()) {
            payload.put("context_uri", contextUri);
        } else if (trackUris != null && !trackUris.isEmpty()) {
            JSONArray uris = new JSONArray();
            for (String u : trackUris) uris.put(u);
            payload.put("uris", uris);
        }

        Request req = new Request.Builder()
                .url(ub.build())
                .addHeader("Authorization", "Bearer " + token)
                .put(RequestBody.create(JSON_TYPE, payload.toString()))
                .build();

        try (Response resp = client.newCall(req).execute()) {
            if (!resp.isSuccessful()) {
                String raw = resp.body() != null ? resp.body().string() : "{}";
                throw new IOException(extractError(resp.code(), raw));
            }
        }
    }

    public void sendPlayerCommand(String method, String endpoint) throws Exception {
        String token = requireToken();
        Request.Builder rb = new Request.Builder()
                .url(BASE + "/me/player/" + endpoint)
                .addHeader("Authorization", "Bearer " + token);
        RequestBody empty = RequestBody.create(null, new byte[0]);
        if ("PUT".equals(method)) rb.put(empty);
        else rb.post(empty);

        try (Response resp = client.newCall(rb.build()).execute()) {
            if (!resp.isSuccessful()) {
                String raw = resp.body() != null ? resp.body().string() : "{}";
                throw new IOException(extractError(resp.code(), raw));
            }
        }
    }

    private static SpotifyTrack parseTrack(JSONObject obj) {
        if (obj == null || !obj.has("id") || obj.isNull("id")) return null;
        SpotifyTrack t = new SpotifyTrack();
        t.id = obj.optString("id", "");
        t.uri = obj.optString("uri", "");
        t.title = obj.optString("name", "Lagu");
        t.durationMs = obj.optLong("duration_ms", 0L);
        t.previewUrl = obj.isNull("preview_url") ? "" : obj.optString("preview_url", "");

        JSONArray artists = obj.optJSONArray("artists");
        StringBuilder sb = new StringBuilder();
        if (artists != null) {
            for (int i = 0; i < artists.length(); i++) {
                JSONObject a = artists.optJSONObject(i);
                if (a != null) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(a.optString("name", ""));
                }
            }
        }
        t.artist = sb.toString();

        JSONObject albumObj = obj.optJSONObject("album");
        if (albumObj != null) {
            t.album = albumObj.optString("name", "");
            t.albumArtUrl = pickImage(albumObj.optJSONArray("images"));
        }
        return t;
    }

    private static String pickImage(JSONArray images) {
        if (images == null || images.length() == 0) return "";
        // Prefer medium (~300px) image to save memory on KitKat
        if (images.length() >= 2) {
            return images.optJSONObject(1).optString("url", "");
        }
        return images.optJSONObject(0).optString("url", "");
    }

    private static String extractError(int code, String raw) {
        try {
            JSONObject obj = new JSONObject(raw);
            if (obj.has("error")) {
                Object err = obj.get("error");
                if (err instanceof JSONObject) {
                    return "Spotify (" + code + "): " + ((JSONObject) err).optString("message", raw);
                }
            }
        } catch (Exception ignored) {
        }
        return "Spotify HTTP " + code;
    }
}
