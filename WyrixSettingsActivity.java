package org.telegram.ui;

import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.R;
import org.telegram.messenger.WyrixQuiet;
import org.telegram.messenger.WyrixTranslator;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.ThemeDescription;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.ShadowSectionCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;

/** WXGRAM's own settings page. Switches are stored in the "wyrix" preferences. */
public class WyrixSettingsActivity extends BaseFragment {

    public static final String PREFS = "wyrix";
    public static final String CHANNEL_URL = "https://t.me/digital_booklibrary";

    private ListAdapter listAdapter;
    private RecyclerListView listView;
    @SuppressWarnings("FieldCanBeLocal")
    private LinearLayoutManager layoutManager;

    // apply_settings.py fills in "owner/name" of the repository that builds the app
    private static final String GITHUB_REPO = "WXGRAM_GITHUB_REPO";

    private int rowCount;
    private int iconRow;
    private int githubRow;
    private int translateHeaderRow;
    private int translateRow;
    private int translateInfoRow;
    private int translateProviderRow;
    private int hiddenChatsRow;
    private int secretPinRow;
    private int alertWordsRow;
    private int filterWordsRow;
    private int backupRow;
    private int restoreRow;
    private int notifHeaderRow;
    private int quietRow;
    private int quietStartRow;
    private int quietEndRow;
    private int snoozeRow;
    private int quietInfoRow;
    private int appearanceHeaderRow;
    private int themeRow;
    private int galleryRow;
    private int themeInfoRow;
    private int foldersHeaderRow;
    private int autoFoldersRow;
    private int createFoldersRow;
    private int foldersInfoRow;
    private int toolsHeaderRow;
    private int archiveRow;
    private int archiveInfoRow;
    private int aboutHeaderRow;
    private int diagnosticsRow;
    private int channelRow;
    private int aboutInfoRow;

