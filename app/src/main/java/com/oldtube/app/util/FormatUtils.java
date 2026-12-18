package com.oldtube.app.util;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Formatting and YouTube URL parsing utilities.
 */
public final class FormatUtils {

    private static final Pattern VIDEO_ID_PATTERN = Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?v=|embed/|shorts/|v/)|youtu\\.be/)([A-Za-z0-9_-]{11})"
    );
    private static final Pattern RELATIVE_EN_PATTERN = Pattern.compile(
            "(?i)(?:(streamed|premiered)\\s+)?(?:live\\s+)?(\\d+)\\s+(second|seconds|minute|minutes|hour|hours|day|days|week|weeks|month|months|year|years)\\s+ago"
    );
    private static final String[] MONTH_ID = {
            "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
            "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    };
    private static final String[] MONTH_EN = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    private FormatUtils() {}

    public static boolean isIndonesianLocale() {
        String lang = Locale.getDefault().getLanguage();
        return "id".equalsIgnoreCase(lang) || "in".equalsIgnoreCase(lang);
    }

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
        if (isIndonesianLocale()) {
            if (views >= 1_000_000_000L) {
                return String.format(Locale.US, "%.1f M x ditonton", views / 1_000_000_000.0);
            } else if (views >= 1_000_000L) {
                return String.format(Locale.US, "%.1f jt x ditonton", views / 1_000_000.0);
            } else if (views >= 1_000L) {
                return String.format(Locale.US, "%.1f rb x ditonton", views / 1_000.0);
            }
            return views + " x ditonton";
        }
        if (views >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1fB views", views / 1_000_000_000.0);
        } else if (views >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM views", views / 1_000_000.0);
        } else if (views >= 1_000L) {
            return String.format(Locale.US, "%.1fK views", views / 1_000.0);
        }
        return views == 1 ? "1 view" : (views + " views");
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

    public static String toIsoUtcString(long epochMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
        return sdf.format(new Date(epochMs));
    }

    /**
     * Formats an upload date (ISO-8601 timestamp, yyyy-MM-dd, or English relative text like "14 hours ago")
     * into compact YouTube-style Indonesian text, e.g. "14 jam lalu".
     */
    public static String formatUploadDateCompact(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";

        long isoTimeMs = parseIsoDateTimeMs(trimmed);
        if (isoTimeMs > 0) {
            return formatRelativeMs(isoTimeMs);
        }

        if (trimmed.matches("\\d{4}-\\d{2}-\\d{2}")) {
            long dateOnlyMs = parseDateOnlyMs(trimmed);
            if (dateOnlyMs > 0) {
                long diffDays = (System.currentTimeMillis() - dateOnlyMs) / 86_400_000L;
                if (isIndonesianLocale()) {
                    if (diffDays <= 0) return "Hari ini";
                    if (diffDays == 1) return "1 hari lalu";
                    if (diffDays < 7) return diffDays + " hari lalu";
                    if (diffDays < 30) return (diffDays / 7) + " minggu lalu";
                    if (diffDays < 365) return (diffDays / 30) + " bulan lalu";
                    return (diffDays / 365) + " tahun lalu";
                }
                if (diffDays <= 0) return "Today";
                if (diffDays == 1) return "1 day ago";
                if (diffDays < 7) return diffDays + " days ago";
                if (diffDays < 30) {
                    long w = diffDays / 7;
                    return w == 1 ? "1 week ago" : (w + " weeks ago");
                }
                if (diffDays < 365) {
                    long mo = diffDays / 30;
                    return mo == 1 ? "1 month ago" : (mo + " months ago");
                }
                long yr = diffDays / 365;
                return yr == 1 ? "1 year ago" : (yr + " years ago");
            }
        }

        return isIndonesianLocale() ? translateRelativeEnglish(trimmed) : trimmed;
    }

    /**
     * Formats upload date for the player detail line (e.g. "14 jam lalu (17 Des 2026)" or "17 Des 2026").
     */
    public static String formatUploadDateForPlayer(String primaryRaw, String fallbackRaw) {
        boolean primaryIsDateOnly = primaryRaw != null && primaryRaw.trim().matches("\\d{4}-\\d{2}-\\d{2}");
        String compact = (primaryIsDateOnly && fallbackRaw != null && !fallbackRaw.trim().isEmpty())
                ? formatUploadDateCompact(fallbackRaw)
                : formatUploadDateCompact(primaryRaw);
        String exactDate = formatExactShortDate(primaryRaw);

        if (compact.isEmpty() && fallbackRaw != null) {
            compact = formatUploadDateCompact(fallbackRaw);
        }
        if (exactDate.isEmpty() && fallbackRaw != null) {
            exactDate = formatExactShortDate(fallbackRaw);
        }

        if (!compact.isEmpty() && !exactDate.isEmpty() && !compact.equals(exactDate)) {
            return compact + " (" + exactDate + ")";
        }
        return !compact.isEmpty() ? compact : exactDate;
    }

    private static String translateRelativeEnglish(String text) {
        Matcher m = RELATIVE_EN_PATTERN.matcher(text);
        if (m.find()) {
            String prefix = m.group(1);
            String num = m.group(2);
            String unit = m.group(3).toLowerCase(Locale.US);
            String unitId;
            if (unit.startsWith("second")) unitId = "detik";
            else if (unit.startsWith("minute")) unitId = "menit";
            else if (unit.startsWith("hour")) unitId = "jam";
            else if (unit.startsWith("day")) unitId = "hari";
            else if (unit.startsWith("week")) unitId = "minggu";
            else if (unit.startsWith("month")) unitId = "bulan";
            else unitId = "tahun";

            String rel = num + " " + unitId + " lalu";
            if ("streamed".equalsIgnoreCase(prefix)) return "Live " + rel;
            if ("premiered".equalsIgnoreCase(prefix)) return "Tayang " + rel;
            return rel;
        }
        return text;
    }

    private static String formatRelativeMs(long epochMs) {
        long diffSec = Math.max(0L, (System.currentTimeMillis() - epochMs) / 1000L);
        if (isIndonesianLocale()) {
            if (diffSec < 60) return "Baru saja";
            long mins = diffSec / 60;
            if (mins < 60) return mins + " menit lalu";
            long hrs = mins / 60;
            if (hrs < 24) return hrs + " jam lalu";
            long days = hrs / 24;
            if (days < 7) return days + " hari lalu";
            if (days < 30) return (days / 7) + " minggu lalu";
            if (days < 365) return (days / 30) + " bulan lalu";
            return (days / 365) + " tahun lalu";
        }
        if (diffSec < 60) return "Just now";
        long mins = diffSec / 60;
        if (mins < 60) return mins == 1 ? "1 minute ago" : (mins + " minutes ago");
        long hrs = mins / 60;
        if (hrs < 24) return hrs == 1 ? "1 hour ago" : (hrs + " hours ago");
        long days = hrs / 24;
        if (days < 7) return days == 1 ? "1 day ago" : (days + " days ago");
        if (days < 30) {
            long w = days / 7;
            return w == 1 ? "1 week ago" : (w + " weeks ago");
        }
        if (days < 365) {
            long mo = days / 30;
            return mo == 1 ? "1 month ago" : (mo + " months ago");
        }
        long yr = days / 365;
        return yr == 1 ? "1 year ago" : (yr + " years ago");
    }

    private static String formatExactShortDate(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        long ms = parseIsoDateTimeMs(trimmed);
        if (ms <= 0 && trimmed.matches("\\d{4}-\\d{2}-\\d{2}")) {
            ms = parseDateOnlyMs(trimmed);
        }
        if (ms <= 0) return "";
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(ms);
        int day = cal.get(java.util.Calendar.DAY_OF_MONTH);
        int month = cal.get(java.util.Calendar.MONTH);
        int year = cal.get(java.util.Calendar.YEAR);
        if (isIndonesianLocale()) {
            String monthStr = (month >= 0 && month < MONTH_ID.length) ? MONTH_ID[month] : String.valueOf(month + 1);
            return day + " " + monthStr + " " + year;
        }
        String monthStr = (month >= 0 && month < MONTH_EN.length) ? MONTH_EN[month] : String.valueOf(month + 1);
        return monthStr + " " + day + ", " + year;
    }

    private static long parseIsoDateTimeMs(String raw) {
        if (!raw.contains("T")) return 0L;
        String cleaned = raw.replaceAll("\\.\\d+(?=[Z+-])", "");
        String[] patterns = {
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mm:ss"
        };
        for (String p : patterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(p, Locale.US);
                if (p.endsWith("'Z'")) {
                    sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                }
                // Normalize "+07:00" -> "+0700" for KitKat SimpleDateFormat compatibility
                String candidate = cleaned.replaceAll("([+-]\\d{2}):(\\d{2})$", "$1$2");
                Date d = sdf.parse(candidate);
                if (d != null) return d.getTime();
            } catch (ParseException ignored) {
            }
        }
        return 0L;
    }

    private static long parseDateOnlyMs(String raw) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date d = sdf.parse(raw);
            return d != null ? d.getTime() : 0L;
        } catch (ParseException ignored) {
            return 0L;
        }
    }
}
