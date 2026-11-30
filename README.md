<!--suppress CheckImageSize -->
# <img width="28" height="28" alt="App icon" src="fastlane/metadata/android/en-US/images/icon.png" /> Mighty Calendar Alarms

**Mighty Calendar Alarms** turns events in your calendar into real, fullscreen alarms. It works with
every calendar that is synced to your phone: Google, Outlook / Microsoft 365, Exchange, CalDAV
(for example Nextcloud via DAVx⁵), subscribed ICS links (via ICSx⁵) and calendars stored only on the phone.
You decide which events ring with profiles: each profile watches one calendar and rings for
every event whose title matches its pattern, for example every event that starts with ⏰.
Clock, Timer and Stopwatch are included. The app has no internet permission.

It is a fork of [mighty-alarm-clock](https://github.com/RapidAppCoder/mighty-alarm-clock) (AlarmClock Deluxe by HutterSoft), which itself is a fork of [Clock](https://github.com/BlackyHawky/Clock) by BlackyHawky, based on AOSP Clock.

> [!NOTE]
> **About this project:** this app is entirely vibe coded: it was written with AI. I made it mainly for my own use and have little time for new features or bug fixes. New versions come at my own pace. Anyone who wants to take it further is welcome to fork it.

## Contents

* [📅 Calendar alarms](#-calendar-alarms)
  * [Quick start](#quick-start) · [See it in action](#see-it-in-action) · [Calendar tab](#calendar-tab) · [Upcoming alarms of a profile](#upcoming-alarms-of-a-profile)
  * [Turn a profile off until a set time](#turn-a-profile-off-until-a-set-time) · [Alarm series from words](#alarm-series-from-words) · [What a profile can do](#what-a-profile-can-do) · [All profile options](#all-profile-options)
  * [The title filter](#the-title-filter-regular-expressions) · [Location and description filters](#location-and-description-filters) · [When several profiles match the same event](#when-several-profiles-match-the-same-event)
* [📆 Calendars](#-calendars): [Which calendars work](#which-calendars-work) · [Using Outlook / Microsoft 365 calendars](#using-outlook--microsoft-365-calendars)
* [🤫 Hidden functions](#-hidden-functions)
* [🌍 Clock](#-clock) · [⌛ Timer and stopwatch](#-timer-and-stopwatch) · [🔧 Settings and more](#-settings-and-more)
* [🔒 Privacy and permissions](#-privacy-and-permissions) · [📥 Install](#-install) · [🐞 Common issues](#-common-issues)
* [📜 License](#-license) · [🏅 Credits](#-credits)

## 📅 Calendar alarms

### Quick start
1. Open the **Calendar** tab and tap **+** to create a profile (or long-press the app icon and pick **Create new profile**).
2. Pick a calendar and enter a title filter, for example `⏰` or `^Alarm:` (see [the title filter](#the-title-filter-regular-expressions) for more).
3. Every matching event in the next 7 to 30 days gets an alarm. The app checks your calendar every 15 minutes and after every change.
4. Tap a profile to see its upcoming alarms and switch single alarms off.

When an alarm rings you get a big **Dismiss** button and three snooze buttons (by default 5, 10 and 20 minutes), on the alarm screen and in the notification.

### See it in action
<img src="docs/screenshots/demo.gif" width="320" alt="Demo: four calendar events, two profiles, the Calendar tab and two alarms ringing" />

What the video shows (about 70 seconds, demo data only):
1. **Four calendar events** with two kinds of titles: "Alarm: Take medication" (today 11:30), "Meeting: Team call" (today 11:34), "Alarm: Leave for the train" and "Meeting: Dentist" (both tomorrow). They can be made in any calendar app.
2. **Two profiles.** Tap **+**, name the profile "Alarms", pick the calendar and enter the title filter `^Alarm:`. The video scrolls past the sound, volume, vibration, max ring time and snooze options and saves. A second profile "Meetings" uses the same calendar with `^Meeting:`. Each profile now finds its two events.
3. **The Calendar tab, one function at a time:**
   - Each profile card shows the name, how many alarms are coming in the next 7 days, the next alarm, the calendar and the title filter.
   - The switch turns a profile on or off; the gear opens it for editing.
   - The handle on the left changes the order. When two profiles match the same event, the upper one rings.
   - The sync button checks the calendar at once; the line below shows when it last checked.
   - The gear at the top opens Settings (alarm log, alarms, backup, calendars and more).
   - A long press on a profile offers **Clone profile** and **Test profile**.
   - Tapping a profile lists its upcoming alarms; each one can be switched off on its own.
4. **The alarms ring.** At 11:30 "Alarm: Take medication" rings fullscreen with the Alarms profile and is dismissed. At 11:34 "Meeting: Team call" rings with the Meetings profile, is snoozed with **+5**, and rings again at 11:39.
5. **History.** The profile's history lists what each alarm did: rang, snoozed for 5 minutes, dismissed after 22 seconds.

### Calendar tab
All your profiles at a glance. Each card shows the profile name, how many alarms it has in the next days, the next alarm, and which calendar and title filter it uses. The switch turns a profile on or off (a long press on it turns it off [until a set time](#turn-a-profile-off-until-a-set-time)), the gear opens its settings, and **+** creates a new profile.

<img src="docs/screenshots/calendar-tab.jpg" width="300" alt="Calendar tab" />

### Upcoming alarms of a profile
Tapping a profile lists every event that will ring, with time, title, date and, if the event has one, its place (📍, for example the meeting room). The place is the event's location; if that is empty, the rooms booked for the meeting are shown (Outlook and Exchange list them as room attendees). Each alarm can be switched off on its own, for example to skip one day.
The floating **History** button at the bottom of the profile screen opens what happened to the profile's alarms: rang (or rang late), snoozed and for how long, dismissed, not answered, missed, or skipped and why (Wi-Fi condition not met, alarm or profile switched off), and when the profile was turned off until a set time and came back on. Alarms that did not ring or were not answered are shown in red.

<img src="docs/screenshots/silent-profile-alarms.jpg" width="300" alt="Upcoming alarms of a profile" />

### Turn a profile off until a set time
On holiday, ill, or working from home for a while? **Long press a profile's switch** and choose when it should come back on:

* **Until Sunday:** off for the rest of this week, Sunday included. Back on Monday at 00:00.
* **Work weeks 1 to 5:** off Monday to Friday, back on Saturday at 00:00, so weekend alarms still ring. Tap several to add them up (1 + 2 = 3 work weeks, at most 5). On a Saturday or Sunday the first work week is the coming one.
* **Date** and **Time:** any other moment.

The picker opens with **Until Sunday** chosen, shows when the profile is back on and how many of its alarms won't ring meanwhile, and **Turn off** always works, also when no alarm falls into that time (events may still be added). The card then says **Off until …** and shows the next alarm after the pause; the alarms inside the pause are grayed out in the profile's upcoming alarms.

At that time the profile switches itself back on, also after a restart of the phone. Switching it on earlier, in any way, clears the date. A short tap on the switch still turns a profile off with no end. The pause is part of backups, and the alarm log notes when a profile was turned off until when and when it came back on. Only the switch reacts to the long press: a long press anywhere else on the profile still opens **Clone** and **Test**.

<img src="docs/screenshots/off-until-picker.jpg" width="300" alt="Turn off until: Until Sunday, work weeks, date and time" /> <img src="docs/screenshots/off-until-card.jpg" width="300" alt="A profile card that is off until Saturday" />

### Alarm series from words
Repeating alarms without typing a rule: **long press +** on the Calendar tab and choose **Alarm series**. Tap words and the sentence grows, for example *Every* · *last* · *Wednesday* · *09:00* · *1 h* · *forever*. The next dates are shown as you go.

<img src="docs/screenshots/series-long-press-plus.jpg" width="260" alt="Long press on +: Calendar event or Alarm series" /> <img src="docs/screenshots/series-board.jpg" width="260" alt="The word board while building a series" /> <img src="docs/screenshots/series-complete.jpg" width="260" alt="A finished series with its next dates, a note and the event fields" />

What it can say:
* **How often:** every day, every workday (Monday to Friday), one or several weekdays, every N days, weeks, months or years (any number up to 99, with **Every …**).
* **Days of the month:** tap **Every** and then a number for *every 27th*, or the **last** or **second-to-last** day. Several days work too (*the 1st and 15th*).
* **Weekdays of the month:** *first and third Tuesday*, *last Friday*, *second-to-last workday*, also every 2nd or 3rd month.
* **Yearly dates:** *every year on 27 March*. **On set dates:** single dates such as *7, 9 and 12 October*, once or every year.
* **Time:** a time with its length (chips or any time and length you type), or **all day** with the time the alarm rings.
* **End:** forever, after N times (up to 999) or until a date.
* **Options:** start date, skipped dates (tap a date in the list to skip it, tap again to keep it), description and location, and when the alarm rings before the event.

Then give the event a title (it starts with `Alarm: `) and pick the calendar (the [default calendar](#-settings-and-more) is preselected). **Create** adds the event to the calendar (one repeating event, or one event per set date), adds a profile whose title filter matches exactly this title (or every title with the same start, such as `Alarm:`), and opens it. If a profile above it would already ring for this title, the board says so and offers to use that profile instead.

**Combinations that don't fit every month or year** are explained right away in red under the next dates, and impossible ones are not offered:
* Days a month never has, such as 31 April or 30 February, cannot be chosen.
* Monthly on the 29th, 30th or 31st skips months without that day (February rings on the 29th only in leap years); the note suggests **last day** instead.
* 29 February rings only in leap years: every year means every 4 years, once means the next leap year.
* A time that doesn't exist on the day the clocks go forward (for example 02:30) is moved by the calendar that day, usually an hour later.
* Skipped dates count toward *N times*.
* A series without any alarm (the end comes before the first date, or every date is skipped) cannot be created.

**Edit an existing series…** at the top of the board lists your repeating events, grouped by calendar like the calendar picker, each with its rule in words. Open one, change the words and tap **Save changes**. A series that already began keeps its past: it ends yesterday and the changed series goes on from today, in the same weeks or months and with the times that are left. Series that ended are listed grayed out for 30 days (Settings > Calendars) and cannot be opened. Rules the board cannot show exactly are listed but cannot be opened, so they are never changed by mistake.

<img src="docs/screenshots/series-edit-list.jpg" width="300" alt="Edit an existing series: grouped by calendar" />

### What a profile can do
* Several profiles, each with its own calendar, title filter, sound and behaviour
* Switch a profile off for a while: it turns itself back on at the time you choose
* The same calendar can be used by several profiles with different filters
* Skip events you declined or answered "maybe" to, optionally ring for all-day events
* Ring before the event starts, and optionally again when it ends
* Three snooze lengths, optional extending of the event in the calendar when you snooze
* Optional Wi‑Fi condition: ring only near a chosen network
* Volume as a share of the app's alarm volume, vibration, flashlight and escalation
* Shows title, description and place on the lock screen (can be switched off)
* Shows where the event takes place, for example the meeting room, in the upcoming alarms, on the next alarm widget and in the alarm notification

### All profile options
The whole profile editor from top to bottom: name and calendar, title filter and look-ahead, which events ring, timing, the Wi‑Fi condition, sound and vibration, maximum ring time, the three snooze lengths and the lock screen.

<img src="docs/screenshots/edit-profile-full.jpg" width="320" alt="All profile options" />

### The title filter (regular expressions)
The title filter is a [regular expression](https://developer.android.com/reference/java/util/regex/Pattern), so it can be as simple or as precise as you like.
It matches **anywhere in the event title**, unless you anchor it with `^` (start) or `$` (end).
Switch on **Ignore upper and lower case** in the profile to treat `alarm`, `Alarm` and `ALARM` the same, or put `(?i)` at the start of the filter.
An invalid filter is shown as an error in the editor and never rings.

| Filter | Rings for events whose title … | Example that rings |
|---|---|---|
| `⏰` | contains the ⏰ emoji anywhere | `Dentist ⏰` |
| `^Alarm:` | starts with "Alarm:" | `Alarm: Flight to Rome` |
| `⏰\|Alarm:\|Wecker` | contains any of the three | `Wecker Sport` |
| `^Train` | starts with "Train" | `Train to Bern 07:12` |
| `(?i)^dentist` | starts with "dentist" in any case | `DENTIST check-up` |
| `\bgym\b` | contains "gym" as a whole word (not "gymnastics") | `Morning gym` |
| `^(?!.*Cancelled).*Meeting` | contains "Meeting" but not "Cancelled" | `Team Meeting` |
| `Shift (Early\|Late)$` | ends with "Shift Early" or "Shift Late" | `Hospital Shift Late` |
| `\b\d{1,2}:\d{2}\b` | contains a time like 7:30 or 14:05 | `Pickup 7:30` |
| `\b[A-Z]{2}\d{3,4}\b` | contains a code like a flight number | `Flight LX1612` |

Each profile has its own filter, so you can use several profiles with different filters, sounds and settings on the same calendar.

### Location and description filters
Next to the title filter, each profile has a **location filter** and a **description filter**. They are regular expressions too, empty by default, and an empty filter is not used.

* The location filter matches the event's location, or else the meeting room booked for it (Outlook and Exchange list rooms that way).
* The description filter matches the event's description (notes).
* By default **one** filled-in filter is enough: title `^Alarm:` with location `Room 5` rings for every "Alarm:" event and for every event in Room 5.
* With two or more filters filled in, the switch **All filters must match** appears. Switched on, an event rings only if every filled-in filter matches: only "Alarm:" events in Room 5.
* **Ignore upper and lower case** applies to all three filters. A profile needs at least one filter, so the title filter may stay empty when another one is filled in.

### When several profiles match the same event
An event rings only once, with the **first matching profile in the list**. Change the order by dragging a profile by its **≡ handle** on the Calendar tab: the profile on top wins.
The other profiles still show the event in their upcoming alarms, grayed out, with **Rings with profile X**.
If the winning profile has a Wi‑Fi condition and you are not near that network, the event falls through to the next matching profile, and the alarm log notes which profile rang instead.

A profile that loses events this way shows a red note on its card, with how many events ring with which profile, and its filters. Change the filters or drag the profile higher; the note goes away by itself.

<img src="docs/screenshots/profile-overlap-notice.jpg" width="300" alt="Red note on a profile whose events ring with a profile higher in the list" />

## 📆 Calendars

### Which calendars work
The app reads Android's own calendar storage, the same one your calendar apps show. Every calendar that some app or account syncs into that storage appears in the profile's calendar list, whoever provides it:

| Calendar | How it gets onto the phone | Can the app change events? |
|---|---|---|
| Google Calendar | Your Google account in Android settings | Yes |
| Outlook / Microsoft 365 / Outlook.com | The Outlook app with **Sync calendars** on (see [below](#using-outlook--microsoft-365-calendars)) | Only **Delete event**, never extended |
| Exchange (company server) | An Exchange account in Android settings or your phone's mail app | Only **Delete event**, never extended |
| CalDAV (Nextcloud, iCloud, Fastmail, mailbox.org …) | [DAVx⁵](https://www.davx5.com/) | Yes |
| ICS / iCal link (published or subscribed calendar) | [ICSx⁵](https://icsx5.bitfire.at/) | No, read-only |
| Calendar only on the phone | Your calendar app | Yes |

"Can the app change events?" matters only for **Snoozing the end alarm extends the event** and **Delete event** in the widget menu. Everything else works with every calendar. The app never extends Outlook, Microsoft 365 or Exchange events: for profiles on those calendars the option is grayed out, with a short note why.
If a calendar is missing from the list, check that its account or app syncs calendars and that the calendar is switched on in your calendar app.

### Using Outlook / Microsoft 365 calendars
There are two ways. Use the first one if you can.

**1. With the Outlook app (recommended)**

The Outlook app can copy your Outlook calendars into Android's calendar storage. Microsoft calls this **Sync calendars** ([Microsoft's help page](https://support.microsoft.com/en-us/outlook/how-do-i-sync-my-outlook-calendar-to-the-default-calendar-app-s)). Once it is on, Mighty Calendar Alarms sees the calendars like any other.

*Set up Outlook*
1. Install [Microsoft Outlook](https://play.google.com/store/apps/details?id=com.microsoft.office.outlook) from the Play Store.
2. Open it and sign in with your Outlook.com, Hotmail or Microsoft 365 (work or school) account. Wait until your mail and calendar have loaded.

*Find and switch on "Sync calendars"*

3. Tap your **profile picture** (or the initials of your account) at the **top left**. A side panel opens.
4. Tap the **gear** at the **bottom left** of that panel. This opens **Settings**.
5. Scroll down to the **Calendar** section and tap it.
6. Switch on **Sync calendars**. If you have several accounts in Outlook, switch it on for the account whose calendars should ring.
7. Android asks whether Outlook may access your calendar. Tap **Allow**. Without this permission Outlook can't write the calendars to the phone.

> [!TIP]
> In older Outlook versions the switch is not under **Calendar**: in **Settings**, tap your account under **Mail accounts** and switch on **Sync calendars** there.

*Check that it worked*

8. Wait a minute, then open your phone's calendar app (for example Google Calendar or aCalendar). Your Outlook calendars appear there, under your Outlook account name. You may have to switch them on in that app's calendar list.
9. In Mighty Calendar Alarms, open the **Calendar** tab, tap **+** (or the gear of an existing profile) and tap **Choose a calendar**. The Outlook calendars are listed with your Outlook account. Pick one, and enter a title filter as usual.
10. Tap the **Sync** button on the Calendar tab. The profile's upcoming alarms now show the matching Outlook events.

*Good to know*
* Changes go both ways: events you add or change in Outlook reach the phone, and **Delete event** in the widget menu reaches Outlook. The app never extends Outlook events: **Snoozing the end alarm extends the event** is grayed out for profiles on an Outlook calendar.
* Meeting rooms come along: the room of an Outlook meeting is shown in the profile's upcoming alarms, on the next alarm widget, in the alarm notification and on the alarm screen.
* Keep the Outlook app installed and signed in. If you switch **Sync calendars** off again, the calendars disappear from the phone, and profiles using them stop ringing.
* Put Outlook on **Unrestricted** battery use (Android Settings > Apps > Outlook > Battery). Otherwise some phones stop it in the background and calendar changes arrive late.
* For work or school accounts, your IT can switch calendar sync off. If **Sync calendars** is missing or greyed out, ask them, or use way 2.

**2. With an ICS link and ICSx⁵ (read-only)**
1. Open [Outlook on the web](https://outlook.office.com/calendar/) (or outlook.live.com for personal accounts) and go to **Settings > Calendar > Shared calendars**.
2. Under **Publish a calendar**, pick the calendar and **Can view all details**, tap **Publish**, then copy the **ICS** link.
3. Install [ICSx⁵](https://f-droid.org/packages/at.bitfire.icsdroid/) (F-Droid or Play Store), tap **+** and paste the link.
4. Pick that calendar in a profile.

The calendar is read-only: **Snoozing the end alarm extends the event** and **Delete event** don't work. ICSx⁵ fetches the link at the interval you set there, so new events arrive with that delay. Work accounts often have publishing switched off. Anyone who has the link can read the calendar.

> [!NOTE]
> DAVx⁵ can't connect to Outlook / Microsoft 365, because Microsoft offers no CalDAV.

## 🤫 Hidden functions

Some functions have no button of their own. They are reached by a long press or a drag:

| Where | Do this | What happens |
|---|---|---|
| Calendar tab, **+** button | Long press | Two bubbles: **Calendar event** opens your calendar app with a new event, **Alarm series** opens the [word board](#alarm-series-from-words). A short tap still creates a new profile. |
| Calendar tab, the switch of a profile | Long press | **Turn off until …** a set time: until Sunday, 1 to 5 work weeks, or any date and time. The profile comes back on by itself; switching it on earlier clears the date. See [Turn a profile off until a set time](#turn-a-profile-off-until-a-set-time). |
| Calendar tab, a profile | Long press | Shows **Clone profile** (a copy with all settings, to change only the filter or the sound) and **Test profile** (rings right now with that profile's sound, vibration and alarm screen). |
| Calendar tab, **≡** handle of a profile | Drag up or down | Sets the order of the profiles. When several profiles match one event, the top one rings. Only the handle starts a drag, so a long press on the profile (anywhere but the switch) always opens Clone/Test. |
| Settings > Deleted profiles, a profile | Long press | Shows **Delete** (permanently, after asking) and **Restore**. A short tap shows its settings with a Restore button. |
| Next alarm widget | Tap | Opens a menu for that alarm: edit the event in your calendar app, disable just this alarm, delete the event (only this occurrence of a repeating event), edit or disable the profile, or open the app. |
| App icon | Long press | **Create new profile**, **New timer**, **Start stopwatch**. |
| Clock tab, a city | Long press | Adds a note to the city. A short tap turns the globe to it. |
| Timer, the **+1:00** button | Long press | Changes how much time this button adds. |
| Stopwatch, a stopwatch name | Long press | Rename or delete that stopwatch. |
| Sound picker, **+** button | Long press | Adds all sounds of a folder at once, instead of a single file. |
| Any icon button | Long press | Shows what the button does. |

<img src="docs/screenshots/hidden-profile-actions.jpg" width="300" alt="Long press on a profile: Clone and Test, with the drag handles on the left" />
<img src="docs/screenshots/hidden-rings-with-other-profile.jpg" width="300" alt="An event that rings with another profile is shown grayed out" />
<img src="docs/screenshots/hidden-widget-menu.jpg" width="260" alt="Menu after tapping the next alarm widget" />

## 🌍 Clock

* Big digital or analog clock with the next alarm
* World clock with a rotatable globe, local time and cities around the world

### Clock tab
The current time with the next alarm, a rotatable globe showing day and night, and the time in your chosen cities.

<img src="docs/screenshots/clock-tab.jpg" width="300" alt="Clock tab" />

## ⌛ Timer and stopwatch

* Timer with keypad and three views: ring, digital countdown, or a disk on a 60-minute clock face
* Several named stopwatches

### Timer tab
A simple timer: type the duration on the keypad and start it. Next to it are the Calendar, Clock and Stopwatch tabs.

<img src="docs/screenshots/timer.jpg" width="300" alt="Timer tab" />

### Disk timer (60-minute clock)
A colored disk on a 60-minute face shows the time left at a glance and shrinks back to 12 o'clock as the time runs down. Choose it in Settings > Timer > Timer view > Timer style, or tap the view button next to the trash can on a timer card: ring → digital countdown → disk.

* **More than an hour:** the disk stays full until the last hour; the time in the middle shows the hours.
* **Drag the handle** on the edge of the disk forwards or backwards to set the time, or to change the time left while the timer runs or is paused (1 to 60 minutes, in whole minutes, applied when you let go).
* **Long press the disk** to reset the timer.
* **Signals while the Timer tab is open:** under the disk, each timer has its own buttons: **1 min** (one beep each minute), **5 min** (two beeps every 5 minutes; with both on, every 5th minute gets two), and **Min. left / Since start** (count full minutes left, or minutes since you started: set 4:23 and it signals at 3:23, 2:23 …). The timer also signals once when it starts or resumes and when you let go of the handle on a running timer (two beeps on a 5-minute mark, otherwise one), never while you drag. The final alert at 0 is the timer's normal sound.
* **Settings > Timer > Timer view** holds the defaults for new timers and whether the signals beep (default) or vibrate.
* **The screen stays on** in the disk view while the Timer tab is open and a timer is running, paused or ringing, and for 5 more seconds after the last timer ended.

<img src="docs/screenshots/timer-disk.jpg" width="300" alt="Disk timer" /> <img src="docs/screenshots/timer-view-settings.jpg" width="300" alt="Timer view settings" />

## 🔧 Settings and more

* **Sync button** on the Calendar tab, next to the settings button: asks Android to sync the calendars of your profiles right away (the account or app that owns a calendar does the actual sync). It spins while a calendar sync runs, also one started by Android or another app.
* The main Settings menu lists its entries alphabetically: Alarm log, Alarms, Backup & Restore, Calendars, Clock, Deleted profiles, Interface, Permissions management, Stopwatch, Timers, Widgets.
* **Calendars** (Settings > Calendars):
  * **Sync interval**: how often the app asks Android to fetch calendar changes made by other people or on your other devices, from 5 minutes to 24 hours, 1 hour by default. Shorter intervals use more battery; events you create on the phone itself are picked up within about two minutes anyway.
  * **Default calendar**: the calendar that new profiles and new alarm series start with (the grouped calendar picker, **None** to choose each time; after a restore on another phone it is found again by account and name).
  * **Show finished series for**: how long finished series stay in **Edit an existing series** (0 to 365 days, 30 by default).

  <img src="docs/screenshots/settings-calendars.jpg" width="300" alt="Settings: Calendars" />
* **Global mute** (Settings > Alarms, at the top): silences all alarms for 1 hour, 2 hours or until 8 AM tomorrow, silent or with vibration only.
* **Alarm log** (Settings > Alarm log): the **device statistics** at the top (how often alarms rang and were snoozed, with Reset), then one log of all calendar alarms of all profiles, newest first, with the profile of each entry. A profile's History is the same log filtered to that profile, so renaming a profile keeps its history; entries of a deleted profile stay with its name until it is deleted permanently. Calendar checks that add, change or remove alarms are listed too, with why they ran (or every check, if you switch that on). Entries are kept 30 days by default (1 to 365 days, one setting for both views). Entries are only written when something happens.
* **Deleted profiles** (Settings > Deleted profiles): deleting a profile moves it here instead of removing it. A deleted profile rings no alarms but keeps its settings and history and stays in backups. Tap one to see its settings (read-only) with a **Restore** button below; long press one for **Delete** (permanently, after asking) and **Restore**. Restored profiles come back switched off, at the end of the Calendar tab. **Clean up profiles** at the bottom deletes all of them permanently. At most 50 are kept by default (1 to 100); moving the slider deletes nothing, the oldest over the number go when you leave the menu. Deleting permanently also removes the profile's alarm log entries.
* **Backup & Restore** (Settings > Backup & Restore): **Back up to a file** and **Restore from a file**, and the **Automatic backup** into a folder you choose (every 6, 12, 24 or 48 hours, or **Back up now**). Every backup holds everything: profiles, their order and pauses (off until), deleted profiles, all settings (including the calendar sync interval, the default calendar, the alarm log and its keep time), custom sounds, stopwatches and the statistics. Older backups still import.

  <img src="docs/screenshots/settings-backup-restore.jpg" width="300" alt="Settings: Backup and Restore" />
* **Timezone globe** (Settings > Clock > Miscellaneous): shows or hides the globe on the Clock tab.
* App shortcuts: Create new profile, New timer, Start stopwatch
* Widgets that show the next calendar alarm that will ring, with its place (for example the meeting room) on the next alarm widget. Alarms that stay quiet because you are away from the profile's Wi‑Fi are skipped, so the widget shows the next one that really rings; it updates when the Wi‑Fi changes, at the latest at the next calendar check. Quick settings tiles
* Light, dark or system theme, AMOLED mode, accent colors (Blue by default)
* English and German

## 🔒 Privacy and permissions

**The app has no internet permission.** It never connects to Google, Microsoft or any other server.

It reads the calendars that are stored on your phone, through Android's calendar storage (the
same one your calendar apps use). Keeping that storage in sync with Google Calendar, Outlook,
CalDAV or an ICS link is done by your accounts and their apps (Android's Google account, the
Outlook app, DAVx⁵, ICSx⁵ …), not by this app. To pick up changes to shared
calendars sooner, the app only asks Android to sync (when you open the Calendar tab or a
profile, and at the sync interval in Settings > Calendars, 1 hour by default).

| Permission | What it is used for |
| --- | --- |
| Calendar (read) | Find the events that match your profiles. Required for calendar alarms. |
| Calendar (write) | Only for **Snoozing the end alarm extends the event** (the app moves the end of that one event; never for Outlook, Microsoft 365 or Exchange calendars) and for **Delete event** in the widget menu. Asked for only when you use one of them. If the event has guests, your calendar notifies them of the change, as it does when you edit the event yourself. |
| Location, "Allow all the time" | Only for the **Wi‑Fi condition**. Android shows Wi‑Fi names and MAC addresses only to apps with location access, and the check runs just before an alarm rings, in the background. No location is read or stored. |
| Sync statistics | Only to show whether a calendar sync is running (the spinning sync button). Granted without asking. |
| Notifications, full screen, alarms, battery | Show the alarm on time, also on the lock screen. |

All of them can be checked and changed under **Settings > Permissions management** in the app. The location
entry appears there once a profile uses the Wi‑Fi condition.

## 📥 Install

There are no store builds yet. Download the signed APK (`MightyCalendarAlarms-v<version>.apk`) from [GitHub Releases](https://github.com/denisimmoos/mighty-calendar-alarms/releases) and open it on your phone; updates install over the previous version and keep your profiles. You can also build the app from this branch with Android Studio.

Application ID: `redpantyhose.claude.mightycalendaralarm` (debug builds add `.debug`). The app installs side by side with the original Clock app.

See [Privacy and permissions](#-privacy-and-permissions) for what the app asks for.

## 🐞 Common issues

* Disable battery optimization for the app, otherwise some phones delay the calendar check or the alarm.
* A calendar is missing from the profile's calendar list: the account or app that provides it doesn't sync it to the phone. See [Which calendars work](#which-calendars-work) and, for Outlook, [Using Outlook / Microsoft 365 calendars](#using-outlook--microsoft-365-calendars).
* Changes made by others in a shared calendar arrive at the next calendar sync. If you need them now, tap the sync button on the Calendar tab. If they often arrive too late, set a shorter sync interval in Settings > Calendars. While the phone is in deep sleep, Android may still hold a sync back for a while.
* On Android 14 and newer some phones (for example with HyperOS) revoke the "Full screen notification" permission. Allow it again in the app's permission settings.

## 📜 License

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Mighty Calendar Alarms is licensed under the **GNU General Public License v3.0**. Any modified version must be released under the same license with its full source code.
See [LICENSE](LICENSE). As it is based on **AOSP Clock**, which uses the Apache License 2.0, the [Apache 2.0](LICENSE-Apache-2.0) license file is included too.

## 🏅 Credits
* [mighty-alarm-clock](https://github.com/RapidAppCoder/mighty-alarm-clock) (AlarmClock Deluxe) by HutterSoft, the direct base of this app
* [Clock](https://github.com/BlackyHawky/Clock) by BlackyHawky and its contributors, the base of AlarmClock Deluxe
* Code references from [LineageOS](https://github.com/LineageOS/android_packages_apps_DeskClock) and [crDroid](https://github.com/crdroidandroid/android_packages_apps_DeskClock)
* Translations of the original app by the community via [Weblate](https://translate.codeberg.org/projects/clock/)
