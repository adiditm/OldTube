package com.oldtube.app.model;

import java.io.Serializable;

/**
 * Represents an active Spotify Connect playback device.
 */
public class SpotifyDevice implements Serializable {
    public String id;
    public String name;
    public String type;
    public boolean isActive;
    public int volumePercent;
}
