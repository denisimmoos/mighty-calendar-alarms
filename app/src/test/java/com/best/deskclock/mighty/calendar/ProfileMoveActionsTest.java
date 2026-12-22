// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.A11yActions;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** The order of the profiles can be changed with a screen reader (#145). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class ProfileMoveActionsTest {

    private final ContentResolver mCr = ApplicationProvider.getApplicationContext().getContentResolver();

    private static void settle() throws Exception {
        for (int i = 0; i < 5; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private List<String> stored() {
        final List<String> names = new ArrayList<>();
        for (CalendarProfile profile : CalendarProfile.getProfiles(mCr)) {
            names.add(profile.name);
        }
        return names;
    }

    private static View row(CalendarAlarmFragment fragment, int position) {
        final RecyclerView list = fragment.requireView().findViewById(R.id.profiles_list);
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 4000);
        return list.findViewHolderForAdapterPosition(position).itemView;
    }

    @Test
    public void moveUpAndDownWhereItIsPossible() throws Exception {
        for (CalendarProfile old : CalendarProfile.getProfiles(mCr)) {
            CalendarProfile.deleteProfile(mCr, old.id);
        }
        for (String name : new String[]{"A", "B", "C"}) {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = name;
            profile.calendarId = 1;
            profile.titleRegex = name;
            profile.addProfile(mCr);
        }
        CalendarProfile.saveOrder(mCr, CalendarProfile.getProfiles(mCr).stream().map(p -> p.id).toList());
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            final CalendarAlarmFragment fragment = new CalendarAlarmFragment();
            c.get().getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
            settle();
            assertEquals(List.of("Move down"), A11yActions.labels(row(fragment, 0)));
            assertEquals(List.of("Move up", "Move down"), A11yActions.labels(row(fragment, 1)));
            assertEquals(List.of("Move up"), A11yActions.labels(row(fragment, 2)));
            assertTrue(A11yActions.perform(row(fragment, 0), "Move down"));
            settle();
            assertEquals(List.of("B", "A", "C"), stored());
            assertEquals(List.of("Move down"), A11yActions.labels(row(fragment, 0)));
            assertTrue(A11yActions.perform(row(fragment, 2), "Move up"));
            settle();
            assertEquals(List.of("B", "C", "A"), stored());
        }
    }
}
