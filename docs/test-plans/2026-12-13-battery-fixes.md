# Battery fixes #86 to #91 (MCA-debug-battery-*.apk)

Test with the debug app ("MCA Debug" icon, widgets under "MCA debug"). It installs over the previous debug build and keeps its data. The fixes change no screens: these steps check that everything still updates and rings as before.

1. **#86 #87** Put the Next alarm widget and the Today widget of MCA debug on the home screen. In your calendar add "Alarm: Battery test" starting in 10 minutes (a profile of the debug app must match it). In the Calendar tab tap the sync button. Within a few seconds both widgets and the profile's upcoming list show the alarm.
2. **#88** Android settings > Apps > MCA Debug > Force stop. Open the app again once. The alarm of step 1 still rings at its time.
3. **#89** Profile with "Only ring near a chosen Wi-Fi" and an event in the next hours: turn Wi-Fi off, then on again near that network. The Next alarm widget switches between that alarm and the next one within a few seconds (as in 1.5.8-beta).
4. **#90** A profile with a place (room) filter or a description filter, e.g. description "Teams": its upcoming list still shows the same events as before.
5. **#91** Without a Today widget: the morning agenda still comes at its time tomorrow. With a Today widget: after midnight it shows the new day.
6. **#86** When the alarm of step 1 rings, dismiss it: the widgets show the next alarm a few seconds later.
