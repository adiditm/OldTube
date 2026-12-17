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

import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.auth.YouTubeApiClient;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.PlaylistModel;
import com.oldtube.app.model.VideoItem;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reusable dialog to save a video into either a Local Playlist or a Google YouTube Playlist.
 */
public final class PlaylistPickerDialog {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private PlaylistPickerDialog() {}

    public static void show(final Context context, final VideoItem video) {
        if (video == null || video.videoId == null) return;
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
                            // Liked Videos playlist cannot be edited via playlistItems.insert
                            if (!"Video yang Disukai".equals(pm.title)) {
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
            labels.add((pm.isGooglePlaylist ? "[Google] " : "[Lokal] ") + pm.title);
        }
        labels.add("+ Buat Playlist Lokal Baru...");
        if (loggedIn) {
            labels.add("+ Buat Playlist YouTube Baru...");
        }

        final CharSequence[] items = labels.toArray(new CharSequence[0]);
        new AlertDialog.Builder(context)
                .setTitle("Simpan ke Playlist")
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
                .setNegativeButton("Batal", null)
                .show();
    }

    private static void saveToPlaylist(final Context context, final PlaylistModel playlist, final VideoItem video) {
        final Handler main = new Handler(Looper.getMainLooper());
        if (!playlist.isGooglePlaylist) {
            boolean ok = OldTubeDbHelper.getInstance(context)
                    .addVideoToLocalPlaylist(Long.parseLong(playlist.id), video);
            Toast.makeText(context,
                    ok ? "Disimpan ke " + playlist.title : "Gagal menyimpan",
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
                            Toast.makeText(context, "Ditambahkan ke playlist Google: " + playlist.title, Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(context, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private static void promptCreatePlaylist(final Context context, final VideoItem video, final boolean googlePlaylist) {
        final EditText input = new EditText(context);
        input.setHint("Nama playlist");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        LinearLayout wrap = new LinearLayout(context);
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(context)
                .setTitle(googlePlaylist ? "Buat Playlist YouTube" : "Buat Playlist Lokal")
                .setView(wrap)
                .setPositiveButton("Buat & Simpan", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final String title = input.getText().toString().trim();
                        if (title.isEmpty()) return;
                        if (!googlePlaylist) {
                            long id = OldTubeDbHelper.getInstance(context).createLocalPlaylist(title, "");
                            OldTubeDbHelper.getInstance(context).addVideoToLocalPlaylist(id, video);
                            Toast.makeText(context, "Disimpan ke " + title, Toast.LENGTH_SHORT).show();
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
                                                Toast.makeText(context, "Playlist YouTube dibuat & video disimpan!", Toast.LENGTH_SHORT).show();
                                            }
                                        });
                                    } catch (final Exception e) {
                                        main.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                Toast.makeText(context, "Gagal: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                            }
                                        });
                                    }
                                }
                            });
                        }
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }
}
