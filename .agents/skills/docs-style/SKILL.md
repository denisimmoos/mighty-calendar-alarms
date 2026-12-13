---
name: docs-style
description: >
  How to write user help in Mighty Calendar Alarms with progressive
  disclosure: README, docs/guide pages and in-app texts (hints, Good to
  know). Read before writing or changing any user-facing explanation.
---

# Documentation style: progressive disclosure

Show what most people need first. Hide the rest one tap away. The reader decides how deep to go.

## Three layers

| Layer | Where | Holds |
|---|---|---|
| 1 | README, visible | What the app is, quick start, one line per feature |
| 2 | README, `<details>` under each feature | Up to 5 controls: bold name, then what it does; one image |
| 3 | `docs/guide/<topic>.md` | Formats, variables, examples, edge cases |

- Layer 1 must work alone. A reader who never clicks still gets started.
- A layer 2 section has a `<summary>` that names what is inside, as a blue title image: `python3 tools/readme/make_titles.py <NotoSans-SemiBold.ttf> "Title"` writes `docs/images/titles/<slug>.png` and prints the `<summary>` line (with `alt` = the title). GitHub drops text colors, and math tricks (`$\color{…}$`) show as raw code in the GitHub app, so only an image is blue everywhere.
- A topic gets a layer 3 page when layer 2 would need more than 5 points.
- Every layer 3 page starts with a link back to its README section.

## README layout

1. Title, badges, three sentences on what the app is.
2. Quick start: 3 steps.
3. **Contents**: a table, feature | one line | link to its guide page. Keep the heading `## Contents`: the app links to that anchor.
4. One `###` per feature: one visible line, then `<details>`.
5. Privacy, Common issues (collapsed), Install, License, Credits.

## Controls: bold name, then the action

Inside a `<details>` section and in guide pages, describe each control like this:

```markdown
**Bell**\
Tapping the bell lets the profile ring without sound. The alarm screen still shows, and the phone vibrates. Long pressing the bell keeps it silent until a set time.
```

- The control's name in bold on its own line, as the app shows it. End the line with `\` for a line break.
- Then 2 or 3 short sentences: what tapping it does, what long pressing it does, what the user notices.
- Say where it is when that is not obvious ("In the profile.", "In Settings > Quiet time.").
- At most 5 controls per section.

## Sentences

- One idea per sentence. At most about 15 words.
- No "and … and" chains. No nested clauses.
- Lists at most 5 items. Never nested.
- Never just repeat a button label. Say what happens when you use it.

## In-app texts

- Good to know rows are `InfoPreference`, long help under a field is `InfoTextView` (both in `mighty/help`).
- Write the text as: one short first line, then a blank line (`\n\n`), then the rest. The app shows the first line and a colored **More**; a tap opens the rest.
- First line: at most about 110 characters. The rest: at most 6 short lines, one point per line (`\n`).
- No blank line in a text that must show whole (helper text of an input field, dialogs, texts with their own tap action).
- Steps and examples go to `docs/guide`, not into the app.
- English and German say the same, in the same short form. `InfoTextTest` checks the first lines.

## Check before committing

1. Read only layer 1. Can a new user start?
2. Each `<details>` has at most 5 controls, each a bold name plus its action.
3. Links between README and `docs/guide` work both ways.
4. Anchors that the app or `tools/` link to still exist (`contents`).
