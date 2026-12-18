package com.oldtube.app.youtube;

import com.oldtube.app.OldTubeApp;
import com.oldtube.app.R;
import com.oldtube.app.model.StreamOption;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.util.FormatUtils;

import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.kiosk.KioskExtractor;
import org.schabi.newpipe.extractor.kiosk.KioskInfo;
import org.schabi.newpipe.extractor.localization.DateWrapper;
import org.schabi.newpipe.extractor.playlist.PlaylistInfo;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.AudioTrackType;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wraps NewPipeExtractor v0.27.1 for quota-free YouTube search, trending feed,
 * and KitKat-optimized (H.264 + AAC) stream extraction.
 */
public final class YouTubeExtractorService {

    private YouTubeExtractorService() {}

    public static class SearchResult {
        public final List<VideoItem> items;
        public final Page nextPage;

        public SearchResult(List<VideoItem> items, Page nextPage) {
            this.items = items;
            this.nextPage = nextPage;
        }
    }

    public static class AudioTrackOption {
        public final String id;
        public final String label;
        public final String shortLabel;
        public final String localeCode;
        public final boolean isOriginal;
        public final boolean isDubbed;
        public final String m4aUrl;
        public final String webmUrl;

        public AudioTrackOption(String id, String label, String shortLabel, String localeCode,
                                boolean isOriginal, boolean isDubbed,
                                String m4aUrl, String webmUrl) {
            this.id = id;
            this.label = label;
            this.shortLabel = shortLabel;
            this.localeCode = localeCode;
            this.isOriginal = isOriginal;
            this.isDubbed = isDubbed;
            this.m4aUrl = m4aUrl;
            this.webmUrl = webmUrl;
        }

        public String getPreferredAudioUrl() {
            if (m4aUrl != null && !m4aUrl.isEmpty()) return m4aUrl;
            return webmUrl;
        }
    }

    private static class VideoStreamMeta {
        final String url;
        final int height;
        final String key;
        final String codecLabel;

        VideoStreamMeta(String url, int height, String key, String codecLabel) {
            this.url = url;
            this.height = height;
            this.key = key;
            this.codecLabel = codecLabel;
        }
    }

    public static class StreamDetails {
        public final VideoItem video;
        public List<StreamOption> options;
        public final List<VideoItem> relatedVideos;
        public final String description;
        public final List<AudioTrackOption> audioTracks;
        public AudioTrackOption selectedAudioTrack;

        private final List<VideoStreamMeta> progressiveStreams;
        private final List<VideoStreamMeta> videoOnlyStreams;
        private final String hlsUrl;

        public StreamDetails(VideoItem video, List<StreamOption> options,
                             List<VideoItem> relatedVideos, String description,
                             List<AudioTrackOption> audioTracks, AudioTrackOption selectedAudioTrack,
                             List<VideoStreamMeta> progressiveStreams,
                             List<VideoStreamMeta> videoOnlyStreams,
                             String hlsUrl) {
            this.video = video;
            this.options = options;
            this.relatedVideos = relatedVideos;
            this.description = description;
            this.audioTracks = audioTracks != null ? audioTracks : new ArrayList<AudioTrackOption>();
            this.selectedAudioTrack = selectedAudioTrack;
            this.progressiveStreams = progressiveStreams != null ? progressiveStreams : new ArrayList<VideoStreamMeta>();
            this.videoOnlyStreams = videoOnlyStreams != null ? videoOnlyStreams : new ArrayList<VideoStreamMeta>();
            this.hlsUrl = hlsUrl;
        }

        public List<StreamOption> selectAudioTrack(AudioTrackOption track) {
            this.selectedAudioTrack = track;
            this.options = buildOptionsForTrack(
                    progressiveStreams,
                    videoOnlyStreams,
                    hlsUrl,
                    track,
                    audioTracks.size() > 1
            );
            return this.options;
        }
    }

