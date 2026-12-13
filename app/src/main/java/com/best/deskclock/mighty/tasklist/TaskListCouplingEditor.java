// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.TaskListEditActivityBinding;
import com.best.deskclock.databinding.TaskListMatchRowBinding;
import com.best.deskclock.mighty.calendar.CalendarAlarmInfo;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmTaskList;
import com.best.deskclock.mighty.calendar.CalendarPauseSheet;
import com.best.deskclock.mighty.calendar.CalendarProfilePause;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;

import java.util.List;
import java.util.function.Supplier;

/**
 * The "Regex coupling" section of the list editor: switch (long press: Off until), title regex,
 * "When" chips and the upcoming alarms the regex finds, updated while typing. At most
 * {@link #VISIBLE_MATCHES} rows show; with more, the box scrolls and says so.
 */
final class TaskListCouplingEditor {

    /** Rows shown at once; more scroll. */
    static final int VISIBLE_MATCHES = 5;
    /** Wait after a change before the matches are looked up again. */
    private static final long REFRESH_DELAY_MILLIS = 300;

    private static final String STATE_ON = "state_coupling_on";
    private static final String STATE_REGEX = "state_coupling_regex";
    private static final String STATE_WHEN = "state_coupling_when";
    private static final String STATE_OFF_UNTIL = "state_coupling_off_until";

    private final AppCompatActivity mActivity;
    private final TaskListEditActivityBinding mBinding;
    /** The list as it is in the editor, without its coupling. */
    private final Supplier<TaskLists.TaskList> mEdited;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mRefresh = this::refreshNow;
    private long mOffUntil;
    private CalendarPauseSheet mSheet;
    /** Counts the lookups: only the newest one shows. */
    private int mGeneration;

