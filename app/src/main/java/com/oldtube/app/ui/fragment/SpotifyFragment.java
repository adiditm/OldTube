package com.oldtube.app.ui.fragment;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.oldtube.app.R;
import com.oldtube.app.model.SpotifyDevice;
import com.oldtube.app.model.SpotifyPlaylist;
import com.oldtube.app.model.SpotifyTrack;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.spotify.SpotifyApiClient;
import com.oldtube.app.spotify.SpotifyAuthManager;
import com.oldtube.app.spotify.SpotifyPrefs;
import com.oldtube.app.spotify.SpotifyPublicService;
import com.oldtube.app.ui.PlayerActivity;
import com.oldtube.app.ui.PlaylistPickerDialog;
import com.oldtube.app.ui.adapter.SpotifyPlaylistAdapter;
import com.oldtube.app.ui.adapter.SpotifyTrackAdapter;
import com.oldtube.app.util.QrCodeHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Spotify tab supporting instant No-Login public playlists, open.spotify.com links,
 * and no-login music search, plus optional OAuth PKCE login for personal playlists
 * and Spotify Connect remote playback.
 */
public class SpotifyFragment extends Fragment {

    private View svLogin;
    private View llWorkspace;
    private View cardQr;

    private EditText etClientId;
    private Button btnBackPublic;
    private Button btnLoginBrowser;
    private Button btnLoginQr;
    private Button btnPasteCallback;
    private ImageView ivQr;
    private Button btnCopyUrl;

    private TextView tvUser;
    private Button btnOpenLogin;
    private Button btnConnectBar;
    private Button btnLogout;
    private EditText etSearch;
    private ImageButton btnSearch;
    private Button btnTabPublic;
    private Button btnTabPlaylists;
    private Button btnTabLiked;
    private Button btnPlayAll;
    private View llPlaylistBar;
    private Button btnBack;
    private TextView tvPlaylistName;
    private RecyclerView rvContent;
    private ProgressBar progressBar;
    private TextView tvEmpty;

    private SpotifyPrefs prefs;
    private SpotifyAuthManager authManager;
    private SpotifyApiClient apiClient;

    private SpotifyPlaylistAdapter playlistAdapter;
    private SpotifyTrackAdapter trackAdapter;
    private boolean showingPublicMode = true;
    private String lastAuthUrl = "";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_spotify, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        prefs = new SpotifyPrefs(requireContext());
        authManager = new SpotifyAuthManager(requireContext());
        apiClient = new SpotifyApiClient(requireContext());

