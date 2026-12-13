<!--suppress CheckImageSize -->
# <img width="28" height="28" alt="App icon" src="fastlane/metadata/android/en-US/images/icon.png" /> Mighty Calendar Alarms

[![Latest release](https://img.shields.io/github/v/release/denisimmoos/mighty-calendar-alarms?sort=semver&label=release)](https://github.com/denisimmoos/mighty-calendar-alarms/releases/latest) [![Latest beta](https://img.shields.io/github/v/tag/denisimmoos/mighty-calendar-alarms?include_prereleases&sort=semver&label=beta)](https://github.com/denisimmoos/mighty-calendar-alarms/tags)

**Mighty Calendar Alarms** turns events in your calendar into real, fullscreen alarms. Profiles decide which events ring: each profile watches one calendar and rings for every event whose title (or place, or description) matches its pattern, for example every title that starts with `Alarm:`.
It works with every calendar synced to your phone (Google, Outlook / Microsoft 365, Exchange, CalDAV, ICS links, local calendars). When an alarm rings, a profile can also pop up a [task list](#task-lists) (a checklist with links and files, OK once everything is ticked) or start a [Tasker](#tasker) task. Clock, Timer and Stopwatch are included. The app has no internet permission.

It is a fork of [mighty-alarm-clock](https://github.com/RapidAppCoder/mighty-alarm-clock) (AlarmClock Deluxe by HutterSoft), which itself is a fork of [Clock](https://github.com/BlackyHawky/Clock) by BlackyHawky, based on AOSP Clock.

> [!NOTE]
> **About this project:** this app is entirely vibe coded: it was written with AI. I made it mainly for my own use and have little time for new features or bug fixes. New versions come at my own pace. Anyone who wants to take it further is welcome to fork it.

<p align="center"><img src="docs/screenshots/demo.gif" width="320" alt="Demo: the + button, a profile for existing calendar events, an alarm series, and cloning, deleting and restoring a profile" /></p>

The video (about 4 minutes, demo data) shows the three functions of the **+** button and three examples: a profile for events already in the calendar, an alarm series built from words, and a profile that is cloned, deleted and restored.

## Contents

- [ Mighty Calendar Alarms](#-mighty-calendar-alarms)
  - [Contents](#contents)
  - [🚀 Quick start](#-quick-start)
  - [📅 Calendar alarms](#-calendar-alarms)
    - [Calendar tab](#calendar-tab)
    - [The + button](#the--button)
    - [Profiles](#profiles)
    - [Filters](#filters)
    - [Upcoming alarms and history](#upcoming-alarms-and-history)
    - [When an alarm rings](#when-an-alarm-rings)
    - [One event, several profiles](#one-event-several-profiles)
    - [Off until](#off-until)
    - [Silent](#silent)
    - [Quiet time: all alarms at once](#quiet-time-all-alarms-at-once)
    - [Quiet near a Wi‑Fi](#quiet-near-a-wifi)
    - [How an alarm rings: scenarios](#how-an-alarm-rings-scenarios)
    - [Alarm series](#alarm-series)
    - [Deleted profiles](#deleted-profiles)
    - [Morning agenda and today's alarms](#morning-agenda-and-todays-alarms)
    - [Widgets](#widgets)
    - [Task lists](#task-lists)
    - [Tasker](#tasker)
  - [📆 Calendars](#-calendars)
  - [🌍 Clock, timer and stopwatch](#-clock-timer-and-stopwatch)
  - [🔧 Settings](#-settings)
  - [🤫 Gestures at a glance](#-gestures-at-a-glance)
  - [🔒 Privacy and permissions](#-privacy-and-permissions)
  - [📥 Install](#-install)
  - [🐞 Common issues](#-common-issues)
  - [📜 License](#-license)
  - [🏅 Credits](#-credits)

## 🚀 Quick start

1. Open the **Calendar** tab and tap **+** (or long press the app icon > **Create new profile**).
2. Name the profile, choose a calendar and keep or change the title filter (`^Alarm:` by default). Save.
3. Every matching event in the next 7 to 30 days now rings as a fullscreen alarm.
4. Tap the profile to check its upcoming alarms.

## 📅 Calendar alarms

### Calendar tab
One card per profile: name, alarms in the next days, the next alarm, calendar and filters.

<img src="docs/screenshots/calendar-tab.jpg" width="240" alt="Calendar tab with three profiles" /> <img src="docs/screenshots/profile-actions.jpg" width="240" alt="Long press on a profile: Clone profile and Test profile" />

| Control | What it does |
|---|---|
| Tap a card | [Upcoming alarms and history](#upcoming-alarms-and-history) of the profile |
| Switch | Profile on or off. Long press: [off until](#off-until) a set time |
| Gear on a card | Edit the profile (Delete profile is at the bottom) |
| Long press a card | **Clone profile** (copy with all settings) or **Test profile** (rings right now) |
| **≡** handle | Drag to change the order; the [upper profile wins](#one-event-several-profiles) |
| Sync button (top) | Asks Android to sync the calendars now; spins while a sync runs |
| Gear (top) | [Settings](#-settings) |

### The + button
<img src="docs/screenshots/plus-button.jpg" width="240" alt="Long press on +: Calendar event and Alarm series" />

| Do this | What happens |
|---|---|
| Tap **+** | New profile |
| Long press **+** > **Calendar event** | Your calendar app opens with a new event |
| Long press **+** > **Alarm series** | The [word board](#alarm-series) builds a repeating event and its profile |

### Profiles
The profile editor, from top to bottom:

<img src="docs/screenshots/editor-calendar.jpg" width="240" alt="Profile editor: name, calendar and filters" /> <img src="docs/screenshots/editor-events.jpg" width="240" alt="Profile editor: which events, timing, Wi-Fi, sound" /> <img src="docs/screenshots/editor-snooze.jpg" width="240" alt="Profile editor: ringing and snooze, lock screen" />

| Section | Options |
|---|---|
| Calendar and matching | Calendar (grouped by account), [title, location and description filters](#filters), ignore case, look ahead 7 to 30 days |
| Which events | Skip declined events (on), skip "maybe" events, ring for all-day events at a set time |
| Timing | Ring when the event starts (on by default), ring before it starts (1 min to 30 days), ring a few minutes before it ends (1 to 15 min, for example before the train arrives), also ring when it ends, extend the event when the end alarm is snoozed (not together with ringing before the end), move the event's start when the start alarm is snoozed (only events you organize; not together with ringing before the end) |
| Wi‑Fi | Ring only near a chosen Wi‑Fi (SSID and/or MAC), optionally also when Wi‑Fi is off; **vibrate only and/or flash only near chosen Wi‑Fi networks** (both off by default; near both it vibrates and flashes, see [Quiet near a Wi‑Fi](#quiet-near-a-wifi)) |
| Sound and vibration | Sound, volume as a share of the app's alarm volume, escalation (start quietly), vibration with its pattern (as in Settings > Alarms, or its own) and strength, flashlight; vibrate-only or flash-only |
| Ringing and snooze | Maximum ring time (20 min by default, empty = until dismissed), three snooze lengths (5/10/20 min), maximum snoozes |
| Lock screen | Show title, description and place on the lock screen |
| Task list | A [checklist that pops up](#task-lists) at the chosen alarms (off by default) |
| Tasker | Start a [Tasker task](#tasker) at the chosen alarms (off by default) |

> [!TIP]
> To hear a profile without waiting for an event, long press it on the Calendar tab and tap **Test profile**. The test ignores the Wi‑Fi options and the bell, so you hear the profile's sound, and never changes the calendar.

### Filters
Each profile has a **title**, a **location** and a **description** filter, all [regular expressions](https://developer.android.com/reference/java/util/regex/Pattern). Empty filters are not used, but at least one must be filled in. By default **one** matching filter is enough; with two or more filled in, the switch **All filters must match** appears. The location filter also matches the meeting room booked for an event (Outlook and Exchange list rooms as attendees).

| Title filter | Rings for titles that … | Example |
|---|---|---|
| `^Alarm:` | start with "Alarm:" | `Alarm: Flight to Rome` |
| `⏰` | contain ⏰ anywhere | `Dentist ⏰` |
| `⏰\|Alarm:\|Wecker` | contain any of the three | `Wecker Sport` |
| `(?i)^dentist` | start with "dentist", any case | `DENTIST check-up` |
| `\bgym\b` | contain the word "gym" (not "gymnastics") | `Morning gym` |
| `^(?!.*Cancelled).*Meeting` | contain "Meeting" but not "Cancelled" | `Team Meeting` |
| `Shift (Early\|Late)$` | end with "Shift Early" or "Shift Late" | `Hospital Shift Late` |

> [!NOTE]
> A filter matches **anywhere** in the text unless anchored with `^` (start) or `$` (end). An invalid filter is shown as an error in the editor and never rings.

### Upcoming alarms and history
Tapping a profile lists every alarm in the look-ahead window with time, title, date and place (📍). Switch single alarms off, for example to skip one day. **Tap** an alarm to open its event in your calendar app; **long press** it to give that one alarm its [own task list](#task-lists). The floating **History** button shows what the profile's alarms did: rang, snoozed, dismissed, not answered, missed or skipped (and why).

<img src="docs/screenshots/upcoming-alarms.jpg" width="240" alt="Upcoming alarms of a profile, one switched off" /> <img src="docs/screenshots/history.jpg" width="240" alt="History of a profile" />

### When an alarm rings
A fullscreen alarm with the place, the title, a big **Dismiss** button and the three snooze lengths. With the screen on, it appears as a notification with the same buttons.

<img src="docs/screenshots/alarm-screen.jpg" width="240" alt="Fullscreen alarm with Dismiss and +5, +10, +20" /> <img src="docs/screenshots/notification.jpg" width="240" alt="Alarm notification with snooze buttons" />

Before an alarm rings, the "Upcoming alarm" notification appears, 30 minutes before by default (Settings > Alarms > Notification reminder). Its **Dismiss** button ends all alarms of that event early (before, at the start, before the end and at the end): they don't ring, and the alarm log records it as dismissed early.

> [!NOTE]
> Without a reaction the alarm stops after the profile's maximum ring time; the editor explains each case with examples. Volume and power buttons, flip and shake can snooze or dismiss (Settings > Alarms). With **Snoozing the end alarm extends the event**, the event's end in the calendar moves by the snooze time (never for Outlook, Microsoft 365 or Exchange calendars). With **Snoozing the start alarm moves the event's start**, a snooze past the start moves the event's start to the moment the alarm rings again; the end stays unless the new start passes it, then the event keeps its length (only events you organize, never all-day events, invitations or Outlook calendars).

### One event, several profiles
An event rings only once, with the **first matching profile** in the list. The other profiles show it grayed out with **Rings with profile X**, and a red note on their card says how many events go elsewhere. Drag the profile higher with **≡** or change its filter. If the winning profile stays quiet because of its Wi‑Fi condition, the next matching profile rings instead.

<img src="docs/screenshots/overlap-note.jpg" width="240" alt="Red note on a profile whose events ring with profiles higher up" /> <img src="docs/screenshots/rings-with-other.jpg" width="240" alt="Events that ring with another profile, grayed out" />

### Off until
**Long press a profile's switch** to turn it off until a set time: six quick choices, **1 hour**, **Until tomorrow** (the default, back at 00:00), **Until Sunday** (back Monday 00:00), **1 week**, **2 weeks** and **Until end of month** (back on the 1st, 00:00), or **1 to 5 work weeks** (Monday to Friday, back Saturday 00:00, tap several to add them up), or any **date and time**. The picker shows how many alarms won't ring. The profile switches itself back on, also after a restart; switching it on earlier clears the date.

<img src="docs/screenshots/off-until-picker.jpg" width="240" alt="Turn off until: Until Sunday, work weeks, date and time" /> <img src="docs/screenshots/off-until-card.jpg" width="240" alt="A profile that is off until Monday" />

### Silent
**Tap the bell** below a profile's switch to let its alarms ring **silently**: the alarm screen and notification still show and the phone **vibrates, without sound**, also when the profile has vibration off. Tap again for sound. **Long press the bell** to stay silent until a set time, with the same picker as Off until; the sound comes back by itself and the card says until when. Profiles without sound (vibrate only, flash only, silent ringtone) show a dark crossed-out bell that does nothing.

The silence covers **every alarm of the profile**: at the start, before the start, before the end, at the end, and each snooze. The bell works also when the profile has no alarm yet, so events that arrive later ring silently too.

<img src="docs/screenshots/silent-wifi-cards.jpg" width="240" alt="Profile cards: one silent until Saturday, two quiet near a Wi-Fi" /> <img src="docs/screenshots/silence-sheet.jpg" width="240" alt="Silence until: Until Sunday, work weeks, date and time" />

### Quiet time: all alarms at once
**Settings > Quiet time** has two switches for the alarms of **all profiles**, which work like a profile's bell and switch:
- **Global mute**: every alarm still shows full screen, **without sound**. Choose whether it **vibrates** (the default, also for profiles with vibration off) or stays completely silent.
- **Global off**: **no alarm rings at all**, snoozed ones neither. The alarm log says why, the widget and the alarm lists skip these alarms. A **Test profile** still rings.

**Tap** a switch to turn it on until you switch it off. **Long press** it for an end time, with the same picker as Off until (six quick choices, work weeks, date and time). Each switch has its **own end time** and turns itself off: if Global off ends before Global mute, the alarms ring silently until Global mute ends. The profiles keep their own settings. While either is on, a **red note on the Calendar tab** says so; tap it to open Quiet time. Both are in the backup.

<img src="docs/screenshots/quiet-time.jpg" width="240" alt="Settings: Quiet time with Global mute and Global off" /> <img src="docs/screenshots/quiet-time-sheet.jpg" width="240" alt="Turn all alarms off until: quick choices, work weeks, date and time" /> <img src="docs/screenshots/quiet-time-note.jpg" width="240" alt="Red note on the Calendar tab: all alarms are off until Sunday" />

### Quiet near a Wi‑Fi
In the profile's **Wi‑Fi** section, **Vibrate only near these Wi‑Fi networks** and **Flash only near these Wi‑Fi networks** take the sound away near chosen networks, for example in the office. Both are off by default; pick networks from a list or enter a name or MAC address. Near a vibrate network the alarm vibrates without sound, near a flash network it flashes without sound, near both it vibrates and flashes. Elsewhere it rings as usual.

"Near" means connected to the network or having seen it in a Wi‑Fi scan of the **last 30 minutes** (5 to 120, in **Settings > Wi‑Fi**: with the screen off, Android scans only now and then and can miss a weak network); being connected to another network doesn't count as away. Without a recent scan the alarm asks for one and waits up to 8 seconds before it makes any sound. The profile card says which networks make it quiet. The check needs location **All the time**; without it, the alarms ring as usual.

<img src="docs/screenshots/wifi-sound-editor.jpg" width="240" alt="Profile editor: vibrate only and flash only near chosen Wi-Fi networks" />

### How an alarm rings: scenarios
**The rules.** Each alarm decides when it starts, and again for every snooze:
1. **Only ring near a chosen Wi‑Fi** decides *whether* the first ring happens. Away from those networks the alarm is skipped (the alarm log says why), unless a lower profile matches the event. A snooze always rings again, wherever you are.
2. **Vibrate only / Flash only near …** decide *how* it rings: near one of their networks there is no sound. They never make a skipped alarm ring.
3. **The bell** takes the sound away everywhere; the alarm vibrates, and flashes too near a "Flash only" network.
4. "Near" means connected **or** seen in a scan of the last 30 minutes (Settings > Wi‑Fi). Being connected to one network says nothing about the others: connected to "Home2", "Home" can still be in range. Without a recent scan the alarm asks for one and waits up to 8 seconds; if it still can't tell, it rings with sound and the alarm log says so.

Three Wi‑Fi networks in the examples: **Home** and **Home2** (two routers at home, both often in range) and **Office**.

**Variant A: only ring at home, vibrate on the second router.** *Only ring near* "Home", *Vibrate only near* "Home2".

| Where you are when the alarm starts | It rings |
|---|---|
| Connected to Home, Home2 not in range | With sound |
| Connected to Home, Home2 in range | Vibration, no sound: the quiet option wins |
| Connected to Home2, Home in range | Vibration, no sound |
| Connected to Home2, Home not in range | Not at all |
| In the office | Not at all |
| Snoozed at home, snooze ends in the office | Again, with sound |
| Snoozed, snooze ends near Home2 | Vibration, no sound |

**Variant B: ring everywhere, quiet in the office.** No *Only ring near*; *Vibrate only near* "Office" and/or *Flash only near* "Office".

| Where you are when the alarm starts | It rings |
|---|---|
| Office in range (connected or not) | Vibration, flash, or both, as switched on; no sound |
| At home, Office not in range | With sound |
| Not connected anywhere, no recent scan | With sound after up to 8 seconds; the alarm log says the Wi‑Fi couldn't be checked |
| Snoozed at home, snooze ends in the office | Vibration and/or flash, no sound |

**Variant C: only ring at home, flash in the office.** *Only ring near* "Home", *Flash only near* "Office".

| Where you are when the alarm starts | It rings |
|---|---|
| At home | With sound |
| In the office | Not at all: the flash option only makes an alarm quieter, it never makes a skipped alarm ring |
| Snoozed at home, snooze ends in the office | Flashes, no sound |
| Snoozed at home, snooze ends elsewhere | Again, with sound |

**Always the same, in every variant**

| Setting | It rings |
|---|---|
| Bell on (silent) | Vibration, no sound, wherever you are; near a "Flash only" network it flashes too |
| Profile set to vibrate only or flash only | Always like that; the Wi‑Fi sound options and the bell don't apply |
| [Global mute](#quiet-time-all-alarms-at-once) on | No sound; it vibrates when Global mute is set to vibrate (also if the profile has vibration off), otherwise it is completely silent |
| [Global off](#quiet-time-all-alarms-at-once) on | Not at all, snoozed alarms neither; only a test of a profile rings |
| **Test profile** (long press a profile) | As set in the profile: the test ignores the Wi‑Fi options and the bell |

### Alarm series
Repeating alarms without a calendar app: **long press + > Alarm series** and tap words until the sentence is complete, for example *Every workday at 09:00 for 15 min, forever*. The next dates show as you go. **Create series and profile** adds the event to the chosen calendar and a profile that rings for exactly this title (or for every title with the same start).

<img src="docs/screenshots/series-board.jpg" width="240" alt="Word board: what repeats" /> <img src="docs/screenshots/series-complete.jpg" width="240" alt="A complete series with its next dates" /> <img src="docs/screenshots/series-edit-list.jpg" width="240" alt="Edit an existing series" />

| Part | Choices |
|---|---|
| How often | Every day, workday, one or several weekdays, week, month, year; every 2nd, 3rd or any N; set dates (once or yearly) |
| Day of the month | Every 27th, several days, the last or second-to-last day; first/second/third/fourth/last weekday or workday |
| Time | Time chips or any time, any length, or all day |
| End | Forever, after N times (up to 999), until a date |
| Options | Start date, skipped dates (tap a date in the list), description, location, alarm before the event |

**Edit an existing series…** at the top of the board lists your repeating events by calendar. A series that already began keeps its past: it ends yesterday and the changed series goes on from today.

> [!NOTE]
> Days a month never has (31 April) are not offered. The board warns in red about monthly 29th to 31st (short months are skipped), 29 February (leap years only), times that don't exist when the clocks go forward, and when a profile higher up already rings for the title (with **Use X instead**).

### Deleted profiles
Deleting a profile moves it to **Settings > Deleted profiles**. There it rings nothing but keeps its settings and history, also in backups. Tap it to see its settings with a **Restore** button; long press for **Delete** (permanently) or **Restore**. Restored profiles come back switched off at the end of the list. **Clean up profiles** deletes all of them; at most 50 are kept (1 to 100).

<img src="docs/screenshots/deleted-profiles.jpg" width="240" alt="Deleted profiles: long press shows Delete and Restore" />

### Morning agenda and today's alarms
Every morning (07:00 by default) a quiet notification lists the day's calendar alarms: time, event, room and profile. It comes without sound or vibration, stays until midnight and updates when an alarm rings or is switched off. Alarms that won't ring (profile off, Off until, Global off) are marked, silent ones too; on a day without alarms it says so. **Settings > Morning agenda** sets the time and switches it off; long press the switch to turn it off until a set time.

Tap the notification, or long press the app icon > **Today's alarms**, to see the day's alarms in a window, also the ones that already rang, each with its status (Ringing, Snoozed until …, Dismissed, Missed, Skipped). **Profiles** opens the profile list.

### Widgets
* **Next alarm:** the next calendar alarm that will really ring, with its place. Tap it for a menu: edit the event, disable this alarm, delete the event (only this occurrence of a series), edit or disable the profile, or open the app.
* **Today's alarms:** all calendar alarms of today with their status, past ones in gray. The bell switches between the whole day and only the alarms still to come. Tap an alarm's time for its profile's upcoming alarms (the History for one that has passed), its event to open it in your calendar app; the rest of the widget opens the profile list.
* **Quiet time** (2×1): Global mute and Global off side by side. A tap switches one on or off, **Until… ›** below it opens the same choices as Off until. It follows [Settings > Quiet time](#quiet-time-all-alarms-at-once) and turns back by itself at the end time.

<img src="docs/screenshots/widget-menu.jpg" width="240" alt="Menu after tapping the next alarm widget" />

### Task lists
A profile can show a checklist when its alarm rings, built into the app: no other app needed. The list pops up and stays until every task is ticked; **OK** stays gray until then. **X** closes it at any time and a notification brings it back with your ticks. When a snoozed alarm rings again, an unfinished list comes back. **OK** writes "Task list … done" to the alarm log.

How it works:

1. In **Settings > Task lists**, make a list or change one of the two ready-made ones, **Pre-flight checklist** and **Grocery list**.
2. In a profile, switch on **Show a task list**, pick the list and choose **When** it pops up.
3. When that alarm rings, the list pops up. Tick each task (tap the box or the text) and tap **OK**.

* **Settings > Task lists:** your lists, each with a name and its tasks. Tap a list to edit it (drag **≡** to sort, **X** removes a task, **Test task list** shows the pop-up right away, unsaved changes included, without logging anything), long press it to **Clone** or **Delete** it, **New task list** makes one. Drag a list's **≡** to sort the lists: the profile's list picker shows them in the same order.
* **Links:** web links, email addresses and phone numbers in a task can be tapped in the pop-up. A link opens in the browser, an address opens a new email to it, a number opens the dialer. Below a task with a number or an address are round buttons: red **Call** (the dialer opens with it, nothing is called by itself), blue **SMS** (your messaging app opens with it, nothing is sent by itself), green **WhatsApp** (a chat in WhatsApp, only when it is installed: a plain wa.me link, no WhatsApp code in the app, which stays FOSS), orange **Email** (always there: writes a new email, to the address of the task if it has one) and last a pencil to **edit the contact** (the edit screen of the contact you picked with Add contact; for a typed number, the contacts app lets you add it to a contact or make a new one). A button shows only when an app on your phone can do it. It opens on top of the list: Back brings you back to it, with your ticks. Over the lock screen the phone asks to be unlocked first.
* **Contacts:** **Add contact** in the editor opens your phone's contact picker; the picked name and number become a task, for example *Taxi Central: +41 44 777 77 77, office@example.org*, which you can still edit. The email address comes only with the optional contacts permission, asked once the first time you tap Add contact. In the pop-up the round buttons below it call, text, open WhatsApp, write an email or edit the contact. Without that permission only the picked number is handed over; the task is plain text either way: in the backup and fine on another phone.
* **Files:** the clip next to a task links a file from your phone (a boarding pass PDF, a ticket, a photo; up to 25 MB). The file is copied into the app, so it opens every time, also when the app it came from only lent it. In the pop-up its name is shown under the task; a tap opens it, and Back comes back to the list. In the editor, the clip of a task with a file opens, changes or removes it. Copies are deleted when no list links them any more. They stay on the phone and are **not in backups**, but the links are. After a restore the app copies each file again from where you picked it, if it is still there. If it isn't (another phone, a reinstall), the link stays and shows *file missing* in red: one tap opens the file picker where the file was, and the file you pick goes into the same link.
* **Apps:** **Add app or shortcut** in the editor picks one of your phone's apps (A to Z, with a search field); the task gets its name, and the app's icon stands in place of the clip. In the pop-up a button with the icon, *Open …*, starts the app: **only when you tap it**, never by itself when the list pops up or the alarm rings. Back brings you back to the list, with your ticks. A task has a file or an app, not both. The app is kept by its package name: on a phone without it the task says *app not installed* in red. No permission is needed; the app only sees apps with a launcher icon.
* **App shortcuts:** the **Shortcuts** tab of the same picker opens an app at one spot, for example the Wi-Fi page in Settings, directions in a maps app or one chat. Pick the app, then the spot in the app's own screen; the task gets the shortcut's name. Like an app, it opens **only when you tap** *Open …*. Only shortcuts that apps offer to other apps are listed (the same ones a home screen offers under widgets and shortcuts); the menu you get by long-pressing an icon on the home screen can only be read by the home screen app. A direct-dial shortcut opens the dialer with the number. A shortcut that no app on the phone opens any more says *shortcut not available* in red.
* **Limits:** at most 50 lists, each with at most 50 tasks, in the editor and in an import (fixed limits, no setting). With 50 lists, New task list, Clone and Import say so and make nothing.
* **Import (Click here to import):** a `.txt` file with an optional name on the first line, then one task per line starting with `-`, `–`, `*`, `#`, `·`, `•` or a number (`1.` or `1)`), an indented `App: …` or `Shortcut: …` line under a task brings back its app or shortcut, and optionally `Regex: …` as the last line (without it the list gets `.*`). The file is checked first; a file with any other line, a mark without a task, more than 50 tasks, a regex line that is not the last line, an invalid regex or an App/Shortcut line without its task is not imported, and the message says why. Regex coupling is always off after an import.
* **Export as .txt:** in the list editor; writes the name, one `- task` per line (a task's app or shortcut on an indented `App: …` or `Shortcut: …` line under it) and last `Regex: …` into a file you choose, the same form Import reads (a list of 50 tasks without apps is 52 lines). Import brings the apps and shortcuts back; linked files and picked contacts stay in the app.
* **In a profile:** section **Task list**, switch **Show a task list** (off by default; long press for [Off until](#off-until)), pick the list and choose **When**: before start, at start, before end, at end (only the alarms switched on under Timing).
* **One alarm, its own list:** long press an alarm in a profile's [upcoming alarms](#upcoming-alarms-and-history) and pick a list and when it pops up (only the alarms that event still has). It replaces the profile's list for that alarm only, also when the profile shows no list; the row then says *Task list: … · At start*. **No task list for this alarm** skips the profile's list once, **Like the profile** goes back. It stays with the event when the event is moved (not for repeating events, where it belongs to that one date). Nothing pops up when the alarm or its profile is off, and an alarm that another profile takes over (Wi‑Fi) follows that profile. If the list is deleted, the profile's list counts again.
* **How it pops up:** over the lock screen on top of the alarm screen. On an unlocked phone Android lets an app pop up only with **Display over other apps**; without it the list waits in its notification. The profile shows a note with a button when that permission is missing.
* **Regex coupling:** a list can pop up by itself at every upcoming alarm whose event title its regex finds, in any profile, also for events added later. In the list editor, switch on **Pop up at matching alarms** (off by default; long press for [Off until](#off-until)), enter a **Title regex** (pre-filled with `.*`, every alarm; upper and lower case alike) and choose **When**. Examples: `Flight|Trip` catches *Flight to Berlin* and *Trip to Rome*, `Shopping|Groceries` catches *Shopping Saturday* and *Weekly groceries* (`|` means "or"). Below, **Upcoming matches** lists the alarms it finds while you type (only those in the profiles' upcoming alarms now; five rows show, more scroll), each with *Pops up* or why not.
  * **Lowest priority:** the alarm's own choice (a list, or **No task list for this alarm**, for that alarm only) comes first, then the profile's own list, then the highest list in **Settings > Task lists** whose regex matches (drag **≡** to sort). An overruled match says *Overruled: …*.
  * In a profile's upcoming alarms, a matching alarm says *Task list: Travel checklist · At start · regex Flight|Trip* (blue), or *… regex Flight|Trip overruled* (red). In the long-press picker, **Like the profile** becomes **Automatic: …** when a regex list applies. In **Settings > Task lists** the row shows the regex and how many upcoming alarms it pops up at.
* Task lists (with their regex coupling), each profile's choice and each alarm's own list are in every backup; linked files are not, they stay on the phone.

#### Task list .txt format (export and import)

Export writes this form, and Import reads it, so an exported file always imports again:

```text
Pre-flight checklist
- Passport / ID & Documents
- Boarding Pass & Tickets
- Phone, Charger & Power Bank
- Weather at the destination
  App: org.example.weather
- Wi-Fi off
  Shortcut: intent:#Intent;action=android.settings.WIFI_SETTINGS;end
Regex: Flight|Trip
```

| Line | Meaning |
|---|---|
| First line | The list's name. Optional on import: without it the list gets the file's name. |
| `- task` | One task per line. Import also takes `–`, `*`, `#`, `·`, `•` or a number (`1.`, `1)`) as the mark. Empty lines are skipped. |
| `  App: <package>` | Under a task: the app it opens (package name, for example `org.example.weather`). At most one app or shortcut per task. Export indents it by two spaces. |
| `  Shortcut: intent:…` | Under a task: the app shortcut it opens, as an `intent:` link. |
| `Regex: …` | Always the last line: the regex of the list's regex coupling. Optional on import; without it the list gets `.*`. |

* The whole file is checked before anything is imported. A line that is no task, a mark without text, no tasks or more than 50, a `Regex:` line that is not the last line, an invalid regex, or an `App:`/`Shortcut:` line without its task (or a second one, or one without a package name or `intent:` link) refuses the file, and the message names the line. Nothing is half imported.
* Regex coupling is always off after an import: switch it on in the list editor.
* Linked files and picked contacts are not in the text: they stay in the app (contacts also in the backup, files only on the phone).

<img src="docs/screenshots/task-list-popup.jpg" width="240" alt="Task list pop-up: OK stays gray until every task is ticked" /> <img src="docs/screenshots/task-lists.jpg" width="240" alt="Settings: Task lists" /> <img src="docs/screenshots/task-list-profile.jpg" width="240" alt="Profile: Task list section" />

<img src="docs/screenshots/task-list-apps-popup.jpg" width="240" alt="Pop-up: Open buttons of linked apps and a Wi-Fi shortcut, one app not installed" /> <img src="docs/screenshots/task-list-apps-editor.jpg" width="240" alt="Editor: tasks with linked apps, a shortcut and Add app or shortcut" />

<img src="docs/screenshots/task-list-regex-editor.jpg" width="240" alt="Task list editor: regex coupling with upcoming matches" /> <img src="docs/screenshots/task-list-regex-profile.jpg" width="240" alt="Upcoming alarms: task list by regex, and an overruled one" /> <img src="docs/screenshots/task-list-regex-lists.jpg" width="240" alt="Settings: Task lists with regex and upcoming count" />

### Tasker
[Tasker](https://tasker.joaoapps.com) is the Swiss army knife of Android automation: for more than a decade it has turned phones into exactly what their owners want, with thousands of actions, plugins and a friendly community behind it. Together with Mighty Calendar Alarms your calendar can do more than ring: a profile starts one of your Tasker tasks when its alarm rings, and hands over the event's details. Tasker is optional and not part of this app; without it the section only links to Tasker's website and its switch is grayed out.

Some ideas:
* **Wake-up routine:** with the morning alarm, turn on the bedroom lights, start the coffee machine and read out today's first meeting.
* **Meeting mode:** at the start of a meeting, set the phone to Do Not Disturb, and give the sound back at its end.
* **Leave on time:** before an event with a place, open the navigation to `%mca_location`.
* **Focus time:** at the start of a "Deep work" block, mute the team chat and start a focus playlist.
* **Quote of the day:** show a quote when the alarm rings, with the ready-made tasks **MCA Daily Quote** or **MCA Spruch des Tages**.
* **Checklists:** no Tasker needed: [task lists](#task-lists) are built in.

Set it up in the profile's **Tasker** section, the last one:

1. Install Tasker and, in Tasker, turn on **Preferences > Misc > Allow External Access**.
2. Create a task in Tasker (only tasks can be started, not Tasker profiles). To try it first, import the example task [`tools/tasker/MCA_Tasker_Test.tsk.xml`](tools/tasker/MCA_Tasker_Test.md): it shows every value MCA hands over in a pop-up with an **OK** button. Two more ready-made tasks show a quote of the day when the alarm rings: **MCA Daily Quote** (English, needs a free API key) and **MCA Spruch des Tages** (German); see [tools/tasker](tools/tasker/README.md).
3. In the profile, switch on **Run a Tasker task** and allow MCA to start Tasker tasks when Android asks.
4. Tap **Pick a Tasker task** and choose the task from Tasker's list.
5. Under **When**, pick the alarms that start it: **Before start**, **At start**, **Before end**, **At end**. Only the alarms switched on under Timing can be picked.
6. If you like, also **Also run when I snooze** and **Also run when a snoozed alarm rings again**. Both are off, like every Tasker option.
7. Save, then long press the profile and tap **Test profile**: a test alarm starts the task right away.

The task only starts when the alarm really rings: never when the profile is off or paused, Global off is on, or a Wi‑Fi rule keeps the alarm quiet. A long press on the switch turns the task off until a set time, like every switch. The alarm log says when a task was started, or why not (Tasker missing, no permission, Tasker switched off, external access off); the section shows the same and a button that helps.

<img src="docs/screenshots/tasker-section.jpg" width="240" alt="Profile editor: the Tasker section with a task, two alarms and the snooze options" /> <img src="docs/screenshots/tasker-missing.jpg" width="240" alt="Profile editor without Tasker: grayed out switch and a link to Tasker's website" />

The task gets these local variables (all text; empty when unknown):

| Variable | Value |
|---|---|
| `%mca_trigger` | What happened: `before_start`, `start`, `before_end`, `end`, `snooze`, `snooze_ring` or `test` |
| `%mca_alarm` | Which alarm it is: `before_start`, `start`, `before_end` or `end` (also for a snooze) |
| `%mca_title` | Event title |
| `%mca_location` | Place or meeting room |
| `%mca_description` | Event description |
| `%mca_start`, `%mca_end` | Start and end in seconds since 1970, like Tasker's `%TIMES` |
| `%mca_start_text`, `%mca_end_text` | The same as local time, for example `08:00` (empty for all-day events) |
| `%mca_all_day` | `true` or `false` |
| `%mca_calendar` | Calendar name |
| `%mca_profile` | Profile name |
| `%mca_snooze_count` | How often this alarm was snoozed so far |
| `%mca_snooze_minutes` | The snooze length just picked (only for `snooze`) |
| `%mca_test` | `true` for a profile test |

## 📆 Calendars

The app reads Android's calendar storage, so every calendar that an account or app syncs to the phone can be used:

| Calendar | How it gets onto the phone | App may change events? |
|---|---|---|
| Google | Google account in Android settings | Yes |
| Outlook / Microsoft 365 / Outlook.com | Outlook app with **Sync calendars** on | Only **Delete event**, never extended or moved |
| Exchange (company server) | Exchange account or the phone's mail app | Only **Delete event**, never extended or moved |
| CalDAV (Nextcloud, iCloud, Fastmail …) | [DAVx⁵](https://www.davx5.com/) | Yes |
| ICS link | [ICSx⁵](https://icsx5.bitfire.at/) | No, read-only |
| On this phone | Your calendar app | Yes |

Changing events is needed only for **Snoozing the end alarm extends the event**, **Snoozing the start alarm moves the event's start** and **Delete event** in the widget menu.

<details>
<summary><b>Using Outlook / Microsoft 365 calendars</b></summary>

**With the Outlook app (recommended)**
1. Install [Microsoft Outlook](https://play.google.com/store/apps/details?id=com.microsoft.office.outlook) and sign in.
2. Tap your **profile picture** (top left) > **gear** (bottom left) > **Calendar** > switch on **Sync calendars**, and allow calendar access. In older versions: **Settings** > your account under **Mail accounts** > **Sync calendars**.
3. After a minute the Outlook calendars appear in your calendar app and in the profile's calendar list.

Keep Outlook installed and signed in, and set its battery use to **Unrestricted**. If **Sync calendars** is missing on a work account, your IT switched it off ([Microsoft's help page](https://support.microsoft.com/en-us/outlook/how-do-i-sync-my-outlook-calendar-to-the-default-calendar-app-s)).

**With an ICS link (read-only)**
1. In [Outlook on the web](https://outlook.office.com/calendar/): **Settings > Calendar > Shared calendars > Publish a calendar**, choose **Can view all details**, copy the **ICS** link.
2. In [ICSx⁵](https://f-droid.org/packages/at.bitfire.icsdroid/) tap **+** and paste it, then pick that calendar in a profile.

New events arrive at ICSx⁵'s sync interval. DAVx⁵ can't connect to Microsoft 365, because Microsoft offers no CalDAV.
</details>

## 🌍 Clock, timer and stopwatch

<img src="docs/screenshots/clock-tab.jpg" width="240" alt="Clock tab with globe and cities" /> <img src="docs/screenshots/timer-disk.jpg" width="240" alt="Disk timer" /> <img src="docs/screenshots/stopwatch.jpg" width="240" alt="Stopwatch with laps" />

* **Clock:** digital or analog clock with the next alarm, a rotatable globe with day and night, and world cities (long press a city to add a note).
* **Timer:** several timers, typed on a keypad. The view button next to the trash can switches all timers between ring, digital countdown and **disk** (a 60-minute face: drag the handle to set the time, long press the disk to reset). Under the disk, **1 min** / **5 min** signals beep or vibrate while the Timer tab is open, counting minutes left or since start.
* **Stopwatch:** several named stopwatches with laps.

> [!NOTE]
> In the disk view the screen stays on while a timer runs and for 5 seconds after the last one ended. Defaults for new timers are in Settings > Timers > Timer view.

## 🔧 Settings

<img src="docs/screenshots/settings.jpg" width="240" alt="Settings" /> <img src="docs/screenshots/settings-calendars.jpg" width="240" alt="Settings: Calendars" /> <img src="docs/screenshots/alarm-log.jpg" width="240" alt="Alarm log" />

| Entry | What is in it |
|---|---|
| Alarm log | Device statistics, then everything that happened to all calendar alarms, newest first, including how each was snoozed or dismissed (button, notification, volume or power button, flip, shake); kept 30 days (1 to 365); optionally every calendar check |
| Alarms | The app's alarm volume (profiles ring at a share of it), alarm screen, button and gesture actions |
| Backup & Restore | Back up to / restore from a ZIP file, automatic backup to a folder (every 6 to 48 h) |
| Calendars | Sync interval (5 min to 24 h, 1 h by default), default calendar for new profiles and series, how long finished series are listed |
| Clock | Clock style, time zone, globe on or off |
| Deleted profiles | [Deleted profiles](#deleted-profiles) and how many are kept |
| Interface | Light, dark or system theme, AMOLED, accent color, font, language (English, German) |
| Morning agenda | The [morning notification](#morning-agenda-and-todays-alarms) with today's alarms: on or off (also until a set time) and its time (07:00 by default) |
| Permissions management | [Permissions](#-privacy-and-permissions) and their status |
| Quiet time | [Global mute and Global off](#quiet-time-all-alarms-at-once) for all alarms, until switched off or until a set time |
| Stopwatch, Timers | Stopwatch font and volume buttons; timer style, sound, sorting and [timer view](#-clock-timer-and-stopwatch) |
| Task lists | [Task lists](#task-lists) that pop up when an alarm rings, at most 50 lists of 50 tasks, regex coupling to upcoming alarms, apps and app shortcuts to open, export and import as a text file |
| Wi‑Fi | How long a network seen in a scan counts as in range for the Wi‑Fi options of the profiles (30 minutes, 5 to 120) |
| Widgets | Look of the analog, digital, vertical and next alarm [widgets](#widgets) |

> [!IMPORTANT]
> Every backup holds **everything**: profiles (also deleted and paused ones), their order, all settings, the alarm log, custom sounds, stopwatches and statistics. Older backups still import.

<img src="docs/screenshots/backup-restore.jpg" width="240" alt="Backup and Restore" />

## 🤫 Gestures at a glance

| Where | Gesture | Result |
|---|---|---|
| Calendar tab, **+** | Long press | **Calendar event** or **Alarm series** |
| Profile card | Long press | **Clone profile** or **Test profile** |
| Profile switch | Long press | [Off until](#off-until) |
| Bell on a profile card | Tap / long press | Ring [silently](#silent), or silently until a set time |
| Settings > Quiet time, a switch | Tap / long press | [Global mute or Global off](#quiet-time-all-alarms-at-once), or until a set time |
| Red Quiet time note, Calendar tab | Tap | Opens Settings > Quiet time |
| **≡** handle | Drag | Order of the profiles |
| Deleted profile | Long press | **Delete** or **Restore** |
| Next alarm widget | Tap | [Widget menu](#widgets) |
| Today's alarms widget, bell | Tap | Whole day or only the alarms still to come |
| Quiet time widget | Tap / **Until… ›** | Global mute or Global off on or off, or until a set time |
| Settings > Morning agenda, switch | Long press | Morning agenda off until a set time |
| App icon | Long press | New profile, Today's alarms, New series, New timer, Start stopwatch |
| Clock tab, a city | Long press | Add a note to the city |
| Timer, **+1:00** | Long press | Change how much time it adds |
| Timer disk | Drag the handle / long press | Set the time / reset |
| Stopwatch name | Long press | Rename or delete |
| Sound picker, **+** | Long press | Add all sounds of a folder |
| Any icon button | Long press | Shows what it does |

## 🔒 Privacy and permissions

**The app has no internet permission** and never connects to any server. It reads the calendars stored on the phone; syncing them with Google, Outlook, CalDAV or an ICS link is done by your accounts and their apps. The app only asks Android to sync, at the interval in Settings > Calendars and when you tap the sync button.

<img src="docs/screenshots/permissions.jpg" width="240" alt="Permissions management" />

| Permission | Used for |
|---|---|
| Calendar (read) | Finding the events that match your profiles |
| Calendar (write) | Only **extend on snooze**, **move start on snooze** and **Delete event**; asked when you first use one. Guests are notified by your calendar, as when you edit the event yourself |
| Location, all the time | Only the **Wi‑Fi condition** and vibrate / flash only near a Wi‑Fi (Android shows Wi‑Fi names only to apps with location access); no location is stored. Listed once a profile uses it |
| Display over other apps | Only **task lists**: lets a list pop up on an unlocked phone; optional, without it the list waits in its notification |
| Read contacts | Only **Add contact** in task lists: adds the picked contact's email address to the task; optional, asked once the first time you tap Add contact |
| Run Tasker tasks | Only the optional **Tasker** section of a profile; asked when you switch it on |
| Sync statistics | Only for the spinning sync button |
| Notifications, full screen, alarms, battery | Ringing on time, also on the lock screen |

**Task lists and Tasker ask only for themselves.** *Display over other apps* is needed only for task lists, and only so a list can pop up on an unlocked phone; nothing else in the app uses it. *Run Tasker tasks* is needed only for the Tasker section. Without them everything else works as before. *Read contacts* is used only by Add contact, for the email address of the contact you pick. Links, contacts and files work without it: a link opens in its app, a call opens the dialer, Android's contact picker hands over only the one number you pick, and a linked file is a copy you picked in Android's file picker, shared read only with the app that opens it.

## 📥 Install

Download the signed APK (`MightyCalendarAlarms-v<version>.apk`) from the [latest release](https://github.com/denisimmoos/mighty-calendar-alarms/releases/latest) and open it on your phone. Betas with the newest features come first, as pre-releases: find them under [Tags](https://github.com/denisimmoos/mighty-calendar-alarms/tags). Updates install over the previous version and keep your profiles. Application ID: `redpantyhose.claude.mightycalendaralarm` (debug builds add `.debug`); it installs next to the original Clock app.

## 🐞 Common issues

* **Alarms late or missing:** turn off battery optimization for the app (Settings > Permissions management).
* **Calendar missing from the list:** its account or app doesn't sync it to the phone. See [Calendars](#-calendars).
* **Changes by others arrive late:** tap the sync button, or set a shorter sync interval in Settings > Calendars. In deep sleep Android may hold a sync back.
* **No fullscreen alarm on Android 14+:** some phones (for example HyperOS) revoke "Full screen notification". Allow it again in the app's permission settings.

## 📜 License

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

Mighty Calendar Alarms is licensed under the **GNU General Public License v3.0**. Any modified version must be released under the same license with its full source code.
See [LICENSE](LICENSE). As it is based on **AOSP Clock**, which uses the Apache License 2.0, the [Apache 2.0](LICENSE-Apache-2.0) license file is included too.

## 🏅 Credits
* [mighty-alarm-clock](https://github.com/RapidAppCoder/mighty-alarm-clock) (AlarmClock Deluxe) by HutterSoft, the direct base of this app
* [Clock](https://github.com/BlackyHawky/Clock) by BlackyHawky and its contributors, the base of AlarmClock Deluxe
* Code references from [LineageOS](https://github.com/LineageOS/android_packages_apps_DeskClock) and [crDroid](https://github.com/crdroidandroid/android_packages_apps_DeskClock)
* Translations of the original app by the community via [Weblate](https://translate.codeberg.org/projects/clock/)

---

[![Latest release](https://img.shields.io/github/v/release/denisimmoos/mighty-calendar-alarms?sort=semver&label=release)](https://github.com/denisimmoos/mighty-calendar-alarms/releases/latest) [![Latest beta](https://img.shields.io/github/v/tag/denisimmoos/mighty-calendar-alarms?include_prereleases&sort=semver&label=beta)](https://github.com/denisimmoos/mighty-calendar-alarms/tags) [![Tests](https://img.shields.io/github/actions/workflow/status/denisimmoos/mighty-calendar-alarms/tests.yml?branch=main&label=tests)](https://github.com/denisimmoos/mighty-calendar-alarms/actions/workflows/tests.yml) [![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue)](https://github.com/denisimmoos/mighty-calendar-alarms/blob/main/LICENSE) [![Android 8+](https://img.shields.io/badge/Android-8%2B-3DDC84?logo=android&logoColor=white)](#-install) [![Architectures: arm64, armv7, x86, x86_64](https://img.shields.io/badge/arch-arm64%20%7C%20armv7%20%7C%20x86%20%7C%20x86__64-3DDC84)](#-install) [![Downloads](https://img.shields.io/github/downloads/denisimmoos/mighty-calendar-alarms/total?label=downloads)](https://github.com/denisimmoos/mighty-calendar-alarms/releases) [![No internet permission](https://img.shields.io/badge/internet%20permission-none-brightgreen)](#-privacy-and-permissions) [![Vibe coded](https://img.shields.io/badge/vibe%20coded-with%20AI-blueviolet)](#-mighty-calendar-alarms) [![Meetings missed: 0](https://img.shields.io/badge/meetings%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Wedding anniversaries missed: 0](https://img.shields.io/badge/wedding%20anniversaries%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Birthdays missed: 0](https://img.shields.io/badge/birthdays%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Doctor's appointments missed: 0](https://img.shields.io/badge/doctor%27s%20appointments%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Garbage day missed: 0](https://img.shields.io/badge/garbage%20day%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Trains missed: 0](https://img.shields.io/badge/trains%20missed-0-brightgreen)](#-mighty-calendar-alarms) [![Partner annoyed by alarm: yes](https://img.shields.io/badge/partner%20annoyed%20by%20alarm-yes-orange)](#-mighty-calendar-alarms) [![Swiss level punctuality: achieved](https://img.shields.io/badge/Swiss%20level%20punctuality-achieved-D52B1E)](#-mighty-calendar-alarms) [![Cuckoo clock: replaced](https://img.shields.io/badge/cuckoo%20clock-replaced-8B5A2B)](#-mighty-calendar-alarms)
