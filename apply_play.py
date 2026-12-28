# WXGRAM: Play Store permission fixes. Run from the Telegram source folder, after all other patches.
import re, sys
from pathlib import Path

ROOT = Path("TMessagesProj")
LOGIN = ROOT / "src/main/java/org/telegram/ui/LoginActivity.java"
REMOVE = ("READ_CALL_LOG", "CALL_PHONE", "READ_PHONE_STATE", "READ_PHONE_NUMBERS",
          "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "WRITE_SMS", "WRITE_CALL_LOG",
          "REQUEST_INSTALL_PACKAGES")

manifests = [ROOT / "src/main/AndroidManifest.xml", *ROOT.glob("config/*/AndroidManifest*.xml")]
for p in manifests:
    s = p.read_text(encoding="utf-8")
    for name in REMOVE:
        s = re.sub(r'[ \t]*<uses-permission android:name="android\.permission\.%s"\s*/>[ \t]*\n' % name, "", s)
        if re.search(r'<uses-permission[^>]*android\.permission\.%s"' % name, s):
            sys.exit(f"ERROR: could not remove {name} from {p}")
    p.write_text(s, encoding="utf-8")

# Without the phone permissions, login must not ask for them or offer flash calls
s = LOGIN.read_text(encoding="utf-8")
if "WXGRAM play" not in s:
    def sub(old, new, count):
        global s
        if s.count(old) != count:
            sys.exit(f"ERROR: anchor found {s.count(old)} times (expected {count}): {old}")
        s = s.replace(old, new)
    for name, count in (("READ_PHONE_STATE", 2), ("CALL_PHONE", 2), ("READ_CALL_LOG", 2), ("READ_PHONE_NUMBERS", 2)):
        sub("permissionsItems.add(Manifest.permission.%s);" % name, "// WXGRAM play", count)
    sub("if (checkShowPermissions && (!allowCall || !allowReadPhoneNumbers)) {",
        "if (false) { // WXGRAM play", 1)
    sub("settings.allow_flashcall = simcardAvailable && allowCall && allowCancelCall && allowReadCallLog;",
        "settings.allow_flashcall = false; // WXGRAM play", 1)
    sub("settings.allow_missed_call = simcardAvailable && allowCall;",
        "settings.allow_missed_call = false; // WXGRAM play", 1)
    sub("restore ? AndroidUtilities.obtainLoginPhoneCall(pattern) : null;", "null; // WXGRAM play", 1)
    LOGIN.write_text(s, encoding="utf-8")

PASSPORT = ROOT / "src/main/java/org/telegram/ui/PassportActivity.java"
s = PASSPORT.read_text(encoding="utf-8")
old = "permissionsItems.add(Manifest.permission.READ_PHONE_STATE);"
if "WXGRAM play" not in s:
    if s.count(old) != 1:
        sys.exit(f"ERROR: anchor found {s.count(old)} times (expected 1) in PassportActivity")
    PASSPORT.write_text(s.replace(old, "// WXGRAM play"), encoding="utf-8")
print("patched: Play Store permissions")
