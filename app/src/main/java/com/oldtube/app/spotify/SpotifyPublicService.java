package com.oldtube.app.spotify;

import com.oldtube.app.OldTubeApp;
import com.oldtube.app.R;
import com.oldtube.app.model.SpotifyPlaylist;
import com.oldtube.app.model.SpotifyTrack;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.net.NetworkClient;
import com.oldtube.app.youtube.YouTubeExtractorService;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Fetches public Spotify playlists, albums, and tracks via open.spotify.com/embed
 * without requiring user login or a Spotify Developer Client ID.
 */
public final class SpotifyPublicService {

    private static final Pattern SPOTIFY_URL_PATTERN = Pattern.compile(
            "(?:open\\.spotify\\.com(?:/intl-[a-zA-Z-]+)?/|spotify:)(playlist|album|track)[/:]([A-Za-z0-9]+)"
    );

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36";

    private SpotifyPublicService() {}

    public static class PublicCollection {
        public final String title;
        public final String imageUrl;
        public final List<SpotifyTrack> tracks;

        public PublicCollection(String title, String imageUrl, List<SpotifyTrack> tracks) {
            this.title = title;
            this.imageUrl = imageUrl;
            this.tracks = tracks;
        }
    }

    public static boolean isSpotifyLink(String text) {
        if (text == null) return false;
        return SPOTIFY_URL_PATTERN.matcher(text.trim()).find();
    }

    public static List<SpotifyPlaylist> getFeaturedPublicPlaylists() {
        List<SpotifyPlaylist> list = new ArrayList<>();

        String publicOwner = OldTubeApp.str(R.string.spotify_public_header);

        SpotifyPlaylist indo = new SpotifyPlaylist();
        indo.id = "37i9dQZEVXbObFQZ3JLcXt";
        indo.uri = "spotify:playlist:" + indo.id;
        indo.name = "Top 50 - Indonesia";
        indo.ownerName = publicOwner;
        indo.trackCount = 50;
        list.add(indo);

        SpotifyPlaylist hits = new SpotifyPlaylist();
        hits.id = "37i9dQZF1DXcBWIGoYBM5M";
        hits.uri = "spotify:playlist:" + hits.id;
        hits.name = "Today's Top Hits";
        hits.ownerName = publicOwner;
        hits.trackCount = 50;
        list.add(hits);

        SpotifyPlaylist global = new SpotifyPlaylist();
        global.id = "37i9dQZEVXbMDoHDwVN2tF";
        global.uri = "spotify:playlist:" + global.id;
        global.name = "Top 50 - Global";
        global.ownerName = publicOwner;
        global.trackCount = 50;
        list.add(global);

        return list;
    }

    public static PublicCollection fetchPublicPlaylist(String playlistId) throws Exception {
        return fetchEmbed("playlist", playlistId);
    }

    public static PublicCollection fetchPublicUrl(String urlOrUri) throws Exception {
        Matcher m = SPOTIFY_URL_PATTERN.matcher(urlOrUri.trim());
        if (!m.find()) {
            throw new IllegalArgumentException(OldTubeApp.str(R.string.error_spotify_link_invalid));
        }
        return fetchEmbed(m.group(1), m.group(2));
    }

    private static PublicCollection fetchEmbed(String type, String id) throws Exception {
        String embedUrl = "https://open.spotify.com/embed/" + type + "/" + id;
        OkHttpClient client = NetworkClient.getClient();
        Request req = new Request.Builder()
                .url(embedUrl)
                .addHeader("User-Agent", USER_AGENT)
                .get()
                .build();

        String html;
        try (Response resp = client.newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) {
                throw new IOException(OldTubeApp.str(R.string.error_spotify_public_http, resp.code()));
            }
            html = resp.body().string();
        }

        String jsonStr = extractNextDataJson(html);
        if (jsonStr == null) {
            throw new IOException(OldTubeApp.str(R.string.error_spotify_link_no_data));
        }

        JSONObject root = new JSONObject(jsonStr);
        JSONObject entity = root.getJSONObject("props")
                .getJSONObject("pageProps")
                .getJSONObject("state")
                .getJSONObject("data")
                .getJSONObject("entity");

