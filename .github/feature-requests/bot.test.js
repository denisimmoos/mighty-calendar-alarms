// node --test .github/feature-requests/bot.test.js
'use strict';
const test = require('node:test');
const assert = require('node:assert');
const { excerpt, sourceFiles, kindLabels, lastSummary, confirmedIssue, isOk, decide, parseModel, replyBody, conversation, MARKER } = require('./bot.js');

const user = (login, type = 'User') => ({ login, type });
const issue = (extra = {}) => ({ number: 7, state: 'open', title: 'Dark mode', body: 'pls dark mode',
  user: user('alice'), author_association: 'NONE', labels: [], ...extra });
const c = (login, body, assoc = 'NONE', type = 'User') => ({ user: user(login, type), body, author_association: assoc });
const bot = text => c('github-actions[bot]', `${MARKER}\n<!-- summary -->${text}<!-- /summary -->`, 'NONE', 'Bot');

test('OK in the first line', () => {
  for (const t of ['OK', 'ok', 'Ok, thanks!', 'OKAY', '\n\n  OK\nmore', '**OK**', '> OK']) assert.ok(isOk(t), t);
  for (const t of ['Not ok', 'okish', 'No.\nOK', '', 'Okapi']) assert.ok(!isOk(t), t);
});

test('first reply for a new request', () => {
  assert.equal(decide(issue(), []).action, 'first');
});

test('waits while the author has not answered', () => {
  assert.equal(decide(issue(), [bot('x')]).action, 'skip');
  assert.equal(decide(issue(), [bot('x'), c('bob', 'OK')]).action, 'skip'); // others don't count
});

test('OK confirms, clarification asks again', () => {
  assert.equal(decide(issue(), [bot('x'), c('alice', 'OK')]).action, 'confirm');
  assert.equal(decide(issue(), [bot('x'), c('alice', 'No, I mean the widget')]).action, 'again');
  assert.equal(decide(issue(), [bot('x'), c('alice', 'no'), bot('y'), c('alice', 'OK')]).action, 'confirm');
});

test('stops when confirmed, closed, maintainer, or too many rounds', () => {
  assert.equal(decide(issue({ labels: [{ name: 'confirmed' }] }), [bot('x'), c('alice', 'more')]).action, 'skip');
  assert.equal(decide(issue({ state: 'closed' }), []).action, 'skip');
  assert.equal(decide(issue({ author_association: 'OWNER' }), []).action, 'first'); // Denis's own issues too
  assert.equal(decide(issue(), [bot('x'), c('denis', 'I will look', 'OWNER'), c('alice', 'thx')]).action, 'skip');
  assert.equal(decide(issue(), [bot('x'), c('alice', 'no')]).action, 'again');
  assert.equal(decide(issue(), [bot('x'), c('alice', 'no'), bot('y'), c('alice', 'still no')]).action, 'maintainer');
  assert.equal(decide(issue(), [bot('x'), c('alice', 'no'), bot('y'), c('alice', 'OK')]).action, 'confirm');
  assert.equal(decide(issue({ pull_request: {} }), []).action, 'skip');
});

test('model output is parsed and cleaned', () => {
  const s = parseModel('Sure!\n{"feature": true, "want": "I understand that you want to get @all a dark theme", "title": "Minor: Settings: dark theme", "what_happens": "Always light.", "expected": ["a", "b"], "done_when": ["c"]}');
  assert.equal(s.want, 'get @\u200ball a dark theme');
  assert.equal(s.title, 'minor: Settings: dark theme');
  assert.deepEqual(s.expected, ['a', 'b']);
  assert.deepEqual(s.doneWhen, ['c']);
  assert.throws(() => parseModel('no json'));
  assert.throws(() => parseModel('{"want": "github_pat_11ABCDEFGHIJ0123456789"}'));
  const full = parseModel('{"want": "x", "cause": "Not built yet. `CalendarProfile` has no field.", "fix": "New column.", "effort": "medium, about a day"}');
  assert.match(replyBody('first', full), /> \*\*Cause:\*\* Not built yet[\s\S]*> \*\*Fix:\*\* New column\.[\s\S]*> \*\*Effort:\*\* medium, about a day/);
});

