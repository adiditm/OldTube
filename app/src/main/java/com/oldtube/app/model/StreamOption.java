package com.oldtube.app.model;

import java.io.Serializable;

/**
 * Represents a playable video/audio stream option selected by the player.
 */
public class StreamOption implements Serializable {
    public final String label;
    public final String videoUrl;
    public final String audioUrl;
    public final int height;
    public final boolean isAudioOnly;

    public StreamOption(String label, String videoUrl, String audioUrl, int height, boolean isAudioOnly) {
        this.label = label;
        this.videoUrl = videoUrl;
        this.audioUrl = audioUrl;
        this.height = height;
        this.isAudioOnly = isAudioOnly;
    }
}
