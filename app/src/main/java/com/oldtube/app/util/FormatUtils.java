package com.oldtube.app.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Formatting and YouTube URL parsing utilities.
 */
public final class FormatUtils {

    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?v=|embed/|shorts/|v/)|youtu\\.be/)([A-Za-z0-9_-]{11})"
    );

    private FormatUtils() {}

    public static String formatDuration(long seconds) {
        if (seconds <= 0) return "LIVE";
        long hrs = seconds / 3600;
        long mins = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hrs > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs);
        }
        return String.format(Locale.US, "%d:%02d", mins, secs);
    }

    public static String formatTimeMs(long millis) {
        if (millis <= 0) return "0:00";
        return formatDuration(millis / 1000L);
    }

    public static String formatViewCount(long views) {
        if (views < 0) return "";
        if (views >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1f M x ditonton", views / 1_000_000_000.0);
        } else if (views >= 1_000_000L) {
            return String.format(Locale.US, "%.1f jt x ditonton", views / 1_000_000.0);
        } else if (views >= 1_000L) {
            return String.format(Locale.US, "%.1f rb x ditonton", views / 1_000.0);
        }
        return views + " x ditonton";
    }

    public static String extractVideoId(String urlOrId) {
        if (urlOrId == null) return "";
        String trimmed = urlOrId.trim();
        if (trimmed.length() == 11 && trimmed.matches("[A-Za-z0-9_-]{11}")) {
            return trimmed;
        }
        Matcher m = VIDEO_ID_PATTERN.matcher(trimmed);
        if (m.find()) {
            return m.group(1);
        }
        return trimmed;
    }

    public static String defaultThumbnail(String videoId) {
        if (videoId == null || videoId.isEmpty()) return "";
        return "https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg";
    }
}
