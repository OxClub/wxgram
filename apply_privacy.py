#!/usr/bin/env python3
"""Run from the Telegram source root, after apply_translate.py: python3 ../apply_privacy.py
Adds "Translate my message", chat lock, hidden chats and the secret space."""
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
    public void wyrixCloseSearch() {{
        if (actionBar != null) {{
            actionBar.closeSearchField(true);
        }}
    }}

    public ArrayList<TLRPC.Dialog> getDialogsArray(int currentAccount, int dialogsType, int folderId, boolean frozen) {{
        final ArrayList<TLRPC.Dialog> all = wyrixAllDialogsArray(currentAccount, dialogsType, folderId, frozen);
        if ({M}.revealed) {{
            return all;
        }}
        if ({M}.space) {{
            // secret space: the main list holds only hidden chats, including archived ones
            if (frozen) {{
                return all;
            }}
            final ArrayList<TLRPC.Dialog> secret = new ArrayList<>();
            if (folderId == 0) {{
                for (TLRPC.Dialog dialog : AccountInstance.getInstance(currentAccount).getMessagesController().getAllDialogs()) {{
                    if ({M}.isHidden(currentAccount, dialog.id)) {{
                        secret.add(dialog);
                    }}
                }}
            }}
            return secret;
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
    # the PIN typed in chat search opens the secret space and is not passed on to search
    ("                String text = editText.getText().toString();\n                if (!text.isEmpty() || (searchViewPager != null",
     "                String text = editText.getText().toString();\n"
     "                if (!onlySelect && initialDialogsType == DIALOGS_TYPE_DEFAULT && WyrixChatTools.onSearchText(DialogsActivity.this, text)) {\n"
     "                    return;\n                }\n"
     "                if (!text.isEmpty() || (searchViewPager != null"),
])

# hidden chats stay out of search results and the frequent contacts row
edit("ui/Adapters/DialogsSearchAdapter.java", [
    ("    private boolean filter(Object obj) {\n",
     f'''    // ---- WXGRAM privacy ----
    private boolean wyrixConcealed(Object obj) {{
        long id = 0;
        if (obj instanceof TLRPC.User) {{
            id = ((TLRPC.User) obj).id;
        }} else if (obj instanceof TLRPC.Chat) {{
            id = -((TLRPC.Chat) obj).id;
        }} else if (obj instanceof TLRPC.EncryptedChat) {{
            id = org.telegram.messenger.DialogObject.makeEncryptedDialogId(((TLRPC.EncryptedChat) obj).id);
        }}
        return id != 0 && {M}.concealed(currentAccount, id);
    }}

    private static java.util.ArrayList<TLRPC.TL_topPeer> wyrixHints(int currentAccount) {{
        java.util.ArrayList<TLRPC.TL_topPeer> list = new java.util.ArrayList<>(MediaDataController.getInstance(currentAccount).hints);
        list.removeIf(peer -> {M}.concealed(currentAccount, MessageObject.getPeerId(peer.peer)));
        return list;
    }}

    private boolean filter(Object obj) {{
        if (wyrixConcealed(obj)) {{
            return false;
        }}
'''),
    ("            TLRPC.TL_topPeer peer = MediaDataController.getInstance(currentAccount).hints.get(position);\n",
     "            TLRPC.TL_topPeer peer = wyrixHints(currentAccount).get(position);\n"),
    ("            return MediaDataController.getInstance(currentAccount).hints.size();\n",
     "            return wyrixHints(currentAccount).size();\n"),
    ("        return !searchWas && !MediaDataController.getInstance(currentAccount).hints.isEmpty() && ",
     "        return !searchWas && !wyrixHints(currentAccount).isEmpty() && "),
    ("                            searchResultMessages.add(msg);\n",
     f"                            if ({M}.concealed(currentAccount, MessageObject.getDialogId(message))) {{\n"
     "                                continue;\n                            }\n"
     "                            searchResultMessages.add(msg);\n"),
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
