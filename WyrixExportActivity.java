package org.telegram.ui;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.WyrixTranslator;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

/**
 * WXGRAM chat export: saves the text of a chat, group or channel as PDF or text, optionally
 * translated or limited to a keyword. Chats that restrict saving content are refused, and
 * protected or self-destructing messages are never written.
 */
public class WyrixExportActivity extends BaseFragment {

    private static final int MAX_MESSAGES = 5000;
    private static final int MAX_TRANSLATED = 1000;

    private static final String[] RANGES = {"Last 24 hours", "Last 7 days", "Last 30 days", "Last 6 months", "Everything"};
    private static final int[] RANGE_DAYS = {1, 7, 30, 183, 0};
    private static final String[] LANGUAGES = {"No translation", "Hindi", "English", "Bengali", "Tamil", "Telugu", "Marathi", "Urdu", "Russian", "Arabic", "Chinese (Simplified)"};
    private static final String[] CODES = {null, "hi", "en", "bn", "ta", "te", "mr", "ur", "ru", "ar", "zh-CN"};

    private static class Entry {
        int date;
        String sender;
        String label;
        String text;
    }

    private final long dialogId;
    private int range = 1;
    private int language = 0;
    private boolean pdf = true;

    private TextView rangeView;
    private TextView formatView;
    private TextView languageView;
    private EditText keywordView;
    private TextView startView;
    private TextView status;
    private LinearLayout resultButtons;

    private boolean running;
    private int generation;
    private final ArrayList<Entry> entries = new ArrayList<>();
    private String note = "";
    private File file;

    public WyrixExportActivity(long dialogId) {
        super();
        this.dialogId = dialogId;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("Export chat");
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
        column.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(32));
        scroll.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        rangeView = row(context, column);
        rangeView.setOnClickListener(v -> choose("Messages from", RANGES, which -> range = which));
        formatView = row(context, column);
        formatView.setOnClickListener(v -> choose("File type", new String[]{"PDF", "Text"}, which -> pdf = which == 0));
        languageView = row(context, column);
        languageView.setOnClickListener(v -> choose("Translate to", LANGUAGES, which -> language = which));

        keywordView = new EditText(context);
        keywordView.setHint("Only messages containing… (optional)");
        keywordView.setSingleLine(true);
        keywordView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        keywordView.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        column.addView(keywordView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        startView = button(context, "Export");
        startView.setOnClickListener(v -> start());
        column.addView(startView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50, 0, 16, 0, 0));

