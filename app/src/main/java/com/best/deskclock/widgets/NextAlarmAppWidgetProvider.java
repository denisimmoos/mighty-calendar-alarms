// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static android.util.TypedValue.COMPLEX_UNIT_PX;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static androidx.core.util.TypedValueCompat.dpToPx;
import static com.best.deskclock.settings.PreferencesDefaultValues.DEFAULT_WIDGET_BACKGROUND_CORNER_RADIUS;
import static com.best.deskclock.utils.WidgetUtils.METHOD_SET_IMAGE_ICON;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.os.Bundle;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.text.TextUtils;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.annotation.Keep;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarAlarmInfo;
import com.best.deskclock.mighty.calendar.DeviceCalendars;
import com.best.deskclock.mighty.calendar.NextAlarmMenuActivity;
import com.best.deskclock.data.WidgetDAO;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.ClockUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.utils.Utils;
import com.best.deskclock.utils.WidgetUtils;

/**
 * <p>This provider produces a widget resembling one of the formats below.</p>
 * <p>
 * If an alarm is scheduled to ring in the future:
 * <pre>
 *      🏷️ Event title
 *      📍 Meeting rooms (if the event has a place; scrolls slowly if too long)
 *      ⏰ Rings 10 min before
 *      📅 Today · 09:00–10:00 (1 h)
 *      Profile: Work (small)
 * </pre>
 * <p>
 * If no alarm is scheduled to ring in the future:
 * <pre>
 *      No upcoming alarm
 * </pre>
 * <p>
 * This widget is scaling the font sizes to fit within the widget bounds chosen by the user without
 * any clipping. To do so it measures layouts offscreen using a range of font sizes in order to
 * choose optimal values.
 */
public class NextAlarmAppWidgetProvider extends BaseDigitalAppWidgetProvider {

    /** Where the next alarm's calendar event takes place, empty if it has no place. */
    private String mLocation = "";
    /** What is shown about the next calendar alarm, {@code null} for other alarms. */
    private CalendarAlarmInfo.Info mInfo;
    /** The alarm instance {@link #mInfo} belongs to, -1 for none. */
    private long mInfoFor = -1;
    private Context mContext;

    /**
     * @return where the event of the next alarm takes place, for example the meeting room of an
     * Outlook meeting, or an empty string if the next alarm is no calendar alarm or has no place.
     */
    public static String getNextAlarmLocation(Context context) {
        try {
            final com.best.deskclock.provider.AlarmInstance instance =
                com.best.deskclock.alarms.AlarmStateManager.getNextRingingAlarm(context);
            if (instance == null) {
                return "";
            }
            final com.best.deskclock.provider.CalendarAlarmEvent event =
                com.best.deskclock.provider.CalendarAlarmEvent.getEventForAlarm(context.getContentResolver(), instance.mAlarmId);
            if (event == null || event.isTest()) {
                return "";
            }
            return DeviceCalendars.getEventLocation(context, event.eventId);
        } catch (RuntimeException e) {
            com.best.deskclock.utils.LogUtils.e("Next alarm widget: could not read the event's place", e);
            return "";
        }
    }

    @Override
    protected int getLayoutWithShadowId() {
        return R.layout.appwidget_next_alarm_with_shadow;
    }

    @Override
    protected int getLayoutWithoutShadowId() {
        return R.layout.appwidget_next_alarm;
    }

    @Override
    protected int getSizerLayoutWithShadowId() {
        return R.layout.appwidget_next_alarm_sizer_with_shadow;
    }

    @Override
    protected int getSizerLayoutWithoutShadowId() {
        return R.layout.appwidget_next_alarm_sizer;
    }

    @Override
    protected int getWidgetViewId() {
        return R.id.next_alarm_widget;
    }

    @Override
    protected int getTopDateViewId() {
        return 0;
    }

    @Override
    protected int getDateViewId() {
        return 0;
    }

    @Override
    protected int getClockViewId() {
        return 0;
    }

    @Override
    protected int getClockHoursViewId() {
        return 0;
    }

    @Override
    protected int getClockMinutesViewId() {
        return 0;
    }

    @Override
    protected int getNextAlarmIconId() {
        return R.id.nextAlarmIcon;
    }

    @Override
    protected int getNextAlarmViewId() {
        return R.id.nextAlarm;
    }

    @Override
    protected int getNoAlarmTitleViewId() {
        return R.id.noAlarmTitle;
    }

    @Override
    protected int getLabelIconViewId() {
        return R.id.labelIcon;
    }

    @Override
    protected int getNextAlarmTitleViewId() {
        return R.id.nextAlarmTitle;
    }

    @Override
    protected int getWorldCityListViewId() {
        return 0;
    }

    @Override
    protected int getClockCustomViewId() {
        return 0;
    }

    @Override
    protected int getClockHoursCustomViewId() {
        return 0;
    }

    @Override
    protected int getClockMinutesCustomViewId() {
        return 0;
    }

    @Override
    protected int getTopDateCustomViewId() {
        return 0;
    }

