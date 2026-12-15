# Wi‑Fi and quiet rules

[← Back to the README](../../README.md#quiet-and-pause)

## The rules

1. **Only ring near a chosen Wi‑Fi** decides if an alarm rings at all.
2. **Vibrate only** and **Flash only near these Wi‑Fi networks** take the sound away near those networks.
3. The bell takes the sound away everywhere. **Global mute** does it for all profiles at once.
4. A snooze always rings again, wherever you are.
5. **Global off** stops every alarm. Only **Test profile** still rings.

## What "near" means

- Connected to the network, or seen in a scan.
- A seen network counts for 30 minutes. Change it in **Settings > Wi‑Fi**.
- Without a recent scan, the alarm waits up to 8 seconds for one.
- The check needs location "All the time".

## Examples

Networks: **Home**, **Home2** (a second router) and **Office**.

**Only ring near Home. Vibrate only near Home2.**

| Where you are | It rings |
|---|---|
| Home only | With sound |
| Home and Home2 in range | Vibration only |
| Office | Not at all |
| Snoozed at home, then in the office | With sound |

**Ring everywhere. Vibrate only near Office.**

| Where you are | It rings |
|---|---|
| Office in range | Vibration only |
| At home | With sound |
| No scan possible | With sound, after up to 8 seconds |

## Pause until a set time

**Long press on a switch or the bell**\
Opens the "Off until" choices: 1 hour, until tomorrow, until Sunday, 1 or 2 weeks, until the end of the month, work weeks, or a date. It turns back on by itself.

<img src="../screenshots/off-until-picker.jpg" width="240" alt="Off until: quick choices, work weeks, date and time" /> <img src="../screenshots/quiet-time.jpg" width="240" alt="Settings: Quiet time" />
