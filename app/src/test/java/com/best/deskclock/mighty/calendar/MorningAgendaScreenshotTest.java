// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.settings.MorningAgendaSettingsFragment;
import com.best.deskclock.settings.SettingsActivity;
import com.best.deskclock.widgets.TodayWidgetScreenshots;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Screenshots of Settings > Morning agenda, its notification, its window and the Today widget,
 * with demo data. Runs only with -DscreenshotDir=...
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class MorningAgendaScreenshotTest {

    private static final String DE = "de-w411dp-h891dp-xxhdpi";
    private static final int HOME = Color.parseColor("#3A4A5C");

    /** A demo alarm of the day. */
    private record Demo(int hour, int minute, String title, String location, String profile, int state, int color,
                        int minutesBefore, int length) {
    }

    private static final Demo[] DEMO = {
        new Demo(7, 30, "Alarm: Wake up", "", "Morning", TodayAlarms.STATE_RANG, 0xFF039BE5, 0, 0),
        new Demo(9, 20, "Alarm: Team weekly", "Room 2.14", "Work", TodayAlarms.STATE_RINGS, 0xFF33B679, 5, 90),
        new Demo(12, 15, "Pill", "", "Medication", TodayAlarms.STATE_SILENT, 0xFFE67C73, 0, 15),
        new Demo(17, 45, "Alarm: Pick up kids", "", "Family", TodayAlarms.STATE_OFF, 0xFFF6BF26, 15, 30),
    };

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    /** @param morning as at the agenda time: nothing has rung yet */
    private static List<TodayAlarms.Item> items(boolean empty, boolean morning) {
        final List<TodayAlarms.Item> items = new ArrayList<>();
        if (empty) {
            return items;
        }
        for (Demo demo : DEMO) {
            final Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, demo.hour());
            c.set(Calendar.MINUTE, demo.minute());
            final long begin = c.getTimeInMillis() + demo.minutesBefore() * 60_000L;
            final int state = morning && demo.state() == TodayAlarms.STATE_RANG ? TodayAlarms.STATE_RINGS : demo.state();
            items.add(new TodayAlarms.Item(c.getTimeInMillis(), demo.title(), demo.location(), demo.profile(),
                state, items.size(), demo.color(), 1, begin, demo.length() == 0 ? 0 : begin + demo.length() * 60_000L));
        }
        return items;
    }

    private static void drain() {
        for (int i = 0; i < 4; i++) {
            ShadowLooper.idleMainLooper();
        }
    }

    private static Bitmap draw(View root, int w, int h) {
        for (int i = 0; i < 2; i++) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);
            drain();
        }
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        return bmp;
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    private static FrameLayout frame(Context context, int color) {
        final FrameLayout frame = new FrameLayout(context);
        final int pad = Math.round(12 * context.getResources().getDisplayMetrics().density);
        frame.setBackgroundColor(color);
        frame.setPadding(pad, pad, pad, pad);
        return frame;
    }

    private static int px(Context context, int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    /** The main menu scrolled to Morning agenda, or the submenu. */
    private void settings(String name, boolean submenu) throws Exception {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            drain();
            if (submenu) {
                c.get().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new MorningAgendaSettingsFragment()).commitNow();
            } else {
                final androidx.recyclerview.widget.RecyclerView list =
                    c.get().getWindow().getDecorView().findViewById(androidx.preference.R.id.recycler_view);
                list.scrollBy(0, 1300);
            }
            drain();
            final View root = c.get().getWindow().getDecorView();
            save(draw(root, root.getWidth(), root.getHeight()), name);
        }
    }

    /** Settings > Morning agenda with the "Off until" sheet open (long press on the switch). */
    private void sheet(String name) throws Exception {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final MorningAgendaSettingsFragment fragment = new MorningAgendaSettingsFragment();
            c.get().getSupportFragmentManager().beginTransaction()
                .replace(R.id.content_frame, fragment).commitNow();
            drain();
            final View root = c.get().getWindow().getDecorView();
            draw(root, root.getWidth(), root.getHeight());
            final androidx.recyclerview.widget.RecyclerView list =
                root.findViewById(androidx.preference.R.id.recycler_view);
            list.getChildAt(1).performLongClick();
            drain();
            final Bitmap bmp = draw(root, root.getWidth(), root.getHeight());
            final Canvas canvas = new Canvas(bmp);
            canvas.drawColor(0x99000000);
            canvas.drawBitmap(draw(fragment.getSheet().getDialog().getWindow().getDecorView(),
                root.getWidth(), root.getHeight()), 0, 0, null);
            save(bmp, name);
            fragment.getSheet().getDialog().dismiss();
        }
    }

    /** Settings > Morning agenda while it is off until next Monday. */
    private void paused(String name) throws Exception {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        do {
            c.add(Calendar.DAY_OF_YEAR, 1);
        } while (c.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY);
        MorningAgenda.offUntil(ApplicationProvider.getApplicationContext(), c.getTimeInMillis());
        settings(name, true);
    }

    /** The expanded agenda notification, as Android draws it. */
    private void notification(String name, boolean empty) throws Exception {
        final Context context = ApplicationProvider.getApplicationContext();
        final Notification n = MorningAgenda.build(context, items(empty, true), null);
        final Notification.Builder builder = Notification.Builder.recoverBuilder(context, n);
        final android.widget.RemoteViews rv = empty ? builder.createContentView() : builder.createBigContentView();
        final FrameLayout frame = frame(context, Color.parseColor("#E8EAF2"));
        final FrameLayout card = new FrameLayout(context);
        final android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(px(context, 24));
        card.setBackground(bg);
        card.addView(rv.apply(context, card));
        frame.addView(card);
        save(draw(frame, px(context, 411), px(context, empty ? 120 : 230)), name);
    }

    /** The agenda window over the home screen. */
    private void window(String name, boolean empty) throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final FrameLayout home = new FrameLayout(activity);
            home.setBackgroundColor(HOME);
            final View window = LayoutInflater.from(activity).inflate(R.layout.morning_agenda_popup, home, false);
            MorningAgendaActivity.bind(window, items(empty, false));
            home.addView(window);
            save(draw(home, px(activity, 411), px(activity, 891)), name);
        }
    }

    /** The Today widget with the rows the widget service builds. */
    private void widget(String name, boolean empty, int heightDp) throws Exception {
        final Context context = ApplicationProvider.getApplicationContext();
        final FrameLayout frame = frame(context, HOME);
        frame.addView(TodayWidgetScreenshots.widget(context, items(empty, false)));
        save(draw(frame, px(context, 324), px(context, heightDp + 24)), name);
    }

    @Test public void mainEn() throws Exception { settings("1-settings-main.png", false); }
    @Test @Config(qualifiers = DE) public void mainDe() throws Exception { settings("1-settings-main-de.png", false); }
    @Test public void subEn() throws Exception { settings("2-morning-agenda.png", true); }
    @Test @Config(qualifiers = DE) public void subDe() throws Exception { settings("2-morning-agenda-de.png", true); }
    @Test public void notifEn() throws Exception { notification("3-notification.png", false); }
    @Test @Config(qualifiers = DE) public void notifDe() throws Exception { notification("3-notification-de.png", false); }
    @Test public void notifNoneEn() throws Exception { notification("4-notification-none.png", true); }
    @Test @Config(qualifiers = DE) public void notifNoneDe() throws Exception { notification("4-notification-none-de.png", true); }
    @Test public void widgetEn() throws Exception { widget("5-today-widget.png", false, 250); }
    @Test @Config(qualifiers = DE) public void widgetDe() throws Exception { widget("5-today-widget-de.png", false, 250); }
    @Test public void widgetNoneEn() throws Exception { widget("6-today-widget-none.png", true, 140); }
    @Test @Config(qualifiers = DE) public void widgetNoneDe() throws Exception { widget("6-today-widget-none-de.png", true, 140); }
    @Test public void sheetEn() throws Exception { sheet("7-off-until-sheet.png"); }
    @Test @Config(qualifiers = DE) public void sheetDe() throws Exception { sheet("7-off-until-sheet-de.png"); }
    @Test public void pausedEn() throws Exception { paused("8-morning-agenda-off-until.png"); }
    @Test @Config(qualifiers = DE) public void pausedDe() throws Exception { paused("8-morning-agenda-off-until-de.png"); }
    @Test public void windowEn() throws Exception { window("9-window.png", false); }
    @Test @Config(qualifiers = DE) public void windowDe() throws Exception { window("9-window-de.png", false); }
    @Test public void windowNoneEn() throws Exception { window("10-window-none.png", true); }
    @Test @Config(qualifiers = DE) public void windowNoneDe() throws Exception { window("10-window-none-de.png", true); }
}
