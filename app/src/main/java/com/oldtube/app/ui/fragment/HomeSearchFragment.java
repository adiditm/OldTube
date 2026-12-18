package com.oldtube.app.ui.fragment;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.auth.YouTubeApiClient;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.ui.PlayerActivity;
import com.oldtube.app.ui.PlaylistPickerDialog;
import com.oldtube.app.ui.adapter.VideoAdapter;
import com.oldtube.app.youtube.YouTubeExtractorService;

import org.schabi.newpipe.extractor.Page;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home feed (For You personalized feed, Subscriptions feed, Popular feed)
 * and YouTube video search with local search history chips.
 */
public class HomeSearchFragment extends Fragment {

    private enum FeedMode {
        FOR_YOU,
        SUBSCRIPTIONS,
        POPULAR,
        SEARCH
    }

    private EditText etSearch;
    private ImageButton btnSearch;
    private ImageButton btnClearSearch;
    private Button btnFeedForYou;
    private Button btnFeedSubs;
    private Button btnFeedPopular;
    private HorizontalScrollView hsvHistory;
    private LinearLayout chipContainer;
    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView rvVideos;
    private Button btnLoadMore;
    private ProgressBar progressCenter;
    private TextView tvEmpty;
    private TextView tvSectionHeader;

    private VideoAdapter adapter;
    private OldTubeDbHelper dbHelper;
    private AuthPrefs authPrefs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FeedMode currentMode = FeedMode.FOR_YOU;
    private String activeQuery = "";
    private Page nextPage = null;
    private boolean isLoading = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home_search, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        dbHelper = OldTubeDbHelper.getInstance(requireContext());
        authPrefs = new AuthPrefs(requireContext());

        etSearch = view.findViewById(R.id.et_search);
        btnSearch = view.findViewById(R.id.btn_search);
        btnClearSearch = view.findViewById(R.id.btn_clear_search);
        btnFeedForYou = view.findViewById(R.id.btn_feed_foryou);
        btnFeedSubs = view.findViewById(R.id.btn_feed_subs);
        btnFeedPopular = view.findViewById(R.id.btn_feed_popular);
        hsvHistory = view.findViewById(R.id.hsv_search_history);
        chipContainer = view.findViewById(R.id.ll_search_chips);
        swipeRefresh = view.findViewById(R.id.swipe_refresh);
        rvVideos = view.findViewById(R.id.rv_videos);
        btnLoadMore = view.findViewById(R.id.btn_load_more);
        progressCenter = view.findViewById(R.id.progress_center);
        tvEmpty = view.findViewById(R.id.tv_empty);
        tvSectionHeader = view.findViewById(R.id.tv_section_header);

        int cols = getResources().getInteger(R.integer.video_grid_columns);
        rvVideos.setLayoutManager(new GridLayoutManager(requireContext(), cols));

        adapter = new VideoAdapter(new VideoAdapter.Listener() {
            @Override
            public void onVideoClick(VideoItem item, int position) {
                PlayerActivity.start(requireContext(), item);
            }

            @Override
            public void onVideoMoreClick(final VideoItem item, int position) {
                showVideoActions(item);
            }
        });
        rvVideos.setAdapter(adapter);

