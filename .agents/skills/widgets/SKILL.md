---
name: widgets
description: >
  Home-screen widgets of Mighty Calendar Alarms (Today, Next alarm, Quiet
  time, digital, analog, vertical): RemoteViews rules, row layouts the launcher reuses,
  RemoteCollectionItems, every event that must refresh a widget, buttons on a
  widget, tap areas and fill-in intents. Read it before changing a widget.
---
# Widgets
Code: `app/src/main/java/com/best/deskclock/widgets/`, layouts `res/layout/appwidget_*.xml`, provider info `res/xml/appwidget_*.xml`. The Today widget reads its rows from `mighty/calendar/TodayAlarms.forWidget`. The Quiet time widget (`QuietTimeAppWidgetProvider`) shows the state of `mighty/mute/GlobalMuteController`.
## RemoteViews
- Only the views and setters RemoteViews supports: no custom views, no `setPaintFlags` (strike through with a `StrikethroughSpan` in the text), no padding or size in code. Sizes, paddings and colors that differ go into separate layouts.
- The launcher reuses row views. A color or style set in code stays on the row of the next alarm, so each look has its own layout (`appwidget_today_row` / `appwidget_today_row_off`), and `setViewTypeCount` covers all of them (1.3.7-beta bug). Keep the layouts in step.
- Rows: `RemoteViewsCompat.setRemoteAdapter` with `RemoteCollectionItems`, all rows at once with every update (#54). Only the city list of the digital widget still uses a `RemoteViewsService` (`AppWidgetCityService`); add no new one.
- Build the views off the main thread (`AppExecutors.getDiskIO()`, `goAsync()` in `onUpdate`); it reads the database and the calendar.
## Refresh
A widget only changes when something calls `TodayAppWidgetProvider.refresh` / `WidgetUtils.updateAllDigitalWidgets`. Check the new state shows after each of: ring, snooze, dismiss, missed (all via `AlarmStateManager.updateNextAlarm`), a calendar check (`CalendarAlarmSync`), a setting change, midnight (`MorningAgenda.schedule`, `ACTION_NEW_DAY`), time or time zone change, app update. Something that only changes with the clock (an alarm's time passing without ringing) waits for the next of these.
## Buttons and taps
- The provider is exported (the launcher must reach it), so any app can send it any action. A button on the widget goes to its own receiver with `android:exported="false"` (`TodayWidgetModeReceiver`, `QuietTimeWidgetReceiver`).
- Tap areas at least 40dp, better 48dp: a 20dp icon gets padding and negative margins so the look stays (`todayModeToggle`). Every tappable icon has a content description, also in XML (lint).
- Row taps: one mutable `setPendingIntentTemplate` per list, each row a fill-in (`TodayAlarmTaps`). Plan the tap for rows whose target is gone (a past alarm whose event left the calendar opens the History).
- A widget-wide mode (whole day / upcoming) is a setting: in the backup, the same for all instances of the widget.
## Testing
- Robolectric: `build(...)` returns RemoteViews; `apply(context, parent)` and `reapply` give real views to check text, color and visibility (`TodayWidgetRowTest`, `TodayWidgetModeTest`).
- The phone test uses the debug app's widget ("MCA debug" in the widget list), not the normal app's; it has its own data.