    public static SearchResult searchVideos(String query, Page nextPage) throws Exception {
        List<VideoItem> videos = new ArrayList<>();
        Page next = null;

        if (nextPage == null) {
            SearchInfo info = SearchInfo.getInfo(
                    ServiceList.YouTube,
                    ServiceList.YouTube.getSearchQHFactory().fromQuery(
                            query,
                            Collections.singletonList("videos"),
                            ""
                    )
            );
            for (InfoItem item : info.getRelatedItems()) {
                if (item instanceof StreamInfoItem) {
                    videos.add(fromStreamInfoItem((StreamInfoItem) item));
                }
            }
            next = info.getNextPage();
        } else {
            ListExtractor.InfoItemsPage<InfoItem> page = SearchInfo.getMoreItems(
                    ServiceList.YouTube,
                    ServiceList.YouTube.getSearchQHFactory().fromQuery(
                            query,
                            Collections.singletonList("videos"),
                            ""
                    ),
                    nextPage
            );
            for (InfoItem item : page.getItems()) {
                if (item instanceof StreamInfoItem) {
                    videos.add(fromStreamInfoItem((StreamInfoItem) item));
                }
            }
            next = page.getNextPage();
        }

        return new SearchResult(videos, next);
    }

    public static class ImportedPlaylist {
        public final String title;
        public final List<VideoItem> items;

        public ImportedPlaylist(String title, List<VideoItem> items) {
            this.title = title;
            this.items = items;
        }
    }

