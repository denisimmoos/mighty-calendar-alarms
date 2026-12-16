# Test plan: switching the app off stops ringing alarms (#109)

APK: `MCA-debug-109-off-stops-ringing-*.apk`. Installs over the existing debug app and keeps its data. Test in the debug app ("MCA Debug" icon, widgets under "MCA debug"), not the normal app.

Prepare: a calendar event "Alarm: Test" that starts in 2 min, with a profile that rings for it, and a second one 5 min later.

1. **#109** The alarm rings. Open the app, turn the **All** switch at the top off. The alarm stops at once and its screen closes.
2. **#109** Turn **All** on again. Snooze the second alarm when it rings. Turn **All** off: the snooze is gone, nothing rings again later.
3. **#109** Let an alarm ring again (new event). Turn it off with the **Off** button of the Quiet time widget, or with a long press on **All** and "Off until" 1 hour. The alarm stops at once.
4. **#109** Open the alarm log (History): the stopped alarms say "Dismissed: app switched off".
5. **#109** Start a 1 min timer, turn **All** off: the timer still rings when it runs out. Turn **All** on again afterwards.
6. **#109** Let an alarm of one profile ring. Switch only that profile off on its card (or long press, "Off until" 1 hour). The alarm stops at once; the History says "Dismissed: profile switched off". An alarm of another profile that rings at the same time keeps ringing. Switch the profile on again.
