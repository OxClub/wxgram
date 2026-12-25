#!/usr/bin/env python3
import sys, pathlib

ROOT = pathlib.Path(".")
DIALOGS = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java"
if not DIALOGS.is_file():
    sys.exit(f"ERROR: {DIALOGS} not found. Run this from the Telegram source folder.")

src = DIALOGS.read_text(encoding="utf-8")
if "wyrixUpdateHeaderTitle" in src:
    print("skip (already applied): DialogsActivity.java")
    sys.exit(0)

def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"ERROR: anchor for '{label}' found {text.count(old)} times (expected 1).")
    return text.replace(old, new)

src = replace_once(
    src,
    "ssb.setSpan(new ImageSpan(logoDrawable), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);",
    "// WXGRAM: show the app name as text instead of Telegram's logo image",
    "header text")

src = replace_once(
    src,
    "                    updateUnreadOnlyBanner(tab.id, true);\n",
    "                    updateUnreadOnlyBanner(tab.id, true);\n                    wyrixUpdateHeaderTitle(tab.id);\n",
    "tab tap")
src = replace_once(
    src,
    "                                    filterTabsView.selectTabWithId(viewPages[0].selectedType, 1.0f);\n",
    "                                    filterTabsView.selectTabWithId(viewPages[0].selectedType, 1.0f);\n                                    wyrixUpdateHeaderTitle(viewPages[0].selectedType);\n",
    "swipe end")

methods = '''    // ---- WXGRAM folders ----
    private void wyrixUpdateHeaderTitle(int tabId) {
        try {
            if (actionBar == null || viewPages == null || onlySelect || folderId != 0 || communityId != 0 || searchIsShowed) {
                return;
            }
            ArrayList<MessagesController.DialogFilter> filters = getMessagesController().getDialogFilters();
            SpannableStringBuilder title;
            if (filters.size() > 1 && tabId >= 0 && tabId < filters.size() && !filters.get(tabId).isDefault()) {
                title = new SpannableStringBuilder(filters.get(tabId).name);
            } else {
                title = new SpannableStringBuilder(getString(R.string.AppName));
            }
            actionBar.setTitle(title, statusDrawable);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void wyrixOfferDefaultFolders() {
        try {
            if (onlySelect || folderId != 0 || communityId != 0 || inPreviewMode || getParentActivity() == null) {
                return;
            }
            if (!getMessagesController().dialogFiltersLoaded || !getUserConfig().filtersLoaded || !getMessagesController().getDialogFilters().isEmpty()) {
                return;
            }
            final SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
            final String key = "folders_offered_" + getUserConfig().getClientUserId();
            if (prefs.getBoolean(key, false)) {
                return;
            }
            prefs.edit().putBoolean(key, true).apply();
            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
            builder.setTitle("Folders");
            builder.setMessage("Create Groups, Channels and Bots folders for your chats? Folders also appear in your other Telegram apps.");
            builder.setPositiveButton("Create", (dialog, which) -> wyrixCreateDefaultFolders());
            builder.setNegativeButton("No thanks", null);
            showDialog(builder.create());
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private void wyrixCreateDefaultFolders() {
        wyrixCreateFolder("Groups", MessagesController.DIALOG_FILTER_FLAG_GROUPS, false);
        wyrixCreateFolder("Channels", MessagesController.DIALOG_FILTER_FLAG_CHANNELS, false);
        wyrixCreateFolder("Bots", MessagesController.DIALOG_FILTER_FLAG_BOTS, true);
    }

    private void wyrixCreateFolder(String name, int flags, boolean last) {
        MessagesController.DialogFilter filter = new MessagesController.DialogFilter();
        filter.id = 2;
        while (getMessagesController().dialogFiltersById.get(filter.id) != null) {
            filter.id++;
        }
        filter.name = name;
        filter.flags = flags;
        filter.color = -1;
        filter.pendingUnreadCount = filter.unreadCount = -1;
        FilterCreateActivity.saveFilterToServer(filter, flags, name, filter.entities, false, -1, filter.alwaysShow, filter.neverShow, filter.pinnedDialogs, true, false, true, true, false, this, () -> {
            if (last) {
                getMessagesController().loadRemoteFilters(true);
            }
        });
    }
    // ---- end WXGRAM folders ----

'''
sig = "    private void updateFilterTabs(boolean force, boolean animated) {\n"
src = replace_once(src, sig, methods + sig + "        wyrixOfferDefaultFolders();\n        wyrixUpdateHeaderTitle(viewPages != null && viewPages[0] != null ? viewPages[0].selectedType : 0);\n", "updateFilterTabs")

DIALOGS.write_text(src, encoding="utf-8")
print("patched: DialogsActivity.java")
