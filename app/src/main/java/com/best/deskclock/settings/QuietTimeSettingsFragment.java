// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.KEY_GLOBAL_OFF;
import static com.best.deskclock.settings.PreferencesKeys.KEY_MIGHTY_GLOBAL_MUTE;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarPauseSheet;
import com.best.deskclock.mighty.calendar.CalendarProfilePause;
import com.best.deskclock.mighty.mute.GlobalMuteController;

/**
 * Settings > Quiet time: "Global mute" and "Global off" for the alarms of all profiles, like the
 * bell and the switch of a profile card. A tap turns one on until it is switched off again; a
 * long press picks an end with the same sheet as the profiles. Both run on their own clock.
 */
public class QuietTimeSettingsFragment extends ScreenFragment {

    private GlobalSwitchPreference mMutePref;
    private GlobalSwitchPreference mOffPref;
    private CalendarPauseSheet mSheet;
    /** Switches a row off on screen when its end time comes while the screen is open. */
    private final android.os.Handler mHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mRefresh = this::refresh;

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.quiet_time_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_quiet_time);
        mMutePref = findPreference(KEY_MIGHTY_GLOBAL_MUTE);
        mOffPref = findPreference(KEY_GLOBAL_OFF);

        mMutePref.setOnPreferenceChangeListener((pref, value) -> {
            final Context context = requireContext();
            if ((Boolean) value) {
                GlobalMuteController.enableUntil(context, GlobalMuteController.FOREVER,
                    GlobalMuteController.getLastMode(context));
            } else {
                GlobalMuteController.disable(context);
            }
            changed();
            return false;
        });
        mOffPref.setOnPreferenceChangeListener((pref, value) -> {
            final Context context = requireContext();
            if ((Boolean) value) {
                GlobalMuteController.offUntil(context, GlobalMuteController.FOREVER);
            } else {
                GlobalMuteController.disableOff(context);
            }
            changed();
            return false;
        });
        mMutePref.setOnLongPress(() -> mSheet = CalendarPauseSheet.showGlobal(requireContext(),
            getParentFragmentManager(), true, this::changed));
        mOffPref.setOnLongPress(() -> mSheet = CalendarPauseSheet.showGlobal(requireContext(),
            getParentFragmentManager(), false, this::changed));
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    public void onPause() {
        super.onPause();
        mHandler.removeCallbacks(mRefresh);
    }

    /** Saved: shows it, plans the wake-up at the end of Global off and updates the widgets. */
    private void changed() {
        refresh();
        CalendarProfilePause.globalChanged(requireContext());
    }

    @VisibleForTesting
    public CalendarPauseSheet getSheet() {
        return mSheet;
    }

    /** Switches and summaries from what is saved; an end that has passed shows as off. */
    @VisibleForTesting
    public void refresh() {
        final Context context = getContext();
        if (context == null || mMutePref == null) {
            return;
        }
        mHandler.removeCallbacks(mRefresh);
        final long now = System.currentTimeMillis();
        long nextEnd = Long.MAX_VALUE;
        final boolean muted = GlobalMuteController.isActive(context);
        if (muted) {
            nextEnd = GlobalMuteController.getEndTime(context);
        }
        mMutePref.setChecked(muted);
        if (!muted) {
            mMutePref.setSummary(R.string.global_switch_summary_off);
        } else {
            final long end = GlobalMuteController.getEndTime(context);
            final boolean vibrate = GlobalMuteController.getMode(context) == GlobalMuteController.Mode.VIBRATE;
            if (end == GlobalMuteController.FOREVER) {
                mMutePref.setSummary(vibrate ? R.string.global_mute_summary_forever_vibrate
                    : R.string.global_mute_summary_forever_silent);
            } else {
                mMutePref.setSummary(context.getString(vibrate ? R.string.global_mute_summary_until_vibrate
                    : R.string.global_mute_summary_until_silent, CalendarProfilePause.formatEnd(context, end)));
            }
        }

        final boolean off = GlobalMuteController.isOffActive(context);
        if (off) {
            nextEnd = Math.min(nextEnd, GlobalMuteController.getOffEndTime(context));
        }
        if (nextEnd != Long.MAX_VALUE && nextEnd - now < android.text.format.DateUtils.DAY_IN_MILLIS) {
            mHandler.postDelayed(mRefresh, Math.max(0, nextEnd - now) + 500);
        }
        mOffPref.setChecked(off);
        if (!off) {
            mOffPref.setSummary(R.string.global_switch_summary_off);
        } else {
            final long end = GlobalMuteController.getOffEndTime(context);
            mOffPref.setSummary(end == GlobalMuteController.FOREVER
                ? context.getString(R.string.global_off_summary_forever)
                : context.getString(R.string.global_off_summary_until, CalendarProfilePause.formatEnd(context, end)));
        }
    }
}
