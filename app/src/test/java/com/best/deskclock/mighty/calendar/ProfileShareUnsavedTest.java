// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** #121: Share profile asks to save first only when the form holds changes that are not stored. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class ProfileShareUnsavedTest {

    private final ContentResolver mCr = ApplicationProvider.getApplicationContext().getContentResolver();

    private CalendarProfile stored() {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.titleRegex = "^Alarm:";
        profile.calendarId = 4;
        profile.addProfile(mCr);
        return CalendarProfile.getProfile(mCr, profile.id);
    }

    @Test
    public void anUntouchedFormHasNoChanges() {
        final CalendarProfile stored = stored();
        final CalendarProfile form = CalendarProfile.getProfile(mCr, stored.id);
        assertFalse(CalendarProfileEditActivity.hasUnsavedChanges(form, stored, stored.enabled, stored.calendarId));
    }

    @Test
    public void anEditedFieldIsAChange() {
        final CalendarProfile stored = stored();
        final CalendarProfile form = CalendarProfile.getProfile(mCr, stored.id);
        form.titleRegex = "^Meeting";
        assertTrue(CalendarProfileEditActivity.hasUnsavedChanges(form, stored, stored.enabled, stored.calendarId));
    }

    @Test
    public void whatTheAppChangesMeanwhileIsNoChangeOfTheForm() {
        final CalendarProfile stored = stored();
        final CalendarProfile form = CalendarProfile.getProfile(mCr, stored.id);
        // The bell or a pause from the profile card changed the stored profile while the screen was open.
        stored.silentUntil = CalendarProfile.SILENT_FOREVER;
        stored.enabled = false;
        stored.offUntil = System.currentTimeMillis() + 3_600_000L;
        stored.sortOrder = 9;
        assertFalse(CalendarProfileEditActivity.hasUnsavedChanges(form, stored, true, stored.calendarId));
        // The user flipped the switch here: that is a change.
        form.enabled = false;
        stored.enabled = true;
        assertTrue(CalendarProfileEditActivity.hasUnsavedChanges(form, stored, true, stored.calendarId));
    }
}
