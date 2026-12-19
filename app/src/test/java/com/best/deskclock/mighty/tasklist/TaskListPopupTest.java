// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.List;

/** The pop-up: OK only with every task ticked, X keeps the ticks, OK finishes and logs the list. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListPopupTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private static void drain() throws Exception {
        for (int i = 0; i < 4; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private TaskListRuns.Run run(long alarmId) {
        final TaskListRuns.Run run = new TaskListRuns.Run();
        run.alarmId = alarmId;
        run.profileId = 7;
        run.profileName = "Flights";
        run.eventKey = "1_2";
        run.eventTitle = "LX 1234";
        run.listName = "Pre-flight checklist";
        run.tasks = new java.util.ArrayList<>(List.of("Passport", "Tickets", "Charger"));
        run.ticks = new boolean[]{true, false, false};
        run.created = System.currentTimeMillis();
        TaskListRuns.put(mContext, run);
        return run;
    }

    private static CheckBox box(ViewGroup rows, int index) {
        return (CheckBox) ((ViewGroup) rows.getChildAt(index)).getChildAt(0);
    }

    private static ViewGroup column(ViewGroup rows, int index) {
        return (ViewGroup) ((ViewGroup) rows.getChildAt(index)).getChildAt(1);
    }

    private static TextView text(ViewGroup rows, int index) {
        return (TextView) column(rows, index).getChildAt(0);
    }

    @Test
    public void aLinkOpensWithoutTickingAndAFileShowsItsName() throws Exception {
        final TaskListRuns.Run run = run(14);
        run.tasks = new java.util.ArrayList<>(List.of("Check in at https://example.org/checkin", "Tickets", "Charger"));
        final java.io.File source = new java.io.File(mContext.getCacheDir(), "ticket.pdf");
        java.nio.file.Files.write(source.toPath(), "%PDF".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        final TaskLists.TaskFile ticket = TaskListFiles.copy(mContext, android.net.Uri.fromFile(source)).file();
        // The charger's file is gone from the phone: its link stays and says so.
        run.files = new java.util.ArrayList<>(List.of(TaskLists.TaskFile.NONE, ticket,
            new TaskLists.TaskFile(TaskListFiles.SCHEME + "gone/manual.pdf", "manual.pdf")));
        run.ticks = new boolean[3];
        TaskListRuns.put(mContext, run);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 14))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final ViewGroup rows = c.get().findViewById(R.id.taskListRows);
            // The file of the second task, by name; the others have none.
            assertEquals(1, column(rows, 0).getChildCount());
            assertEquals("ticket.pdf", ((TextView) column(rows, 1).getChildAt(1)).getText().toString());
            final TextView missing = (TextView) column(rows, 2).getChildAt(1);
            assertEquals("manual.pdf · file missing", missing.getText().toString());
            // A tap picks the file again into the same link; the list stays.
            missing.performClick();
            final android.content.Intent repick = org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity();
            assertEquals(TaskFileRepickActivity.class.getName(), repick.getComponent().getClassName());
            assertEquals(TaskListFiles.SCHEME + "gone/manual.pdf", repick.getStringExtra("task_file_uri"));
            // A tap on the link: the browser opens, the list steps aside, the task stays open.
            final android.text.Spanned linked = (android.text.Spanned) text(rows, 0).getText();
            final android.text.style.ClickableSpan[] links =
                linked.getSpans(0, linked.length(), android.text.style.ClickableSpan.class);
            assertEquals(1, links.length);
            links[0].onClick(text(rows, 0));
            text(rows, 0).performClick();
            assertFalse(box(rows, 0).isChecked());
            final android.content.Intent opened = org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity();
            assertEquals(android.content.Intent.ACTION_VIEW, opened.getAction());
            assertEquals("https://example.org/checkin", opened.getDataString());
            // The list stays below the browser: Back comes back to it, every link opens again.
            assertFalse(c.get().isFinishing());
            assertEquals(0, opened.getFlags() & android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            links[0].onClick(text(rows, 0));
            text(rows, 0).performClick();
            assertEquals("https://example.org/checkin",
                org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity().getDataString());
            // A tap on the text again ticks it.
            text(rows, 0).performClick();
            assertTrue(box(rows, 0).isChecked());
        }
        assertFalse(TaskListRuns.get(mContext, 14).done);
    }

    @Test
    public void okWaitsForEveryTaskAndFinishesTheList() throws Exception {
        run(11);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 11))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final View root = c.get().findViewById(R.id.taskListScrim);
            final View ok = root.findViewById(R.id.taskListOk);
            final ViewGroup rows = root.findViewById(R.id.taskListRows);
            assertEquals(3, rows.getChildCount());
            assertEquals("LX 1234 · Flights", ((TextView) root.findViewById(R.id.taskListSubtitle)).getText().toString());
            assertEquals("Done: 1 of 3", ((TextView) root.findViewById(R.id.taskListProgressText)).getText().toString());
            assertFalse(ok.isEnabled());
            box(rows, 1).setChecked(true);
            assertFalse(ok.isEnabled());
            // A tap on the text ticks too.
            text(rows, 2).performClick();
            assertTrue(box(rows, 2).isChecked());
            assertTrue(ok.isEnabled());
            ok.performClick();
            drain();
            assertTrue(c.get().isFinishing());
        }
        assertTrue(TaskListRuns.get(mContext, 11).done);
        final List<CalendarAlarmLog.Entry> log = CalendarAlarmLog.getEntries(mContext, 7);
        assertEquals(CalendarAlarmLog.TASK_LIST, log.get(0).type);
        assertEquals("Pre-flight checklist", log.get(0).details);
    }

    @Test
    public void closeKeepsTheTicks() throws Exception {
        run(12);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 12))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final View root = c.get().findViewById(R.id.taskListScrim);
            box(root.findViewById(R.id.taskListRows), 1).setChecked(true);
            root.findViewById(R.id.taskListClose).performClick();
            drain();
            assertTrue(c.get().isFinishing());
        }
        final TaskListRuns.Run kept = TaskListRuns.get(mContext, 12);
        assertFalse(kept.done);
        assertEquals(2, kept.tickedCount());
    }

    @Test
    public void onlyXBringsTheListBackLater() throws Exception {
        run(14);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 14))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            // Back closes it too, but it doesn't come back (#114).
            c.get().getOnBackPressedDispatcher().onBackPressed();
            drain();
        }
        assertEquals(0, TaskListRuns.get(mContext, 14).nextBack);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 14))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final View root = c.get().findViewById(R.id.taskListScrim);
            // The line says it comes back, then X plans it.
            assertEquals(View.VISIBLE, root.findViewById(R.id.taskListBackLine).getVisibility());
            root.findViewById(R.id.taskListClose).performClick();
            drain();
        }
        assertTrue(TaskListRuns.get(mContext, 14).nextBack > System.currentTimeMillis());
    }

    @Test
    public void aFinishedOrUnknownListDoesNotOpen() throws Exception {
        assertNull(TaskListRuns.get(mContext, 13));
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 13))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            assertTrue(c.get().isFinishing());
        }
    }

    @Test
    public void theEditorsTestShowsTheListAndLogsNothing() throws Exception {
        try (ActivityController<TaskListEditActivity> editor = Robolectric.buildActivity(TaskListEditActivity.class,
                TaskListEditActivity.createIntent(mContext, 1))) {
            editor.get().setTheme(R.style.Theme_DeskClock);
            editor.setup();
            drain();
            editor.get().findViewById(R.id.task_list_test).performClick();
            drain();
            final android.content.Intent started = org.robolectric.Shadows.shadowOf(editor.get()).getNextStartedActivity();
            assertEquals(TaskListActivity.class.getName(), started.getComponent().getClassName());
        }
        final TaskListRuns.Run test = TaskListRuns.get(mContext, CalendarTaskList.TEST_ALARM_ID);
        assertTrue(test.test);
        assertEquals(TaskLists.get(mContext, 1).tasks(), test.tasks);
        java.util.Arrays.fill(test.ticks, true);
        CalendarTaskList.onDone(mContext, test);
        drain();
        assertTrue(CalendarAlarmLog.getEntries(mContext, 0).isEmpty());
    }

    @Test
    public void okStaysOnScreenWithALongList() throws Exception {
        final TaskListRuns.Run run = run(15);
        run.tasks = new java.util.ArrayList<>();
        for (int i = 1; i <= TaskLists.MAX_TASKS; i++) {
            run.tasks.add("Task number " + i);
        }
        run.ticks = new boolean[run.tasks.size()];
        TaskListRuns.put(mContext, run);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 15))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final View root = c.get().findViewById(R.id.taskListScrim);
            final int height = c.get().getResources().getDisplayMetrics().heightPixels;
            root.measure(View.MeasureSpec.makeMeasureSpec(c.get().getResources().getDisplayMetrics().widthPixels,
                View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
            final View ok = root.findViewById(R.id.taskListOk);
            final int[] at = new int[2];
            ok.getLocationInWindow(at);
            final int[] rootAt = new int[2];
            root.getLocationInWindow(rootAt);
            assertTrue(ok.getHeight() > 0);
            assertTrue("OK below the screen", at[1] - rootAt[1] + ok.getHeight() <= height);
        }
    }

    private void canOpen(android.content.Intent intent, String pkg) {
        FakeApps.canOpen(mContext, intent, pkg);
    }

    private static List<String> bubbles(ViewGroup rows, int index) {
        final ViewGroup column = column(rows, index);
        final List<String> labels = new java.util.ArrayList<>();
        if (column.getChildCount() > 1 && column.getChildAt(1) instanceof android.widget.LinearLayout) {
            final ViewGroup actions = (ViewGroup) column.getChildAt(1);
            for (int i = 0; i < actions.getChildCount(); i++) {
                labels.add(actions.getChildAt(i).getContentDescription().toString());
            }
        }
        return labels;
    }

    private void showContacts(long alarmId) throws Exception {
        final TaskListRuns.Run run = run(alarmId);
        run.tasks = new java.util.ArrayList<>(List.of("Mum: +41 44 777 77 77", "Shop: info@example.org", "Passport"));
        run.ticks = new boolean[3];
        TaskListRuns.put(mContext, run);
    }

    @Test
    public void aContactShowsOnlyTheBubblesThatCanWorkAndAlwaysMail() throws Exception {
        showContacts(16);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 16))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final ViewGroup rows = c.get().findViewById(R.id.taskListRows);
            // No phone, SMS, contacts or WhatsApp app (a tablet): only mail, which writes a new email.
            assertEquals(List.of("Send email"), bubbles(rows, 0));
            assertEquals(List.of("Send email"), bubbles(rows, 1));
            assertEquals(List.of(), bubbles(rows, 2));
        }
    }

    @Test
    public void aContactsBubblesOpenTheirAppDirectly() throws Exception {
        final String tel = "tel:+41447777777";
        canOpen(TaskListLinks.callIntent(tel), "dialer");
        canOpen(TaskListLinks.smsIntent(tel), "messages");
        final String picked = "content://com.android.contacts/contacts/lookup/0r42-MUM/42";
        canOpen(TaskListLinks.editContactIntent(picked, tel), "contacts");
        org.robolectric.Shadows.shadowOf(mContext.getPackageManager()).installPackage(
            new android.content.pm.PackageInfo() {{ packageName = "com.whatsapp"; }});
        showContacts(17);
        final TaskListRuns.Run withContact = TaskListRuns.get(mContext, 17);
        withContact.contacts.put("+41447777777", picked);
        TaskListRuns.put(mContext, withContact);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 17))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final ViewGroup rows = c.get().findViewById(R.id.taskListRows);
            assertEquals(List.of("Call +41447777777", "Send SMS", "WhatsApp", "Send email", "Edit contact"),
                bubbles(rows, 0));
            final ViewGroup actions = (ViewGroup) column(rows, 0).getChildAt(1);
            final String[] expected = {
                android.content.Intent.ACTION_DIAL + " tel:+41447777777",
                android.content.Intent.ACTION_SENDTO + " smsto:+41447777777",
                android.content.Intent.ACTION_VIEW + " https://wa.me/41447777777",
                android.content.Intent.ACTION_SENDTO + " mailto:",
                android.content.Intent.ACTION_EDIT + " " + picked};
            for (int i = 0; i < expected.length; i++) {
                actions.getChildAt(i).performClick();
                drain();
                final android.content.Intent started =
                    org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity();
                assertEquals(expected[i], started.getAction() + " " + android.net.Uri.decode(started.getDataString()));
            }
            // A plain address in a task: a tap on it writes an email to it, like its mail bubble.
            final android.text.Spanned linked = (android.text.Spanned) text(rows, 1).getText();
            final android.text.style.ClickableSpan[] links =
                linked.getSpans(0, linked.length(), android.text.style.ClickableSpan.class);
            assertEquals(1, links.length);
            links[0].onClick(text(rows, 1));
            drain();
            final android.content.Intent tapped = org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity();
            assertEquals(android.content.Intent.ACTION_SENDTO + " mailto:info@example.org",
                tapped.getAction() + " " + tapped.getDataString());
            // The address of the task is filled in.
            ((ViewGroup) column(rows, 1).getChildAt(1)).getChildAt(0).performClick();
            drain();
            assertEquals("mailto:info@example.org",
                org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity().getDataString());
        }
    }

    /** A contact picked before its email was in the task: the email button finds its address. */
    @Test
    public void theEmailButtonOfAPickedContactFillsInItsAddress() throws Exception {
        Robolectric.setupContentProvider(TaskListContactsTest.FakeContacts.class,
            android.provider.ContactsContract.AUTHORITY);
        org.robolectric.Shadows.shadowOf(mContext).grantPermissions(android.Manifest.permission.READ_CONTACTS);
        showContacts(18);
        final TaskListRuns.Run withContact = TaskListRuns.get(mContext, 18);
        withContact.contacts.put("+41447777777",
            android.provider.ContactsContract.Contacts.getLookupUri(42, "0r42-TAXI").toString());
        TaskListRuns.put(mContext, withContact);
        try (ActivityController<TaskListActivity> c = Robolectric.buildActivity(TaskListActivity.class,
                TaskListActivity.createIntent(mContext, 18))) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            drain();
            final ViewGroup rows = c.get().findViewById(R.id.taskListRows);
            final ViewGroup actions = (ViewGroup) column(rows, 0).getChildAt(1);
            View mail = null;
            for (int i = 0; i < actions.getChildCount(); i++) {
                if ("Send email".contentEquals(actions.getChildAt(i).getContentDescription())) {
                    mail = actions.getChildAt(i);
                }
            }
            assertTrue(mail.performClick());
            drain();
            assertEquals("mailto:office@example.org",
                org.robolectric.Shadows.shadowOf(c.get()).getNextStartedActivity().getDataString());
        }
    }
}
