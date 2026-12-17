package com.oldtube.app.youtube;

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
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.stream.AudioStream;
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

    public static class StreamDetails {
        public final VideoItem video;
        public final List<StreamOption> options;
        public final List<VideoItem> relatedVideos;
        public final String description;

        public StreamDetails(VideoItem video, List<StreamOption> options,
                             List<VideoItem> relatedVideos, String description) {
            this.video = video;
            this.options = options;
            this.relatedVideos = relatedVideos;
            this.description = description;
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

    public static StreamDetails loadStreamDetails(String videoId) throws Exception {
        String url = "https://www.youtube.com/watch?v=" + videoId;
        StreamInfo info = StreamInfo.getInfo(ServiceList.YouTube, url);

        VideoItem video = new VideoItem();
        video.videoId = videoId;
        video.title = info.getName();
        video.channelName = info.getUploaderName();
        video.durationSec = info.getDuration();
        video.viewCount = info.getViewCount();
        video.thumbnailUrl = pickBestThumb(info.getThumbnails(), videoId);

        List<StreamOption> options = buildKitKatStreamOptions(info);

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

        return new StreamDetails(video, options, related, desc);
    }

    private static List<StreamOption> buildKitKatStreamOptions(StreamInfo info) {
        Map<String, StreamOption> byQuality = new LinkedHashMap<>();

        // Pick best M4A/AAC audio stream for merging with video-only streams
        AudioStream bestAudio = pickBestAacAudio(info.getAudioStreams());
        String bestAudioUrl = bestAudio != null ? bestAudio.getContent() : null;

        // 1. Progressive muxed MP4 streams (best performance & lowest RAM on Android 4.4)
        if (info.getVideoStreams() != null) {
            for (VideoStream vs : info.getVideoStreams()) {
                if (vs.getContent() == null || vs.getContent().isEmpty()) continue;
                int h = vs.getHeight() > 0 ? vs.getHeight() : parseHeight(vs.getResolution());
                String key = h > 0 ? (h + "p") : vs.getResolution();
                if (!byQuality.containsKey(key)) {
                    byQuality.put(key, new StreamOption(
                            key + " (MP4)",
                            vs.getContent(),
                            null,
                            h,
                            false
                    ));
                }
            }
        }

        // 2. Video-only H.264 (avc1) streams paired with AAC audio (skip AV1/VP9 if H.264 exists)
        if (info.getVideoOnlyStreams() != null && bestAudioUrl != null) {
            List<VideoStream> sorted = new ArrayList<>(info.getVideoOnlyStreams());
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
                    byQuality.put(key, new StreamOption(
                            key + (codec.contains("avc") ? " (HD)" : ""),
                            vs.getContent(),
                            bestAudioUrl,
                            h,
                            false
                    ));
                }
            }
        }

        // 3. HLS fallback (essential for livestreams)
        if (info.getHlsUrl() != null && !info.getHlsUrl().isEmpty()) {
            byQuality.put("HLS", new StreamOption(
                    "Live / HLS",
                    info.getHlsUrl(),
                    null,
                    720,
                    false
            ));
        }

        // 4. Audio-only options (M4A first, then WebM/Opus fallback for music & low-RAM tablets)
        if (bestAudioUrl != null) {
            byQuality.put("AudioM4A", new StreamOption(
                    "Audio Saja (M4A)",
                    null,
                    bestAudioUrl,
                    0,
                    true
            ));
        }
        AudioStream bestWebmAudio = pickBestWebmAudio(info.getAudioStreams());
        if (bestWebmAudio != null && bestWebmAudio.getContent() != null
                && !bestWebmAudio.getContent().equals(bestAudioUrl)) {
            byQuality.put("AudioWebM", new StreamOption(
                    "Audio Saja (WebM)",
                    null,
                    bestWebmAudio.getContent(),
                    1,
                    true
            ));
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

    private static AudioStream pickBestAacAudio(List<AudioStream> audioStreams) {
        if (audioStreams == null || audioStreams.isEmpty()) return null;
        AudioStream bestM4a = null;
        AudioStream fallback = null;
        for (AudioStream as : audioStreams) {
            if (as.getContent() == null || as.getContent().isEmpty()) continue;
            if (fallback == null || as.getAverageBitrate() > fallback.getAverageBitrate()) {
                fallback = as;
            }
            if (as.getFormat() == MediaFormat.M4A) {
                if (bestM4a == null || as.getAverageBitrate() > bestM4a.getAverageBitrate()) {
                    bestM4a = as;
                }
            }
        }
        return bestM4a != null ? bestM4a : fallback;
    }

    private static AudioStream pickBestWebmAudio(List<AudioStream> audioStreams) {
        if (audioStreams == null || audioStreams.isEmpty()) return null;
        AudioStream best = null;
        for (AudioStream as : audioStreams) {
            if (as.getContent() == null || as.getContent().isEmpty()) continue;
            if (as.getFormat() == MediaFormat.WEBMA || as.getFormat() == MediaFormat.OPUS) {
                if (best == null || as.getAverageBitrate() > best.getAverageBitrate()) {
                    best = as;
                }
            }
        }
        return best;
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
        v.uploadDate = item.getTextualUploadDate();
        v.thumbnailUrl = pickBestThumb(item.getThumbnails(), videoId);
        return v;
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
