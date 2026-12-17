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
import com.oldtube.app.model.SpotifyTrack;
import com.oldtube.app.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * RecyclerView adapter for Spotify tracks.
 */
public class SpotifyTrackAdapter extends RecyclerView.Adapter<SpotifyTrackAdapter.VH> {

    public interface Listener {
        void onTrackClick(SpotifyTrack track, int position);
        void onTrackMoreClick(SpotifyTrack track, int position);
    }

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .format(DecodeFormat.PREFER_RGB_565)
            .centerCrop()
            .placeholder(R.drawable.bg_thumb_placeholder)
            .error(R.drawable.bg_thumb_placeholder);

    private final List<SpotifyTrack> items = new ArrayList<>();
    private final Listener listener;

    public SpotifyTrackAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<SpotifyTrack> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    public List<SpotifyTrack> getItems() {
        return new ArrayList<>(items);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_spotify_track, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull final VH h, int position) {
        SpotifyTrack t = items.get(position);
        h.tvTitle.setText(t.title != null ? t.title : "");
        String sub = t.artist != null ? t.artist : "";
        if (t.album != null && !t.album.isEmpty()) {
            sub = sub.isEmpty() ? t.album : (sub + " • " + t.album);
        }
        h.tvArtist.setText(sub);
        h.tvDuration.setText(t.durationMs > 0 ? FormatUtils.formatTimeMs(t.durationMs) : "");

        if (t.albumArtUrl != null && !t.albumArtUrl.isEmpty()) {
            Glide.with(h.ivCover.getContext()).load(t.albumArtUrl).apply(GLIDE_OPTS).into(h.ivCover);
        } else {
            h.ivCover.setImageResource(R.drawable.bg_thumb_placeholder);
        }

        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int pos = h.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onTrackClick(items.get(pos), pos);
                }
            }
        });

        h.btnMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int pos = h.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onTrackMoreClick(items.get(pos), pos);
                }
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView ivCover;
        final TextView tvTitle;
        final TextView tvArtist;
        final TextView tvDuration;
        final ImageButton btnMore;

        VH(@NonNull View itemView) {
            super(itemView);
            ivCover = itemView.findViewById(R.id.iv_sp_cover);
            tvTitle = itemView.findViewById(R.id.tv_sp_title);
            tvArtist = itemView.findViewById(R.id.tv_sp_artist);
            tvDuration = itemView.findViewById(R.id.tv_sp_duration);
            btnMore = itemView.findViewById(R.id.btn_sp_more);
        }
    }
}
