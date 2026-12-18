package com.oldtube.app.ui;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.RequestOptions;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioProcessor;
import com.google.android.exoplayer2.audio.AudioSink;
import com.google.android.exoplayer2.audio.DefaultAudioSink;
import com.google.android.exoplayer2.ext.okhttp.OkHttpDataSource;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.MergingMediaSource;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.ui.PlayerView;
import com.oldtube.app.R;
import com.oldtube.app.audio.SevenBandEqAudioProcessor;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.SpotifyTrack;
import com.oldtube.app.model.StreamOption;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.net.NetworkClient;
import com.oldtube.app.net.OkHttpDownloader;
import com.oldtube.app.spotify.SpotifyApiClient;
import com.oldtube.app.spotify.SpotifyPrefs;
import com.oldtube.app.ui.adapter.VideoAdapter;
import com.oldtube.app.util.FormatUtils;
import com.oldtube.app.youtube.YouTubeExtractorService;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight ExoPlayer 2.19.1 activity tuned for Android 4.4 KitKat tablets (1GB RAM).
 */
public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_VIDEO = "extra_video";
    public static final String EXTRA_QUEUE = "extra_queue";
    public static final String EXTRA_INDEX = "extra_index";

    private PlayerView playerView;
    private View playerContainer;
    private View controlsHeader;
    private View infoScrollArea;
    private ImageView ivAudioCover;
    private ProgressBar loadingBar;
    private TextView tvTitle;
    private TextView tvChannelMeta;
    private TextView tvSourceBadge;
    private TextView tvOverlayBadge;
    private TextView tvOverlayEqBtn;
    private TextView tvQualityBtn;
    private TextView tvAudioTrackBtn;
    private TextView tvSpeedBtn;
    private TextView tvEqualizerBtn;
    private TextView tvFullscreenBtn;
    private Button btnSavePlaylist;
    private Button btnPrev;
    private Button btnNext;
    private TextView tvDescription;
    private TextView tvRelatedHeader;
    private RecyclerView rvRelated;

    private ExoPlayer player;
    private OkHttpDataSource.Factory dataSourceFactory;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ArrayList<VideoItem> queue = new ArrayList<>();
    private int queueIndex = 0;
    private VideoItem currentVideo;
    private YouTubeExtractorService.StreamDetails currentStreamDetails;
    private List<StreamOption> streamOptions = new ArrayList<>();
    private StreamOption activeOption;

    private AuthPrefs authPrefs;
    private OldTubeDbHelper dbHelper;
    private VideoAdapter relatedAdapter;

    private boolean isFullscreen = false;
    private boolean isActivityResumed = false;
    private float currentSpeed = 1.0f;
    private long pendingSeekMs = 0L;
    private int autoFallbackAttempts = 0;

    private final Runnable positionSaver = new Runnable() {
        @Override
        public void run() {
            saveCurrentPosition();
            mainHandler.postDelayed(this, 5000L);
        }
    };

    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                handleScreenOffOrPause();
            }
        }
    };

    public static void start(Context context, VideoItem video) {
        ArrayList<VideoItem> single = new ArrayList<>();
        single.add(video);
        startQueue(context, single, 0);
    }

    public static void startQueue(Context context, ArrayList<VideoItem> queue, int startIndex) {
        Intent intent = new Intent(context, PlayerActivity.class);
        intent.putExtra(EXTRA_QUEUE, queue);
        intent.putExtra(EXTRA_INDEX, startIndex);
        context.startActivity(intent);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        authPrefs = new AuthPrefs(this);
        dbHelper = OldTubeDbHelper.getInstance(this);
        registerReceiver(screenOffReceiver, new IntentFilter(Intent.ACTION_SCREEN_OFF));

        dataSourceFactory = new OkHttpDataSource.Factory(NetworkClient.getClient())
                .setUserAgent(OkHttpDownloader.USER_AGENT);

        bindViews();
        initPlayer();

        ArrayList<VideoItem> passedQueue = (ArrayList<VideoItem>) getIntent().getSerializableExtra(EXTRA_QUEUE);
        if (passedQueue != null && !passedQueue.isEmpty()) {
            queue = passedQueue;
            queueIndex = Math.max(0, Math.min(getIntent().getIntExtra(EXTRA_INDEX, 0), queue.size() - 1));
        } else {
            VideoItem single = (VideoItem) getIntent().getSerializableExtra(EXTRA_VIDEO);
            if (single != null) {
                queue.add(single);
                queueIndex = 0;
            }
        }

        if (queue.isEmpty()) {
            finish();
            return;
        }

        loadVideoAtIndex(queueIndex);
    }

    private void bindViews() {
        playerContainer = findViewById(R.id.player_container);
        playerView = findViewById(R.id.player_view);
        controlsHeader = findViewById(R.id.ll_player_controls_header);
        infoScrollArea = findViewById(R.id.info_scroll_area);
        ivAudioCover = findViewById(R.id.iv_audio_cover);
        loadingBar = findViewById(R.id.player_loading);
        tvTitle = findViewById(R.id.tv_player_title);
        tvChannelMeta = findViewById(R.id.tv_player_meta);
        tvSourceBadge = findViewById(R.id.tv_source_badge);
        tvOverlayBadge = findViewById(R.id.tv_player_overlay_badge);
        tvOverlayEqBtn = findViewById(R.id.btn_player_overlay_eq);
        tvQualityBtn = findViewById(R.id.btn_quality);
        tvAudioTrackBtn = findViewById(R.id.btn_audio_track);
        tvSpeedBtn = findViewById(R.id.btn_speed);
        tvEqualizerBtn = findViewById(R.id.btn_equalizer);
        tvFullscreenBtn = findViewById(R.id.btn_fullscreen);
        btnSavePlaylist = findViewById(R.id.btn_save_playlist);
        btnPrev = findViewById(R.id.btn_prev_video);
        btnNext = findViewById(R.id.btn_next_video);
        tvDescription = findViewById(R.id.tv_description);
        tvRelatedHeader = findViewById(R.id.tv_related_header);
        rvRelated = findViewById(R.id.rv_related);

        int cols = getResources().getInteger(R.integer.video_grid_columns);
        rvRelated.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(this, cols));
        rvRelated.setNestedScrollingEnabled(false);
        relatedAdapter = new VideoAdapter(new VideoAdapter.Listener() {
            @Override
            public void onVideoClick(VideoItem item, int position) {
                if (currentVideo != null && currentVideo.isSpotifySource && queue.size() > 1
                        && position >= 0 && position < queue.size() && queue.get(position) == item) {
                    loadVideoAtIndex(position);
                    return;
                }
                if (item.isSpotifySource) {
                    queue = relatedAdapter.getItemsCopy();
                    queueIndex = Math.max(0, position);
                    loadVideoAtIndex(queueIndex);
                    return;
                }
                queue.clear();
                queue.add(item);
                queueIndex = 0;
                loadVideoAtIndex(0);
            }

            @Override
            public void onVideoMoreClick(VideoItem item, int position) {
                PlaylistPickerDialog.show(PlayerActivity.this, item);
            }
        });
        rvRelated.setAdapter(relatedAdapter);

        tvQualityBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showQualityDialog();
            }
        });

        tvAudioTrackBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAudioTrackDialog();
            }
        });

        tvSpeedBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSpeedDialog();
            }
        });

        tvEqualizerBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                EqualizerDialog.show(PlayerActivity.this);
            }
        });

        if (tvOverlayEqBtn != null) {
            tvOverlayEqBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    EqualizerDialog.show(PlayerActivity.this);
                }
            });
        }

        tvFullscreenBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleFullscreen();
            }
        });

        btnSavePlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentVideo != null) {
                    PlaylistPickerDialog.show(PlayerActivity.this, currentVideo);
                }
            }
        });

        btnPrev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (queueIndex > 0) {
                    loadVideoAtIndex(queueIndex - 1);
                }
            }
        });

        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (queueIndex < queue.size() - 1) {
                    loadVideoAtIndex(queueIndex + 1);
                }
            }
        });
    }

    private void updateBottomRelatedSection(final VideoItem item, @Nullable List<VideoItem> ytRelated) {
        if (item != null && item.isSpotifySource) {
            if (queue.size() > 1) {
                tvRelatedHeader.setVisibility(View.VISIBLE);
                tvRelatedHeader.setText(getString(R.string.header_spotify_queue, queue.size()));
                rvRelated.setVisibility(View.VISIBLE);
                relatedAdapter.setItems(queue);
                return;
            }
            if (ytRelated == null) {
                // While loading or single Spotify track: try fetching Spotify tracks by artist if logged in
                tvRelatedHeader.setVisibility(View.GONE);
                rvRelated.setVisibility(View.GONE);
                relatedAdapter.setItems(new ArrayList<VideoItem>());
                final SpotifyPrefs spPrefs = new SpotifyPrefs(this);
                if (spPrefs.isLoggedIn() && item.channelName != null && !item.channelName.isEmpty()) {
                    final String artistQuery = item.channelName.split("•")[0].trim();
                    if (!artistQuery.isEmpty()) {
                        executor.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    List<SpotifyTrack> tracks = new SpotifyApiClient(PlayerActivity.this)
                                            .searchTracks(artistQuery);
                                    final List<VideoItem> spItems = new ArrayList<>();
                                    for (SpotifyTrack t : tracks) {
                                        if (t.title != null && !t.title.equalsIgnoreCase(item.title)) {
                                            spItems.add(t.toAudioBridgeVideoItem());
                                        }
                                    }
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (isFinishing() || currentVideo != item) return;
                                            if (!spItems.isEmpty()) {
                                                tvRelatedHeader.setVisibility(View.VISIBLE);
                                                tvRelatedHeader.setText(R.string.header_spotify_related);
                                                rvRelated.setVisibility(View.VISIBLE);
                                                relatedAdapter.setItems(spItems);
                                            }
                                        }
                                    });
                                } catch (Exception ignored) {
                                }
                            }
                        });
                    }
                }
            }
            return;
        }

        tvRelatedHeader.setVisibility(View.VISIBLE);
        tvRelatedHeader.setText(R.string.header_related_videos);
        rvRelated.setVisibility(View.VISIBLE);
        if (ytRelated != null) {
            relatedAdapter.setItems(ytRelated);
        } else {
            relatedAdapter.setItems(new ArrayList<VideoItem>());
        }
    }

    private void updateSourceIndicators(VideoItem item) {
        boolean isSpotify = item != null && item.isSpotifySource;
        if (isSpotify) {
            tvOverlayBadge.setText(R.string.badge_spotify);
            tvOverlayBadge.setBackgroundResource(R.drawable.bg_btn_spotify);
            tvSourceBadge.setText(R.string.playing_from_spotify);
            tvSourceBadge.setBackgroundResource(R.drawable.bg_btn_spotify);
            btnSavePlaylist.setText(R.string.btn_add_playlist_spotify);
            btnSavePlaylist.setBackgroundResource(R.drawable.bg_btn_spotify);
        } else {
            tvOverlayBadge.setText(R.string.badge_youtube);
            tvOverlayBadge.setBackgroundResource(R.drawable.bg_btn_red);
            tvSourceBadge.setText(R.string.playing_from_youtube);
            tvSourceBadge.setBackgroundResource(R.drawable.bg_btn_red);
            btnSavePlaylist.setText(R.string.btn_add_playlist_youtube);
            btnSavePlaylist.setBackgroundResource(R.drawable.bg_btn_red);
        }
    }

    private void initPlayer() {
        // Conservative buffer limits to prevent OOM on 1GB RAM KitKat tablets
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 30_000, 2_000, 4_000)
                .build();

        SevenBandEqAudioProcessor.getInstance().loadFromPrefs(this);
        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this) {
            @Override
            protected AudioSink buildAudioSink(
                    Context context,
                    boolean enableFloatOutput,
                    boolean enableAudioTrackPlaybackParams,
                    boolean enableOffload) {
                return new DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setOffloadMode(DefaultAudioSink.OFFLOAD_MODE_DISABLED)
                        .setAudioProcessors(new AudioProcessor[]{ SevenBandEqAudioProcessor.getInstance() })
                        .build();
            }
        };

        player = new ExoPlayer.Builder(this, renderersFactory)
                .setLoadControl(loadControl)
                .build();
        playerView.setPlayer(player);

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_BUFFERING) {
                    loadingBar.setVisibility(View.VISIBLE);
                } else if (playbackState == Player.STATE_READY) {
                    loadingBar.setVisibility(View.GONE);
                } else if (playbackState == Player.STATE_ENDED) {
                    loadingBar.setVisibility(View.GONE);
                    if (queueIndex < queue.size() - 1) {
                        loadVideoAtIndex(queueIndex + 1);
                    }
                }
                updateWakeAndScreenFlags();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                updateWakeAndScreenFlags();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (tryFallbackStream()) {
                    return;
                }
                loadingBar.setVisibility(View.GONE);
                Toast.makeText(PlayerActivity.this,
                        getString(R.string.error_play_stream, error.getMessage()),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void loadVideoAtIndex(int index) {
        saveCurrentPosition();
        autoFallbackAttempts = 0;
        currentStreamDetails = null;
        tvAudioTrackBtn.setVisibility(View.GONE);
        queueIndex = index;
        currentVideo = queue.get(index);

        btnPrev.setEnabled(queueIndex > 0);
        btnNext.setEnabled(queueIndex < queue.size() - 1);
        btnPrev.setAlpha(queueIndex > 0 ? 1f : 0.4f);
        btnNext.setAlpha(queueIndex < queue.size() - 1 ? 1f : 0.4f);

        tvTitle.setText(currentVideo.title != null ? currentVideo.title : getString(R.string.loading_dots));
        tvChannelMeta.setText(currentVideo.channelName != null ? currentVideo.channelName : "");
        tvDescription.setText("");
        tvDescription.setVisibility(View.GONE);
        tvFullscreenBtn.setVisibility(currentVideo.isSpotifySource ? View.GONE : View.VISIBLE);
        loadingBar.setVisibility(View.VISIBLE);
        updateSourceIndicators(currentVideo);
        updateBottomRelatedSection(currentVideo, null);
        infoScrollArea.scrollTo(0, 0);

        if (player != null) {
            player.stop();
            player.clearMediaItems();
        }

        final VideoItem targetItem = currentVideo;
        long savedPos = (targetItem.videoId != null && !targetItem.videoId.isEmpty())
                ? (targetItem.lastPositionMs > 0 ? targetItem.lastPositionMs : dbHelper.getSavedPosition(targetItem.videoId))
                : 0L;
        pendingSeekMs = (savedPos > 5_000L && (targetItem.durationSec <= 0 || savedPos < (targetItem.durationSec * 1000L - 10_000L)))
                ? savedPos : 0L;
        ivAudioCover.setVisibility(View.GONE);

        if (targetItem.directAudioUrl != null && !targetItem.directAudioUrl.isEmpty()) {
            streamOptions = new ArrayList<>();
            StreamOption previewOpt = new StreamOption(
                    getString(R.string.spotify_preview_label),
                    null,
                    targetItem.directAudioUrl,
                    0,
                    true
            );
            streamOptions.add(previewOpt);
            playOption(previewOpt, 0L);
            return;
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String resolvedId = targetItem.videoId;
                    if ((resolvedId == null || resolvedId.isEmpty())
                            && targetItem.searchQueryFallback != null
                            && !targetItem.searchQueryFallback.isEmpty()) {
                        YouTubeExtractorService.SearchResult sr =
                                YouTubeExtractorService.searchVideos(targetItem.searchQueryFallback, null);
                        if (sr.items.isEmpty()) {
                            throw new Exception(getString(R.string.error_song_not_found));
                        }
                        resolvedId = sr.items.get(0).videoId;
                    }
                    final String finalVideoId = resolvedId;
                    final YouTubeExtractorService.StreamDetails details =
                            YouTubeExtractorService.loadStreamDetails(
                                    finalVideoId,
                                    authPrefs.getPreferredAudioLang()
                            );

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            if (currentVideo != targetItem) return;

                            currentStreamDetails = details;
                            updateAudioTrackButton(details);

                            String initialUploadDate = currentVideo.uploadDate;
                            currentVideo.videoId = finalVideoId;
                            if (!targetItem.preferAudioOnly) {
                                currentVideo.title = details.video.title;
                                currentVideo.channelName = details.video.channelName;
                                currentVideo.thumbnailUrl = details.video.thumbnailUrl;
                            } else if (currentVideo.thumbnailUrl == null || currentVideo.thumbnailUrl.isEmpty()) {
                                currentVideo.thumbnailUrl = details.video.thumbnailUrl;
                            }
                            if (details.video.uploadDate != null && !details.video.uploadDate.isEmpty()) {
                                currentVideo.uploadDate = details.video.uploadDate;
                            }
                            currentVideo.durationSec = details.video.durationSec;
                            currentVideo.viewCount = details.video.viewCount;

                            tvTitle.setText(currentVideo.title);
                            String views = currentVideo.viewCount > 0 && !targetItem.preferAudioOnly
                                    ? " • " + FormatUtils.formatViewCount(currentVideo.viewCount)
                                    : "";
                            String uploaded = "";
                            if (!targetItem.isSpotifySource) {
                                String formattedDate = FormatUtils.formatUploadDateForPlayer(
                                        currentVideo.uploadDate, initialUploadDate);
                                if (!formattedDate.isEmpty()) {
                                    uploaded = getString(R.string.player_uploaded_meta, formattedDate);
                                }
                            }
                            tvChannelMeta.setText(currentVideo.channelName + views + uploaded);
                            boolean showDescription = !targetItem.isSpotifySource
                                    && details.description != null
                                    && !details.description.trim().isEmpty();
                            tvDescription.setText(showDescription ? details.description : "");
                            tvDescription.setVisibility(showDescription ? View.VISIBLE : View.GONE);

                            updateBottomRelatedSection(currentVideo, details.relatedVideos);
                            infoScrollArea.scrollTo(0, 0);

                            if (!authPrefs.isHistoryPaused()) {
                                dbHelper.recordWatch(currentVideo, pendingSeekMs);
                            }

                            streamOptions = details.options;
                            if (streamOptions.isEmpty()) {
                                loadingBar.setVisibility(View.GONE);
                                Toast.makeText(PlayerActivity.this,
                                        R.string.error_no_stream, Toast.LENGTH_LONG).show();
                                return;
                            }

                            StreamOption chosen = null;
                            if (targetItem.preferAudioOnly) {
                                for (StreamOption opt : streamOptions) {
                                    if (opt.isAudioOnly) {
                                        chosen = opt;
                                        break;
                                    }
                                }
                            }
                            if (chosen == null) {
                                chosen = YouTubeExtractorService.pickDefaultOption(
                                        streamOptions, authPrefs.getPreferredQualityHeight());
                            }
                            playOption(chosen, pendingSeekMs);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            loadingBar.setVisibility(View.GONE);
                            Toast.makeText(PlayerActivity.this,
                                    getString(R.string.error_load_video, e.getMessage()),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void playOption(StreamOption option, long seekPositionMs) {
        if (option == null || player == null) return;
        activeOption = option;
        tvQualityBtn.setText(option.label);
        loadingBar.setVisibility(View.VISIBLE);

        tvFullscreenBtn.setVisibility(option.isAudioOnly ? View.GONE : View.VISIBLE);

        MediaSource source;
        if (option.isAudioOnly) {
            ivAudioCover.setVisibility(View.VISIBLE);
            if (currentVideo != null && currentVideo.thumbnailUrl != null && !currentVideo.thumbnailUrl.isEmpty()) {
                Glide.with(this)
                        .load(currentVideo.thumbnailUrl)
                        .apply(new RequestOptions()
                                .format(DecodeFormat.PREFER_RGB_565)
                                .centerCrop()
                                .placeholder(R.drawable.bg_thumb_placeholder))
                        .into(ivAudioCover);
            }
            source = new ProgressiveMediaSource.Factory(dataSourceFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(option.audioUrl)));
        } else {
            ivAudioCover.setVisibility(View.GONE);
            if (option.videoUrl != null && option.videoUrl.contains(".m3u8")) {
                source = new HlsMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(MediaItem.fromUri(Uri.parse(option.videoUrl)));
            } else if (option.audioUrl != null && !option.audioUrl.isEmpty()) {
                MediaSource videoSrc = new ProgressiveMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(MediaItem.fromUri(Uri.parse(option.videoUrl)));
                MediaSource audioSrc = new ProgressiveMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(MediaItem.fromUri(Uri.parse(option.audioUrl)));
                source = new MergingMediaSource(videoSrc, audioSrc);
            } else {
                source = new ProgressiveMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(MediaItem.fromUri(Uri.parse(option.videoUrl)));
            }
        }

        player.setMediaSource(source);
        if (seekPositionMs > 0) {
            player.seekTo(seekPositionMs);
        }
        player.setPlaybackParameters(new PlaybackParameters(currentSpeed));
        player.prepare();
        boolean isSpotify = currentVideo != null && currentVideo.isSpotifySource;
        boolean allowBackground = isSpotify || authPrefs.isKeepPlayingScreenOff();
        boolean shouldStart = allowBackground || (isActivityResumed && isScreenInteractive());
        player.setPlayWhenReady(shouldStart);
        updateWakeAndScreenFlags();
    }

    private boolean tryFallbackStream() {
        if (streamOptions == null || streamOptions.size() <= 1
                || autoFallbackAttempts >= Math.min(4, streamOptions.size() - 1)) {
            return false;
        }
        int currentIdx = -1;
        for (int i = 0; i < streamOptions.size(); i++) {
            if (activeOption != null && streamOptions.get(i).label.equals(activeOption.label)) {
                currentIdx = i;
                break;
            }
        }
        autoFallbackAttempts++;
        int nextIdx = (currentIdx + 1) % streamOptions.size();
        if (nextIdx == currentIdx) return false;
        long pos = player != null ? player.getCurrentPosition() : 0L;
        playOption(streamOptions.get(nextIdx), pos);
        return true;
    }

    private void showQualityDialog() {
        if (streamOptions.isEmpty()) return;
        String[] labels = new String[streamOptions.size()];
        int checked = 0;
        for (int i = 0; i < streamOptions.size(); i++) {
            labels[i] = streamOptions.get(i).label;
            if (activeOption != null && streamOptions.get(i).label.equals(activeOption.label)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_select_quality)
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        StreamOption picked = streamOptions.get(which);
                        if (!picked.isAudioOnly && picked.height > 0) {
                            authPrefs.setPreferredQualityHeight(picked.height);
                        }
                        long currentPos = player != null ? player.getCurrentPosition() : 0L;
                        playOption(picked, currentPos);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton(R.string.action_close, null)
                .show();
    }

    private void updateAudioTrackButton(YouTubeExtractorService.StreamDetails details) {
        if (details == null || details.audioTracks == null || details.audioTracks.isEmpty()
                || details.selectedAudioTrack == null) {
            tvAudioTrackBtn.setVisibility(View.GONE);
            return;
        }
        tvAudioTrackBtn.setVisibility(View.VISIBLE);
        String text = getString(R.string.btn_audio_format, details.selectedAudioTrack.shortLabel);
        if (details.audioTracks.size() > 1) {
            text += " (" + details.audioTracks.size() + ")";
        }
        tvAudioTrackBtn.setText(text);
    }

    private void showAudioTrackDialog() {
        if (currentStreamDetails == null || currentStreamDetails.audioTracks == null
                || currentStreamDetails.audioTracks.isEmpty()) {
            return;
        }
        final List<YouTubeExtractorService.AudioTrackOption> tracks = currentStreamDetails.audioTracks;
        String[] labels = new String[tracks.size()];
        int checked = 0;
        for (int i = 0; i < tracks.size(); i++) {
            labels[i] = tracks.get(i).label;
            if (currentStreamDetails.selectedAudioTrack != null
                    && tracks.get(i).id.equals(currentStreamDetails.selectedAudioTrack.id)) {
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_select_audio)
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        YouTubeExtractorService.AudioTrackOption picked = tracks.get(which);
                        boolean wasAudioOnly = activeOption != null && activeOption.isAudioOnly;
                        int targetHeight = (activeOption != null && activeOption.height > 0)
                                ? activeOption.height
                                : authPrefs.getPreferredQualityHeight();

                        streamOptions = currentStreamDetails.selectAudioTrack(picked);
                        updateAudioTrackButton(currentStreamDetails);

                        StreamOption nextOpt = null;
                        if (wasAudioOnly) {
                            for (StreamOption opt : streamOptions) {
                                if (opt.isAudioOnly) {
                                    nextOpt = opt;
                                    break;
                                }
                            }
                        }
                        if (nextOpt == null) {
                            nextOpt = YouTubeExtractorService.pickDefaultOption(streamOptions, targetHeight);
                        }
                        long currentPos = player != null ? player.getCurrentPosition() : 0L;
                        playOption(nextOpt, currentPos);
                        dialog.dismiss();
                    }
                })
                .setNegativeButton(R.string.action_close, null)
                .show();
    }

    private void showSpeedDialog() {
        final float[] speeds = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        final String[] labels = {"0.75x", getString(R.string.speed_normal), "1.25x", "1.5x", "2.0x"};
        int checked = 1;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - currentSpeed) < 0.05f) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_playback_speed)
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        currentSpeed = speeds[which];
                        tvSpeedBtn.setText(currentSpeed + "x");
                        if (player != null) {
                            player.setPlaybackParameters(new PlaybackParameters(currentSpeed));
                        }
                        dialog.dismiss();
                    }
                })
                .show();
    }

    private void toggleFullscreen() {
        isFullscreen = !isFullscreen;
        if (isFullscreen) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            controlsHeader.setVisibility(View.GONE);
            infoScrollArea.setVisibility(View.GONE);
            ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(lp);
            tvFullscreenBtn.setText(R.string.btn_exit_fullscreen);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            );
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            controlsHeader.setVisibility(View.VISIBLE);
            infoScrollArea.setVisibility(View.VISIBLE);
            ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
            lp.height = (int) getResources().getDimension(R.dimen.player_height);
            playerContainer.setLayoutParams(lp);
            tvFullscreenBtn.setText(R.string.btn_fullscreen);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
    }

    @Override
    public void onBackPressed() {
        if (isFullscreen) {
            toggleFullscreen();
            return;
        }
        super.onBackPressed();
    }

    private void saveCurrentPosition() {
        if (player != null && currentVideo != null && !authPrefs.isHistoryPaused()) {
            long pos = player.getCurrentPosition();
            if (pos > 0) {
                dbHelper.updateWatchPosition(currentVideo.videoId, pos);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isActivityResumed = true;
        updateWakeAndScreenFlags();
        mainHandler.postDelayed(positionSaver, 5000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isActivityResumed = false;
        mainHandler.removeCallbacks(positionSaver);
        saveCurrentPosition();
        handleScreenOffOrPause();
    }

    private void handleScreenOffOrPause() {
        boolean isSpotify = currentVideo != null && currentVideo.isSpotifySource;
        boolean allowBackground = isSpotify || authPrefs.isKeepPlayingScreenOff();
        if (player != null && !allowBackground) {
            player.setPlayWhenReady(false);
        }
        updateWakeAndScreenFlags();
    }

    @SuppressWarnings("deprecation")
    private boolean isScreenInteractive() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm == null) return true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            return pm.isInteractive();
        }
        return pm.isScreenOn();
    }

    private void updateWakeAndScreenFlags() {
        if (player == null) return;
        boolean isSpotify = currentVideo != null && currentVideo.isSpotifySource;
        boolean allowBackground = isSpotify || authPrefs.isKeepPlayingScreenOff();
        player.setWakeMode(allowBackground ? C.WAKE_MODE_NETWORK : C.WAKE_MODE_NONE);

        boolean keepScreenOn = player.isPlaying()
                && !isSpotify
                && (activeOption == null || !activeOption.isAudioOnly);
        if (keepScreenOn) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try {
            unregisterReceiver(screenOffReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
        executor.shutdownNow();
    }
}
