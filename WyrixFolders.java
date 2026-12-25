package org.telegram.ui;

import org.telegram.messenger.MessagesController;
import org.telegram.ui.ActionBar.BaseFragment;

/** Creates the Groups, Channels and Bots folders. Used by the chat list and by the settings page. */
public class WyrixFolders {

    public static void createDefaults(BaseFragment fragment) {
        create(fragment, "Groups", MessagesController.DIALOG_FILTER_FLAG_GROUPS, false);
        create(fragment, "Channels", MessagesController.DIALOG_FILTER_FLAG_CHANNELS, false);
        create(fragment, "Bots", MessagesController.DIALOG_FILTER_FLAG_BOTS, true);
    }

    private static void create(BaseFragment fragment, String name, int flags, boolean last) {
        final MessagesController controller = fragment.getMessagesController();
        MessagesController.DialogFilter filter = new MessagesController.DialogFilter();
        filter.id = 2;
        while (controller.dialogFiltersById.get(filter.id) != null) {
            filter.id++;
        }
        filter.name = name;
        filter.flags = flags;
        filter.color = -1;
        filter.pendingUnreadCount = filter.unreadCount = -1;
        FilterCreateActivity.saveFilterToServer(filter, flags, name, filter.entities, false, -1, filter.alwaysShow, filter.neverShow, filter.pinnedDialogs, true, false, true, true, false, fragment, () -> {
            if (last) {
                controller.loadRemoteFilters(true);
            }
        });
    }
}
