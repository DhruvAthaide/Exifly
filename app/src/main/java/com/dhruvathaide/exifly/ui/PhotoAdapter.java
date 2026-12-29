package com.dhruvathaide.exifly.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.dhruvathaide.exifly.R;
import com.dhruvathaide.exifly.core.ImageFormat;
import com.dhruvathaide.exifly.databinding.ItemPhotoBinding;
import com.dhruvathaide.exifly.ui.PhotoItem.Stage;

import java.util.function.Consumer;

/** Lists photos with their most revealing details. */
public final class PhotoAdapter extends ListAdapter<PhotoItem, PhotoAdapter.Row> {

    private static final DiffUtil.ItemCallback<PhotoItem> DIFF = new DiffUtil.ItemCallback<>() {
        @Override
        public boolean areItemsTheSame(@NonNull PhotoItem before, @NonNull PhotoItem after) {
            return before.id() == after.id();
        }

        @Override
        public boolean areContentsTheSame(@NonNull PhotoItem before, @NonNull PhotoItem after) {
            return before.equals(after);
        }

        /** Updates the row in place so the redaction bars can be animated over the text. */
        @Override
        public Object getChangePayload(@NonNull PhotoItem before, @NonNull PhotoItem after) {
            return after.stage();
        }
    };

    private final ThumbnailLoader thumbnails;
    private final Consumer<PhotoItem> onOpen;

    public PhotoAdapter(ThumbnailLoader thumbnails, Consumer<PhotoItem> onOpen) {
        super(DIFF);
        this.thumbnails = thumbnails;
        this.onOpen = onOpen;
        setHasStableIds(true);
    }

    static final class Row extends RecyclerView.ViewHolder {
        private final ItemPhotoBinding binding;
        private PhotoItem shown;

        Row(ItemPhotoBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).id();
    }

    @NonNull
    @Override
    public Row onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        return new Row(ItemPhotoBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Row row, int position) {
        PhotoItem photo = getItem(position);
        ItemPhotoBinding views = row.binding;
        Context context = views.getRoot().getContext();
        boolean justCleaned = row.shown != null && row.shown.id() == photo.id()
                && row.shown.stage() == Stage.CLEANING && photo.stage() == Stage.CLEANED;
        row.shown = photo;

        thumbnails.load(views.thumbnail, photo.source(),
                context.getResources().getDimensionPixelSize(R.dimen.thumbnail));
        views.name.setText(PhotoText.name(context, photo));
        views.status.setText(status(context, photo));
        views.status.setTextColor(context.getColor(statusColor(photo)));

        String details = photo.report() == null ? "" : PhotoText.highlights(context, photo.report());
        views.details.setVisibility(details.isEmpty() ? View.GONE : View.VISIBLE);
        if (!details.contentEquals(views.details.getText())) views.details.setText(details);
        if (justCleaned) {
            views.details.redact();
        } else {
            views.details.setRedacted(photo.stage() == Stage.CLEANED);
        }
        views.details.setContentDescription(
                photo.stage() == Stage.CLEANED ? context.getString(R.string.details_removed) : null);
        views.getRoot().setOnClickListener(view -> onOpen.accept(photo));
    }

    private static String status(Context context, PhotoItem photo) {
        return switch (photo.stage()) {
            case CHECKING -> context.getString(R.string.status_checking);
            case CLEANING -> context.getString(R.string.status_cleaning);
            case CLEANED -> context.getString(photo.report().format() == ImageFormat.HEIF
                    ? R.string.status_converted : R.string.status_cleaned);
            case FAILED -> context.getString(PhotoText.error(photo.error()));
            case READY -> context.getString(photo.revealsLocation() ? R.string.status_location
                    : photo.report().isClean() ? R.string.status_nothing : R.string.status_details);
        };
    }

    @ColorRes
    private static int statusColor(PhotoItem photo) {
        return switch (photo.stage()) {
            case CHECKING, CLEANING -> R.color.ink_muted;
            case CLEANED -> R.color.clean;
            case FAILED -> R.color.exposed;
            case READY -> photo.report().isClean() ? R.color.clean : R.color.exposed;
        };
    }
}
