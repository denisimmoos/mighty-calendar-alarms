// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.help;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.google.android.material.color.MaterialColors;

/**
 * Help texts with progressive disclosure: the first paragraph shows, a blank line
 * ({@code \n\n}) starts the rest, which a "More" tap opens. Texts without a blank
 * line show as they are. See {@code .agents/skills/docs-style}.
 */
public final class InfoText {

    static final String SEPARATOR = "\n\n";

    private InfoText() {
    }

    /** Where the hidden part starts, or -1 when the text has no hidden part. */
    public static int splitIndex(@Nullable CharSequence text) {
        if (TextUtils.isEmpty(text)) {
            return -1;
        }
        final int index = TextUtils.indexOf(text, SEPARATOR);
        if (index <= 0 || index + SEPARATOR.length() >= text.length()) {
            return -1;
        }
        return index;
    }

    public static boolean hasMore(@Nullable CharSequence text) {
        return splitIndex(text) >= 0;
    }

    /** The text to show: the first paragraph or all of it, followed by a colored More or Less. */
    @NonNull
    public static CharSequence build(@NonNull Context context, @Nullable CharSequence full, boolean expanded) {
        final int index = splitIndex(full);
        if (index < 0) {
            return full == null ? "" : full;
        }
        final SpannableStringBuilder text = new SpannableStringBuilder(expanded ? full : full.subSequence(0, index));
        text.append('\n');
        final int start = text.length();
        text.append(context.getString(expanded ? R.string.info_less : R.string.info_more));
        final int color = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLUE);
        text.setSpan(new ForegroundColorSpan(color), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }
}
