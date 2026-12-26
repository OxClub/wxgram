package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.SecureRandom;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

import java.util.HashSet;
import java.util.Set;

/** WXGRAM chat lock and hidden chats. Stored only on this phone, separately for each account. */
public class WyrixLock {

    /** chats unlocked since the app was last opened */
    public static final Set<String> unlocked = new HashSet<>();
    /** true while hidden chats are temporarily shown */
    public static boolean revealed;
    public static boolean authenticating;
    /** true while the secret space (opened with the PIN) is showing */
    public static boolean space;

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
        if (space && isHidden(account, dialogId)) return false;
        return isLocked(account, dialogId) && !unlocked.contains(account + "_" + dialogId);
    }

    /** With a PIN set, a hidden chat opens only inside the secret space. */
    public static boolean blocked(int account, long dialogId) {
        return !space && !revealed && hasPin() && isHidden(account, dialogId)
                && !unlocked.contains(account + "_" + dialogId);
    }

    /** true if this chat must not appear in lists or search right now */
    public static boolean concealed(int account, long dialogId) {
        return !space && !revealed && isHidden(account, dialogId);
    }

    public static boolean hasPin() {
        return prefs().contains("space_hash");
    }

    private static String hash(String pin, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 10000, 256);
            return Base64.encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded(), Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static void setPin(String pin) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        prefs().edit()
                .putString("space_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("space_hash", hash(pin, salt))
                .putInt("space_length", pin.length())
                .apply();
    }

    public static boolean isPin(String text) {
        if (!hasPin() || text.length() != prefs().getInt("space_length", 0)) return false;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') return false;
        }
        byte[] salt = Base64.decode(prefs().getString("space_salt", ""), Base64.NO_WRAP);
        return hash(text, salt).equals(prefs().getString("space_hash", ""));
    }

    public static void setSpace(boolean on) {
        space = on;
        unlocked.clear();
        revealed = false;
        refreshChatLists();
    }

    private static void refreshChatLists() {
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.dialogsNeedReload);
            }
        }
    }

    public static void onAppStopped() {
        if (!authenticating) {
            final boolean wasShowing = space || revealed;
            unlocked.clear();
            revealed = false;
            space = false;
            if (wasShowing) refreshChatLists();
        }
    }
}