        btnFeedForYou.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etSearch.setText("");
                loadForYouFeed();
            }
        });

        btnFeedSubs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etSearch.setText("");
                loadSubscriptionsFeed();
            }
        });

        btnFeedPopular.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etSearch.setText("");
                loadTrending();
            }
        });

        btnSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                performSearch(etSearch.getText().toString().trim());
            }
        });

        btnClearSearch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                etSearch.setText("");
                activeQuery = "";
                nextPage = null;
                btnLoadMore.setVisibility(View.GONE);
                loadForYouFeed();
            }
        });

        etSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    performSearch(etSearch.getText().toString().trim());
                    return true;
                }
                return false;
            }
        });

        swipeRefresh.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            @Override
            public void onRefresh() {
                if (currentMode == FeedMode.SEARCH && !activeQuery.isEmpty()) {
                    performSearch(activeQuery);
                } else if (currentMode == FeedMode.SUBSCRIPTIONS) {
                    loadSubscriptionsFeed();
                } else if (currentMode == FeedMode.POPULAR) {
                    loadTrending();
                } else {
                    loadForYouFeed();
                }
            }
        });

        btnLoadMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!isLoading && !activeQuery.isEmpty() && nextPage != null) {
                    loadMoreSearch();
                }
            }
        });

        refreshSearchChips();
        loadForYouFeed();
    }

    public void refreshOnAuthChanged() {
        if (!isAdded()) return;
        if (currentMode == FeedMode.FOR_YOU || currentMode == FeedMode.SUBSCRIPTIONS) {
            isLoading = false;
            if (currentMode == FeedMode.SUBSCRIPTIONS) loadSubscriptionsFeed();
            else loadForYouFeed();
        }
    }

    private void updateModeButtons(FeedMode mode) {
        currentMode = mode;
        btnFeedForYou.setBackgroundResource(mode == FeedMode.FOR_YOU ? R.drawable.bg_btn_red : R.drawable.bg_btn_dark);
        btnFeedSubs.setBackgroundResource(mode == FeedMode.SUBSCRIPTIONS ? R.drawable.bg_btn_red : R.drawable.bg_btn_dark);
        btnFeedPopular.setBackgroundResource(mode == FeedMode.POPULAR ? R.drawable.bg_btn_red : R.drawable.bg_btn_dark);
    }

    private void showVideoActions(final VideoItem item) {
        String[] actions = {
                getString(R.string.action_play_video),
                getString(R.string.action_save_to_playlist)
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(item.title)
                .setItems(actions, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            PlayerActivity.start(requireContext(), item);
                        } else {
                            PlaylistPickerDialog.show(requireContext(), item);
                        }
                    }
                })
                .show();
    }

    private void refreshSearchChips() {
        chipContainer.removeAllViews();
        List<String> queries = dbHelper.getSearchHistory(10);
        if (queries.isEmpty()) {
            hsvHistory.setVisibility(View.GONE);
            return;
        }
        hsvHistory.setVisibility(View.VISIBLE);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (final String q : queries) {
            TextView chip = (TextView) inflater.inflate(R.layout.item_search_chip, chipContainer, false);
            chip.setText(q);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    etSearch.setText(q);
                    performSearch(q);
                }
            });
            chip.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    dbHelper.deleteSearchQuery(q);
                    refreshSearchChips();
                    Toast.makeText(requireContext(),
                            getString(R.string.toast_search_deleted, q), Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            chipContainer.addView(chip);
        }
    }

    private void hideKeyboard() {
        if (getActivity() == null) return;
        InputMethodManager imm = (InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && etSearch.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }

    private void loadForYouFeed() {
        if (isLoading) return;
        isLoading = true;
        updateModeButtons(FeedMode.FOR_YOU);
        activeQuery = "";
        nextPage = null;
        btnLoadMore.setVisibility(View.GONE);
        tvEmpty.setVisibility(View.GONE);
        tvSectionHeader.setText(authPrefs.isLoggedIn()
                ? R.string.section_for_you_signed_in
                : R.string.section_for_you_guest);
        if (!swipeRefresh.isRefreshing() && adapter.getItemCount() == 0) {
            progressCenter.setVisibility(View.VISIBLE);
        }

        final boolean loggedIn = authPrefs.isLoggedIn();
        executor.execute(new Runnable() {
            @Override
            public void run() {
                Map<String, VideoItem> merged = new LinkedHashMap<>();
                try {
                    String seedVideoId = null;

                    // 1. Subscribed channels & liked videos when logged in with Google
                    if (loggedIn) {
                        try {
                            YouTubeApiClient api = new YouTubeApiClient(requireContext());
                            List<VideoItem> subFeed = api.getSubscriptionFeed(6, 3);
                            for (VideoItem v : subFeed) {
                                merged.put(v.videoId, v);
                            }
                            List<VideoItem> liked = api.getLikedVideos(5);
                            if (!liked.isEmpty()) {
                                seedVideoId = liked.get(0).videoId;
                                for (VideoItem v : liked) {
                                    if (!merged.containsKey(v.videoId)) {
                                        merged.put(v.videoId, v);
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }

                    // 2. Local watch history & related videos from last watched or liked video
                    List<VideoItem> history = dbHelper.getWatchHistory(5);
                    if (!history.isEmpty()) {
                        seedVideoId = history.get(0).videoId;
                    }
                    if (seedVideoId != null && !seedVideoId.isEmpty()) {
                        try {
                            List<VideoItem> related = YouTubeExtractorService.getRelatedVideos(seedVideoId);
                            for (VideoItem v : related) {
                                if (!merged.containsKey(v.videoId)) {
                                    merged.put(v.videoId, v);
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }

                    // 3. Recent search topic if still sparse
                    if (merged.size() < 6) {
                        List<String> searches = dbHelper.getSearchHistory(2);
                        for (String q : searches) {
                            try {
                                List<VideoItem> res = YouTubeExtractorService.searchVideos(q, null).items;
                                for (VideoItem v : res) {
                                    if (!merged.containsKey(v.videoId)) {
                                        merged.put(v.videoId, v);
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                        }
                    }

                    // 4. Fallback to popular feed if user has no login and no history yet
                    if (merged.isEmpty()) {
                        for (VideoItem v : YouTubeExtractorService.getTrendingVideos()) {
                            merged.put(v.videoId, v);
                        }
                    }
                } catch (Exception ignored) {
                }

                final List<VideoItem> result = new ArrayList<>(merged.values());
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!isAdded()) return;
                        isLoading = false;
                        progressCenter.setVisibility(View.GONE);
                        swipeRefresh.setRefreshing(false);
                        adapter.setItems(result);
                        tvEmpty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
                        if (result.isEmpty()) {
                            tvEmpty.setText(R.string.empty_for_you);
                        }
                    }
                });
            }
        });
    }

    private void loadSubscriptionsFeed() {
        if (isLoading) return;
        updateModeButtons(FeedMode.SUBSCRIPTIONS);
        activeQuery = "";
        nextPage = null;
        btnLoadMore.setVisibility(View.GONE);
        tvSectionHeader.setText(R.string.section_subscriptions);

        if (!authPrefs.isLoggedIn()) {
            adapter.setItems(new ArrayList<VideoItem>());
            progressCenter.setVisibility(View.GONE);
            swipeRefresh.setRefreshing(false);
            tvEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText(R.string.empty_subscriptions_login);
            return;
        }

        isLoading = true;
        tvEmpty.setVisibility(View.GONE);
        if (!swipeRefresh.isRefreshing()) {
            progressCenter.setVisibility(View.VISIBLE);
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<VideoItem> list = new YouTubeApiClient(requireContext()).getSubscriptionFeed(10, 3);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            progressCenter.setVisibility(View.GONE);
                            swipeRefresh.setRefreshing(false);
                            adapter.setItems(list);
                            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                            if (list.isEmpty()) {
                                tvEmpty.setText(R.string.empty_subscriptions_none);
                            }
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            progressCenter.setVisibility(View.GONE);
                            swipeRefresh.setRefreshing(false);
                            tvEmpty.setVisibility(View.VISIBLE);
                            tvEmpty.setText(getString(R.string.error_load_subscriptions, e.getMessage()));
                        }
                    });
                }
            }
        });
    }

    private void loadTrending() {
        if (isLoading) return;
        isLoading = true;
        updateModeButtons(FeedMode.POPULAR);
        activeQuery = "";
        nextPage = null;
        tvSectionHeader.setText(R.string.section_popular_now);
        btnLoadMore.setVisibility(View.GONE);
        tvEmpty.setVisibility(View.GONE);
        if (!swipeRefresh.isRefreshing() && adapter.getItemCount() == 0) {
            progressCenter.setVisibility(View.VISIBLE);
        }

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final List<VideoItem> list = YouTubeExtractorService.getTrendingVideos();
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            progressCenter.setVisibility(View.GONE);
                            swipeRefresh.setRefreshing(false);
                            adapter.setItems(list);
                            tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
                            if (list.isEmpty()) {
                                tvEmpty.setText(R.string.empty_popular);
                            }
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            progressCenter.setVisibility(View.GONE);
                            swipeRefresh.setRefreshing(false);
                            if (adapter.getItemCount() == 0) {
                                tvEmpty.setVisibility(View.VISIBLE);
                                tvEmpty.setText(getString(R.string.error_load_home, e.getMessage()));
                            }
                        }
                    });
                }
            }
        });
    }

    private void performSearch(final String query) {
        if (query.isEmpty()) {
            loadForYouFeed();
            return;
        }
        hideKeyboard();
        dbHelper.recordSearch(query);
        refreshSearchChips();

        isLoading = true;
        updateModeButtons(FeedMode.SEARCH);
        activeQuery = query;
        nextPage = null;
        tvSectionHeader.setText(getString(R.string.section_search_results, query));
        btnLoadMore.setVisibility(View.GONE);
        tvEmpty.setVisibility(View.GONE);
        progressCenter.setVisibility(View.VISIBLE);

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final YouTubeExtractorService.SearchResult res =
                            YouTubeExtractorService.searchVideos(query, null);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            progressCenter.setVisibility(View.GONE);
                            swipeRefresh.setRefreshing(false);
                            adapter.setItems(res.items);
                            nextPage = res.nextPage;
                            btnLoadMore.setVisibility(nextPage != null ? View.VISIBLE : View.GONE);
                            tvEmpty.setVisibility(res.items.isEmpty() ? View.VISIBLE : View.GONE);
                            if (res.items.isEmpty()) {
                                tvEmpty.setText(getString(R.string.empty_search_results, query));
                            }
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            progressCenter.setVisibility(View.GONE);
                            swipeRefresh.setRefreshing(false);
                            Toast.makeText(requireContext(),
                                    getString(R.string.error_search_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void loadMoreSearch() {
        isLoading = true;
        btnLoadMore.setEnabled(false);
        btnLoadMore.setText(R.string.loading_dots);
        final String query = activeQuery;
        final Page pageToFetch = nextPage;

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final YouTubeExtractorService.SearchResult res =
                            YouTubeExtractorService.searchVideos(query, pageToFetch);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            btnLoadMore.setEnabled(true);
                            btnLoadMore.setText(R.string.action_load_more);
                            adapter.appendItems(res.items);
                            nextPage = res.nextPage;
                            btnLoadMore.setVisibility(nextPage != null ? View.VISIBLE : View.GONE);
                        }
                    });
                } catch (final Exception e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            isLoading = false;
                            btnLoadMore.setEnabled(true);
                            btnLoadMore.setText(R.string.action_load_more);
                            Toast.makeText(requireContext(), R.string.error_load_more, Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
