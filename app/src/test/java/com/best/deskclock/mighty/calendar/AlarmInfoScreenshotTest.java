// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmActivity;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.widgets.NextAlarmAppWidgetProvider;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Calendar;

/**
 * Renders the same alarm in the upcoming alarms list, the next alarm widget and on the alarm
 * screen. Runs only with -DscreenshotDir=...
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xxhdpi")
public class AlarmInfoScreenshotTest {

    private static final String ROOMS = "Konferenzraum Säntis; Konferenzraum Pilatus; Room 3.14 (Zürich)";

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        new File(d).mkdirs();
        return d;
    }

    private CalendarProfile setUpEvents(Application context) {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 7;
        profile.calendarName = "Outlook";
        profile.accountName = "work@example.com";
        profile.titleRegex = "Alarm:";
        profile.offsetEnabled = true;
        profile.offsetMinutes = 10;
        profile.ringAtStart = true;
        profile.addProfile(context.getContentResolver());
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(7L, "work@example.com");
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.set(Calendar.MINUTE, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Team weekly");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"Agenda: budget, hiring", ROOMS});
        c.add(Calendar.DAY_OF_YEAR, 1);
        CalendarAlarmSyncTest.addEvent(2, 7, c.getTimeInMillis(), "Alarm: Budget review");
        CalendarAlarmSyncTest.ENDS.put(2L, c.getTimeInMillis() + 90 * 60_000L);
        CalendarAlarmSyncTest.EVENT_DETAILS.put(2L, new String[]{"", null});
        CalendarAlarmSyncTest.ROOMS.put(2L, java.util.List.<String[]>of(new String[]{"Konferenzraum Säntis", "saentis@example.com"}));
        c.add(Calendar.DAY_OF_YEAR, 2);
        CalendarAlarmSyncTest.addEvent(3, 7, c.getTimeInMillis(), "Alarm: Dentist");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(3L, new String[]{"", ""});
        CalendarAlarmSync.syncAll(context);
        return profile;
    }

    private void list(String name) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile profile = setUpEvents(context);
        try (ActivityController<CalendarProfileEventsActivity> c = Robolectric.buildActivity(
            CalendarProfileEventsActivity.class, CalendarProfileEventsActivity.createIntent(context, profile.id)).setup()) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper(1000, java.util.concurrent.TimeUnit.MILLISECONDS);
            save(c.get().getWindow().getDecorView(), name);
        }
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
    }

    private void widget(String name, int widthDp, int heightDp) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        setUpEvents(context);
        final NextAlarmAppWidgetProvider provider = new NextAlarmAppWidgetProvider();
        final Bundle options = new Bundle();
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
        options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
        final java.lang.reflect.Method build = com.best.deskclock.widgets.BaseDigitalAppWidgetProvider.class
            .getDeclaredMethod("buildRemoteViewsForOrientation", android.content.Context.class, AppWidgetManager.class,
                int.class, Bundle.class, boolean.class, java.util.List.class);
        build.setAccessible(true);
        final RemoteViews rv = (RemoteViews) build.invoke(provider, context, AppWidgetManager.getInstance(context), 1,
            options, true, new java.util.ArrayList<>());
        final FrameLayout parent = new FrameLayout(context);
        parent.setBackgroundColor(0xFF3A4A5A);
        final float density = context.getResources().getDisplayMetrics().density;
        final int w = (int) (widthDp * density);
        final int h = (int) (heightDp * density);
        final View widget = rv.apply(context, parent);
        parent.addView(widget, new FrameLayout.LayoutParams(w, h));
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        parent.layout(0, 0, w, h);
        save(parent, name);
    }

    private void alarmScreen(String name) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final CalendarProfile profile = setUpEvents(context);
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(context.getContentResolver(), profile.id).get(0);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(context.getContentResolver(), event.alarmId).get(0);
        AlarmStateManager.setFiredState(context, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(context, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().visible().get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper(1000, java.util.concurrent.TimeUnit.MILLISECONDS);
        save(activity.getWindow().getDecorView(), name);
        activity.finish();
    }

    private static void save(View root, String name) throws Exception {
        final String out = dir();
        root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.getHeight(), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getWidth(), root.getHeight());
        final Bitmap bmp = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        try (FileOutputStream fos = new FileOutputStream(new File(out, name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    @Test
    public void listEn() throws Exception {
        list("alarm-info-list.png");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void listDe() throws Exception {
        list("alarm-info-list-de.png");
    }

    @Test
    public void widgetEn() throws Exception {
        widget("alarm-info-widget.png", 320, 200);
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void widgetDe() throws Exception {
        widget("alarm-info-widget-de.png", 320, 200);
    }

    @Test
    public void widgetSmallEn() throws Exception {
        widget("alarm-info-widget-small.png", 250, 110);
    }

    @Test
    public void alarmScreenEn() throws Exception {
        alarmScreen("alarm-info-alarm-screen.png");
    }

    @Test
    @Config(qualifiers = "de-w411dp-h891dp-xxhdpi")
    public void alarmScreenDe() throws Exception {
        alarmScreen("alarm-info-alarm-screen-de.png");
    }
}
