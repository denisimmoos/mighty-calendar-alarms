// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceViewHolder;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.mighty.calendar.CalendarAlarmWorker;
import com.best.deskclock.mighty.calendar.DeletedProfiles;
import com.best.deskclock.mighty.calendar.DeletedProfilesKeepPreference;
import com.best.deskclock.mighty.calendar.ProfileActionBubbles;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/**
 * Settings > Deleted profiles (Denis 2026-11-30): profiles deleted in the Calendar tab wait here.
 * A tap shows its settings, read-only, with Restore below them. A long press shows Delete on the
 * left and Restore on the right, in the bubbles of the Calendar tab's long press. "Clean up profiles" floats at the bottom of the screen like a
 * profile's History bubble and deletes all of them permanently. How many are kept is set at the top.
 */
public class DeletedProfilesFragment extends ScreenFragment {

    private static final String KEY_LIST = "key_deleted_profiles_list";

    /** Space between the bubble and the navigation bar, as for the History bubble. */
    private static final int BUBBLE_MARGIN_DP = 24;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mReload = this::reload;
    private final ContentObserver mObserver = new ContentObserver(mHandler) {
        @Override
        public void onChange(boolean selfChange) {
            mHandler.removeCallbacks(mReload);
            mHandler.postDelayed(mReload, 300);
        }
    };

    private MaterialButton mCleanup;
    private PopupWindow mBubbles;
    private List<CalendarProfile> mDeleted = java.util.Collections.emptyList();

    @Override
    protected String getFragmentTitle() {
        return getString(R.string.deleted_profiles_title);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings_deleted_profiles);
        final DeletedProfilesKeepPreference keep = findPreference(DeletedProfiles.KEY_KEEP);
        if (keep != null) {
            keep.setOnChanged(() -> confirmKeep(keep));
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        addCleanupBubble();
    }

    @Override
    public void onStart() {
        super.onStart();
        requireContext().getContentResolver().registerContentObserver(
            CalendarProfile.CONTENT_URI, true, mObserver);
    }

    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    @Override
    public void onStop() {
        requireContext().getContentResolver().unregisterContentObserver(mObserver);
        mHandler.removeCallbacks(mReload);
        dismissBubbles();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        if (mCleanup != null && mCleanup.getParent() instanceof ViewGroup parent) {
            parent.removeView(mCleanup);
        }
        mCleanup = null;
        super.onDestroyView();
    }

