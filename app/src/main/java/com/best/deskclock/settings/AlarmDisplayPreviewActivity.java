/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.settings;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences;

import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Typeface;
import android.media.RingtoneManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;

import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.WindowCompat;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmScreenLook;
import com.best.deskclock.base.BaseActivity;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.databinding.AlarmActivityBinding;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.FormattedTextUtils;
import com.best.deskclock.utils.ScreenTransitions;
import com.best.deskclock.utils.ThemeUtils;
import com.google.android.material.button.MaterialButton;


public class AlarmDisplayPreviewActivity extends BaseActivity {

    private static final int ALERT_REVEAL_DURATION_MILLIS = 500;
    private static final int ALERT_DISMISS_DELAY_MILLIS = 2500;

    private AlarmActivityBinding mBinding;

    private SharedPreferences mPrefs;
    private Typeface mGeneralBoldTypeface;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private float mAlarmTitleFontSize;
    private int mAlarmTitleColor;

    private boolean mIsFadeTransitionsEnabled;
    private boolean mIsTextShadowDisplayed;
    private int mShadowColor;
    private int mShadowOffset;
    private float mShadowRadius;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mBinding = AlarmActivityBinding.inflate(getLayoutInflater());

        mPrefs = getDefaultSharedPreferences(this);
        mGeneralBoldTypeface = ThemeUtils.boldTypeface(SettingsDAO.getGeneralFont(mPrefs));

