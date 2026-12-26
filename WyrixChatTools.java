package org.telegram.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.Toast;

import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.WyrixLock;
import org.telegram.messenger.WyrixTranslator;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatActivityEnterView;

/** WXGRAM chat menu: translate the message you typed, and lock or hide a chat. */
public class WyrixChatTools {

    public static final int MENU_TRANSLATE_DRAFT = 9901;
    public static final int MENU_PRIVACY = 9902;

    private static final String[] LANGUAGES = {"English", "Chinese (Simplified)", "Chinese (Traditional)", "Hindi", "Russian", "Arabic", "Spanish", "Japanese", "Korean", "Indonesian"};
    private static final String[] CODES = {"en", "zh-CN", "zh-TW", "hi", "ru", "ar", "es", "ja", "ko", "id"};

    private static void toast(String text) {
        Toast.makeText(org.telegram.messenger.ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
    }

    public static boolean onMenu(ChatActivity chat, ChatActivityEnterView input, int id) {
        if (id == MENU_TRANSLATE_DRAFT) {
            translateDraft(chat, input);
            return true;
        }
        if (id == MENU_PRIVACY) {
            privacy(chat);
            return true;
        }
        return false;
    }

    private static void translateDraft(ChatActivity chat, ChatActivityEnterView input) {
        final CharSequence typed = input == null ? null : input.getFieldText();
        if (chat.getParentActivity() == null) {
            return;
        }
        if (typed == null || typed.toString().trim().isEmpty()) {
            toast("Type your message first, then choose this.");
            return;
        }
        final String original = typed.toString();
        AlertDialog.Builder builder = new AlertDialog.Builder(chat.getParentActivity());
        builder.setTitle("Translate with " + WyrixTranslator.NAMES[WyrixTranslator.provider()]);
        builder.setItems(LANGUAGES, (d, which) -> {
            TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
            source.text = original;
            toast("Translating...");
            WyrixTranslator.translate(source, CODES[which], (result, rateLimit) -> {
                if (result == null) {
                    toast(rateLimit ? "Too many requests. Try again in a minute." : "Translation failed.");
                    return;
                }
                // never overwrite something typed while we were waiting
                CharSequence now = input.getFieldText();
                if (now != null && original.equals(now.toString())) {
                    input.setFieldText(result.text);
                }
            });
        });
        chat.showDialog(builder.create());
    }

    private static void privacy(ChatActivity chat) {
        final int account = chat.getCurrentAccount();
        final long dialogId = chat.getDialogId();
        if (chat.getParentActivity() == null) {
            return;
        }
        final boolean locked = WyrixLock.isLocked(account, dialogId);
        final boolean hidden = WyrixLock.isHidden(account, dialogId);
        AlertDialog.Builder builder = new AlertDialog.Builder(chat.getParentActivity());
        builder.setTitle("Chat privacy");
        builder.setItems(new CharSequence[]{locked ? "Remove lock" : "Lock chat", hidden ? "Unhide chat" : "Hide chat"}, (d, which) ->
                authenticate(chat, () -> {
                    if (which == 0) {
                        WyrixLock.setLocked(account, dialogId, !locked);
                        toast(locked ? "Lock removed" : "Chat locked");
                    } else {
                        WyrixLock.setHidden(account, dialogId, !hidden);
                        toast(hidden ? "Chat is visible again" : "Hidden. See it again from WXGRAM Settings > Show hidden chats.");
                    }
                    WyrixLock.unlocked.add(account + "_" + dialogId);
                    chat.getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload);
                }, null));
        chat.showDialog(builder.create());
    }

    public static void showHidden(BaseFragment fragment) {
        authenticate(fragment, () -> {
            WyrixLock.revealed = true;
            fragment.getNotificationCenter().postNotificationName(NotificationCenter.dialogsNeedReload);
            toast("Hidden chats are shown until you leave the app.");
        }, null);
    }

    /** Blanks a locked chat before anything of it is visible. */
    public static void cover(ChatActivity chat) {
        View view = chat.getFragmentView();
        if (view != null && WyrixLock.needsUnlock(chat.getCurrentAccount(), chat.getDialogId())) {
            view.setForeground(new ColorDrawable(Theme.getColor(Theme.key_windowBackgroundWhite)));
        }
    }

    public static void onChatResume(ChatActivity chat) {
        final View view = chat.getFragmentView();
        if (view == null) {
            return;
        }
        if (!WyrixLock.needsUnlock(chat.getCurrentAccount(), chat.getDialogId())) {
            view.setForeground(null);
            return;
        }
        cover(chat);
        if (chat.isInPreviewMode() || WyrixLock.authenticating) {
            return;
        }
        authenticate(chat, () -> {
            WyrixLock.unlocked.add(chat.getCurrentAccount() + "_" + chat.getDialogId());
            view.setForeground(null);
        }, chat::finishFragment);
    }

    private static void authenticate(BaseFragment fragment, Runnable success, Runnable failure) {
        Activity activity = fragment.getParentActivity();
        if (!(activity instanceof FragmentActivity)) {
            return;
        }
        KeyguardManager keyguard = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard == null || !keyguard.isDeviceSecure()) {
            // without a screen lock there is nothing to check against; do not trap the user
            toast("Set a screen lock on your phone to use chat lock.");
            if (failure != null) failure.run();
            return;
        }
        WyrixLock.authenticating = true;
        BiometricPrompt prompt = new BiometricPrompt((FragmentActivity) activity, ContextCompat.getMainExecutor(activity), new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                WyrixLock.authenticating = false;
                success.run();
            }

            @Override
            public void onAuthenticationError(int code, CharSequence message) {
                WyrixLock.authenticating = false;
                if (failure != null) failure.run();
            }
        });
        prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                .setTitle("WXGRAM chat lock")
                .setDeviceCredentialAllowed(true)
                .build());
    }
}
