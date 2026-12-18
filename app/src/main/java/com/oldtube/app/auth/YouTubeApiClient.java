package com.oldtube.app.auth;

import android.content.Context;

import com.oldtube.app.OldTubeApp;
import com.oldtube.app.R;
import com.oldtube.app.model.PlaylistModel;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.net.NetworkClient;
import com.oldtube.app.util.FormatUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    private static final Pattern ISO_DURATION_PATTERN =
            Pattern.compile("PT(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?");

    private final GoogleAuthManager authManager;
    private final OkHttpClient client;

    public YouTubeApiClient(Context context) {
        this.authManager = new GoogleAuthManager(context);
        this.client = NetworkClient.getClient();
    }

    private String requireToken() throws IOException {
        String token = authManager.getValidAccessToken();
        if (token.isEmpty()) {
            throw new IOException(OldTubeApp.str(R.string.error_google_not_logged_in));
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
                                        OldTubeApp.str(R.string.liked_videos_playlist),
                                        OldTubeApp.str(R.string.liked_videos_desc),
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
                    JSONObject cd = obj.optJSONObject("contentDetails");
                    String pubAt = cd != null ? cd.optString("videoPublishedAt", "") : "";
                    if (pubAt.isEmpty()) {
                        pubAt = snippet.optString("publishedAt", "");
                    }
                    v.uploadDate = pubAt;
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
                throw new IOException(OldTubeApp.str(R.string.error_yt_create_playlist, extractApiError(raw)));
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
                throw new IOException(OldTubeApp.str(R.string.error_yt_add_playlist, extractApiError(raw)));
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
                throw new IOException(OldTubeApp.str(R.string.error_yt_remove_playlist, extractApiError(raw)));
            }
        }
    }

    public List<VideoItem> getSubscriptionFeed(int maxChannels, int videosPerChannel) throws Exception {
        String token = requireToken();

        // 1. Fetch user's subscribed channel IDs (1 quota unit)
        HttpUrl subUrl = HttpUrl.parse(BASE_URL + "/subscriptions").newBuilder()
                .addQueryParameter("part", "snippet")
                .addQueryParameter("mine", "true")
                .addQueryParameter("maxResults", "25")
                .addQueryParameter("order", "relevance")
                .build();

        List<String> channelIds = new ArrayList<>();
        Request subReq = new Request.Builder()
                .url(subUrl)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(subReq).execute()) {
            String raw = resp.body() != null ? resp.body().string() : "{}";
            if (!resp.isSuccessful()) {
                throw new IOException("Subscriptions error (" + resp.code() + "): " + extractApiError(raw));
            }
            JSONArray items = new JSONObject(raw).optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject snip = items.getJSONObject(i).optJSONObject("snippet");
                    if (snip == null) continue;
                    JSONObject resId = snip.optJSONObject("resourceId");
                    if (resId != null) {
                        String cid = resId.optString("channelId", "");
                        if (!cid.isEmpty()) channelIds.add(cid);
                    }
                }
            }
        }

        if (channelIds.isEmpty()) {
            return new ArrayList<>();
        }

        // 2. Batch-resolve each channel's "uploads" playlist ID (1 quota unit total)
        StringBuilder joinedIds = new StringBuilder();
        for (int i = 0; i < channelIds.size(); i++) {
            if (i > 0) joinedIds.append(",");
            joinedIds.append(channelIds.get(i));
        }
        HttpUrl chUrl = HttpUrl.parse(BASE_URL + "/channels").newBuilder()
                .addQueryParameter("part", "contentDetails")
                .addQueryParameter("id", joinedIds.toString())
                .addQueryParameter("maxResults", "25")
                .build();

        List<String> uploadPlaylistIds = new ArrayList<>();
        Request chReq = new Request.Builder()
                .url(chUrl)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(chReq).execute()) {
            if (resp.isSuccessful() && resp.body() != null) {
                JSONArray items = new JSONObject(resp.body().string()).optJSONArray("items");
                if (items != null) {
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject cd = items.getJSONObject(i).optJSONObject("contentDetails");
                        if (cd == null) continue;
                        JSONObject rel = cd.optJSONObject("relatedPlaylists");
                        if (rel != null) {
                            String upId = rel.optString("uploads", "");
                            if (!upId.isEmpty()) uploadPlaylistIds.add(upId);
                        }
                    }
                }
            }
        }

        // 3. Fetch latest uploads from top subscribed channels (~1 quota unit per channel)
        int limit = Math.min(maxChannels, uploadPlaylistIds.size());
        List<VideoItem> feed = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            String upId = uploadPlaylistIds.get(i);
            try {
                HttpUrl plUrl = HttpUrl.parse(BASE_URL + "/playlistItems").newBuilder()
                        .addQueryParameter("part", "snippet,contentDetails")
                        .addQueryParameter("playlistId", upId)
                        .addQueryParameter("maxResults", String.valueOf(videosPerChannel))
                        .build();
                Request plReq = new Request.Builder()
                        .url(plUrl)
                        .addHeader("Authorization", "Bearer " + token)
                        .get()
                        .build();
                try (Response resp = client.newCall(plReq).execute()) {
                    if (!resp.isSuccessful() || resp.body() == null) continue;
                    JSONArray items = new JSONObject(resp.body().string()).optJSONArray("items");
                    if (items == null) continue;
                    for (int j = 0; j < items.length(); j++) {
                        JSONObject obj = items.getJSONObject(j);
                        JSONObject snip = obj.optJSONObject("snippet");
                        if (snip == null) continue;
                        JSONObject resId = snip.optJSONObject("resourceId");
                        String videoId = resId != null ? resId.optString("videoId", "") : "";
                        if (videoId.isEmpty()) continue;

                        String title = snip.optString("title", "Video");
                        String channel = snip.optString("channelTitle", "");
                        String thumb = extractBestThumb(snip.optJSONObject("thumbnails"));
                        if (thumb.isEmpty()) thumb = FormatUtils.defaultThumbnail(videoId);

                        VideoItem v = new VideoItem(videoId, title, channel, thumb, 0);
                        v.uploadDate = snip.optString("publishedAt", "");
                        feed.add(v);
                    }
                }
            } catch (Exception ignored) {
            }
        }

        // Sort newest publishedAt first
        Collections.sort(feed, new Comparator<VideoItem>() {
            @Override
            public int compare(VideoItem a, VideoItem b) {
                String da = a.uploadDate != null ? a.uploadDate : "";
                String db = b.uploadDate != null ? b.uploadDate : "";
                return db.compareTo(da);
            }
        });
        return feed;
    }

    public List<VideoItem> getLikedVideos(int maxResults) throws Exception {
        String token = requireToken();
        List<VideoItem> videos = new ArrayList<>();
        HttpUrl url = HttpUrl.parse(BASE_URL + "/videos").newBuilder()
                .addQueryParameter("part", "snippet,contentDetails,statistics")
                .addQueryParameter("myRating", "like")
                .addQueryParameter("maxResults", String.valueOf(maxResults))
                .build();

        Request req = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + token)
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) {
                return videos;
            }
            JSONArray items = new JSONObject(resp.body().string()).optJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject obj = items.getJSONObject(i);
                    String videoId = obj.optString("id", "");
                    if (videoId.isEmpty()) continue;
                    JSONObject snip = obj.optJSONObject("snippet");
                    if (snip == null) continue;
                    String title = snip.optString("title", "Video");
                    String channel = snip.optString("channelTitle", "");
                    String thumb = extractBestThumb(snip.optJSONObject("thumbnails"));
                    if (thumb.isEmpty()) thumb = FormatUtils.defaultThumbnail(videoId);

                    long dur = 0;
                    JSONObject cd = obj.optJSONObject("contentDetails");
                    if (cd != null) dur = parseIsoDuration(cd.optString("duration", ""));

                    long views = -1;
                    JSONObject stats = obj.optJSONObject("statistics");
                    if (stats != null && stats.has("viewCount")) {
                        try {
                            views = Long.parseLong(stats.getString("viewCount"));
                        } catch (NumberFormatException ignored) {
                        }
                    }

                    VideoItem v = new VideoItem(videoId, title, channel, thumb, dur);
                    v.viewCount = views;
                    v.uploadDate = snip.optString("publishedAt", "");
                    videos.add(v);
                }
            }
        }
        return videos;
    }

    private static long parseIsoDuration(String iso) {
        if (iso == null || iso.isEmpty()) return 0;
        Matcher m = ISO_DURATION_PATTERN.matcher(iso);
        if (!m.matches()) return 0;
        long h = m.group(1) != null ? Long.parseLong(m.group(1)) : 0;
        long min = m.group(2) != null ? Long.parseLong(m.group(2)) : 0;
        long s = m.group(3) != null ? Long.parseLong(m.group(3)) : 0;
        return h * 3600 + min * 60 + s;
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
