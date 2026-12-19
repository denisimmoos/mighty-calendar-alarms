# Statistics on empty widgets (#113): debug APK `MCA-debug-widget-stats-*.apk`

Installs over the existing debug app and keeps its data. Test the **MCA Debug** app and its widgets ("MCA debug" in the widget list), not the normal app. The numbers come from the debug app's own Alarm log, so let a few test alarms ring in it first (long press a profile > Test), snooze one and dismiss one.

1. **#113** Add the "Next alarm" and "Today's alarms" widgets of MCA Debug. Switch off the profiles that have alarms (or use a day without any). The Next alarm widget shows "N alarms in 7 days", "N snoozes · N missed" and "No upcoming alarm · checked …". The Today widget shows "No calendar alarms today", three numbers (Rang, Snoozed, Missed, "Last 7 days") and lines below.
2. **#113** Tap the sun icon of the Today widget (Upcoming screen): no numbers, but your next alarm after today (if any), totals since the start, days without a missed alarm and the last calendar check.
3. **#113** Resize both widgets from the smallest to the largest size: the text grows and shrinks; smaller Today widgets show fewer lines. No text is cut off at any size, also not the date in the header.
4. **#113** On a day with an alarm that already rang, the Upcoming screen shows "Today so far" with today's numbers instead.
5. **#113** Tap the sync button in the Calendar tab: "checked …" / "Calendar checked …" on the widgets shows the new time.
6. **#113** Settings › Widgets: "Statistics when empty" sits between "Next alarm" and "Vertical clock", on. Switch it off: both widgets show only their old message again. Long press it: the "Turn widget statistics off until…" sheet opens; pick "1 hour": the switch shows "Off until …", and the statistics come back by themselves after that time. Back up and restore: the switch and its end time come back.