    /** The bubble belongs to the screen, not to the list, so it stays put while the list scrolls. */
    private void addCleanupBubble() {
        final Context context = requireContext();
        mCleanup = (MaterialButton) LayoutInflater.from(context)
            .inflate(R.layout.settings_cleanup_bubble, mActivityBinding.coordinatorLayout, false);
        final CoordinatorLayout.LayoutParams params = new CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, mCleanup.getLayoutParams().height);
        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = dp(BUBBLE_MARGIN_DP);
        mActivityBinding.coordinatorLayout.addView(mCleanup, params);
        mCleanup.setVisibility(View.GONE);
        mCleanup.setOnClickListener(v -> confirmCleanup());
        // Clear of Android's navigation bar (buttons or gesture line), which the app draws behind.
        ViewCompat.setOnApplyWindowInsetsListener(mCleanup, (v, insets) -> {
            applyNavigationBarInset(insets);
            return insets;
        });
        mCleanup.post(() -> {
            final WindowInsetsCompat insets = mCleanup == null ? null : ViewCompat.getRootWindowInsets(mCleanup);
            if (insets != null) {
                applyNavigationBarInset(insets);
            }
        });
    }

    private void applyNavigationBarInset(WindowInsetsCompat insets) {
        if (mCleanup == null) {
            return;
        }
        final int bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()
            | WindowInsetsCompat.Type.mandatorySystemGestures()).bottom;
        final ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) mCleanup.getLayoutParams();
        final int margin = dp(BUBBLE_MARGIN_DP) + bottom;
        if (params.bottomMargin != margin) {
            params.bottomMargin = margin;
            mCleanup.setLayoutParams(params);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void reload() {
        final Context appContext = requireContext().getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<CalendarProfile> deleted = CalendarProfile.getDeletedProfiles(appContext.getContentResolver());
            AppExecutors.getMainThread().post(() -> show(deleted));
        });
    }

    private void show(List<CalendarProfile> deleted) {
        if (!isAdded()) {
            return;
        }
        mDeleted = deleted;
        final PreferenceCategory category = findPreference(KEY_LIST);
        if (category == null) {
            return;
        }
        final Context context = requireContext();
        category.removeAll();
        if (mCleanup != null) {
            mCleanup.setVisibility(deleted.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (deleted.isEmpty()) {
            final Preference empty = newRow(context, null, null);
            empty.setTitle(R.string.deleted_profiles_empty_title);
            empty.setSummary(R.string.deleted_profiles_empty);
            empty.setSelectable(false);
            category.addPreference(empty);
            return;
        }
        for (CalendarProfile profile : deleted) {
            final Preference row = newRow(context, anchor -> showBubbles(anchor, profile),
                () -> startActivity(com.best.deskclock.mighty.calendar.CalendarProfileEditActivity
                    .createDeletedIntent(context, profile.id)));
            row.setTitle(profile.name);
            row.setSummary(describe(context, profile));
            category.addPreference(row);
        }
        // Room below the last profile, so the Clean up bubble never covers it.
        final Preference space = new Preference(context);
        space.setLayoutResource(R.layout.settings_bubble_space);
        space.setSelectable(false);
        space.setPersistent(false);
        category.addPreference(space);
    }

    @VisibleForTesting
    static String describe(Context context, CalendarProfile profile) {
        final String calendar = profile.calendarName == null || profile.calendarName.isEmpty()
            ? "–" : profile.calendarName;
        final String filter = profile.titleRegex == null || profile.titleRegex.isEmpty()
            ? "–" : profile.titleRegex;
        final String when = android.text.format.DateUtils.formatDateTime(context, profile.deletedAt,
            android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_SHOW_YEAR
                | android.text.format.DateUtils.FORMAT_ABBREV_MONTH | android.text.format.DateUtils.FORMAT_SHOW_TIME);
        return context.getString(R.string.deleted_profiles_row, calendar, filter, when);
    }

    /** Delete on the left, Restore on the right, below the pressed profile. */
    @VisibleForTesting
    void showBubbles(View anchor, CalendarProfile profile) {
        dismissBubbles();
        anchor.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        mBubbles = ProfileActionBubbles.show(anchor,
            R.string.deleted_profiles_delete, R.drawable.ic_delete, () -> confirmDelete(profile),
            R.string.deleted_profiles_restore, R.drawable.ic_restore_from_trash, () -> restore(profile));
    }

    @Nullable
    @VisibleForTesting
    public PopupWindow getBubbles() {
        return mBubbles;
    }

    private void dismissBubbles() {
        if (mBubbles != null) {
            mBubbles.dismiss();
            mBubbles = null;
        }
    }

    private void restore(CalendarProfile profile) {
        final Context appContext = requireContext().getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            CalendarAlarmSync.restoreDeleted(appContext, profile.id);
            CalendarAlarmWorker.ensureScheduled(appContext);
            AppExecutors.getMainThread().post(() ->
                CustomToast.show(appContext, appContext.getString(R.string.deleted_profiles_restored)));
        });
    }

    private void confirmDelete(CalendarProfile profile) {
        final Context appContext = requireContext().getApplicationContext();
        new MaterialAlertDialogBuilder(requireContext())
            .setMessage(getString(R.string.deleted_profiles_delete_confirm, profile.name))
            .setPositiveButton(R.string.deleted_profiles_delete_permanently, (dialog, which) ->
                CalendarAlarmSync.EXECUTOR.execute(() -> {
                    CalendarAlarmSync.deletePermanently(appContext, profile.id);
                    AppExecutors.getMainThread().post(() ->
                        CustomToast.show(appContext, appContext.getString(R.string.deleted_profiles_deleted)));
                }))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    @VisibleForTesting
    void confirmCleanup() {
        final int count = mDeleted.size();
        if (count == 0) {
            return;
        }
        final Context appContext = requireContext().getApplicationContext();
        new MaterialAlertDialogBuilder(requireContext())
            .setMessage(getResources().getQuantityString(R.plurals.deleted_profiles_cleanup_confirm, count, count))
            .setPositiveButton(R.string.deleted_profiles_delete_permanently, (dialog, which) ->
                CalendarAlarmSync.EXECUTOR.execute(() -> {
                    CalendarAlarmSync.deleteAllPermanently(appContext);
                    AppExecutors.getMainThread().post(() ->
                        CustomToast.show(appContext, appContext.getString(R.string.deleted_profiles_cleaned_up)));
                }))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * A smaller number than there are deleted profiles deletes the oldest permanently, so that
     * is asked first; Cancel puts the number back.
     */
    private void confirmKeep(DeletedProfilesKeepPreference keep) {
        final int count = mDeleted.size();
        final int limit = DeletedProfiles.getKeep(requireContext());
        final Context appContext = requireContext().getApplicationContext();
        if (count <= limit) {
            return;
        }
        final int over = count - limit;
        new MaterialAlertDialogBuilder(requireContext())
            .setMessage(getResources().getQuantityString(R.plurals.deleted_profiles_keep_confirm, over, over))
            .setPositiveButton(R.string.deleted_profiles_delete_permanently, (dialog, which) ->
                CalendarAlarmSync.EXECUTOR.execute(() -> DeletedProfiles.trim(appContext)))
            .setNegativeButton(android.R.string.cancel, (dialog, which) -> {
                DeletedProfiles.setKeep(appContext, count);
                keep.refresh();
            })
            .setOnCancelListener(dialog -> {
                DeletedProfiles.setKeep(appContext, count);
                keep.refresh();
            })
            .show();
    }

    /** A settings row; {@code onLongPress} gets the card to show the bubbles at, {@code onTap} shows its settings. */
    private static Preference newRow(Context context, @Nullable java.util.function.Consumer<View> onPress,
                                     @Nullable Runnable onTap) {
        final Preference row = new Preference(context) {
            @Override
            public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
                super.onBindViewHolder(holder);
                if (onPress == null) {
                    holder.itemView.setOnLongClickListener(null);
                    holder.itemView.setLongClickable(false);
                    return;
                }
                final View card = holder.itemView.findViewById(R.id.pref_card_view);
                final View anchor = card == null ? holder.itemView : card;
                holder.itemView.setOnLongClickListener(v -> {
                    onPress.accept(anchor);
                    return true;
                });
                if (onTap != null) {
                    holder.itemView.setOnClickListener(v -> onTap.run());
                }
            }
        };
        row.setLayoutResource(R.layout.settings_preference_layout);
        row.setIconSpaceReserved(false);
        row.setSingleLineTitle(false);
        row.setPersistent(false);
        return row;
    }
}
