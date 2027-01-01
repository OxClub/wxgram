#!/usr/bin/env python3
"""Run from the Telegram source root, after apply_translate.py: python3 ../apply_privacy.py
Adds "Translate my message", chat lock, hidden chats and the secret space."""
import sys, pathlib, json, zipfile

ROOT = pathlib.Path(".")
HERE = pathlib.Path(__file__).resolve().parent
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

for name, folder in (("WyrixLock.java", "messenger"), ("WyrixChatTools.java", "ui"),
                     ("WyrixKeywords.java", "messenger"), ("WyrixExtras.java", "ui"),
                     ("WyrixAssistantActivity.java", "ui"), ("WyrixStudyActivity.java", "ui"),
                     ("WyrixExportActivity.java", "ui"),
                     ("WyrixThemes.java", "messenger"), ("WyrixThemeActivity.java", "ui")):
    src = HERE / name
    if not src.is_file():
        sys.exit(f"ERROR: {src} not found. Keep {name} next to apply_privacy.py.")
    (JAVA / folder / name).write_text(src.read_text(encoding="utf-8"), encoding="utf-8")
    print(f"copied: {name}")

def install_themes():
    """Unpacks the theme zip that sits next to this script into the app's assets."""
    for path in sorted(HERE.glob("*.zip")):
        with zipfile.ZipFile(path) as z:
            found = [n for n in z.namelist() if n.rsplit("/", 1)[-1] == "themes.json"]
            if not found:
                continue
            base = found[0][:-len("themes.json")]
            themes = json.loads(z.read(found[0]).decode("utf-8"))["themes"]
            out = ROOT / "TMessagesProj/src/main/assets/wyrix_themes"
            out.mkdir(parents=True, exist_ok=True)
            entries = []
            for i, theme in enumerate(themes):
                # plain names: some of the pack's file names are not plain ASCII
                name = f"w{i + 1:03d}.jpg"
                (out / name).write_bytes(z.read(base + theme["wallpaper"]))
                entries.append({"name": theme["name"], "wallpaper": name, "colors": theme["colors"]})
            (out / "themes.json").write_text(json.dumps(entries), encoding="utf-8")
            print(f"themes installed: {len(entries)} from {path.name}")
            return
    sys.exit("ERROR: theme zip not found. Upload WXGRAM_100_Premium_BuiltIn_Themes.zip next to apply_privacy.py.")

install_themes()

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
     "                headerItem.lazilyAddSubItem(WyrixChatTools.MENU_STUDY, R.drawable.msg_openin, \"Study mode\");\n"
     "                headerItem.lazilyAddSubItem(WyrixChatTools.MENU_EXPORT, R.drawable.msg_shareout, \"Export chat\");\n"
     "            }\n"
     "            headerItem.lazilyAddSubItem(WyrixChatTools.MENU_THEMES, R.drawable.msg_theme, \"Themes\");\n"
     "            headerItem.lazilyAddSubItem(WyrixChatTools.MENU_TEXT_COLOR, R.drawable.msg_colors, \"Text colour\");\n"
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
    ("            if (!UserConfig.getInstance(currentAccount).isClientActivated()) {\n                return; // wait until the user has logged in\n",
     "            if (!org.telegram.messenger.WyrixThemes.pickerShown()) {\n                return; // the theme gallery comes first\n            }\n"
     "            if (!UserConfig.getInstance(currentAccount).isClientActivated()) {\n                return; // wait until the user has logged in\n"),
])