    TaskListCouplingEditor(AppCompatActivity activity, TaskListEditActivityBinding binding,
                           Supplier<TaskLists.TaskList> edited) {
        mActivity = activity;
        mBinding = binding;
        mEdited = edited;
        mBinding.taskListCouplingSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) {
                mOffUntil = 0;
            }
            update();
        });
        // A long press switches it off until a set time, like every switch of the app.
        mBinding.taskListCouplingSwitch.setOnLongClickListener(v -> {
            mSheet = CalendarPauseSheet.showRegexCoupling(mActivity, mActivity.getSupportFragmentManager(),
                mOffUntil, end -> {
                    mBinding.taskListCouplingSwitch.setChecked(false);
                    mOffUntil = end;
                    update();
                });
            return true;
        });
        mBinding.taskListCouplingRegex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                update();
            }
        });
        for (Chip chip : chips()) {
            chip.setOnCheckedChangeListener((button, checked) -> scheduleRefresh());
        }
    }

    /** Shows a stored coupling. */
    void bind(TaskLists.Coupling coupling, long now) {
        mOffUntil = coupling.enabled() || coupling.offUntil() <= now ? 0 : coupling.offUntil();
        mBinding.taskListCouplingRegex.setText(coupling.regex());
        setWhen(coupling.when());
        mBinding.taskListCouplingSwitch.setChecked(coupling.isOn(now));
        update();
    }

    void saveState(Bundle out) {
        out.putBoolean(STATE_ON, mBinding.taskListCouplingSwitch.isChecked());
        out.putString(STATE_REGEX, regexText());
        out.putInt(STATE_WHEN, whenFromChips());
        out.putLong(STATE_OFF_UNTIL, mOffUntil);
    }

    void restoreState(Bundle in) {
        bind(new TaskLists.Coupling(in.getBoolean(STATE_ON), in.getString(STATE_REGEX),
            in.getInt(STATE_WHEN, CalendarTasker.WHEN_START), in.getLong(STATE_OFF_UNTIL)), System.currentTimeMillis());
    }

    /** @return the coupling as it is in the editor */
    @NonNull
    TaskLists.Coupling coupling() {
        final boolean on = mBinding.taskListCouplingSwitch.isChecked();
        return new TaskLists.Coupling(on, regexText(), whenFromChips(), on ? 0 : mOffUntil);
    }

    /** @return the text of what keeps the list from being saved, or 0 */
    @StringRes
    int error() {
        if (!mBinding.taskListCouplingSwitch.isChecked()) {
            return 0;
        }
        if (coupling().pattern() == null) {
            return R.string.task_list_error_invalid_regex;
        }
        return whenFromChips() == 0 ? R.string.task_list_error_no_when : 0;
    }

    void onDestroy() {
        mHandler.removeCallbacks(mRefresh);
        mGeneration++;
        if (mSheet != null && mSheet.getDialog() != null) {
            mSheet.getDialog().dismiss();
        }
        mSheet = null;
    }

    private void update() {
        final boolean on = mBinding.taskListCouplingSwitch.isChecked();
        mBinding.taskListCouplingFields.setVisibility(on ? VISIBLE : GONE);
        final boolean paused = !on && mOffUntil > System.currentTimeMillis();
        mBinding.taskListCouplingOffUntil.setVisibility(paused ? VISIBLE : GONE);
        if (paused) {
            mBinding.taskListCouplingOffUntil.setText(mActivity.getString(R.string.calendar_pause_off_until,
                CalendarProfilePause.formatEnd(mActivity, mOffUntil)));
        }
        final boolean valid = !on
            || new TaskLists.Coupling(true, regexText(), CalendarTasker.WHEN_START, 0).pattern() != null;
        mBinding.taskListCouplingRegexLayout.setError(valid ? null
            : mActivity.getString(R.string.task_list_coupling_invalid));
        scheduleRefresh();
    }

    private void scheduleRefresh() {
        mHandler.removeCallbacks(mRefresh);
        if (mBinding.taskListCouplingSwitch.isChecked()) {
            mHandler.postDelayed(mRefresh, REFRESH_DELAY_MILLIS);
        }
    }

    /** Looks up the matches in the background and shows the newest answer. */
    private void refreshNow() {
        final int generation = ++mGeneration;
        final TaskLists.TaskList base = mEdited.get();
        final TaskLists.TaskList edited = new TaskLists.TaskList(base.id(), base.name(), base.tasks(), base.files(),
            base.contacts(), new TaskLists.Coupling(true, regexText(), whenFromChips(), 0));
        if (edited.coupling().pattern() == null) {
            showMatches(edited, List.of(), System.currentTimeMillis());
            return;
        }
        final Context appContext = mActivity.getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final long now = System.currentTimeMillis();
            final List<TaskListCoupling.Match> matches = TaskListCoupling.matches(
                TaskListCoupling.loadUpcoming(appContext.getContentResolver(), now), edited,
                TaskLists.getAll(appContext), now);
            AppExecutors.getMainThread().post(() -> {
                if (generation == mGeneration && !mActivity.isFinishing() && !mActivity.isDestroyed()) {
                    showMatches(edited, matches, now);
                }
            });
        });
    }

    private void showMatches(TaskLists.TaskList edited, List<TaskListCoupling.Match> matches, long now) {
        final ViewGroup rows = mBinding.taskListCouplingMatches;
        rows.removeAllViews();
        int popping = 0;
        final LayoutInflater inflater = LayoutInflater.from(mActivity);
        final int colorOk = MaterialColors.getColor(rows, androidx.appcompat.R.attr.colorPrimary);
        final int colorNo = MaterialColors.getColor(rows, androidx.appcompat.R.attr.colorError);
        for (TaskListCoupling.Match match : matches) {
            final boolean pops = match.pops(edited.id());
            popping += pops ? 1 : 0;
            final TaskListMatchRowBinding row = TaskListMatchRowBinding.inflate(inflater, rows, false);
            row.matchTitle.setText(match.event().title);
            final String profile = CalendarAlarmLog.displayName(match.profile());
            final String time = CalendarAlarmInfo.eventTime(mActivity, match.event(), now);
            row.matchWhen.setText(profile == null || profile.isEmpty()
                ? time : mActivity.getString(R.string.task_list_subtitle, time, profile));
            row.matchStatus.setText(pops
                ? mActivity.getString(R.string.task_list_coupling_pops,
                    CalendarAlarmTaskList.whenText(mActivity, edited.coupling().when()))
                : reason(match.choice()));
            row.matchStatus.setTextColor(pops ? colorOk : colorNo);
            row.getRoot().setAlpha(pops ? 1f : 0.6f);
            rows.addView(row.getRoot());
        }
        mBinding.taskListCouplingMatchesTitle.setText(matches.isEmpty()
            ? mActivity.getString(R.string.task_list_coupling_no_matches)
            : mActivity.getString(R.string.task_list_coupling_matches, popping, matches.size()));
        final boolean more = matches.size() > VISIBLE_MATCHES;
        mBinding.taskListCouplingMore.setVisibility(more ? VISIBLE : GONE);
        if (more) {
            mBinding.taskListCouplingMore.setText(mActivity.getString(R.string.task_list_coupling_more,
                matches.size(), VISIBLE_MATCHES));
        }
        // Five rows high once they are measured; the rest scroll inside the box.
        final ViewGroup.LayoutParams params = mBinding.taskListCouplingMatchesScroll.getLayoutParams();
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        mBinding.taskListCouplingMatchesScroll.setLayoutParams(params);
        if (more) {
            rows.post(() -> {
                if (rows.getChildCount() <= VISIBLE_MATCHES) {
                    return;
                }
                params.height = rows.getChildAt(VISIBLE_MATCHES).getTop();
                mBinding.taskListCouplingMatchesScroll.setLayoutParams(params);
            });
        }
    }

    /** @return why the edited list doesn't pop up at a match */
    private String reason(TaskListCoupling.Choice choice) {
        final TaskLists.TaskList list = choice.list();
        return switch (choice.source()) {
            case OWN_NONE -> mActivity.getString(R.string.task_list_coupling_overruled_none);
            case OWN -> mActivity.getString(R.string.task_list_coupling_overruled_own, list.name());
            case PROFILE -> mActivity.getString(R.string.task_list_coupling_overruled_profile, list.name());
            default -> mActivity.getString(R.string.task_list_coupling_overruled_higher,
                list == null ? "" : list.name());
        };
    }

    private String regexText() {
        return mBinding.taskListCouplingRegex.getText() == null ? "" : mBinding.taskListCouplingRegex.getText().toString();
    }

    private Chip[] chips() {
        return new Chip[]{mBinding.taskListCouplingWhenBeforeStart, mBinding.taskListCouplingWhenStart,
            mBinding.taskListCouplingWhenBeforeEnd, mBinding.taskListCouplingWhenEnd};
    }

    private static final int[] BITS = {CalendarTasker.WHEN_BEFORE_START, CalendarTasker.WHEN_START,
        CalendarTasker.WHEN_BEFORE_END, CalendarTasker.WHEN_END};

    private void setWhen(int when) {
        final Chip[] chips = chips();
        for (int i = 0; i < chips.length; i++) {
            chips[i].setChecked((when & BITS[i]) != 0);
        }
    }

    private int whenFromChips() {
        final Chip[] chips = chips();
        int when = 0;
        for (int i = 0; i < chips.length; i++) {
            if (chips[i].isChecked()) {
                when |= BITS[i];
            }
        }
        return when;
    }
}
