package com.oldtube.app.model;

import java.io.Serializable;

/**
 * Represents a user's Spotify playlist.
 */
public class SpotifyPlaylist implements Serializable {
    public String id;
    public String uri;
    public String name;
    public String ownerName;
    public String imageUrl;
    public int trackCount;
}
