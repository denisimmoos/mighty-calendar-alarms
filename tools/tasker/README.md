# Tasker tasks

Tasks for [Tasker](https://tasker.joaoapps.com/): **MCA Issues** (below), and for the profile option "Run a Tasker task" the example **[MCA Tasker Test](#mca-tasker-test-check-the-tasker-setup)** and two quote tasks, **[MCA Daily Quote and MCA Spruch des Tages](#mca-daily-quote-and-mca-spruch-des-tages-a-quote-with-the-alarm)**.

# MCA Issues: Tasker task for GitHub issues

`MCA_Issues.tsk.xml` is a [Tasker](https://tasker.joaoapps.com/) task for Android. It checks the open GitHub issues of this repository and shows a pop-up when there is something new:

- issues that have no comment yet (shown on every check until they get one), and
- issues that got a new comment since the last check, and
- issues where the author hasn't answered our summary for 14 days (shown as "no answer 14 days" until the reminder, and later the closing comment, is posted).

It leaves out issues that `.agents/skills/issue-replies` skips anyway: issues with the label `needs-maintainer`, `confirmed` or `malicious`, issues the repo owner opened with a Claude Code footer (written by a Claude thread) and issues opened by a bot. To take an issue off the list, add the label `needs-maintainer`.

The pop-up lists the issues. Tap an issue to see its text (scrollable), then **Open** to open it on GitHub or **Claude** to ask Claude Code: that opens Claude Code with a prompt to answer the issue following [`.agents/skills/issue-replies`](../../.agents/skills/issue-replies/SKILL.md). Claude shows the draft reply first and posts it only after your OK. With more than three issues, the third button opens the list of all open issues on GitHub.

To take an issue off the list: tap it, then **Open**, and on GitHub add the label `needs-maintainer` (**Labels** on the issue). The next run leaves it out. Remove the label to get it back on the list.

The task contains no credentials. It reads the public GitHub API without signing in (`https://api.github.com/repos/denisimmoos/mighty-calendar-alarms/issues`), which allows 60 requests per hour, far more than an hourly check needs. It stores only the time of the last check, in the Tasker global variable `%MCA_LAST`. The first check looks back 7 days.

## Install

1. Copy `MCA_Issues.tsk.xml` to the phone (download it from GitHub with the **Download raw file** button).
2. In Tasker, open the **Tasks** tab, long-press the tab title, choose **Import Task** and pick the file.
3. Run the task **MCA Issues** once with the play button to test it. If there is nothing new, nothing is shown.
4. For **Claude**, the Claude app must be installed and signed in.

## Run it every hour

Tasker runs a task on a schedule through a profile with a time context:

1. Open the **Profiles** tab and tap **+**.
2. Choose **Time**. Set **From** 00:00 and **To** 23:59, then tap **Repeat** and set **Every 1 Hours**.
3. Go back and pick the task **MCA Issues**.

The profile now starts the task every hour while Tasker is enabled. To stop it, switch the profile off or delete it. Set another time window (for example 08:00 to 20:00) to check only during the day.

To change the repository or branch, edit the first two lines of the action **Check GitHub issues** (`repo` and `branch`).

# MCA Tasker Test: check the Tasker setup

`MCA_Tasker_Test.tsk.xml` is a small example task for the profile option **Run a Tasker task** (see [Tasker in the main README](../../README.md#tasker)). It does one thing: it shows a pop-up titled **MCA Tasker test** with every `%mca_` variable the app hands over, and an **OK** button to close it. It changes nothing on the phone.

Its intention is to test the setup before you build your own task: if the pop-up appears when the alarm rings, Tasker's external access, the permission and the profile's **When** choices all work, and you see the real values your task will get. A variable that the app leaves empty shows as its own name (for example `%mca_snooze_minutes` outside a snooze), because Tasker shows unset variables that way.

## Install and try

1. Copy `MCA_Tasker_Test.tsk.xml` to the phone (on GitHub: **Download raw file**).
2. In Tasker, open the **Tasks** tab, long-press the tab title, choose **Import Task** and pick the file.
3. In Tasker, turn on **Preferences > Misc > Allow External Access**.
4. In MCA, open a profile, switch on **Run a Tasker task**, tap **Pick a Tasker task** and choose **MCA Tasker Test**. Pick at least one alarm under **When** and save.
5. Long press the profile and tap **Test**: the test alarm rings and the pop-up shows `trigger: test`.

Then replace it with your own task; the variables are the same.

# MCA Daily Quote and MCA Spruch des Tages: a quote with the alarm

Two small tasks to start from a profile, for example with the wake-up alarm. Each fetches a quote from the internet and shows it in a pop-up with an **OK** button. They change nothing on the phone and write nothing to the calendar.

| File | Task | Quote |
|---|---|---|
| `MCA_Daily_Quote.tsk.xml` | **MCA Daily Quote** | An English quote from the [API Ninjas](https://api-ninjas.com/api/quotes) quotes API. Needs a free API key (see below). |
| `MCA_Spruch_des_Tages.tsk.xml` | **MCA Spruch des Tages** | The German "Spruch des Tages" from the RSS feed of [aphorismen.de](https://www.aphorismen.de). No key needed. |

The internet access is Tasker's: MCA itself still has no internet permission.

## Install

1. Copy the file to the phone (on GitHub: **Download raw file**).
2. In Tasker, open the **Tasks** tab, long-press the tab title, choose **Import Task** and pick the file.
3. Only for **MCA Daily Quote**: get a free key by signing up at [api-ninjas.com](https://api-ninjas.com/register); it is shown in your account under **API Key**. In Tasker open the task, tap the action **HTTP Request** and in **Headers** replace `YOUR_API_NINJAS_KEY` with your key. Keep the key to yourself; don't share the task once your key is in it.
4. Run the task once with the play button: the pop-up shows a quote.
5. In MCA, open a profile, switch on **Run a Tasker task**, tap **Pick a Tasker task**, choose the task, pick the alarms under **When** and save.
