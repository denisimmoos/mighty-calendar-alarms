// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.utils.LogUtils;

/**
 * A contact as a task: Android's contact picker hands over the one picked phone number, so the
 * app needs no contacts permission. The task keeps the name and the number as text, so it is in
 * the backup and works on another phone too; in the pop-up the round buttons call, text or edit the contact.
 */
public final class TaskListContacts {

    private TaskListContacts() {
    }

    /** @return the picker of the phone's contacts, showing their phone numbers */
    static Intent createPickIntent() {
        return new Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE);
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
                final String text = taskText(c.getString(0), c.getString(1));
                if (text == null) {
                    return null;
                }
                final String lookupKey = c.getString(3);
                final Uri contact = lookupKey == null || lookupKey.isEmpty() ? null
                    : ContactsContract.Contacts.getLookupUri(c.getLong(2), lookupKey);
                return new Picked(text, c.getString(1), contact == null ? null : contact.toString());
            }
        } catch (RuntimeException e) {
            LogUtils.w("TaskListContacts: could not read the contact: " + e);
        }
        return null;
    }

    /**
     * @return "Name: number", just the number without a name, or {@code null} without a number;
     * line breaks become spaces, as a task is one line
     */
    @VisibleForTesting
    @Nullable
    static String taskText(@Nullable String name, @Nullable String number) {
        final String cleanNumber = oneLine(number);
        if (cleanNumber.isEmpty()) {
            return null;
        }
        final String cleanName = oneLine(name);
        if (cleanName.isEmpty() || cleanName.equals(cleanNumber)) {
            return cleanNumber;
        }
        return cleanName + ": " + cleanNumber;
    }

    private static String oneLine(@Nullable String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }
}