        // Honor rotation on tablets; fix the orientation on phones.
        if (ThemeUtils.isPortrait()) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_NOSENSOR);
        }

        // To manually manage insets
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        setContentView(mBinding.getRoot());

        initAlarmBackground();

        mIsFadeTransitionsEnabled = SettingsDAO.isFadeTransitionsEnabled(mPrefs);
        mAlarmTitleFontSize = SettingsDAO.getAlarmTitleFontSize(mPrefs);
        mAlarmTitleColor = SettingsDAO.getAlarmTitleColor(mPrefs);
        mIsTextShadowDisplayed = SettingsDAO.isAlarmTextShadowDisplayed(mPrefs);
        mShadowColor = SettingsDAO.getAlarmShadowColor(mPrefs);
        mShadowOffset = SettingsDAO.getAlarmShadowOffset(mPrefs);
        mShadowRadius = mShadowOffset * 0.5f;

        initAlarmClock();

        initAlarmTitle();

        initCalendarActions();

        initRingtoneTitle();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishActivity();
            }
        });

        AlarmUtils.hideSystemBarsOfTriggeredAlarms(getWindow(), getWindow().getDecorView());
    }

    @Override
    protected void onDestroy() {
        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }

        mGeneralBoldTypeface = null;

        mBinding = null;

        super.onDestroy();
    }

    /**
     * Initializes the background.
     */
    private void initAlarmBackground() {
        AlarmScreenLook.showBackground(this, mPrefs, mBinding.alarmBackgroundImage);
    }

    /**
     * Initializes the digital or analog clock.
     */
    private void initAlarmClock() {
        AlarmScreenLook.showClock(mPrefs, mBinding.digitalClock, mBinding.analogClock,
            mIsTextShadowDisplayed, mShadowRadius, mShadowOffset, mShadowColor);
    }

    /**
     * Initializes the alarm title.
     */
    private void initAlarmTitle() {
        mBinding.alarmTitle.setText(R.string.app_label);
        AlarmScreenLook.styleTitle(mBinding.alarmTitle, mGeneralBoldTypeface, mAlarmTitleFontSize, mAlarmTitleColor,
            mIsTextShadowDisplayed, mShadowRadius, mShadowOffset, mShadowColor);
    }

    /**
     * Initializes the ringtone title.
     */
    private void initRingtoneTitle() {
        AlarmScreenLook.showRingtoneLine(this, mPrefs, mBinding.ringtoneLayout, mBinding.ringtoneIcon,
            mBinding.ringtoneTitle, false, () -> RingtoneManager.getRingtone(this,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)).getTitle(this),
            mGeneralBoldTypeface, mIsTextShadowDisplayed, mShadowOffset, mShadowColor);
    }

    private String buildTimeString(int totalMinutes) {
        int hour = totalMinutes / 60;
        int minute = totalMinutes % 60;

        if (hour > 0) {
            return FormattedTextUtils.getNumberFormattedQuantityString(this, R.plurals.hours_short, hour);
        } else {
            return FormattedTextUtils.getNumberFormattedQuantityString(this, R.plurals.minutes_short, minute);
        }
    }

    /**
     * Shows the calendar alarm screen as it rings: a big Dismiss bubble and three snooze bubbles
     * with the default snooze lengths of a new profile.
     */
    private void initCalendarActions() {
        final MaterialButton dismiss = mBinding.calendarDismissButton;
        dismiss.setBackgroundColor(SettingsDAO.getDismissButtonColor(mPrefs, this));
        dismiss.setTypeface(mGeneralBoldTypeface);
        dismiss.setContentDescription(getString(R.string.description_dismiss_button));
        dismiss.setOnClickListener(v -> dismiss());
        mBinding.calendarActions.setVisibility(VISIBLE);

        final int snoozeZoneColor = SettingsDAO.getSnoozeZoneColor(mPrefs);
        final int snoozeTextColor = SettingsDAO.getSnoozeSelectorTextColor(mPrefs);
        final int[] minutes = {
            CalendarProfile.DEFAULT_SNOOZE_MINUTES,
            CalendarProfile.DEFAULT_SNOOZE_MINUTES_2,
            CalendarProfile.DEFAULT_SNOOZE_MINUTES_3
        };
        final TextView[] buttons = {
            mBinding.calendarSnoozeChoice1, mBinding.calendarSnoozeChoice2, mBinding.calendarSnoozeChoice3
        };
        for (int i = 0; i < buttons.length; i++) {
            final int length = minutes[i];
            final TextView button = buttons[i];
            button.setText(getString(R.string.calendar_alarm_snooze_button, length));
            button.setContentDescription(getResources().getQuantityString(R.plurals.alarm_alert_snooze_set, length, length));
            button.setBackground(ThemeUtils.pillRippleDrawable(this, snoozeZoneColor));
            button.setTypeface(mGeneralBoldTypeface);
            button.setTextColor(snoozeTextColor);
            button.setOnClickListener(v -> snooze(length));
        }
        mBinding.calendarSnoozeLabel.setTypeface(mGeneralBoldTypeface);
        mBinding.calendarSnoozeLabel.setTextColor(SettingsDAO.getSnoozeTitleColor(mPrefs));
        if (mIsTextShadowDisplayed) {
            mBinding.calendarSnoozeLabel.setShadowLayer(mShadowRadius, mShadowOffset, mShadowOffset, mShadowColor);
        }
        mBinding.calendarSnoozeChoices.setVisibility(VISIBLE);
    }

    /**
     * Perform snooze animation.
     */
    private void snooze(int minutes) {
        displayAlarmActionMessage(R.string.alarm_alert_snoozed_text, buildTimeString(minutes));
    }

    /**
     * Perform dismiss animation.
     */
    private void dismiss() {
        displayAlarmActionMessage(R.string.alarm_alert_off_text, null);
    }


    /**
     * Display a message after snoozing or dismissing the alarm.
     */
    private void displayAlarmActionMessage(final int titleResId, final String descriptionText) {
        if (SettingsDAO.isAlarmActionMessageHidden(mPrefs)) {
            finishActivity();
            return;
        }

        mBinding.contentView.setVisibility(GONE);

        mBinding.actionMessageView.setVisibility(VISIBLE);

        mBinding.actionTitle.setText(titleResId);
        mBinding.actionTitle.setTypeface(mGeneralBoldTypeface);
        mBinding.actionTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, mAlarmTitleFontSize);
        mBinding.actionTitle.setTextColor(mAlarmTitleColor);

        if (descriptionText != null) {
            mBinding.actionDescription.setVisibility(VISIBLE);
            mBinding.actionDescription.setText(descriptionText);
            mBinding.actionDescription.setTypeface(mGeneralBoldTypeface);
            mBinding.actionDescription.setTextSize(TypedValue.COMPLEX_UNIT_SP, mAlarmTitleFontSize);
            mBinding.actionDescription.setTextColor(mAlarmTitleColor);
        }

        mBinding.actionMessageView.setAlpha(0f);
        mBinding.actionMessageView.animate()
            .alpha(1f)
            .setDuration(ALERT_REVEAL_DURATION_MILLIS)
            .withEndAction(() -> mHandler.postDelayed(this::finishActivity, ALERT_DISMISS_DELAY_MILLIS))
            .start();
    }

    private void finishActivity() {
        finish();
        ScreenTransitions.close(this, mIsFadeTransitionsEnabled);
    }

}
