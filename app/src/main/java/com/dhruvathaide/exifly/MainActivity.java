package com.dhruvathaide.exifly;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.transition.TransitionManager;

import com.dhruvathaide.exifly.core.ImageFormat;
import com.dhruvathaide.exifly.core.Preferences;
import com.dhruvathaide.exifly.databinding.ActivityMainBinding;
import com.dhruvathaide.exifly.ui.DetailsSheet;
import com.dhruvathaide.exifly.ui.MainState;
import com.dhruvathaide.exifly.ui.MainViewModel;
import com.dhruvathaide.exifly.ui.PhotoAdapter;
import com.dhruvathaide.exifly.ui.PhotoItem;
import com.dhruvathaide.exifly.ui.ScreenText;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.transition.MaterialFadeThrough;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class MainActivity extends AppCompatActivity implements DetailsSheet.Host {

    private static final String LOG_TAG = "Exifly";
    private static final String[] PICKER_TYPES = {
            "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "image/avif"};
    private static final String[] STORAGE_PERMISSIONS = {
            Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE};
    private static final int COLUMN_WIDTH_DP = 420;
    private static final long DEMO_DELAY_MILLIS = 1100;

    private final ActivityResultLauncher<String[]> photoPicker = registerForActivityResult(
            new ActivityResultContracts.OpenMultipleDocuments(), this::addPhotos);
    private final ActivityResultLauncher<String[]> storagePermission = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            answers -> onStoragePermission(!answers.isEmpty() && !answers.containsValue(false)));

    /** Closing the screen would end the access to shared photos that are still waiting. */
    private final OnBackPressedCallback stayOpen = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            moveTaskToBack(true);
        }
    };

    private ActivityMainBinding views;
    private MainViewModel model;
    private PhotoAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        views = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(views.getRoot());
        model = new ViewModelProvider(this).get(MainViewModel.class);

        padForSystemBars();
        setUpList();
        setUpActions();
        getOnBackPressedDispatcher().addCallback(this, stayOpen);
        model.state().observe(this, this::render);
        if (savedInstanceState == null) {
            playDemo();
        } else {
            views.sample.setRedacted(true);
        }
        if (model.claimLaunchIntent()) importShared(getIntent());
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        importShared(intent);
    }

    private void padForSystemBars() {
        ViewCompat.setOnApplyWindowInsetsListener(views.getRoot(), (root, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            root.setPadding(bars.left, bars.top, bars.right, 0);
            views.actions.setPadding(0, 0, 0, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void setUpList() {
        adapter = new PhotoAdapter(model.thumbnails(), this::openDetails);
        DefaultItemAnimator animator = new DefaultItemAnimator();
        animator.setSupportsChangeAnimations(false);
        Configuration screen = getResources().getConfiguration();
        views.photos.setLayoutManager(
                new GridLayoutManager(this, Math.max(1, screen.screenWidthDp / COLUMN_WIDTH_DP)));
        views.photos.setItemAnimator(animator);
        views.photos.setAdapter(adapter);
    }

    private void setUpActions() {
        Preferences preferences = model.preferences();
        views.keepNames.setChecked(preferences.keepNames());
        views.keepNames.setOnCheckedChangeListener((button, checked) -> preferences.setKeepNames(checked));
        views.toolbar.setOnMenuItemClickListener(this::onMenuItem);
    }

    private boolean onMenuItem(MenuItem item) {
        if (item.getItemId() == R.id.add) {
            openPicker();
            return true;
        }
        if (item.getItemId() == R.id.clear) {
            model.clear();
            return true;
        }
        return false;
    }

    private void render(MainState state) {
        boolean empty = state.photos().isEmpty();
        if (empty != (views.empty.getVisibility() == View.VISIBLE)) {
            TransitionManager.beginDelayedTransition((ViewGroup) views.content, new MaterialFadeThrough());
        }
        views.empty.setVisibility(empty ? View.VISIBLE : View.GONE);
        views.photos.setVisibility(empty ? View.GONE : View.VISIBLE);
        views.summary.setVisibility(empty ? View.GONE : View.VISIBLE);
        views.toolbar.getMenu().findItem(R.id.add).setVisible(!empty);
        views.toolbar.getMenu().findItem(R.id.clear).setVisible(!empty).setEnabled(!state.isBusy());
        adapter.submitList(state.photos());

        views.title.setText(ScreenText.title(this, state));
        views.subtitle.setText(ScreenText.subtitle(this, state));
        views.keepNames.setVisibility(state.canClean() > 0 ? View.VISIBLE : View.GONE);
        renderTotals();
        renderAction(state);
    }

    private void renderTotals() {
        int cleaned = model.preferences().photosCleaned();
        views.totals.setVisibility(cleaned > 0 ? View.VISIBLE : View.GONE);
        views.totals.setText(ScreenText.totals(this, cleaned, model.preferences().locationsRemoved()));
    }

    private void renderAction(MainState state) {
        int cleaning = state.count(PhotoItem.Stage.CLEANING);
        stayOpen.setEnabled(cleaning > 0);
        views.progress.setVisibility(state.isBusy() ? View.VISIBLE : View.INVISIBLE);
        if (cleaning > 0) {
            views.progress.setMax(state.batchSize());
            views.progress.setProgressCompat(state.batchSize() - cleaning, true);
        } else {
            views.progress.setMax(state.photos().size());
            views.progress.setProgressCompat(state.photos().size() - state.count(PhotoItem.Stage.CHECKING), false);
        }

        List<PhotoItem> cleaned = state.cleaned();
        views.action.setEnabled(!state.isBusy());
        views.action.setText(ScreenText.action(this, state));
        views.action.setOnClickListener(view -> {
            if (state.canClean() > 0) {
                clean();
            } else if (!cleaned.isEmpty()) {
                share(cleaned);
            } else {
                openPicker();
            }
        });
    }

    /** Covers the sample values on the start screen once, to show what the app does. */
    private void playDemo() {
        views.sample.postDelayed(views.sample::redact, DEMO_DELAY_MILLIS);
    }

    private void openPicker() {
        try {
            photoPicker.launch(PICKER_TYPES);
        } catch (ActivityNotFoundException e) {
            showMessage(R.string.no_picker);
        }
    }

    private void addPhotos(List<Uri> photos) {
        if (!photos.isEmpty()) model.add(photos);
    }

    /**
     * Accepts photos shared by other apps. Only content links are allowed, because a file link could
     * point at private files inside Exifly itself.
     */
    private void importShared(Intent intent) {
        boolean fromHistory = (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0;
        if (fromHistory) return;

        boolean isShare = Intent.ACTION_SEND.equals(intent.getAction())
                || Intent.ACTION_SEND_MULTIPLE.equals(intent.getAction());
        if (!isShare) return;

        List<Uri> shared = sharedLinks(intent);
        if (shared.isEmpty()) {
            showMessage(R.string.nothing_shared);
        } else {
            model.add(shared);
        }
    }

    private static List<Uri> sharedLinks(Intent intent) {
        List<Uri> links = new ArrayList<>();
        try {
            if (Intent.ACTION_SEND.equals(intent.getAction())) {
                links.add(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri.class));
            } else {
                List<Uri> many = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri.class);
                if (many != null) links.addAll(many);
            }
            links.removeIf(uri -> uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme()));
            return links;
        } catch (RuntimeException e) {
            // Older Android versions pass on whatever the other app sent, even values of the wrong type.
            Log.w(LOG_TAG, "Malformed share: " + e.getClass().getSimpleName());
            return List.of();
        }
    }

    private void clean() {
        boolean needsPermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
                && Arrays.stream(STORAGE_PERMISSIONS).anyMatch(permission ->
                ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED);
        if (needsPermission) {
            storagePermission.launch(STORAGE_PERMISSIONS);
        } else {
            model.cleanAll();
        }
    }

    private void onStoragePermission(boolean granted) {
        if (granted) {
            model.cleanAll();
            return;
        }
        Snackbar.make(views.content, R.string.storage_needed, Snackbar.LENGTH_LONG)
                .setAction(R.string.open_settings, view -> startActivity(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null))))
                .show();
    }

    @Override
    public void share(List<PhotoItem> cleaned) {
        ArrayList<Uri> links = new ArrayList<>();
        for (PhotoItem photo : cleaned) links.add(photo.cleaned().uri());
        ClipData clip = ClipData.newRawUri(null, links.get(0));
        for (Uri link : links.subList(1, links.size())) clip.addItem(new ClipData.Item(link));

        Intent send = new Intent(links.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE)
                .setType(sharedType(cleaned))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(clip);
        if (links.size() == 1) {
            send.putExtra(Intent.EXTRA_STREAM, links.get(0));
        } else {
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, links);
        }
        Intent chooser = Intent.createChooser(send, null)
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[] {getComponentName()});
        startActivity(chooser);
    }

    private static String sharedType(List<PhotoItem> cleaned) {
        ImageFormat first = cleaned.get(0).cleaned().format();
        boolean same = cleaned.stream().allMatch(photo -> photo.cleaned().format() == first);
        return same ? first.mimeType : "image/*";
    }

    private void openDetails(PhotoItem photo) {
        boolean open = getSupportFragmentManager().findFragmentByTag(DetailsSheet.TAG) != null;
        if (open || getSupportFragmentManager().isStateSaved()) return;
        DetailsSheet.create(photo.id()).show(getSupportFragmentManager(), DetailsSheet.TAG);
    }

    private void showMessage(@StringRes int message) {
        Snackbar.make(views.content, message, Snackbar.LENGTH_LONG).show();
    }
}
