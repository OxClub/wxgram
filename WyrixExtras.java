package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.InputType;
import android.util.Base64;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.WyrixKeywords;
import org.telegram.messenger.WyrixLock;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** WXGRAM settings dialogs: keyword lists and encrypted backup of WXGRAM settings. */
public class WyrixExtras {

    private static final String HEADER = "WXGRAM1:";

    private static void toast(String text) {
        Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
    }

    public static void editWords(BaseFragment fragment, String key, String title) {
        ask(fragment, title, "Words separated by commas", WyrixKeywords.raw(key), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, words -> {
            WyrixKeywords.save(key, words);
            toast(words.trim().isEmpty() ? "Turned off." : "Saved.");
        });
    }

    private static void ask(BaseFragment fragment, String title, String hint, String value, int type, Utilities.Callback<String> done) {
        final Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        final EditText input = new EditText(activity);
        input.setInputType(type);
        input.setHint(hint);
        input.setText(value);
        input.setMaxLines(5);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        final FrameLayout frame = new FrameLayout(activity);
        frame.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 24, 0, 24, 0));
        final AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(title);
        builder.setView(frame);
        builder.setPositiveButton("OK", (d, which) -> {
            final String text = input.getText().toString();
            AndroidUtilities.runOnUIThread(() -> done.run(text), 250);
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    /** Phone lock first, then the secret space PIN if one is set. */
    private static void guard(BaseFragment fragment, Runnable then) {
        WyrixChatTools.authenticate(fragment, () -> {
            if (!WyrixLock.hasPin()) {
                then.run();
                return;
            }
            ask(fragment, "Enter secret space PIN", "PIN", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD, pin -> {
                if (WyrixLock.isPin(pin)) {
                    then.run();
                } else {
                    toast("Wrong PIN.");
                }
            });
        }, null);
    }

    public static void backup(BaseFragment fragment) {
        guard(fragment, () -> ask(fragment, "Choose a backup password", "At least 6 characters", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, password -> {
            if (password.length() < 6) {
                toast("Use at least 6 characters.");
                return;
            }
            try {
                final String backup = encrypt(exportSettings(), password);
                AndroidUtilities.addToClipboard(backup);
                final Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, backup);
                fragment.getParentActivity().startActivity(Intent.createChooser(send, "Keep your backup"));
                toast("Backup copied. Keep it safe, for example in Saved Messages.");
            } catch (Exception e) {
                FileLog.e(e);
                toast("Backup failed.");
            }
        }));
    }

    public static void restore(BaseFragment fragment) {
        guard(fragment, () -> ask(fragment, "Paste your backup", HEADER + "...", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, backup ->
                ask(fragment, "Backup password", "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, password -> {
                    try {
                        importSettings(decrypt(backup, password));
                        toast("Restored. Close WXGRAM and open it again.");
                    } catch (Exception e) {
                        FileLog.e(e);
                        toast("Wrong password, or the backup text is incomplete.");
                    }
                })));
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
    }

    private static String exportSettings() throws Exception {
        final JSONObject all = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs().getAll().entrySet()) {
            final Object value = entry.getValue();
            final JSONObject item = new JSONObject();
            if (value instanceof Boolean) {
                item.put("t", "b").put("v", value);
            } else if (value instanceof Integer) {
                item.put("t", "i").put("v", value);
            } else if (value instanceof Long) {
                item.put("t", "l").put("v", value);
            } else if (value instanceof Float) {
                item.put("t", "f").put("v", String.valueOf(value));
            } else if (value instanceof String) {
                item.put("t", "s").put("v", value);
            } else if (value instanceof Set) {
                final JSONArray array = new JSONArray();
                for (Object element : (Set<?>) value) {
                    array.put(String.valueOf(element));
                }
                item.put("t", "set").put("v", array);
            } else {
                continue;
            }
            all.put(entry.getKey(), item);
        }
        return all.toString();
    }

    private static void importSettings(String json) throws Exception {
        final JSONObject all = new JSONObject(json);
        final SharedPreferences.Editor editor = prefs().edit();
        for (Iterator<String> keys = all.keys(); keys.hasNext(); ) {
            final String key = keys.next();
            final JSONObject item = all.getJSONObject(key);
            switch (item.getString("t")) {
                case "b":
                    editor.putBoolean(key, item.getBoolean("v"));
                    break;
                case "i":
                    editor.putInt(key, item.getInt("v"));
                    break;
                case "l":
                    editor.putLong(key, item.getLong("v"));
                    break;
                case "f":
                    editor.putFloat(key, Float.parseFloat(item.getString("v")));
                    break;
                case "s":
                    editor.putString(key, item.getString("v"));
                    break;
                case "set":
                    final JSONArray array = item.getJSONArray("v");
                    final HashSet<String> set = new HashSet<>();
                    for (int i = 0; i < array.length(); i++) {
                        set.add(array.getString(i));
                    }
                    editor.putStringSet(key, set);
                    break;
            }
        }
        editor.apply();
    }

    private static SecretKeySpec key(String password, byte[] salt) throws Exception {
        final PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 256);
        return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded(), "AES");
    }

    /** result: header + base64(16 bytes salt, 12 bytes iv, AES-GCM data) */
    private static String encrypt(String plain, String password) throws Exception {
        final byte[] salt = new byte[16];
        final byte[] iv = new byte[12];
        final SecureRandom random = new SecureRandom();
        random.nextBytes(salt);
        random.nextBytes(iv);
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        final byte[] data = cipher.doFinal(plain.getBytes("UTF-8"));
        final byte[] out = new byte[28 + data.length];
        System.arraycopy(salt, 0, out, 0, 16);
        System.arraycopy(iv, 0, out, 16, 12);
        System.arraycopy(data, 0, out, 28, data.length);
        return HEADER + Base64.encodeToString(out, Base64.NO_WRAP);
    }

    private static String decrypt(String backup, String password) throws Exception {
        final String text = backup.trim();
        if (!text.startsWith(HEADER)) {
            throw new IllegalArgumentException("not a WXGRAM backup");
        }
        final byte[] all = Base64.decode(text.substring(HEADER.length()), Base64.DEFAULT);
        final byte[] salt = new byte[16];
        final byte[] iv = new byte[12];
        System.arraycopy(all, 0, salt, 0, 16);
        System.arraycopy(all, 16, iv, 0, 12);
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(all, 28, all.length - 28), "UTF-8");
    }
}
