package com.chemlab.ui;

import com.chemlab.dao.ActivityLogDao;
import com.chemlab.dao.BorrowDao;
import com.chemlab.dao.DashboardDao;
import com.chemlab.model.ActivityEntry;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.DashboardStat;
import com.chemlab.model.DashboardSummary;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Role-aware landing screen. Every number comes from {@link DashboardDao}; staff
 * see the system activity feed while borrowers see their own recent requests.
 */
public final class DashboardPanel extends JPanel implements Refreshable {

    private final User user;

    private final JPanel statsGrid = new JPanel(new GridLayout(2, 3, 16, 16));
    private final Surface banner = new Surface(new BorderLayout(12, 0), Ui.SUCCESS_TINT,
            Ui.SUCCESS_BORDER, 12);
    private final JLabel bannerIcon = new JLabel();
    private final JLabel bannerTitle = new JLabel();
    private final JLabel bannerDetail = new JLabel();

    private final JLabel sectionTitle = new JLabel("Recent activity");
    private final JLabel sectionHint = new JLabel("Latest inventory and account changes");
    private final Ui.Pill feedCount = Ui.pill("", Ui.MUTED, Ui.SLATE_TINT);
    private final JPanel feedBody = new JPanel(new CardLayout());

    private final DefaultTableModel activityModel =
            Ui.readOnlyModel("ACTIVITY", "RECORD", "BY", "WHEN");
    private final JTable activityTable = Ui.table(activityModel);
    private final DefaultTableModel requestModel =
            Ui.readOnlyModel("NUMBER", "STATUS", "REQUESTED", "DUE", "OUTSTANDING");
    private final JTable requestTable = Ui.table(requestModel);

