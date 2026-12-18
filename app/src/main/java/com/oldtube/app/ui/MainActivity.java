package com.oldtube.app.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.google.android.material.bottomnavigation.BottomNavigationView;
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

    private BottomNavigationView bottomNav;
    private TextView tvAccountBadge;
    private AuthPrefs authPrefs;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        authPrefs = new AuthPrefs(this);
        tvAccountBadge = findViewById(R.id.tv_header_account);
        bottomNav = findViewById(R.id.bottom_nav);

        tvAccountBadge.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                bottomNav.setSelectedItemId(R.id.nav_account);
            }
        });

        initFragments(savedInstanceState);
        setupNavigation();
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
            bottomNav.setSelectedItemId(R.id.nav_spotify);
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
        bottomNav.setOnNavigationItemSelectedListener(new BottomNavigationView.OnNavigationItemSelectedListener() {
            @Override
            public boolean onNavigationItemSelected(@NonNull MenuItem item) {
                int id = item.getItemId();
                if (id == R.id.nav_home) {
                    switchTo(homeFragment);
                    return true;
                } else if (id == R.id.nav_spotify) {
                    switchTo(spotifyFragment);
                    return true;
                } else if (id == R.id.nav_playlists) {
                    switchTo(playlistsFragment);
                    playlistsFragment.reload();
                    return true;
                } else if (id == R.id.nav_history) {
                    switchTo(historyFragment);
                    historyFragment.reload();
                    return true;
                } else if (id == R.id.nav_account) {
                    switchTo(accountFragment);
                    return true;
                }
                return false;
            }
        });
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
