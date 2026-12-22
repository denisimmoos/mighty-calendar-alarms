// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.utils.LogUtils;

/**
 * A contact as a task: Android's contact picker hands over the one picked phone number, without
 * any permission. With the optional contacts permission, asked once at Add contact, the
 * contact's email address is added too. The task keeps it all as text, so it is in the backup and
 * works on another phone too; in the pop-up the round buttons call, text, write an email or edit
 * the contact.
 */
public final class TaskListContacts {

    private TaskListContacts() {
    }

    /** @return the picker of the phone's contacts, showing their phone numbers */
    static Intent createPickIntent() {
        return new Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE);
    }

    /** @return {@code true} if the app may read contacts, which only Add contact uses */
    public static boolean hasPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
            == PackageManager.PERMISSION_GRANTED;
    }

    /** Remembers that Add contact asked for the contacts permission: it asks only once. */
    public static final String KEY_PERMISSION_ASKED = "key_contacts_permission_asked";

    /**
     * @return {@code true} the first time Add contact is used without the permission, and marks
     * it as asked; later it opens the picker right away
     */
    static boolean askForPermission(Context context) {
        final SharedPreferences prefs =
            DeskClockApplication.getDefaultSharedPreferences(context);
        if (hasPermission(context) || prefs.getBoolean(KEY_PERMISSION_ASKED, false)) {
            return false;
        }
        prefs.edit().putBoolean(KEY_PERMISSION_ASKED, true).apply();
        return true;
    }

    /** @return {@code true} if a task list has a contact picked with Add contact */
    public static boolean anyPicked(Context context) {
        for (TaskLists.TaskList list : TaskLists.getAll(context)) {
            if (!list.contacts().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return the contact's email address, its default one first, or {@code null} without the
     * contacts permission, a contact or an address
     */
    @Nullable
    static String email(Context context, @Nullable Uri contact) {
        if (contact == null || !hasPermission(context)) {
            return null;
        }
        try {
            final Uri lookup = ContactsContract.Contacts.lookupContact(context.getContentResolver(), contact);
            if (lookup == null) {
                return null;
            }
            final long id = Long.parseLong(lookup.getLastPathSegment());
            try (Cursor c = context.getContentResolver().query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Email.ADDRESS},
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?", new String[]{String.valueOf(id)},
                    ContactsContract.CommonDataKinds.Email.IS_SUPER_PRIMARY + " DESC, "
                        + ContactsContract.CommonDataKinds.Email.IS_PRIMARY + " DESC")) {
                while (c != null && c.moveToNext()) {
                    final String address = oneLine(c.getString(0));
                    if (!address.isEmpty()) {
                        return address;
                    }
                }
            }
        } catch (RuntimeException e) {
            LogUtils.w("TaskListContacts: could not read the email address: " + e.getClass().getSimpleName());
        }
        return null;
    }

    /**
     * A picked number: {@code text} is the task, {@code contact} the contact's lookup link (or
     * {@code null}), which stays valid when the contact changes.
     */
    record Picked(@NonNull String text, @NonNull String number, @Nullable String contact) {
    }

    /** @return the task for the picked number, or {@code null} if it can't be read */
    @Nullable
    static Picked read(Context context, Uri uri) {
        final String[] columns = {ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY};
        try (Cursor c = context.getContentResolver().query(uri, columns, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                final String lookupKey = c.getString(3);
                final Uri contact = lookupKey == null || lookupKey.isEmpty() ? null
                    : ContactsContract.Contacts.getLookupUri(c.getLong(2), lookupKey);
                final String text = taskText(c.getString(0), c.getString(1), email(context, contact));
                if (text == null) {
                    return null;
                }
                return new Picked(text, c.getString(1), contact == null ? null : contact.toString());
            }
        } catch (RuntimeException e) {
            LogUtils.w("TaskListContacts: could not read the contact: " + e.getClass().getSimpleName());
        }
        return null;
    }

    /** @see #taskText(String, String, String) */
    @VisibleForTesting
    @Nullable
    static String taskText(@Nullable String name, @Nullable String number) {
        return taskText(name, number, null);
    }

    /**
     * @return "Name: number, email", without the parts that are missing, or {@code null} without
     * a number; line breaks become spaces, as a task is one line
     */
    @VisibleForTesting
    @Nullable
    static String taskText(@Nullable String name, @Nullable String number, @Nullable String email) {
        final String cleanNumber = oneLine(number);
        if (cleanNumber.isEmpty()) {
            return null;
        }
        final String cleanName = oneLine(name);
        final String cleanEmail = oneLine(email);
        final String withEmail = cleanEmail.isEmpty() ? cleanNumber : cleanNumber + ", " + cleanEmail;
        if (cleanName.isEmpty() || cleanName.equals(cleanNumber)) {
            return withEmail;
        }
        return cleanName + ": " + withEmail;
    }

    private static String oneLine(@Nullable String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }
}
