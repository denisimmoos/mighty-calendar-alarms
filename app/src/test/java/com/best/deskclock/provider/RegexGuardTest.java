// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.mighty.calendar.CalendarAlarmSyncTest;
import com.best.deskclock.mighty.tasklist.TaskListCoupling;
import com.best.deskclock.mighty.tasklist.TaskLists;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * #125: Android's regex engine can't be interrupted. The engine here never returns for patterns
 * with "evil" in them, as Android's does for {@code (a+)+$} on an unlucky title.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RegexGuardTest {

    /** Repeats inside a repeat: never matched without a time limit. */
    private static final String EVIL = "(evil+)+";

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private final CountDownLatch mRelease = new CountDownLatch(1);
    /** The threads that matched something. */
    private final Set<Thread> mThreads = ConcurrentHashMap.newKeySet();

    @Before
    public void setUp() {
        RegexGuard.setEngineForTest((pattern, text) -> {
            mThreads.add(Thread.currentThread());
            if (pattern.pattern().contains("evil") && text.contains("hang")) {
                boolean released = false;
                while (!released) {
                    try {
                        released = mRelease.await(1, TimeUnit.MINUTES);
                    } catch (InterruptedException e) {
                        // Native code doesn't notice an interrupt either.
                    }
                }
            }
            return pattern.matcher(text).find();
        });
    }

    @After
    public void tearDown() throws Exception {
        mRelease.countDown();
        awaitNoneStuck();
        RegexGuard.setEngineForTest(null);
    }

    private static void awaitNoneStuck() throws Exception {
        for (int i = 0; i < 500 && RegexGuard.stuckForTest() > 0; i++) {
            Thread.sleep(10);
        }
        assertEquals(0, RegexGuard.stuckForTest());
    }

    private static CalendarProfile.EventFilter title(String regex) {
        final CalendarProfile profile = new CalendarProfile();
        profile.titleRegex = regex;
        return profile.compileFilter();
    }

    private static long millisFor(Runnable task) {
        final long start = System.nanoTime();
        task.run();
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }

    @Test
    public void endlessMatchIsGivenUpAndNotTriedAgain() throws Exception {
        final long first = millisFor(() -> assertNull(title(EVIL).match("hang", null, null)));
        assertTrue("took " + first, first >= RegexGuard.LIMIT_MS / 2 && first < RegexGuard.LIMIT_MS * 5L);

        // Thousands of events later: at once, also for a filter compiled anew.
        final long later = millisFor(() -> {
            for (int i = 0; i < 2000; i++) {
                assertNull(title(EVIL).match("hang " + i, null, null));
            }
        });
        assertTrue("took " + later, later < RegexGuard.LIMIT_MS);
        assertEquals(1, RegexGuard.stuckForTest());
        assertEquals(1, mThreads.size());

        // Edited: another text, tried again.
        assertEquals(true, title(EVIL + "$").match("evil", null, null));
        // The engine came back after all without using the processor: the phone was just busy.
        mRelease.countDown();
        awaitNoneStuck();
        assertEquals(true, title(EVIL).match("evil", null, null));
    }

    @Test
    public void onlyAFewThreadsAreEverLeftBehind() {
        final long time = millisFor(() -> {
            for (int i = 0; i < 20; i++) {
                assertNull(title(EVIL + i).match("hang", null, null));
            }
        });
        assertEquals(RegexGuard.MAX_STUCK, RegexGuard.stuckForTest());
        assertTrue("took " + time, time < (RegexGuard.MAX_STUCK + 4L) * RegexGuard.LIMIT_MS);
        assertTrue(RegexGuard.WORKERS.getPoolSize() <= RegexGuard.WORKERS.getMaximumPoolSize());
        // Ordinary patterns still work.
        assertEquals(true, title("^Alarm:").match("Alarm: Dentist", null, null));
    }

    @Test
    public void ordinaryPatternsUseNoExtraThread() {
        for (String regex : new String[]{"^Alarm:", ".*", "Dentist|Doctor", "^(Alarm|Wake up): .*", "(?i)alarm",
            "\\bgym\\b", "[Aa]larm\\s+\\d{1,2}:\\d{2}", "^.*meeting.*$", "\\QA(b)*\\E", "(?!Lunch).+", "(ab)?c"}) {
            assertNotNull(regex, title(regex).match("Alarm: Dentist at 10:30, Building 4", null, null));
        }
        assertEquals(Set.of(Thread.currentThread()), mThreads);
    }

    @Test
    public void riskyPatternsAreTold() {
        for (String regex : new String[]{"(a+)+$", "(a|a)*b", "(a|b|ab)+c", "(.*a){15}x", "(a*)*", "((a+))+", "(a)\\1",
            "(?<=a)b", "(?x)a b", "(a?){30}b", "a?".repeat(40) + "b", "(a|a)".repeat(40) + "c", "(?:a+){2,}"}) {
            assertTrue(regex, RegexGuard.directLength(Pattern.compile(regex)) <= 2);
        }
        // Several .* are fine on a short title and not on a long text.
        final int length = RegexGuard.directLength(Pattern.compile(".*.*.*x"));
        assertTrue("" + length, length > 20 && length < 100);
        assertEquals(5000, RegexGuard.directLength(Pattern.compile("^Alarm:")));
    }

    /** Whatever is matched without a time limit never reaches the desktop engine's read budget. */
    @Test
    public void patternsMatchedDirectlyAreFast() {
        RegexGuard.setEngineForTest(null);
        final String[] parts = {"a", "b", ".", "a*", ".*", "a+", "a?", "a{2,5}", "(", "(?:", ")", ")*", ")+", ")?",
            "){2,3}", "|", "[ab]", "[ab]*", "$", "^", "\\w+", "a{3,}"};
        final Random random = new Random(125);
        int direct = 0;
        for (int i = 0; i < 20_000; i++) {
            final StringBuilder regex = new StringBuilder();
            for (int part = 2 + random.nextInt(12); part > 0; part--) {
                regex.append(parts[random.nextInt(parts.length)]);
            }
            final Pattern pattern = CalendarProfile.compileTitlePattern(regex.toString());
            if (pattern == null) {
                continue;
            }
            final String text = "a".repeat(Math.min(200, Math.max(0, RegexGuard.directLength(pattern))));
            if (text.isEmpty()) {
                continue;
            }
            direct++;
            assertNotNull(regex.toString(), RegexGuard.find(pattern, text));
        }
        assertTrue("" + direct, direct > 1000);
    }

    /** An endless match in a calendar check: the alarm stays, and the check ends. */
    @Test
    public void calendarCheckEndsAndKeepsTheAlarm() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 7;
        profile.calendarName = "Calendar 7";
        profile.accountName = "someone@example.com";
        profile.titleRegex = EVIL;
        profile.addProfile(mCr);
        final long begin = System.currentTimeMillis() / 60_000 * 60_000 + TimeUnit.HOURS.toMillis(3);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, begin, "evil");
        CalendarAlarmSync.syncAll(mContext);
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, profile.id).get(0).alarmId;
        assertNotNull(Alarm.getAlarm(mCr, alarmId));

        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, begin, "hang");
        final long time = millisFor(() -> assertTrue(CalendarAlarmSync.syncAll(mContext)));

        assertTrue("took " + time, time < 10L * RegexGuard.LIMIT_MS);
        assertEquals(1, CalendarAlarmEvent.getEventsForProfile(mCr, profile.id).size());
        assertNotNull(Alarm.getAlarm(mCr, alarmId));
    }

    @Test
    public void taskListRegexThatNeverEndsFindsNothing() {
        final TaskLists.TaskList list = new TaskLists.TaskList(1, "Packing", List.of("Keys"), List.of(), Map.of(),
            new TaskLists.Coupling(true, EVIL, 0, 0));
        final TaskListCoupling.Matcher matcher = new TaskListCoupling.Matcher(List.of(list), 0);
        final long time = millisFor(() -> {
            for (int i = 0; i < 100; i++) {
                assertNull(matcher.first("hang"));
            }
        });
        assertTrue("took " + time, time < 5L * RegexGuard.LIMIT_MS);
    }

    @Test
    public void deepRecursionIsUnknownInsteadOfACrash() {
        RegexGuard.setEngineForTest((pattern, text) -> {
            throw new StackOverflowError();
        });
        assertNull(title("^Alarm:").match("Alarm: Dentist", null, null));
        assertNull(title("(a|b)+").match("Alarm: Dentist", null, null));
    }
}
