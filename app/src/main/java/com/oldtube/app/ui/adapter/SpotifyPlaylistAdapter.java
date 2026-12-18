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
import com.oldtube.app.model.SpotifyPlaylist;

import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView adapter for Spotify playlists.
 */
public class SpotifyPlaylistAdapter extends RecyclerView.Adapter<SpotifyPlaylistAdapter.VH> {

    public interface Listener {
        void onPlaylistClick(SpotifyPlaylist playlist);
    }

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .format(DecodeFormat.PREFER_RGB_565)
            .centerCrop()
            .placeholder(R.drawable.bg_thumb_placeholder)
            .error(R.drawable.bg_thumb_placeholder);

    private final List<SpotifyPlaylist> items = new ArrayList<>();
    private final Listener listener;

    public SpotifyPlaylistAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<SpotifyPlaylist> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_playlist, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final SpotifyPlaylist pl = items.get(position);
        h.tvTitle.setText(pl.name);
        String owner = (pl.ownerName != null && !pl.ownerName.isEmpty()) ? (pl.ownerName + " • ") : "";
        h.tvSubtitle.setText(h.itemView.getContext().getString(
                R.string.spotify_playlist_sub, owner, pl.trackCount));
        h.btnDelete.setVisibility(View.GONE);

        if (pl.imageUrl != null && !pl.imageUrl.isEmpty()) {
            Glide.with(h.ivThumb.getContext()).load(pl.imageUrl).apply(GLIDE_OPTS).into(h.ivThumb);
        } else {
            h.ivThumb.setImageResource(R.drawable.bg_thumb_placeholder);
        }

        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onPlaylistClick(pl);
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
