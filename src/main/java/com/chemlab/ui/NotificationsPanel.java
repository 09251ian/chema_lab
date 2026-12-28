package com.chemlab.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

import com.chemlab.dao.NotificationDao;
import com.chemlab.model.Notification;
import com.chemlab.model.User;

/** In-app notifications: request decisions, releases, returns, overdue and stock alerts. */
public final class NotificationsPanel extends JPanel implements Refreshable {

    private static final String[] COLUMNS = {"ID", "TITLE", "MESSAGE", "WHEN", "STATUS"};

    private final User user;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final JCheckBox unreadOnly = new JCheckBox("Unread only");
    private final Ui.Pill count = Ui.pill("0 notifications", Ui.MUTED, Ui.SLATE_TINT);
    private final JPanel body = new JPanel(new CardLayout());
    private final Map<Integer, Notification> loaded = new HashMap<>();
    private final JButton markRead = Ui.secondary("Mark as read");
    private final JCheckBox showArchived = new JCheckBox("Archived records");
    private final JButton archiveButton = Ui.secondary("Archive");
    private final JButton restoreButton = Ui.secondary("Restore");

    public NotificationsPanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Notifications");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        Ui.slack(title);
        JLabel hint = new JLabel("Messages about your requests, returns and inventory");
        hint.setFont(Ui.font(Font.PLAIN, 11.5f));
        hint.setForeground(Ui.MUTED);
        Ui.slack(hint);
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(hint);
        head.add(titles, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        unreadOnly.setOpaque(false);
        unreadOnly.setFont(Ui.font(Font.PLAIN, 12f));
        unreadOnly.setForeground(Ui.MUTED);
        unreadOnly.setFocusPainted(false);
        unreadOnly.addActionListener(event -> refresh());
        actions.add(unreadOnly);
        showArchived.setOpaque(false);
        showArchived.setFont(Ui.font(Font.PLAIN, 12f));
        showArchived.setForeground(Ui.MUTED);
        showArchived.setFocusPainted(false);
        showArchived.addActionListener(event -> refresh());
        actions.add(showArchived);
        actions.add(count);
        markRead.setEnabled(false);
        markRead.addActionListener(event -> markSelectedRead());
        actions.add(markRead);
        archiveButton.addActionListener(event -> archiveSelected());
        restoreButton.addActionListener(event -> restoreSelected());
        actions.add(archiveButton);
        actions.add(restoreButton);
        JButton markAll = Ui.secondary("Mark all read");
        markAll.addActionListener(event -> markAllRead());
        actions.add(markAll);
        head.add(actions, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        table.getColumnModel().getColumn(3).setCellRenderer(new BadgeRenderer());
        int[] widths = {200, 520, 130, 90};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            Notification notification = loaded.get(id);
            if (notification == null) {
                return null;
            }
            return "Title: " + notification.title()
                    + "\nComplete message: " + notification.message()
                    + "\nNotification date: " + Ui.dateTime(notification.createdAt())
                    + "\nRelated transaction: " + (notification.transactionId() == null ? "-" : "#" + notification.transactionId())
                    + "\nRead/unread status: " + notification.statusLabel();
        });

        table.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) {
                return;
            }
            Integer id = Ui.selectedId(table);
            Notification notification = id == null ? null : loaded.get(id);
            markRead.setEnabled(notification != null && !notification.read());
        });

        body.setOpaque(false);
        body.add(Ui.scroll(table), "table");
        body.add(Ui.emptyState("No notifications",
                "Request decisions, releases, returns and stock alerts appear here."), "empty");
        card.add(body, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);
        refresh();
    }

    @Override
    public void refresh() {
        try {
            if (user.isStaff()) {
                NotificationDao.syncInventoryAlerts(user.id());
            }
            List<Notification> notifications = NotificationDao.list(user.id(),
                    unreadOnly.isSelected(), showArchived.isSelected());
            loaded.clear();
            model.setRowCount(0);
            for (Notification notification : notifications) {
                loaded.put(notification.id(), notification);
                model.addRow(new Object[]{
                        notification.id(),
                        notification.title(),
                        notification.message(),
                        Ui.dateTime(notification.createdAt()),
                        notification.statusLabel()});
            }
            int unread = NotificationDao.unreadCount(user.id());
            count.setText(notifications.size()
                    + (notifications.size() == 1 ? " message" : " messages")
                    + " (" + unread + " unread)");
            ((CardLayout) body.getLayout())
                    .show(body, notifications.isEmpty() ? "empty" : "table");
            markRead.setEnabled(false);
        } catch (SQLException e) {
            Ui.error(this, "Could not load notifications:\n" + e.getMessage());
        }
    }

    private void archiveSelected() {
        Integer id = Ui.selectedId(table);
        if (id == null) {
            Ui.error(this, "Select a notification first.");
            return;
        }
        if (!Ui.confirm(this, "Archive this notification? It will be hidden from your normal list but preserved.")) {
            return;
        }
        try {
            NotificationDao.setArchived(id, true, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not archive the notification:\n" + e.getMessage());
        }
    }

    private void restoreSelected() {
        Integer id = Ui.selectedId(table);
        if (id == null) {
            Ui.error(this, "Select a notification first.");
            return;
        }
        if (!Ui.confirm(this, "Restore this notification?")) {
            return;
        }
        try {
            NotificationDao.setArchived(id, false, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not restore the notification:\n" + e.getMessage());
        }
    }

    private void markSelectedRead() {
        Integer id = Ui.selectedId(table);
        if (id == null) {
            Ui.error(this, "Select a notification first.");
            return;
        }
        try {
            NotificationDao.markRead(id, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not update the notification:\n" + e.getMessage());
        }
    }

    private void markAllRead() {
        try {
            int updated = NotificationDao.markAllRead(user.id());
            refresh();
            if (updated == 0) {
                Ui.info(this, "There were no unread notifications.");
            }
        } catch (SQLException e) {
            Ui.error(this, "Could not update notifications:\n" + e.getMessage());
        }
    }
}
