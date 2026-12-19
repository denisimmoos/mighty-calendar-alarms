---
name: github-issues
description: >
  Work through the open GitHub issues of Mighty Calendar Alarms: read them,
  group the ones that can be fixed together, fix them in the order of step 3
  (safety net, silent failures, cleanup, bugs, features) with one commit per
  issue, push after the user's ok, ask before closing, then ask about a debug
  build or release. Also the rules for writing and editing issues, and the
  flow of a new feature from mockup to closed issue.
---

# GitHub issues

"GitHub issues" or "open issues" always means the open ones:
`gh issue list --state open`

## Check, look at or analyse the issues

1. Read every open issue once, with its comments. Read the code it points to.
2. Group the issues that can be fixed together easily (same file, screen or cause).
3. Order. Suggest this order to the user; the user can change it.
   1. Safety net first: issues that make every later change safer (CI, lint, missing tests for code the next fixes touch, e.g. database upgrades), and repo tasks that get harder the longer they wait (e.g. renaming the default branch). They are usually small.
   2. Silent failures: bugs where a planned alarm or signal doesn't ring without warning (all major bugs, and minor bugs with the same effect). Group the ones in the same code path. A refactoring of that code path comes right after its bug fixes, never before.
   3. Mechanical cleanup (imports, removing old Android code): low risk, makes the following diffs smaller.
   4. Other bugs, grouped by screen or area.
   5. Features and the remaining tasks. A feature in the same code as a bug of step 4 may ride along with that bug.
   6. Umbrella issues (collections of findings) last; suggest splitting them into single issues.
   - Bugs: issue type Bug or label `bug`. Features and tasks: everything else.
   - Ride along: very small bugs in the same place as a bigger fix are done in the same pass.
   - Show the order with the groups and ride-alongs before starting.
4. Fix. One commit per issue, also inside a group. Message: `Refs #N: <title without prefix>` and a short body (what was wrong, what changed). Never `Fixes`/`Closes`/`Resolves`: a push to the default branch would close the issue.
5. Verify each issue as in the `emulator-testing` skill.
6. Show the commits and the test result. Push only after the user's ok, to the current branch.
7. Ask whether to close the fixed issues. Close only the ones the user names, each with a comment:
   `gh issue close N --comment "<what changed, commit, how tested, what is left for the user to check on the phone>"`
8. Ask: debug build or release? Then follow the `release` skill.

Answering issues (summary for the author to confirm with OK, guardrails) goes through `.agents/skills/issue-replies`.

## A new feature

1. Summary and mockup first: a short summary of what the feature does and a mockup of every new or changed screen (EN; DE where the text matters). Nothing is built before the user's ok.
2. After the ok: write the feature issue (issue type Feature, rules below), with the summary as it was agreed.
3. Add the mockups to the issue as images: render them as PNG (EN and DE), commit them under `docs/mockups/<feature>/` on `feature/development` (docs-only pushes start no workflow), and embed them in the issue body with their `raw.githubusercontent.com` URL. Never link to claude.ai (artifacts, threads, projects) in issues or comments: those links work only for the user.
4. Build on a work branch (`.agents/skills/branches`), commits `Refs #N: …`. Hand over a debug APK with its test plan (`.agents/skills/release`, `.agents/skills/test-plans`). Changes the user asks for during the phone test go into the same issue.
5. Release after the user's ok (`.agents/skills/release`). When the release is out: comment on the issue (what shipped, version, release link) and close it.

## Writing or editing an issue

- Show the draft first. Edit or file only after ok or yes.
- Title prefix in lowercase: `major:` or `minor:`. Major: a planned alarm or signal doesn't ring, without warning, in a common situation. The user decides in the end.
- Labels: `severity: major` or `severity: minor`, plus `bug` for bugs.
- Issue type Bug, Feature or Task via GraphQL `updateIssueIssueType`, or REST where GraphQL is refused: `gh api -X PATCH repos/{owner}/{repo}/issues/N -f type=Bug`.
- Body short: What happens / Expected / Cause / Fix / Done when. Cause names the file and method. Say what was not verified.
- Write the body to `build/issueN.md`, run `gh issue edit N --body-file …` in a separate call, then delete the file.

## Where only `gh api` (REST) works

Claude cloud sessions refuse `gh issue …` and GraphQL. Use:

- List: `gh api 'repos/{owner}/{repo}/issues?state=open&per_page=100' -q '.[] | select(.pull_request|not) | "\(.number) \(.title)"'`
- Edit body: `gh api -X PATCH repos/{owner}/{repo}/issues/N -F body=@build/issueN.md`
- Close with comment: `gh api repos/{owner}/{repo}/issues/N/comments -f body='…'`, then `gh api -X PATCH repos/{owner}/{repo}/issues/N -f state=closed`
