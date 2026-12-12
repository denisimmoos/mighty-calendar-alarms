# MCA Flight Checklist: a pre-flight checklist when a flight alarm rings

When the alarm of a flight in your calendar rings, Tasker shows a checklist pop-up: passport, boarding pass, phone and charger, medications, wallet. **OK** only works once every item is ticked; it closes the checklist.

<img src="flight-checklist-open.jpg" width="240" alt="The checklist over MCA's alarm notification, three of five items ticked, OK still grayed out" /> <img src="flight-checklist-done.jpg" width="240" alt="All five items ticked, OK can be tapped" />

*Left:* a test of the **Flights** profile. At the top, MCA's alarm notification ("Test: ✈️ Flig…", with the snooze buttons +5 / +10 / +20 and Dismiss). Because the alarm rang, MCA started the Tasker task, and Tasker shows the checklist over the app. Three items are ticked, so **OK** is still grayed out.

*Right:* all five items are ticked, so **OK** turns blue. Tapping it closes the checklist; the alarm itself is stopped with Dismiss in the notification or on the alarm screen, as usual.

It is made of a Tasker scene and two tasks:

| File | What it is |
|---|---|
| `preflightcheck.scn.xml` | The scene **preflightcheck**: the checklist with five checkboxes and the OK button |
| `MCA_Flight_Checklist_V2.tsk.xml` | The task **MCA Flight Checklist V2**: shows the scene as a dialog. This is the task MCA starts |
| `MCA_Flight_Checklist_V2_Destroy.tsk.xml` | The task **MCA Flight Checklist V2 Destroy**: closes the scene. The OK button runs it |

The files were made with Tasker 6.8 and use Tasker's new scenes (Scenes V2), so use a current Tasker. They change nothing on the phone and need no internet access.

## 1. Import into Tasker

Copy the three files to the phone (on GitHub: **Download raw file**), then in Tasker:

1. **Scene first:** open the **Scenes** tab, long-press the tab title, choose **Import Scene** and pick `preflightcheck.scn.xml`. Keep its name **preflightcheck**: the task shows the scene by this name.
2. **Tasks:** open the **Tasks** tab, long-press the tab title, choose **Import Task** and pick `MCA_Flight_Checklist_V2_Destroy.tsk.xml`. Do the same for `MCA_Flight_Checklist_V2.tsk.xml`. Keep both names: the OK button runs the Destroy task by its name.
3. Run **MCA Flight Checklist V2** once with the play button: the checklist appears. Tick all five items and tap **OK**.
4. In Tasker, **Preferences > Misc > Allow External Access** must be on, so MCA may start the task.

## 2. A profile for flights in MCA

Flights are found by the flight number in the event title, for example "LX 318 Zurich–London" or "Flight EZY1234":

1. In MCA, tap **+** to create a profile, for example named **Flights**.
2. Choose the calendar with your flights.
3. In **Title filter (regular expression)** enter:

   ```
   \b([A-Z]{2,3})\s?(\d{1,4}[A-Z]?)\b
   ```

   It matches an airline code of 2 or 3 capital letters (`LX`, `EZY`), an optional space and a flight number of 1 to 4 digits with an optional letter (`318`, `1234`, `12A`). Capital letters only, so "lx 318" doesn't match. It can also match other titles with such a code, for example "PR 12": use a calendar or a title prefix that only your flights have if that happens.
4. Set the timing as you like, for example **Ring before the event starts** 3 hours before departure.
5. Scroll down to **Tasker**, switch on **Run a Tasker task**, tap **Pick a Tasker task** and choose **MCA Flight Checklist V2**.
6. Under **When**, pick the alarm that should show the checklist, for example **Before start**. Save.
7. Long press the profile and tap **Test**: the test alarm rings and the checklist appears.

Profiles higher in the list win, so move **Flights** above a general profile that would also match these events (drag the **≡** handle).

## Change the checklist

Open the scene **preflightcheck** in Tasker and edit the texts of the five rows, or add a row: copy a row, give its checkbox a new variable (for example `chk_flight6`) and add it to the condition of the OK button.
