package com.oldtube.app.model;

import java.io.Serializable;

/**
 * Represents a YouTube video across Search, Trending, Playlists, and History.
 */
public class VideoItem implements Serializable {
    public String videoId;
    public String title;
    public String channelName;
    public String thumbnailUrl;
    public long durationSec;
    public long viewCount;
    public String uploadDate;
    public long lastPositionMs;
    public long watchedAt;
    public String remotePlaylistItemId; // Used when deleting from a Google YouTube playlist
    public String searchQueryFallback;  // Used by Spotify bridge to resolve audio stream on play
    public boolean preferAudioOnly;     // Starts player in Audio-Only mode with cover art
    public String directAudioUrl;       // Direct audio URL (e.g. Spotify 30s MP3 preview)
    public boolean isSpotifySource;     // True when launched from Spotify tab/playlist
    public String spotifyUri;           // spotify:track:... URI for adding to Spotify playlists

    public VideoItem() {}

    public VideoItem(String videoId, String title, String channelName, String thumbnailUrl, long durationSec) {
        this.videoId = videoId;
        this.title = title;
        this.channelName = channelName;
        this.thumbnailUrl = thumbnailUrl;
        this.durationSec = durationSec;
    }

    public String getWatchUrl() {
        return "https://www.youtube.com/watch?v=" + videoId;
    }
}