test('reply keeps marker and summary for the next round', () => {
  const body = replyBody('first', { want: 'have a dark theme.', title: 'minor: Settings: dark theme', whatHappens: 'Always light.', expected: ['Follows the system'], doneWhen: ['Dark at night'] });
  assert.ok(body.startsWith(MARKER));
  assert.match(body, /How this works/);
  const conv = conversation(issue(), [c('github-actions[bot]', body, 'NONE', 'Bot'), c('alice', 'also AMOLED')]);
  assert.match(conv, /YOUR EARLIER SUMMARY:\n\*\*I understand that you want to\*\* have a dark theme\.[\s\S]*> \*\*Expected:\*\*\n> \* Follows the system/);
  assert.match(conv, /ANSWER FROM THE AUTHOR:\nalso AMOLED/);
  assert.doesNotMatch(conv, /How this works/);
});

test('OK turns the issue into the confirmed version, original kept below', () => {
  const sum = { want: 'have a dark theme.', title: 'minor: Settings: dark theme', whatHappens: 'Always light.', expected: ['Follows the system'], doneWhen: ['Dark at night'] };
  const comments = [c('github-actions[bot]', replyBody('first', { ...sum, title: 'minor: old' }), 'NONE', 'Bot'), c('alice', 'no'),
    c('github-actions[bot]', replyBody('again', sum), 'NONE', 'Bot'), c('alice', 'OK')];
  assert.deepEqual(lastSummary(comments), sum);
  assert.equal(lastSummary([c('mallory', replyBody('first', sum))]), null); // only the bot's comments count
  const out = confirmedIssue(issue(), sum);
  assert.equal(out.title, 'minor: Settings: dark theme');
  assert.match(out.body, /^\*\*What happens:\*\* Always light\./);
  assert.match(out.body, /<details><summary>Original request<\/summary>\n\n\*\*Dark mode\*\*\n\npls dark mode/);
});

test('anything written by an AI is ignored', () => {
  const ai = 'Text\n\n---\n_Generated by [Claude Code](https://claude.ai/code)_';
  assert.equal(decide(issue({ body: ai, author_association: 'OWNER' }), []).action, 'skip');
  assert.equal(decide(issue({ author_association: 'OWNER', user: user('denis') }), [bot('x'), c('denis', 'OK, fixing\n' + ai, 'OWNER')]).action, 'skip');
  assert.equal(decide(issue(), [bot('x'), c('denis', 'Looking at it\n' + ai, 'OWNER'), c('alice', 'OK')]).action, 'confirm');
});

test('major only when the model says so', () => {
  assert.equal(parseModel('{"want": "x", "title": "major: Alarm: silent after reboot"}').title, 'major: Alarm: silent after reboot');
  assert.equal(parseModel('{"want": "x", "title": "Widget: bigger font"}').title, 'minor: Widget: bigger font');
});

test('bug or enhancement decides labels and the steps', () => {
  const bug = parseModel('{"kind": "bug", "want": "x", "title": "major: Alarm: silent after reboot", "steps": ["Restart the phone", "Wait for the alarm"]}');
  assert.deepEqual(kindLabels(bug), ['bug']);
  assert.deepEqual(kindLabels(bug, true), ['bug', 'severity: major']);
  assert.match(replyBody('first', bug), /> Type: bug[\s\S]*> \*\*Steps:\*\*\n> 1\. Restart the phone\n> 2\. Wait for the alarm/);
  const feat = parseModel('{"kind": "enhancement", "want": "x", "title": "Widget: bigger font", "steps": ["ignored"]}');
  assert.deepEqual(kindLabels(feat, true), ['enhancement', 'severity: minor']);
  assert.deepEqual(feat.steps, []);
  assert.equal(parseModel('{"want": "x"}').kind, 'enhancement');
});

test('code excerpts: declarations and lines with a search term', () => {
  const fs = require('node:fs');
  const f = require('node:path').join(require('node:os').tmpdir(), 'Demo.java');
  fs.writeFileSync(f, 'package x;\npublic class Demo {\n    private int mColor = 0;\n    int a = 1 + 2\n    // the accent color\n    public void setColor(int c) {\n        foo();\n    }\n}\n');
  const out = excerpt(f, ['accent'], 1000);
  assert.match(out, /^2: public class Demo \{/m);
  assert.match(out, /^3: private int mColor = 0;/m);
  assert.match(out, /^5: \/\/ the accent color/m);
  assert.match(out, /^6: public void setColor\(int c\) \{/m);
  assert.doesNotMatch(out, /foo\(\)/);
  assert.ok(sourceFiles(require('node:path').join(__dirname, '../../app/src/main/java/com/best/deskclock')).includes('alarms/AlarmStateManager'));
});
