package com.dhruvathaide.exifly.ui;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.dhruvathaide.exifly.R;
import com.dhruvathaide.exifly.core.PhotoReport;
import com.dhruvathaide.exifly.core.PhotoReport.Tag;
import com.dhruvathaide.exifly.databinding.ItemValueBinding;
import com.dhruvathaide.exifly.databinding.SheetDetailsBinding;
import com.dhruvathaide.exifly.ui.PhotoItem.Stage;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.List;

/** Shows everything found in one photo. It follows the list, so it survives rotation and cleaning. */
public final class DetailsSheet extends BottomSheetDialogFragment {

    public static final String TAG = "details";

    private static final String PHOTO_ID = "photo_id";
    private static final int PREVIEW_SIZE = 720;

    /** The screen that owns the sheet and knows how to share a clean copy. */
    public interface Host {
        void share(List<PhotoItem> cleaned);
    }

    private SheetDetailsBinding views;
    private MainViewModel model;
    private PhotoItem shown;

    public static DetailsSheet create(long photoId) {
        Bundle arguments = new Bundle();
        arguments.putLong(PHOTO_ID, photoId);
        DetailsSheet sheet = new DetailsSheet();
        sheet.setArguments(arguments);
        return sheet;
    }

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        views = SheetDetailsBinding.inflate(inflater, container, false);
        return views.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedState) {
        model = new ViewModelProvider(requireActivity()).get(MainViewModel.class);
        long id = requireArguments().getLong(PHOTO_ID);
        model.state().observe(getViewLifecycleOwner(), state -> state.photos().stream()
                .filter(photo -> photo.id() == id)
                .findFirst()
                .ifPresentOrElse(this::render, this::dismissAllowingStateLoss));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        views = null;
        shown = null;
    }

    private void render(PhotoItem photo) {
        if (photo.equals(shown)) return;
        shown = photo;
        Context context = requireContext();
        PhotoReport report = photo.report();
        model.thumbnails().load(views.preview, photo.source(), PREVIEW_SIZE);
        views.name.setText(PhotoText.name(context, photo));
        views.explanation.setText(explanation(photo));

        views.facts.removeAllViews();
        views.tags.removeAllViews();
        if (report != null) renderReport(context, report);

        boolean hasMap = report != null && report.location() != null;
        views.map.setVisibility(hasMap ? View.VISIBLE : View.GONE);
        views.map.setOnClickListener(view -> openMap(PhotoText.coordinates(report.location())));

        views.share.setVisibility(photo.stage() == Stage.CLEANED ? View.VISIBLE : View.GONE);
        views.share.setOnClickListener(view -> ((Host) requireActivity()).share(List.of(photo)));
        views.remove.setEnabled(photo.stage() != Stage.CLEANING);
        views.remove.setOnClickListener(view -> model.remove(photo.id()));
    }

    private void renderReport(Context context, PhotoReport report) {
        if (!report.isClean()) {
            addValue(views.facts, getString(R.string.fact_place), PhotoText.location(context, report));
        }
        if (report.camera() != null) addValue(views.facts, getString(R.string.fact_camera), report.camera());
        if (report.takenAt() != null) {
            addValue(views.facts, getString(R.string.fact_taken), PhotoText.takenAt(report.takenAt()));
        }
        if (!report.kinds().isEmpty()) {
            addValue(views.facts, getString(R.string.fact_kinds), PhotoText.kinds(context, report));
        }

        int count = report.tags().size();
        views.tagsTitle.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        views.tagsTitle.setText(getResources().getQuantityString(R.plurals.tags_title, count, count));
        for (Tag tag : report.tags()) addValue(views.tags, tag.name(), tag.value());
    }

    private String explanation(PhotoItem photo) {
        return switch (photo.stage()) {
            case CHECKING -> getString(R.string.status_checking);
            case CLEANING -> getString(R.string.status_cleaning);
            case CLEANED -> getString(photo.report().isClean() ? R.string.status_cleaned : R.string.details_cleaned);
            case FAILED -> getString(PhotoText.error(photo.error()));
            case READY -> getString(photo.report().isClean() ? R.string.status_nothing : R.string.details_ready);
        };
    }

    private void addValue(ViewGroup parent, String label, String value) {
        ItemValueBinding row = ItemValueBinding.inflate(getLayoutInflater(), parent, true);
        row.label.setText(label);
        row.value.setText(value);
    }

    private void openMap(String coordinates) {
        Uri place = Uri.parse("geo:0,0?q=" + Uri.encode(coordinates));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, place));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(requireContext(), R.string.no_map, Toast.LENGTH_LONG).show();
        }
    }
}
