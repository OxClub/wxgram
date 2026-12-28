package org.telegram.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.WyrixThemes;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.Locale;

/** WXGRAM theme gallery and message text colour picker. */
public class WyrixThemeActivity extends BaseFragment {

    private static final int[] SWATCHES = {0xff000000, 0xffffffff, 0xffd32f2f, 0xffc2185b, 0xff7b1fa2,
            0xff303f9f, 0xff1976d2, 0xff00796b, 0xff2e7d32, 0xffef6c00, 0xff5d4037};

    private static final String[] COLOR_NAMES = {"Black", "White", "Grey", "Red", "Maroon", "Pink", "Purple", "Indigo",
            "Navy blue", "Blue", "Sky blue", "Teal", "Green", "Lime", "Yellow", "Gold", "Orange", "Brown"};
    private static final int[] COLOR_VALUES = {0xff000000, 0xffffffff, 0xff757575, 0xffd32f2f, 0xff800000, 0xffc2185b,
            0xff7b1fa2, 0xff303f9f, 0xff0d1b5e, 0xff1976d2, 0xff0288d1, 0xff00796b, 0xff2e7d32, 0xff689f38,
            0xfffdd835, 0xffb8860b, 0xffef6c00, 0xff5d4037};

    /**
     * A list of named colours. {@code done} gets the chosen colour, or 0 for the default one.
     * {@code custom} may be null; otherwise it adds a last row for any other colour.
     */
    private static void pickFromList(BaseFragment fragment, String title, int current, Utilities.Callback<Integer> done, Runnable custom) {
        Context context = fragment.getParentActivity();
        if (context == null) {
            return;
        }
        CharSequence[] rows = new CharSequence[COLOR_NAMES.length + (custom == null ? 1 : 2)];
        rows[0] = "Default";
        for (int i = 0; i < COLOR_NAMES.length; i++) {
            int color = COLOR_VALUES[i];
            // a filled dot would not be visible for white, so it gets a ring
            String dot = color == 0xffffffff ? "\u25CB" : "\u25CF";
            SpannableString row = new SpannableString(dot + "   " + COLOR_NAMES[i] + (color == current ? "   \u2713" : ""));
            row.setSpan(new ForegroundColorSpan(color == 0xffffffff ? 0xff888888 : color), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            rows[i + 1] = row;
        }
        if (custom != null) {
            rows[rows.length - 1] = "Any other colour (sliders)";
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title);
        builder.setItems(rows, (dialog, which) -> {
            if (which == 0) {
                done.run(0);
            } else if (which <= COLOR_VALUES.length) {
                done.run(COLOR_VALUES[which - 1]);
            } else {
                custom.run();
            }
        });
        builder.setNegativeButton("Cancel", null);
        fragment.showDialog(builder.create());
    }

    /** Text colour for one chat or channel, from its three dot menu. */
    public static void pickChatColor(ChatActivity chat) {
        Context context = chat.getParentActivity();
        if (context == null) {
            return;
        }
        TLRPC.Chat current = chat.getCurrentChat();
        if (current != null && ChatObject.isChannelAndNotMegaGroup(current)) {
            pickChatColor(chat, "Text colour of this channel", true, true);
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Text colour in this chat");
        builder.setItems(new CharSequence[]{"My messages", "Received messages", "Both"}, (dialog, which) ->
                AndroidUtilities.runOnUIThread(() -> pickChatColor(chat,
                        which == 0 ? "My messages" : which == 1 ? "Received messages" : "All messages",
                        which != 1, which != 0), 200));
        builder.setNegativeButton("Cancel", null);
        chat.showDialog(builder.create());
    }

    private static void pickChatColor(ChatActivity chat, String title, boolean out, boolean in) {
        int account = chat.getCurrentAccount();
        long dialogId = chat.getDialogId();
        pickFromList(chat, title, WyrixThemes.chatTextColor(account, dialogId, out), color -> {
            if (out) {
                WyrixThemes.setChatTextColor(account, dialogId, true, color);
            }
            if (in) {
                WyrixThemes.setChatTextColor(account, dialogId, false, color);
            }
            RecyclerListView list = chat.getChatListView();
            if (list != null) {
                for (int i = 0; i < list.getChildCount(); i++) {
                    list.getChildAt(i).invalidate();
                }
                list.invalidate();
            }
        }, null);
    }

    private void pickGlobalColor(boolean out) {
        pickFromList(this, out ? "My message text (all chats)" : "Received text (all chats)", WyrixThemes.textColor(out), color -> {
            WyrixThemes.setTextColor(out, color);
            refresh();
        }, () -> AndroidUtilities.runOnUIThread(() -> pickColor(out), 200));
    }

    private final LruCache<Integer, Bitmap> thumbs = new LruCache<>(40);
    private final Adapter adapter = new Adapter();

    /** Opens the gallery once, the first time a logged in user reaches the chat list. */
    public static boolean showOnce(BaseFragment fragment) {
        if (WyrixThemes.pickerShown() || !UserConfig.getInstance(fragment.getCurrentAccount()).isClientActivated()
                || WyrixThemes.count() == 0) {
            return false;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (!WyrixThemes.pickerShown() && fragment.getParentActivity() != null) {
                WyrixThemes.setPickerShown();
                fragment.presentFragment(new WyrixThemeActivity());
            }
        }, 800);
        return true;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle("WXGRAM themes");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

        root.addView(button(context, "Colour of my message text", v -> pickGlobalColor(true)), LayoutHelper.createLinear(-1, 44, 8, 8, 8, 0));
        root.addView(button(context, "Colour of received message text", v -> pickGlobalColor(false)), LayoutHelper.createLinear(-1, 44, 8, 8, 8, 0));
        root.addView(button(context, "Plain Telegram look (no theme)", v -> apply(WyrixThemes.NONE)), LayoutHelper.createLinear(-1, 44, 8, 8, 8, 8));

        GridView grid = new GridView(context);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(AndroidUtilities.dp(8));
        grid.setVerticalSpacing(AndroidUtilities.dp(8));
        grid.setPadding(AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8), AndroidUtilities.dp(24));
        grid.setClipToPadding(false);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> apply(position));
        root.addView(grid, LayoutHelper.createLinear(-1, 0, 1f));

