package com.oldtube.app.model;

import java.io.Serializable;

/**
 * Represents either a local SQLite playlist or a synced Google YouTube playlist.
 */
public class PlaylistModel implements Serializable {
    public String id;            // Local row ID as string, or YouTube playlist ID
    public String title;
    public String description;
    public String thumbnailUrl;
    public int itemCount;
    public boolean isGooglePlaylist;

    public PlaylistModel() {}

    public PlaylistModel(String id, String title, String description, String thumbnailUrl, int itemCount, boolean isGooglePlaylist) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.thumbnailUrl = thumbnailUrl;
        this.itemCount = itemCount;
        this.isGooglePlaylist = isGooglePlaylist;
    }
}