        String title = entity.optString("title", entity.optString("name", "Spotify"));
        String cover = extractEntityCover(entity);
        List<SpotifyTrack> tracks = new ArrayList<>();

        if ("track".equals(entity.optString("type"))) {
            SpotifyTrack t = new SpotifyTrack();
            t.id = entity.optString("id", id);
            t.uri = entity.optString("uri", "spotify:track:" + id);
            t.title = entity.optString("title", entity.optString("name",
                    OldTubeApp.str(R.string.spotify_default_track)));
            t.durationMs = entity.optLong("duration", 0L);
            t.albumArtUrl = cover;
            t.artist = extractArtistsArray(entity.optJSONArray("artists"));
            JSONObject preview = entity.optJSONObject("audioPreview");
            t.previewUrl = preview != null ? preview.optString("url", "") : "";
            tracks.add(t);
        } else {
            JSONArray trackList = entity.optJSONArray("trackList");
            if (trackList != null) {
                for (int i = 0; i < trackList.length(); i++) {
                    JSONObject item = trackList.optJSONObject(i);
                    if (item == null) continue;
                    SpotifyTrack t = new SpotifyTrack();
                    t.uri = item.optString("uri", "");
                    t.id = t.uri.startsWith("spotify:track:") ? t.uri.substring("spotify:track:".length()) : "";
                    t.title = item.optString("title", OldTubeApp.str(R.string.spotify_default_track));
                    t.artist = item.optString("subtitle", "");
                    t.durationMs = item.optLong("duration", 0L);
                    t.albumArtUrl = cover;
                    JSONObject preview = item.optJSONObject("audioPreview");
                    t.previewUrl = preview != null ? preview.optString("url", "") : "";
                    tracks.add(t);
                }
            }
        }

        return new PublicCollection(title, cover, tracks);
    }

    public static List<SpotifyTrack> searchMusicWithoutLogin(String query) throws Exception {
        YouTubeExtractorService.SearchResult res = YouTubeExtractorService.searchVideos(query + " music", null);
        List<SpotifyTrack> tracks = new ArrayList<>();
        for (VideoItem v : res.items) {
            SpotifyTrack t = new SpotifyTrack();
            t.id = "yt:" + v.videoId;
            t.uri = "";
            t.title = v.title;
            t.artist = v.channelName != null ? v.channelName : "";
            t.album = OldTubeApp.str(R.string.spotify_album_direct_audio);
            t.albumArtUrl = v.thumbnailUrl;
            t.durationMs = Math.max(0L, v.durationSec * 1000L);
            t.previewUrl = "";
            tracks.add(t);
        }
        return tracks;
    }

    private static String extractNextDataJson(String html) {
        String marker = "id=\"__NEXT_DATA__\"";
        int idx = html.indexOf(marker);
        if (idx < 0) return null;
        int start = html.indexOf('>', idx);
        if (start < 0) return null;
        int end = html.indexOf("</script>", start);
        if (end < 0) return null;
        return html.substring(start + 1, end).trim();
    }

    private static String extractEntityCover(JSONObject entity) {
        JSONObject coverArt = entity.optJSONObject("coverArt");
        if (coverArt != null) {
            JSONArray sources = coverArt.optJSONArray("sources");
            if (sources != null && sources.length() > 0) {
                JSONObject first = sources.optJSONObject(0);
                String url = first != null ? first.optString("url", "") : "";
                if (!url.isEmpty()) return url;
            }
        }
        JSONObject visual = entity.optJSONObject("visualIdentity");
        if (visual != null) {
            JSONArray imgs = visual.optJSONArray("image");
            if (imgs != null && imgs.length() > 0) {
                int idx = imgs.length() >= 2 ? 1 : 0;
                JSONObject img = imgs.optJSONObject(idx);
                return img != null ? img.optString("url", "") : "";
            }
        }
        return "";
    }

    private static String extractArtistsArray(JSONArray artists) {
        if (artists == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < artists.length(); i++) {
            JSONObject a = artists.optJSONObject(i);
            if (a != null) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(a.optString("name", ""));
            }
        }
        return sb.toString();
    }
}