    public DashboardPanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout(0, 16));
        setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));

        add(buildTop(), BorderLayout.NORTH);
        add(buildFeedCard(), BorderLayout.CENTER);
        refresh();
    }

    private JPanel buildTop() {
        JPanel top = new JPanel(new BorderLayout(0, 16));
        top.setOpaque(false);
        top.add(buildBanner(), BorderLayout.NORTH);
        statsGrid.setOpaque(false);
        top.add(statsGrid, BorderLayout.CENTER);
        return top;
    }

    private Surface buildBanner() {
        banner.setBorder(BorderFactory.createEmptyBorder(13, 17, 13, 17));
        bannerIcon.setVerticalAlignment(SwingConstants.CENTER);
        banner.add(bannerIcon, BorderLayout.WEST);

        bannerTitle.setFont(Ui.font(Font.BOLD, 13f));
        bannerTitle.setForeground(Ui.TEXT);
        Ui.slack(bannerTitle);
        bannerDetail.setFont(Ui.font(Font.PLAIN, 12f));
        bannerDetail.setForeground(Ui.MUTED);
        Ui.slack(bannerDetail);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(bannerTitle);
        text.add(Box.createVerticalStrut(2));
        text.add(bannerDetail);
        banner.add(text, BorderLayout.CENTER);
        return banner;
    }

    private Surface buildFeedCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(15, 20, 13, 20)));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        sectionTitle.setFont(Ui.font(Font.BOLD, 14f));
        sectionTitle.setForeground(Ui.TEXT);
        Ui.slack(sectionTitle);
        sectionHint.setFont(Ui.font(Font.PLAIN, 12f));
        sectionHint.setForeground(Ui.MUTED);
        Ui.slack(sectionHint);
        titles.add(sectionTitle);
        titles.add(Box.createVerticalStrut(2));
        titles.add(sectionHint);
        head.add(titles, BorderLayout.WEST);
        head.add(feedCount, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        activityTable.setRowHeight(38);
        activityTable.setAutoCreateRowSorter(false);
        activityTable.getColumnModel().getColumn(0).setCellRenderer(new ActivityRenderer());
        activityTable.getColumnModel().getColumn(0).setPreferredWidth(320);
        activityTable.getColumnModel().getColumn(1).setPreferredWidth(300);
        activityTable.getColumnModel().getColumn(2).setPreferredWidth(220);
        activityTable.getColumnModel().getColumn(3).setPreferredWidth(110);

        HoverPreview.install(activityTable, viewRow -> {
            int modelRow = activityTable.convertRowIndexToModel(viewRow);
            return "Activity: " + activityModel.getValueAt(modelRow, 0)
                    + "\nRecord: " + activityModel.getValueAt(modelRow, 1)
                    + "\nBy: " + activityModel.getValueAt(modelRow, 2)
                    + "\nWhen: " + activityModel.getValueAt(modelRow, 3);
        });

        requestTable.getColumnModel().getColumn(1).setCellRenderer(new BadgeRenderer());
        int[] widths = {120, 150, 140, 140, 120};
        for (int i = 0; i < widths.length; i++) {
            requestTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        HoverPreview.install(requestTable, viewRow -> {
            int modelRow = requestTable.convertRowIndexToModel(viewRow);
            return "Transaction number: " + requestModel.getValueAt(modelRow, 0)
                    + "\nStatus: " + requestModel.getValueAt(modelRow, 1)
                    + "\nRequested: " + requestModel.getValueAt(modelRow, 2)
                    + "\nDue date: " + requestModel.getValueAt(modelRow, 3)
                    + "\nOutstanding quantity: " + requestModel.getValueAt(modelRow, 4);
        });

        feedBody.setOpaque(false);
        feedBody.add(Ui.scroll(activityTable), "activity");
        feedBody.add(Ui.scroll(requestTable), "requests");
        feedBody.add(Ui.emptyState("Nothing here yet",
                "Requests and activity will appear here."), "empty");
        card.add(feedBody, BorderLayout.CENTER);
        return card;
    }

    @Override
    public void refresh() {
        try {
            DashboardSummary summary = DashboardDao.summary(user);
            renderStats(summary);
            renderBanner(summary);
        } catch (SQLException e) {
            Ui.error(this, "Could not load the dashboard:\n" + e.getMessage());
        }
        if (user.isStaff()) {
            loadActivity();
        } else {
            loadMyRequests();
        }
    }

    private void renderStats(DashboardSummary summary) {
        statsGrid.removeAll();
        for (DashboardStat stat : summary.stats()) {
            statsGrid.add(new StatCard(stat));
        }
        statsGrid.revalidate();
        statsGrid.repaint();
    }

    private void renderBanner(DashboardSummary summary) {
        Color fill;
        Color stroke;
        Color accent;
        Icons.Glyph glyph;
        switch (summary.tone()) {
            case "danger" -> {
                fill = Ui.DANGER_TINT;
                stroke = Ui.DANGER_BORDER;
                accent = Ui.DANGER;
                glyph = Icons.Glyph.ALERT;
            }
            case "warning" -> {
                fill = Ui.WARNING_TINT;
                stroke = Ui.WARNING_BORDER;
                accent = Ui.WARNING;
                glyph = Icons.Glyph.CLOCK;
            }
            case "success" -> {
                fill = Ui.SUCCESS_TINT;
                stroke = Ui.SUCCESS_BORDER;
                accent = Ui.SUCCESS;
                glyph = Icons.Glyph.CHECK;
            }
            default -> {
                fill = Ui.INFO_TINT;
                stroke = Ui.BORDER;
                accent = Ui.INFO;
                glyph = Icons.Glyph.CLOCK;
            }
        }
        banner.setFill(fill);
        banner.setStroke(stroke);
        bannerIcon.setIcon(Icons.of(glyph, accent, 20));
        bannerTitle.setText(summary.bannerTitle());
        bannerDetail.setText(summary.bannerDetail());
    }

    private void loadActivity() {
        sectionTitle.setText("Recent activity");
        sectionHint.setText("Latest inventory, borrowing and account changes");
        activityModel.setRowCount(0);
        try {
            List<ActivityEntry> entries = ActivityLogDao.recent(7);
            for (ActivityEntry entry : entries) {
                activityModel.addRow(new Object[]{
                        entry.action(),
                        entityLabel(entry.entityType(), entry.entityId()),
                        entry.actor(),
                        relativeTime(entry.at())});
            }
            feedCount.setText("Last 7 entries");
            ((CardLayout) feedBody.getLayout())
                    .show(feedBody, entries.isEmpty() ? "empty" : "activity");
        } catch (SQLException e) {
            ((CardLayout) feedBody.getLayout()).show(feedBody, "empty");
        }
    }

    private void loadMyRequests() {
        sectionTitle.setText("My recent requests");
        sectionHint.setText("Latest requests and their current status");
        requestModel.setRowCount(0);
        try {
            List<BorrowTransaction> transactions = BorrowDao.listForBorrower(user.id());
            int shown = Math.min(7, transactions.size());
            for (int i = 0; i < shown; i++) {
                BorrowTransaction transaction = transactions.get(i);
                requestModel.addRow(new Object[]{
                        transaction.number(),
                        transaction.displayStatus(),
                        Ui.dateTime(transaction.requestedAt()),
                        Ui.date(transaction.expectedReturnDate()),
                        Ui.text(transaction.outstandingUnits())});
            }
            feedCount.setText(transactions.size()
                    + (transactions.size() == 1 ? " request" : " requests"));
            ((CardLayout) feedBody.getLayout())
                    .show(feedBody, transactions.isEmpty() ? "empty" : "requests");
        } catch (SQLException e) {
            ((CardLayout) feedBody.getLayout()).show(feedBody, "empty");
        }
    }

    private static String entityLabel(String entityType, Integer entityId) {
        String label = switch (entityType == null ? "" : entityType) {
            case "APPARATUS_ITEM" -> "Apparatus item";
            case "REAGENT" -> "Reagent";
            case "USER" -> "Account";
            case "BORROW_TRANSACTION" -> "Borrowing transaction";
            case "DAMAGE_REPORT" -> "Damage report";
            default -> entityType == null ? "Record" : entityType.replace('_', ' ');
        };
        return entityId == null ? label : label + " #" + entityId;
    }

    private static String actionLabel(String action) {
        if (action == null || action.isBlank()) {
            return "";
        }
        String lower = action.toLowerCase(Locale.ROOT);
        String verb;
        String rest = lower;
        String[] prefixes = {
                "create_", "update_", "archive_", "restore_", "receive_", "dispense_",
                "dispose_", "reset_", "activate_", "deactivate_", "approve_", "reject_",
                "release_", "return_", "submit_", "cancel_", "process_", "settle_", "send_",
                "login_"};
        for (String prefix : prefixes) {
            if (lower.startsWith(prefix)) {
                rest = lower.substring(prefix.length());
                break;
            }
        }
        verb = switch (lower.split("_")[0]) {
            case "create" -> "Created";
            case "update" -> "Updated";
            case "archive" -> "Archived";
            case "restore" -> "Restored";
            case "receive" -> "Received";
            case "dispense" -> "Dispensed";
            case "dispose" -> "Disposed";
            case "reset" -> "Reset";
            case "activate" -> "Activated";
            case "deactivate" -> "Deactivated";
            case "approve" -> "Approved";
            case "reject" -> "Rejected";
            case "release" -> "Released";
            case "return" -> "Returned";
            case "submit" -> "Submitted";
            case "cancel" -> "Cancelled";
            case "process" -> "Processed";
            case "settle" -> "Settled";
            case "send" -> "Sent";
            case "login" -> "Sign-in";
            default -> "";
        };
        String noun = rest.replace('_', ' ').trim();
        return (verb.isEmpty() ? capitalize(noun) : verb + " " + noun).trim();
    }

    private static String capitalize(String value) {
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private static Color actionColor(String action) {
        if (action == null) {
            return Ui.MUTED;
        }
        String lower = action.toLowerCase(Locale.ROOT);
        if (lower.startsWith("create") || lower.startsWith("restore")
                || lower.startsWith("receive") || lower.startsWith("approve")
                || lower.startsWith("release") || lower.startsWith("return")
                || lower.startsWith("settle")) {
            return Ui.SUCCESS;
        }
        if (lower.startsWith("archive") || lower.startsWith("deactivate")
                || lower.startsWith("cancel") || lower.startsWith("login")) {
            return Ui.FAINT;
        }
        if (lower.startsWith("dispense") || lower.startsWith("dispose")
                || lower.startsWith("reject")) {
            return Ui.WARNING;
        }
        return Ui.INFO;
    }

    private static String relativeTime(LocalDateTime at) {
        Duration elapsed = Duration.between(at, LocalDateTime.now());
        if (elapsed.isNegative() || elapsed.toMinutes() < 1) {
            return "Just now";
        }
        if (elapsed.toHours() < 1) {
            return elapsed.toMinutes() + "m ago";
        }
        if (elapsed.toDays() < 1) {
            return elapsed.toHours() + "h ago";
        }
        if (elapsed.toDays() < 7) {
            return elapsed.toDays() + "d ago";
        }
        return at.format(DateTimeFormatter.ofPattern("MMM d"));
    }

    /** One headline number with an icon tile, caption and hint. */
    private static final class StatCard extends Surface {

        private StatCard(DashboardStat stat) {
            super(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
            setBorder(BorderFactory.createEmptyBorder(15, 17, 15, 17));

            Color accent = switch (stat.tone()) {
                case "warning" -> Ui.WARNING;
                case "danger" -> Ui.DANGER;
                case "info" -> Ui.INFO;
                case "success" -> Ui.SUCCESS;
                default -> Ui.BRAND;
            };
            Color tint = switch (stat.tone()) {
                case "warning" -> Ui.WARNING_TINT;
                case "danger" -> Ui.DANGER_TINT;
                case "info" -> Ui.INFO_TINT;
                case "success" -> Ui.SUCCESS_TINT;
                default -> Ui.BRAND_TINT;
            };
            Icons.Glyph glyph = switch (stat.tone()) {
                case "warning" -> Icons.Glyph.CLOCK;
                case "danger" -> Icons.Glyph.ALERT;
                case "info" -> Icons.Glyph.BOX;
                case "success" -> Icons.Glyph.CHECK;
                default -> Icons.Glyph.FLASK;
            };

            JPanel top = new JPanel(new BorderLayout(10, 0));
            top.setOpaque(false);
            top.add(Ui.tile(Icons.of(glyph, accent, 17), tint, 32), BorderLayout.WEST);
            JLabel caption = new JLabel(stat.label());
            caption.setFont(Ui.font(Font.PLAIN, 12f));
            caption.setForeground(Ui.MUTED);
            top.add(caption, BorderLayout.CENTER);
            add(top, BorderLayout.NORTH);

            JLabel value = new JLabel(stat.value());
            value.setFont(Ui.font(Font.BOLD, stat.value().length() > 6 ? 19f : 26f));
            value.setForeground(Ui.TEXT);
            JLabel hint = new JLabel(stat.hint());
            hint.setFont(Ui.font(Font.PLAIN, 11f));
            hint.setForeground(Ui.FAINT);
            Ui.slack(hint);

            JPanel content = new JPanel();
            content.setOpaque(false);
            content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
            top.setAlignmentX(Component.LEFT_ALIGNMENT);
            top.setMaximumSize(new Dimension(Integer.MAX_VALUE, top.getPreferredSize().height));
            value.setAlignmentX(Component.LEFT_ALIGNMENT);
            hint.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(top);
            content.add(Box.createVerticalStrut(9));
            content.add(value);
            content.add(Box.createVerticalStrut(2));
            content.add(hint);
            add(content, BorderLayout.CENTER);

            // Height follows the real font metrics. A fixed height used to be shorter
            // than icon row + headline + hint, so the hint was painted over the number.
            int bodyHeight = top.getPreferredSize().height + 9
                    + value.getPreferredSize().height + 2
                    + hint.getPreferredSize().height;
            setPreferredSize(new Dimension(0, bodyHeight + 30));
            setMinimumSize(new Dimension(0, bodyHeight + 30));
        }
    }

    /** Renders the activity name with a colored dot and human wording. */
    private static final class ActivityRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focused, int row, int column) {
            String action = value == null ? "" : value.toString();
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, actionLabel(action), selected, focused, row, column);
            label.setOpaque(true);
            label.setFont(Ui.font(Font.PLAIN, 13f));
            label.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            label.setIcon(Icons.dot(actionColor(action), 7));
            label.setIconTextGap(9);
            if (!selected) {
                label.setBackground(row % 2 == 0 ? Ui.SURFACE : Ui.ZEBRA);
                label.setForeground(Ui.TEXT);
            }
            return label;
        }
    }
}
