// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.text.Spannable;
import android.text.style.ClickableSpan;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** Add contact in the list editor: the picked name and number become a task the pop-up can call. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TaskListContactsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    /** Stands in for the contacts: it answers the picked phone row with a name and a number. */
    public static final class FakeContacts extends ContentProvider {
        static String sName = "Taxi Central";
        static String sNumber = "+41 44 777 77 77";

        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(@NonNull Uri uri, String[] projection, String selection, String[] args, String sort) {
            final MatrixCursor cursor = new MatrixCursor(projection);
            final Object[] row = new Object[projection.length];
            for (int i = 0; i < projection.length; i++) {
                switch (projection[i]) {
                    case ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME -> row[i] = sName;
                    case ContactsContract.CommonDataKinds.Phone.NUMBER -> row[i] = sNumber;
                    case ContactsContract.CommonDataKinds.Phone.CONTACT_ID -> row[i] = 42L;
                    case ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY -> row[i] = "0r42-TAXI";
                    default -> row[i] = null;
                }
            }
            cursor.addRow(row);
            return cursor;
        }

        @Override
        public String getType(@NonNull Uri uri) {
            return null;
        }

        @Override
        public Uri insert(@NonNull Uri uri, ContentValues values) {
            return null;
        }

        @Override
        public int delete(@NonNull Uri uri, String selection, String[] args) {
            return 0;
        }

        @Override
        public int update(@NonNull Uri uri, ContentValues values, String selection, String[] args) {
            return 0;
        }
    }

    @Test
    public void aContactBecomesNameAndNumber() {
        assertEquals("Taxi Central: +41 44 777 77 77", TaskListContacts.taskText("Taxi Central", "+41 44 777 77 77"));
        // A task is one line.
        assertEquals("Dr. Muster: +41 44 123", TaskListContacts.taskText(" Dr.\nMuster ", "+41 44\n123"));
        // Without a name, or a name that is just the number: the number alone.
        assertEquals("+41 44 123", TaskListContacts.taskText(null, "+41 44 123"));
        assertEquals("+41 44 123", TaskListContacts.taskText("+41 44 123", "+41 44 123"));
        // Without a number nothing can be called.
        assertNull(TaskListContacts.taskText("Somebody", " "));
        assertNull(TaskListContacts.taskText("Somebody", null));
    }

    @Test
    public void thePickerShowsPhoneNumbers() {
        final Intent pick = TaskListContacts.createPickIntent();
        assertEquals(Intent.ACTION_PICK, pick.getAction());
        assertEquals(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE, pick.getType());
    }

    @Test
    public void theNumberInTheTaskCanBeCalled() {
        final List<String> tapped = new ArrayList<>();
        final Spannable text = TaskListLinks.linkify(TaskListContacts.taskText("Taxi Central", "+41 44 777 77 77"),
            tapped::add);
        final ClickableSpan[] links = text.getSpans(0, text.length(), ClickableSpan.class);
        assertEquals(1, links.length);
        links[0].onClick(null);
        assertTrue(TaskListLinks.isPhone(tapped.get(0)));
    }

    /** The editor's Add contact opens the picker, and the picked contact is added as a task. */
    @Test
    public void addContactAddsATask() throws Exception {
        Robolectric.setupContentProvider(FakeContacts.class, ContactsContract.AUTHORITY);
        final Uri picked = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, "3");
        try (ActivityController<TaskListEditActivity> editor = Robolectric.buildActivity(TaskListEditActivity.class,
                TaskListEditActivity.createIntent(mContext, 2))) {
            editor.get().setTheme(R.style.Theme_DeskClock);
            editor.setup();
            drain();
            final RecyclerView tasks = editor.get().findViewById(R.id.task_list_tasks);
            final int before = tasks.getAdapter().getItemCount();

            editor.get().findViewById(R.id.task_list_add_contact).performClick();
            final Intent started = Shadows.shadowOf(editor.get()).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_PICK, started.getAction());
            Shadows.shadowOf(editor.get()).receiveResult(started, Activity.RESULT_OK, new Intent().setData(picked));
            drain();
            assertEquals(before + 1, tasks.getAdapter().getItemCount());

            // Saved with the list, as text.
            editor.get().findViewById(R.id.task_list_save).performClick();
            drain();
        }
        final List<String> saved = TaskLists.get(mContext, 2).tasks();
        assertEquals("Taxi Central: +41 44 777 77 77", saved.get(saved.size() - 1));
        // The picked contact is kept with the list, so the pop-up's pencil opens its edit screen.
        final String contact = TaskLists.get(mContext, 2).contacts().get("+41447777777");
        assertEquals(ContactsContract.Contacts.getLookupUri(42, "0r42-TAXI").toString(), contact);
    }

    private static void drain() throws Exception {
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }
}
