# Tasker in depth

[← Back to the README](../../README.md#tasker)

A profile can start one of your [Tasker](https://tasker.joaoapps.com) tasks when its alarm rings. Tasker is optional. Without it, the Tasker section is grayed out.

## Set it up

1. In Tasker, turn on **Preferences > Misc > Allow External Access**.
2. In the profile, switch on **Run a Tasker task**. Pick the task.
3. Long press the profile. Tap **Test profile**.

The task starts only when the alarm really rings. The alarm log says why a task did not start.

## Example tasks

- [MCA Tasker Test](../../tools/tasker/MCA_Tasker_Test.md) shows every value in a pop-up. Start with this one.
- [MCA Daily Quote](../../tools/tasker/MCA_Daily_Quote.md) shows an English quote.
- [MCA Spruch des Tages](../../tools/tasker/MCA_Spruch_des_Tages.md) shows a German quote.

## Ideas

- Turn on Do Not Disturb when a meeting starts.
- Open navigation to `%mca_location` before an event.
- Start a playlist with the morning alarm.

## Variables

The task gets these local variables. All are text. Unknown values are empty.

| Variable | Value |
|---|---|
| `%mca_trigger` | `before_start`, `start`, `before_end`, `end`, `snooze`, `snooze_ring` or `test` |
| `%mca_alarm` | `before_start`, `start`, `before_end` or `end` |
| `%mca_title` | Event title |
| `%mca_location` | Place or meeting room |
| `%mca_description` | Event description |
| `%mca_start`, `%mca_end` | Seconds since 1970, like `%TIMES` |
| `%mca_start_text`, `%mca_end_text` | Local time, for example `08:00` |
| `%mca_all_day` | `true` or `false` |
| `%mca_calendar` | Calendar name |
| `%mca_profile` | Profile name |
| `%mca_snooze_count` | Snoozes so far |
| `%mca_snooze_minutes` | Snooze length, only for `snooze` |
| `%mca_test` | `true` for a profile test |
