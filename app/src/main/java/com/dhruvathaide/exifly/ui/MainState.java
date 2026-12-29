package com.dhruvathaide.exifly.ui;

import com.dhruvathaide.exifly.ui.PhotoItem.Stage;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Everything the main screen shows.
 *
 * @param batchSize number of photos in the latest cleaning run
 */
public record MainState(List<PhotoItem> photos, int batchSize) {

    static final MainState EMPTY = new MainState(List.of(), 0);

    MainState withPhotos(List<PhotoItem> next) {
        return new MainState(List.copyOf(next), batchSize);
    }

    public int count(Stage stage) {
        return count(photo -> photo.stage() == stage);
    }

    int count(Predicate<PhotoItem> matches) {
        return (int) photos.stream().filter(matches).count();
    }

    /** Number of photos the next cleaning run would include. */
    public int canClean() {
        return isBusy() ? 0 : count(PhotoItem::canBeCleaned);
    }

    public boolean isBusy() {
        return count(Stage.CHECKING) + count(Stage.CLEANING) > 0;
    }

    public List<PhotoItem> cleaned() {
        List<PhotoItem> cleaned = new ArrayList<>(photos);
        cleaned.removeIf(photo -> photo.stage() != Stage.CLEANED);
        return cleaned;
    }
}
