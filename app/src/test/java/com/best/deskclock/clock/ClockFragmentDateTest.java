// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.clock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.uidata.UiDataModel;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * The date below the clock follows the day (#135). The two time zones here are 26 hours apart, so
 * a change between them always changes the date, as midnight does.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-rUS")
public class ClockFragmentDateTest {

    private static final TimeZone EARLIEST = TimeZone.getTimeZone("GMT-12:00");
    private static final TimeZone LATEST = TimeZone.getTimeZone("GMT+14:00");

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private TimeZone mZone;

    @Before
    public void setUp() {
        mZone = TimeZone.getDefault();
        TimeZone.setDefault(EARLIEST);
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .putBoolean(PreferencesKeys.KEY_AUTO_HOME_CLOCK, true)
            .putString(PreferencesKeys.KEY_HOME_TIME_ZONE, "Pacific/Majuro")
            .putInt("selected_tab", UiDataModel.Tab.CLOCKS.ordinal())
            .commit();
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(mZone);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
    }

    private static String shownDate(DeskClock activity) {
        return ((TextView) activity.findViewById(R.id.date)).getContentDescription().toString();
    }

    private static String today() {
        return new SimpleDateFormat("EEEE, MMMM d", Locale.US).format(new Date());
    }

    @Test
    public void theDateIsRightAfterComingBack() {
        try (ActivityController<DeskClock> c = Robolectric.buildActivity(DeskClock.class).setup()) {
            idle();
            final String before = shownDate(c.get());
            assertEquals(today(), before);
            c.pause().stop();
            TimeZone.setDefault(LATEST);
            c.restart().start().resume();
            idle();
            assertNotEquals(before, shownDate(c.get()));
            assertEquals(today(), shownDate(c.get()));
        }
    }

    /** The quarter-hour update, which also runs when the time zone changes, while the tab is open. */
    @Test
    public void theQuarterHourUpdateSetsTheDateAndTheHomeClock() {
        try (ActivityController<DeskClock> c = Robolectric.buildActivity(DeskClock.class).setup()) {
            idle();
            final RecyclerView cities = c.get().findViewById(R.id.city_recycler_view);
            final int withHome = cities.getAdapter().getItemCount();
            // Now in the home time zone: its clock goes.
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Majuro"));
            mContext.sendBroadcast(new Intent(Intent.ACTION_TIMEZONE_CHANGED)
                .putExtra(Intent.EXTRA_TIMEZONE, TimeZone.getDefault().getID()));
            idle();
            assertEquals(today(), shownDate(c.get()));
            assertEquals(withHome - 1, cities.getAdapter().getItemCount());
            TimeZone.setDefault(EARLIEST);
            mContext.sendBroadcast(new Intent(Intent.ACTION_TIMEZONE_CHANGED)
                .putExtra(Intent.EXTRA_TIMEZONE, TimeZone.getDefault().getID()));
            idle();
            assertEquals(today(), shownDate(c.get()));
            assertEquals(withHome, cities.getAdapter().getItemCount());
        }
    }
}
