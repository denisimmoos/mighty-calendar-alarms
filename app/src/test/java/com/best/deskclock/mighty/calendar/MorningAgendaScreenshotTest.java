// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.Application;
import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.settings.MorningAgendaSettingsFragment;
import com.best.deskclock.settings.SettingsActivity;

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
import java.util.Calendar;

/** Mockups of Settings > Morning agenda, its notification and the Today widget. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class MorningAgendaScreenshotTest {

    private static final String DE = "de-w411dp-h891dp-xxhdpi";

    private static String dir() {
        final String d = System.getProperty("screenshotDir");
        Assume.assumeTrue(d != null);
        return d;
    }

    /** time, title, details (EN), details (DE), state 0 normal / 1 silent / 2 off / 3 already rang */
    private static final Object[][] ROWS = {
        {7, 30, "Alarm: Wake up", "Morning", "Morning", 3},
        {9, 20, "Alarm: Team weekly", "Room 2.14 · Work", "Room 2.14 · Work", 0},
        {12, 15, "Pill", "Medication · silent", "Medication · stumm", 1},
        {17, 45, "Alarm: Pick up kids", "Family · off", "Family · aus", 2},
    };

    private static boolean de(Context c) {
        return c.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("de");
    }

    private static String time(Context c, int h, int m) {
        final Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, h);
        cal.set(Calendar.MINUTE, m);
        return android.text.format.DateFormat.getTimeFormat(c).format(cal.getTime());
    }

    private static void drain() {
        for (int i = 0; i < 4; i++) {
            ShadowLooper.idleMainLooper();
        }
    }

    private void settings(String name, boolean submenu) throws Exception {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            drain();
            if (submenu) {
                c.get().getSupportFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new MorningAgendaSettingsFragment()).commitNow();
                drain();
            } else {
                final androidx.recyclerview.widget.RecyclerView list =
                    c.get().getWindow().getDecorView().findViewById(androidx.preference.R.id.recycler_view);
                list.scrollBy(0, 1300);
                drain();
            }
            final View root = c.get().getWindow().getDecorView();
            save(draw(root, root.getWidth(), root.getHeight()), name);
        }
    }

    private void widget(String name, boolean empty, int wDp, int hDp) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final float d = context.getResources().getDisplayMetrics().density;
        final int w = (int) (wDp * d), h = (int) (hDp * d);
        final FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(Color.parseColor("#3A4A5C"));
        frame.setPadding((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
        final View widget = LayoutInflater.from(context).inflate(R.layout.appwidget_today, frame, false);
        frame.addView(widget);
        final Calendar today = Calendar.getInstance();
        ((TextView) widget.findViewById(R.id.todayHeader)).setText(context.getString(R.string.today_widget_header,
            android.text.format.DateFormat.format(de(context) ? "EEE, d. MMM" : "EEE, d MMM", today)));
        final ListView list = widget.findViewById(R.id.todayList);
        if (empty) {
            list.setVisibility(View.GONE);
            widget.findViewById(R.id.todayEmpty).setVisibility(View.VISIBLE);
            ((TextView) widget.findViewById(R.id.todayCount)).setText("");
        } else {
            ((TextView) widget.findViewById(R.id.todayCount)).setText(String.valueOf(ROWS.length));
            list.setAdapter(new BaseAdapter() {
                @Override public int getCount() { return ROWS.length; }
                @Override public Object getItem(int i) { return ROWS[i]; }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(int i, View v, ViewGroup parent) {
                    final View row = LayoutInflater.from(context).inflate(R.layout.appwidget_today_row, parent, false);
                    final Object[] r = ROWS[i];
                    ((TextView) row.findViewById(R.id.todayRowTime)).setText(time(context, (int) r[0], (int) r[1]));
                    ((TextView) row.findViewById(R.id.todayRowTitle)).setText((String) r[2]);
                    final int state = (int) r[5];
                    final int[] colors = {0xFF039BE5, 0xFF33B679, 0xFFE67C73, 0xFFF6BF26};
                    final TextView dot = row.findViewById(R.id.todayRowColor);
                    dot.setTextColor(colors[i % colors.length]);
                    dot.setVisibility(View.VISIBLE);
                    ((TextView) row.findViewById(R.id.todayRowDetails)).setText((de(context) ? r[4] : r[3])
                        + (state == 3 ? " · ✓ " + context.getString(R.string.morning_agenda_rang) : ""));
                    row.setAlpha(state == 2 ? 0.45f : 1f);
                    if (state == 2) {
                        final TextView t = row.findViewById(R.id.todayRowTitle);
                        t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                    }
                    return row;
                }
            });
        }
        save(draw(frame, w + (int) (24 * d), h + (int) (24 * d)), name);
    }

    private void notification(String name, boolean empty) throws Exception {
        final Application context = ApplicationProvider.getApplicationContext();
        final java.util.List<TodayAlarms.Item> items = items(context, empty, false);
        final Notification n = MorningAgenda.build(context, items, null);

        final Notification.Builder rb = Notification.Builder.recoverBuilder(context, n);
        final android.widget.RemoteViews rv = empty ? rb.createContentView() : rb.createBigContentView();
        final FrameLayout frame = new FrameLayout(context);
        final float d = context.getResources().getDisplayMetrics().density;
        frame.setBackgroundColor(Color.parseColor("#E8EAF2"));
        frame.setPadding((int) (12 * d), (int) (12 * d), (int) (12 * d), (int) (12 * d));
        final FrameLayout card = new FrameLayout(context);
        final android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(24 * d);
        card.setBackground(bg);
        card.addView(rv.apply(context, card));
        frame.addView(card);
        save(draw(frame, (int) (411 * d), (int) ((empty ? 120 : 230) * d)), name);
    }

    private static java.util.List<TodayAlarms.Item> items(Context context, boolean empty, boolean withRang) {
        final java.util.List<TodayAlarms.Item> items = new java.util.ArrayList<>();
        if (!empty) {
            final boolean de = de(context);
            for (final Object[] r : ROWS) {
                final Calendar cal = Calendar.getInstance();
                cal.set(Calendar.HOUR_OF_DAY, (int) r[0]);
                cal.set(Calendar.MINUTE, (int) r[1]);
                final String[] parts = ((String) (de ? r[4] : r[3])).split(" · ");
                final String location = parts.length > 1 && !parts[1].equals("silent") && !parts[1].equals("stumm")
                    && !parts[1].equals("off") && !parts[1].equals("aus") ? parts[0] : "";
                final String profile = location.isEmpty() ? parts[0] : parts[1];
                final int state = (int) r[5] == 3 && !withRang ? TodayAlarms.STATE_RINGS : (int) r[5];
                final int[] colors = {0xFF039BE5, 0xFF33B679, 0xFFE67C73, 0xFFF6BF26};
                items.add(new TodayAlarms.Item(cal.getTimeInMillis(), (String) r[2], location, profile, state, 1,
                    colors[items.size() % colors.length]));
            }
        }
        return items;
    }

    /** The pop-up window over the home screen. */
    private void popup(String name, boolean empty) throws Exception {
        try (ActivityController<androidx.appcompat.app.AppCompatActivity> controller =
                 Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity.class)) {
            final androidx.appcompat.app.AppCompatActivity activity = controller.get();
            activity.setTheme(R.style.Theme_DeskClock);
            controller.setup();
            final java.util.List<TodayAlarms.Item> list = items(activity, empty, false);
            final androidx.appcompat.app.AlertDialog dialog =
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(activity, R.style.MorningAgendaDialogTheme)
                    .setView(MorningAgendaActivity.createView(
                        new android.view.ContextThemeWrapper(activity, R.style.MorningAgendaDialogTheme), list))
                    .setPositiveButton(R.string.morning_agenda_close, null)
                    .setNeutralButton(R.string.morning_agenda_profiles, null)
                    .create();
            MorningAgendaActivity.roundCorners(activity, dialog);
            dialog.show();
            drain();
            final View root = activity.getWindow().getDecorView();
            final int w = root.getWidth(), h = root.getHeight();
            final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            final Canvas canvas = new Canvas(bmp);
            canvas.drawColor(Color.parseColor("#3A4A5C"));
            canvas.drawColor(0x99000000);
            final View d = dialog.getWindow().getDecorView();
            d.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
            d.layout(0, 0, w, d.getMeasuredHeight());
            canvas.save();
            canvas.translate(0, (h - d.getMeasuredHeight()) / 2f);
            d.draw(canvas);
            canvas.restore();
            save(bmp, name);
            dialog.dismiss();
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
            final View sheet = fragment.getSheet().getDialog().getWindow().getDecorView();
            final Bitmap bmp = draw(root, root.getWidth(), root.getHeight());
            final Canvas canvas = new Canvas(bmp);
            canvas.drawColor(0x99000000);
            final Bitmap top = draw(sheet, root.getWidth(), root.getHeight());
            canvas.drawBitmap(top, 0, 0, null);
            save(bmp, name);
            fragment.getSheet().getDialog().dismiss();
        }
    }

    /** Settings > Morning agenda while it is off until Sunday. */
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

    private static Bitmap draw(View root, int w, int h) {
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        drain();
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        final Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bmp));
        return bmp;
    }

    private static void save(Bitmap bmp, String name) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(new File(dir(), name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        }
    }

    @Test public void mainEn() throws Exception { settings("1-settings-main.png", false); }
    @Test @Config(qualifiers = DE) public void mainDe() throws Exception { settings("1-settings-main-de.png", false); }
    @Test public void subEn() throws Exception { settings("2-morning-agenda.png", true); }
    @Test @Config(qualifiers = DE) public void subDe() throws Exception { settings("2-morning-agenda-de.png", true); }
    @Test public void sheetEn() throws Exception { sheet("7-off-until-sheet.png"); }
    @Test @Config(qualifiers = DE) public void sheetDe() throws Exception { sheet("7-off-until-sheet-de.png"); }
    @Test public void pausedEn() throws Exception { paused("8-morning-agenda-off-until.png"); }
    @Test @Config(qualifiers = DE) public void pausedDe() throws Exception { paused("8-morning-agenda-off-until-de.png"); }
    @Test public void popupEn() throws Exception { popup("9-popup.png", false); }
    @Test @Config(qualifiers = DE) public void popupDe() throws Exception { popup("9-popup-de.png", false); }
    @Test public void popupNoneEn() throws Exception { popup("10-popup-none.png", true); }
    @Test @Config(qualifiers = DE) public void popupNoneDe() throws Exception { popup("10-popup-none-de.png", true); }
    @Test public void notifEn() throws Exception { notification("3-notification.png", false); }
    @Test @Config(qualifiers = DE) public void notifDe() throws Exception { notification("3-notification-de.png", false); }
    @Test public void notifNoneEn() throws Exception { notification("4-notification-none.png", true); }
    @Test @Config(qualifiers = DE) public void notifNoneDe() throws Exception { notification("4-notification-none-de.png", true); }
    @Test public void widgetEn() throws Exception { widget("5-today-widget.png", false, 300, 250); }
    @Test @Config(qualifiers = DE) public void widgetDe() throws Exception { widget("5-today-widget-de.png", false, 300, 250); }
    @Test public void widgetNoneEn() throws Exception { widget("6-today-widget-none.png", true, 300, 140); }
    @Test @Config(qualifiers = DE) public void widgetNoneDe() throws Exception { widget("6-today-widget-none-de.png", true, 300, 140); }
}
