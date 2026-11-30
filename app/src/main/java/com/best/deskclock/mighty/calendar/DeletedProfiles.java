// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import java.util.List;

/**
 * Settings > Deleted profiles: how many deleted profiles are kept (Denis 2026-11-30: 50 by
 * default, at most 100). When there are more, the ones deleted longest ago are deleted
 * permanently. The setting is in backups like every other one.
 */
public final class DeletedProfiles {

    public static final String KEY_KEEP = "key_deleted_profiles_keep";
    public static final int MIN_KEEP = 1;
    public static final int MAX_KEEP = 100;
    public static final int DEFAULT_KEEP = 50;

    private DeletedProfiles() {
    }

    public static int getKeep(Context context) {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        int keep;
        try {
            keep = prefs.getInt(KEY_KEEP, DEFAULT_KEEP);
        } catch (ClassCastException e) {
            // A value of another type, for example from a hand-edited backup.
            keep = DEFAULT_KEEP;
        }
        return clampKeep(keep);
    }

    public static void setKeep(Context context, int keep) {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putInt(KEY_KEEP, clampKeep(keep)).apply();
    }

    public static int clampKeep(int keep) {
        return Math.max(MIN_KEEP, Math.min(MAX_KEEP, keep));
    }

    @NonNull
    public static String describeKeep(Context context, int keep) {
        return context.getResources().getQuantityString(R.plurals.deleted_profiles_keep_count, keep, keep);
    }

    /**
     * Deletes the oldest deleted profiles permanently while there are more than the set number.
     * Must not run on the main thread.
     */
    public static void trim(Context context) {
        final int keep = getKeep(context);
        // The last deleted first, so the ones after the limit are the oldest.
        final List<CalendarProfile> deleted = CalendarProfile.getDeletedProfiles(context.getContentResolver());
        for (int i = keep; i < deleted.size(); i++) {
            CalendarAlarmSync.deletePermanently(context, deleted.get(i).id);
        }
    }
}
