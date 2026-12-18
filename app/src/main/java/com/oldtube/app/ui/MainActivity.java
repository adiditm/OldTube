package com.oldtube.app.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.ui.fragment.AccountFragment;
import com.oldtube.app.ui.fragment.HistoryFragment;
import com.oldtube.app.ui.fragment.HomeSearchFragment;
import com.oldtube.app.ui.fragment.PlaylistsFragment;
import com.oldtube.app.ui.fragment.SpotifyFragment;

/**
 * Main navigation host optimized for Android 4.4 KitKat phones and 1280x800 tablets.
 */
public class MainActivity extends AppCompatActivity implements AccountFragment.AuthStateListener {

    private static final String TAG_HOME = "home";
    private static final String TAG_SPOTIFY = "spotify";
    private static final String TAG_PLAYLISTS = "playlists";
    private static final String TAG_HISTORY = "history";
    private static final String TAG_ACCOUNT = "account";

    private HomeSearchFragment homeFragment;
    private SpotifyFragment spotifyFragment;
    private PlaylistsFragment playlistsFragment;
    private HistoryFragment historyFragment;
    private AccountFragment accountFragment;
    private Fragment activeFragment;

    private View btnHeaderEq;
    private TextView tvAccountBadge;
    private AuthPrefs authPrefs;

    private View tabHome;
    private View tabSpotify;
    private View tabPlaylists;
    private View tabHistory;
    private View tabEqualizer;
    private View tabAccount;

    private ImageView ivNavHome;
    private ImageView ivNavSpotify;
    private ImageView ivNavPlaylists;
    private ImageView ivNavHistory;
    private ImageView ivNavEqualizer;
    private ImageView ivNavAccount;

    private TextView tvNavHome;
    private TextView tvNavSpotify;
    private TextView tvNavPlaylists;
    private TextView tvNavHistory;
    private TextView tvNavEqualizer;
    private TextView tvNavAccount;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        authPrefs = new AuthPrefs(this);
        btnHeaderEq = findViewById(R.id.btn_header_eq);
        tvAccountBadge = findViewById(R.id.tv_header_account);

        tabHome = findViewById(R.id.nav_tab_home);
        tabSpotify = findViewById(R.id.nav_tab_spotify);
        tabPlaylists = findViewById(R.id.nav_tab_playlists);
        tabHistory = findViewById(R.id.nav_tab_history);
        tabEqualizer = findViewById(R.id.nav_tab_equalizer);
        tabAccount = findViewById(R.id.nav_tab_account);

        ivNavHome = findViewById(R.id.iv_nav_home);
        ivNavSpotify = findViewById(R.id.iv_nav_spotify);
        ivNavPlaylists = findViewById(R.id.iv_nav_playlists);
        ivNavHistory = findViewById(R.id.iv_nav_history);
        ivNavEqualizer = findViewById(R.id.iv_nav_equalizer);
        ivNavAccount = findViewById(R.id.iv_nav_account);

        tvNavHome = findViewById(R.id.tv_nav_home);
        tvNavSpotify = findViewById(R.id.tv_nav_spotify);
        tvNavPlaylists = findViewById(R.id.tv_nav_playlists);
        tvNavHistory = findViewById(R.id.tv_nav_history);
        tvNavEqualizer = findViewById(R.id.tv_nav_equalizer);
        tvNavAccount = findViewById(R.id.tv_nav_account);

