package com.oldtube.app.ui.fragment;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.db.OldTubeDbHelper;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.ui.PlayerActivity;
import com.oldtube.app.ui.PlaylistPickerDialog;
import com.oldtube.app.ui.adapter.VideoAdapter;

import java.util.List;

/**
 * Watch history screen with resume timestamp badges, pause toggle, and clear actions.
 */
public class HistoryFragment extends Fragment {

    private SwitchCompat switchPause;
    private Button btnClearHistory;
    private RecyclerView rvHistory;
    private TextView tvEmpty;

    private VideoAdapter adapter;
    private OldTubeDbHelper dbHelper;
    private AuthPrefs authPrefs;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_history, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        dbHelper = OldTubeDbHelper.getInstance(requireContext());
        authPrefs = new AuthPrefs(requireContext());

        switchPause = view.findViewById(R.id.switch_pause_history);
        btnClearHistory = view.findViewById(R.id.btn_clear_history);
        rvHistory = view.findViewById(R.id.rv_history);
        tvEmpty = view.findViewById(R.id.tv_history_empty);

        int cols = getResources().getInteger(R.integer.video_grid_columns);
        rvHistory.setLayoutManager(new GridLayoutManager(requireContext(), cols));

        adapter = new VideoAdapter(new VideoAdapter.Listener() {
            @Override
            public void onVideoClick(VideoItem item, int position) {
                PlayerActivity.start(requireContext(), item);
            }

            @Override
            public void onVideoMoreClick(final VideoItem item, int position) {
                String[] actions = {
                        getString(R.string.action_resume_play),
                        getString(R.string.action_save_to_playlist),
                        getString(R.string.action_remove_history)
                };
                new AlertDialog.Builder(requireContext())
                        .setTitle(item.title)
                        .setItems(actions, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) {
                                    PlayerActivity.start(requireContext(), item);
                                } else if (which == 1) {
                                    PlaylistPickerDialog.show(requireContext(), item);
                                } else {
                                    dbHelper.deleteWatchHistoryItem(item.videoId);
                                    reload();
                                }
                            }
                        })
                        .show();
            }
        });
        adapter.setShowResumeBadge(true);
        rvHistory.setAdapter(adapter);

        switchPause.setChecked(authPrefs.isHistoryPaused());
        switchPause.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                authPrefs.setHistoryPaused(isChecked);
                Toast.makeText(requireContext(),
                        isChecked ? R.string.toast_history_paused : R.string.toast_history_active,
                        Toast.LENGTH_SHORT).show();
            }
        });

        btnClearHistory.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new AlertDialog.Builder(requireContext())
                        .setTitle(R.string.dialog_clear_history_title)
                        .setMessage(R.string.dialog_clear_history_msg)
                        .setPositiveButton(R.string.action_delete, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                dbHelper.clearWatchHistory();
                                reload();
                            }
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    public void reload() {
        if (!isAdded()) return;
        List<VideoItem> list = dbHelper.getWatchHistory(200);
        adapter.setItems(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }
}
