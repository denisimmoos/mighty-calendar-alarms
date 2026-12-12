# MCA Daily Quote: an English quote with the alarm

`MCA_Daily_Quote.tsk.xml` is a small task to start from a profile, for example with the wake-up alarm. It fetches a quote from the [API Ninjas](https://api-ninjas.com/api/quotes) quotes API and shows it in a pop-up titled **Daily Quote** with an **OK** button. It changes nothing on the phone and writes nothing to the calendar.

It needs a free API Ninjas key (step 3). The internet access is Tasker's: MCA itself still has no internet permission.

## Install

1. Copy `MCA_Daily_Quote.tsk.xml` to the phone (on GitHub: **Download raw file**).
2. In Tasker, open the **Tasks** tab, long-press the tab title, choose **Import Task** and pick the file.
3. Get a free key by signing up at [api-ninjas.com](https://api-ninjas.com/register); it is shown in your account under **API Key**. In Tasker open the task, tap the action **HTTP Request** and in **Headers** replace `YOUR_API_NINJAS_KEY` with your key. Keep the key to yourself; don't share the task once your key is in it.
4. Run the task once with the play button: the pop-up shows a quote.
5. In MCA, open a profile, switch on **Run a Tasker task**, tap **Pick a Tasker task**, choose **MCA Daily Quote**, pick the alarms under **When** and save (see [Tasker in the main README](../../README.md#tasker)).
