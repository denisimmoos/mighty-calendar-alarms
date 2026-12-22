<!--suppress CheckImageSize -->
# <img width="28" height="28" alt="App icon" src="fastlane/metadata/android/en-US/images/icon.png" /> Mighty Calendar Alarms

[![Latest release](https://img.shields.io/github/v/release/denisimmoos/mighty-calendar-alarms?sort=semver&label=release)](https://github.com/denisimmoos/mighty-calendar-alarms/releases/latest) [![Latest beta](https://img.shields.io/github/v/tag/denisimmoos/mighty-calendar-alarms?include_prereleases&sort=semver&label=beta)](https://github.com/denisimmoos/mighty-calendar-alarms/tags)

Mighty Calendar Alarms turns calendar events into real fullscreen alarms. You decide which events ring. It works with every calendar on your phone. The app has no internet permission.

It is a fork of [mighty-alarm-clock](https://github.com/RapidAppCoder/mighty-alarm-clock), which is a fork of [Clock](https://github.com/BlackyHawky/Clock) by BlackyHawky.

> [!NOTE]
> **About this project:** this app is entirely vibe coded: it was written with AI. I made it mainly for my own use and have little time for new features or bug fixes. New versions come at my own pace. Anyone who wants to take it further is welcome to fork it.

<p align="center"><img src="docs/video/mca-story.gif" width="100%" alt="Animated video: a forgetful stick figure misses the dentist, the train and a pill, until Mighty Calendar Alarms rings for every event" /><br />With sound: <a href="docs/video/mca-story.mp4">MP4 file</a> (2:14)</p>

## 🚀 Quick start

1. Open the **Calendar** tab. Tap **+**.
2. Name the profile. Pick a calendar. Save.
3. Add an event "Alarm: Test" to that calendar. It rings full screen.

<img src="docs/screenshots/calendar-tab.jpg" width="240" alt="Calendar tab with three profiles" /> <img src="docs/screenshots/alarm-screen.jpg" width="240" alt="Fullscreen alarm with Dismiss and three snooze buttons" />

## Contents

Tap a feature to open it. Deep topics have their own page.

| Feature | In one line | More |
|---|---|---|
| [Profiles](#profiles) | Choose which events ring, and how. | |
| [Ringing](#ringing) | Sound, timing and snooze of a profile. | |
| [Quiet and pause](#quiet-and-pause) | Pause a profile. Ring without sound. Mute everything. | [Wi‑Fi and quiet rules](docs/guide/wifi-and-quiet.md) |
| [Focus](#focus) | Do Not Disturb during your events. | |
| [Alarm series](#alarm-series) | Repeating alarms from a few words. | |
| [Task lists](#task-lists) | A checklist pops up when an alarm rings. | [Task lists in depth](docs/guide/task-lists.md) |
| [Tasker](#tasker) | An alarm starts a Tasker task. | [Tasker in depth](docs/guide/tasker.md) |
| [Widgets and agenda](#widgets-and-agenda) | Today's alarms at a glance. | |
| [Calendars](#calendars) | Google, Outlook, CalDAV and more. | |
| [Backup, Restore & Import](#backup-restore--import) | Keep everything safe. Bring a profile to another phone. | |
| [Clock, timer, stopwatch](#clock-timer-stopwatch) | Included. | |

### Profiles
A profile watches one calendar. It rings for events whose title matches a pattern.

<details>
<summary><code>Filters, order and testing</code></summary>

**Title filter**\
Decides which events ring. `^Alarm:` rings for every title that starts with "Alarm:". `⏰|Wecker` rings for titles with ⏰ or "Wecker". The place and description have their own filters.

**≡ handle**\
Dragging it moves the profile up or down. An event rings only once, with the highest matching profile.

**Long press on a profile**\
Opens two choices. **Clone profile** copies it with all settings. **Test profile** rings it right now, so you hear its sound.

**Tap on a profile**\
Shows its upcoming alarms. Switch one off to skip that day. **History** shows what its alarms did.

**Share profile**\
In the profile editor. Sends the profile as a `.mca` file or saves it. Tapping a `.mca` file imports it, as does **Settings > Backup, Restore & Import**.

**Delete profile**\
Moves the profile to **Settings > Deleted profiles**. You can restore it from there.

<img src="docs/screenshots/editor-calendar.jpg" width="240" alt="Profile editor: name, calendar and filters" /> <img src="docs/screenshots/upcoming-alarms.jpg" width="240" alt="Upcoming alarms of a profile" />
</details>

### Ringing
A profile decides when and how its alarms ring.

<details>
<summary><code>Sound, timing, snooze and the alarm log</code></summary>

**Sound**\
In the profile: ringtone, volume, vibration pattern, flashlight and rising volume. The volume is a share of **Settings > Alarms**. **Max ring time** stops the ringing; empty rings until you dismiss it.

**When**\
Before or at the start of the event. Optionally also before or at its end.

**Snooze**\
Three lengths, on the alarm screen and in the notification. Snoozing can also extend the event or move its start in your calendar. Outlook events can't be changed.

**Which events**\
Declined and "maybe" events can be skipped. All-day events ring at a set time, if you switch that on. The app looks 7 to 30 days ahead.

**Settings > Alarm log**\
Shows what every alarm did, with statistics. **History** on a profile shows only its own alarms.
</details>

### Quiet and pause
Every profile can be paused or muted. So can all profiles at once.

<details>
<summary><code>Switch, bell, Quiet time and Wi-Fi</code></summary>

**Profile switch**\
Tapping it turns the profile on or off. Long pressing it turns the profile off until a set time, for example until Monday. It turns back on by itself.

**Bell**\
Tapping the bell lets the profile ring without sound. The alarm screen still shows, and the phone vibrates. Long pressing the bell keeps it silent until a set time.

**Global mute**\
In **Settings > Quiet time**, and as **Mute** below the top-bar switch of the Calendar tab. Tapping it silences the alarms of all profiles; long pressing it keeps them silent until a set time. They still show full screen, and every bell shows crossed out.

**Global off**\
Next to Global mute, and as the switch in the top bar of the Calendar tab. Tapping it stops every alarm of every profile; long pressing it keeps them off until a set time. Only **Test profile** still rings. The Quick Settings tiles **MCA Alarms** and **MCA Mute** do the same; add them with the pencil in the Quick Settings panel.

**Wi‑Fi options**\
In the profile. They let it ring only near your home Wi‑Fi, or vibrate quietly near the office. They need location "All the time".

Examples with several networks: [Wi‑Fi and quiet rules](docs/guide/wifi-and-quiet.md).
</details>

### Focus
A profile can turn on Do Not Disturb for each matching event. Its alarms still ring.

<details>
<summary><code>Switch, Let through and ending early</code></summary>

**Do Not Disturb during the event**\
In the profile, under **Focus**. Switching it on silences the phone from the start to the end of each event. Long pressing it turns Focus off until a set time. All-day events get no Focus.

**Let through**\
**Alarms only** lets only alarms through. **Your Do Not Disturb settings** uses what you set up in Android.

**Allow access**\
Shows when Android hasn't allowed Do Not Disturb access yet. Tapping it opens the Android screen for it.

**End now**\
In the Focus notification. Ends Do Not Disturb for the running events. Turning Do Not Disturb off yourself does the same. The alarm log notes it.

**Profile card**\
Shows when Focus is on, or when it starts next. If the profile has a Wi‑Fi check, Focus only starts where the profile rings.
</details>

### Alarm series
Repeating alarms without a calendar app.

<details>
<summary><code>The word board</code></summary>

**Long press on +**\
Opens two choices. **Alarm series** opens the word board. **Calendar event** opens your calendar app with a new event.

**Word board**\
Tapping words builds a sentence, for example "Every workday at 09:00 for 15 min, forever". The next dates show as you go.

**Create series and profile**\
Adds the repeating event to your calendar. It also makes a profile that rings for it.

**Edit an existing series**\
At the top of the board. Lists your repeating events. A change starts today; the past stays.

<img src="docs/screenshots/series-complete.jpg" width="240" alt="A complete series with its next dates" />
</details>

### Task lists
A checklist pops up when an alarm rings.

<details>
<summary><code>Lists, pop-up and what tasks can hold</code></summary>

**Settings > Task lists**\
Holds your lists. Tapping a list opens it for editing. Long pressing it lets you clone or delete it.

**Show a task list**\
In the profile. Switching it on makes the chosen list pop up when that profile's alarm rings.

**OK**\
In the pop-up. It works once every task is ticked. Tapping it closes the list and notes it in the alarm log.

**X**\
In the pop-up. Closes the list at any time. An unfinished list comes back every few minutes. Set it in **Settings > Task lists > Bring back**.

**Add contact, Add app, clip**\
In the editor. They attach a contact, an app or a file to a task. In the pop-up, these open only when you tap them.

**Export, Import**\
Export is in the list editor. Import is in **Settings > Task lists**. Both use a `.txt` file in the [text format](docs/guide/task-lists.md#text-format).

Text format, regex coupling and limits: [Task lists in depth](docs/guide/task-lists.md).

<img src="docs/screenshots/task-list-popup.jpg" width="240" alt="Task list pop-up" />
</details>

### Tasker
A profile can start a [Tasker](https://tasker.joaoapps.com) task when its alarm rings.

<details>
<summary><code>Set it up</code></summary>

**Allow External Access**\
In Tasker, under **Preferences > Misc**. Switch it on first, or the app can't start tasks.

**Run a Tasker task**\
In the profile. Switching it on asks for permission. Then **Pick a Tasker task** shows Tasker's list.

**When**\
Chooses which alarms start the task: before the start, at the start, before the end or at the end.

**Test profile**\
Long press the profile, then tap it. The task starts right away.

Variables, ideas and example tasks: [Tasker in depth](docs/guide/tasker.md).
</details>

### Widgets and agenda
Your alarms of the day, without opening the app.

<details>
<summary><code>Widgets and Today's alarms</code></summary>

**Next alarm widget**\
Shows the next alarm that will really ring. Tapping it opens a menu. From there you can edit the event, switch this alarm off or pause the profile.

**Today's alarms widget**\
Lists today's alarms. Tapping the bell switches between the whole day and only what is still to come.

**Statistics**\
With no alarm to show, a widget shows your alarms, snoozes and missed alarms. Switch it off in **Settings > Widgets**.

**Quiet time widget**\
Tapping a half switches Global mute or Global off. **Until…** picks an end time.

**Morning agenda**\
A quiet notification every morning lists the day's alarms. Set its time in **Settings > Morning agenda**.

**Long press on the app icon**\
Offers **Today's alarms**, a new profile, a new series, a timer or a stopwatch.

<img src="docs/screenshots/widget-menu.jpg" width="240" alt="Menu after tapping the next alarm widget" />
</details>

### Calendars
Every calendar synced to the phone works.

<details>
<summary><code>Outlook, CalDAV and ICS links</code></summary>

**Outlook**\
In the Outlook app, open your profile picture, then the gear, then **Calendar**. Switch on **Sync calendars**. The app can't extend or move Outlook events.

**CalDAV** (Nextcloud, iCloud)\
Add the account in [DAVx⁵](https://www.davx5.com/). Its calendars then appear in the profile's list.

**ICS link**\
Paste the link into [ICSx⁵](https://icsx5.bitfire.at/). These calendars are read-only.

**Sync button**\
At the top of the Calendar tab. Tapping it asks Android to fetch changes now. It spins while a sync runs.
</details>

### Backup, Restore & Import
One file holds all profiles, settings and task lists. Find it in **Settings > Backup, Restore & Import**.

<details>
<summary><code>Backup file, automatic backup, export and import</code></summary>

**Back up to a file**\
Saves everything in a ZIP file of your choice. Linked task files stay on the phone.

**Restore from a file**\
Brings everything back from a backup ZIP file. Older backups still work.

**Automatic backup**\
Pick a **Backup folder** and an interval. A notification warns you when backups fail.

**Export profile**\
Tap **Share profile** in the profile editor. It sends the profile as a `.mca` file or saves it.

**Import profile**\
Reads one shared `.mca` profile. A profile with the same name is never overwritten without asking.

</details>

### Clock, timer, stopwatch
World clock with a globe, several timers, several stopwatches.

<details>
<summary><code>Timer views</code></summary>

**View button**\
Next to the trash can. Tapping it switches all timers between ring, digits and disk.

**Disk**\
Dragging its handle sets the time. Long pressing the disk resets it.

**1 min / 5 min**\
Under the disk. The timer beeps or vibrates every minute or every five minutes. This also works with the screen off or another app open.
</details>

## 🔒 Privacy and permissions

The app has no internet permission. Your accounts sync the calendars. A backup holds all profiles, settings and task lists. Files linked in task lists stay on the phone.

<details>
<summary><code>Optional permissions</code></summary>

| Permission | Only for |
|---|---|
| Location, all the time | Wi‑Fi options |
| Display over other apps | Task lists on an unlocked phone. The alarm or timer screen while notifications are off |
| Read contacts | The email address in **Add contact** |
| Change calendar | Extend or move an event on snooze, alarm series, **Delete event** in the widget menu |
| Do Not Disturb access | Focus |
| Run Tasker tasks | Tasker |
</details>

## 🐞 Common issues

<details>
<summary><code>Alarms late, calendar missing, no fullscreen alarm, no Stop button</code></summary>

| Problem | Fix |
|---|---|
| Alarms late or missing | Turn off battery optimization in **Settings > Permissions management**. |
| A calendar is missing | Its account does not sync it to the phone. |
| Changes arrive late | Tap the sync button. Or shorten the interval in **Settings > Calendars**. |
| No fullscreen alarm on Android 14+ | Allow "Full screen notification" again. |
| No Stop button or alarm screen | Notifications are off. Allow them; the orange banner in the app shows when they are off. |
</details>

## 📥 Install

Download `MightyCalendarAlarms-v<version>.apk` from the [latest release](https://github.com/denisimmoos/mighty-calendar-alarms/releases/latest). Betas come first, under [Tags](https://github.com/denisimmoos/mighty-calendar-alarms/tags). Updates keep your profiles.

## 📜 License

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Mighty Calendar Alarms is licensed under the **GNU General Public License v3.0**. Any modified version must be released under the same license with its full source code.
See [LICENSE](LICENSE). As it is based on **AOSP Clock**, which uses the Apache License 2.0, the [Apache 2.0](LICENSE-Apache-2.0) license file is included too.
The libraries, the clock font and the globe map have their own licenses. See [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

## 🏅 Credits
* [mighty-alarm-clock](https://github.com/RapidAppCoder/mighty-alarm-clock) (AlarmClock Deluxe) by HutterSoft, the direct base of this app
* [Clock](https://github.com/BlackyHawky/Clock) by BlackyHawky and its contributors, the base of AlarmClock Deluxe
* Code references from [LineageOS](https://github.com/LineageOS/android_packages_apps_DeskClock) and [crDroid](https://github.com/crdroidandroid/android_packages_apps_DeskClock)
* Translations of the original app by the community via [Weblate](https://translate.codeberg.org/projects/clock/)

<p align="center"><img src="docs/video/mca-widgets-tasker.gif" width="100%" alt="Animated video: an alarm rings in the cinema; widgets and Tasker make movie nights quiet again" /><br />With sound: <a href="docs/video/mca-widgets-tasker.mp4">MP4 file</a> (1:50)</p>

---

[![Latest release](https://img.shields.io/github/v/release/denisimmoos/mighty-calendar-alarms?sort=semver&label=release)](https://github.com/denisimmoos/mighty-calendar-alarms/releases/latest) [![Latest beta](https://img.shields.io/github/v/tag/denisimmoos/mighty-calendar-alarms?include_prereleases&sort=semver&label=beta)](https://github.com/denisimmoos/mighty-calendar-alarms/tags) [![Tests](https://img.shields.io/github/actions/workflow/status/denisimmoos/mighty-calendar-alarms/tests.yml?branch=main&label=tests)](https://github.com/denisimmoos/mighty-calendar-alarms/actions/workflows/tests.yml) [![Semgrep](https://img.shields.io/github/actions/workflow/status/denisimmoos/mighty-calendar-alarms/security.yml?branch=feature%2Fdevelopment&label=semgrep)](https://github.com/denisimmoos/mighty-calendar-alarms/actions/workflows/security.yml) [![Trivy](https://img.shields.io/github/actions/workflow/status/denisimmoos/mighty-calendar-alarms/security.yml?branch=feature%2Fdevelopment&label=trivy)](https://github.com/denisimmoos/mighty-calendar-alarms/actions/workflows/security.yml) [![CodeQL](https://img.shields.io/github/actions/workflow/status/denisimmoos/mighty-calendar-alarms/github-code-scanning/codeql?branch=feature%2Fdevelopment&label=codeql)](https://github.com/denisimmoos/mighty-calendar-alarms/actions/workflows/github-code-scanning/codeql) [![Dependabot: enabled](https://img.shields.io/badge/dependabot-enabled-brightgreen)](https://github.com/denisimmoos/mighty-calendar-alarms/blob/feature/development/.github/dependabot.yml) [![Secret scanning: enabled](https://img.shields.io/badge/secret%20scanning-enabled-brightgreen)](https://github.com/denisimmoos/mighty-calendar-alarms/security) [![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](https://github.com/denisimmoos/mighty-calendar-alarms/blob/main/LICENSE) [![Android 8+](https://img.shields.io/badge/Android-8%2B-3DDC84?logo=android&logoColor=white)](#-install) [![Architectures: arm64, armv7, x86, x86_64](https://img.shields.io/badge/arch-arm64%20%7C%20armv7%20%7C%20x86%20%7C%20x86__64-3DDC84)](#-install) [![Downloads](https://img.shields.io/github/downloads/denisimmoos/mighty-calendar-alarms/total?label=downloads)](https://github.com/denisimmoos/mighty-calendar-alarms/releases) [![No internet permission](https://img.shields.io/badge/internet%20permission-none-brightgreen)](#-privacy-and-permissions) [![Vibe coded](https://img.shields.io/badge/vibe%20coded-with%20AI-blueviolet)](#-mighty-calendar-alarms) [![Powered by regex](https://img.shields.io/badge/powered%20by-regex-blueviolet)](#profiles) [![Automate it with Tasker](https://img.shields.io/badge/automate%20it-with%20Tasker-orange)](#tasker) [![Meetings missed: 0](https://img.shields.io/badge/meetings%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Wedding anniversaries missed: 0](https://img.shields.io/badge/wedding%20anniversaries%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Birthdays missed: 0](https://img.shields.io/badge/birthdays%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Doctor's appointments missed: 0](https://img.shields.io/badge/doctor%27s%20appointments%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Garbage day missed: 0](https://img.shields.io/badge/garbage%20day%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Trains missed: 0](https://img.shields.io/badge/trains%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Partner annoyed by alarm: yes](https://img.shields.io/badge/partner%20annoyed%20by%20alarm-yes-orange)](#-mighty-calendar-alarms) [![Swiss level punctuality: achieved](https://img.shields.io/badge/Swiss%20level%20punctuality-achieved-D52B1E)](#-mighty-calendar-alarms) [![Cuckoo clock: replaced](https://img.shields.io/badge/cuckoo%20clock-replaced-8B5A2B)](#-mighty-calendar-alarms) [![Fork of mighty-alarm-clock](https://img.shields.io/badge/fork%20of-mighty--alarm--clock-blue?logo=github)](https://github.com/RapidAppCoder/mighty-alarm-clock)
