package com.oldtube.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.auth.YouTubeApiClient;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.PlaylistModel;
import com.oldtube.app.model.SpotifyPlaylist;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.spotify.SpotifyApiClient;
import com.oldtube.app.spotify.SpotifyPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reusable dialog to save a video into YouTube/Local playlists,
 * or to save a Spotify track into Spotify playlists (when playing from Spotify).
 */
public final class PlaylistPickerDialog {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private PlaylistPickerDialog() {}

    public static void show(final Context context, final VideoItem video) {
        if (video == null) return;
        if (video.isSpotifySource) {
            showSpotifyPicker(context, video);
            return;
        }
        if (video.videoId == null || video.videoId.isEmpty()) return;
        showYouTubeAndLocalPicker(context, video);
    }

    private static void showSpotifyPicker(final Context context, final VideoItem trackItem) {
        final Handler main = new Handler(Looper.getMainLooper());
        final SpotifyPrefs spPrefs = new SpotifyPrefs(context);
        final boolean hasUri = trackItem.spotifyUri != null && !trackItem.spotifyUri.isEmpty();

        if (!spPrefs.isLoggedIn() || !hasUri) {
            String msg = !spPrefs.isLoggedIn()
                    ? context.getString(R.string.picker_spotify_no_login)
                    : context.getString(R.string.picker_spotify_no_uri);
            new AlertDialog.Builder(context)
                    .setTitle(R.string.picker_add_spotify_title)
                    .setMessage(msg)
                    .setPositiveButton(R.string.btn_save_local, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            showLocalOnlyPicker(context, trackItem);
                        }
                    })
                    .setNegativeButton(R.string.action_cancel, null)
                    .show();
            return;
        }

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                List<SpotifyPlaylist> remote = new ArrayList<>();
                String err = null;
                try {
                    remote = new SpotifyApiClient(context).getMyPlaylists();
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final List<SpotifyPlaylist> finalRemote = remote;
                final String finalErr = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (finalErr != null) {
                            Toast.makeText(context,
                                    context.getString(R.string.error_load_spotify_playlists, finalErr),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        presentSpotifyDialog(context, trackItem, finalRemote);
                    }
                });
            }
        });
    }

    private static void presentSpotifyDialog(final Context context, final VideoItem trackItem,
                                             final List<SpotifyPlaylist> playlists) {
        List<String> labels = new ArrayList<>();
        for (SpotifyPlaylist pl : playlists) {
            labels.add(context.getString(R.string.prefix_spotify, pl.name));
        }
        labels.add(context.getString(R.string.picker_create_spotify_opt));
        labels.add(context.getString(R.string.picker_save_local_opt));

        new AlertDialog.Builder(context)
                .setTitle(R.string.picker_add_spotify_title)
                .setItems(labels.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which < playlists.size()) {
                            addTrackToSpotifyPlaylist(context, playlists.get(which), trackItem.spotifyUri);
                        } else if (which == playlists.size()) {
                            promptCreateSpotifyPlaylist(context, trackItem.spotifyUri);
                        } else {
                            showLocalOnlyPicker(context, trackItem);
                        }
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private static void addTrackToSpotifyPlaylist(final Context context, final SpotifyPlaylist pl,
                                                  final String trackUri) {
        final Handler main = new Handler(Looper.getMainLooper());
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    new SpotifyApiClient(context).addTrackToPlaylist(pl.id, trackUri);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(context,
                                    context.getString(R.string.toast_added_to_spotify, pl.name),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            handleSpotifyWriteError(context, e.getMessage());
                        }
                    });
                }
            }
        });
    }

    private static void promptCreateSpotifyPlaylist(final Context context, final String trackUri) {
        final EditText input = new EditText(context);
        input.setHint(R.string.hint_new_spotify_playlist);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        LinearLayout wrap = new LinearLayout(context);
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(context)
                .setTitle(R.string.dialog_create_spotify_title)
                .setView(wrap)
                .setPositiveButton(R.string.btn_create_and_add, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final String title = input.getText().toString().trim();
                        if (title.isEmpty()) return;
                        final Handler main = new Handler(Looper.getMainLooper());
                        EXECUTOR.execute(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    SpotifyApiClient api = new SpotifyApiClient(context);
                                    SpotifyPlaylist created = api.createPlaylist(
                                            title, context.getString(R.string.spotify_created_from_oldtube));
                                    api.addTrackToPlaylist(created.id, trackUri);
                                    main.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            Toast.makeText(context,
                                                    context.getString(R.string.toast_spotify_playlist_created, title),
                                                    Toast.LENGTH_SHORT).show();
                                        }
                                    });
                                } catch (final Exception e) {
                                    main.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            handleSpotifyWriteError(context, e.getMessage());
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

    private static void handleSpotifyWriteError(Context context, String msg) {
        if (msg != null && (msg.contains("403") || msg.toLowerCase().contains("scope"))) {
            new AlertDialog.Builder(context)
                    .setTitle(R.string.dialog_spotify_write_scope_title)
                    .setMessage(R.string.dialog_spotify_write_scope_msg)
                    .setPositiveButton(R.string.action_understood, null)
                    .show();
        } else {
            Toast.makeText(context, context.getString(R.string.error_add_spotify, msg), Toast.LENGTH_LONG).show();
        }
    }

    private static void showLocalOnlyPicker(final Context context, final VideoItem video) {
        final List<PlaylistModel> locals = OldTubeDbHelper.getInstance(context).getLocalPlaylists();
        presentDialog(context, video, locals, false);
    }

    private static void showYouTubeAndLocalPicker(final Context context, final VideoItem video) {
        final Handler main = new Handler(Looper.getMainLooper());
        final AuthPrefs prefs = new AuthPrefs(context);
        final OldTubeDbHelper db = OldTubeDbHelper.getInstance(context);

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                final List<PlaylistModel> allPlaylists = new ArrayList<>(db.getLocalPlaylists());
                if (prefs.isLoggedIn()) {
                    try {
                        List<PlaylistModel> remote = new YouTubeApiClient(context).getMyPlaylists();
                        for (PlaylistModel pm : remote) {
                            if (pm.itemCount >= 0) {
                                allPlaylists.add(pm);
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }

                main.post(new Runnable() {
                    @Override
                    public void run() {
                        presentDialog(context, video, allPlaylists, prefs.isLoggedIn());
                    }
                });
            }
        });
    }

    private static void presentDialog(final Context context, final VideoItem video,
                                      final List<PlaylistModel> playlists, final boolean loggedIn) {
        List<String> labels = new ArrayList<>();
        for (PlaylistModel pm : playlists) {
            labels.add(context.getString(
                    pm.isGooglePlaylist ? R.string.prefix_youtube : R.string.prefix_local, pm.title));
        }
        labels.add(context.getString(R.string.picker_create_local_opt));
        if (loggedIn) {
            labels.add(context.getString(R.string.picker_create_youtube_opt));
        }

        final CharSequence[] items = labels.toArray(new CharSequence[0]);
        new AlertDialog.Builder(context)
                .setTitle(R.string.picker_save_title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which < playlists.size()) {
                            saveToPlaylist(context, playlists.get(which), video);
                        } else if (which == playlists.size()) {
                            promptCreatePlaylist(context, video, false);
                        } else {
                            promptCreatePlaylist(context, video, true);
                        }
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private static void saveToPlaylist(final Context context, final PlaylistModel playlist, final VideoItem video) {
        final Handler main = new Handler(Looper.getMainLooper());
        if (!playlist.isGooglePlaylist) {
            boolean ok = OldTubeDbHelper.getInstance(context)
                    .addVideoToLocalPlaylist(Long.parseLong(playlist.id), video);
            Toast.makeText(context,
                    ok ? context.getString(R.string.toast_saved_to, playlist.title)
                            : context.getString(R.string.toast_save_failed),
                    Toast.LENGTH_SHORT).show();
            return;
        }

        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    new YouTubeApiClient(context).addVideoToPlaylist(playlist.id, video.videoId);
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(context,
                                    context.getString(R.string.toast_added_to_youtube, playlist.title),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(context,
                                    context.getString(R.string.error_prefix, e.getMessage()),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private static void promptCreatePlaylist(final Context context, final VideoItem video, final boolean googlePlaylist) {
        final EditText input = new EditText(context);
        input.setHint(R.string.hint_playlist_name);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        LinearLayout wrap = new LinearLayout(context);
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(context)
                .setTitle(googlePlaylist ? R.string.dialog_create_youtube_title : R.string.dialog_create_local_title)
                .setView(wrap)
                .setPositiveButton(R.string.btn_create_and_save, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final String title = input.getText().toString().trim();
                        if (title.isEmpty()) return;
                        if (!googlePlaylist) {
                            long id = OldTubeDbHelper.getInstance(context).createLocalPlaylist(title, "");
                            OldTubeDbHelper.getInstance(context).addVideoToLocalPlaylist(id, video);
                            Toast.makeText(context,
                                    context.getString(R.string.toast_saved_to, title),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            final Handler main = new Handler(Looper.getMainLooper());
                            EXECUTOR.execute(new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        YouTubeApiClient api = new YouTubeApiClient(context);
                                        PlaylistModel created = api.createPlaylist(title, "");
                                        api.addVideoToPlaylist(created.id, video.videoId);
                                        main.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                Toast.makeText(context,
                                                        R.string.toast_youtube_created_saved,
                                                        Toast.LENGTH_SHORT).show();
                                            }
                                        });
                                    } catch (final Exception e) {
                                        main.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                Toast.makeText(context,
                                                        context.getString(R.string.failed_prefix, e.getMessage()),
                                                        Toast.LENGTH_LONG).show();
                                            }
                                        });
                                    }
                                }
                            });
                        }
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }
}