    @Override
    protected int getDateCustomViewId() {
        return 0;
    }

    @Override
    protected int getNextAlarmIconCustomId() {
        return R.id.nextAlarmIconForCustomColor;
    }

    @Override
    protected int getNextAlarmCustomViewId() {
        return R.id.nextAlarmForCustomColor;
    }

    @Override
    protected int getNoAlarmTitleCustomViewId() {
        return R.id.noAlarmTitleForCustomColor;
    }

    @Override
    protected int getLabelIconCustomViewId() {
        return R.id.labelIconForCustomColor;
    }

    @Override
    protected int getNextAlarmTitleCustomViewId() {
        return R.id.nextAlarmTitleForCustomColor;
    }

    @Override
    protected boolean isTextUppercase(SharedPreferences prefs) {
        return WidgetDAO.isTextUppercaseDisplayedOnNextAlarmWidget(prefs);
    }

    @Override
    protected boolean isTextShadowDisplayed(SharedPreferences prefs) {
        return WidgetDAO.isTextShadowDisplayedOnNextAlarmWidget(prefs);
    }

    @Override
    protected boolean areWorldCitiesDisplayed(SharedPreferences prefs) {
        return false;
    }

    @Override
    protected boolean isHorizontalPaddingApplied(SharedPreferences prefs) {
        return WidgetDAO.isNextAlarmWidgetHorizontalPaddingApplied(prefs);
    }

    @Override
    protected int getMaxWidgetFontSize(SharedPreferences prefs) {
        return WidgetDAO.getNextAlarmWidgetMaxFontSize(prefs);
    }

    @Override
    protected float getFontScaleFactor() {
        return 3f;
    }

    @Override
    protected Intent getWidgetClickIntent(Context context) {
        // A menu for the next alarm: edit or delete the event, edit the profile, switch it off.
        return NextAlarmMenuActivity.createIntent(context);
    }

    @Override
    protected String getNextAlarmTime(Context context) {
        // A calendar alarm says when it rings relative to its event, like the alarm screen and
        // the upcoming alarms of the profile.
        try {
            final com.best.deskclock.provider.AlarmInstance instance =
                com.best.deskclock.alarms.AlarmStateManager.getNextRingingAlarm(context);
            final long id = instance == null ? -1 : instance.mId;
            // Portrait and landscape show the same alarm: read its calendar event once (#87),
            // ideally already off the main thread (#93).
            if (id != mInfoFor || id == -1) {
                final Prefetched prefetched = sPrefetched;
                mInfo = instance == null ? null
                    : prefetched != null && prefetched.id == id
                        && Math.abs(System.currentTimeMillis() - prefetched.at) < PREFETCH_FRESH_MS
                    ? prefetched.info
                    : CalendarAlarmInfo.forAlarm(context, instance, System.currentTimeMillis());
                mInfoFor = id;
            }
        } catch (RuntimeException e) {
            com.best.deskclock.utils.LogUtils.e("Next alarm widget: could not read the calendar alarm", e);
            mInfo = null;
            mInfoFor = -1;
        }
        return mInfo != null ? mInfo.ring() : AlarmUtils.getNextAlarm(context);
    }

    /** @return the event time line, empty if none */
    private String eventTimeText() {
        return mInfo == null ? "" : mInfo.time();
    }

    /** @return the profile line, empty if none */
    private String profileText() {
        return mInfo == null ? "" : mInfo.profile();
    }

    @Override
    protected Class<?> getCityServiceClass() {
        return null;
    }

    @Override
    protected int getCityLayoutId() {
        return 0;
    }

    @Override
    protected boolean isDefaultCityClockColor(SharedPreferences prefs) {
        return true;
    }

    @Override
    protected int getCityClockColor(SharedPreferences prefs) {
        return 0;
    }

    @Override
    protected boolean isDefaultCityNameColor(SharedPreferences prefs) {
        return true;
    }

    @Override
    protected int getCityNameColor(SharedPreferences prefs) {
        return 0;
    }

    @Override
    protected boolean isDefaultCityNoteColor(SharedPreferences prefs) {
        return true;
    }

    @Override
    protected int getCityNoteColor(SharedPreferences prefs) {
        return 0;
    }

    @Override
    protected void bindDateClickAction(RemoteViews rv, SharedPreferences prefs, PendingIntent calendarPendingIntent) {
    }

    @Override
    protected void configureClock(RemoteViews rv, Context context, SharedPreferences prefs) {
    }

    @Override
    protected void configureDate(RemoteViews rv, Context context, SharedPreferences prefs) {
    }

