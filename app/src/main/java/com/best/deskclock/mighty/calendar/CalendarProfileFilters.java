// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarProfile;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows a profile's title, location and description filters in one line.
 */
public final class CalendarProfileFilters {

    private CalendarProfileFilters() {
    }

    /**
     * @return {@code true} if the profile uses the location or description filter, so its title
     * regex alone doesn't say which events it matches
     */
    public static boolean hasMoreThanTitle(CalendarProfile profile) {
        return !TextUtils.isEmpty(profile.locationRegex) || !TextUtils.isEmpty(profile.descriptionRegex);
    }

    /**
     * @return the title regex alone for a profile that only has that filter, as before; otherwise
     * every filled-in filter, for example "title ^Alarm: or place Room 5"
     */
    @NonNull
    public static String describe(Context context, CalendarProfile profile) {
        if (!hasMoreThanTitle(profile)) {
            return profile.titleRegex == null ? "" : profile.titleRegex;
        }
        final List<String> parts = new ArrayList<>();
        if (!TextUtils.isEmpty(profile.titleRegex)) {
            parts.add(context.getString(R.string.calendar_alarm_filter_title, profile.titleRegex));
        }
        if (!TextUtils.isEmpty(profile.locationRegex)) {
            parts.add(context.getString(R.string.calendar_alarm_filter_place, profile.locationRegex));
        }
        if (!TextUtils.isEmpty(profile.descriptionRegex)) {
            parts.add(context.getString(R.string.calendar_alarm_filter_description, profile.descriptionRegex));
        }
        String result = parts.get(0);
        final int joiner = profile.matchAll ? R.string.calendar_alarm_filter_and : R.string.calendar_alarm_filter_or;
        for (int i = 1; i < parts.size(); i++) {
            result = context.getString(joiner, result, parts.get(i));
        }
        return result;
    }
}
