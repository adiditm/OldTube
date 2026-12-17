package com.oldtube.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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

import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.ext.okhttp.OkHttpDataSource;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.MergingMediaSource;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.ui.PlayerView;
import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.StreamOption;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.net.NetworkClient;
import com.oldtube.app.net.OkHttpDownloader;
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
    private View infoScrollArea;
    private ImageView ivAudioCover;
    private ProgressBar loadingBar;
    private TextView tvTitle;
    private TextView tvChannelMeta;
    private TextView tvQualityBtn;
    private TextView tvSpeedBtn;
    private TextView tvFullscreenBtn;
    private Button btnSavePlaylist;
    private Button btnPrev;
    private Button btnNext;
    private TextView tvDescription;
    private RecyclerView rvRelated;

    private ExoPlayer player;
    private OkHttpDataSource.Factory dataSourceFactory;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ArrayList<VideoItem> queue = new ArrayList<>();
    private int queueIndex = 0;
    private VideoItem currentVideo;
    private List<StreamOption> streamOptions = new ArrayList<>();
    private StreamOption activeOption;

    private AuthPrefs authPrefs;
    private OldTubeDbHelper dbHelper;
    private VideoAdapter relatedAdapter;

    private boolean isFullscreen = false;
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);

        authPrefs = new AuthPrefs(this);
        dbHelper = OldTubeDbHelper.getInstance(this);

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
        infoScrollArea = findViewById(R.id.info_scroll_area);
        ivAudioCover = findViewById(R.id.iv_audio_cover);
        loadingBar = findViewById(R.id.player_loading);
        tvTitle = findViewById(R.id.tv_player_title);
        tvChannelMeta = findViewById(R.id.tv_player_meta);
        tvQualityBtn = findViewById(R.id.btn_quality);
        tvSpeedBtn = findViewById(R.id.btn_speed);
        tvFullscreenBtn = findViewById(R.id.btn_fullscreen);
        btnSavePlaylist = findViewById(R.id.btn_save_playlist);
        btnPrev = findViewById(R.id.btn_prev_video);
        btnNext = findViewById(R.id.btn_next_video);
        tvDescription = findViewById(R.id.tv_description);
        rvRelated = findViewById(R.id.rv_related);

        int cols = getResources().getInteger(R.integer.video_grid_columns);
        rvRelated.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(this, cols));
        rvRelated.setNestedScrollingEnabled(false);
        relatedAdapter = new VideoAdapter(new VideoAdapter.Listener() {
            @Override
            public void onVideoClick(VideoItem item, int position) {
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

        tvSpeedBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSpeedDialog();
            }
        });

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

    private void initPlayer() {
        // Conservative buffer limits to prevent OOM on 1GB RAM KitKat tablets
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 30_000, 2_000, 4_000)
                .build();

        player = new ExoPlayer.Builder(this)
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
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (tryFallbackStream()) {
                    return;
                }
                loadingBar.setVisibility(View.GONE);
                Toast.makeText(PlayerActivity.this,
                        "Gagal memutar stream: " + error.getMessage() + ". Coba ganti kualitas.",
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void loadVideoAtIndex(int index) {
        saveCurrentPosition();
        autoFallbackAttempts = 0;
        queueIndex = index;
        currentVideo = queue.get(index);

        btnPrev.setEnabled(queueIndex > 0);
        btnNext.setEnabled(queueIndex < queue.size() - 1);
        btnPrev.setAlpha(queueIndex > 0 ? 1f : 0.4f);
        btnNext.setAlpha(queueIndex < queue.size() - 1 ? 1f : 0.4f);

        tvTitle.setText(currentVideo.title != null ? currentVideo.title : "Memuat...");
        tvChannelMeta.setText(currentVideo.channelName != null ? currentVideo.channelName : "");
        tvDescription.setText("");
        loadingBar.setVisibility(View.VISIBLE);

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
                    "Preview Spotify (MP3)",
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
                            throw new Exception("Lagu tidak ditemukan untuk pemutaran audio.");
                        }
                        resolvedId = sr.items.get(0).videoId;
                    }
                    final String finalVideoId = resolvedId;
                    final YouTubeExtractorService.StreamDetails details =
                            YouTubeExtractorService.loadStreamDetails(finalVideoId);

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing()) return;
                            if (currentVideo != targetItem) return;

                            currentVideo.videoId = finalVideoId;
                            if (!targetItem.preferAudioOnly) {
                                currentVideo.title = details.video.title;
                                currentVideo.channelName = details.video.channelName;
                                currentVideo.thumbnailUrl = details.video.thumbnailUrl;
                            } else if (currentVideo.thumbnailUrl == null || currentVideo.thumbnailUrl.isEmpty()) {
                                currentVideo.thumbnailUrl = details.video.thumbnailUrl;
                            }
                            currentVideo.durationSec = details.video.durationSec;
                            currentVideo.viewCount = details.video.viewCount;

                            tvTitle.setText(currentVideo.title);
                            String views = currentVideo.viewCount > 0 && !targetItem.preferAudioOnly
                                    ? " • " + FormatUtils.formatViewCount(currentVideo.viewCount)
                                    : "";
                            tvChannelMeta.setText(currentVideo.channelName + views);
                            tvDescription.setText(details.description);

                            relatedAdapter.setItems(details.relatedVideos);

                            if (!authPrefs.isHistoryPaused()) {
                                dbHelper.recordWatch(currentVideo, pendingSeekMs);
                            }

                            streamOptions = details.options;
                            if (streamOptions.isEmpty()) {
                                loadingBar.setVisibility(View.GONE);
                                Toast.makeText(PlayerActivity.this,
                                        "Stream video tidak ditemukan.", Toast.LENGTH_LONG).show();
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
                                    "Gagal memuat video: " + e.getMessage(),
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
        player.setPlayWhenReady(true);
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
                .setTitle("Pilih Kualitas Video")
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
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showSpeedDialog() {
        final float[] speeds = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        final String[] labels = {"0.75x", "1.0x (Normal)", "1.25x", "1.5x", "2.0x"};
        int checked = 1;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - currentSpeed) < 0.05f) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Kecepatan Putar")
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
            infoScrollArea.setVisibility(View.GONE);
            ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            playerContainer.setLayoutParams(lp);
            tvFullscreenBtn.setText("Keluar Penuh");
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            );
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            infoScrollArea.setVisibility(View.VISIBLE);
            ViewGroup.LayoutParams lp = playerContainer.getLayoutParams();
            lp.height = (int) getResources().getDimension(R.dimen.player_height);
            playerContainer.setLayoutParams(lp);
            tvFullscreenBtn.setText("Layar Penuh");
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
        mainHandler.postDelayed(positionSaver, 5000L);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mainHandler.removeCallbacks(positionSaver);
        saveCurrentPosition();
        if (player != null && (activeOption == null || !activeOption.isAudioOnly)) {
            player.setPlayWhenReady(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
        executor.shutdownNow();
    }
}
