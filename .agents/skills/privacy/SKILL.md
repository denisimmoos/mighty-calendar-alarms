---
name: privacy
description: >
  No personal information ever goes into this repository or onto GitHub:
  skills, AGENTS.md, code, commits, issues, comments, docs, test plans,
  release notes, images. Read before every commit, issue or comment, and
  every change to a skill.
---

# Privacy

The repository and everything on its GitHub page are public. Personal information of the user, the maintainer or anyone else never goes there.

## What counts as personal

- Names (first names and surnames), email addresses, postal addresses, phone numbers.
- The owner's real Wi-Fi names (SSID) and MAC addresses, real calendar names, real event titles and meeting rooms, real places and home towns.
- Device names, account names, local paths with a user name (`/home/<name>`, `/Users/<name>`, `C:\Users\<name>`).
- Dates of personal decisions tied to a person ("X decided on ...").
- Passwords, tokens, keys, keystores and their passwords (never, see `AGENTS.md`).

## The one exception

The maintainer's first name, Denis, is allowed in the public issue reply texts of `.agents/skills/issue-replies` ("Denis will look at your issue ..."), so the replies stay personal. Nowhere else, and never the surname.

## What to write instead

- People: "the user", "the maintainer", "the repo owner"; for GitHub checks use `author_association` (OWNER), not a login.
- Repo in commands: `repos/{owner}/{repo}` (`gh` fills it in inside the clone).
- Demo data, as in `.agents/skills/readme-screenshots`: Wi-Fi "Home Wi-Fi", "Office"; calendars "Personal", "Work"; events "Alarm: Dentist", "Stand-up"; place "Local Time".
- Paths relative to the repo root.

## Check before every commit, issue or comment

1. Read the diff or the text once for the items above.
2. Grep the diff for names, `@`, home paths, SSIDs and MACs (`([0-9A-F]{2}:){5}`) you know from the conversation.
3. Images: no real names or email addresses; pixelate any that slip in.
4. Something found: remove it before committing. Already pushed: tell the user; never rewrite history without the user's ok.

This applies to skills too: a new rule from the user goes into a skill without the user's name and without who decided it.
