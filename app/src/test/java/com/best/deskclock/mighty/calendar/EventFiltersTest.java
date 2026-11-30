// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Location and description filters next to the title filter, and the match mode. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class EventFiltersTest {

    private static final long CALENDAR_ID = 7;
    private Application mContext;
    private ContentResolver mCr;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
    }

    @After
    public void tearDown() throws Exception {
        for (int i = 0; i < 3; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get(10, TimeUnit.SECONDS);
        }
    }

    private static CalendarProfile filters(String title, String location, String description, boolean all) {
        final CalendarProfile profile = new CalendarProfile();
        profile.titleRegex = title;
        profile.locationRegex = location;
        profile.descriptionRegex = description;
        profile.matchAll = all;
        return profile;
    }

    private CalendarProfile add(String name, String title, String location, String description, boolean all) {
        final CalendarProfile profile = filters(title, location, description, all);
        profile.name = name;
        profile.calendarId = CALENDAR_ID;
        profile.accountName = "someone@example.com";
        profile.addProfile(mCr);
        return profile;
    }

    private static long inHours(int hours) {
        return System.currentTimeMillis() + TimeUnit.HOURS.toMillis(hours);
    }

    private static void event(long id, int hours, String title, String description, String location) {
        CalendarAlarmSyncTest.addEvent(id, CALENDAR_ID, inHours(hours), title);
        CalendarAlarmSyncTest.EVENT_DETAILS.put(id, new String[]{description, location});
    }

    private List<Long> eventIds(CalendarProfile profile) {
        final List<Long> ids = new ArrayList<>();
        for (CalendarAlarmEvent row : CalendarAlarmEvent.getEventsForProfile(mCr, profile.id)) {
            ids.add(row.eventId);
        }
        java.util.Collections.sort(ids);
        return ids;
    }

    @Test
    public void newProfileHasEmptyLocationAndDescriptionFiltersAndAnyFilterMatches() {
        final CalendarProfile profile = new CalendarProfile();
        assertEquals("", profile.locationRegex);
        assertEquals("", profile.descriptionRegex);
        assertFalse(profile.matchAll);
    }

    @Test
    public void onlyTheTitleFilterMatchesAsBefore() {
        final CalendarProfile.EventFilter filter = filters("^Alarm:", "", "", false).compileFilter();
        assertTrue(filter.matches("Alarm: Dentist", "Room 5", "anything"));
        assertFalse(filter.matches("Dentist", "Room 5", "Alarm:"));
        // The same with "all filters must match": empty filters never count.
        final CalendarProfile.EventFilter all = filters("^Alarm:", "", "", true).compileFilter();
        assertTrue(all.matches("Alarm: Dentist", "", ""));
        assertFalse(all.matches("Dentist", "", ""));
    }

    @Test
    public void anyFilledInFilterIsEnoughByDefault() {
        final CalendarProfile.EventFilter filter = filters("^Alarm:", "Room 5", "urgent", false).compileFilter();
        assertTrue(filter.matches("Alarm: x", "", ""));
        assertTrue(filter.matches("Meeting", "Building A, Room 5", ""));
        assertTrue(filter.matches("Meeting", "", "This is urgent"));
        assertFalse(filter.matches("Meeting", "Room 6", "later"));
    }

    @Test
    public void allFiltersMustMatchWhenChosen() {
        final CalendarProfile.EventFilter filter = filters("^Alarm:", "Room 5", "", true).compileFilter();
        assertTrue(filter.matches("Alarm: x", "Room 5", ""));
        assertFalse(filter.matches("Alarm: x", "Room 6", ""));
        assertFalse(filter.matches("Meeting", "Room 5", ""));
    }

    @Test
    public void noFilterOrAnInvalidFilterMatchesNothing() {
        assertFalse(filters("", "", "", false).compileFilter().matches("Alarm: x", "Room", "text"));
        // An invalid location regex never matches; the valid title still can, with "any".
        final CalendarProfile.EventFilter any = filters("^Alarm:", "Room(", "", false).compileFilter();
        assertTrue(any.matches("Alarm: x", "Room(", ""));
        assertFalse(any.matches("Meeting", "Room(", ""));
        assertFalse(filters("^Alarm:", "Room(", "", true).compileFilter().matches("Alarm: x", "Room(", ""));
    }

    @Test
    public void ignoreCaseAppliesToEveryFilter() {
        final CalendarProfile profile = filters("", "room 5", "URGENT", true);
        profile.ignoreCase = true;
        assertTrue(profile.compileFilter().matches("x", "ROOM 5", "urgent"));
    }

    @Test
    public void unknownPlaceOrDescriptionIsUnknownUnlessAnotherFilterSettlesIt() {
        final CalendarProfile.EventFilter any = filters("^Alarm:", "Room 5", "", false).compileFilter();
        assertTrue(any.match("Alarm: x", null, null));
        assertNull(any.match("Meeting", null, null));
        final CalendarProfile.EventFilter all = filters("^Alarm:", "Room 5", "", true).compileFilter();
        assertFalse(all.match("Meeting", null, null));
        assertNull(all.match("Alarm: x", null, null));
    }

    @Test
    public void syncRingsForEventsMatchedByPlaceOrDescription() {
        final CalendarProfile profile = add("Room 5", "^Alarm:", "Room 5", "#wake", false);
        event(1, 2, "Alarm: by title", "", "");
        event(2, 3, "Board meeting", "", "Room 5");
        event(3, 4, "Call", "Please #wake me", "");
        event(4, 5, "Lunch", "nothing", "Room 6");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(List.of(1L, 2L, 3L), eventIds(profile));
    }

    @Test
    public void syncWithAllFiltersNeedsEveryOne() {
        final CalendarProfile profile = add("Room 5", "^Alarm:", "Room 5", "", true);
        event(1, 2, "Alarm: elsewhere", "", "Room 6");
        event(2, 3, "Alarm: here", "", "Room 5");
        event(3, 4, "Meeting here", "", "Room 5");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(List.of(2L), eventIds(profile));
    }

    @Test
    public void locationFilterAlsoMatchesTheBookedMeetingRoom() {
        final CalendarProfile profile = add("Rooms", "", "Bern", "", false);
        event(1, 2, "Outlook meeting", "", "");
        CalendarAlarmSyncTest.ROOMS.put(1L, List.<String[]>of(new String[]{"Bern 3.14", "bern@example.com"}));
        event(2, 3, "Other meeting", "", "");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(List.of(1L), eventIds(profile));
    }

    @Test
    public void higherProfileWithLocationFilterTakesTheEventFromALowerTitleProfile() {
        final CalendarProfile room = add("Room 5", "", "Room 5", "", false);
        final CalendarProfile work = add("Work", "^Alarm:", "", "", false);
        event(1, 2, "Alarm: in Room 5", "", "Room 5");
        event(2, 3, "Alarm: elsewhere", "", "Room 6");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(List.of(1L), eventIds(room));
        assertEquals(List.of(2L), eventIds(work));
    }

    @Test
    public void filtersAndMatchModeSurviveSavingAndBackup() throws Exception {
        final CalendarProfile profile = add("Room 5", "^Alarm:", "Room 5", "#wake", true);
        final CalendarProfile stored = CalendarProfile.getProfile(mCr, profile.id);
        assertEquals("Room 5", stored.locationRegex);
        assertEquals("#wake", stored.descriptionRegex);
        assertTrue(stored.matchAll);

        final JSONArray backup = CalendarProfileRestore.exportProfiles(mCr);
        assertEquals("Room 5", backup.getJSONObject(0).getString(CalendarProfile.LOCATION_REGEX));
        CalendarProfile.deleteProfile(mCr, profile.id);
        CalendarProfileRestore.replaceAll(mContext, backup);
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertEquals("^Alarm:", restored.titleRegex);
        assertEquals("Room 5", restored.locationRegex);
        assertEquals("#wake", restored.descriptionRegex);
        assertTrue(restored.matchAll);
    }

    @Test
    public void backupFromBeforeTheFiltersRestoresWithEmptyFilters() throws Exception {
        final JSONObject old = new JSONObject()
            .put("id", 1)
            .put(CalendarProfile.NAME, "Old")
            .put(CalendarProfile.TITLE_REGEX, "^Alarm:")
            .put(CalendarProfile.CALENDAR_ID, CALENDAR_ID)
            .put(CalendarProfile.ACCOUNT_NAME, "someone@example.com");
        CalendarProfileRestore.replaceAll(mContext, new JSONArray().put(old));
        final CalendarProfile restored = CalendarProfile.getProfiles(mCr).get(0);
        assertEquals("^Alarm:", restored.titleRegex);
        assertEquals("", restored.locationRegex);
        assertEquals("", restored.descriptionRegex);
        assertFalse(restored.matchAll);
    }

    @Test
    public void profileLineShowsTheTitleAloneOrEveryFilter() {
        assertEquals("^Alarm:", CalendarProfileFilters.describe(mContext, filters("^Alarm:", "", "", false)));
        assertEquals("title “^Alarm:” or place “Room 5”",
            CalendarProfileFilters.describe(mContext, filters("^Alarm:", "Room 5", "", false)));
        assertEquals("place “Room 5” and description “#wake”",
            CalendarProfileFilters.describe(mContext, filters("", "Room 5", "#wake", true)));
    }
}
