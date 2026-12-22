// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.Application;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.City;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.mighty.calendar.CalendarAlarmInfo;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.utils.WidgetUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * When the digital, vertical and next alarm widgets are updated (#137) and how much work an update
 * is (#144): the shared midnight update lasts as long as any of them needs it, the city update
 * reaches the digital widget, light and dark reach all of them, the city rows are built once, and
 * the next alarm is read off the main thread.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DigitalWidgetsUpdateTest {

    private static final String ACTION_ON_DAY_CHANGE = "com.best.deskclock.ON_DAY_CHANGE";

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final AppWidgetManager mWm = AppWidgetManager.getInstance(mContext);
    private final SharedPreferences mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);

    /** Counts how often the city rows are built. */
    private static final class CountingDigitalProvider extends DigitalAppWidgetProvider {
        private int mBuilds;

        @Override
        RemoteViews.RemoteCollectionItems buildRemoteCollectionItemsForCities(
            Context context, SharedPreferences prefs, int widgetId, List<City> cities) {
            mBuilds++;
            return super.buildRemoteCollectionItemsForCities(context, prefs, widgetId, cities);
        }
    }

    private static final class CountingNextAlarmProvider extends NextAlarmAppWidgetProvider {
        private int mBuilds;

        @Override
        RemoteViews.RemoteCollectionItems buildRemoteCollectionItemsForCities(
            Context context, SharedPreferences prefs, int widgetId, List<City> cities) {
            mBuilds++;
            return super.buildRemoteCollectionItemsForCities(context, prefs, widgetId, cities);
        }
    }

    @Before
    public void setUp() throws Exception {
        mPrefs.edit().putBoolean(PreferencesKeys.KEY_AUTO_HOME_CLOCK, false)
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_WORLD_CITIES_DISPLAYED, true)
            .putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_NEXT_ALARM, true)
            .putBoolean(PreferencesKeys.KEY_VERTICAL_WIDGET_DISPLAY_NEXT_ALARM, true).commit();
        selectCities(2);
        settle();
    }

    @After
    public void tearDown() throws Exception {
        selectCities(0);
        settle();
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppExecutors.getDiskIO().submit(() -> { }).get();
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void selectCities(int count) {
        final DataModel model = DataModel.getDataModel();
        final List<City> all = new ArrayList<>(model.getSelectedCities());
        all.addAll(model.getUnselectedCities());
        model.setSelectedCities(new ArrayList<>(all.subList(0, count)));
    }

    private int createWidget(Class<? extends BaseDigitalAppWidgetProvider> provider, int layout) {
        final int id = Shadows.shadowOf(mWm).createWidget(provider, layout);
        mWm.updateAppWidgetOptions(id, size(400, 800));
        return id;
    }

    private static Bundle size(int widthDp, int heightDp) {
        final Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
        return options;
    }

    private int digital() {
        return createWidget(DigitalAppWidgetProvider.class, R.layout.appwidget_digital);
    }

    private int vertical() {
        return createWidget(VerticalAppWidgetProvider.class, R.layout.appwidget_vertical);
    }

    private int nextAlarm() {
        return createWidget(NextAlarmAppWidgetProvider.class, R.layout.appwidget_next_alarm);
    }

    private List<Intent> plannedUpdates(String action, Class<?> receiver) {
        final List<Intent> planned = new ArrayList<>();
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : Shadows.shadowOf(mContext.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            final Intent intent = alarm.operation == null ? null : Shadows.shadowOf(alarm.operation).getSavedIntent();
            if (intent != null && (action == null ? receiver != null
                    && new ComponentName(mContext, receiver).equals(intent.getComponent())
                    : action.equals(intent.getAction()))) {
                planned.add(intent);
            }
        }
        return planned;
    }

    private boolean isMidnightUpdatePlanned() {
        return !plannedUpdates(null, DailyWidgetUpdateReceiver.class).isEmpty();
    }

    private static Intent deleted(int widgetId) {
        return new Intent(AppWidgetManager.ACTION_APPWIDGET_DELETED)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
    }

    /** A plain alarm in three hours. */
    private void addAlarm() {
        final Calendar time = Calendar.getInstance();
        time.add(Calendar.HOUR_OF_DAY, 3);
        final AlarmInstance alarm = new AlarmInstance(time);
        alarm.mLabel = "Dentist";
        alarm.addInstance(mContext.getContentResolver());
    }

    private boolean showsAlarm(int widgetId, BaseDigitalAppWidgetProvider provider) {
        final TextView text = Shadows.shadowOf(mWm).getViewFor(widgetId).findViewById(provider.getNextAlarmViewId());
        return text != null && text.getVisibility() == View.VISIBLE && text.getText().length() > 0;
    }

    // ---- #137: every widget stays right on its own ----

    @Test
    public void removingOneKindKeepsTheMidnightUpdateOfTheOthers() {
        final int[] others = {0};
        for (Runnable create : new Runnable[]{() -> others[0] = vertical(), () -> others[0] = nextAlarm()}) {
            create.run();
            WidgetUtils.scheduleDailyWidgetUpdate(mContext, DailyWidgetUpdateReceiver.class);
            new DigitalAppWidgetProvider().onReceive(mContext, deleted(9999));
            assertTrue(isMidnightUpdatePlanned());
        }
    }

    @Test
    public void removingTheLastWidgetStopsTheMidnightUpdate() {
        WidgetUtils.scheduleDailyWidgetUpdate(mContext, DailyWidgetUpdateReceiver.class);
        new DigitalAppWidgetProvider().onReceive(mContext, deleted(9999));
        assertFalse(isMidnightUpdatePlanned());
    }

    @Test
    public void cityUpdateGoesToTheDigitalWidgetAndSurvivesTheOtherKinds() throws Exception {
        digital();
        WidgetUtils.updateWidget(mContext, DigitalAppWidgetProvider.class);
        settle();
        new VerticalAppWidgetProvider().onDisabled(mContext);
        new NextAlarmAppWidgetProvider().onDisabled(mContext);

        final List<Intent> planned = plannedUpdates(ACTION_ON_DAY_CHANGE, null);
        assertEquals(1, planned.size());
        // Android 8+ delivers only a broadcast with an address to a receiver of the manifest.
        assertEquals(new ComponentName(mContext, DigitalAppWidgetProvider.class), planned.get(0).getComponent());

        new DigitalAppWidgetProvider().onDisabled(mContext);
        assertTrue(plannedUpdates(ACTION_ON_DAY_CHANGE, null).isEmpty());
    }

    @Test
    public void theOldCityUpdateIsCancelledAfterAnAppUpdate() throws Exception {
        final Intent old = new Intent(ACTION_ON_DAY_CHANGE);
        mContext.getSystemService(AlarmManager.class).set(AlarmManager.RTC, System.currentTimeMillis() + 60_000,
            PendingIntent.getBroadcast(mContext, 0, old, PendingIntent.FLAG_IMMUTABLE));
        DeskClockApplication.getDeviceSharedPreferences(mContext, "app_start").edit().clear().commit();

        assertTrue(DeskClockApplication.updateAfterChange(mContext));
        settle();

        assertTrue(plannedUpdates(ACTION_ON_DAY_CHANGE, null).isEmpty());
        assertNull(PendingIntent.getBroadcast(mContext, 0, old, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE));
    }

    /** Android tells only receivers registered in code about light and dark, never the manifest's. */
    @Test
    public void lightAndDarkReachAllKinds() throws Exception {
        final int digital = digital();
        final int vertical = vertical();
        final int nextAlarm = nextAlarm();
        ReflectionHelpers.setStaticField(BaseDigitalAppWidgetProvider.class, "sReceiversRegistered", false);
        final ShadowApplication app = Shadows.shadowOf(mContext);
        final List<ShadowApplication.Wrapper> before = new ArrayList<>(app.getRegisteredReceivers());
        new VerticalAppWidgetProvider().onUpdate(mContext, mWm, new int[]{vertical});
        settle();
        final List<BroadcastReceiver> added = new ArrayList<>();
        for (ShadowApplication.Wrapper wrapper : app.getRegisteredReceivers()) {
            if (!before.contains(wrapper) && wrapper.intentFilter.hasAction(Intent.ACTION_CONFIGURATION_CHANGED)) {
                added.add(wrapper.broadcastReceiver);
            }
        }
        assertEquals(1, added.size());

        addAlarm();
        added.get(0).onReceive(mContext, new Intent(Intent.ACTION_CONFIGURATION_CHANGED));
        settle();

        assertTrue(showsAlarm(vertical, new VerticalAppWidgetProvider()));
        assertTrue(showsAlarm(digital, new DigitalAppWidgetProvider()));
        assertTrue(showsAlarm(nextAlarm, new NextAlarmAppWidgetProvider()));
    }

    @Test
    public void profileLineFollowsLightAndDark() {
        checkProfileLine();
    }

    @Test
    @Config(sdk = 30)
    public void profileLineFollowsLightAndDarkBeforeAndroid12() {
        checkProfileLine();
    }

    /** One update of the widget, shown in light and in dark: the title colour, a little dimmer. */
    private void checkProfileLine() {
        for (boolean shadow : new boolean[]{false, true}) {
            for (boolean defaultColor : new boolean[]{true, false}) {
                mPrefs.edit().putBoolean(PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DEFAULT_ALARM_TITLE_COLOR, defaultColor)
                    .putInt(PreferencesKeys.KEY_NEXT_ALARM_WIDGET_CUSTOM_ALARM_TITLE_COLOR, Color.GREEN).commit();
                final NextAlarmAppWidgetProvider p = new NextAlarmAppWidgetProvider();
                ReflectionHelpers.setField(p, "mInfo", new CalendarAlarmInfo.Info(
                    "Dentist", "", "Rings at start", "Today", "Profile: Work"));
                final RemoteViews rv = new RemoteViews(mContext.getPackageName(),
                    shadow ? p.getLayoutWithShadowId() : p.getLayoutWithoutShadowId());
                p.configureNextAlarm(rv, mContext, mPrefs, "Rings at start");
                p.configureNextAlarmTitle(rv, mContext, mPrefs, "Rings at start", "Dentist");

                for (int night : new int[]{Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES}) {
                    final Configuration config = new Configuration(mContext.getResources().getConfiguration());
                    config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
                    final Context launcher = mContext.createConfigurationContext(config);
                    final TextView line = shownText(rv.apply(launcher, new FrameLayout(launcher)), "Profile: Work");
                    assertNotNull(line);
                    final int title = defaultColor
                        ? ContextCompat.getColor(launcher, R.color.next_alarm_widget_title_color) : Color.GREEN;
                    assertEquals("night=" + night + " default=" + defaultColor,
                        Integer.toHexString((title & 0x00FFFFFF) | 0xB3000000),
                        Integer.toHexString(line.getCurrentTextColor()));
                }
            }
        }
    }

    private static TextView shownText(View root, String text) {
        final ArrayList<View> found = new ArrayList<>();
        root.findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT);
        for (View view : found) {
            if (view.isShown() || view.getVisibility() == View.VISIBLE) {
                return (TextView) view;
            }
        }
        return null;
    }

    // ---- #144: the same result with less work ----

    @Test
    public void cityRowsAreBuiltOncePerUpdateAndOnlyWhenShown() {
        final CountingDigitalProvider provider = new CountingDigitalProvider();
        final int widget = digital();
        provider.relayoutWidget(mContext, mWm, widget, size(400, 800));
        assertEquals(1, provider.mBuilds);
        final View shown = Shadows.shadowOf(mWm).getViewFor(widget);
        assertEquals(View.VISIBLE, shown.findViewById(R.id.worldCityList).getVisibility());

        // Too low for the list, or switched off.
        provider.relayoutWidget(mContext, mWm, widget, size(400, 60));
        assertEquals(1, provider.mBuilds);
        mPrefs.edit().putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_WORLD_CITIES_DISPLAYED, false).commit();
        provider.relayoutWidget(mContext, mWm, widget, size(400, 800));
        assertEquals(1, provider.mBuilds);

        final CountingNextAlarmProvider withoutCities = new CountingNextAlarmProvider();
        withoutCities.relayoutWidget(mContext, mWm, nextAlarm(), size(400, 800));
        assertEquals(0, withoutCities.mBuilds);
    }

    @Test
    public void theCityUpdateStopsWithTheLastCity() throws Exception {
        digital();
        WidgetUtils.updateWidget(mContext, DigitalAppWidgetProvider.class);
        settle();
        assertEquals(1, plannedUpdates(ACTION_ON_DAY_CHANGE, null).size());

        selectCities(0);
        settle();
        assertTrue(plannedUpdates(ACTION_ON_DAY_CHANGE, null).isEmpty());
    }

    @Test
    public void nextAlarmIsReadOffTheMainThreadForEveryUpdate() throws Exception {
        addAlarm();
        for (Class<? extends BaseDigitalAppWidgetProvider> kind : List.of(DigitalAppWidgetProvider.class,
                VerticalAppWidgetProvider.class, NextAlarmAppWidgetProvider.class)) {
            final BaseDigitalAppWidgetProvider provider = ReflectionHelpers.callConstructor(kind);
            final List<Intent> updates = List.of(
                new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE),
                new Intent(AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, size(300, 300)),
                new Intent(Intent.ACTION_TIMEZONE_CHANGED));
            for (Intent update : updates) {
                final int widget = createWidget(kind, provider.getLayoutWithoutShadowId());
                update.setComponent(new ComponentName(mContext, kind))
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[]{widget});
                AlarmStateManager.sNextAlarmReadOnMainForTest = false;
                mContext.sendBroadcast(update);
                settle();
                assertFalse(kind + " " + update, AlarmStateManager.sNextAlarmReadOnMainForTest);
                assertTrue(kind + " " + update, showsAlarm(widget, provider));
            }

            final int widget = createWidget(kind, provider.getLayoutWithoutShadowId());
            AlarmStateManager.sNextAlarmReadOnMainForTest = false;
            WidgetUtils.updateWidget(mContext, kind);
            settle();
            assertFalse(kind + " updateWidget", AlarmStateManager.sNextAlarmReadOnMainForTest);
            assertTrue(kind + " updateWidget", showsAlarm(widget, provider));
        }
    }
}
