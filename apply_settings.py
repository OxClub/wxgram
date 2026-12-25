#!/usr/bin/env python3
"""Run from the Telegram source root: python3 ../apply_settings.py
Also replaces the Telegram logo on the Android 12+ launch splash screen.
Adds a 'WXGRAM Settings' page (file WyrixSettingsActivity.java next to this script) to the
Settings screen, plus the first working option: Ghost mode / hide typing status."""
import sys, pathlib

ROOT = pathlib.Path(".")
HERE = pathlib.Path(__file__).resolve().parent
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

def read(p):
    if not p.is_file():
        sys.exit(f"ERROR: {p} not found. Run this from the Telegram source folder.")
    return p.read_text(encoding="utf-8")

def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"ERROR: anchor for '{label}' found {text.count(old)} times (expected 1).")
    return text.replace(old, new)

# 1. the settings page itself
page_src = HERE / "WyrixSettingsActivity.java"
page_dst = JAVA / "ui/WyrixSettingsActivity.java"
if not page_src.is_file():
    sys.exit(f"ERROR: {page_src} not found. Keep WyrixSettingsActivity.java next to apply_settings.py.")
page_dst.write_text(page_src.read_text(encoding="utf-8"), encoding="utf-8")
print("copied: WyrixSettingsActivity.java")

# 2. Settings screen: new row + click
SA = JAVA / "ui/SettingsActivity.java"
s = read(SA)
if "WyrixSettingsActivity" in s:
    print("skip (already applied): SettingsActivity.java")
else:
    row_anchor = "        items.add(SettingCell.Factory.of(10, IconBackgroundColors.PURPLE.top, IconBackgroundColors.PURPLE.bottom, R.drawable.settings_language, getString(R.string.SettingsLanguage), LocaleController.getCurrentLanguageName()));\n"
    s = replace_once(s, row_anchor, row_anchor +
        '        items.add(SettingCell.Factory.of(40, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.settings_power, "WXGRAM Settings", "Extra options and features"));\n',
        "settings row")
    click_anchor = "            case 10:\n                presentSettingFragment(new LanguageSelectActivity());\n                break;\n"
    s = replace_once(s, click_anchor, click_anchor +
        "            case 40:\n                presentSettingFragment(new WyrixSettingsActivity());\n                break;\n",
        "settings click")
    SA.write_text(s, encoding="utf-8")
    print("patched: SettingsActivity.java")

# 3. Ghost mode: do not send 'typing...'
MC = JAVA / "messenger/MessagesController.java"
m = read(MC)
if "ghost_typing" in m:
    print("skip (already applied): MessagesController.java")
else:
    sig = "    public boolean sendTyping(long dialogId, long threadMsgId, int action, String emojicon, int classGuid) {\n"
    m = replace_once(m, sig, sig +
        '        if (ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE).getBoolean("ghost_typing", false)) {\n            return false;\n        }\n',
        "sendTyping")
    MC.write_text(m, encoding="utf-8")
    print("patched: MessagesController.java")

# 4. Launch splash (Android 12+): your logo instead of Telegram's
for rel in ("values-v31/styles.xml", "values-night/styles.xml"):
    f = ROOT / "TMessagesProj/src/main/res" / rel
    if not f.is_file():
        print(f"note: {rel} not found, skipping")
        continue
    t = f.read_text(encoding="utf-8")
    if "tg_splash_320" not in t:
        print(f"skip (already applied): {rel}")
        continue
    t = replace_once(t, "@drawable/tg_splash_320", "@mipmap/wyrix_icon_foreground", "splash " + rel)
    f.write_text(t, encoding="utf-8")
    print(f"patched: {rel}")