    public static ImportedPlaylist fetchPublicPlaylist(String urlOrId) throws Exception {
        String trimmed = urlOrId != null ? urlOrId.trim() : "";
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(OldTubeApp.str(R.string.error_playlist_link_empty));
        }
        String url = trimmed;
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            url = "https://www.youtube.com/playlist?list=" + trimmed;
        }
        PlaylistInfo info = PlaylistInfo.getInfo(ServiceList.YouTube, url);
        List<VideoItem> videos = new ArrayList<>();
        if (info.getRelatedItems() != null) {
            for (StreamInfoItem item : info.getRelatedItems()) {
                videos.add(fromStreamInfoItem(item));
            }
        }
        String title = (info.getName() != null && !info.getName().isEmpty())
                ? info.getName()
                : OldTubeApp.str(R.string.playlist_youtube_fallback);
        return new ImportedPlaylist(title, videos);
    }

    public static List<VideoItem> getTrendingVideos() throws Exception {
        List<VideoItem> videos = new ArrayList<>();
        try {
            KioskExtractor extractor = ServiceList.YouTube.getKioskList().getDefaultKioskExtractor();
            KioskInfo info = KioskInfo.getInfo(extractor);
            for (InfoItem item : info.getRelatedItems()) {
                if (item instanceof StreamInfoItem) {
                    videos.add(fromStreamInfoItem((StreamInfoItem) item));
                }
            }
        } catch (Exception ignored) {
            // YouTube deprecated the classic Trending kiosk in many regions; fall back to curated search
        }
        if (videos.isEmpty()) {
            videos = searchVideos("trending indonesia musik terbaru", null).items;
        }
        return videos;
    }

    public static List<VideoItem> getRelatedVideos(String videoId) throws Exception {
        List<VideoItem> related = new ArrayList<>();
        if (videoId == null || videoId.isEmpty()) return related;
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=" + videoId);
        if (info.getRelatedItems() != null) {
            for (InfoItem item : info.getRelatedItems()) {
                if (item instanceof StreamInfoItem) {
                    related.add(fromStreamInfoItem((StreamInfoItem) item));
                }
            }
        }
        return related;
    }

    public static StreamDetails loadStreamDetails(String videoId) throws Exception {
        return loadStreamDetails(videoId, "original");
    }

    public static StreamDetails loadStreamDetails(String videoId, String preferredAudioLang) throws Exception {
        String url = "https://www.youtube.com/watch?v=" + videoId;
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, url);

        VideoItem video = new VideoItem();
        video.videoId = videoId;
        video.title = info.getName();
        video.channelName = info.getUploaderName();
        video.durationSec = info.getDuration();
        video.viewCount = info.getViewCount();
        video.uploadDate = resolveUploadDate(info.getUploadDate(), info.getTextualUploadDate());
        video.thumbnailUrl = pickBestThumb(info.getThumbnails(), videoId);

        List<AudioTrackOption> audioTracks = extractAudioTracks(info.getAudioStreams());
        AudioTrackOption selectedAudio = pickDefaultAudioTrack(audioTracks, preferredAudioLang);
        List<VideoStreamMeta> progressive = extractProgressiveMetas(info.getVideoStreams());
        List<VideoStreamMeta> videoOnly = extractVideoOnlyMetas(info.getVideoOnlyStreams());
        String hlsUrl = info.getHlsUrl();

        List<StreamOption> options = buildOptionsForTrack(
                progressive, videoOnly, hlsUrl, selectedAudio, audioTracks.size() > 1);

        List<VideoItem> related = new ArrayList<>();
        if (info.getRelatedItems() != null) {
            for (InfoItem item : info.getRelatedItems()) {
                if (item instanceof StreamInfoItem) {
                    related.add(fromStreamInfoItem((StreamInfoItem) item));
                }
            }
        }

        String desc = "";
        if (info.getDescription() != null && info.getDescription().content() != null) {
            String rawDesc = info.getDescription().content();
            if (info.getDescription().type() == org.schabi.newpipe.extractor.stream.Description.Type.HTML) {
                desc = androidx.core.text.HtmlCompat.fromHtml(
                        rawDesc, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY
                ).toString().trim();
            } else {
                desc = rawDesc;
            }
        }

        return new StreamDetails(
                video, options, related, desc,
                audioTracks, selectedAudio,
                progressive, videoOnly, hlsUrl
        );
    }

    private static List<VideoStreamMeta> extractProgressiveMetas(List<VideoStream> videoStreams) {
        Map<String, VideoStreamMeta> byQuality = new LinkedHashMap<>();
        if (videoStreams != null) {
            for (VideoStream vs : videoStreams) {
                if (vs.getContent() == null || vs.getContent().isEmpty()) continue;
                int h = vs.getHeight() > 0 ? vs.getHeight() : parseHeight(vs.getResolution());
                String key = h > 0 ? (h + "p") : vs.getResolution();
                if (!byQuality.containsKey(key)) {
                    byQuality.put(key, new VideoStreamMeta(vs.getContent(), h, key, "MP4"));
                }
            }
        }
        return new ArrayList<>(byQuality.values());
    }

    private static List<VideoStreamMeta> extractVideoOnlyMetas(List<VideoStream> videoOnlyStreams) {
        Map<String, VideoStreamMeta> byQuality = new LinkedHashMap<>();
        if (videoOnlyStreams != null) {
            List<VideoStream> sorted = new ArrayList<>(videoOnlyStreams);
            Collections.sort(sorted, new Comparator<VideoStream>() {
                @Override
                public int compare(VideoStream a, VideoStream b) {
                    int scoreA = codecPriority(a);
                    int scoreB = codecPriority(b);
                    if (scoreA != scoreB) return Integer.compare(scoreB, scoreA);
                    return Integer.compare(a.getHeight(), b.getHeight());
                }
            });

            for (VideoStream vs : sorted) {
                if (vs.getContent() == null || vs.getContent().isEmpty()) continue;
                String codec = vs.getCodec() != null ? vs.getCodec().toLowerCase(Locale.US) : "";
                // Android 4.4 devices cannot decode AV1 smoothly in software
                if (codec.contains("av01")) continue;
                int h = vs.getHeight() > 0 ? vs.getHeight() : parseHeight(vs.getResolution());
                // Cap default adaptive options at 1080p for KitKat hardware
                if (h > 1080) continue;
                String key = h > 0 ? (h + "p") : vs.getResolution();
                if (!byQuality.containsKey(key)) {
                    String tag = codec.contains("avc") ? "HD" : "";
                    byQuality.put(key, new VideoStreamMeta(vs.getContent(), h, key, tag));
                }
            }
        }
        return new ArrayList<>(byQuality.values());
    }

    private static List<StreamOption> buildOptionsForTrack(
            List<VideoStreamMeta> progressiveStreams,
            List<VideoStreamMeta> videoOnlyStreams,
            String hlsUrl,
            AudioTrackOption selectedTrack,
            boolean preferSeparateAudioTrack) {
        Map<String, StreamOption> byQuality = new LinkedHashMap<>();

        String bestAudioUrl = selectedTrack != null ? selectedTrack.getPreferredAudioUrl() : null;
        String m4aUrl = selectedTrack != null ? selectedTrack.m4aUrl : null;
        String webmUrl = selectedTrack != null ? selectedTrack.webmUrl : null;

        // When multiple audio tracks exist (e.g. auto-dubbed videos), prefer video-only + selected audio
        // BEFORE muxed MP4 so ExoPlayer uses the user's chosen language instead of the baked-in track.
        if (preferSeparateAudioTrack && bestAudioUrl != null) {
            for (VideoStreamMeta vs : videoOnlyStreams) {
                if (!byQuality.containsKey(vs.key)) {
                    String label = vs.key + (!vs.codecLabel.isEmpty() ? " (" + vs.codecLabel + ")" : "");
                    byQuality.put(vs.key, new StreamOption(label, vs.url, bestAudioUrl, vs.height, false));
                }
            }
            for (VideoStreamMeta vs : progressiveStreams) {
                String fallbackKey = byQuality.containsKey(vs.key) ? (vs.key + "_muxed") : vs.key;
                if (!byQuality.containsKey(fallbackKey)) {
                    String label = byQuality.containsKey(vs.key)
                            ? OldTubeApp.str(R.string.stream_mp4_builtin, vs.key)
                            : (vs.key + " (MP4)");
                    byQuality.put(fallbackKey, new StreamOption(label, vs.url, null, vs.height, false));
                }
            }
        } else {
            // Single audio track: progressive muxed MP4 first for lowest RAM on KitKat
            for (VideoStreamMeta vs : progressiveStreams) {
                if (!byQuality.containsKey(vs.key)) {
                    byQuality.put(vs.key, new StreamOption(vs.key + " (MP4)", vs.url, null, vs.height, false));
                }
            }
            if (bestAudioUrl != null) {
                for (VideoStreamMeta vs : videoOnlyStreams) {
                    if (!byQuality.containsKey(vs.key)) {
                        String label = vs.key + (!vs.codecLabel.isEmpty() ? " (" + vs.codecLabel + ")" : "");
                        byQuality.put(vs.key, new StreamOption(label, vs.url, bestAudioUrl, vs.height, false));
                    }
                }
            }
        }

        if (hlsUrl != null && !hlsUrl.isEmpty()) {
            byQuality.put("HLS", new StreamOption(OldTubeApp.str(R.string.stream_live_hls), hlsUrl, null, 720, false));
        }

        if (m4aUrl != null && !m4aUrl.isEmpty()) {
            byQuality.put("AudioM4A", new StreamOption(OldTubeApp.str(R.string.stream_audio_only_m4a), null, m4aUrl, 0, true));
        }
        if (webmUrl != null && !webmUrl.isEmpty() && !webmUrl.equals(m4aUrl)) {
            byQuality.put("AudioWebM", new StreamOption(OldTubeApp.str(R.string.stream_audio_only_webm), null, webmUrl, 1, true));
        }

        List<StreamOption> result = new ArrayList<>(byQuality.values());
        Collections.sort(result, new Comparator<StreamOption>() {
            @Override
            public int compare(StreamOption a, StreamOption b) {
                if (a.isAudioOnly != b.isAudioOnly) return a.isAudioOnly ? 1 : -1;
                return Integer.compare(a.height, b.height);
            }
        });
        return result;
    }

    private static int codecPriority(VideoStream vs) {
        String codec = vs.getCodec() != null ? vs.getCodec().toLowerCase(Locale.US) : "";
        if (codec.contains("avc1") || vs.getFormat() == MediaFormat.MPEG_4) return 3;
        if (codec.contains("vp9")) return 1;
        return 0;
    }

    private static class AudioTrackAccumulator {
        final String key;
        final String localeCode;
        final String displayLanguage;
        final AudioTrackType trackType;
        final String trackName;
        AudioStream bestM4a;
        AudioStream bestWebm;
        AudioStream bestOther;

        AudioTrackAccumulator(String key, String localeCode, String displayLanguage,
                              AudioTrackType trackType, String trackName) {
            this.key = key;
            this.localeCode = localeCode;
            this.displayLanguage = displayLanguage;
            this.trackType = trackType;
            this.trackName = trackName;
        }
    }

    private static List<AudioTrackOption> extractAudioTracks(List<AudioStream> audioStreams) {
        if (audioStreams == null || audioStreams.isEmpty()) return new ArrayList<>();

        Map<String, AudioTrackAccumulator> grouped = new LinkedHashMap<>();
        Locale displayLoc = FormatUtils.isIndonesianLocale() ? new Locale("id") : Locale.ENGLISH;

        for (AudioStream as : audioStreams) {
            if (as.getContent() == null || as.getContent().isEmpty()) continue;

            Locale loc = as.getAudioLocale();
            String locCode = (loc != null && loc.getLanguage() != null)
                    ? loc.getLanguage().toLowerCase(Locale.US) : "";
            // Java's legacy ISO-639 code for Indonesian is "in"; normalize to "id" for matching & display
            if ("in".equals(locCode)) {
                locCode = "id";
            }
            String displayLang = (loc != null && !locCode.isEmpty())
                    ? loc.getDisplayLanguage(displayLoc) : "";
            AudioTrackType type = as.getAudioTrackType();
            String typeStr = type != null ? type.name() : "";
            String trackName = as.getAudioTrackName() != null ? as.getAudioTrackName().trim() : "";

            String key;
            if (!locCode.isEmpty() || !typeStr.isEmpty() || !trackName.isEmpty()) {
                key = locCode + "|" + typeStr + "|" + trackName;
            } else if (as.getAudioTrackId() != null && !as.getAudioTrackId().isEmpty()) {
                key = as.getAudioTrackId();
            } else {
                key = "default";
            }

            AudioTrackAccumulator acc = grouped.get(key);
            if (acc == null) {
                acc = new AudioTrackAccumulator(key, locCode, displayLang, type, trackName);
                grouped.put(key, acc);
            }

            MediaFormat fmt = as.getFormat();
            if (fmt == MediaFormat.M4A) {
                if (acc.bestM4a == null || as.getAverageBitrate() > acc.bestM4a.getAverageBitrate()) {
                    acc.bestM4a = as;
                }
            } else if (fmt == MediaFormat.WEBMA || fmt == MediaFormat.OPUS) {
                if (acc.bestWebm == null || as.getAverageBitrate() > acc.bestWebm.getAverageBitrate()) {
                    acc.bestWebm = as;
                }
            } else {
                if (acc.bestOther == null || as.getAverageBitrate() > acc.bestOther.getAverageBitrate()) {
                    acc.bestOther = as;
                }
            }
        }

        List<AudioTrackOption> options = new ArrayList<>();
        for (AudioTrackAccumulator acc : grouped.values()) {
            String m4aUrl = acc.bestM4a != null ? acc.bestM4a.getContent()
                    : (acc.bestOther != null ? acc.bestOther.getContent() : null);
            String webmUrl = acc.bestWebm != null ? acc.bestWebm.getContent() : null;
            if ((m4aUrl == null || m4aUrl.isEmpty()) && (webmUrl == null || webmUrl.isEmpty())) {
                continue;
            }

            boolean isOriginal = acc.trackType == AudioTrackType.ORIGINAL;
            boolean isDubbed = acc.trackType == AudioTrackType.DUBBED;

            String langLabel = !acc.displayLanguage.isEmpty()
                    ? (acc.displayLanguage + " - " + acc.localeCode)
                    : (!acc.localeCode.isEmpty() ? acc.localeCode : acc.trackName);

            String label;
            String shortLabel;
            if (isOriginal) {
                label = !langLabel.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_original_lang, langLabel)
                        : OldTubeApp.str(R.string.audio_track_original);
                shortLabel = !acc.localeCode.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_original_short, acc.localeCode)
                        : OldTubeApp.str(R.string.audio_track_original_short_plain);
            } else if (isDubbed) {
                label = !langLabel.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_dubbed_lang, langLabel)
                        : OldTubeApp.str(R.string.audio_track_dubbed);
                shortLabel = !acc.localeCode.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_dubbed_short, acc.localeCode)
                        : OldTubeApp.str(R.string.audio_track_dubbed_short_plain);
            } else if (acc.trackType == AudioTrackType.DESCRIPTIVE) {
                label = !langLabel.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_desc_lang, langLabel)
                        : OldTubeApp.str(R.string.audio_track_desc);
                shortLabel = !acc.localeCode.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_desc_short, acc.localeCode)
                        : OldTubeApp.str(R.string.audio_track_desc);
            } else if (acc.trackType == AudioTrackType.SECONDARY) {
                label = !langLabel.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_sec_lang, langLabel)
                        : OldTubeApp.str(R.string.audio_track_sec);
                shortLabel = !acc.localeCode.isEmpty()
                        ? OldTubeApp.str(R.string.audio_track_sec_short, acc.localeCode)
                        : OldTubeApp.str(R.string.audio_track_sec);
            } else if (!langLabel.isEmpty()) {
                label = langLabel;
                shortLabel = !acc.localeCode.isEmpty() ? acc.localeCode : langLabel;
            } else {
                label = OldTubeApp.str(R.string.audio_track_default);
                shortLabel = OldTubeApp.str(R.string.audio_track_default_short);
            }

            options.add(new AudioTrackOption(
                    acc.key, label, shortLabel, acc.localeCode,
                    isOriginal, isDubbed, m4aUrl, webmUrl
            ));
        }

        Collections.sort(options, new Comparator<AudioTrackOption>() {
            @Override
            public int compare(AudioTrackOption a, AudioTrackOption b) {
                return Integer.compare(trackPriority(b), trackPriority(a));
            }
        });
        return options;
    }

    private static int trackPriority(AudioTrackOption t) {
        int score = 0;
        if (t.isOriginal) score += 100;
        else if (!t.isDubbed) score += 50;
        if (t.m4aUrl != null && !t.m4aUrl.isEmpty()) score += 10;
        return score;
    }

    public static AudioTrackOption pickDefaultAudioTrack(List<AudioTrackOption> tracks, String preferredAudioLang) {
        if (tracks == null || tracks.isEmpty()) return null;
        String pref = preferredAudioLang != null ? preferredAudioLang.toLowerCase(Locale.US) : "original";

        if (!"original".equals(pref) && !pref.isEmpty()) {
            // Prefer exact language match (Original or non-dubbed first, then dubbed)
            AudioTrackOption bestMatch = null;
            for (AudioTrackOption t : tracks) {
                if (t.localeCode.equals(pref) || t.localeCode.startsWith(pref + "-")) {
                    if (bestMatch == null || (t.isOriginal && !bestMatch.isOriginal)
                            || (!t.isDubbed && bestMatch.isDubbed)) {
                        bestMatch = t;
                    }
                }
            }
            if (bestMatch != null) return bestMatch;
        }

        // Default or fallback: pick ORIGINAL track, otherwise highest priority non-dubbed track
        for (AudioTrackOption t : tracks) {
            if (t.isOriginal) return t;
        }
        return tracks.get(0);
    }

    public static StreamOption pickDefaultOption(List<StreamOption> options, int preferredHeight) {
        if (options == null || options.isEmpty()) return null;
        StreamOption best = null;
        int bestDiff = Integer.MAX_VALUE;
        for (StreamOption opt : options) {
            if (opt.isAudioOnly) continue;
            int diff = Math.abs(opt.height - preferredHeight);
            if (best == null || diff < bestDiff) {
                best = opt;
                bestDiff = diff;
            }
        }
        return best != null ? best : options.get(0);
    }

    private static int parseHeight(String resolution) {
        if (resolution == null) return 0;
        String digits = resolution.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 0;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static VideoItem fromStreamInfoItem(StreamInfoItem item) {
        String videoId = FormatUtils.extractVideoId(item.getUrl());
        VideoItem v = new VideoItem();
        v.videoId = videoId;
        v.title = item.getName();
        v.channelName = item.getUploaderName();
        v.durationSec = item.getDuration();
        v.viewCount = item.getViewCount();
        v.uploadDate = resolveUploadDate(item.getUploadDate(), item.getTextualUploadDate());
        v.thumbnailUrl = pickBestThumb(item.getThumbnails(), videoId);
        return v;
    }

    private static String resolveUploadDate(DateWrapper dw, String textual) {
        if (dw != null && !dw.isApproximation() && dw.getInstant() != null) {
            return FormatUtils.toIsoUtcString(dw.getInstant().toEpochMilli());
        }
        if (textual != null && !textual.trim().isEmpty()) {
            return textual.trim();
        }
        if (dw != null && dw.getInstant() != null) {
            return FormatUtils.toIsoUtcString(dw.getInstant().toEpochMilli());
        }
        return "";
    }

    private static String pickBestThumb(List<Image> images, String videoId) {
        if (images != null && !images.isEmpty()) {
            // Prefer ~320-480px thumbnail to save memory on KitKat 1GB RAM tablets
            Image chosen = images.get(0);
            for (Image img : images) {
                if (img.getWidth() >= 320 && img.getWidth() <= 640) {
                    chosen = img;
                    break;
                }
                if (img.getWidth() > chosen.getWidth()) {
                    chosen = img;
                }
            }
            if (chosen.getUrl() != null && !chosen.getUrl().isEmpty()) {
                return chosen.getUrl();
            }
        }
        return FormatUtils.defaultThumbnail(videoId);
    }
}
