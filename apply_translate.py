#!/usr/bin/env python3
"""Run from the Telegram source root (after apply_settings.py): python3 ../apply_translate.py
Auto-translate chats for users without Premium, using the client-side translator that already
ships in the app (TranslateAlert2.alternativeTranslate). Opt-in, never used for secret chats.
Premium accounts and channels with auto-translation keep Telegram's own behaviour."""
import sys, pathlib

ROOT = pathlib.Path(".")
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

def edit(rel, edits):
    p = JAVA / rel
    if not p.is_file():
        sys.exit(f"ERROR: {p} not found. Run this from the Telegram source folder.")
    s = p.read_text(encoding="utf-8")
    if "wyrixClientTranslate" in s:
        print(f"skip (already applied): {p.name}")
        return
    for old, new, count in edits:
        if s.count(old) != count:
            sys.exit(f"ERROR: anchor found {s.count(old)} times (expected {count}) in {p.name}:\n{old}")
        s = s.replace(old, new)
    p.write_text(s, encoding="utf-8")
    print(f"patched: {p.name}")

HERE = pathlib.Path(__file__).resolve().parent
for name in ("WyrixTranslator.java", "TranslationEntities.java"):
    helper_src = HERE / name
    if not helper_src.is_file():
        sys.exit(f"ERROR: {helper_src} not found. Keep {name} next to apply_translate.py.")
    (JAVA / "messenger" / name).write_text(helper_src.read_text(encoding="utf-8"), encoding="utf-8")
    print(f"copied: {name}")

# translator library used by Nekogram
gradle = ROOT / "TMessagesProj/build.gradle"
g = gradle.read_text(encoding="utf-8")
if "app.nekogram.translator" not in g:
    anchor = "    implementation 'com.google.mlkit:language-id:"
    if g.count(anchor) != 1:
        sys.exit("ERROR: dependency anchor not found in TMessagesProj/build.gradle")
    g = g.replace(anchor, "    implementation 'app.nekogram.translator:translator:2.1.0'\n    implementation 'com.squareup.okhttp3:okhttp:5.5.1'\n" + anchor)
    gradle.write_text(g, encoding="utf-8")
    print("patched: build.gradle")
rules = ROOT / "TMessagesProj/proguard-rules.pro"
r = rules.read_text(encoding="utf-8")
if "app.nekogram.translator" not in r:
    rules.write_text(r + "\n-keep class app.nekogram.translator.** { *; }\n-dontwarn app.nekogram.translator.**\n", encoding="utf-8")
    print("patched: proguard-rules.pro")

helpers = '''    // ---- WXGRAM translate ----
    private static boolean wyrixAutoTranslate() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wyrix", android.content.Context.MODE_PRIVATE).getBoolean("auto_translate", false);
    }

    /** True when this chat must be translated on the client, not by Telegram's server. */
    public boolean wyrixClientTranslate(long dialogId) {
        if (!wyrixAutoTranslate() || DialogObject.isEncryptedDialog(dialogId) || getUserConfig().isPremium()) {
            return false;
        }
        final TLRPC.Chat chat = getMessagesController().getChat(-dialogId);
        return chat == null || !chat.autotranslation;
    }
    // ---- end WXGRAM translate ----

    public boolean isFeatureAvailable(long dialogId) {
'''

