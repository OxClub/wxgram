package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.SparseIntArray;

import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.ui.ActionBar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * WXGRAM themes: colours and wallpapers from assets/wyrix_themes, laid over
 * whatever Telegram theme is active, plus the user's own message text colours.
 */
public class WyrixThemes {

    public static final int NONE = -1;
    private static final int DEFAULT_THEME = 1; // Lavender Dreams
    private static final String DIR = "wyrix_themes/";

    private static SharedPreferences prefs;
    private static JSONArray list;
    private static volatile SparseIntArray lightColors;
    private static volatile SparseIntArray darkColors;
    private static Drawable wallpaper;
    private static int wallpaperIndex = NONE;

    private static SharedPreferences prefs() {
        if (prefs == null && ApplicationLoader.applicationContext != null) {
            prefs = ApplicationLoader.applicationContext.getSharedPreferences("wyrix_theme", Context.MODE_PRIVATE);
        }
        return prefs;
    }

    private static synchronized JSONArray list() {
        if (list == null && ApplicationLoader.applicationContext != null) {
            try (InputStream in = ApplicationLoader.applicationContext.getAssets().open(DIR + "themes.json")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                }
                list = new JSONArray(out.toString("UTF-8"));
            } catch (Exception e) {
                FileLog.e(e);
                list = new JSONArray();
            }
        }
        return list;
    }

    public static int count() {
        JSONArray all = list();
        return all == null ? 0 : all.length();
    }

    public static String name(int index) {
        JSONObject theme = list() == null ? null : list().optJSONObject(index);
        return theme == null ? "" : theme.optString("name");
    }

    public static int selected() {
        SharedPreferences p = prefs();
        return p == null ? NONE : p.getInt("theme", DEFAULT_THEME);
    }

    public static void select(int index) {
        if (prefs() == null) {
            return;
        }
        prefs().edit().putInt("theme", index).apply();
        reset();
    }

    public static boolean pickerShown() {
        SharedPreferences p = prefs();
        return p == null || p.getBoolean("picker_shown", false);
    }

    public static void setPickerShown() {
        if (prefs() != null) {
            prefs().edit().putBoolean("picker_shown", true).apply();
        }
    }

    /** The user's own text colour, or 0 when the theme colour is used. */
    public static int textColor(boolean out) {
        SharedPreferences p = prefs();
        return p == null ? 0 : p.getInt(out ? "text_out" : "text_in", 0);
    }

    public static void setTextColor(boolean out, int color) {
        if (prefs() == null) {
            return;
        }
        prefs().edit().putInt(out ? "text_out" : "text_in", color == 0 ? 0 : color | 0xff000000).apply();
        reset();
    }

    /** Text colour chosen for one chat, or 0 when the chat has none. */
    public static int chatTextColor(int account, long dialogId, boolean out) {
        SharedPreferences p = prefs();
        return p == null ? 0 : p.getInt(chatKey(account, dialogId, out), 0);
    }

    public static void setChatTextColor(int account, long dialogId, boolean out, int color) {
        if (prefs() == null) {
            return;
        }
        if (color == 0) {
            prefs().edit().remove(chatKey(account, dialogId, out)).apply();
        } else {
            prefs().edit().putInt(chatKey(account, dialogId, out), color | 0xff000000).apply();
        }
    }

    private static String chatKey(int account, long dialogId, boolean out) {
        return (out ? "chat_out_" : "chat_in_") + account + "_" + dialogId;
    }

    public static Bitmap picture(int index, int sample) {
        JSONObject theme = list() == null ? null : list().optJSONObject(index);
        if (theme == null) {
            return null;
        }
        try (InputStream in = ApplicationLoader.applicationContext.getAssets().open(DIR + theme.optString("wallpaper"))) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeStream(in, null, options);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    public static int bubbleColor(int index, boolean out) {
        return themeColor(index, out ? "outgoing_bubble" : "incoming_bubble", 0xffffffff);
    }

    public static int themeTextColor(int index, boolean out) {
        return themeColor(index, out ? "outgoing_text" : "incoming_text", 0xff000000);
    }

    private static int themeColor(int index, String name, int fallback) {
        JSONObject theme = list() == null ? null : list().optJSONObject(index);
        JSONObject colors = theme == null ? null : theme.optJSONObject("colors");
        if (colors == null) {
            return fallback;
        }
        String value = colors.optString(name);
        try {
            long v = Long.parseLong(value.substring(1), 16);
            if (value.length() == 7) {
                return (int) (0xff000000L | v);
            }
            // #rrggbbaa
            return (int) (((v & 0xff) << 24) | (v >>> 8));
        } catch (Exception e) {
            return fallback;
        }
    }

    public static synchronized Drawable wallpaper() {
        int index = selected();
        if (index == NONE) {
            return null;
        }
        if (wallpaper == null || wallpaperIndex != index) {
            Bitmap bitmap = picture(index, 1);
            if (bitmap == null) {
                return null;
            }
            wallpaper = new BitmapDrawable(ApplicationLoader.applicationContext.getResources(), bitmap);
            wallpaperIndex = index;
        }
        return wallpaper;
    }

    public static synchronized void reset() {
        lightColors = null;
        darkColors = null;
        wallpaper = null;
    }

    /** Colours to lay over the active Telegram theme. Called very often, so it is cached. */
    public static SparseIntArray colors(boolean dark) {
        SparseIntArray result = dark ? darkColors : lightColors;
        if (result == null) {
            if (prefs() == null) {
                return null;
            }
            result = build(dark);
            if (dark) {
                darkColors = result;
            } else {
                lightColors = result;
            }
        }
        return result;
    }

    private static int mix(int from, int to, float amount) {
        return ColorUtils.blendARGB(from, to, amount);
    }

    private static void put(SparseIntArray map, int color, int... keys) {
        for (int key : keys) {
            map.put(key, color);
        }
    }

    private static synchronized SparseIntArray build(boolean dark) {
        SparseIntArray map = new SparseIntArray();
        int index = selected();
        if (index != NONE && index < count()) {
            int header = themeColor(index, "header", 0xff5288c1);
            int strong = header;
            for (int i = 0; i < 12 && ColorUtils.calculateLuminance(strong) > 0.22; i++) {
                strong = mix(strong, 0xff000000, 0.12f);
            }
            int bright = mix(header, 0xffffffff, 0.25f);
            int accent = dark ? bright : strong;

            put(map, strong, Theme.key_chats_actionBackground, Theme.key_featuredStickers_addButton);
            put(map, mix(strong, 0xff000000, 0.15f), Theme.key_chats_actionPressedBackground);
            put(map, accent, Theme.key_telegram_color_dialogsLogo, Theme.key_actionBarTabActiveText,
                    Theme.key_actionBarTabLine, Theme.key_windowBackgroundWhiteBlueHeader, Theme.key_chat_messagePanelSend);
            if (!dark) {
                put(map, mix(0xffffffff, header, 0.09f), Theme.key_windowBackgroundWhite);
                put(map, mix(0xffffffff, header, 0.20f), Theme.key_windowBackgroundGray);
                put(map, mix(0xffffffff, header, 0.28f), Theme.key_actionBarDefault);
            }
            put(map, 0x66000000, Theme.key_chat_serviceBackground);
            put(map, 0xffffffff, Theme.key_chat_serviceText, Theme.key_chat_serviceLink, Theme.key_chat_serviceIcon);

            // message bubbles are light in every theme, so everything inside them is set together
            int inBubble = bubbleColor(index, false);
            int inText = themeTextColor(index, false);
            int inSoft = mix(inText, inBubble, 0.35f);
            int inStrong = mix(strong, 0xff000000, 0.15f);
            put(map, inBubble, Theme.key_chat_inBubble);
            put(map, mix(inBubble, inText, 0.08f), Theme.key_chat_inBubbleSelected);
            put(map, inText, Theme.key_chat_messageTextIn, Theme.key_chat_inFileNameText, Theme.key_chat_inAudioTitleText,
                    Theme.key_chat_inContactNameText, Theme.key_chat_inReplyMessageText);
            put(map, inSoft, Theme.key_chat_inTimeText, Theme.key_chat_inTimeSelectedText, Theme.key_chat_inViews,
                    Theme.key_chat_inViewsSelected, Theme.key_chat_inMenu, Theme.key_chat_inMenuSelected,
                    Theme.key_chat_inAudioPerformerText, Theme.key_chat_inAudioDurationText, Theme.key_chat_inFileInfoText,
                    Theme.key_chat_inContactPhoneText, Theme.key_chat_inVenueInfoText);
            put(map, inStrong, Theme.key_chat_inReplyNameText, Theme.key_chat_inReplyLine, Theme.key_chat_inForwardedNameText,
                    Theme.key_chat_inSiteNameText, Theme.key_chat_inPreviewLine, Theme.key_chat_inLoader,
                    Theme.key_chat_inAudioSeekbarFill);
            put(map, 0xff1b63b5, Theme.key_chat_messageLinkIn, Theme.key_chat_messageLinkOut);

            int outBubble = bubbleColor(index, true);
            int outText = themeTextColor(index, true);
            int outSoft = mix(outText, outBubble, 0.3f);
            put(map, outBubble, Theme.key_chat_outBubble);
            put(map, mix(outBubble, outText, 0.08f), Theme.key_chat_outBubbleSelected);
            put(map, 0, Theme.key_chat_outBubbleGradient1, Theme.key_chat_outBubbleGradient2, Theme.key_chat_outBubbleGradient3);
            put(map, outText, Theme.key_chat_messageTextOut, Theme.key_chat_outFileNameText, Theme.key_chat_outAudioTitleText,
                    Theme.key_chat_outContactNameText, Theme.key_chat_outReplyMessageText, Theme.key_chat_outReplyNameText,
                    Theme.key_chat_outReplyLine, Theme.key_chat_outForwardedNameText, Theme.key_chat_outSiteNameText,
                    Theme.key_chat_outPreviewLine);
            put(map, outSoft, Theme.key_chat_outTimeText, Theme.key_chat_outTimeSelectedText, Theme.key_chat_outViews,
                    Theme.key_chat_outViewsSelected, Theme.key_chat_outMenu, Theme.key_chat_outMenuSelected,
                    Theme.key_chat_outSentCheck, Theme.key_chat_outSentCheckSelected, Theme.key_chat_outSentCheckRead,
                    Theme.key_chat_outSentCheckReadSelected, Theme.key_chat_outSentClock,
                    Theme.key_chat_outAudioPerformerText, Theme.key_chat_outAudioDurationText, Theme.key_chat_outFileInfoText,
                    Theme.key_chat_outContactPhoneText, Theme.key_chat_outVenueInfoText);
        }
        if (textColor(false) != 0) {
            map.put(Theme.key_chat_messageTextIn, textColor(false));
        }
        if (textColor(true) != 0) {
            map.put(Theme.key_chat_messageTextOut, textColor(true));
        }
        return map;
    }
}
