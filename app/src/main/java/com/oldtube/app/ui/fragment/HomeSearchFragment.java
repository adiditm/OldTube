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
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.ui.PlayerActivity;
import com.oldtube.app.ui.PlaylistPickerDialog;
import com.oldtube.app.ui.adapter.VideoAdapter;
import com.oldtube.app.youtube.YouTubeExtractorService;

import org.schabi.newpipe.extractor.Page;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home trending feed and YouTube video search with local search history chips.
 */
public class HomeSearchFragment extends Fragment {

    private EditText etSearch;
    private ImageButton btnSearch;
    private ImageButton btnClearSearch;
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
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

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

        etSearch = view.findViewById(R.id.et_search);
        btnSearch = view.findViewById(R.id.btn_search);
        btnClearSearch = view.findViewById(R.id.btn_clear_search);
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
                loadTrending();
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
                if (activeQuery.isEmpty()) {
                    loadTrending();
                } else {
                    performSearch(activeQuery);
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
        loadTrending();
    }

    private void showVideoActions(final VideoItem item) {
        String[] actions = {"Putar Video", "Simpan ke Playlist"};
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
                    Toast.makeText(requireContext(), "Riwayat cari dihapus: " + q, Toast.LENGTH_SHORT).show();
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

    private void loadTrending() {
        if (isLoading) return;
        isLoading = true;
        activeQuery = "";
        nextPage = null;
        tvSectionHeader.setText("Populer Saat Ini");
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
                                tvEmpty.setText("Belum ada video populer. Coba ketik kata kunci pencarian di atas.");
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
                                tvEmpty.setText("Gagal memuat beranda: " + e.getMessage() + "\nGunakan pencarian di atas.");
                            }
                        }
                    });
                }
            }
        });
    }

    private void performSearch(final String query) {
        if (query.isEmpty()) {
            loadTrending();
            return;
        }
        hideKeyboard();
        dbHelper.recordSearch(query);
        refreshSearchChips();

        isLoading = true;
        activeQuery = query;
        nextPage = null;
        tvSectionHeader.setText("Hasil Pencarian: " + query);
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
                                tvEmpty.setText("Tidak ada hasil untuk \"" + query + "\".");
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
                            Toast.makeText(requireContext(), "Pencarian gagal: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        });
    }

    private void loadMoreSearch() {
        isLoading = true;
        btnLoadMore.setEnabled(false);
        btnLoadMore.setText("Memuat...");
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
                            btnLoadMore.setText("Muat Lebih Banyak");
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
                            btnLoadMore.setText("Muat Lebih Banyak");
                            Toast.makeText(requireContext(), "Gagal memuat halaman berikutnya", Toast.LENGTH_SHORT).show();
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