edit("ui/DialogsActivity.java", [
    ("        AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 2500);\n",
     "        if (!WyrixThemeActivity.showOnce(this)) {\n"
     "            AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 2500);\n"
     "        }\n"),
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
    ("    public void processNewMessages(ArrayList<MessageObject> messageObjects, boolean isLast, boolean isFcm, CountDownLatch countDownLatch) {\n",
     "    public void processNewMessages(ArrayList<MessageObject> messageObjects, boolean isLast, boolean isFcm, CountDownLatch countDownLatch) {\n"
     "        WyrixKeywords.onNewMessages(currentAccount, messageObjects); // WXGRAM privacy\n"),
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

# locked chats show no message preview in the chat list or in search
edit("ui/Cells/DialogCell.java", [
    ('            if (!TextUtils.isEmpty(customMessage)) {\n                timeString = "";\n',
     f'''            // ---- WXGRAM privacy ----
            final long wyrixId = currentDialogFolderId != 0 && message != null ? message.getDialogId() : currentDialogId;
            if ({M}.isLocked(currentAccount, wyrixId)) {{
                messageString = "Locked chat";
                if (currentDialogFolderId == 0) {{
                    messageNameString = null;
                }}
                typingString = "";
                buttonString = null;
                printingStringType = -1;
                thumbsCount = 0;
                drawForwardIcon = false;
                drawGiftIcon = false;
                currentMessagePaint = Theme.dialogs_messagePrintingPaint[paintIndex];
            }}

            if (!TextUtils.isEmpty(customMessage)) {{
                timeString = "";
'''),
])

# hidden chats are not named in the "Archived chats" row (or the community row)
p = JAVA / "ui/Cells/DialogCell.java"
s = p.read_text(encoding="utf-8")
anchor = "            if (messagesController.isHiddenByUndo(dialog.id)) {\n"
check = (f"            if ({M}.concealed(currentAccount, dialog.id)) {{ // WXGRAM privacy names\n"
         "                continue;\n            }\n")
if "WXGRAM privacy names" not in s:
    if anchor not in s:
        sys.exit("ERROR: name list anchor not found in DialogCell.java")
    p.write_text(s.replace(anchor, check + anchor), encoding="utf-8")
    print("patched: DialogCell.java names")

# keyword filter: cover matching messages; nothing is deleted
edit("ui/Cells/ChatMessageCell.java", [
    ("                                 boolean lastInChatList) {\n        if (attachedToWindow && !frozen) {\n",
     "                                 boolean lastInChatList) {\n"
     "        setForeground(org.telegram.messenger.WyrixKeywords.coverFor(messageObject)); // WXGRAM privacy\n"
     "        if (attachedToWindow && !frozen) {\n"),
])

# long-press "Translate" uses the service chosen in WXGRAM Settings
edit("ui/Components/TranslateAlert2.java", [
    ("        final String method = MessagesController.getInstance(currentAccount).config.translationsManualEnabled.get();\n",
     "        if (!reqSum && reqRichMessage == null) { // WXGRAM privacy\n"
     "            wyrixTranslate();\n            return;\n        }\n\n"
     "        final String method = MessagesController.getInstance(currentAccount).config.translationsManualEnabled.get();\n"),
    ("    public void translate() {\n",
     """    private int wyrixRequest;

    private void wyrixTranslate() {
        final int request = ++wyrixRequest;
        String lang = toLanguage == null ? "en" : toLanguage.split("_")[0];
        if ("nb".equals(lang)) {
            lang = "no";
        }
        final TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
        source.text = reqText == null ? "" : reqText.toString();
        if (reqMessageEntities != null) {
            source.entities = reqMessageEntities;
        }
        org.telegram.messenger.WyrixTranslator.translate(source, normalizeLanguage(lang), (result, rateLimit) -> {
            if (request != wyrixRequest) {
                return;
            }
            if (result != null) {
                firstTranslation = false;
                final TLRPC.TL_textWithEntities text = preprocess(source, result);
                CharSequence translated = SpannableStringBuilder.valueOf(text.text);
                MessageObject.addEntitiesToText(translated, text.entities, false, true, false, false);
                textView.setText(preprocessText(translated));
                adapter.updateMainView(textViewContainer);
            } else if (firstTranslation) {
                dismiss();
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.showBulletin, Bulletin.TYPE_ERROR, LocaleController.getString(R.string.TranslationFailedAlert2));
            } else {
                BulletinFactory.of((FrameLayout) containerView, resourcesProvider).createErrorBulletin(LocaleController.getString(R.string.TranslationFailedAlert2)).show();
                headerView.toLanguageTextView.setText(languageName(toLanguage = prevToLanguage));
                adapter.updateMainView(textViewContainer);
            }
        });
    }

    public void translate() {
"""),
])

# "Voice assistant" in the chat list's three-dot menu (own marker: the file is already patched above)
p = JAVA / "ui/DialogsActivity.java"
s = p.read_text(encoding="utf-8")
if "WyrixAssistantActivity" not in s:
    anchor = "        io.setDimAlpha(0x08);\n\n        final Activity activity = getParentActivity();\n"
    if s.count(anchor) != 1:
        sys.exit("ERROR: options menu anchor not found in DialogsActivity.java")
    p.write_text(s.replace(anchor,
        "        io.setDimAlpha(0x08);\n"
        "        if (communityId == 0) {\n"
        "            io.add(R.drawable.msg_voicechat, \"Voice assistant\", () -> presentFragment(new WyrixAssistantActivity()));\n"
        "            io.add(R.drawable.msg_theme, \"Themes and text colour\", () -> presentFragment(new WyrixThemeActivity()));\n"
        "        }\n\n"
        "        final Activity activity = getParentActivity();\n"), encoding="utf-8")
    print("patched: DialogsActivity.java assistant menu")

edit("ui/ActionBar/Theme.java", [
    ("    public static int getColor(int key, boolean[] isDefault, boolean ignoreAnimation) {\n",
     "    public static int getColor(int key, boolean[] isDefault, boolean ignoreAnimation) {\n"
     "        final SparseIntArray wyrix = org.telegram.messenger.WyrixThemes.colors(currentTheme != null && currentTheme.isDark()); // WXGRAM privacy\n"
     "        if (wyrix != null) {\n"
     "            final int wyrixIndex = wyrix.indexOfKey(key);\n"
     "            if (wyrixIndex >= 0) {\n"
     "                return wyrix.valueAt(wyrixIndex);\n"
     "            }\n"
     "        }\n"),
    ("    public static Drawable getCachedWallpaperNonBlocking() {\n",
     "    public static Drawable getCachedWallpaperNonBlocking() {\n"
     "        final Drawable wyrix = org.telegram.messenger.WyrixThemes.wallpaper();\n"
     "        if (wyrix != null) {\n"
     "            return wyrix;\n"
     "        }\n"),
])

# text colour of one chat: the chat's own colour provider answers first
p = JAVA / "ui/ChatActivity.java"
s = p.read_text(encoding="utf-8")
if "wyrixChatColor" not in s:
    start = s.find("    public class ThemeDelegate implements Theme.ResourcesProvider")
    old = "        public int getColor(int key) {\n"
    at = s.find(old, start)
    if start < 0 or at < 0:
        sys.exit("ERROR: ThemeDelegate.getColor not found in ChatActivity.java")
    at += len(old)
    s = s[:at] + (
        "            if (key == Theme.key_chat_messageTextOut || key == Theme.key_chat_messageTextIn) {\n"
        "                final int wyrixChatColor = org.telegram.messenger.WyrixThemes.chatTextColor(currentAccount, dialog_id, key == Theme.key_chat_messageTextOut);\n"
        "                if (wyrixChatColor != 0) {\n"
        "                    return wyrixChatColor;\n"
        "                }\n"
        "            }\n") + s[at:]
    p.write_text(s, encoding="utf-8")
    print("patched: ChatActivity.java chat text colour")

# Play review login: Telegram's test numbers (99966XYYYY) go to the test servers, where the
# login code is fixed. Every other number uses the normal servers, as before.
edit("ui/LoginActivity.java", [
    ("            if (countryState == COUNTRY_STATE_EMPTY) {\n",
     "            // WXGRAM privacy: review login\n"
     "            final String wyrixNumber = PhoneFormat.stripExceptNumbers(\"\" + codeField.getText() + phoneField.getText());\n"
     "            final boolean wyrixTest = wyrixNumber.length() == 10 && wyrixNumber.startsWith(\"99966\");\n"
     "            if (activityMode == MODE_LOGIN && !BuildVars.DEBUG_VERSION && ConnectionsManager.getInstance(currentAccount).isTestBackend() != wyrixTest) {\n"
     "                ConnectionsManager.getInstance(currentAccount).switchBackend(false);\n"
     "                testBackend = wyrixTest;\n"
     "            }\n"
     "            if (countryState == COUNTRY_STATE_EMPTY) {\n"),
    ("            } else if (countryState == COUNTRY_STATE_INVALID && !BuildVars.DEBUG_VERSION",
     "            } else if (countryState == COUNTRY_STATE_INVALID && !wyrixTest && !BuildVars.DEBUG_VERSION"),
])

# Login codes arrive inside Telegram, so these lines must name Telegram, not this app.
import re
fixed = 0
for f in sorted((ROOT / "TMessagesProj/src/main/res").glob("values*/strings.xml")):
    s = f.read_text(encoding="utf-8")
    new, n = re.subn(r'(<string name="SentAppCode(?:Title|WithPhone)?">)(.*?)(</string>)',
                     lambda m: m.group(1) + m.group(2).replace("WXGRAM", "Telegram") + m.group(3), s, flags=re.S)
    if new != s:
        f.write_text(new, encoding="utf-8")
        fixed += 1
english = (ROOT / "TMessagesProj/src/main/res/values/strings.xml").read_text(encoding="utf-8")
if not re.search(r'name="SentAppCode">[^<]*Telegram', english):
    sys.exit("ERROR: the login code message does not name Telegram")
print(f"login code message names Telegram ({fixed} file(s) changed)")

# Play Store version. Set in build.gradle itself so that it wins over anything in the workflow.
# Change VERSION_NAME for each new release; the version code rises by itself with every build.
import os
VERSION_NAME = "1.0.1"
p = ROOT / "TMessagesProj_App/build.gradle"
s = p.read_text(encoding="utf-8")
code = 8000 + int(os.environ.get("GITHUB_RUN_NUMBER") or 1)  # shown on Play as code * 10 + 1
s, a = re.subn(r"(?m)^(\s*defaultConfig\.versionCode\s*=).*$", rf"\g<1> {code}", s)
s, b = re.subn(r"(?m)^(\s*versionName\s+).*$", rf'\g<1>"{VERSION_NAME}"', s)
if (a, b) != (1, 1):
    sys.exit("ERROR: version lines not found in TMessagesProj_App/build.gradle")
p.write_text(s, encoding="utf-8")
print(f"version {VERSION_NAME}, Play version code {code}1")
