package com.oldtube.app.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.RequestOptions;
import com.oldtube.app.R;
import com.oldtube.app.model.PlaylistModel;

import java.util.ArrayList;
import java.util.List;

/**
 * Displays both Google YouTube playlists and Local playlists.
 */
public class PlaylistAdapter extends RecyclerView.Adapter<PlaylistAdapter.VH> {

    public interface Listener {
        void onPlaylistClick(PlaylistModel playlist);
        void onPlaylistDeleteClick(PlaylistModel playlist);
    }

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .format(DecodeFormat.PREFER_RGB_565)
            .centerCrop()
            .placeholder(R.drawable.bg_thumb_placeholder)
            .error(R.drawable.bg_thumb_placeholder);

    private final List<PlaylistModel> items = new ArrayList<>();
    private final Listener listener;

    public PlaylistAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<PlaylistModel> list) {
        items.clear();
        if (list != null) {
            items.addAll(list);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_playlist, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull final VH h, int position) {
        final PlaylistModel pm = items.get(position);
        h.tvTitle.setText(pm.title);
        String badge = h.itemView.getContext().getString(
                pm.isGooglePlaylist ? R.string.playlist_badge_google : R.string.playlist_badge_local);
        String countText = pm.itemCount >= 0
                ? h.itemView.getContext().getString(R.string.playlist_count_videos, pm.itemCount)
                : h.itemView.getContext().getString(R.string.playlist_count_auto);
        h.tvSubtitle.setText(badge + " • " + countText);

        if (pm.thumbnailUrl != null && !pm.thumbnailUrl.isEmpty()) {
            Glide.with(h.ivThumb.getContext())
                    .load(pm.thumbnailUrl)
                    .apply(GLIDE_OPTS)
                    .into(h.ivThumb);
        } else {
            h.ivThumb.setImageResource(R.drawable.bg_thumb_placeholder);
        }

        h.btnDelete.setVisibility(!pm.isGooglePlaylist ? View.VISIBLE : View.GONE);

        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onPlaylistClick(pm);
            }
        });

        h.btnDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onPlaylistDeleteClick(pm);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView ivThumb;
        final TextView tvTitle;
        final TextView tvSubtitle;
        final ImageButton btnDelete;

        VH(@NonNull View itemView) {
            super(itemView);
            ivThumb = itemView.findViewById(R.id.iv_playlist_thumb);
            tvTitle = itemView.findViewById(R.id.tv_playlist_title);
            tvSubtitle = itemView.findViewById(R.id.tv_playlist_sub);
            btnDelete = itemView.findViewById(R.id.btn_delete_playlist);
        }
    }
}
