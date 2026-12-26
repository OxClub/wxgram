#!/usr/bin/env python3
"""Run from the Telegram source root, after apply_translate.py: python3 ../apply_privacy.py
Adds "Translate my message" and chat lock / hidden chats."""
import sys, pathlib

ROOT = pathlib.Path(".")
HERE = pathlib.Path(__file__).resolve().parent
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

for name, folder in (("WyrixLock.java", "messenger"), ("WyrixChatTools.java", "ui")):
    src = HERE / name
    if not src.is_file():
        sys.exit(f"ERROR: {src} not found. Keep {name} next to apply_privacy.py.")
    (JAVA / folder / name).write_text(src.read_text(encoding="utf-8"), encoding="utf-8")
    print(f"copied: {name}")

def edit(rel, edits):
    p = JAVA / rel
    if not p.is_file():
        sys.exit(f"ERROR: {p} not found. Run this from the Telegram source folder.")
    s = p.read_text(encoding="utf-8")
    if "WXGRAM privacy" in s:
        print(f"skip (already applied): {p.name}")
        return
    for old, new in edits:
        if s.count(old) != 1:
            sys.exit(f"ERROR: anchor found {s.count(old)} times (expected 1) in {p.name}:\n{old}")
        s = s.replace(old, new)
    p.write_text(s, encoding="utf-8")
    print(f"patched: {p.name}")

M = "org.telegram.messenger.WyrixLock"

edit("ui/ChatActivity.java", [
    ("            updateTranslateItemVisibility();\n            if (currentChat != null && !currentChat.creator",
     "            updateTranslateItemVisibility();\n"
     "            if (currentEncryptedChat == null) { // WXGRAM privacy\n"
     "                headerItem.lazilyAddSubItem(WyrixChatTools.MENU_TRANSLATE_DRAFT, R.drawable.msg_translate, \"Translate my message\");\n"
     "            }\n"
     "            headerItem.lazilyAddSubItem(WyrixChatTools.MENU_PRIVACY, R.drawable.msg_secret, \"Lock or hide chat\");\n"
     "            if (currentChat != null && !currentChat.creator"),
    ("                    topicsPanel.close();\n                }\n                if (id == -1) {\n",
     "                    topicsPanel.close();\n                }\n"
     "                if (WyrixChatTools.onMenu(ChatActivity.this, chatActivityEnterView, id)) {\n"
     "                    return;\n                }\n                if (id == -1) {\n"),
    ("    public void onResume() {\n        super.onResume();\n        wyrixAskAutoTranslate();\n",
     "    public void onResume() {\n        super.onResume();\n        wyrixAskAutoTranslate();\n        WyrixChatTools.onChatResume(this);\n"),
    ("        return fragmentView;\n",
     "        WyrixChatTools.cover(this);\n        return fragmentView;\n"),
])

edit("ui/LaunchActivity.java", [
    ("        super.onStop();\n        GramWalletStorageAuth.onActivityStopped(this);\n",
     f"        super.onStop();\n        {M}.onAppStopped(); // WXGRAM privacy\n        GramWalletStorageAuth.onActivityStopped(this);\n"),
])

edit("ui/DialogsActivity.java", [
    ("    public ArrayList<TLRPC.Dialog> getDialogsArray(int currentAccount, int dialogsType, int folderId, boolean frozen) {\n",
     f'''    // ---- WXGRAM privacy ----
    public ArrayList<TLRPC.Dialog> getDialogsArray(int currentAccount, int dialogsType, int folderId, boolean frozen) {{
        final ArrayList<TLRPC.Dialog> all = wyrixAllDialogsArray(currentAccount, dialogsType, folderId, frozen);
        if ({M}.revealed) {{
            return all;
        }}
        final java.util.Set<String> hidden = {M}.get("hidden", currentAccount);
        if (hidden.isEmpty()) {{
            return all;
        }}
        final ArrayList<TLRPC.Dialog> visible = new ArrayList<>(all);
        visible.removeIf(dialog -> hidden.contains(String.valueOf(dialog.id)));
        return visible;
    }}

    private ArrayList<TLRPC.Dialog> wyrixAllDialogsArray(int currentAccount, int dialogsType, int folderId, boolean frozen) {{
'''),
])

# no notifications for locked or hidden chats, so their text never shows on the lock screen
edit("messenger/NotificationsController.java", [
    ("                MessageObject messageObject = messageObjects.get(a);\n                if (messageObject.messageOwner != null && (messageObject.isImportedForward() ||",
     "                MessageObject messageObject = messageObjects.get(a);\n"
     "                if (WyrixLock.isLocked(currentAccount, messageObject.getDialogId())) { // WXGRAM privacy\n"
     "                    continue;\n                }\n"
     "                if (messageObject.messageOwner != null && (messageObject.isImportedForward() ||"),
    ("                    long original_dialog_id = dialog_id;\n                    long topicId = MessageObject.getTopicId(currentAccount, messageObject.messageOwner, getMessagesController().isForum(messageObject));\n                    if (messageObject.messageOwner.mentioned) {",
     "                    long original_dialog_id = dialog_id;\n"
     "                    if (WyrixLock.isLocked(currentAccount, dialog_id)) {\n                        continue;\n                    }\n"
     "                    long topicId = MessageObject.getTopicId(currentAccount, messageObject.messageOwner, getMessagesController().isForum(messageObject));\n                    if (messageObject.messageOwner.mentioned) {"),
])
