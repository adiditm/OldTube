package com.oldtube.app.ui.fragment;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.auth.YouTubeApiClient;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.PlaylistModel;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.ui.PlayerActivity;
import com.oldtube.app.ui.PlaylistPickerDialog;
import com.oldtube.app.ui.adapter.PlaylistAdapter;
import com.oldtube.app.ui.adapter.VideoAdapter;
import com.oldtube.app.youtube.YouTubeExtractorService;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Displays Google YouTube playlists (when logged in) + Local playlists,
 * and allows opening a playlist to Play All or manage items.
 */
public class PlaylistsFragment extends Fragment {

    private View listModeContainer;
    private View detailModeContainer;

    private Button btnImportPlaylist;
    private Button btnCreatePlaylist;
    private TextView tvLoginBanner;
    private SwipeRefreshLayout swipePlaylists;
    private RecyclerView rvPlaylists;

    private Button btnBackPlaylists;
    private Button btnPlayAll;
    private TextView tvDetailTitle;
    private RecyclerView rvPlaylistVideos;
    private ProgressBar progressPlaylists;
    private TextView tvPlaylistEmpty;

    private PlaylistAdapter playlistAdapter;
    private VideoAdapter videoAdapter;
    private OldTubeDbHelper dbHelper;
    private AuthPrefs authPrefs;

    private PlaylistModel openedPlaylist;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_playlists, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        dbHelper = OldTubeDbHelper.getInstance(requireContext());
        authPrefs = new AuthPrefs(requireContext());

        listModeContainer = view.findViewById(R.id.ll_playlists_list_mode);
        detailModeContainer = view.findViewById(R.id.ll_playlist_detail_mode);

        btnImportPlaylist = view.findViewById(R.id.btn_import_playlist);
        btnCreatePlaylist = view.findViewById(R.id.btn_create_playlist);
        tvLoginBanner = view.findViewById(R.id.tv_playlist_login_banner);
        swipePlaylists = view.findViewById(R.id.swipe_playlists);
        rvPlaylists = view.findViewById(R.id.rv_playlists);

        btnBackPlaylists = view.findViewById(R.id.btn_back_playlists);
        btnPlayAll = view.findViewById(R.id.btn_play_all);
        tvDetailTitle = view.findViewById(R.id.tv_playlist_detail_title);
        rvPlaylistVideos = view.findViewById(R.id.rv_playlist_videos);
        progressPlaylists = view.findViewById(R.id.progress_playlists);
        tvPlaylistEmpty = view.findViewById(R.id.tv_playlist_empty);

