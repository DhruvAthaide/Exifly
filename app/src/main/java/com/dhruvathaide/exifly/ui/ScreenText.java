package com.dhruvathaide.exifly.ui;

import android.content.Context;

import com.dhruvathaide.exifly.R;
import com.dhruvathaide.exifly.core.GalleryStore;
import com.dhruvathaide.exifly.ui.PhotoItem.Stage;

/** Words for the header and main button, chosen from the state of the whole list. */
public final class ScreenText {

    private ScreenText() {}

    public static String title(Context context, MainState state) {
        int cleaned = state.count(Stage.CLEANED);
        int withLocation = state.count(photo -> photo.canBeCleaned() && photo.revealsLocation());
        int withDetails = state.count(photo -> photo.canBeCleaned() && !photo.report().isClean());
        int checking = state.count(Stage.CHECKING);

        if (state.count(Stage.CLEANING) > 0) {
            int done = state.batchSize() - state.count(Stage.CLEANING);
            return context.getString(R.string.title_cleaning, done + 1, state.batchSize());
        }
        if (checking > 0) return plural(context, R.plurals.title_checking, checking);
        if (state.canClean() == 0 && cleaned > 0) return plural(context, R.plurals.title_cleaned, cleaned);
        if (state.canClean() == 0) return context.getString(R.string.title_unusable);
        if (withLocation > 0) return plural(context, R.plurals.title_location, withLocation);
        if (withDetails > 0) return plural(context, R.plurals.title_details, withDetails);
        return context.getString(R.string.title_nothing);
    }

    public static String subtitle(Context context, MainState state) {
        int failed = state.count(Stage.FAILED);
        if (state.isBusy()) return context.getString(R.string.subtitle_busy);
        if (failed > 0 && failed < state.photos().size()) {
            return plural(context, R.plurals.subtitle_partly_cleaned, failed);
        }
        if (state.canClean() == 0 && failed > 0) return context.getString(R.string.subtitle_unusable);
        if (state.canClean() == 0) return context.getString(R.string.subtitle_cleaned, GalleryStore.FOLDER);
        return context.getString(R.string.subtitle_ready);
    }

    public static String action(Context context, MainState state) {
        if (state.count(Stage.CLEANING) > 0) return context.getString(R.string.status_cleaning);
        if (state.isBusy()) return context.getString(R.string.status_checking);
        if (state.canClean() > 0) return plural(context, R.plurals.action_clean, state.canClean());
        int cleaned = state.count(Stage.CLEANED);
        if (cleaned > 0) return plural(context, R.plurals.action_share, cleaned);
        return context.getString(R.string.action_choose);
    }

    public static String totals(Context context, int cleaned, int locations) {
        String photos = plural(context, R.plurals.totals_photos, cleaned);
        return locations == 0 ? photos
                : photos + "\n" + plural(context, R.plurals.totals_locations, locations);
    }

    private static String plural(Context context, int id, int count) {
        return context.getResources().getQuantityString(id, count, count);
    }
}
