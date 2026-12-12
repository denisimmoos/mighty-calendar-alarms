// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.ContactsContract;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.text.util.Linkify;
import android.view.View;

import androidx.annotation.NonNull;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.LogUtils;

import java.util.function.Consumer;

/**
 * Links in task texts: web links, email addresses and phone numbers become tappable, and each opens in the app Android picks for it. Needs no permission: a call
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

}
