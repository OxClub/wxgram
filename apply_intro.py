#!/usr/bin/env python3
"""Run from the Telegram source root (after apply_folders.py): python3 ../apply_intro.py
Welcome screen: shows the WXGRAM title as text and the WXGRAM logo instead of Telegram's logo."""
import sys, pathlib

ROOT = pathlib.Path(".")
F = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/IntroActivity.java"
if not F.is_file():
    sys.exit(f"ERROR: {F} not found. Run this from the Telegram source folder.")
src = F.read_text(encoding="utf-8")
if "wyrixLogoView" in src:
    print("skip (already applied): IntroActivity.java")
    sys.exit(0)

def replace_once(text, old, new, label):
    if text.count(old) != 1:
        sys.exit(f"ERROR: anchor for '{label}' found {text.count(old)} times (expected 1).")
    return text.replace(old, new)

# 1. title as plain text instead of Telegram's wordmark image
src = replace_once(
    src,
    "ssb.setSpan(new ImageSpan(logoDrawable), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);",
    "// WXGRAM: plain-text title instead of Telegram's wordmark image",
    "title")

# 2. our logo on page 1, cross-faded with the animation when swiping
anchor_tex = "        frameLayout2.addView(textureView, LayoutHelper.createFrame(ICON_WIDTH_DP, ICON_HEIGHT_DP, Gravity.CENTER));\n"
logo_code = anchor_tex + '''        final android.widget.ImageView wyrixLogoView = new android.widget.ImageView(context);
        int wyrixLogoRes = context.getResources().getIdentifier("wyrix_intro_logo", "drawable", context.getPackageName());
        wyrixLogoView.setImageResource(wyrixLogoRes != 0 ? wyrixLogoRes : R.mipmap.ic_launcher);
        wyrixLogoView.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        frameLayout2.addView(wyrixLogoView, LayoutHelper.createFrame(ICON_HEIGHT_DP, ICON_HEIGHT_DP, Gravity.CENTER));
        textureView.setAlpha(0f);
'''
src = replace_once(src, anchor_tex, logo_code, "logo view")

anchor_scroll = "                bottomPages.setPageOffset(position, positionOffset);\n"
src = replace_once(src, anchor_scroll, anchor_scroll + '''                float wyrixAway = position == 0 ? positionOffset : 1f;
                wyrixLogoView.setAlpha(1f - wyrixAway);
                textureView.setAlpha(wyrixAway);
''', "scroll fade")

F.write_text(src, encoding="utf-8")
print("patched: IntroActivity.java")
