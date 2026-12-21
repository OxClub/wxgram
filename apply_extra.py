#!/usr/bin/env python3
"""Run from the Telegram source root (after apply_folders.py): python3 ../apply_extra.py
A. Brands EVERY text at runtime, including texts that come from Telegram's servers.
B. Makes the 'create folders' question appear a moment after the chat list opens."""
import sys, pathlib

ROOT = pathlib.Path(".")
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram"

def read(p):
    if not p.is_file():
        sys.exit(f"ERROR: {p} not found. Run this from the Telegram source folder.")
    return p.read_text(encoding="utf-8")

def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"ERROR: anchor for '{label}' found {text.count(old)} times (expected 1).")
    return text.replace(old, new)

# ---------- A. LocaleController: brand every string ----------
LC = JAVA / "messenger/LocaleController.java"
s = read(LC)
if "wyrixBrand" in s:
    print("skip (already applied): LocaleController.java")
else:
    old = '''    @Nullable
    private String getStringV2(String key, @StringRes int stringRes, String fallback) {
        final Context context = ApplicationLoader.applicationContext;
'''
    new = r'''    @Nullable
    private String getStringV2(String key, @StringRes int stringRes, String fallback) {
        return wyrixBrand(getStringV2Raw(key, stringRes, fallback));
    }

    private static final java.util.regex.Pattern WYRIX_TELEGRAM = java.util.regex.Pattern.compile("(?<![\\w/.@-])Telegram(?!\\s+(?:Premium|Ads?|Passport|Stars?|Business|Support|FAQ|Desktop|Web|Wallet|Gifts?)\\b)(?!\\w)");
    private static final java.util.regex.Pattern WYRIX_LINK = java.util.regex.Pattern.compile("https?://|t\\.me|telegram\\.(org|me)", java.util.regex.Pattern.CASE_INSENSITIVE);

    private static String wyrixBrand(String value) {
        if (value == null || value.indexOf("Telegram") < 0 || WYRIX_LINK.matcher(value).find()) {
            return value;
        }
        return WYRIX_TELEGRAM.matcher(value).replaceAll("WYRIX TELECHAT");
    }

    @Nullable
    private String getStringV2Raw(String key, @StringRes int stringRes, String fallback) {
        final Context context = ApplicationLoader.applicationContext;
'''
    s = replace_once(s, old, new, "getStringV2")
    LC.write_text(s, encoding="utf-8")
    print("patched: LocaleController.java")

# ---------- B. DialogsActivity: reliable folder question ----------
DA = JAVA / "ui/DialogsActivity.java"
d = read(DA)
if "wyrixFolderOfferShowing" in d:
    print("skip (already applied): DialogsActivity.java")
elif "wyrixOfferDefaultFolders" not in d:
    print("note: folders patch (apply_folders.py) is not in DialogsActivity.java, skipping part B")
else:
    d = replace_once(d, "    // ---- WYRIX folders ----\n",
                     "    // ---- WYRIX folders ----\n    private boolean wyrixFolderOfferShowing;\n\n", "flag field")
    d = replace_once(d,
        "            prefs.edit().putBoolean(key, true).apply();\n            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());\n",
        "            if (wyrixFolderOfferShowing) {\n                return;\n            }\n            wyrixFolderOfferShowing = true;\n            AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());\n",
        "offer flag")
    d = replace_once(d,
        '            builder.setPositiveButton("Create", (dialog, which) -> wyrixCreateDefaultFolders());\n            builder.setNegativeButton("No thanks", null);\n',
        '            builder.setPositiveButton("Create", (dialog, which) -> {\n                prefs.edit().putBoolean(key, true).apply();\n                wyrixCreateDefaultFolders();\n            });\n            builder.setNegativeButton("No thanks", (dialog, which) -> prefs.edit().putBoolean(key, true).apply());\n',
        "buttons")
    d = replace_once(d,
        "    @Override\n    public void onResume() {\n        super.onResume();\n",
        "    @Override\n    public void onResume() {\n        super.onResume();\n        AndroidUtilities.runOnUIThread(this::wyrixOfferDefaultFolders, 2500);\n",
        "onResume")
    DA.write_text(d, encoding="utf-8")
    print("patched: DialogsActivity.java")