    private SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        updateRows();
        return true;
    }

    private void updateRows() {
        rowCount = 0;
        iconRow = rowCount++;
        translateHeaderRow = rowCount++;
        translateRow = rowCount++;
        translateProviderRow = rowCount++;
        hiddenChatsRow = rowCount++;
        secretPinRow = rowCount++;
        alertWordsRow = rowCount++;
        filterWordsRow = rowCount++;
        backupRow = rowCount++;
        restoreRow = rowCount++;
        translateInfoRow = rowCount++;
        notifHeaderRow = rowCount++;
        quietRow = rowCount++;
        quietStartRow = rowCount++;
        quietEndRow = rowCount++;
        snoozeRow = rowCount++;
        quietInfoRow = rowCount++;
        appearanceHeaderRow = rowCount++;
        galleryRow = rowCount++;
        themeRow = rowCount++;
        themeInfoRow = rowCount++;
        foldersHeaderRow = rowCount++;
        autoFoldersRow = rowCount++;
        createFoldersRow = rowCount++;
        foldersInfoRow = rowCount++;
        toolsHeaderRow = rowCount++;
        archiveRow = rowCount++;
        archiveInfoRow = rowCount++;
        aboutHeaderRow = rowCount++;
        diagnosticsRow = rowCount++;
        githubRow = GITHUB_REPO.contains("/") ? rowCount++ : -1;
        channelRow = rowCount++;
        aboutInfoRow = rowCount++;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle("WXGRAM Settings");
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });
        if (parentLayout != null && parentLayout.isRightLayout()) {
            simpleActionBar.setBackButtonImage(R.drawable.ic_ab_close);
        }

        listAdapter = new ListAdapter(context);

        fragmentView = new FrameLayout(context);
        FrameLayout frameLayout = (FrameLayout) fragmentView;

        listView = new RecyclerListView(context);
        listView.setSections();
        listView.setVerticalScrollBarEnabled(false);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP | Gravity.LEFT));
        listView.setAdapter(listAdapter);
        listView.setSectionsDrawBackground(true);
        listView.setOnItemClickListener((view, position, x, y) -> {
            if (position == translateRow) {
                toggleAutoTranslate(view);
            } else if (position == hiddenChatsRow) {
                WyrixChatTools.showHidden(this);
            } else if (position == secretPinRow) {
                WyrixChatTools.setupPin(this);
            } else if (position == alertWordsRow) {
                WyrixExtras.editWords(this, org.telegram.messenger.WyrixKeywords.KEY_ALERT, "Keyword alerts");
            } else if (position == filterWordsRow) {
                WyrixExtras.editWords(this, org.telegram.messenger.WyrixKeywords.KEY_FILTER, "Keyword filter");
            } else if (position == backupRow) {
                WyrixExtras.backup(this);
            } else if (position == restoreRow) {
                WyrixExtras.restore(this);
            } else if (position == translateProviderRow) {
                chooseProvider();
            } else if (position == autoFoldersRow) {
                boolean autoOn = !prefs().getBoolean("auto_folders", true);
                prefs().edit().putBoolean("auto_folders", autoOn).apply();
                if (view instanceof TextCheckCell) {
                    ((TextCheckCell) view).setChecked(autoOn);
                }
            } else if (position == createFoldersRow) {
                createFoldersNow();
            } else if (position == quietRow) {
                boolean on = !prefs().getBoolean(WyrixQuiet.KEY_ENABLED, false);
                prefs().edit().putBoolean(WyrixQuiet.KEY_ENABLED, on).apply();
                if (view instanceof TextCheckCell) {
                    ((TextCheckCell) view).setChecked(on);
                }
            } else if (position == quietStartRow || position == quietEndRow) {
                pickQuietTime(position);
            } else if (position == snoozeRow) {
                chooseSnooze();
            } else if (position == diagnosticsRow) {
                showDiagnostics();
            } else if (position == galleryRow) {
                presentFragment(new WyrixThemeActivity());
            } else if (position == themeRow) {
                toggleDarkBlueTheme();
            } else if (position == archiveRow) {
                archiveMutedChannels();
            } else if (position == githubRow) {
                if (getParentActivity() != null) {
                    Browser.openUrl(getParentActivity(), "https://github.com/" + GITHUB_REPO);
                }
            } else if (position == channelRow) {
                if (getParentActivity() != null) {
                    Browser.openUrl(getParentActivity(), CHANNEL_URL);
                }
            }
        });
        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setDurations(350);
        itemAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        itemAnimator.setDelayAnimations(false);
        itemAnimator.setSupportsChangeAnimations(false);
        listView.setItemAnimator(itemAnimator);

        return fragmentView;
    }

    private void toggleAutoTranslate(View view) {
        if (prefs().getBoolean("auto_translate", false)) {
            setAutoTranslate(view, false);
            return;
        }
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Auto-translate chats");
        builder.setMessage("To translate, the text of messages in foreign-language chats is sent to " + WyrixTranslator.NAMES[WyrixTranslator.provider()] + ". Secret chats are never sent. Turn on?");
        builder.setPositiveButton("Turn on", (d, w) -> setAutoTranslate(view, true));
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }

    private void setAutoTranslate(View view, boolean on) {
        prefs().edit().putBoolean("auto_translate", on).apply();
        if (view instanceof TextCheckCell) {
            ((TextCheckCell) view).setChecked(on);
        }
    }

    private void chooseProvider() {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Translation service");
        builder.setItems(WyrixTranslator.NAMES, (d, which) -> {
            if (!WyrixTranslator.needsSetup(which)) {
                useProvider(which);
            } else {
                editProvider(which);
            }
        });
        showDialog(builder.create());
    }

    private void editProvider(int provider) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(AndroidUtilities.dp(24), 0, AndroidUtilities.dp(24), 0);
        final boolean ownServer = provider == WyrixTranslator.LIBRE || provider == WyrixTranslator.LINGVA;
        final EditText url = ownServer ? addField(layout, provider, "url", "Server address (https://...)") : null;
        final EditText key = provider == WyrixTranslator.LINGVA ? null : addField(layout, provider, "key", provider == WyrixTranslator.LIBRE ? "API key (if the server needs one)" : "API key");

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(WyrixTranslator.NAMES[provider]);
        builder.setMessage("Messages you translate will be sent to this service.");
        builder.setView(layout);
        builder.setPositiveButton("Save", (d, w) -> {
            if (url != null) {
                WyrixTranslator.set(provider, "url", url.getText().toString());
            }
            if (key != null) {
                WyrixTranslator.set(provider, "key", key.getText().toString());
            }
            useProvider(provider);
        });
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }

    private EditText addField(LinearLayout layout, int provider, String field, String hint) {
        EditText edit = new EditText(layout.getContext());
        edit.setHint(hint);
        edit.setText(WyrixTranslator.get(provider, field));
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (field.equals("key") ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        edit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        edit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText4));
        layout.addView(edit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return edit;
    }

    private void useProvider(int provider) {
        WyrixTranslator.setProvider(provider);
        listAdapter.notifyItemChanged(translateProviderRow);
    }

    private void createFoldersNow() {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Create folders");
        builder.setMessage("Create Groups, Channels and Bots folders now? Folders also appear in your other Telegram apps.");
        builder.setPositiveButton("Create", (d, w) -> {
            WyrixFolders.createDefaults(WyrixSettingsActivity.this);
            android.widget.Toast.makeText(getParentActivity(), "Folders created", android.widget.Toast.LENGTH_SHORT).show();
        });
        builder.setNegativeButton("Cancel", null);
        showDialog(builder.create());
    }

    private void pickQuietTime(final int position) {
        if (getParentActivity() == null) {
            return;
        }
        final boolean isStart = position == quietStartRow;
        int minutes = prefs().getInt(isStart ? WyrixQuiet.KEY_START : WyrixQuiet.KEY_END, isStart ? WyrixQuiet.DEFAULT_START : WyrixQuiet.DEFAULT_END);
        TimePickerDialog dialog = new TimePickerDialog(getParentActivity(), (timeView, hourOfDay, minute) -> {
            prefs().edit().putInt(isStart ? WyrixQuiet.KEY_START : WyrixQuiet.KEY_END, hourOfDay * 60 + minute).apply();
            listAdapter.notifyItemChanged(position);
        }, minutes / 60, minutes % 60, true);
        showDialog(dialog);
    }

    private void chooseSnooze() {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Snooze notifications");
        builder.setItems(new CharSequence[]{"Off", "1 hour", "3 hours", "Until tomorrow 08:00"}, (d, which) -> {
            int hours = which == 0 ? 0 : which == 1 ? 1 : which == 2 ? 3 : -1;
            WyrixQuiet.setSnooze(hours);
            listAdapter.notifyItemChanged(snoozeRow);
        });
        showDialog(builder.create());
    }

    private String connectionName(int state) {
        switch (state) {
            case ConnectionsManager.ConnectionStateConnected:
                return "connected";
            case ConnectionsManager.ConnectionStateConnecting:
                return "connecting";
            case ConnectionsManager.ConnectionStateWaitingForNetwork:
                return "waiting for network";
            case ConnectionsManager.ConnectionStateConnectingToProxy:
                return "connecting to proxy";
            case ConnectionsManager.ConnectionStateUpdating:
                return "updating";
            default:
                return "unknown";
        }
    }

    private String permissionState(String permission) {
        if (getParentActivity() == null) {
            return "unknown";
        }
        return getParentActivity().checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED ? "allowed" : "not allowed";
    }

    private void showDiagnostics() {
        if (getParentActivity() == null) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("App version: ").append(BuildVars.BUILD_VERSION_STRING).append('\n');
        sb.append("Package: ").append(ApplicationLoader.applicationContext.getPackageName()).append('\n');
        sb.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("CPU: ").append(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown").append('\n');
        sb.append("Connection: ").append(connectionName(ConnectionsManager.getInstance(currentAccount).getConnectionState())).append('\n');
        sb.append("Notifications permission: ").append(Build.VERSION.SDK_INT >= 33 ? permissionState("android.permission.POST_NOTIFICATIONS") : "not needed").append('\n');
        sb.append("Contacts permission: ").append(permissionState("android.permission.READ_CONTACTS")).append('\n');
        sb.append("Quiet hours: ").append(prefs().getBoolean(WyrixQuiet.KEY_ENABLED, false) ? "on" : "off").append('\n');
        sb.append("Snooze: ").append(WyrixQuiet.snoozeLabel()).append('\n');
        final String text = sb.toString();
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Diagnostics");
        builder.setMessage(text);
        builder.setPositiveButton("Copy", (d, w) -> {
            ClipboardManager cm = (ClipboardManager) ApplicationLoader.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("WXGRAM diagnostics", text));
            }
        });
        builder.setNegativeButton("Close", null);
        showDialog(builder.create());
    }

    private void toggleDarkBlueTheme() {
        boolean dark = !Theme.isCurrentThemeDark();
        Theme.ThemeInfo info = Theme.getTheme(dark ? "Dark Blue" : "Blue");
        if (info == null) {
            return;
        }
        Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE;
        Theme.saveAutoNightThemeConfig();
        Theme.applyTheme(info);
        if (parentLayout != null) {
            parentLayout.rebuildAllFragmentViews(true, true);
        }
    }

    private void archiveMutedChannels() {
        if (getParentActivity() == null) {
            return;
        }
        final ArrayList<Long> ids = new ArrayList<>();
        for (TLRPC.Dialog item : getMessagesController().getDialogs(0)) {
            if (item == null || item.pinned || !DialogObject.isChatDialog(item.id)) {
                continue;
            }
            TLRPC.Chat chat = getMessagesController().getChat(-item.id);
            if (chat == null || !ChatObject.isChannelAndNotMegaGroup(chat)) {
                continue;
            }
            if (!getMessagesController().isDialogMuted(item.id, 0)) {
                continue;
            }
            ids.add(item.id);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle("Archive muted channels");
        if (ids.isEmpty()) {
            builder.setMessage("There are no muted channels outside your Archive.");
            builder.setPositiveButton("OK", null);
        } else {
            builder.setMessage("Move " + ids.size() + " muted channels to your Archive? You can unarchive them any time.");
            builder.setPositiveButton("Archive", (d, w) -> getMessagesController().addDialogToFolder(ids, 1, -1, null, 0));
            builder.setNegativeButton("Cancel", null);
        }
        showDialog(builder.create());
    }

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    /** The app's own launcher icon and name, shown at the top of the page. */
    private View appIconHeader(Context context) {
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        ImageView icon = new ImageView(context);
        icon.setImageDrawable(context.getPackageManager().getApplicationIcon(context.getApplicationInfo()));
        header.addView(icon, LayoutHelper.createLinear(88, 88, 0, 20, 0, 8));
        TextView name = new TextView(context);
        name.setText("WXGRAM");
        name.setTextSize(20);
        name.setTypeface(AndroidUtilities.bold());
        name.setGravity(Gravity.CENTER);
        name.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        header.addView(name, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 16));
        return header;
    }

    private class ListAdapter extends RecyclerListView.SelectionAdapter {

        private final Context mContext;

        public ListAdapter(Context context) {
            mContext = context;
        }

        @Override
        public int getItemCount() {
            return rowCount;
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            switch (holder.getItemViewType()) {
                case 1: {
                    TextSettingsCell textCell = (TextSettingsCell) holder.itemView;
                    textCell.setCanDisable(false);
                    ThemeBind.textColor(textCell.getTextView(), Theme.key_windowBackgroundWhiteBlackText);
                    textCell.setIcon(0);
                    if (position == hiddenChatsRow) {
                        textCell.setText("Show hidden chats", true);
                    } else if (position == secretPinRow) {
                        textCell.setText("Secret space PIN", true);
                    } else if (position == galleryRow) {
                        textCell.setText("Themes and text colour", true);
                    } else if (position == alertWordsRow) {
                        textCell.setText("Keyword alerts", true);
                    } else if (position == filterWordsRow) {
                        textCell.setText("Keyword filter", true);
                    } else if (position == backupRow) {
                        textCell.setText("Back up WXGRAM settings", true);
                    } else if (position == restoreRow) {
                        textCell.setText("Restore from backup", false);
                    } else if (position == translateProviderRow) {
                        textCell.setTextAndValue("Translation service", WyrixTranslator.NAMES[WyrixTranslator.provider()], false);
                    } else if (position == quietStartRow) {
                        textCell.setTextAndValue("Starts at", WyrixQuiet.formatMinutes(prefs().getInt(WyrixQuiet.KEY_START, WyrixQuiet.DEFAULT_START)), true);
                    } else if (position == quietEndRow) {
                        textCell.setTextAndValue("Ends at", WyrixQuiet.formatMinutes(prefs().getInt(WyrixQuiet.KEY_END, WyrixQuiet.DEFAULT_END)), true);
                    } else if (position == snoozeRow) {
                        textCell.setTextAndValue("Snooze notifications", WyrixQuiet.snoozeLabel(), true);
                    } else if (position == createFoldersRow) {
                        textCell.setText("Create default folders now", false);
                    } else if (position == diagnosticsRow) {
                        textCell.setText("Diagnostics", true);
                    } else if (position == githubRow) {
                        textCell.setText("WXGRAM on GitHub", true);
                    } else if (position == archiveRow) {
                        textCell.setText("Archive muted channels", false);
                    } else {
                        textCell.setText("Join our official channel", false);
                    }
                    break;
                }
                case 2: {
                    HeaderCell headerCell = (HeaderCell) holder.itemView;
                    if (position == translateHeaderRow) {
                        headerCell.setText("Translation");
                    } else if (position == foldersHeaderRow) {
                        headerCell.setText("Folders");
                    } else if (position == notifHeaderRow) {
                        headerCell.setText("Notifications");
                    } else if (position == appearanceHeaderRow) {
                        headerCell.setText("Appearance");
                    } else if (position == toolsHeaderRow) {
                        headerCell.setText("Chat list tools");
                    } else if (position == aboutHeaderRow) {
                        headerCell.setText("About");
                    }
                    break;
                }
                case 3: {
                    TextCheckCell checkCell = (TextCheckCell) holder.itemView;
                    if (position == translateRow) {
                        checkCell.setTextAndCheck("Auto-translate chats", prefs().getBoolean("auto_translate", false), true);
                    } else if (position == autoFoldersRow) {
                        checkCell.setTextAndCheck("Create default folders automatically", prefs().getBoolean("auto_folders", true), true);
                    } else if (position == quietRow) {
                        checkCell.setTextAndCheck("Quiet Hours", prefs().getBoolean(WyrixQuiet.KEY_ENABLED, false), true);
                    } else if (position == themeRow) {
                        checkCell.setTextAndCheck("Dark blue theme", Theme.isCurrentThemeDark(), false);
                    }
                    break;
                }
                case 4: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == translateInfoRow) {
                        cell.setText("Translates incoming messages in foreign-language chats. Tap the bar at the top of a chat to switch back to the original.");
                    } else if (position == foldersInfoRow) {
                        cell.setText("On first use, if you have no folders, Groups, Channels and Bots folders are created once. They sync to your other Telegram apps.");
                    } else if (position == quietInfoRow) {
                        cell.setText("During Quiet Hours or Snooze, messages still arrive but notifications make no sound or vibration.");
                    } else if (position == themeInfoRow) {
                        cell.setText("Uses Telegram's dark blue theme, which matches the WXGRAM logo. Turn it off to go back to the light theme.");
                    } else if (position == archiveInfoRow) {
                        cell.setText("Moves muted channels that are not pinned into your Archive. You can unarchive them any time.");
                    } else if (position == aboutInfoRow) {
                        cell.setText("WXGRAM is an unofficial client for the Telegram network.");
                    }
                    break;
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int position = holder.getAdapterPosition();
            return position == hiddenChatsRow || position == secretPinRow || position == alertWordsRow || position == filterWordsRow || position == backupRow || position == restoreRow || position == translateProviderRow || position == translateRow || position == autoFoldersRow || position == createFoldersRow || position == quietRow || position == quietStartRow || position == quietEndRow || position == snoozeRow
                    || position == galleryRow || position == themeRow || position == archiveRow || position == diagnosticsRow || position == channelRow || position == githubRow;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view;
            switch (viewType) {
                case 0:
                    view = new ShadowSectionCell(mContext);
                    break;
                case 5:
                    view = appIconHeader(mContext);
                    break;
                case 2:
                    view = new HeaderCell(mContext, 22);
                    break;
                case 3:
                    view = new TextCheckCell(mContext);
                    break;
                case 4:
                    view = new TextInfoPrivacyCell(mContext);
                    break;
                case 1:
                default:
                    view = new TextSettingsCell(mContext);
                    break;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public int getItemViewType(int position) {
            if (position == iconRow) {
                return 5;
            }
            if (position == translateHeaderRow || position == foldersHeaderRow || position == notifHeaderRow || position == appearanceHeaderRow || position == toolsHeaderRow || position == aboutHeaderRow) {
                return 2;
            } else if (position == translateRow || position == autoFoldersRow || position == quietRow || position == themeRow) {
                return 3;
            } else if (position == translateInfoRow || position == foldersInfoRow || position == quietInfoRow || position == themeInfoRow || position == archiveInfoRow || position == aboutInfoRow) {
                return 4;
            } else {
                return 1;
            }
        }
    }

    @Override
    public ArrayList<ThemeDescription> getThemeDescriptions() {
        ArrayList<ThemeDescription> themeDescriptions = new ArrayList<>();
        themeDescriptions.add(new ThemeDescription(listView, ThemeDescription.FLAG_CELLBACKGROUNDCOLOR, new Class[]{TextSettingsCell.class, TextCheckCell.class, HeaderCell.class}, null, null, null, Theme.key_windowBackgroundWhite));
        themeDescriptions.add(new ThemeDescription(listView, 0, new Class[]{TextCheckCell.class}, new String[]{"checkBox"}, null, null, null, Theme.key_switchTrack));
        themeDescriptions.add(new ThemeDescription(listView, 0, new Class[]{TextCheckCell.class}, new String[]{"checkBox"}, null, null, null, Theme.key_switchTrackChecked));
        return themeDescriptions;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void addThemeColorKeys(HashSet<Integer> keys) {
        super.addThemeColorKeys(keys);
        keys.add(Theme.key_windowBackgroundWhiteGrayText4);
        keys.add(Theme.key_windowBackgroundWhiteGrayText2);
        keys.add(Theme.key_windowBackgroundWhiteBlackText);
        keys.add(Theme.key_windowBackgroundWhiteBlueHeader);
        keys.add(Theme.key_divider);
        keys.add(Theme.key_listSelector);
        keys.add(Theme.key_actionBarDefaultSelector);
        keys.add(Theme.key_actionBarDefaultTitle);
        keys.add(Theme.key_actionBarDefaultIcon);
        keys.add(Theme.key_actionBarDefault);
    }
}
