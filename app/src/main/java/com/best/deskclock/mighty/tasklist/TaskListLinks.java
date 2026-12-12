// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.OpenableColumns;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.text.util.Linkify;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.LogUtils;

import java.util.function.Consumer;

/**
 * Links in task texts and files linked to tasks: web links, email addresses and phone numbers
 * become tappable, and each opens in the app Android picks for it. Needs no permission: a call
 * only opens the dialer with the number, a contact is opened by the contacts app.
 */
public final class TaskListLinks {

    private TaskListLinks() {
    }

    /**
     * @return the text with its web links, email addresses and phone numbers marked; a tap on
     * one calls {@code onLink} with its link ({@code https:}, {@code mailto:} or {@code tel:})
     */
    @NonNull
    static Spannable linkify(@NonNull CharSequence text, @NonNull Consumer<String> onLink) {
        final SpannableString spannable = new SpannableString(text);
        Linkify.addLinks(spannable, Linkify.WEB_URLS | Linkify.EMAIL_ADDRESSES | Linkify.PHONE_NUMBERS);
        for (URLSpan span : spannable.getSpans(0, spannable.length(), URLSpan.class)) {
            final int start = spannable.getSpanStart(span);
            final int end = spannable.getSpanEnd(span);
            final String url = span.getURL();
            spannable.removeSpan(span);
            spannable.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    onLink.accept(url);
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return spannable;
    }

    /** @return {@code true} if the text has a link, email address or phone number to tap */
    static boolean hasLinks(@NonNull CharSequence text) {
        final SpannableString spannable = new SpannableString(text);
        return Linkify.addLinks(spannable, Linkify.WEB_URLS | Linkify.EMAIL_ADDRESSES | Linkify.PHONE_NUMBERS);
    }

    static boolean isPhone(String url) {
        return url != null && url.regionMatches(true, 0, "tel:", 0, 4);
    }

    /** @return the number of a {@code tel:} link, as written in the task */
    static String phoneNumber(String url) {
        return Uri.decode(url.substring(4));
    }

    /** @return the intent that opens a web or email link */
    @NonNull
    static Intent linkIntent(String url) {
        if (url.regionMatches(true, 0, "mailto:", 0, 7)) {
            return new Intent(Intent.ACTION_SENDTO, Uri.parse(url));
        }
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    /** @return the intent that opens the dialer with the number; nothing is called before the user taps there */
    @NonNull
    static Intent callIntent(String url) {
        return new Intent(Intent.ACTION_DIAL, Uri.parse(url));
    }

    /** @return the intent that shows the contact with this number, or offers to add one */
    @NonNull
    static Intent contactIntent(String url) {
        return new Intent(ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.parse(url));
    }

    /** @return the intent that opens a linked file in the app Android picks for its type */
    @NonNull
    static Intent fileIntent(Context context, TaskLists.TaskFile file) {
        final Uri uri = Uri.parse(file.uri());
        String type = null;
        try {
            type = context.getContentResolver().getType(uri);
        } catch (RuntimeException e) {
            LogUtils.w("TaskListLinks: no type for the file: " + e);
        }
        return new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type == null ? "*/*" : type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    /**
     * Starts another app for a link or file; says so if no app can open it. From an activity the
     * other app opens on top of it, so Back comes back to it.
     *
     * @return {@code true} if an app was started
     */
    static boolean start(Context context, Intent intent) {
        final Intent start = new Intent(intent);
        if (!(context instanceof android.app.Activity)) {
            start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(start);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            LogUtils.w("TaskListLinks: nothing opens " + intent + ": " + e);
            CustomToast.showLong(context,
                context.getString(R.string.task_list_no_app));
            return false;
        }
    }

    /** @return {@code true} if the app can still read the linked file */
    static boolean canRead(Context context, TaskLists.TaskFile file) {
        if (file.isEmpty()) {
            return false;
        }
        final Uri uri = Uri.parse(file.uri());
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            return false;
        }
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            return cursor != null && cursor.moveToFirst();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** @return the name a picked file shows, or the last part of its link */
    @NonNull
    public static String displayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getString(0);
            }
        } catch (RuntimeException e) {
            LogUtils.w("TaskListLinks: no file name: " + e);
        }
        final String last = uri.getLastPathSegment();
        return last == null ? "" : last;
    }

    /**
     * Keeps the right to read a picked file after a restart of the phone.
     *
     * @return {@code false} if Android gives no lasting right (the link may stop working)
     */
    static boolean keepAccess(Context context, Uri uri) {
        try {
            context.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return true;
        } catch (RuntimeException e) {
            LogUtils.w("TaskListLinks: no lasting access to the file: " + e);
            return false;
        }
    }
}