        btnHeaderEq.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                EqualizerDialog.show(MainActivity.this);
            }
        });

        tvAccountBadge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(R.id.nav_tab_account);
            }
        });

        initFragments(savedInstanceState);
        setupNavigation();
        updateTabHighlight(R.id.nav_tab_home);
        updateAccountBadge();
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (data != null && "oldtube".equals(data.getScheme()) && "spotify-callback".equals(data.getHost())) {
            selectTab(R.id.nav_tab_spotify);
            if (spotifyFragment != null) {
                spotifyFragment.handleAuthRedirectUri(data);
            }
        }
    }

    private void initFragments(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            homeFragment = (HomeSearchFragment) getSupportFragmentManager().findFragmentByTag(TAG_HOME);
            spotifyFragment = (SpotifyFragment) getSupportFragmentManager().findFragmentByTag(TAG_SPOTIFY);
            playlistsFragment = (PlaylistsFragment) getSupportFragmentManager().findFragmentByTag(TAG_PLAYLISTS);
            historyFragment = (HistoryFragment) getSupportFragmentManager().findFragmentByTag(TAG_HISTORY);
            accountFragment = (AccountFragment) getSupportFragmentManager().findFragmentByTag(TAG_ACCOUNT);
        }

        FragmentTransaction ft = getSupportFragmentManager().beginTransaction();
        if (homeFragment == null) {
            homeFragment = new HomeSearchFragment();
            ft.add(R.id.fragment_container, homeFragment, TAG_HOME);
        }
        if (spotifyFragment == null) {
            spotifyFragment = new SpotifyFragment();
            ft.add(R.id.fragment_container, spotifyFragment, TAG_SPOTIFY).hide(spotifyFragment);
        }
        if (playlistsFragment == null) {
            playlistsFragment = new PlaylistsFragment();
            ft.add(R.id.fragment_container, playlistsFragment, TAG_PLAYLISTS).hide(playlistsFragment);
        }
        if (historyFragment == null) {
            historyFragment = new HistoryFragment();
            ft.add(R.id.fragment_container, historyFragment, TAG_HISTORY).hide(historyFragment);
        }
        if (accountFragment == null) {
            accountFragment = new AccountFragment();
            ft.add(R.id.fragment_container, accountFragment, TAG_ACCOUNT).hide(accountFragment);
        }
        ft.commitNow();
        activeFragment = homeFragment;
    }

    private void setupNavigation() {
        View.OnClickListener tabListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int id = v.getId();
                if (id == R.id.nav_tab_equalizer) {
                    EqualizerDialog.show(MainActivity.this);
                    return;
                }
                selectTab(id);
            }
        };
        tabHome.setOnClickListener(tabListener);
        tabSpotify.setOnClickListener(tabListener);
        tabPlaylists.setOnClickListener(tabListener);
        tabHistory.setOnClickListener(tabListener);
        tabEqualizer.setOnClickListener(tabListener);
        tabAccount.setOnClickListener(tabListener);
    }

    private void selectTab(int tabId) {
        if (tabId == R.id.nav_tab_home) {
            switchTo(homeFragment);
        } else if (tabId == R.id.nav_tab_spotify) {
            switchTo(spotifyFragment);
        } else if (tabId == R.id.nav_tab_playlists) {
            switchTo(playlistsFragment);
            playlistsFragment.reload();
        } else if (tabId == R.id.nav_tab_history) {
            switchTo(historyFragment);
            historyFragment.reload();
        } else if (tabId == R.id.nav_tab_account) {
            switchTo(accountFragment);
        }
        updateTabHighlight(tabId);
    }

    private void updateTabHighlight(int selectedTabId) {
        int activeColor = ContextCompat.getColor(this, R.color.text_primary);
        int inactiveColor = ContextCompat.getColor(this, R.color.text_secondary);

        setTabStyle(ivNavHome, tvNavHome, selectedTabId == R.id.nav_tab_home, activeColor, inactiveColor);
        setTabStyle(ivNavSpotify, tvNavSpotify, selectedTabId == R.id.nav_tab_spotify, activeColor, inactiveColor);
        setTabStyle(ivNavPlaylists, tvNavPlaylists, selectedTabId == R.id.nav_tab_playlists, activeColor, inactiveColor);
        setTabStyle(ivNavHistory, tvNavHistory, selectedTabId == R.id.nav_tab_history, activeColor, inactiveColor);
        setTabStyle(ivNavEqualizer, tvNavEqualizer, false, activeColor, inactiveColor);
        setTabStyle(ivNavAccount, tvNavAccount, selectedTabId == R.id.nav_tab_account, activeColor, inactiveColor);
    }

    private void setTabStyle(ImageView icon, TextView label, boolean active, int activeColor, int inactiveColor) {
        int color = active ? activeColor : inactiveColor;
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(color));
        label.setTextColor(color);
        label.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void switchTo(Fragment target) {
        if (target == activeFragment) return;
        getSupportFragmentManager().beginTransaction()
                .hide(activeFragment)
                .show(target)
                .commit();
        activeFragment = target;
    }

    private void updateAccountBadge() {
        if (authPrefs.isLoggedIn()) {
            String name = authPrefs.getUserName();
            tvAccountBadge.setText(!name.isEmpty() ? name : getString(R.string.account_google_active));
        } else {
            tvAccountBadge.setText(R.string.action_sign_in);
        }
    }

    @Override
    public void onAuthStateChanged() {
        updateAccountBadge();
        if (playlistsFragment != null) {
            playlistsFragment.reload();
        }
        if (homeFragment != null) {
            homeFragment.refreshOnAuthChanged();
        }
    }
}
