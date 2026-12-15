// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarProfileEditActivity;
import com.best.deskclock.mighty.tasklist.TaskListEditActivity;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * The rows of Settings > Task lists and Settings > Deleted profiles: a long press shows the
 * clone/delete bubbles, a tap opens the list or profile; the placeholder row of an empty screen
 * does neither.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class RowPressTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private ActivityController<SettingsActivity> mController;

    @After
    public void tearDown() throws Exception {
        settle();
        if (mController != null) {
            mController.pause().stop().destroy();
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private <T extends Fragment> T open(Class<T> type, Intent intent) throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class, intent).setup();
        settle();
        T found = null;
        for (Fragment f : mController.get().getSupportFragmentManager().getFragments()) {
            if (type.isInstance(f)) {
                found = type.cast(f);
            }
        }
        if (found == null) {
            found = type.getDeclaredConstructor().newInstance();
            mController.get().getSupportFragmentManager().beginTransaction()
                .replace(R.id.content_frame, found).commitNow();
            settle();
        }
        return found;
    }

    /** The row view whose title is {@code title}, after laying out the settings list. */
    private static View rowWithTitle(Fragment fragment, String title) {
        final RecyclerView list = fragment.requireView().findViewById(androidx.preference.R.id.recycler_view);
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 4000);
        for (int i = 0; i < list.getChildCount(); i++) {
            final View child = list.getChildAt(i);
            if (hasText(child, title)) {
                return child;
            }
        }
        throw new AssertionError("No row " + title);
    }

    private static boolean hasText(View view, String text) {
        if (view instanceof TextView t && text.contentEquals(t.getText())) {
            return true;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasText(group.getChildAt(i), text)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Test
    public void taskListRowLongPressShowsBubblesAndTapEditsTheList() throws Exception {
        final TaskListsFragment fragment = open(TaskListsFragment.class, new Intent(mContext, SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_OPEN_TASK_LISTS, true));
        final View row = rowWithTitle(fragment, "Pre-flight checklist");
        assertNull(fragment.getBubbles());
        assertTrue(row.performLongClick());
        assertNotNull("a long press shows the bubbles", fragment.getBubbles());
        assertTrue(fragment.getBubbles().isShowing());
        fragment.getBubbles().dismiss();
        row.performClick();
        final Intent started = shadowOf(mController.get()).getNextStartedActivity();
        assertNotNull("a tap opens the list", started);
        assertEquals(TaskListEditActivity.class.getName(), started.getComponent().getClassName());
    }

    @Test
    public void deletedProfileRowLongPressShowsBubblesAndTapOpensIt() throws Exception {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Old work";
        profile.calendarId = 3;
        profile.addProfile(mContext.getContentResolver());
        CalendarProfile.markDeleted(mContext.getContentResolver(), profile.id, System.currentTimeMillis());
        final DeletedProfilesFragment fragment = open(DeletedProfilesFragment.class,
            new Intent(mContext, SettingsActivity.class));
        final View row = rowWithTitle(fragment, "Old work");
        assertTrue(row.performLongClick());
        assertNotNull("a long press shows the bubbles", fragment.getBubbles());
        fragment.getBubbles().dismiss();
        row.performClick();
        final Intent started = shadowOf(mController.get()).getNextStartedActivity();
        assertNotNull("a tap opens the profile", started);
        assertEquals(CalendarProfileEditActivity.class.getName(), started.getComponent().getClassName());
    }

    @Test
    public void theEmptyRowOfDeletedProfilesHasNoLongPress() throws Exception {
        final DeletedProfilesFragment fragment = open(DeletedProfilesFragment.class,
            new Intent(mContext, SettingsActivity.class));
        final RecyclerView list = fragment.requireView().findViewById(androidx.preference.R.id.recycler_view);
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 4000);
        boolean any = false;
        for (int i = 0; i < list.getChildCount(); i++) {
            any |= list.getChildAt(i).isLongClickable();
        }
        assertFalse("no row reacts to a long press", any);
        assertNull(fragment.getBubbles());
    }
}
