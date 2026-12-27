package org.telegram.messenger;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** WXGRAM keyword alerts and keyword filter. Words are separated by commas and stored on this phone. */
public class WyrixKeywords {

    public static final String KEY_ALERT = "keyword_alerts";
    public static final String KEY_FILTER = "keyword_filter";
    private static final String CHANNEL = "wxgram_keywords";

    private static final HashSet<String> alerted = new HashSet<>();

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
    }

    public static String raw(String key) {
        return prefs().getString(key, "");
    }

    public static void save(String key, String words) {
        prefs().edit().putString(key, words.trim()).apply();
    }

    public static List<String> words(String key) {
        final ArrayList<String> list = new ArrayList<>();
        for (String word : raw(key).split("[,\uFF0C\n]")) {
            final String w = word.trim().toLowerCase(Locale.ROOT);
            if (!w.isEmpty()) list.add(w);
        }
        return list;
    }

    /** the first listed word found in the text, or null */
    private static String match(List<String> words, CharSequence text) {
        if (text == null || text.length() == 0) return null;
        final String lower = text.toString().toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (lower.contains(word)) return word;
        }
        return null;
    }

    /** Called with new unread incoming messages, including those from muted chats. */
    public static void onNewMessages(int account, ArrayList<MessageObject> messages) {
        if (messages == null) return;
        final List<String> words = words(KEY_ALERT);
        if (words.isEmpty()) return;
        for (MessageObject message : messages) {
            try {
                if (message == null || message.messageOwner == null || message.isOutOwner()) continue;
                final long dialogId = message.getDialogId();
                // secret, locked and hidden chats are never quoted in a notification
                if (dialogId == 0 || DialogObject.isEncryptedDialog(dialogId) || WyrixLock.isLocked(account, dialogId)) continue;
                if (System.currentTimeMillis() / 1000L - message.messageOwner.date > 3600) continue;
                final String word = match(words, message.messageOwner.message);
                if (word == null || !alerted.add(account + "_" + dialogId + "_" + message.getId())) continue;
                show(account, dialogId, word, message.messageOwner.message);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    private static void show(int account, long dialogId, String word, String text) {
        final Context context = ApplicationLoader.applicationContext;
        final NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Keyword alerts", NotificationManager.IMPORTANCE_HIGH));
        }
        final Intent intent = new Intent(context, org.telegram.ui.LaunchActivity.class);
        intent.setAction("com.tmessages.openchat" + Math.random() + Integer.MAX_VALUE);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (dialogId > 0) {
            intent.putExtra("userId", dialogId);
        } else {
            intent.putExtra("chatId", -dialogId);
        }
        intent.putExtra("currentAccount", account);
        final PendingIntent open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        final String body = text.length() > 200 ? text.substring(0, 200) : text;
        final int id = (int) (dialogId ^ (dialogId >>> 32)) ^ 0x57580000;
        manager.notify(id, new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.notification)
                .setContentTitle(DialogObject.getShortName(account, dialogId) + " \u2022 " + word)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setSilent(WyrixQuiet.isQuiet())
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }

    /** A cover to draw over a filtered message, or null. Sponsored messages are never covered. */
    public static Drawable coverFor(MessageObject message) {
        if (message == null || message.messageOwner == null || message.isOutOwner() || message.isSponsored()) return null;
        if (match(words(KEY_FILTER), message.messageOwner.message) == null) return null;
        return new Cover();
    }

    private static class Cover extends Drawable {
        private final Paint background = new Paint();
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);

        Cover() {
            background.setColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            label.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            label.setTextSize(AndroidUtilities.dp(13));
            label.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawRect(getBounds(), background);
            canvas.drawText("Hidden by your word filter", getBounds().exactCenterX(), getBounds().exactCenterY() + AndroidUtilities.dp(5), label);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
