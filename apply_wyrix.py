#!/usr/bin/env python3
"""Run from the root of your Telegram repo: python3 apply_wyrix.py
Rebrands to WYRIX TELECHAT and adds a one-time 'join our channel' prompt."""
import sys, pathlib

ROOT = pathlib.Path(".")
CHANNEL = "https://t.me/digital_booklibrary"
BRAND = "WYRIX TELECHAT"

def find(name, must_contain=None):
    hits = [p for p in ROOT.rglob(name) if "/build/" not in str(p)]
    if must_contain:
        hits = [p for p in hits if must_contain in str(p)]
    if len(hits) != 1:
        sys.exit(f"ERROR: expected 1 match for {name} {must_contain or ''}, got {hits}")
    return hits[0]

def patch(path, old, new, count=1):
    s = path.read_text(encoding="utf-8")
    if new in s:
        print(f"skip (already applied): {path.name}")
        return
    if s.count(old) != count:
        sys.exit(f"ERROR: anchor not found exactly {count}x in {path}:\n{old[:80]}")
    path.write_text(s.replace(old, new), encoding="utf-8")
    print(f"patched: {path.name}")

# 1. App name
strings = find("strings.xml", "TMessagesProj/src/main/res/values/strings.xml")
patch(strings, '<string name="AppName">Telegram</string>',
      f'<string name="AppName">{BRAND}</string>')

# 2. Play Store link (so "rate us"/update links don't point at Telegram)
bv = find("BuildVars.java", "TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java")
patch(bv, "id=org.telegram.messenger\"", "id=com.wyrix.wxgram\"")

# 3. One-time channel prompt in LaunchActivity.onResume
la = find("LaunchActivity.java", "TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java")
patch(la, "        showLanguageAlert(false);\n        Utilities.stageQueue.postRunnable(() -> {\n            ApplicationLoader.mainInterfacePausedStageQueue = false;",
"""        showLanguageAlert(false);
        showWyrixChannelPrompt();
        Utilities.stageQueue.postRunnable(() -> {
            ApplicationLoader.mainInterfacePausedStageQueue = false;""")

method = f'''
    private void showWyrixChannelPrompt() {{
        try {{
            SharedPreferences prefs = getSharedPreferences("wyrix", Activity.MODE_PRIVATE);
            if (prefs.getBoolean("channel_prompt_shown", false) || isFinishing()) {{
                return;
            }}
            if (!UserConfig.getInstance(currentAccount).isClientActivated()) {{
                return; // wait until the user has logged in
            }}
            prefs.edit().putBoolean("channel_prompt_shown", true).apply();
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle("{BRAND}");
            builder.setMessage("Join our official channel for books, updates and news?");
            builder.setPositiveButton("Join", (dialog, which) -> Browser.openUrl(LaunchActivity.this, "{CHANNEL}"));
            builder.setNegativeButton("Later", null);
            showAlertDialog(builder);
        }} catch (Exception e) {{
            FileLog.e(e);
        }}
    }}

    @Override
    protected void onResume() {{'''
patch(la, "\n    @Override\n    protected void onResume() {", method)
print("done")