        bindViews(view);
        setupAdapters();
        bindEvents();
        refreshAuthUi();
    }

    private void bindViews(View v) {
        svLogin = v.findViewById(R.id.sv_spotify_login);
        llWorkspace = v.findViewById(R.id.ll_spotify_workspace);
        cardQr = v.findViewById(R.id.card_spotify_qr);

        etClientId = v.findViewById(R.id.et_spotify_client_id);
        btnBackPublic = v.findViewById(R.id.btn_spotify_back_public);
        btnLoginBrowser = v.findViewById(R.id.btn_spotify_login_browser);
        btnLoginQr = v.findViewById(R.id.btn_spotify_login_qr);
        btnPasteCallback = v.findViewById(R.id.btn_spotify_paste_callback);
        ivQr = v.findViewById(R.id.iv_spotify_qr);
        btnCopyUrl = v.findViewById(R.id.btn_spotify_copy_url);

        tvUser = v.findViewById(R.id.tv_spotify_user);
        btnOpenLogin = v.findViewById(R.id.btn_spotify_open_login);
        btnConnectBar = v.findViewById(R.id.btn_spotify_connect_bar);
        btnLogout = v.findViewById(R.id.btn_spotify_logout);
        etSearch = v.findViewById(R.id.et_spotify_search);
        btnSearch = v.findViewById(R.id.btn_spotify_search);
        btnTabPublic = v.findViewById(R.id.btn_sp_tab_public);
        btnTabPlaylists = v.findViewById(R.id.btn_sp_tab_playlists);
        btnTabLiked = v.findViewById(R.id.btn_sp_tab_liked);
        btnPlayAll = v.findViewById(R.id.btn_sp_tab_play_all);
        llPlaylistBar = v.findViewById(R.id.ll_sp_playlist_bar);
        btnBack = v.findViewById(R.id.btn_sp_back);
        tvPlaylistName = v.findViewById(R.id.tv_sp_playlist_name);
        rvContent = v.findViewById(R.id.rv_spotify_content);
        progressBar = v.findViewById(R.id.progress_spotify);
        tvEmpty = v.findViewById(R.id.tv_spotify_empty);

        etClientId.setText(prefs.getClientId());
    }

    private void setupAdapters() {
        rvContent.setLayoutManager(new LinearLayoutManager(requireContext()));
        playlistAdapter = new SpotifyPlaylistAdapter(new SpotifyPlaylistAdapter.Listener() {
            @Override
            public void onPlaylistClick(SpotifyPlaylist playlist) {
                openPlaylist(playlist);
            }
        });
        trackAdapter = new SpotifyTrackAdapter(new SpotifyTrackAdapter.Listener() {
            @Override
            public void onTrackClick(SpotifyTrack track, int position) {
                playTracksInTablet(trackAdapter.getItems(), position);
            }

            @Override
            public void onTrackMoreClick(SpotifyTrack track, int position) {
                showTrackActions(track, position);
            }
        });
    }

    private void bindEvents() {
        btnOpenLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                llWorkspace.setVisibility(View.GONE);
                svLogin.setVisibility(View.VISIBLE);
            }
        });

        btnBackPublic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                svLogin.setVisibility(View.GONE);
                llWorkspace.setVisibility(View.VISIBLE);
            }
        });

        btnLoginBrowser.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String authUrl = prepareAuthUrl();
                if (authUrl == null) return;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)));
                } catch (Exception e) {
                    Toast.makeText(requireContext(), R.string.toast_no_browser, Toast.LENGTH_LONG).show();
                }
            }
        });

        btnLoginQr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String authUrl = prepareAuthUrl();
                if (authUrl == null) return;
                Bitmap bmp = QrCodeHelper.generateQrBitmap(authUrl, 340);
                if (bmp != null) {
                    ivQr.setImageBitmap(bmp);
                }
                cardQr.setVisibility(View.VISIBLE);
            }
        });

        btnCopyUrl.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (lastAuthUrl.isEmpty()) return;
                ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(
                            getString(R.string.label_spotify_auth_url), lastAuthUrl));
                    Toast.makeText(requireContext(), R.string.toast_spotify_url_copied, Toast.LENGTH_SHORT).show();
                }
            }
        });

        btnPasteCallback.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPasteCallbackDialog();
            }
        });

        btnLogout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                authManager.logout();
                refreshAuthUi();
            }
        });

        btnConnectBar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSpotifyConnectDialog();
            }
        });

        btnTabPublic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadPublicPlaylists();
            }
        });

        btnTabPlaylists.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (prefs.isLoggedIn()) {
                    loadMyPlaylists();
                } else {
                    SpotifyPlaylist indo = SpotifyPublicService.getFeaturedPublicPlaylists().get(0);
                    openPublicPlaylist(indo);
                }
            }
        });

        btnTabLiked.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadLikedTracks();
            }
        });

        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (showingPublicMode || !prefs.isLoggedIn()) {
                    loadPublicPlaylists();
                } else {
                    loadMyPlaylists();
                }
            }
        });

        btnPlayAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<SpotifyTrack> tracks = trackAdapter.getItems();
                if (!tracks.isEmpty()) {
                    playTracksInTablet(tracks, 0);
                }
            }
        });

        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleSearchOrLink(etSearch.getText().toString().trim());
            }
        });

        etSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    handleSearchOrLink(etSearch.getText().toString().trim());
                    return true;
                }
                return false;
            }
        });
    }

    private String prepareAuthUrl() {
        String clientId = etClientId.getText().toString().trim();
        if (clientId.contains("@")) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.dialog_not_email_spotify_title)
                    .setMessage(R.string.dialog_not_email_spotify_msg)
                    .setPositiveButton(R.string.action_ok, null)
                    .show();
            return null;
        }
        prefs.saveClientId(clientId);
        if (clientId.isEmpty()) {
            Toast.makeText(requireContext(), R.string.toast_enter_spotify_client_id, Toast.LENGTH_SHORT).show();
            return null;
        }
        try {
            lastAuthUrl = authManager.buildAuthorizeUrl();
            return lastAuthUrl;
        } catch (Exception e) {
            Toast.makeText(requireContext(), getString(R.string.error_prefix, e.getMessage()), Toast.LENGTH_LONG).show();
            return null;
        }
    }

    private void showPasteCallbackDialog() {
        final EditText input = new EditText(requireContext());
        input.setHint(R.string.hint_spotify_callback);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_paste_callback_title)
                .setView(input)
                .setPositiveButton(R.string.action_connect, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        handleCallbackInput(input.getText().toString().trim());
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    public void handleAuthRedirectUri(Uri uri) {
        if (uri == null) return;
        String error = uri.getQueryParameter("error");
        if (error != null && !error.isEmpty()) {
            Toast.makeText(requireContext(),
                    getString(R.string.toast_spotify_cancelled, error), Toast.LENGTH_LONG).show();
            return;
        }
        handleCallbackInput(uri.toString());
    }

    private void handleCallbackInput(final String codeOrUrl) {
        if (codeOrUrl.isEmpty()) return;
        Toast.makeText(requireContext(), R.string.toast_connecting_spotify, Toast.LENGTH_SHORT).show();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    authManager.exchangeCodeOrUrl(codeOrUrl);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            cardQr.setVisibility(View.GONE);
                            refreshAuthUi();
                            Toast.makeText(requireContext(), R.string.toast_spotify_connected, Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(),
                                    getString(R.string.failed_prefix, e.getMessage()), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void refreshAuthUi() {
        svLogin.setVisibility(View.GONE);
        llWorkspace.setVisibility(View.VISIBLE);

        boolean loggedIn = prefs.isLoggedIn();
        btnOpenLogin.setVisibility(loggedIn ? View.GONE : View.VISIBLE);
        btnConnectBar.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        btnLogout.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        btnTabLiked.setVisibility(loggedIn ? View.VISIBLE : View.GONE);

        if (loggedIn) {
            String name = prefs.getUserName();
            String prod = prefs.getUserProduct();
            tvUser.setText((!name.isEmpty() ? name : "Spotify") + " (" + prod + ")");
            btnTabPlaylists.setText(R.string.tab_spotify_my_playlists);
            loadMyPlaylists();
        } else {
            tvUser.setText(R.string.spotify_public_header);
            btnTabPlaylists.setText(R.string.tab_spotify_top50_indo);
            loadPublicPlaylists();
        }
    }

    private void loadPublicPlaylists() {
        showingPublicMode = true;
        llPlaylistBar.setVisibility(View.GONE);
        btnPlayAll.setVisibility(View.GONE);
        btnTabPublic.setBackgroundResource(R.drawable.bg_btn_spotify);
        btnTabPlaylists.setBackgroundResource(R.drawable.bg_btn_dark);
        btnTabLiked.setBackgroundResource(R.drawable.bg_btn_dark);
        progressBar.setVisibility(View.GONE);
        tvEmpty.setVisibility(View.GONE);
        rvContent.setAdapter(playlistAdapter);
        playlistAdapter.setItems(SpotifyPublicService.getFeaturedPublicPlaylists());
    }

    private void loadMyPlaylists() {
        showingPublicMode = false;
        llPlaylistBar.setVisibility(View.GONE);
        btnPlayAll.setVisibility(View.GONE);
        btnTabPublic.setBackgroundResource(R.drawable.bg_btn_dark);
        btnTabPlaylists.setBackgroundResource(R.drawable.bg_btn_spotify);
        btnTabLiked.setBackgroundResource(R.drawable.bg_btn_dark);
        rvContent.setAdapter(playlistAdapter);
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<SpotifyPlaylist> list = apiClient.getMyPlaylists();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressBar.setVisibility(View.GONE);
                            playlistAdapter.setItems(list);
                            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                            tvEmpty.setText(R.string.empty_spotify_playlists);
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void loadLikedTracks() {
        showingPublicMode = false;
        llPlaylistBar.setVisibility(View.GONE);
        btnTabPublic.setBackgroundResource(R.drawable.bg_btn_dark);
        btnTabPlaylists.setBackgroundResource(R.drawable.bg_btn_dark);
        btnTabLiked.setBackgroundResource(R.drawable.bg_btn_spotify);
        rvContent.setAdapter(trackAdapter);
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<SpotifyTrack> list = apiClient.getLikedTracks();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressBar.setVisibility(View.GONE);
                            trackAdapter.setItems(list);
                            btnPlayAll.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
                            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                            tvEmpty.setText(R.string.empty_spotify_liked);
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void openPlaylist(final SpotifyPlaylist playlist) {
        if (showingPublicMode || !prefs.isLoggedIn()) {
            openPublicPlaylist(playlist);
            return;
        }
        llPlaylistBar.setVisibility(View.VISIBLE);
        tvPlaylistName.setText(playlist.name);
        rvContent.setAdapter(trackAdapter);
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<SpotifyTrack> list = apiClient.getPlaylistTracks(playlist.id);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressBar.setVisibility(View.GONE);
                            trackAdapter.setItems(list);
                            btnPlayAll.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
                            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                            tvEmpty.setText(R.string.empty_spotify_playlist);
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void openPublicPlaylist(final SpotifyPlaylist playlist) {
        showingPublicMode = true;
        llPlaylistBar.setVisibility(View.VISIBLE);
        tvPlaylistName.setText(playlist.name);
        rvContent.setAdapter(trackAdapter);
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final SpotifyPublicService.PublicCollection col =
                            SpotifyPublicService.fetchPublicPlaylist(playlist.id);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressBar.setVisibility(View.GONE);
                            trackAdapter.setItems(col.tracks);
                            btnPlayAll.setVisibility(col.tracks.isEmpty() ? View.GONE : View.VISIBLE);
                            tvEmpty.setVisibility(col.tracks.isEmpty() ? View.VISIBLE : View.GONE);
                            tvEmpty.setText(R.string.empty_spotify_no_songs);
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void handleSearchOrLink(final String input) {
        if (input.isEmpty()) return;
        if (getActivity() != null) {
            InputMethodManager imm = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && etSearch.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
            }
        }

        if (SpotifyPublicService.isSpotifyLink(input)) {
            openSpotifyPublicLink(input);
            return;
        }

        btnTabPublic.setBackgroundResource(R.drawable.bg_btn_dark);
        btnTabPlaylists.setBackgroundResource(R.drawable.bg_btn_dark);
        btnTabLiked.setBackgroundResource(R.drawable.bg_btn_dark);
        llPlaylistBar.setVisibility(View.VISIBLE);
        tvPlaylistName.setText(getString(R.string.header_spotify_results, input));
        rvContent.setAdapter(trackAdapter);
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<SpotifyTrack> list = prefs.isLoggedIn()
                            ? apiClient.searchTracks(input)
                            : SpotifyPublicService.searchMusicWithoutLogin(input);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressBar.setVisibility(View.GONE);
                            trackAdapter.setItems(list);
                            btnPlayAll.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
                            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                            tvEmpty.setText(R.string.empty_spotify_song_not_found);
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void openSpotifyPublicLink(final String urlOrUri) {
        showingPublicMode = true;
        llPlaylistBar.setVisibility(View.VISIBLE);
        tvPlaylistName.setText(R.string.header_loading_spotify_link);
        rvContent.setAdapter(trackAdapter);
        progressBar.setVisibility(View.VISIBLE);
        tvEmpty.setVisibility(View.GONE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final SpotifyPublicService.PublicCollection col =
                            SpotifyPublicService.fetchPublicUrl(urlOrUri);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressBar.setVisibility(View.GONE);
                            tvPlaylistName.setText(col.title);
                            trackAdapter.setItems(col.tracks);
                            btnPlayAll.setVisibility(col.tracks.isEmpty() ? View.GONE : View.VISIBLE);
                            tvEmpty.setVisibility(col.tracks.isEmpty() ? View.VISIBLE : View.GONE);
                            tvEmpty.setText(R.string.empty_spotify_link_no_songs);
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void playTracksInTablet(List<SpotifyTrack> tracks, int startIndex) {
        ArrayList<VideoItem> queue = new ArrayList<>();
        for (SpotifyTrack t : tracks) {
            queue.add(t.toAudioBridgeVideoItem());
        }
        if (!queue.isEmpty()) {
            PlayerActivity.startQueue(requireContext(), queue, startIndex);
        }
    }

    private void showTrackActions(final SpotifyTrack track, final int position) {
        final List<String> opts = new ArrayList<>();
        final List<Integer> actionIds = new ArrayList<>();
        opts.add(getString(R.string.action_sp_play_full));
        actionIds.add(0);
        final boolean hasPreview = track.previewUrl != null && !track.previewUrl.isEmpty();
        if (hasPreview) {
            opts.add(getString(R.string.action_sp_play_preview));
            actionIds.add(1);
        }
        final boolean hasConnect = prefs.isLoggedIn() && track.uri != null && !track.uri.isEmpty();
        if (hasConnect) {
            opts.add(getString(R.string.action_sp_play_connect));
            actionIds.add(2);
        }
        opts.add(getString(R.string.action_sp_add_playlist));
        actionIds.add(3);

        new AlertDialog.Builder(requireContext())
                .setTitle(track.title + (track.artist != null && !track.artist.isEmpty() ? " — " + track.artist : ""))
                .setItems(opts.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int action = actionIds.get(which);
                        if (action == 0) {
                            playTracksInTablet(trackAdapter.getItems(), position);
                        } else if (action == 1) {
                            PlayerActivity.start(requireContext(), track.toPreviewVideoItem());
                        } else if (action == 2) {
                            playTrackOnSpotifyConnect(track);
                        } else {
                            PlaylistPickerDialog.show(requireContext(), track.toAudioBridgeVideoItem());
                        }
                    }
                })
                .show();
    }

    private void playTrackOnSpotifyConnect(final SpotifyTrack track) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    List<SpotifyDevice> devices = apiClient.getDevices();
                    if (devices.isEmpty()) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isAdded()) return;
                                Toast.makeText(requireContext(),
                                        R.string.toast_no_connect_devices,
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                        return;
                    }
                    String targetId = devices.get(0).id;
                    for (SpotifyDevice d : devices) {
                        if (d.isActive) {
                            targetId = d.id;
                            break;
                        }
                    }
                    apiClient.playOnConnect(targetId, null, Collections.singletonList(track.uri));
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            Toast.makeText(requireContext(),
                                    getString(R.string.toast_playing_connect, track.title), Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void showSpotifyConnectDialog() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<SpotifyDevice> devices = apiClient.getDevices();
                    final SpotifyApiClient.PlaybackState state = apiClient.getCurrentPlayback();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            StringBuilder msg = new StringBuilder();
                            if (state != null && state.trackTitle != null) {
                                msg.append(getString(state.isPlaying ? R.string.connect_now_playing : R.string.connect_paused))
                                        .append(state.trackTitle).append(" — ").append(state.artistName)
                                        .append(getString(R.string.connect_device_line, state.deviceName));
                            } else {
                                msg.append(getString(R.string.connect_no_active_track));
                            }
                            if (devices.isEmpty()) {
                                msg.append(getString(R.string.connect_no_devices));
                            } else {
                                msg.append(getString(R.string.connect_devices_header));
                                for (SpotifyDevice d : devices) {
                                    msg.append("• ").append(d.name).append(" (").append(d.type).append(")")
                                            .append(d.isActive ? getString(R.string.connect_device_active) : "").append("\n");
                                }
                            }

                            AlertDialog.Builder b = new AlertDialog.Builder(requireContext())
                                    .setTitle(R.string.dialog_spotify_connect_title)
                                    .setMessage(msg.toString())
                                    .setNegativeButton(R.string.action_close, null);

                            if (!devices.isEmpty()) {
                                final boolean isPlaying = state != null && state.isPlaying;
                                b.setPositiveButton(isPlaying ? R.string.btn_pause : R.string.btn_play, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        sendRemoteCmd("PUT", isPlaying ? "pause" : "play");
                                    }
                                });
                                b.setNeutralButton(R.string.btn_next_symbol, new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        sendRemoteCmd("POST", "next");
                                    }
                                });
                            }
                            b.show();
                        }
                    });
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void sendRemoteCmd(final String method, final String endpoint) {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    apiClient.sendPlayerCommand(method, endpoint);
                } catch (final Exception e) {
                    showLoadError(e.getMessage());
                }
            }
        });
    }

    private void showLoadError(final String msg) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                if (!isAdded()) return;
                progressBar.setVisibility(View.GONE);
                Toast.makeText(requireContext(),
                        getString(R.string.error_spotify_prefix, msg), Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