edit("messenger/TranslateController.java", [
    ("    public boolean isFeatureAvailable(long dialogId) {\n", helpers, 1),
    ("return isChatTranslateEnabled() && UserConfig.getInstance(currentAccount).isPremium();",
     "return isChatTranslateEnabled() && (UserConfig.getInstance(currentAccount).isPremium() || wyrixAutoTranslate());", 1),
    ("            UserConfig.getInstance(currentAccount).isPremium() ||\n",
     "            UserConfig.getInstance(currentAccount).isPremium() ||\n            wyrixAutoTranslate() && !DialogObject.isEncryptedDialog(dialogId) ||\n", 1),
    # on by default for every chat detected as foreign; the user can still switch one chat off
    ("translatingDialogs.get(dialogId, isChatAutoTranslated(dialogId));",
     "translatingDialogs.get(dialogId, isChatAutoTranslated(dialogId) || wyrixClientTranslate(dialogId) && isDialogTranslatable(dialogId));", 1),
    # polls, rich articles and summaries only exist as Telegram server calls: leave them alone
    ("        if (isTranslateDialogHidden(dialogId)) {\n            return;\n        }\n\n        final String language",
     "        if (isTranslateDialogHidden(dialogId)) {\n            return;\n        }\n\n"
     "        if (wyrixClientTranslate(dialogId) && (messageObject.type == MessageObject.TYPE_POLL || messageObject.type == MessageObject.TYPE_ARTICLE || messageObject.messageOwner.summarizedOpen)) {\n"
     "            return;\n        }\n\n        final String language", 1),
    # like Nekogram: every message is its own request, run in parallel, formatting kept
    ("        PendingTranslation pendingTranslation;\n        synchronized (this) {\n",
     '''        if (wyrixClientTranslate(dialogId)) {
            wyrixTranslate(message, source, language, isTranscription, loadingTranslations, callback);
            return;
        }

        PendingTranslation pendingTranslation;
        synchronized (this) {
''', 1),
    ("    private void pushToTranslate(\n",
     '''    private final HashSet<String> wyrixBusy = new HashSet<>();
    private final HashMap<String, Long> wyrixFailed = new HashMap<>();
    private final HashMap<Long, ArrayList<MessageObject>> wyrixWaiting = new HashMap<>();
    private long wyrixLastError;

    private void wyrixTranslate(MessageObject message, TLRPC.TL_textWithEntities source, String language, boolean isTranscription,
                                Set<Integer> loading, Utilities.Callback4<Boolean, Integer, TLRPC.TL_textWithEntities, String> callback) {
        final int id = message.getId();
        final String key = message.getDialogId() + "_" + id + "_" + language + "_" + source.text.hashCode();
        final Long failed = wyrixFailed.get(key);
        if (failed != null && System.currentTimeMillis() - failed < 60_000 || !wyrixBusy.add(key)) {
            return;
        }
        loading.add(id);
        org.telegram.messenger.WyrixTranslator.translate(source, language, (result, rateLimit) -> {
            wyrixBusy.remove(key);
            loading.remove(id);
            if (result != null) {
                wyrixFailed.remove(key);
                callback.run(isTranscription, id, result, language);
                return;
            }
            // one failed message must not switch off the whole chat
            wyrixFailed.put(key, System.currentTimeMillis());
            NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.messageTranslated, message);
            if (System.currentTimeMillis() - wyrixLastError > 30_000) {
                wyrixLastError = System.currentTimeMillis();
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.showBulletin, Bulletin.TYPE_ERROR, getString(rateLimit ? R.string.TranslationFailedAlert1 : R.string.TranslationFailedAlert2));
            }
        });
    }

    private void pushToTranslate(
''', 1),
    # translate every loaded message, not only the ones on screen
    ("        if (!isFeatureAvailable(dialogId)) {\n            return;\n        }\n\n        if (!keepReply && messageObject.replyMessageObject != null) {",
     "        if (wyrixClientTranslate(dialogId)) {\n            onScreen = true;\n        }\n\n"
     "        if (!isFeatureAvailable(dialogId)) {\n            return;\n        }\n\n        if (!keepReply && messageObject.replyMessageObject != null) {", 1),
    # remember messages loaded before the chat's language was known
    ("        if (!isTranslatingDialog(dialogId)) {\n            checkLanguage(messageObject);\n",
     '''        if (!isTranslatingDialog(dialogId)) {
            if (wyrixClientTranslate(dialogId)) {
                ArrayList<MessageObject> waiting = wyrixWaiting.get(dialogId);
                if (waiting == null) wyrixWaiting.put(dialogId, waiting = new ArrayList<>());
                if (waiting.size() < 200) waiting.add(messageObject);
            }
            checkLanguage(messageObject);
''', 1),
    # redraw messages already on screen once the chat's language is detected
    ("                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogIsTranslatable, dialogId);\n",
     "                NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogIsTranslatable, dialogId);\n"
     "                if (wyrixClientTranslate(dialogId) && isTranslatingDialog(dialogId)) {\n"
     "                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.dialogTranslate, dialogId, true);\n"
     "                    final ArrayList<MessageObject> waiting = wyrixWaiting.remove(dialogId);\n"
     "                    if (waiting != null) {\n"
     "                        for (MessageObject waitingMessage : waiting) {\n"
     "                            checkTranslation(waitingMessage, true);\n"
     "                        }\n"
     "                    }\n"
     "                }\n", 1),
])

edit("ui/ChatActivity.java", [
    ("if (getUserConfig().isPremium() || currentChat != null && currentChat.autotranslation) {\n                    getMessagesController().getTranslateController().toggleTranslatingDialog(getDialogId());",
     "if (getUserConfig().isPremium() || currentChat != null && currentChat.autotranslation || getMessagesController().getTranslateController().wyrixClientTranslate(getDialogId())) { // WXGRAM translate\n                    getMessagesController().getTranslateController().toggleTranslatingDialog(getDialogId());", 1),
])

# the bar's right-hand button opens the language menu instead of just closing the bar
edit("ui/Components/TranslateButton.java", [
    ("if (UserConfig.getInstance(currentAccount).isPremium() || chat != null && chat.autotranslation) {\n                onMenuClick();",
     "if (UserConfig.getInstance(currentAccount).isPremium() || chat != null && chat.autotranslation || MessagesController.getInstance(currentAccount).getTranslateController().wyrixClientTranslate(dialogId)) {\n                onMenuClick();", 1),
    ("menuView.setImageResource(UserConfig.getInstance(currentAccount).isPremium() || chat != null && chat.autotranslation ?",
     "menuView.setImageResource(UserConfig.getInstance(currentAccount).isPremium() || chat != null && chat.autotranslation || MessagesController.getInstance(currentAccount).getTranslateController().wyrixClientTranslate(dialogId) ?", 1),
])

# the translator library and OkHttp require compileSdk 37 (Nekogram uses 37 too).
# targetSdk and minSdk stay as they are. Gradle downloads the missing SDK platform itself.
for module in ("TMessagesProj", "TMessagesProj_App"):
    f = ROOT / module / "build.gradle"
    t = f.read_text(encoding="utf-8")
    if "compileSdk 37" in t:
        print(f"skip (already applied): {module} compileSdk")
        continue
    if t.count("compileSdk 36") != 1:
        sys.exit(f"ERROR: 'compileSdk 36' not found once in {module}/build.gradle")
    f.write_text(t.replace("compileSdk 36", "compileSdk 37"), encoding="utf-8")
    print(f"patched: {module} compileSdk 37")