        rvPlaylists.setLayoutManager(new LinearLayoutManager(requireContext()));
        playlistAdapter = new PlaylistAdapter(new PlaylistAdapter.Listener() {
            @Override
            public void onPlaylistClick(PlaylistModel playlist) {
                openPlaylist(playlist);
            }

            @Override
            public void onPlaylistDeleteClick(final PlaylistModel playlist) {
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.dialog_delete_playlist_title)
                        .setMessage(getString(R.string.dialog_delete_playlist_msg, playlist.title))
                        .setPositiveButton(R.string.action_delete, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                dbHelper.deleteLocalPlaylist(Long.parseLong(playlist.id));
                                loadPlaylists();
                            }
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            }
        });
        rvPlaylists.setAdapter(playlistAdapter);

        int cols = getResources().getInteger(R.integer.video_grid_columns);
        rvPlaylistVideos.setLayoutManager(new GridLayoutManager(requireContext(), cols));
        videoAdapter = new VideoAdapter(new VideoAdapter.Listener() {
            @Override
            public void onVideoClick(VideoItem item, int position) {
                ArrayList<VideoItem> queue = videoAdapter.getItemsCopy();
                PlayerActivity.startQueue(requireContext(), queue, position);
            }

            @Override
            public void onVideoMoreClick(final VideoItem item, int position) {
                showPlaylistItemActions(item);
            }
        });
        rvPlaylistVideos.setAdapter(videoAdapter);

        btnImportPlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showImportPlaylistDialog();
            }
        });

        btnCreatePlaylist.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCreatePlaylistDialog();
            }
        });

        swipePlaylists.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            @Override
            public void onRefresh() {
                loadPlaylists();
            }
        });

        btnBackPlaylists.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openedPlaylist = null;
                detailModeContainer.setVisibility(View.GONE);
                listModeContainer.setVisibility(View.VISIBLE);
                loadPlaylists();
            }
        });

        btnPlayAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ArrayList<VideoItem> queue = videoAdapter.getItemsCopy();
                if (!queue.isEmpty()) {
                    PlayerActivity.startQueue(requireContext(), queue, 0);
                }
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (openedPlaylist != null) {
            openPlaylist(openedPlaylist);
        } else {
            loadPlaylists();
        }
    }

    public void reload() {
        if (!isAdded()) return;
        if (openedPlaylist == null) {
            loadPlaylists();
        }
    }

    private void loadPlaylists() {
        tvLoginBanner.setVisibility(authPrefs.isLoggedIn() ? View.GONE : View.VISIBLE);
        if (!swipePlaylists.isRefreshing()) {
            progressPlaylists.setVisibility(View.VISIBLE);
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                final List<PlaylistModel> combined = new ArrayList<>();
                String errorMsg = null;

                if (authPrefs.isLoggedIn()) {
                    try {
                        combined.addAll(new YouTubeApiClient(requireContext()).getMyPlaylists());
                    } catch (Exception e) {
                        errorMsg = e.getMessage();
                    }
                }
                combined.addAll(dbHelper.getLocalPlaylists());

                final String finalErr = errorMsg;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isAdded()) return;
                        progressPlaylists.setVisibility(View.GONE);
                        swipePlaylists.setRefreshing(false);
                        playlistAdapter.setItems(combined);
                        if (finalErr != null) {
                            Toast.makeText(requireContext(),
                                    getString(R.string.error_load_google_playlists, finalErr),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    private void openPlaylist(final PlaylistModel playlist) {
        openedPlaylist = playlist;
        listModeContainer.setVisibility(View.GONE);
        detailModeContainer.setVisibility(View.VISIBLE);
        tvDetailTitle.setText(playlist.title);
        tvPlaylistEmpty.setVisibility(View.GONE);
        progressPlaylists.setVisibility(View.VISIBLE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<VideoItem> videos;
                    if (playlist.isGooglePlaylist) {
                        videos = new YouTubeApiClient(requireContext()).getPlaylistVideos(playlist.id);
                    } else {
                        videos = dbHelper.getLocalPlaylistVideos(Long.parseLong(playlist.id));
                    }
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressPlaylists.setVisibility(View.GONE);
                            videoAdapter.setItems(videos);
                            btnPlayAll.setEnabled(!videos.isEmpty());
                            tvPlaylistEmpty.setVisibility(videos.isEmpty() ? View.VISIBLE : View.GONE);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressPlaylists.setVisibility(View.GONE);
                            Toast.makeText(requireContext(),
                                    getString(R.string.error_open_playlist, e.getMessage()),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void showPlaylistItemActions(final VideoItem item) {
        final boolean canRemove = openedPlaylist != null &&
                (!openedPlaylist.isGooglePlaylist || (item.remotePlaylistItemId != null && !item.remotePlaylistItemId.isEmpty()));
        List<String> opts = new ArrayList<>();
        opts.add(getString(R.string.action_play_video));
        opts.add(getString(R.string.action_save_other_playlist));
        if (canRemove) {
            opts.add(getString(R.string.action_remove_from_playlist));
        }

        new AlertDialog.Builder(requireContext())
                .setTitle(item.title)
                .setItems(opts.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            PlayerActivity.start(requireContext(), item);
                        } else if (which == 1) {
                            PlaylistPickerDialog.show(requireContext(), item);
                        } else if (which == 2 && openedPlaylist != null) {
                            removeVideoFromOpenedPlaylist(item);
                        }
                    }
                })
                .show();
    }

    private void removeVideoFromOpenedPlaylist(final VideoItem item) {
        if (openedPlaylist == null) return;
        if (!openedPlaylist.isGooglePlaylist) {
            dbHelper.removeVideoFromLocalPlaylist(Long.parseLong(openedPlaylist.id), item.videoId);
            openPlaylist(openedPlaylist);
            return;
        }
        progressPlaylists.setVisibility(View.VISIBLE);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    new YouTubeApiClient(requireContext()).removeVideoFromPlaylist(item.remotePlaylistItemId);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(), R.string.toast_removed_from_playlist, Toast.LENGTH_SHORT).show();
                            openPlaylist(openedPlaylist);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressPlaylists.setVisibility(View.GONE);
                            Toast.makeText(requireContext(),
                                    getString(R.string.failed_prefix, e.getMessage()), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void showImportPlaylistDialog() {
        final EditText input = new EditText(requireContext());
        input.setHint(R.string.hint_playlist_url);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);

        LinearLayout wrap = new LinearLayout(requireContext());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_import_playlist_title)
                .setMessage(R.string.dialog_import_playlist_msg)
                .setView(wrap)
                .setPositiveButton(R.string.action_import, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final String url = input.getText().toString().trim();
                        if (url.isEmpty()) return;
                        progressPlaylists.setVisibility(View.VISIBLE);
                        executor.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    final YouTubeExtractorService.ImportedPlaylist imported =
                                            YouTubeExtractorService.fetchPublicPlaylist(url);
                                    long newId = dbHelper.createLocalPlaylist(
                                            imported.title, getString(R.string.playlist_imported_desc));
                                    for (VideoItem v : imported.items) {
                                        dbHelper.addVideoToLocalPlaylist(newId, v);
                                    }
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (!isAdded()) return;
                                            progressPlaylists.setVisibility(View.GONE);
                                            Toast.makeText(requireContext(),
                                                    getString(R.string.toast_imported_playlist,
                                                            imported.title, imported.items.size()),
                                                    Toast.LENGTH_LONG).show();
                                            loadPlaylists();
                                        }
                                    });
                                } catch (final Exception e) {
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (!isAdded()) return;
                                            progressPlaylists.setVisibility(View.GONE);
                                            Toast.makeText(requireContext(),
                                                    getString(R.string.error_import_playlist, e.getMessage()),
                                                    Toast.LENGTH_LONG).show();
                                        }
                                    });
                                }
                            }
                        });
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void showCreatePlaylistDialog() {
        final EditText input = new EditText(requireContext());
        input.setHint(R.string.hint_new_playlist_name);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        LinearLayout wrap = new LinearLayout(requireContext());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_create_playlist_title)
                .setView(wrap)
                .setPositiveButton(R.string.btn_save_local, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String title = input.getText().toString().trim();
                        if (!title.isEmpty()) {
                            dbHelper.createLocalPlaylist(title, "");
                            loadPlaylists();
                        }
                    }
                })
                .setNegativeButton(R.string.action_cancel, null);

        if (authPrefs.isLoggedIn()) {
            builder.setNeutralButton(R.string.btn_save_to_youtube, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    final String title = input.getText().toString().trim();
                    if (title.isEmpty()) return;
                    progressPlaylists.setVisibility(View.VISIBLE);
                    executor.execute(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                new YouTubeApiClient(requireContext()).createPlaylist(title, "");
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (!isAdded()) return;
                                        Toast.makeText(requireContext(),
                                                R.string.toast_youtube_playlist_created, Toast.LENGTH_SHORT).show();
                                        loadPlaylists();
                                    }
                                });
                            } catch (final Exception e) {
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (!isAdded()) return;
                                        progressPlaylists.setVisibility(View.GONE);
                                        Toast.makeText(requireContext(),
                                                getString(R.string.failed_prefix, e.getMessage()), Toast.LENGTH_LONG).show();
                                    }
                                });
                            }
                        }
                    });
                }
            });
        }
        builder.show();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
