// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.best.deskclock.DeskClockApplication;

import java.util.List;

/**
 * The calendar every new profile starts with (Settings > Default calendar, Denis 2026-11-30).
 * Kept by id and by account and name: after a restore on another phone the ids differ, so the
 * calendar is found again by its account and name.
 */
public final class DefaultCalendar {

    /** The settings row (not stored). */
    public static final String PREFERENCE_KEY = "key_default_calendar";
    public static final String KEY_ID = "key_default_calendar_id";
    public static final String KEY_ACCOUNT = "key_default_calendar_account";
    public static final String KEY_NAME = "key_default_calendar_name";
    public static final String KEY_TYPE = "key_default_calendar_type";

    private DefaultCalendar() {
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDefaultSharedPreferences(context);
    }

    public static boolean isSet(Context context) {
        return prefs(context).contains(KEY_ID);
    }

    public static void set(Context context, @Nullable DeviceCalendars.CalendarInfo info) {
        final SharedPreferences.Editor editor = prefs(context).edit();
        if (info == null) {
            editor.remove(KEY_ID).remove(KEY_ACCOUNT).remove(KEY_NAME).remove(KEY_TYPE);
        } else {
            editor.putLong(KEY_ID, info.id).putString(KEY_ACCOUNT, info.accountName)
                .putString(KEY_NAME, info.displayName).putString(KEY_TYPE, info.accountType);
        }
        editor.apply();
    }

    /** The default calendar among these, or {@code null} when none is set or it is gone. */
    @Nullable
    public static DeviceCalendars.CalendarInfo find(Context context, List<DeviceCalendars.CalendarInfo> calendars) {
        final SharedPreferences prefs = prefs(context);
        if (!prefs.contains(KEY_ID)) {
            return null;
        }
        final long id = prefs.getLong(KEY_ID, -1);
        final String account = prefs.getString(KEY_ACCOUNT, "");
        final String name = prefs.getString(KEY_NAME, "");
        DeviceCalendars.CalendarInfo byName = null;
        for (DeviceCalendars.CalendarInfo info : calendars) {
            final boolean sameName = info.accountName.equals(account) && info.displayName.equals(name);
            if (info.id == id && sameName) {
                return info;
            }
            if (sameName && byName == null) {
                byName = info;
            }
        }
        if (byName != null) {
            return byName;
        }
        // Renamed on this phone: the id still names it.
        for (DeviceCalendars.CalendarInfo info : calendars) {
            if (info.id == id && info.accountName.equals(account)) {
                return info;
            }
        }
        return null;
    }

    /** Only the name, or "none", for the main settings line. */
    public static String describeName(Context context) {
        final SharedPreferences prefs = prefs(context);
        return prefs.contains(KEY_ID) ? prefs.getString(KEY_NAME, "")
            : context.getString(com.best.deskclock.R.string.default_calendar_none_button);
    }

    /** The settings line: name and source, or that none is set. Needs no calendar query. */
    public static String describe(Context context) {
        final SharedPreferences prefs = prefs(context);
        if (!prefs.contains(KEY_ID)) {
            return context.getString(com.best.deskclock.R.string.default_calendar_none_summary);
        }
        final String name = prefs.getString(KEY_NAME, "");
        final String account = prefs.getString(KEY_ACCOUNT, "");
        final String source = CalendarPicker.source(context, prefs.getString(KEY_TYPE, ""));
        return name + "\n" + (account.isEmpty() || account.equals(name) ? source : source + " · " + account);
    }
}