    @Override
    protected void configureNextAlarm(RemoteViews rv, Context context, SharedPreferences prefs, String nextAlarmTime) {
        final Context localizedContext = Utils.getLocalizedContext(context);
        mContext = context;
        mLocation = TextUtils.isEmpty(nextAlarmTime) ? "" : mInfo != null ? mInfo.location() : getNextAlarmLocation(context);
        final boolean isDefaultTitleColor = WidgetDAO.isNextAlarmWidgetDefaultTitleColor(prefs);
        final int customTitleColor = WidgetDAO.getNextAlarmWidgetCustomTitleColor(prefs);

        if (TextUtils.isEmpty(nextAlarmTime)) {
            rv.setViewVisibility(getNextAlarmViewId(), GONE);
            rv.setViewVisibility(getNextAlarmIconId(), GONE);
            rv.setViewVisibility(getNextAlarmCustomViewId(), GONE);
            rv.setViewVisibility(getNextAlarmIconCustomId(), GONE);

            String noAlarmTitle = localizedContext.getString(R.string.next_alarm_widget_title_no_alarm);
            String noAlarmTitleText = isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, noAlarmTitle) : noAlarmTitle;

            if (isDefaultTitleColor) {
                rv.setViewVisibility(getNoAlarmTitleViewId(), VISIBLE);
                rv.setViewVisibility(getNoAlarmTitleCustomViewId(), GONE);
                rv.setTextViewText(getNoAlarmTitleViewId(), noAlarmTitleText);
            } else {
                rv.setViewVisibility(getNoAlarmTitleViewId(), GONE);
                rv.setViewVisibility(getNoAlarmTitleCustomViewId(), VISIBLE);
                rv.setTextColor(getNoAlarmTitleCustomViewId(), customTitleColor);
                rv.setTextViewText(getNoAlarmTitleCustomViewId(), noAlarmTitleText);
            }
        } else {
            rv.setViewVisibility(getNoAlarmTitleViewId(), GONE);
            rv.setViewVisibility(getNoAlarmTitleCustomViewId(), GONE);

            String nextAlarmText = isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, nextAlarmTime) : nextAlarmTime;

