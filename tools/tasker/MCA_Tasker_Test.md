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
