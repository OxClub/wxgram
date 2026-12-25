package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/** Quiet Hours and Snooze for WXGRAM. While quiet, notifications still arrive but make no sound. */
public class WyrixQuiet {

    public static final String PREFS = "wyrix";
    public static final String KEY_ENABLED = "quiet_enabled";
    public static final String KEY_START = "quiet_start";
    public static final String KEY_END = "quiet_end";
    public static final String KEY_SNOOZE_UNTIL = "snooze_until";

    public static final int DEFAULT_START = 22 * 60;
    public static final int DEFAULT_END = 7 * 60;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isQuiet() {
        try {
            SharedPreferences p = prefs();
            if (p.getLong(KEY_SNOOZE_UNTIL, 0) > System.currentTimeMillis()) {
                return true;
            }
            if (!p.getBoolean(KEY_ENABLED, false)) {
                return false;
            }
            int start = p.getInt(KEY_START, DEFAULT_START);
            int end = p.getInt(KEY_END, DEFAULT_END);
            if (start == end) {
                return false;
            }
            Calendar c = Calendar.getInstance();
            int now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
            return start < end ? (now >= start && now < end) : (now >= start || now < end);
        } catch (Exception e) {
            return false;
        }
    }

    public static String formatMinutes(int minutes) {
        return String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
    }

    public static String snoozeLabel() {
        long until = prefs().getLong(KEY_SNOOZE_UNTIL, 0);
        if (until <= System.currentTimeMillis()) {
            return "Off";
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(until);
        return "Until " + formatMinutes(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE));
    }

    /** hours > 0: that many hours from now. hours == 0: switch snooze off. hours < 0: until 08:00 tomorrow. */
    public static void setSnooze(int hours) {
        long until = 0;
        if (hours > 0) {
            until = System.currentTimeMillis() + hours * 3600L * 1000L;
        } else if (hours < 0) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_YEAR, 1);
            c.set(Calendar.HOUR_OF_DAY, 8);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            until = c.getTimeInMillis();
        }
        prefs().edit().putLong(KEY_SNOOZE_UNTIL, until).apply();
    }
}
