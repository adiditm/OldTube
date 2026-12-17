package com.oldtube.app.auth;

import android.content.Context;

import com.oldtube.app.model.PlaylistModel;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.net.NetworkClient;
import com.oldtube.app.util.FormatUtils;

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
 * YouTube Data API v3 client using the signed-in Google OAuth access token.
 */
public class YouTubeApiClient {

    private static final String BASE_URL = "https://www.googleapis.com/youtube/v3";
    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");

    private final GoogleAuthManager authManager;
    private final OkHttpClient client;

    public YouTubeApiClient(Context context) {
        this.authManager = new GoogleAuthManager(context);
        this.client = NetworkClient.getClient();
    }

    private String requireToken() throws IOException {
        String token = authManager.getValidAccessToken();
        if (token.isEmpty()) {
            throw new IOException("Belum login Google atau sesi berakhir.");
        }
        return token;
    }

    public List<PlaylistModel> getMyPlaylists() throws Exception {
        String token = requireToken();
        List<PlaylistModel> result = new ArrayList<>();

        // 1. Try to include "Liked Videos" playlist from user's channel
        try {
            HttpUrl channelUrl = HttpUrl.parse(BASE_URL + "/channels").newBuilder()
                    .addQueryParameter("part", "contentDetails")
                    .addQueryParameter("mine", "true")
                    .build();
            Request chReq = new Request.Builder()
                    .url(channelUrl)
                    .addHeader("Authorization", "Bearer " + token)
                    .get()
                    .build();
            try (Response resp = client.newCall(chReq).execute()) {
                if (resp.isSuccessful() && resp.body() != null) {
                    JSONObject json = new JSONObject(resp.body().string());
                    JSONArray items = json.optJSONArray("items");
                    if (items != null && items.length() > 0) {
                        JSONObject related = items.getJSONObject(0)
                                .optJSONObject("contentDetails")
                                .optJSONObject("relatedPlaylists");
                        if (related != null && related.has("likes")) {
                            String likesId = related.getString("likes");
                            if (!likesId.isEmpty()) {
                                result.add(new PlaylistModel(
                                        likesId,
                                        "Video yang Disukai",
                                        "Playlist otomatis akun Google Anda",
                                        "",
                                        -1,
                                        true
                                ));
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Fetch user's custom YouTube playlists
        HttpUrl url = HttpUrl.parse(BASE_URL + "/playlists").newBuilder()
                .addQueryParameter("part", "snippet,contentDetails")
                .addQueryParameter("mine", "true")
                .addQueryParameter("maxResults", "50")
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException("YouTube API error (" + resp.code() + "): " + extractApiError(raw));
            }
            JSONObject root = new JSONObject(raw);
            JSONArray items = root.optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject obj = items.getJSONObject(i);
                    String id = obj.getString("id");
                    JSONObject snippet = obj.getJSONObject("snippet");
                    String title = snippet.optString("title", "Playlist");
                    String desc = snippet.optString("description", "");
                    String thumb = extractBestThumb(snippet.optJSONObject("thumbnails"));
                    int count = obj.has("contentDetails")
                            ? obj.getJSONObject("contentDetails").optInt("itemCount", 0)
                            : 0;
                    result.add(new PlaylistModel(id, title, desc, thumb, count, true));
                }
            }
        }
        return result;
    }

    public List<VideoItem> getPlaylistVideos(String playlistId) throws Exception {
        String token = requireToken();
        List<VideoItem> videos = new ArrayList<>();

        HttpUrl url = HttpUrl.parse(BASE_URL + "/playlistItems").newBuilder()
                .addQueryParameter("part", "snippet,contentDetails")
                .addQueryParameter("playlistId", playlistId)
                .addQueryParameter("maxResults", "50")
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException("Gagal memuat playlist (" + resp.code() + "): " + extractApiError(raw));
            }
            JSONObject root = new JSONObject(raw);
            JSONArray items = root.optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject obj = items.getJSONObject(i);
                    JSONObject snippet = obj.optJSONObject("snippet");
                    if (snippet == null) continue;
                    JSONObject resourceId = snippet.optJSONObject("resourceId");
                    String videoId = resourceId != null ? resourceId.optString("videoId", "") : "";
                    if (videoId.isEmpty() && obj.has("contentDetails")) {
                        videoId = obj.getJSONObject("contentDetails").optString("videoId", "");
                    }
                    if (videoId.isEmpty()) continue;

                    String title = snippet.optString("title", "Video");
                    if ("Deleted video".equalsIgnoreCase(title) || "Private video".equalsIgnoreCase(title)) {
                        continue;
                    }
                    String channel = snippet.optString("videoOwnerChannelTitle",
                            snippet.optString("channelTitle", ""));
                    String thumb = extractBestThumb(snippet.optJSONObject("thumbnails"));
                    if (thumb.isEmpty()) {
                        thumb = FormatUtils.defaultThumbnail(videoId);
                    }

                    VideoItem v = new VideoItem(videoId, title, channel, thumb, 0);
                    v.remotePlaylistItemId = obj.optString("id", "");
                    videos.add(v);
                }
            }
        }
        return videos;
    }

    public PlaylistModel createPlaylist(String title, String description) throws Exception {
        String token = requireToken();
        JSONObject snippet = new JSONObject();
        snippet.put("title", title);
        snippet.put("description", description != null ? description : "");

        JSONObject status = new JSONObject();
        status.put("privacyStatus", "private");

        JSONObject payload = new JSONObject();
        payload.put("snippet", snippet);
        payload.put("status", status);

        Request req = new Request.Builder()
                .url(BASE_URL + "/playlists?part=snippet,status")
                .addHeader("Authorization", "Bearer " + token)
                .post(RequestBody.create(JSON_TYPE, payload.toString()))
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException("Gagal membuat playlist: " + extractApiError(raw));
            }
            JSONObject obj = new JSONObject(raw);
            return new PlaylistModel(obj.getString("id"), title, description, "", 0, true);
        }
    }

    public void addVideoToPlaylist(String playlistId, String videoId) throws Exception {
        String token = requireToken();
        JSONObject resourceId = new JSONObject();
        resourceId.put("kind", "youtube#video");
        resourceId.put("videoId", videoId);

        JSONObject snippet = new JSONObject();
        snippet.put("playlistId", playlistId);
        snippet.put("resourceId", resourceId);

        JSONObject payload = new JSONObject();
        payload.put("snippet", snippet);

        Request req = new Request.Builder()
                .url(BASE_URL + "/playlistItems?part=snippet")
                .addHeader("Authorization", "Bearer " + token)
                .post(RequestBody.create(JSON_TYPE, payload.toString()))
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException("Gagal menambah ke playlist: " + extractApiError(raw));
            }
        }
    }

    public void removeVideoFromPlaylist(String playlistItemId) throws Exception {
        String token = requireToken();
        HttpUrl url = HttpUrl.parse(BASE_URL + "/playlistItems").newBuilder()
                .addQueryParameter("id", playlistItemId)
                .build();
        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .delete()
                .build();
        try (Response resp = client.newCall(req).execute()) {
            if (!resp.isSuccessful()) {
                String raw = resp.body() != null ? resp.body().string() : "{}";
                throw new IOException("Gagal menghapus item: " + extractApiError(raw));
            }
        }
    }

    private static String extractBestThumb(JSONObject thumbs) {
        if (thumbs == null) return "";
        String[] keys = {"medium", "high", "default", "standard"};
        for (String key : keys) {
            if (thumbs.has(key)) {
                String url = thumbs.optJSONObject(key).optString("url", "");
                if (!url.isEmpty()) return url;
            }
        }
        return "";
    }

    private static String extractApiError(String raw) {
        try {
            JSONObject obj = new JSONObject(raw);
            if (obj.has("error")) {
                return obj.getJSONObject("error").optString("message", raw);
            }
        } catch (Exception ignored) {
        }
        return raw;
    }
}
