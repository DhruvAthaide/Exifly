package com.dhruvathaide.exifly.core;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings and totals kept on the device. */
public final class Preferences {

    private static final String KEEP_NAMES = "keep_names";
    private static final String PHOTOS_CLEANED = "photos_cleaned";
    private static final String LOCATIONS_REMOVED = "locations_removed";

    private final SharedPreferences store;

    public Preferences(Context context) {
        store = context.getSharedPreferences("exifly", Context.MODE_PRIVATE);
    }

    public boolean keepNames() {
        return store.getBoolean(KEEP_NAMES, false);
    }

    public void setKeepNames(boolean keep) {
        store.edit().putBoolean(KEEP_NAMES, keep).apply();
    }

    public int photosCleaned() {
        return store.getInt(PHOTOS_CLEANED, 0);
    }

    public int locationsRemoved() {
        return store.getInt(LOCATIONS_REMOVED, 0);
    }

    public void countCleaned(boolean hadLocation) {
        store.edit()
                .putInt(PHOTOS_CLEANED, photosCleaned() + 1)
                .putInt(LOCATIONS_REMOVED, locationsRemoved() + (hadLocation ? 1 : 0))
                .apply();
    }
}
