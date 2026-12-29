package com.dhruvathaide.exifly.ui;

import android.app.Application;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.Log;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.dhruvathaide.exifly.core.FileNames;
import com.dhruvathaide.exifly.core.ImageException;
import com.dhruvathaide.exifly.core.ImageException.Reason;
import com.dhruvathaide.exifly.core.PhotoProcessor;
import com.dhruvathaide.exifly.core.PhotoProcessor.CleanedPhoto;
import com.dhruvathaide.exifly.core.PhotoReport;
import com.dhruvathaide.exifly.core.Preferences;
import com.dhruvathaide.exifly.ui.PhotoItem.Stage;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.UnaryOperator;

/** Holds the photo list across rotation and runs all file work in the background. */
public final class MainViewModel extends AndroidViewModel {

    private static final String LOG_TAG = "Exifly";
    private static final int THREADS = 2;

    private final Handler mainThread = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(THREADS);
    private final MutableLiveData<MainState> state = new MutableLiveData<>(MainState.EMPTY);
    private final ThumbnailLoader thumbnails;
    private final Preferences preferences;
    private long nextId = 1;
    private boolean intentHandled;

    public MainViewModel(@NonNull Application application) {
        super(application);
        thumbnails = new ThumbnailLoader(application.getContentResolver());
        preferences = new Preferences(application);
        executor.execute(() -> PhotoProcessor.clearWorkFiles(application));
    }

    public LiveData<MainState> state() {
        return state;
    }

    public ThumbnailLoader thumbnails() {
        return thumbnails;
    }

    public Preferences preferences() {
        return preferences;
    }

    /** Returns true once, so rotating the screen does not import a shared photo again. */
    @MainThread
    public boolean claimLaunchIntent() {
        boolean first = !intentHandled;
        intentHandled = true;
        return first;
    }

    @MainThread
    public void add(List<Uri> sources) {
        List<PhotoItem> photos = new ArrayList<>(current().photos());
        // Adding a photo again is how the user retries one that could not be opened.
        photos.removeIf(photo -> photo.stage() == Stage.FAILED && sources.contains(photo.source()));
        Set<Uri> known = new HashSet<>();
        for (PhotoItem photo : photos) known.add(photo.source());

        List<PhotoItem> added = new ArrayList<>();
        for (Uri source : sources) {
            if (known.add(source)) added.add(PhotoItem.checking(nextId++, source, ""));
        }
        photos.addAll(added);
        state.setValue(current().withPhotos(photos));
        for (PhotoItem photo : added) executor.execute(() -> check(photo));
    }

    @MainThread
    public void cleanAll() {
        boolean keepNames = preferences.keepNames();
        List<PhotoItem> photos = new ArrayList<>();
        List<PhotoItem> batch = new ArrayList<>();
        for (PhotoItem photo : current().photos()) {
            PhotoItem next = photo.canBeCleaned() ? photo.cleaning() : photo;
            photos.add(next);
            if (photo.canBeCleaned()) batch.add(next);
        }
        state.setValue(new MainState(List.copyOf(photos), batch.size()));
        for (PhotoItem photo : batch) executor.execute(() -> clean(photo, keepNames));
    }

    @MainThread
    public void remove(long id) {
        List<PhotoItem> photos = new ArrayList<>(current().photos());
        photos.removeIf(photo -> photo.id() == id);
        state.setValue(current().withPhotos(photos));
    }

    @MainThread
    public void clear() {
        state.setValue(MainState.EMPTY);
    }

    @Override
    protected void onCleared() {
        thumbnails.close();
        // Photos already queued are still saved, since the user asked for them.
        executor.shutdown();
    }

    private void check(PhotoItem photo) {
        String name = displayName(photo.source());
        try {
            PhotoReport report = PhotoProcessor.inspect(getApplication(), photo.source());
            update(photo.id(), item -> item.checked(name, report));
        } catch (IOException | RuntimeException e) {
            Reason reason = reasonFor(e);
            update(photo.id(), item -> new PhotoItem(
                    item.id(), item.source(), name, Stage.FAILED, null, null, reason));
        }
    }

    private void clean(PhotoItem photo, boolean keepNames) {
        try {
            String baseName = keepNames ? FileNames.fromOriginal(photo.name()) : FileNames.random();
            CleanedPhoto copy = PhotoProcessor.clean(getApplication(), photo.source(), baseName);
            mainThread.post(() -> preferences.countCleaned(photo.revealsLocation()));
            update(photo.id(), item -> item.cleaned(copy));
        } catch (IOException | RuntimeException e) {
            Reason reason = reasonFor(e);
            update(photo.id(), item -> item.failed(reason));
        }
    }

    /** Last stop for errors on the worker threads. Without it a photo would stay in progress forever. */
    private static Reason reasonFor(Exception error) {
        Log.w(LOG_TAG, "A photo could not be processed: " + error.getClass().getSimpleName());
        if (error instanceof ImageException known) return known.reason;
        // Problems with the photo itself have their own type, so this one came from writing a copy.
        return error instanceof IOException ? Reason.NOT_SAVED : Reason.DAMAGED;
    }

    private void update(long id, UnaryOperator<PhotoItem> change) {
        mainThread.post(() -> {
            List<PhotoItem> photos = new ArrayList<>(current().photos());
            photos.replaceAll(photo -> photo.id() == id ? change.apply(photo) : photo);
            state.setValue(current().withPhotos(photos));
        });
    }

    private String displayName(Uri source) {
        ContentResolver resolver = getApplication().getContentResolver();
        String[] columns = {OpenableColumns.DISPLAY_NAME};
        try (Cursor cursor = resolver.query(source, columns, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
        } catch (RuntimeException e) {
            // Any app can provide the photo, and a missing name must not stop it from being cleaned.
            Log.w(LOG_TAG, "The photo has no readable name: " + e.getClass().getSimpleName());
        }
        return "";
    }

    private MainState current() {
        MainState value = state.getValue();
        return value == null ? MainState.EMPTY : value;
    }
}
