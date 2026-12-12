# MCA Spruch des Tages: a German quote with the alarm

`MCA_Spruch_des_Tages.tsk.xml` is a small task to start from a profile, for example with the wake-up alarm. It fetches the German "Spruch des Tages" from the RSS feed of [aphorismen.de](https://www.aphorismen.de) and shows it with its author in a pop-up titled **Spruch des Tages** with an **OK** button. It changes nothing on the phone and writes nothing to the calendar.

No key or account is needed. The internet access is Tasker's: MCA itself still has no internet permission.

## Install

1. Copy `MCA_Spruch_des_Tages.tsk.xml` to the phone (on GitHub: **Download raw file**).
2. In Tasker, open the **Tasks** tab, long-press the tab title, choose **Import Task** and pick the file.
3. Run the task once with the play button: the pop-up shows a quote.
4. In MCA, open a profile, switch on **Run a Tasker task**, tap **Pick a Tasker task**, choose **MCA Spruch des Tages**, pick the alarms under **When** and save (see [Tasker in the main README](../../README.md#tasker)).
