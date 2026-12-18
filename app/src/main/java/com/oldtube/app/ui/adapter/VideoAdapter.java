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
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.RequestOptions;
import com.oldtube.app.R;
import com.oldtube.app.model.VideoItem;
import com.oldtube.app.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Memory-efficient Video RecyclerView adapter using RGB_565 Glide decoding for KitKat.
 */
public class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.VH> {

    public interface Listener {
        void onVideoClick(VideoItem item, int position);
        void onVideoMoreClick(VideoItem item, int position);
    }

    private static final RequestOptions GLIDE_OPTS = new RequestOptions()
            .format(DecodeFormat.PREFER_RGB_565)
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .centerCrop()
            .placeholder(R.drawable.bg_thumb_placeholder)
            .error(R.drawable.bg_thumb_placeholder);

    private final List<VideoItem> items = new ArrayList<>();
    private final Listener listener;
    private boolean showResumeBadge = false;

    public VideoAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setShowResumeBadge(boolean show) {
        this.showResumeBadge = show;
    }

    public void setItems(List<VideoItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public void appendItems(List<VideoItem> moreItems) {
        if (moreItems == null || moreItems.isEmpty()) return;
        int start = items.size();
        items.addAll(moreItems);
        notifyItemRangeInserted(start, moreItems.size());
    }

    public ArrayList<VideoItem> getItemsCopy() {
        return new ArrayList<>(items);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_video, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull final VH h, int position) {
        final VideoItem item = items.get(position);
        h.tvTitle.setText(item.title != null ? item.title : "");

        StringBuilder meta = new StringBuilder();
        if (item.channelName != null && !item.channelName.isEmpty()) {
            meta.append(item.channelName);
        }
        if (item.viewCount > 0) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append(FormatUtils.formatViewCount(item.viewCount));
        }
        String uploadRel = FormatUtils.formatUploadDateCompact(item.uploadDate);
        if (!uploadRel.isEmpty()) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append(uploadRel);
        }
        if (showResumeBadge && item.lastPositionMs > 5_000L) {
            if (meta.length() > 0) meta.append(" • ");
            meta.append(h.itemView.getContext().getString(
                    R.string.resume_prefix, FormatUtils.formatTimeMs(item.lastPositionMs)));
        }
        h.tvMeta.setText(meta.toString());

        if (item.durationSec > 0) {
            h.tvDuration.setVisibility(View.VISIBLE);
            h.tvDuration.setText(FormatUtils.formatDuration(item.durationSec));
        } else {
            h.tvDuration.setVisibility(View.GONE);
        }

        String thumb = (item.thumbnailUrl != null && !item.thumbnailUrl.isEmpty())
                ? item.thumbnailUrl
                : FormatUtils.defaultThumbnail(item.videoId);

        Glide.with(h.ivThumb.getContext())
                .load(thumb)
                .apply(GLIDE_OPTS)
                .into(h.ivThumb);

        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int pos = h.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onVideoClick(items.get(pos), pos);
                }
            }
        });

        h.btnMore.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int pos = h.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && listener != null) {
                    listener.onVideoMoreClick(items.get(pos), pos);
                }
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView ivThumb;
        final TextView tvDuration;
        final TextView tvTitle;
        final TextView tvMeta;
        final ImageButton btnMore;

        VH(@NonNull View itemView) {
            super(itemView);
            ivThumb = itemView.findViewById(R.id.iv_thumb);
            tvDuration = itemView.findViewById(R.id.tv_duration);
            tvTitle = itemView.findViewById(R.id.tv_title);
            tvMeta = itemView.findViewById(R.id.tv_meta);
            btnMore = itemView.findViewById(R.id.btn_more);
        }
    }
}
