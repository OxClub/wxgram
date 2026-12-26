#!/usr/bin/env python3
"""Run from the Telegram source root, after apply_folders.py and apply_extra.py: python3 ../apply_autofolders.py
Creates the Groups, Channels and Bots folders automatically (once per account, only if you have no folders),
with a short message. WyrixFolders.java must be next to this script."""
import sys, pathlib

ROOT = pathlib.Path(".")
HERE = pathlib.Path(__file__).resolve().parent
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

src = HERE / "WyrixFolders.java"
if not src.is_file():
    sys.exit(f"ERROR: {src} not found. Keep WyrixFolders.java next to apply_autofolders.py.")
(JAVA / "ui/WyrixFolders.java").write_text(src.read_text(encoding="utf-8"), encoding="utf-8")
print("copied: WyrixFolders.java")

DA = JAVA / "ui/DialogsActivity.java"
if not DA.is_file():
    sys.exit(f"ERROR: {DA} not found. Run this from the Telegram source folder.")
d = DA.read_text(encoding="utf-8")
if "WyrixFolders.createDefaults" in d:
    print("skip (already applied): DialogsActivity.java")
    sys.exit(0)

start = "    private void wyrixOfferDefaultFolders() {\n"
end = "    private void wyrixCreateDefaultFolders() {\n"
if d.count(start) != 1 or d.count(end) != 1 or d.index(end) < d.index(start):
    sys.exit("ERROR: could not locate the folders method (is apply_folders.py applied?).")
i = d.index(start); j = d.index(end)
new_method = '''    private void wyrixOfferDefaultFolders() {
        try {
            if (onlySelect || folderId != 0 || communityId != 0) {
                return;
            }
            final SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
            if (!prefs.getBoolean("auto_folders", true)) {
                return;
            }
            final String key = "folders_done2_" + getUserConfig().getClientUserId();
            if (prefs.getBoolean(key, false)) {
                return;
            }
            boolean ready = getParentActivity() != null && !isPaused() && !inPreviewMode
                    && getMessagesController().dialogFiltersLoaded && getUserConfig().filtersLoaded;
            if (!ready) {
                if (wyrixOfferTries++ < 120) {
                    AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 3000);
                }
                return;
            }
            prefs.edit().putBoolean(key, true).apply();
            // the list always contains "All chats", which is not a folder of the user's
            if (getMessagesController().getDialogFilters().stream().anyMatch(f -> !f.isDefault())) {
                return;
            }
            WyrixFolders.createDefaults(this);
            android.widget.Toast.makeText(getParentActivity(), "Created Groups, Channels and Bots folders. Change them in Settings > Chat Folders.", android.widget.Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

'''
d = d[:i] + new_method + d[j:]
if "private int wyrixOfferTries;" not in d:
    d = d.replace("    private void wyrixOfferDefaultFolders() {\n", "    private int wyrixOfferTries;\n\n    private void wyrixOfferDefaultFolders() {\n", 1)
hook = "        AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 2500);\n"
if d.count(hook) == 1:
    d = d.replace(hook, "        wyrixOfferTries = 0;\n" + hook)
DA.write_text(d, encoding="utf-8")
print("patched: DialogsActivity.java")
