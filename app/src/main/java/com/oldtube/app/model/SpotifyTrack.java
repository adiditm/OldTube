package com.oldtube.app.model;

import java.io.Serializable;

/**
 * Represents a track returned by Spotify Web API or public Spotify embed.
 */
public class SpotifyTrack implements Serializable {
    public String id;
    public String uri;
    public String title;
    public String artist;
    public String album;
    public String albumArtUrl;
    public long durationMs;
    public String previewUrl;

    public SpotifyTrack() {}

    public VideoItem toAudioBridgeVideoItem() {
        VideoItem item = new VideoItem();
        if (id != null && id.startsWith("yt:")) {
            item.videoId = id.substring(3);
        } else {
            item.videoId = "";
            item.searchQueryFallback = (artist != null ? artist + " - " : "") + title + " audio";
        }
        item.title = title;
        item.channelName = (artist != null ? artist : "")
                + (album != null && !album.isEmpty() ? " • " + album : "");
        item.thumbnailUrl = albumArtUrl != null ? albumArtUrl : "";
        item.durationSec = durationMs / 1000L;
        item.preferAudioOnly = true;
        item.isSpotifySource = true;
        item.spotifyUri = uri != null ? uri : "";
        return item;
    }

    public VideoItem toPreviewVideoItem() {
        VideoItem item = new VideoItem();
        item.videoId = id != null ? ("sp_" + id) : "";
        item.title = title + " (Preview 30d)";
        item.channelName = artist != null ? artist : "Spotify Preview";
        item.thumbnailUrl = albumArtUrl != null ? albumArtUrl : "";
        item.durationSec = 30L;
        item.preferAudioOnly = true;
        item.isSpotifySource = true;
        item.spotifyUri = uri != null ? uri : "";
        item.directAudioUrl = previewUrl;
        return item;
    }
}
