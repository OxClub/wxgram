package org.telegram.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * WXGRAM study mode: the videos and files of any chat as one ordered list, with
 * "done" marks, progress and a note per item. The same code works for every chat,
 * because the server can filter messages by type.
 */
public class WyrixStudyActivity extends BaseFragment {

    private static final int MAX_PER_TYPE = 1000;

    private static class Item {
        int id;
        String title;
        String kind;
        long size;
    }

    private final long dialogId;
    private final ArrayList<Item> items = new ArrayList<>();
    private final ArrayList<Item> visible = new ArrayList<>();
    private final HashSet<Integer> seen = new HashSet<>();
    private String query = "";
    private int loading = 2;
    private boolean failed;
    private boolean destroyed;
    private TextView progress;
    private Adapter adapter;

    public WyrixStudyActivity(long dialogId) {
        super();
        this.dialogId = dialogId;
    }

    private SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("wyrix", Context.MODE_PRIVATE);
    }

    private String key() {
        return getUserConfig().getClientUserId() + "_" + dialogId;
    }

    private Set<String> done() {
        return new HashSet<>(prefs().getStringSet("study_done_" + key(), new HashSet<>()));
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("Study mode");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

        progress = new TextView(context);
        progress.setTextSize(16);
        progress.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        progress.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(4));
        column.addView(progress, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        EditText search = new EditText(context);
        search.setHint("Search by name, e.g. physics");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        search.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString().trim().toLowerCase(Locale.ROOT);
                refresh();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        column.addView(search, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 0));

        ListView list = new ListView(context);
        list.setAdapter(adapter = new Adapter(context));
        column.addView(list, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        items.clear();
        seen.clear();
        loading = 2;
        failed = false;
        load(true, 0, 0);
        load(false, 0, 0);
        refresh();

        fragmentView = column;
        return fragmentView;
    }

    @Override
    public void onFragmentDestroy() {
        destroyed = true;
        super.onFragmentDestroy();
    }

    private void load(boolean video, int offsetId, int count) {
        TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
        req.peer = getMessagesController().getInputPeer(dialogId);
        req.q = "";
        req.filter = video ? new TLRPC.TL_inputMessagesFilterVideo() : new TLRPC.TL_inputMessagesFilterDocument();
        req.limit = 100;
        req.offset_id = offsetId;
        getConnectionsManager().sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (destroyed) {
                return;
            }
            int last = 0;
            int received = 0;
            if (response instanceof TLRPC.messages_Messages) {
                TLRPC.messages_Messages result = (TLRPC.messages_Messages) response;
                for (TLRPC.Message message : result.messages) {
                    received++;
                    last = message.id;
                    add(message, video);
                }
            } else {
                failed = true;
            }
            if (received > 0 && last > 1 && last != offsetId && count + received < MAX_PER_TYPE) {
                load(video, last, count + received);
            } else {
                loading--;
            }
            Collections.sort(items, (a, b) -> a.id - b.id);
            refresh();
        }));
    }

    private void add(TLRPC.Message message, boolean video) {
        if (message.media == null || message.media.document == null || !seen.add(message.id)) {
            return;
        }
        Item item = new Item();
        item.id = message.id;
        item.size = message.media.document.size;
        String file = FileLoader.getDocumentFileName(message.media.document);
        String caption = message.message == null ? "" : message.message.trim();
        if (caption.indexOf('\n') > 0) {
            caption = caption.substring(0, caption.indexOf('\n'));
        }
        if (caption.length() > 90) {
            caption = caption.substring(0, 90) + "…";
        }
        item.kind = video ? "Video" : file != null && file.toLowerCase(Locale.ROOT).endsWith(".pdf") ? "PDF" : "File";
        item.title = video && !caption.isEmpty() ? caption : file != null && !file.isEmpty() ? file : !caption.isEmpty() ? caption : item.kind + " " + item.id;
        items.add(item);
    }

    private void refresh() {
        Set<String> done = done();
        visible.clear();
        int finished = 0;
        for (Item item : items) {
            if (done.contains(String.valueOf(item.id))) {
                finished++;
            }
            if (query.isEmpty() || item.title.toLowerCase(Locale.ROOT).contains(query)) {
                visible.add(item);
            }
        }
        if (progress != null) {
            String text = items.isEmpty()
                    ? loading > 0 ? "Loading…" : failed ? "Could not load. Check the internet and open again." : "No videos or files in this chat."
                    : "Done " + finished + " of " + items.size() + "  ·  " + (finished * 100 / items.size()) + "%" + (loading > 0 ? "  (loading…)" : "");
            progress.setText(text);
        }
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void toggle(Item item) {
        Set<String> done = done();
        if (!done.remove(String.valueOf(item.id))) {
            done.add(String.valueOf(item.id));
        }
        prefs().edit().putStringSet("study_done_" + key(), done).apply();
        refresh();
    }

    private void editNote(Item item) {
        if (getParentActivity() == null) return;
        final String noteKey = "study_note_" + key() + "_" + item.id;
        EditText input = new EditText(getParentActivity());
        input.setText(prefs().getString(noteKey, ""));
        input.setHint("Your note");
        input.setMaxLines(6);
        input.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        FrameLayout frame = new FrameLayout(getParentActivity());
        frame.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 24, 0, 24, 0));
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Note");
        builder.setView(frame);
        builder.setPositiveButton("Save", (d, which) -> {
            String note = input.getText().toString().trim();
            if (note.isEmpty()) {
                prefs().edit().remove(noteKey).apply();
            } else {
                prefs().edit().putString(noteKey, note).apply();
            }
            refresh();
        });
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }

    private void open(Item item) {
        Bundle args = new Bundle();
        if (dialogId > 0) {
            args.putLong("user_id", dialogId);
        } else {
            args.putLong("chat_id", -dialogId);
        }
        args.putInt("message_id", item.id);
        presentFragment(new ChatActivity(args));
    }

    private class Adapter extends BaseAdapter {
        private final Context context;

        Adapter(Context context) {
            this.context = context;
        }

        @Override
        public int getCount() {
            return visible.size();
        }

        @Override
        public Object getItem(int position) {
            return visible.get(position);
        }

        @Override
        public long getItemId(int position) {
            return visible.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row = (LinearLayout) convertView;
            if (row == null) {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView check = new TextView(context);
                check.setTextSize(22);
                check.setGravity(Gravity.CENTER);
                check.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
                row.addView(check, LayoutHelper.createLinear(56, 56));
                TextView label = new TextView(context);
                label.setTextSize(15);
                label.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
                label.setPadding(0, AndroidUtilities.dp(10), AndroidUtilities.dp(16), AndroidUtilities.dp(10));
                row.addView(label, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
            }
            final Item item = visible.get(position);
            TextView check = (TextView) row.getChildAt(0);
            TextView label = (TextView) row.getChildAt(1);
            check.setText(done().contains(String.valueOf(item.id)) ? "✅" : "⬜");
            String note = prefs().getString("study_note_" + key() + "_" + item.id, "");
            label.setText(item.title + "\n" + item.kind + " · " + AndroidUtilities.formatFileSize(item.size) + (note.isEmpty() ? "" : "\n📝 " + note));
            check.setOnClickListener(v -> toggle(item));
            label.setOnClickListener(v -> open(item));
            label.setOnLongClickListener(v -> {
                editNote(item);
                return true;
            });
            return row;
        }
    }
}
