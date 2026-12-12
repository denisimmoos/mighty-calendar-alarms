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
import androidx.annotation.Nullable;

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

    /**
     * @return the first link of the text with this scheme, for example {@code "tel:"} or
     * {@code "mailto:"}, or {@code null}
     */
    @Nullable
    static String firstLink(@NonNull CharSequence text, @NonNull String scheme) {
        final SpannableString spannable = new SpannableString(text);
        Linkify.addLinks(spannable, Linkify.WEB_URLS | Linkify.EMAIL_ADDRESSES | Linkify.PHONE_NUMBERS);
        String first = null;
        int firstStart = Integer.MAX_VALUE;
        for (URLSpan span : spannable.getSpans(0, spannable.length(), URLSpan.class)) {
            final int start = spannable.getSpanStart(span);
            if (span.getURL().regionMatches(true, 0, scheme, 0, scheme.length()) && start < firstStart) {
                first = span.getURL();
                firstStart = start;
            }
        }
        return first;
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

    /** @return the intent that opens the messaging app with the number; nothing is sent by itself */
    @NonNull
    static Intent smsIntent(String url) {
        return new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", phoneNumber(url), null));
    }

    /**
     * @return {@code true} if an installed app opens the intent: no call or SMS bubble on a
     * device without a phone app
     */
    static boolean canOpen(@NonNull Context context, @NonNull Intent intent) {
        return intent.resolveActivity(context.getPackageManager()) != null;
    }

    /** WhatsApp and WhatsApp Business, the app that opens a chat link. */
    private static final String[] WHATSAPP = {"com.whatsapp", "com.whatsapp.w4b"};

    /**
     * @return the intent that opens a WhatsApp chat with the number by its public chat link
     * (wa.me), in WhatsApp itself; {@code null} without WhatsApp or without a number in the
     * international form. Only a link: no WhatsApp code is in the app.
     */
    @Nullable
    static Intent whatsAppIntent(Context context, String url) {
        final String digits = internationalDigits(phoneNumber(url),
            java.util.Locale.getDefault().getCountry());
        if (digits == null) {
            return null;
        }
        for (String pkg : WHATSAPP) {
            try {
                context.getPackageManager().getPackageInfo(pkg, 0);
                return new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits)).setPackage(pkg);
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                // Not installed: try the next one.
            }
        }
        return null;
    }

    /**
     * @return the number with its country code as digits only, as a chat link needs it
     * ("+41 79 123 45 67" and "0041 79…" give "41791234567"); a number without a country code
     * gets the one of the phone's country; {@code null} if that can't be worked out
     */
    @Nullable
    static String internationalDigits(String number, String country) {
        if (number == null) {
            return null;
        }
        String e164 = null;
        final String trimmed = number.trim();
        if (trimmed.startsWith("+")) {
            e164 = "+" + trimmed.replaceAll("\\D", "");
        } else if (trimmed.startsWith("00")) {
            e164 = "+" + trimmed.replaceAll("\\D", "").substring(2);
        } else if (country != null && !country.isEmpty()) {
            e164 = android.telephony.PhoneNumberUtils.formatNumberToE164(trimmed, country);
        }
        if (e164 == null) {
            return null;
        }
        final String digits = e164.replaceAll("\\D", "");
        return digits.length() < 7 ? null : digits;
    }

    /**
     * @return the intent that opens the edit screen of the contact picked with Add contact; for a
     * typed number, the contacts app's choice of the contact to add it to, or a new one
     */
    @NonNull
    static Intent editContactIntent(@Nullable String contact, String url) {
        if (contact != null && !contact.isEmpty()) {
            return new Intent(Intent.ACTION_EDIT)
                .setDataAndType(Uri.parse(contact), ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                // Saving closes the contacts app and comes back to the list.
                .putExtra("finishActivityOnSaveCompleted", true);
        }
        return new Intent(Intent.ACTION_INSERT_OR_EDIT)
            .setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE)
            .putExtra(ContactsContract.Intents.Insert.PHONE, phoneNumber(url))
            .putExtra("finishActivityOnSaveCompleted", true);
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
