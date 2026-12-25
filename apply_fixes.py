#!/usr/bin/env python3
"""Run from the Telegram source root, after apply_settings.py: python3 ../apply_fixes.py
1. WXGRAM Settings page: fixes the crash when it opens (missing useSimpleActionBar).
2. Folders question: waits until permission dialogs are finished, then asks.
3. Launch splash: dark background that matches your logo."""
import sys, pathlib

ROOT = pathlib.Path(".")
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"
RES = ROOT / "TMessagesProj/src/main/res"

def read(p):
    if not p.is_file():
        sys.exit(f"ERROR: {p} not found. Run this from the Telegram source folder.")
    return p.read_text(encoding="utf-8")

def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"ERROR: anchor for '{label}' found {text.count(old)} times (expected 1).")
    return text.replace(old, new)

# 1. crash fix
W = JAVA / "ui/WyrixSettingsActivity.java"
w = read(W)
if "useSimpleActionBar" in w:
    print("skip (already applied): WyrixSettingsActivity.java")
else:
    anchor = "    @Override\n    protected RecyclerListView getListViewForSimpleGlass() {\n"
    w = replace_once(w, anchor, "    @Override\n    protected boolean useSimpleActionBar() {\n        return true;\n    }\n\n" + anchor, "simple action bar")
    W.write_text(w, encoding="utf-8")
    print("patched: WyrixSettingsActivity.java")

# 2. folders question
DA = JAVA / "ui/DialogsActivity.java"
d = read(DA)
if "wyrixOfferTries" in d:
    print("skip (already applied): DialogsActivity.java")
elif "wyrixOfferDefaultFolders" not in d:
    print("note: folders patch is not in DialogsActivity.java, skipping part 2")
else:
    start = "    private void wyrixOfferDefaultFolders() {\n"
    end = "    private void wyrixCreateDefaultFolders() {\n"
    i = d.index(start); j = d.index(end)
    if d.count(start) != 1 or d.count(end) != 1 or j < i:
        sys.exit("ERROR: could not locate the folders question method.")
    new_method = '''    private int wyrixOfferTries;

    private void wyrixOfferDefaultFolders() {
        try {
            if (onlySelect || folderId != 0 || communityId != 0 || wyrixFolderOfferShowing) {
                return;
            }
            final SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
            final String key = "folders_offered_" + getUserConfig().getClientUserId();
            if (prefs.getBoolean(key, false)) {
                return;
            }
            boolean ready = getParentActivity() != null && !isPaused && !inPreviewMode && !askingForPermissions
                    && getMessagesController().dialogFiltersLoaded && getUserConfig().filtersLoaded;
            if (!ready) {
                if (wyrixOfferTries++ < 40) {
                    AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 3000);
                }
                return;
            }
            if (!getMessagesController().getDialogFilters().isEmpty()) {
                return;
            }
            wyrixFolderOfferShowing = true;
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle("Folders");
            builder.setMessage("Create Groups, Channels and Bots folders for your chats? Folders also appear in your other Telegram apps.");
            builder.setPositiveButton("Create", (dialog, which) -> {
                prefs.edit().putBoolean(key, true).apply();
                wyrixCreateDefaultFolders();
            });
            builder.setNegativeButton("No thanks", (dialog, which) -> prefs.edit().putBoolean(key, true).apply());
            showDialog(builder.create());
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

'''
    d = d[:i] + new_method + d[j:]
    if "private boolean wyrixFolderOfferShowing;" not in d:
        d = replace_once(d, "    // ---- WXGRAM folders ----\n", "    // ---- WXGRAM folders ----\n    private boolean wyrixFolderOfferShowing;\n\n", "flag field")
    if "this::wyrixOfferDefaultFolders, 2500" not in d:
        d = replace_once(d, "    @Override\n    public void onResume() {\n        super.onResume();\n",
                         "    @Override\n    public void onResume() {\n        super.onResume();\n        AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 2500);\n", "onResume")
    DA.write_text(d, encoding="utf-8")
    print("patched: DialogsActivity.java")

# 3. splash background
for rel, old in (("values-v31/styles.xml", "?android:windowBackground"), ("values-night/styles.xml", "#1f2732")):
    f = RES / rel
    if not f.is_file():
        print(f"note: {rel} not found, skipping")
        continue
    t = f.read_text(encoding="utf-8")
    line_old = f'<item name="android:windowSplashScreenBackground">{old}</item>'
    line_new = '<item name="android:windowSplashScreenBackground">@color/wyrix_icon_bg</item>'
    if line_new in t:
        print(f"skip (already applied): {rel}")
        continue
    t = replace_once(t, line_old, line_new, "splash background " + rel)
    f.write_text(t, encoding="utf-8")
    print(f"patched: {rel}")
