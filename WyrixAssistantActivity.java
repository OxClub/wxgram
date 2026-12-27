package org.telegram.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.WyrixLock;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.voip.VoIPHelper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * WXGRAM assistant: speak (or type) a command in Hindi, Hinglish or English to open a chat,
 * search public channels, call or send a message. Speech is turned into text by the phone's
 * own voice typing. Nothing is called or sent without a confirmation.
 */
public class WyrixAssistantActivity extends BaseFragment {

    private static final int REQUEST_SPEECH = 9911;

    private static final int OPEN = 0;
    private static final int CALL = 1;
    private static final int VIDEO = 2;
    private static final int SEND = 3;

    private TextView heard;
    private TextView languageView;
    private EditText typed;
    private LinearLayout results;
    private TextToSpeech speaker;
    private String language = "hi-IN";

    private final ArrayList<Long> shown = new ArrayList<>();
    private int action = OPEN;
    private String messageText = "";
    private int searchRequest;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("Voice assistant");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        ScrollView scroll = new ScrollView(context);
        scroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(16), AndroidUtilities.dp(20), AndroidUtilities.dp(32));
        scroll.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        TextView mic = button(context, "\uD83C\uDFA4  Speak / बोलिए");
        mic.setOnClickListener(v -> listen());
        column.addView(mic, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 56));

        languageView = text(context, 14, Theme.key_windowBackgroundWhiteBlueText);
        languageView.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12));
        languageView.setOnClickListener(v -> {
            language = "hi-IN".equals(language) ? "en-IN" : "hi-IN";
            showLanguage();
        });
        showLanguage();
        column.addView(languageView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        typed = new EditText(context);
        typed.setHint("Or type a command");
        typed.setSingleLine(true);
        typed.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        typed.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        column.addView(typed, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView go = button(context, "Go");
        go.setOnClickListener(v -> {
            AndroidUtilities.hideKeyboard(typed);
            run(typed.getText().toString());
        });
        column.addView(go, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 6, 0, 0));

        heard = text(context, 17, Theme.key_windowBackgroundWhiteBlackText);
        heard.setPadding(0, AndroidUtilities.dp(16), 0, AndroidUtilities.dp(8));
        heard.setText("Try:\n• Rahul को call करो\n• Mummy को message भेजो मैं आ रहा हूँ\n• Study group खोलो\n• UPSC lecture search करो\n• open Rahul");
        column.addView(heard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        results = new LinearLayout(context);
        results.setOrientation(LinearLayout.VERTICAL);
        column.addView(results, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        speaker = new TextToSpeech(ApplicationLoader.applicationContext, status -> {
        });
        fragmentView = scroll;
        return fragmentView;
    }

    @Override
    public void onFragmentDestroy() {
        searchRequest++;
        if (speaker != null) {
            speaker.shutdown();
            speaker = null;
        }
        super.onFragmentDestroy();
    }

    private TextView text(Context context, int size, int colorKey) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(Theme.getColor(colorKey));
        return view;
    }

    private TextView button(Context context, String label) {
        TextView view = text(context, 17, Theme.key_featuredStickers_buttonText);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setBackgroundColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        return view;
    }

    private void showLanguage() {
        languageView.setText("hi-IN".equals(language)
                ? "Voice language: Hindi (tap for English)"
                : "Voice language: English (tap for Hindi)");
    }

    private static void toast(String text) {
        Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
    }

    private void listen() {
        if (speaker != null) {
            speaker.stop();
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        try {
            startActivityForResult(intent, REQUEST_SPEECH);
        } catch (Exception e) {
            FileLog.e(e);
            toast("Voice typing is not available on this phone. Type the command instead.");
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_SPEECH || resultCode != Activity.RESULT_OK || data == null) {
            return;
        }
        ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (words != null && !words.isEmpty()) {
            run(words.get(0));
        }
    }

    // ---- understanding the command ----

    private static Matcher match(String regex, String text) {
        Matcher matcher = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text);
        return matcher.matches() ? matcher : null;
    }

    private void run(String input) {
        String said = input == null ? "" : input.trim().replaceAll("[।.?!]+$", "").trim();
        if (said.isEmpty()) {
            return;
        }
        heard.setText("“" + said + "”");

        String word = said.toLowerCase(Locale.ROOT).replaceAll(" (खोलो|खोल दो|kholo|khol do|one)$", "");
        int number = word.matches("(पहला|पहले वाला|pehla|pahla|first|open first|1)") ? 0
                : word.matches("(दूसरा|दूसरे वाला|dusra|doosra|second|open second|2)") ? 1
                : word.matches("(तीसरा|तीसरे वाला|teesra|tisra|third|open third|3)") ? 2 : -1;
        if (number >= 0 && number < shown.size()) {
            choose(shown.get(number));
            return;
        }

        messageText = "";
        Matcher m;
        if ((m = match("(.+?) (?:को|ko) (?:message|msg|मैसेज|मेसेज|संदेश) (?:भेजो|भेज दो|भेजें|करो|कर दो|bhejo|bhej do|bhejen|karo|kar do)[ :,\\-]*(.*)", said)) != null
                || (m = match("(?:send (?:a )?message to|message) (.+?) (?:saying|that) (.+)", said)) != null) {
            action = SEND;
            messageText = m.group(2).trim();
            find(m.group(1), false);
        } else if ((m = match("(.+?) (?:को|ko) (video |वीडियो )?(?:call|कॉल|phone|फोन|फ़ोन)(?: (?:करो|करें|कर दो|karo|kare|kar do|lagao|लगाओ|लगा दो))?", said)) != null) {
            action = m.group(2) != null ? VIDEO : CALL;
            find(m.group(1), false);
        } else if ((m = match("(video )?call (?:to )?(.+)", said)) != null) {
            action = m.group(1) != null ? VIDEO : CALL;
            find(m.group(2), false);
        } else if ((m = match("(?:search|find|सर्च) (?:for )?(.+)", said)) != null
                || (m = match("(.+?) (?:search करो|सर्च करो|search karo|ढूंढो|ढूँढो|dhundo|dhoondo)", said)) != null) {
            action = OPEN;
            searchPublic(clean(m.group(1)));
        } else if ((m = match("open (.+)", said)) != null
                || (m = match("(.+?) (?:खोलो|खोल दो|खोलिए|खोल|kholo|khol do|khol|open करो|open karo)", said)) != null) {
            action = OPEN;
            find(m.group(1), true);
        } else {
            action = OPEN;
            find(said, true);
        }
    }

    /** removes filler words such as "channel", "वाला" */
    private static String clean(String query) {
        StringBuilder out = new StringBuilder();
        for (String word : query.trim().split("\\s+")) {
            if (word.toLowerCase(Locale.ROOT).matches("(हमको|हमें|मुझे|मेरा|मेरे|एक|please|प्लीज|प्लीज़|channel|group|chat|चैनल|ग्रुप|चैट|का|की|के|वाला|वाली|वाले|wala|wali|ka|ki)")) {
                continue;
            }
            if (out.length() > 0) out.append(' ');
            out.append(word);
        }
        return out.length() == 0 ? query.trim() : out.toString();
    }

    // ---- matching names, also between Devanagari and English spelling ----

    private static final String DEVANAGARI = "कखगघचछजझटठडढतथदधनपफबभमयरलवशषसहणङञ";
    private static final String LATIN = "kkggccjjttddttddnpfbbmyrlvssshnnn";

    /** consonants only, so that "राहुल" and "Rahul" give the same result */
    private static String sound(String name) {
        String s = name.toLowerCase(Locale.ROOT).trim();
        if (s.isEmpty()) return "";
        s = s.replace("ph", "f").replace("kh", "k").replace("gh", "g").replace("chh", "c").replace("ch", "c")
                .replace("jh", "j").replace("th", "t").replace("dh", "d").replace("bh", "b").replace("sh", "s")
                .replace('w', 'v').replace('q', 'k').replace('z', 'j').replace("x", "ks");
        StringBuilder out = new StringBuilder();
        if ("aeiouअआइईउऊएऐओऔ".indexOf(s.charAt(0)) >= 0) out.append('a');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int d = DEVANAGARI.indexOf(c);
            if (d >= 0) {
                c = LATIN.charAt(d);
            } else if (c == 'ं' || c == 'ँ') {
                c = 'n';
            } else if (c < 'a' || c > 'z' || "aeiouy".indexOf(c) >= 0) {
                continue;
            }
            if (out.length() == 0 || out.charAt(out.length() - 1) != c) out.append(c);
        }
        return out.toString();
    }

    private static int score(String name, String query) {
        if (name == null) return 0;
        String n = name.toLowerCase(Locale.ROOT).trim();
        String q = query.toLowerCase(Locale.ROOT).trim();
        if (n.isEmpty() || q.isEmpty()) return 0;
        if (n.equals(q)) return 6;
        if (n.startsWith(q + " ")) return 5;
        if (n.contains(q)) return 4;
        String qs = sound(q);
        if (qs.length() < 2) return 0;
        String all = sound(n.replace(" ", ""));
        if (all.equals(sound(q.replace(" ", "")))) return 3;
        for (String word : n.split("\\s+")) {
            if (sound(word).equals(qs)) return 2;
        }
        return all.startsWith(sound(q.replace(" ", ""))) ? 1 : 0;
    }

    private String nameOf(long id) {
        if (id > 0) {
            TLRPC.User user = getMessagesController().getUser(id);
            return user == null ? null : UserObject.getUserName(user);
        }
        TLRPC.Chat chat = getMessagesController().getChat(-id);
        return chat == null ? null : chat.title;
    }

    private void find(String rawQuery, boolean searchIfMissing) {
        final String query = clean(rawQuery);
        final LinkedHashMap<Long, Integer> found = new LinkedHashMap<>();
        for (TLRPC.TL_contact contact : new ArrayList<>(getContactsController().contacts)) {
            consider(found, contact.user_id, query);
        }
        for (TLRPC.Dialog dialog : new ArrayList<>(getMessagesController().getAllDialogs())) {
            if (dialog.id != 0 && !DialogObject.isEncryptedDialog(dialog.id) && !DialogObject.isFolderDialogId(dialog.id)) {
                consider(found, dialog.id, query);
            }
        }
        ArrayList<Map.Entry<Long, Integer>> sorted = new ArrayList<>(found.entrySet());
        java.util.Collections.sort(sorted, (a, b) -> b.getValue() - a.getValue());
        ArrayList<Long> ids = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : sorted) {
            if (ids.size() == 6) break;
            ids.add(entry.getKey());
        }
        if (ids.isEmpty() && searchIfMissing) {
            searchPublic(query);
            return;
        }
        if (ids.isEmpty()) {
            show(ids, "No chat or contact found for “" + query + "”. Try the English voice language.");
        } else if (ids.size() == 1 || (sorted.get(0).getValue() >= 5 && sorted.get(1).getValue() < 5)) {
            show(ids, null);
            choose(ids.get(0));
        } else {
            show(ids, "Which one? Tap it, or say “पहला”, “दूसरा”.");
        }
    }

    private void consider(LinkedHashMap<Long, Integer> found, long id, String query) {
        // hidden chats never appear here
        if (WyrixLock.concealed(currentAccount, id)) return;
        if (action == CALL || action == VIDEO) {
            TLRPC.User user = id > 0 ? getMessagesController().getUser(id) : null;
            if (user == null || user.bot || user.deleted || id == getUserConfig().getClientUserId()) return;
        }
        int score = score(nameOf(id), query);
        if (score > 0) found.put(id, score);
    }

    private void searchPublic(String query) {
        if (query.length() < 3) {
            show(new ArrayList<>(), "Say a longer name to search.");
            return;
        }
        final int request = ++searchRequest;
        show(new ArrayList<>(), "Searching public channels…");
        TLRPC.TL_contacts_search req = new TLRPC.TL_contacts_search();
        req.q = query;
        req.limit = 10;
        getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (request != searchRequest) {
                return;
            }
            ArrayList<Long> ids = new ArrayList<>();
            if (response instanceof TLRPC.TL_contacts_found) {
                TLRPC.TL_contacts_found found = (TLRPC.TL_contacts_found) response;
                getMessagesController().putUsers(found.users, false);
                getMessagesController().putChats(found.chats, false);
                ArrayList<TLRPC.Peer> peers = new ArrayList<>(found.my_results);
                peers.addAll(found.results);
                for (TLRPC.Peer peer : peers) {
                    long id = MessageObject.getPeerId(peer);
                    if (ids.size() < 6 && !ids.contains(id) && !WyrixLock.concealed(currentAccount, id) && nameOf(id) != null) {
                        ids.add(id);
                    }
                }
            }
            show(ids, ids.isEmpty() ? "Nothing public found for “" + query + "”." : "Tap a result, or say “पहला”.");
            speak(ids);
        }));
    }

    private void speak(ArrayList<Long> ids) {
        if (speaker == null || ids.isEmpty()) return;
        speaker.setLanguage(Locale.forLanguageTag(language));
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < Math.min(3, ids.size()); i++) {
            text.append(i + 1).append(". ").append(nameOf(ids.get(i))).append(". ");
        }
        speaker.speak(text.toString(), TextToSpeech.QUEUE_FLUSH, null, "wyrix");
    }

    private void show(ArrayList<Long> ids, String note) {
        shown.clear();
        shown.addAll(ids);
        results.removeAllViews();
        Context context = results.getContext();
        if (note != null) {
            TextView info = text(context, 14, Theme.key_windowBackgroundWhiteGrayText);
            info.setText(note);
            results.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        for (int i = 0; i < ids.size(); i++) {
            final long id = ids.get(i);
            TextView row = text(context, 17, Theme.key_windowBackgroundWhiteBlackText);
            String username = null;
            if (id > 0) {
                TLRPC.User user = getMessagesController().getUser(id);
                username = user == null ? null : user.username;
            } else {
                TLRPC.Chat chat = getMessagesController().getChat(-id);
                username = chat == null ? null : chat.username;
            }
            row.setText((i + 1) + ".  " + nameOf(id) + (username == null ? "" : "\n      @" + username));
            row.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12));
            row.setOnClickListener(v -> choose(id));
            results.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
    }

    // ---- doing it ----

    private void choose(long id) {
        // a locked chat is only opened; opening it asks for the screen lock
        if (action == OPEN || WyrixLock.needsUnlock(currentAccount, id)) {
            open(id);
        } else if (action == SEND) {
            send(id);
        } else {
            call(id, action == VIDEO);
        }
    }

    private void open(long id) {
        Bundle args = new Bundle();
        if (id > 0) {
            args.putLong("user_id", id);
        } else {
            args.putLong("chat_id", -id);
        }
        presentFragment(new ChatActivity(args));
    }

    private void confirm(String title, String message, String yes, Runnable then) {
        if (getParentActivity() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(title);
        builder.setMessage(message);
        builder.setPositiveButton(yes, (d, which) -> then.run());
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }

    private void send(long id) {
        TLRPC.Chat chat = id < 0 ? getMessagesController().getChat(-id) : null;
        if (messageText.isEmpty() || (chat != null && (ChatObject.isChannelAndNotMegaGroup(chat) || !ChatObject.canSendPlain(chat)))) {
            open(id);
            return;
        }
        final String text = messageText;
        confirm("Send to " + nameOf(id) + "?", text, "Send", () -> {
            SendMessagesHelper.getInstance(currentAccount).sendMessage(SendMessagesHelper.SendMessageParams.of(text, id));
            toast("Sent.");
            open(id);
        });
    }

    private void call(long id, boolean video) {
        TLRPC.User user = getMessagesController().getUser(id);
        if (user == null) return;
        confirm((video ? "Video call " : "Call ") + nameOf(id) + "?", "This is a Telegram call.", "Call", () -> {
            TLRPC.UserFull full = getMessagesController().getUserFull(id);
            VoIPHelper.startCall(user, video, full != null && full.video_calls_available, getParentActivity(), full, getAccountInstance());
        });
    }
}