            if (WidgetDAO.isNextAlarmWidgetDefaultAlarmColor(prefs)) {
                rv.setViewVisibility(getNextAlarmViewId(), VISIBLE);
                rv.setViewVisibility(getNextAlarmIconId(), VISIBLE);
                rv.setViewVisibility(getNextAlarmCustomViewId(), GONE);
                rv.setViewVisibility(getNextAlarmIconCustomId(), GONE);
                rv.setTextViewText(getNextAlarmViewId(), nextAlarmText);
            } else {
                rv.setViewVisibility(getNextAlarmViewId(), GONE);
                rv.setViewVisibility(getNextAlarmIconId(), GONE);
                rv.setViewVisibility(getNextAlarmCustomViewId(), VISIBLE);
                rv.setViewVisibility(getNextAlarmIconCustomId(), VISIBLE);
                rv.setTextColor(getNextAlarmCustomViewId(), WidgetDAO.getNextAlarmWidgetCustomAlarmColor(prefs));
                rv.setTextViewText(getNextAlarmCustomViewId(), nextAlarmText);
            }
        }
    }

    @Override
    protected void configureNextAlarmTitle(RemoteViews rv, Context context, SharedPreferences prefs, String nextAlarmTime, String nextAlarmTitle) {
        configureLocation(rv, context, prefs, nextAlarmTime);
        if (TextUtils.isEmpty(nextAlarmTime) || TextUtils.isEmpty(nextAlarmTitle)) {
            rv.setViewVisibility(getLabelIconViewId(), GONE);
            rv.setViewVisibility(getNextAlarmTitleViewId(), GONE);
            rv.setViewVisibility(getLabelIconCustomViewId(), GONE);
            rv.setViewVisibility(getNextAlarmTitleCustomViewId(), GONE);
            return;
        }

        String nextAlarmTitleText = isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, nextAlarmTitle) : nextAlarmTitle;

        if (WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs)) {
            rv.setViewVisibility(getLabelIconViewId(), VISIBLE);
            rv.setViewVisibility(getNextAlarmTitleViewId(), VISIBLE);
            rv.setViewVisibility(getLabelIconCustomViewId(), GONE);
            rv.setViewVisibility(getNextAlarmTitleCustomViewId(), GONE);
            rv.setTextViewText(getNextAlarmTitleViewId(), nextAlarmTitleText);
        } else {
            rv.setViewVisibility(getLabelIconViewId(), GONE);
            rv.setViewVisibility(getNextAlarmTitleViewId(), GONE);
            rv.setViewVisibility(getLabelIconCustomViewId(), VISIBLE);
            rv.setViewVisibility(getNextAlarmTitleCustomViewId(), VISIBLE);
            rv.setTextColor(getNextAlarmTitleCustomViewId(), WidgetDAO.getNextAlarmWidgetCustomAlarmTitleColor(prefs));
            rv.setTextViewText(getNextAlarmTitleCustomViewId(), nextAlarmTitleText);
        }
    }

    /** Shows the place of the next alarm's event in the third line, or hides the line. */
    private void configureLocation(RemoteViews rv, Context context, SharedPreferences prefs, String nextAlarmTime) {
        final boolean defaultColor = WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs);
        // The place uses one text view in both color modes: only it holds the focus that lets a
        // place too long for the widget scroll slowly.
        rv.setViewVisibility(R.id.nextAlarmLocationForCustomColor, GONE);
        configureRow(rv, context, prefs, nextAlarmTime, mLocation, R.id.nextAlarmLocationRow, R.id.nextAlarmLocationIcon,
            R.id.nextAlarmLocationIconForCustomColor, R.id.nextAlarmLocation);
        if (!TextUtils.isEmpty(nextAlarmTime) && !TextUtils.isEmpty(mLocation) && mContext != null) {
            setRowTextColor(rv, R.id.nextAlarmLocation, defaultColor, prefs, 0xFF);
        }
        configureRow(rv, context, prefs, nextAlarmTime, eventTimeText(), R.id.nextAlarmEventTimeRow, R.id.nextAlarmEventTimeIcon,
            R.id.nextAlarmEventTimeIconForCustomColor, defaultColor ? R.id.nextAlarmEventTime : R.id.nextAlarmEventTimeForCustomColor);
        rv.setViewVisibility(defaultColor ? R.id.nextAlarmEventTimeForCustomColor : R.id.nextAlarmEventTime, GONE);
        if (!defaultColor) {
            rv.setTextColor(R.id.nextAlarmEventTimeForCustomColor, WidgetDAO.getNextAlarmWidgetCustomAlarmTitleColor(prefs));
        }
        // The profile: small, without an icon, a little dimmer than the title.
        configureRow(rv, context, prefs, nextAlarmTime, profileText(), R.id.nextAlarmProfileRow, 0, 0, R.id.nextAlarmProfile);
        rv.setViewVisibility(R.id.nextAlarmProfileForCustomColor, GONE);
        rv.setViewVisibility(R.id.nextAlarmProfileIcon, GONE);
        rv.setViewVisibility(R.id.nextAlarmProfileIconForCustomColor, GONE);
        if (!TextUtils.isEmpty(nextAlarmTime) && !TextUtils.isEmpty(profileText()) && mContext != null) {
            setRowTextColor(rv, R.id.nextAlarmProfile, defaultColor, prefs, 0xB3);
        }
    }

    /** Shows one line of the next calendar alarm with its icon, or hides it when there is no text. */
    private void configureRow(RemoteViews rv, Context context, SharedPreferences prefs, String nextAlarmTime, String value,
                              int rowId, int iconId, int customIconId, int textId) {
        if (TextUtils.isEmpty(nextAlarmTime) || TextUtils.isEmpty(value)) {
            rv.setViewVisibility(rowId, GONE);
            return;
        }
        final boolean defaultColor = WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs);
        rv.setViewVisibility(rowId, VISIBLE);
        if (iconId != 0) {
            rv.setViewVisibility(iconId, defaultColor ? VISIBLE : GONE);
            rv.setViewVisibility(customIconId, defaultColor ? GONE : VISIBLE);
        }
        rv.setViewVisibility(textId, VISIBLE);
        rv.setTextViewText(textId, isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, value) : value);
    }

    /**
     * Sets the color of a line that has a single text view for both color modes: the title color
     * of the widget, or the custom title color, with the given alpha.
     */
    private void setRowTextColor(RemoteViews rv, int textId, boolean defaultColor, SharedPreferences prefs, int alpha) {
        if (!defaultColor) {
            final int color = WidgetDAO.getNextAlarmWidgetCustomAlarmTitleColor(prefs);
            rv.setTextColor(textId, (color & 0x00FFFFFF) | (Math.min(alpha, color >>> 24) << 24));
            return;
        }
        if (alpha == 0xFF && SdkUtils.isAtLeastAndroid12()) {
            // Follows light and dark mode, like the title.
            rv.setColorStateList(textId, "setTextColor", R.color.next_alarm_widget_title_color);
            return;
        }
        final int color = androidx.core.content.ContextCompat.getColor(mContext, R.color.next_alarm_widget_title_color);
        rv.setTextColor(textId, (color & 0x00FFFFFF) | (alpha << 24));
    }

    @Override
    protected void configureSizes(RemoteViews rv, DigitalWidgetSizes sizes) {
        super.configureSizes(rv, sizes);
        rv.setTextViewTextSize(R.id.nextAlarmLocation, COMPLEX_UNIT_PX, sizes.mFontSizePx);
        rv.setTextViewTextSize(R.id.nextAlarmLocationForCustomColor, COMPLEX_UNIT_PX, sizes.mFontSizePx);
        rv.setTextViewTextSize(R.id.nextAlarmEventTime, COMPLEX_UNIT_PX, sizes.mFontSizePx);
        rv.setTextViewTextSize(R.id.nextAlarmEventTimeForCustomColor, COMPLEX_UNIT_PX, sizes.mFontSizePx);
        rv.setTextViewTextSize(R.id.nextAlarmProfile, COMPLEX_UNIT_PX, profileFontSize(sizes.mFontSizePx));
    }

    /** The profile line is smaller than the others. */
    private static float profileFontSize(float fontSizePx) {
        return Math.max(1f, fontSizePx * 0.75f);
    }

    @Override
    protected void configureBitmaps(RemoteViews rv, DigitalWidgetSizes sizes) {
        super.configureBitmaps(rv, sizes);
        if (mContext == null) {
            return;
        }
        final SharedPreferences prefs = com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext);
        final boolean defaultColor = WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs);
        // The default icon is tinted by the layout, so it follows light and dark mode.
        final int color = defaultColor ? android.graphics.Color.WHITE
            : WidgetDAO.getNextAlarmWidgetCustomAlarmTitleColor(prefs);
        final int size = Math.max(1, sizes.mIconFontSizePx);
        if (!TextUtils.isEmpty(mLocation)) {
            // As large as the alarm and label icons, with the same padding.
            setRowIcon(rv, sizes, createIcon(mContext, R.drawable.ic_calendar_alarm_location, size, color),
                defaultColor ? R.id.nextAlarmLocationIcon : R.id.nextAlarmLocationIconForCustomColor);
        }
        if (!TextUtils.isEmpty(eventTimeText())) {
            setRowIcon(rv, sizes, createIcon(mContext, R.drawable.ic_calendar_info_event, size, color),
                defaultColor ? R.id.nextAlarmEventTimeIcon : R.id.nextAlarmEventTimeIconForCustomColor);
        }
    }

    private static void setRowIcon(RemoteViews rv, DigitalWidgetSizes sizes, android.graphics.Bitmap icon, int iconId) {
        if (icon != null) {
            rv.setImageViewBitmap(iconId, icon);
            rv.setViewPadding(iconId, sizes.mIconPaddingPx, 0, sizes.mIconPaddingPx, 0);
        }
    }

    /** Draws a line icon as large as the text next to it. */
    private static android.graphics.Bitmap createIcon(Context context, int drawableId, int sizePx, int color) {
        final android.graphics.drawable.Drawable drawable = androidx.core.content.ContextCompat.getDrawable(
            context, drawableId);
        if (drawable == null) {
            return null;
        }
        final android.graphics.drawable.Drawable icon = drawable.mutate();
        icon.setTint(color);
        final android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(sizePx, sizePx,
            android.graphics.Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, sizePx, sizePx);
        icon.draw(new android.graphics.Canvas(bitmap));
        return bitmap;
    }

    @Override
    protected void configureBackground(RemoteViews rv, Context context, SharedPreferences prefs, int widthPx, int heightPx) {
        if (!WidgetDAO.isBackgroundDisplayedOnNextAlarmWidget(prefs) || widthPx <= 0 || heightPx <= 0) {
            rv.setIcon(R.id.digitalWidgetBackground, METHOD_SET_IMAGE_ICON, null);
            return;
        }

        int radius = (int) dpToPx(WidgetDAO.isNextAlarmWidgetBackgroundCornerRadiusCustomizable(prefs)
            ? WidgetDAO.getNextAlarmWidgetBackgroundCornerRadius(prefs)
            : DEFAULT_WIDGET_BACKGROUND_CORNER_RADIUS, context.getResources().getDisplayMetrics());

        int color = WidgetDAO.getNextAlarmWidgetBackgroundColor(prefs);

        boolean isDefaultBackgroundColor = WidgetDAO.isNextAlarmWidgetDefaultBackgroundColor(prefs);

        if (SdkUtils.isAtLeastAndroid12()) {
            if (isDefaultBackgroundColor) {
                Icon dayIcon = WidgetUtils.createRoundedIcon(widthPx, heightPx, WidgetUtils.getBackgroundColorDay(context), radius);

                Icon nightIcon = WidgetUtils.createRoundedIcon(widthPx, heightPx, WidgetUtils.getBackgroundColorNight(context), radius);

                rv.setIcon(R.id.digitalWidgetBackground, METHOD_SET_IMAGE_ICON, dayIcon, nightIcon);
            } else {
                Icon icon = WidgetUtils.createRoundedIcon(widthPx, heightPx, color, radius);
                rv.setIcon(R.id.digitalWidgetBackground, METHOD_SET_IMAGE_ICON, icon);
            }
        } else {
            if (isDefaultBackgroundColor) {
                final Icon backgroundIcon = Icon.createWithResource(context, R.drawable.appwidget_digital_background);
                rv.setIcon(R.id.digitalWidgetBackground, METHOD_SET_IMAGE_ICON, backgroundIcon);
            } else {
                Icon icon = WidgetUtils.createRoundedIcon(widthPx, heightPx, color, radius);
                rv.setIcon(R.id.digitalWidgetBackground, METHOD_SET_IMAGE_ICON, icon);
            }
        }
    }

    @Override
    protected void configureSizerClock(View sizer, SharedPreferences prefs) {
    }

    @Override
    protected void configureSizerDate(View sizer, Context context, SharedPreferences prefs) {
    }

    @Override
    protected void configureSizerNextAlarm(View sizer, Context context, SharedPreferences prefs, String nextAlarmTime) {
        final Context localizedContext = Utils.getLocalizedContext(context);
        final TextView nextAlarmIcon = sizer.findViewById(getNextAlarmIconId());
        final TextView nextAlarm = sizer.findViewById(getNextAlarmViewId());
        final TextView nextAlarmIconForCustomColor = sizer.findViewById(getNextAlarmIconCustomId());
        final TextView nextAlarmForCustomColor = sizer.findViewById(getNextAlarmCustomViewId());
        final TextView noAlarmTitle = sizer.findViewById(getNoAlarmTitleViewId());
        final TextView noAlarmTitleForCustomColor = sizer.findViewById(getNoAlarmTitleCustomViewId());

        final boolean isDefaultTitleColor = WidgetDAO.isNextAlarmWidgetDefaultTitleColor(prefs);
        final int customTitleColor = WidgetDAO.getNextAlarmWidgetCustomTitleColor(prefs);
        final int customAlarmColor = WidgetDAO.getNextAlarmWidgetCustomAlarmColor(prefs);

        if (TextUtils.isEmpty(nextAlarmTime)) {
            nextAlarm.setVisibility(GONE);
            nextAlarmIcon.setVisibility(GONE);
            nextAlarmForCustomColor.setVisibility(GONE);
            nextAlarmIconForCustomColor.setVisibility(GONE);

            String noAlarm = localizedContext.getString(R.string.next_alarm_widget_title_no_alarm);
            String noAlarmText = isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, noAlarm) : noAlarm;

            if (isDefaultTitleColor) {
                noAlarmTitle.setVisibility(VISIBLE);
                noAlarmTitleForCustomColor.setVisibility(GONE);
                noAlarmTitle.setText(noAlarmText);
            } else {
                noAlarmTitle.setVisibility(GONE);
                noAlarmTitleForCustomColor.setVisibility(VISIBLE);
                noAlarmTitleForCustomColor.setText(noAlarmText);
                noAlarmTitleForCustomColor.setTextColor(customTitleColor);
            }
        } else {
            noAlarmTitle.setVisibility(GONE);
            noAlarmTitleForCustomColor.setVisibility(GONE);

            String nextAlarmText = isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, nextAlarmTime) : nextAlarmTime;

            if (WidgetDAO.isNextAlarmWidgetDefaultAlarmColor(prefs)) {
                nextAlarm.setVisibility(VISIBLE);
                nextAlarmIcon.setVisibility(VISIBLE);
                nextAlarmForCustomColor.setVisibility(GONE);
                nextAlarmIconForCustomColor.setVisibility(GONE);
                nextAlarm.setText(nextAlarmText);
                nextAlarmIcon.setTypeface(ClockUtils.getAlarmIconTypeface(context));
            } else {
                nextAlarm.setVisibility(GONE);
                nextAlarmIcon.setVisibility(GONE);
                nextAlarmForCustomColor.setVisibility(VISIBLE);
                nextAlarmIconForCustomColor.setVisibility(VISIBLE);
                nextAlarmForCustomColor.setText(nextAlarmText);
                nextAlarmForCustomColor.setTextColor(customAlarmColor);
                nextAlarmIconForCustomColor.setTypeface(ClockUtils.getAlarmIconTypeface(context));
                nextAlarmIconForCustomColor.setTextColor(customAlarmColor);
            }
        }
    }

    @Override
    protected void configureSizerNextAlarmTitle(View sizer, Context context, SharedPreferences prefs, String nextAlarmTime) {
        // The calendar lines take room too, so the fonts shrink to fit them. A long place does not
        // make the fonts smaller than the other lines need: it scrolls instead.
        final boolean hasAlarm = !TextUtils.isEmpty(nextAlarmTime);
        sizer.findViewById(R.id.nextAlarmTopSpace).setVisibility(hasAlarm ? VISIBLE : GONE);
        sizer.findViewById(R.id.nextAlarmBottomSpace).setVisibility(hasAlarm ? VISIBLE : GONE);
        final String nextAlarmTitle = AlarmUtils.getNextAlarmTitle(context);
        int widest = Math.max(nextAlarmTime == null ? 0 : nextAlarmTime.length(),
            Math.max(nextAlarmTitle == null ? 0 : nextAlarmTitle.length(), eventTimeText().length()));
        String place = mLocation;
        if (place.length() > widest) {
            place = place.substring(0, Math.max(1, widest));
        }
        configureSizerRow(sizer, context, prefs, hasAlarm, place, R.id.nextAlarmLocationRow,
            R.id.nextAlarmLocationIcon, R.id.nextAlarmLocation);
        configureSizerRow(sizer, context, prefs, hasAlarm, eventTimeText(), R.id.nextAlarmEventTimeRow,
            R.id.nextAlarmEventTimeIcon, R.id.nextAlarmEventTime);
        configureSizerRow(sizer, context, prefs, hasAlarm, profileText(), R.id.nextAlarmProfileRow,
            0, R.id.nextAlarmProfile);
        sizer.findViewById(R.id.nextAlarmProfileIcon).setVisibility(GONE);
        final TextView labelIcon = sizer.findViewById(getLabelIconViewId());
        final TextView nextAlarmTitleView = sizer.findViewById(getNextAlarmTitleViewId());
        final TextView labelIconForCustomColor = sizer.findViewById(getLabelIconCustomViewId());
        final TextView nextAlarmTitleViewForCustomColor = sizer.findViewById(getNextAlarmTitleCustomViewId());

        if (TextUtils.isEmpty(nextAlarmTime) || TextUtils.isEmpty(nextAlarmTitle)) {
            labelIcon.setVisibility(GONE);
            nextAlarmTitleView.setVisibility(GONE);
            labelIconForCustomColor.setVisibility(GONE);
            nextAlarmTitleViewForCustomColor.setVisibility(GONE);
            return;
        }

        String nextAlarmTitleText = isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, nextAlarmTitle) : nextAlarmTitle;

        if (WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs)) {
            labelIcon.setVisibility(VISIBLE);
            nextAlarmTitleView.setVisibility(VISIBLE);
            labelIconForCustomColor.setVisibility(GONE);
            nextAlarmTitleViewForCustomColor.setVisibility(GONE);
            labelIcon.setTypeface(ClockUtils.getAlarmIconTypeface(context));
            nextAlarmTitleView.setText(nextAlarmTitleText);
        } else {
            int nextAlarmTitleColor = WidgetDAO.getNextAlarmWidgetCustomAlarmTitleColor(prefs);

            labelIcon.setVisibility(GONE);
            nextAlarmTitleView.setVisibility(GONE);
            labelIconForCustomColor.setVisibility(VISIBLE);
            nextAlarmTitleViewForCustomColor.setVisibility(VISIBLE);
            labelIconForCustomColor.setTypeface(ClockUtils.getAlarmIconTypeface(context));
            labelIconForCustomColor.setTextColor(nextAlarmTitleColor);
            nextAlarmTitleViewForCustomColor.setText(nextAlarmTitleText);
            nextAlarmTitleViewForCustomColor.setTextColor(nextAlarmTitleColor);
        }
    }

    private void configureSizerRow(View sizer, Context context, SharedPreferences prefs, boolean hasAlarm,
                                   String value, int rowId, int iconId, int textId) {
        final boolean shown = hasAlarm && !TextUtils.isEmpty(value);
        sizer.findViewById(rowId).setVisibility(shown ? VISIBLE : GONE);
        if (shown) {
            ((TextView) sizer.findViewById(textId)).setText(isTextUppercase(prefs) ? WidgetUtils.toUpperCase(context, value) : value);
            if (iconId != 0) {
                ((TextView) sizer.findViewById(iconId)).setTypeface(ClockUtils.getAlarmIconTypeface(context));
            }
        }
    }

    @Override
    protected void configureClockForMeasurement(View sizer, DigitalWidgetSizes measuredSizes, SharedPreferences prefs) {
    }

    @Override
    protected void configureDateForMeasurement(View sizer, DigitalWidgetSizes measuredSizes, SharedPreferences prefs) {
    }

    @Override
    protected void configureNextAlarmForMeasurement(View sizer, DigitalWidgetSizes measuredSizes, SharedPreferences prefs) {
        final TextView locationIcon = sizer.findViewById(R.id.nextAlarmLocationIcon);
        final TextView location = sizer.findViewById(R.id.nextAlarmLocation);
        locationIcon.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mIconFontSizePx);
        locationIcon.setPadding(measuredSizes.mIconPaddingPx, 0, measuredSizes.mIconPaddingPx, 0);
        location.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
        final TextView eventTimeIcon = sizer.findViewById(R.id.nextAlarmEventTimeIcon);
        eventTimeIcon.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mIconFontSizePx);
        eventTimeIcon.setPadding(measuredSizes.mIconPaddingPx, 0, measuredSizes.mIconPaddingPx, 0);
        ((TextView) sizer.findViewById(R.id.nextAlarmEventTime)).setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
        ((TextView) sizer.findViewById(R.id.nextAlarmProfile)).setTextSize(COMPLEX_UNIT_PX,
            profileFontSize(measuredSizes.mFontSizePx));

        if (WidgetDAO.isNextAlarmWidgetDefaultAlarmColor(prefs)) {
            final TextView nextAlarm = sizer.findViewById(getNextAlarmViewId());
            final TextView nextAlarmIcon = sizer.findViewById(getNextAlarmIconId());

            nextAlarm.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
            nextAlarmIcon.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mIconFontSizePx);
            nextAlarmIcon.setPadding(measuredSizes.mIconPaddingPx, 0, measuredSizes.mIconPaddingPx, 0);
        } else {
            final TextView nextAlarmForCustomColor = sizer.findViewById(getNextAlarmCustomViewId());
            final TextView nextAlarmIconForCustomColor = sizer.findViewById(getNextAlarmIconCustomId());

            nextAlarmForCustomColor.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
            nextAlarmIconForCustomColor.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mIconFontSizePx);
            nextAlarmIconForCustomColor.setPadding(measuredSizes.mIconPaddingPx, 0, measuredSizes.mIconPaddingPx, 0);
        }

        if (WidgetDAO.isNextAlarmWidgetDefaultTitleColor(prefs)) {
            final TextView nextAlarmText = sizer.findViewById(getNoAlarmTitleViewId());
            nextAlarmText.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
        } else {
            final TextView nextAlarmTextForCustomColor = sizer.findViewById(getNoAlarmTitleCustomViewId());
            nextAlarmTextForCustomColor.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
        }

        if (WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs)) {
            final TextView labelIcon = sizer.findViewById(getLabelIconViewId());
            final TextView nextAlarmTitle = sizer.findViewById(getNextAlarmTitleViewId());
            labelIcon.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mIconFontSizePx);
            labelIcon.setPadding(measuredSizes.mIconPaddingPx, 0, measuredSizes.mIconPaddingPx, 0);
            nextAlarmTitle.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
        } else {
            final TextView labelIconForCustomColor = sizer.findViewById(getLabelIconCustomViewId());
            final TextView nextAlarmTitleForCustomColor = sizer.findViewById(getNextAlarmTitleCustomViewId());
            labelIconForCustomColor.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mIconFontSizePx);
            labelIconForCustomColor.setPadding(measuredSizes.mIconPaddingPx, 0, measuredSizes.mIconPaddingPx, 0);
            nextAlarmTitleForCustomColor.setTextSize(COMPLEX_UNIT_PX, measuredSizes.mFontSizePx);
        }
    }

    @Override
    protected void finalizeMeasurement(View sizer, DigitalWidgetSizes measuredSizes, SharedPreferences prefs) {
        if (WidgetDAO.isNextAlarmWidgetDefaultAlarmColor(prefs)) {
            final TextView nextAlarmIcon = sizer.findViewById(getNextAlarmIconId());
            if (nextAlarmIcon.getVisibility() == VISIBLE) {
                measuredSizes.mIconBitmap = WidgetUtils.createBitmap(nextAlarmIcon);
            }
        } else {
            final TextView nextAlarmIconForCustomColor = sizer.findViewById(getNextAlarmIconCustomId());
            if (nextAlarmIconForCustomColor.getVisibility() == VISIBLE) {
                measuredSizes.mIconBitmap = WidgetUtils.createBitmap(nextAlarmIconForCustomColor);
            }
        }

        if (WidgetDAO.isNextAlarmWidgetDefaultAlarmTitleColor(prefs)) {
            TextView labelIcon = sizer.findViewById(getLabelIconViewId());
            if (labelIcon.getVisibility() == VISIBLE) {
                measuredSizes.mLabelBitmap = WidgetUtils.createBitmap(labelIcon);
            }
        } else {
            TextView labelIconForCustomColor = sizer.findViewById(getLabelIconCustomViewId());
            if (labelIconForCustomColor.getVisibility() == VISIBLE) {
                measuredSizes.mLabelBitmap = WidgetUtils.createBitmap(labelIconForCustomColor);
            }
        }
    }

    @Override
    protected void relayoutWidget(Context context, AppWidgetManager wm, int widgetId, Bundle options) {
        // A new update reads the event again: its text says how long until it rings.
        mInfo = null;
        mInfoFor = -1;
        super.relayoutWidget(context, wm, widgetId, options);
    }

    /** The calendar info of the next alarm, read off the main thread just before an update (#93). */
    private record Prefetched(long id, long at, @androidx.annotation.Nullable CalendarAlarmInfo.Info info) {
    }

    /** A prefetched info is used only this soon after: its text says how long until it rings. */
    private static final long PREFETCH_FRESH_MS = 10_000;
    private static volatile Prefetched sPrefetched;

    /**
     * Reads the calendar info of the next alarm for the coming widget update. Runs off the main
     * thread, only when a Next alarm widget exists.
     */
    public static void prefetch(Context context, @androidx.annotation.Nullable com.best.deskclock.provider.AlarmInstance next) {
        if (next == null) {
            sPrefetched = null;
            return;
        }
        try {
            final AppWidgetManager wm = AppWidgetManager.getInstance(context);
            if (wm == null || wm.getAppWidgetIds(new ComponentName(context, NextAlarmAppWidgetProvider.class)).length == 0) {
                return;
            }
            final long now = System.currentTimeMillis();
            sPrefetched = new Prefetched(next.mId, now, CalendarAlarmInfo.forAlarm(context, next, now));
        } catch (RuntimeException e) {
            sPrefetched = null;
            com.best.deskclock.utils.LogUtils.w("Next alarm widget: could not read the calendar alarm ahead: " + e);
        }
    }

    @Keep
    public static void updateAppWidget(Context context, AppWidgetManager wm, int widgetId) {
        new NextAlarmAppWidgetProvider().relayoutWidget(context, wm, widgetId, wm.getAppWidgetOptions(widgetId));
    }

}
