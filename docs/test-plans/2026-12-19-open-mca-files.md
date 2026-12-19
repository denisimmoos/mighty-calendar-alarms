# Test plan: tap a .mca file to import the profile (#116)

APK: `MCA-debug-open-mca-files-*.apk`. Installs over the existing debug app and keeps its data. Test in the debug app ("MCA Debug" icon). With both MCA and MCA Debug installed, "Open with" lists both: pick MCA Debug.

1. **#116** In MCA Debug, open a profile > Share profile > Save as file into Downloads.
2. **#116** Open the file in a file manager (Files app). MCA Debug opens (or is offered under "Open with") and asks "Import profile “Name”?". Tap Cancel: nothing is imported, you are back in the file manager.
3. **#116** Open it again and tap Import. The name exists already: Overwrite / Keep both / Cancel shows. Tap Keep both: "Name (2)" is in the Calendar tab.
4. **#116** Profile editor > Share profile > Send, mail or message it to yourself. Tap the attachment: pick MCA Debug under "Open with" if asked. Import works as in step 3.
5. **#116** Open a photo or PDF from the file manager: MCA Debug is not offered. Open any other file without a known type with MCA Debug: "This file is not an MCA profile." shows, nothing is imported.