        fragmentView = root;
        return fragmentView;
    }

    private TextView button(Context context, String text, View.OnClickListener listener) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setGravity(Gravity.CENTER);
        view.setTextSize(15);
        view.setTextColor(0xffffffff);
        view.setBackground(rounded(Theme.getColor(Theme.key_featuredStickers_addButton), 10));
        view.setOnClickListener(listener);
        return view;
    }

    private static GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(AndroidUtilities.dp(radius));
        return shape;
    }

    private void refresh() {
        Theme.refreshThemeColors(false, false);
        if (getParentLayout() != null) {
            getParentLayout().rebuildAllFragmentViews(false, false);
        }
    }

    private void apply(int index) {
        WyrixThemes.select(index);
        refresh();
        Toast.makeText(ApplicationLoader.applicationContext,
                index == WyrixThemes.NONE ? "Theme removed" : WyrixThemes.name(index) + " applied", Toast.LENGTH_SHORT).show();
        finishFragment();
    }

    private void pickColor(boolean out) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        int theme = WyrixThemes.selected();
        int bubble = theme == WyrixThemes.NONE
                ? Theme.getColor(out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble)
                : WyrixThemes.bubbleColor(theme, out);
        int start = WyrixThemes.textColor(out) != 0 ? WyrixThemes.textColor(out)
                : Theme.getColor(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn);
        final int[] color = {start | 0xff000000};
        final boolean[] updating = {false};

        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(AndroidUtilities.dp(20), 0, AndroidUtilities.dp(20), AndroidUtilities.dp(8));

        TextView preview = new TextView(context);
        preview.setText("Hello! This is how your message will look.");
        preview.setTextSize(16);
        preview.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(10), AndroidUtilities.dp(14), AndroidUtilities.dp(10));
        preview.setBackground(rounded(bubble, 14));
        layout.addView(preview, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 8));

        LinearLayout swatches = new LinearLayout(context);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        layout.addView(swatches, LayoutHelper.createLinear(-1, 28, 0, 0, 0, 8));

        SeekBar[] bars = new SeekBar[3];
        String[] labels = {"Red", "Green", "Blue"};
        for (int i = 0; i < 3; i++) {
            TextView label = new TextView(context);
            label.setText(labels[i]);
            label.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            layout.addView(label, LayoutHelper.createLinear(-2, -2));
            bars[i] = new SeekBar(context);
            bars[i].setMax(255);
            layout.addView(bars[i], LayoutHelper.createLinear(-1, 32));
        }

        EditText hex = new EditText(context);
        hex.setSingleLine(true);
        hex.setHint("Colour code, like FF0055");
        hex.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        hex.setHintTextColor(0xff888888);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        layout.addView(hex, LayoutHelper.createLinear(-1, -2));

        final Utilities.Callback<Boolean> show = fromHex -> {
            updating[0] = true;
            preview.setTextColor(color[0]);
            bars[0].setProgress(Color.red(color[0]));
            bars[1].setProgress(Color.green(color[0]));
            bars[2].setProgress(Color.blue(color[0]));
            if (!fromHex) {
                hex.setText(String.format(Locale.US, "%06X", color[0] & 0xffffff));
            }
            updating[0] = false;
        };
        for (SeekBar bar : bars) {
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        color[0] = Color.rgb(bars[0].getProgress(), bars[1].getProgress(), bars[2].getProgress());
                        show.run(false);
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
        }
        hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String value = s.toString().replace("#", "").trim();
                if (!updating[0] && value.matches("[0-9a-fA-F]{6}")) {
                    color[0] = 0xff000000 | Integer.parseInt(value, 16);
                    show.run(true);
                }
            }
        });
        for (int swatch : SWATCHES) {
            View dot = new View(context);
            GradientDrawable shape = rounded(swatch, 14);
            shape.setStroke(AndroidUtilities.dp(1), 0xff999999);
            dot.setBackground(shape);
            dot.setOnClickListener(v -> {
                color[0] = swatch;
                show.run(false);
            });
            swatches.addView(dot, LayoutHelper.createLinear(0, -1, 1f, 1, 0, 1, 0));
        }
        show.run(false);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(layout);
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(out ? "My message text" : "Received message text");
        builder.setView(scroll);
        builder.setPositiveButton("Apply", (dialog, which) -> {
            WyrixThemes.setTextColor(out, color[0]);
            refresh();
        });
        builder.setNeutralButton("Default", (dialog, which) -> {
            WyrixThemes.setTextColor(out, 0);
            refresh();
        });
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return WyrixThemes.count();
        }

        @Override
        public Object getItem(int position) {
            return position;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            FrameLayout cell = (FrameLayout) convertView;
            if (cell == null) {
                cell = new FrameLayout(parent.getContext());
                ImageView image = new ImageView(parent.getContext());
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cell.addView(image, LayoutHelper.createFrame(-1, 170));
                TextView name = new TextView(parent.getContext());
                name.setTextSize(11);
                name.setSingleLine(true);
                name.setGravity(Gravity.CENTER);
                name.setTextColor(0xffffffff);
                name.setBackgroundColor(0x99000000);
                cell.addView(name, LayoutHelper.createFrame(-1, 22, Gravity.BOTTOM));
            }
            ImageView image = (ImageView) cell.getChildAt(0);
            TextView name = (TextView) cell.getChildAt(1);
            name.setText((position == WyrixThemes.selected() ? "✓ " : "") + WyrixThemes.name(position));
            image.setTag(position);
            Bitmap cached = thumbs.get(position);
            image.setImageBitmap(cached);
            if (cached == null) {
                Utilities.globalQueue.postRunnable(() -> {
                    Bitmap bitmap = WyrixThemes.picture(position, 4);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (bitmap != null) {
                            thumbs.put(position, bitmap);
                            if (Integer.valueOf(position).equals(image.getTag())) {
                                image.setImageBitmap(bitmap);
                            }
                        }
                    });
                });
            }
            return cell;
        }
    }
}
