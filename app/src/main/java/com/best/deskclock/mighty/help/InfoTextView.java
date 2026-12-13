// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.help;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.textview.MaterialTextView;

/**
 * A help text in a screen: shows the first paragraph, a tap opens or closes the rest.
 * Texts set later with {@link #setText} are handled the same way.
 */
public class InfoTextView extends MaterialTextView {

    private boolean mReady;
    private boolean mRendering;
    private boolean mExpanded;
    private CharSequence mFull;

    public InfoTextView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mReady = true;
        setText(getText());
    }

    @Override
    public void setText(CharSequence text, BufferType type) {
        if (!mReady || mRendering) {
            super.setText(text, type);
            return;
        }
        mFull = text;
        mExpanded = false;
        render();
    }

    public boolean isExpanded() {
        return mExpanded;
    }

    private void render() {
        mRendering = true;
        try {
            super.setText(InfoText.build(getContext(), mFull, mExpanded), BufferType.SPANNABLE);
        } finally {
            mRendering = false;
        }
        if (InfoText.hasMore(mFull)) {
            setOnClickListener(v -> {
                mExpanded = !mExpanded;
                render();
            });
        } else {
            setOnClickListener(null);
            setClickable(false);
        }
    }
}