        status = new TextView(context);
        status.setTextSize(15);
        status.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        status.setPadding(0, AndroidUtilities.dp(16), 0, AndroidUtilities.dp(8));
        column.addView(status, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        resultButtons = new LinearLayout(context);
        resultButtons.setOrientation(LinearLayout.VERTICAL);
        resultButtons.setVisibility(View.GONE);
        TextView open = button(context, "Open");
        open.setOnClickListener(v -> send(false));
        resultButtons.addView(open, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46, 0, 4, 0, 0));
        TextView share = button(context, "Share");
        share.setOnClickListener(v -> send(true));
        resultButtons.addView(share, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46, 0, 8, 0, 0));
        if (Build.VERSION.SDK_INT >= 29) {
            TextView save = button(context, "Save to Downloads");
            save.setOnClickListener(v -> saveToDownloads());
            resultButtons.addView(save, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46, 0, 8, 0, 0));
        }
        column.addView(resultButtons, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        showChoices();
        fragmentView = scroll;
        return fragmentView;
    }

    @Override
    public void onFragmentDestroy() {
        generation++;
        running = false;
        super.onFragmentDestroy();
    }

    private interface Choice {
        void picked(int which);
    }

    private TextView row(Context context, LinearLayout column) {
        TextView view = new TextView(context);
        view.setTextSize(16);
        view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        view.setPadding(0, AndroidUtilities.dp(14), 0, AndroidUtilities.dp(14));
        column.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return view;
    }

    private TextView button(Context context, String label) {
        TextView view = new TextView(context);
        view.setText(label);
        view.setTextSize(16);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        view.setBackgroundColor(Theme.getColor(Theme.key_featuredStickers_addButton));
        return view;
    }

    private void choose(String title, String[] options, Choice choice) {
        if (running || getParentActivity() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(title);
        builder.setItems(options, (d, which) -> {
            choice.picked(which);
            showChoices();
        });
        showDialog(builder.create());
    }

    private void showChoices() {
        rangeView.setText("Messages from:  " + RANGES[range] + "  ▾");
        formatView.setText("File type:  " + (pdf ? "PDF" : "Text") + "  ▾");
        languageView.setText("Translate:  " + LANGUAGES[language] + "  ▾");
    }

    private static void toast(String text) {
        Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
    }

    private String chatName() {
        if (dialogId > 0) {
            TLRPC.User user = getMessagesController().getUser(dialogId);
            return user == null ? "Chat" : UserObject.getUserName(user);
        }
        TLRPC.Chat chat = getMessagesController().getChat(-dialogId);
        return chat == null ? "Chat" : chat.title;
    }

    // ---- reading the messages ----

    private void start() {
        if (running) return;
        if (getMessagesController().isPeerNoForwards(dialogId)) {
            status.setText("This chat does not allow saving its content, so it cannot be exported.");
            return;
        }
        AndroidUtilities.hideKeyboard(keywordView);
        running = true;
        startView.setText("Working…");
        resultButtons.setVisibility(View.GONE);
        entries.clear();
        note = "";
        status.setText("Reading messages…");
        final int days = RANGE_DAYS[range];
        final int minDate = days == 0 ? 0 : (int) (System.currentTimeMillis() / 1000L) - days * 86400;
        final String keyword = keywordView.getText().toString().trim().toLowerCase(Locale.ROOT);
        load(++generation, 0, minDate, keyword, 0);
    }

    private void load(int run, int offsetId, int minDate, String keyword, int read) {
        TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
        req.peer = getMessagesController().getInputPeer(dialogId);
        req.offset_id = offsetId;
        req.limit = 100;
        getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (run != generation) return;
            if (!(response instanceof TLRPC.messages_Messages)) {
                note = "Telegram stopped the download early, so this export is not complete.";
                fetched(run);
                return;
            }
            TLRPC.messages_Messages result = (TLRPC.messages_Messages) response;
            getMessagesController().putUsers(result.users, false);
            getMessagesController().putChats(result.chats, false);
            int last = offsetId;
            int total = read;
            boolean older = false;
            for (TLRPC.Message message : result.messages) {
                last = message.id;
                total++;
                if (message.date < minDate) {
                    older = true;
                    break;
                }
                add(message, keyword);
            }
            status.setText("Reading messages…  " + total);
            if (result.messages.isEmpty() || older || last == offsetId || last <= 1) {
                fetched(run);
            } else if (total >= MAX_MESSAGES) {
                note = "Limit of " + MAX_MESSAGES + " messages reached. Older messages are not included.";
                fetched(run);
            } else {
                final int next = last;
                final int count = total;
                // a short pause keeps Telegram from limiting the account
                AndroidUtilities.runOnUIThread(() -> {
                    if (run == generation) load(run, next, minDate, keyword, count);
                }, 350);
            }
        }));
    }

    private void add(TLRPC.Message message, String keyword) {
        if (!(message instanceof TLRPC.TL_message) || message.noforwards || message.ttl_period != 0) return;
        if (message.media != null && message.media.ttl_seconds != 0) return;
        String text = message.message == null ? "" : message.message;
        String label = "";
        if (message.media instanceof TLRPC.TL_messageMediaPhoto) {
            label = "[Photo]";
        } else if (message.media != null && message.media.document != null) {
            String name = FileLoader.getDocumentFileName(message.media.document);
            label = name == null || name.isEmpty() ? "[Media]" : "[File: " + name + "]";
        } else if (message.media instanceof TLRPC.TL_messageMediaPoll) {
            label = "[Poll]";
        }
        if (text.isEmpty() && label.isEmpty()) return;
        if (!keyword.isEmpty() && !(text + " " + label).toLowerCase(Locale.ROOT).contains(keyword)) return;
        Entry entry = new Entry();
        entry.date = message.date;
        entry.sender = senderName(message);
        entry.label = label;
        entry.text = text;
        entries.add(entry);
    }

    private String senderName(TLRPC.Message message) {
        long from = message.from_id == null ? dialogId : MessageObject.getPeerId(message.from_id);
        if (from > 0) {
            TLRPC.User user = getMessagesController().getUser(from);
            return user == null ? "Unknown" : UserObject.getUserName(user);
        }
        TLRPC.Chat chat = getMessagesController().getChat(-from);
        return chat == null ? "Unknown" : chat.title;
    }

    // ---- translating ----

    private void fetched(int run) {
        if (entries.isEmpty()) {
            finishRun((note.isEmpty() ? "" : note + "\n") + "No messages found to export.");
            return;
        }
        Collections.reverse(entries);
        if (CODES[language] == null) {
            write(run);
        } else {
            if (entries.size() > MAX_TRANSLATED) {
                note += (note.isEmpty() ? "" : "\n") + "Only the newest " + MAX_TRANSLATED + " messages were translated.";
            }
            translate(run, Math.max(0, entries.size() - MAX_TRANSLATED), 0);
        }
    }

    private void translate(int run, int index, int failures) {
        if (run != generation) return;
        if (failures >= 5) {
            note += (note.isEmpty() ? "" : "\n") + "Translation stopped working, so some messages are in the original language.";
            write(run);
            return;
        }
        if (index >= entries.size()) {
            write(run);
            return;
        }
        final Entry entry = entries.get(index);
        status.setText("Translating…  " + (index + 1) + " / " + entries.size());
        if (entry.text.trim().isEmpty()) {
            AndroidUtilities.runOnUIThread(() -> translate(run, index + 1, failures));
            return;
        }
        TLRPC.TL_textWithEntities source = new TLRPC.TL_textWithEntities();
        source.text = entry.text;
        WyrixTranslator.translate(source, CODES[language], (result, rateLimit) -> AndroidUtilities.runOnUIThread(() -> {
            if (run != generation) return;
            if (result != null && result.text != null) {
                entry.text = result.text;
                translate(run, index + 1, 0);
            } else {
                translate(run, index + 1, failures + 1);
            }
        }));
    }

    // ---- writing the file ----

    private void write(int run) {
        status.setText("Making the file…");
        final boolean asPdf = pdf;
        final String title = chatName();
        final String extra = note;
        final ArrayList<Entry> copy = new ArrayList<>(entries);
        Utilities.globalQueue.postRunnable(() -> {
            File made = null;
            try {
                File folder = new File(ApplicationLoader.applicationContext.getExternalFilesDir(null), "wyrix_export");
                folder.mkdirs();
                File[] old = folder.listFiles();
                if (old != null) {
                    for (File f : old) f.delete();
                }
                String safe = title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
                if (safe.length() > 40) safe = safe.substring(0, 40).trim();
                if (safe.isEmpty()) safe = "chat";
                String stamp = new SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).format(new Date());
                made = new File(folder, safe + " " + stamp + (asPdf ? ".pdf" : ".txt"));
                SimpleDateFormat time = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US);
                ArrayList<String> blocks = new ArrayList<>();
                blocks.add(title + "\n" + copy.size() + " messages, exported with WXGRAM" + (extra.isEmpty() ? "" : "\n" + extra));
                for (Entry entry : copy) {
                    String body = entry.label.isEmpty() ? entry.text : entry.text.isEmpty() ? entry.label : entry.label + "\n" + entry.text;
                    blocks.add(entry.sender + "  ·  " + time.format(new Date(entry.date * 1000L)) + "\n" + body);
                }
                if (asPdf) {
                    writePdf(made, blocks);
                } else {
                    try (FileOutputStream out = new FileOutputStream(made)) {
                        out.write("\uFEFF".getBytes("UTF-8"));
                        for (String block : blocks) {
                            out.write((block + "\n\n").getBytes("UTF-8"));
                        }
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
                made = null;
            }
            final File done = made;
            AndroidUtilities.runOnUIThread(() -> {
                if (run != generation) return;
                file = done;
                if (done == null) {
                    finishRun("Could not make the file. Try a shorter period.");
                } else {
                    resultButtons.setVisibility(View.VISIBLE);
                    finishRun("Ready: " + done.getName() + "\n" + copy.size() + " messages · " + AndroidUtilities.formatFileSize(done.length())
                            + (extra.isEmpty() ? "" : "\n" + extra));
                }
            });
        });
    }

    private static void writePdf(File target, ArrayList<String> blocks) throws Exception {
        final int width = 595;
        final int height = 842;
        final int margin = 40;
        TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        paint.setTextSize(11);
        paint.setColor(Color.BLACK);
        PdfDocument document = new PdfDocument();
        try {
            int number = 1;
            PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(width, height, number).create());
            int y = margin;
            for (String block : blocks) {
                StaticLayout layout = new StaticLayout(block, paint, width - 2 * margin, Layout.Alignment.ALIGN_NORMAL, 1.15f, 0f, false);
                for (int line = 0; line < layout.getLineCount(); line++) {
                    int top = layout.getLineTop(line);
                    int tall = layout.getLineBottom(line) - top;
                    if (y + tall > height - margin) {
                        document.finishPage(page);
                        page = document.startPage(new PdfDocument.PageInfo.Builder(width, height, ++number).create());
                        y = margin;
                    }
                    Canvas canvas = page.getCanvas();
                    canvas.save();
                    canvas.translate(margin, y - top);
                    canvas.clipRect(0, top, width - 2 * margin, top + tall);
                    layout.draw(canvas);
                    canvas.restore();
                    y += tall;
                }
                y += 10;
            }
            document.finishPage(page);
            try (FileOutputStream out = new FileOutputStream(target)) {
                document.writeTo(out);
            }
        } finally {
            document.close();
        }
    }

    private void finishRun(String message) {
        running = false;
        startView.setText("Export");
        status.setText(message);
    }

    // ---- using the file ----

    private String mime() {
        return file.getName().endsWith(".pdf") ? "application/pdf" : "text/plain";
    }

    private void send(boolean share) {
        Activity activity = getParentActivity();
        if (activity == null || file == null) return;
        try {
            Uri uri = FileProvider.getUriForFile(activity, ApplicationLoader.getApplicationId() + ".provider", file);
            Intent intent = new Intent(share ? Intent.ACTION_SEND : Intent.ACTION_VIEW);
            if (share) {
                intent.setType(mime());
                intent.putExtra(Intent.EXTRA_STREAM, uri);
            } else {
                intent.setDataAndType(uri, mime());
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, share ? "Share" : "Open"));
        } catch (Exception e) {
            FileLog.e(e);
            toast("No app found for this file.");
        }
    }

    private void saveToDownloads() {
        if (file == null || Build.VERSION.SDK_INT < 29) return;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime());
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = ApplicationLoader.applicationContext.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = ApplicationLoader.applicationContext.getContentResolver().openOutputStream(uri)) {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = in.read(buffer)) > 0) {
                    out.write(buffer, 0, length);
                }
            }
            toast("Saved in Downloads.");
        } catch (Exception e) {
            FileLog.e(e);
            toast("Could not save. Use Share instead.");
        }
    }
}
