---
name: github-issues
description: >
  Work through the open GitHub issues of Mighty Calendar Alarms: read them,
  group the ones that can be fixed together, fix by severity with one commit per
  issue, push after the user's ok, ask before closing, then ask about a debug
  build or release. Also the rules for writing and editing issues.
---

# GitHub issues

"GitHub issues" or "open issues" always means the open ones:
`gh issue list --repo denisimmoos/mighty-calendar-alarms --state open`

## Check, look at or analyse the issues

1. Read every open issue once, with its comments. Read the code it points to.
2. Group the issues that can be fixed together easily (same file, screen or cause). Show the groups and the order to the user.
3. Bug first. Suggest to the user to fix bugs before implementing features:
   - Bugs: issue type Bug or label `bug`. Features and tasks: everything else.
   - Order: major bugs, minor bugs, then features and tasks (major before minor).
   - Ride along: for every bigger fix, check whether smaller bugs can be fixed in the same place (same file, screen or cause). Very small fixes (a few lines) are done in the same pass, right after the bigger fix, but each in its own commit (`Refs #N: …`).
   - Within each step, groups before single issues.
   - Show this order, with the ride-alongs, as a suggestion. The user can change it, for example to take a small feature along with a bug in the same file.
4. Fix. One commit per issue, also inside a group. Message: `Refs #N: <title without prefix>` and a short body (what was wrong, what changed). Never `Fixes`/`Closes`/`Resolves`: a push to the default branch would close the issue.
5. Verify each issue as in the `emulator-testing` skill.
6. Show the commits and the test result. Push only after the user's ok, to the current branch.
7. Ask whether to close the fixed issues. Close only the ones the user names, each with a comment:
   `gh issue close N --comment "<what changed, commit, how tested, what is left for the user to check on the phone>"`
8. Ask: debug build or release? Then follow the `release` skill.

## Writing or editing an issue

- Show the draft first. Edit or file only after ok or yes.
- Title prefix in lowercase: `major:` or `minor:`. Major: a planned alarm or signal doesn't ring, without warning, in a common situation. The user decides in the end.
- Labels: `severity: major` or `severity: minor`, plus `bug` for bugs.
- Issue type Bug, Feature or Task via GraphQL `updateIssueIssueType`.
- Body short: What happens / Expected / Cause / Fix / Done when. Cause names the file and method. Say what was not verified.
- Write the body to `build/issueN.md`, run `gh issue edit N --body-file …` in a separate call, then delete the file.
- Close an issue only when the user says so, always with a comment.
