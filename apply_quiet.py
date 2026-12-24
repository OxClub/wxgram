#!/usr/bin/env python3
"""Run from the Telegram source root: python3 ../apply_quiet.py
Quiet Hours and Snooze: notifications stay silent while quiet (WyrixQuiet.java next to this script)."""
import sys, pathlib

ROOT = pathlib.Path(".")
HERE = pathlib.Path(__file__).resolve().parent
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"ERROR: anchor for '{label}' found {text.count(old)} times (expected 1).")
    return text.replace(old, new)

helper = HERE / "WyrixQuiet.java"
if not helper.is_file():
    sys.exit(f"ERROR: {helper} not found. Keep WyrixQuiet.java next to apply_quiet.py.")
(JAVA / "messenger/WyrixQuiet.java").write_text(helper.read_text(encoding="utf-8"), encoding="utf-8")
print("copied: WyrixQuiet.java")

NC = JAVA / "messenger/NotificationsController.java"
if not NC.is_file():
    sys.exit(f"ERROR: {NC} not found. Run this from the Telegram source folder.")
s = NC.read_text(encoding="utf-8")
if "WyrixQuiet" in s:
    print("skip (already applied): NotificationsController.java")
else:
    sig = "    private void showOrUpdateNotification(boolean notifyAboutLast) {\n"
    s = replace_once(s, sig, sig + "        if (WyrixQuiet.isQuiet()) {\n            notifyAboutLast = false;\n        }\n", "showOrUpdateNotification")
    chat = "    private void playInChatSound() {\n        if (!inChatSoundEnabled || MediaController.getInstance().isRecordingAudio()) {\n            return;\n        }\n"
    s = replace_once(s, chat, "    private void playInChatSound() {\n        if (!inChatSoundEnabled || WyrixQuiet.isQuiet() || MediaController.getInstance().isRecordingAudio()) {\n            return;\n        }\n", "in-chat sound")
    NC.write_text(s, encoding="utf-8")
    print("patched: NotificationsController.java")
