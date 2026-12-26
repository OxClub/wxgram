package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** WXGRAM chat lock and hidden chats. Stored only on this phone, separately for each account. */
public class WyrixLock {

    /** chats unlocked since the app was last opened */
    public static final Set<String> unlocked = new HashSet<>();
    /** true while hidden chats are temporarily shown */
    public static boolean revealed;
    public static boolean authenticating;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
    }

    private static String key(String kind, int account) {
        return kind + "_chats_" + UserConfig.getInstance(account).getClientUserId();
    }

    public static Set<String> get(String kind, int account) {
        return new HashSet<>(prefs().getStringSet(key(kind, account), new HashSet<>()));
    }

    private static void set(String kind, int account, long dialogId, boolean on) {
        Set<String> chats = get(kind, account);
        if (on) {
            chats.add(String.valueOf(dialogId));
        } else {
            chats.remove(String.valueOf(dialogId));
        }
        prefs().edit().putStringSet(key(kind, account), chats).apply();
    }

    public static boolean isLocked(int account, long dialogId) {
        return get("locked", account).contains(String.valueOf(dialogId));
    }

    public static boolean isHidden(int account, long dialogId) {
        return get("hidden", account).contains(String.valueOf(dialogId));
    }

    /** A hidden chat is always locked too, because search can still find it. */
    public static void setLocked(int account, long dialogId, boolean on) {
        set("locked", account, dialogId, on);
        if (!on) set("hidden", account, dialogId, false);
    }

    public static void setHidden(int account, long dialogId, boolean on) {
        set("hidden", account, dialogId, on);
        if (on) set("locked", account, dialogId, true);
    }

    public static boolean needsUnlock(int account, long dialogId) {
        return isLocked(account, dialogId) && !unlocked.contains(account + "_" + dialogId);
    }

    public static void onAppStopped() {
        if (!authenticating) {
            unlocked.clear();
            revealed = false;
        }
    }
}
