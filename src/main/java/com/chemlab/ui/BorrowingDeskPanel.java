package com.chemlab.ui;

import com.chemlab.dao.ApparatusDao;
import com.chemlab.dao.BorrowDao;
import com.chemlab.dao.DamageReportDao;
import com.chemlab.dao.ReagentDao;
import com.chemlab.ui.MainFrame;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.Reagent;
import com.chemlab.model.DamageReport;
import com.chemlab.model.ReturnCondition;
import com.chemlab.model.ReturnLine;
import com.chemlab.model.TransactionDetail;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Cursor;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Technician workstation: review pending requests, release approved items,
 * inspect returns and settle damage obligations.
 */
public final class BorrowingDeskPanel extends JPanel implements Refreshable {

    private final User user;
    private final JTextField searchField = Ui.textField("Borrower, number, contact or ID");
    private final JTabbedPane tabs = new JTabbedPane();

    private final DeskTab pendingTab = new DeskTab("Pending requests",
            "Requests waiting for a decision");
    private final DeskTab releaseTab = new DeskTab("Ready to release",
            "Approved requests waiting for hand-over");
    private final JCheckBox showArchivedRelease = new JCheckBox("Archived records");
    private final DeskTab returnTab = new DeskTab("Active borrowings",
            "Released items waiting for return inspection");

    private final DefaultTableModel damageModel = Ui.readOnlyModel(
            "ID", "TRANSACTION", "APPARATUS", "QTY", "TYPE", "STATUS", "REPORTED BY",
            "WHEN", "NOTES");
    private final JTable damageTable = Ui.table(damageModel);
    private final JPanel damageBody = new JPanel(new CardLayout());
    private final Map<Integer, DamageReport> damageById = new HashMap<>();

    public BorrowingDeskPanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        JButton reject = Ui.secondary("Reject");
        reject.addActionListener(event -> reject());
        JButton approve = Ui.primary("Approve");
        approve.addActionListener(event -> approve());
        pendingTab.addAction(reject);
        pendingTab.addAction(approve);

        JButton release = Ui.primary("Release items");
        release.addActionListener(event -> release());
        releaseTab.addAction(release);

        showArchivedRelease.setOpaque(false);
        showArchivedRelease.setFont(Ui.font(Font.PLAIN, 12f));
        showArchivedRelease.setForeground(Ui.MUTED);
        showArchivedRelease.setFocusPainted(false);
        showArchivedRelease.addActionListener(event -> refresh());
        releaseTab.addControl(showArchivedRelease);
        JButton archiveRelease = Ui.secondary("Archive");
        archiveRelease.addActionListener(event -> archiveReadyToRelease());
        releaseTab.addAction(archiveRelease);
        JButton restoreRelease = Ui.secondary("Restore");
        restoreRelease.addActionListener(event -> restoreReadyToRelease());
        releaseTab.addAction(restoreRelease);

        JButton processReturn = Ui.primary("Process return");
        processReturn.addActionListener(event -> processReturn());
        returnTab.addAction(processReturn);

        searchField.setPreferredSize(new Dimension(260, 38));
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                refresh();
            }
        });

        JPanel searchPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        searchPanel.setOpaque(false);
        searchPanel.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
        JLabel searchLabel = new JLabel("Trace borrower");
        searchLabel.setFont(Ui.font(Font.PLAIN, 12f));
        searchLabel.setForeground(Ui.MUTED);
        searchPanel.add(searchLabel);
        searchPanel.add(searchField);

        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.add(searchPanel, BorderLayout.NORTH);
        content.add(tabs, BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);
        tabs.setFont(Ui.font(Font.PLAIN, 12.5f));
        tabs.addTab("Pending review", pendingTab);
        tabs.addTab("Ready to release", releaseTab);
        tabs.addTab("Returns", returnTab);
        tabs.addTab("Damage reports", buildDamageTab());
        refresh();
    }

    // ------------------------------------------------------------------
    // Review and release
    // ------------------------------------------------------------------

    private void approve() {
        BorrowTransaction transaction = pendingTab.selectedOrWarn();
        if (transaction == null) {
            return;
        }
        if (!Ui.confirm(this, "Approve " + transaction.number() + " for "
                + transaction.borrowerName() + "?")) {
            return;
        }
        try {
            BorrowDao.decide(transaction.id(), user.id(), true, "");
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not approve the request:\n" + e.getMessage());
        }
    }

    private void reject() {
        BorrowTransaction transaction = pendingTab.selectedOrWarn();
        if (transaction == null) {
            return;
        }
        String reason = JOptionPane.showInputDialog(this,
                "Reason for rejecting " + transaction.number() + ":",
                "Reject request", JOptionPane.QUESTION_MESSAGE);
        if (reason == null) {
            return;
        }
        if (reason.isBlank()) {
            Ui.error(this, "Enter a reason for rejecting the request.");
            return;
        }
        try {
            BorrowDao.decide(transaction.id(), user.id(), false, reason);
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not reject the request:\n" + e.getMessage());
        }
    }

    private void release() {
        BorrowTransaction transaction = releaseTab.selectedOrWarn();
        if (transaction == null) {
            return;
        }
        String input = JOptionPane.showInputDialog(this,
                "Expected return date for " + transaction.number() + " (yyyy-MM-dd):",
                LocalDate.now().plusDays(7).toString());
        if (input == null) {
            return;
        }
        LocalDate due;
        try {
            due = LocalDate.parse(input.trim());
        } catch (DateTimeParseException e) {
            Ui.error(this, "Use yyyy-MM-dd, for example 2026-12-20.");
            return;
        }
        if (!Ui.confirm(this, "Release the approved items for " + transaction.number()
                + " to " + transaction.borrowerName() + "?")) {
            return;
        }
        try {
            BorrowDao.release(transaction.id(), user.id(), due);
            refresh();
            Window owner = SwingUtilities.getWindowAncestor(this);
            if (owner instanceof MainFrame frame) {
                frame.refreshModule("apparatus");
                frame.refreshModule("reagents");
                frame.refreshModule("clearance");
            }
        } catch (SQLException e) {
            Ui.error(this, "Could not release the items:\n" + e.getMessage());
        }
    }

    private void archiveReadyToRelease() {
        BorrowTransaction transaction = releaseTab.selectedOrWarn();
        if (transaction == null) {
            return;
        }
        if (!Ui.confirm(this, "Are you sure you want to archive this approved borrowing request? "
                + "The transaction will remain approved and can still be restored later.")) {
            return;
        }
        try {
            BorrowDao.setArchived(transaction.id(), true, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not archive the request:\n" + e.getMessage());
        }
    }

    private void restoreReadyToRelease() {
        BorrowTransaction transaction = releaseTab.selectedOrWarn();
        if (transaction == null) {
            return;
        }
        if (!Ui.confirm(this, "Restore this approved borrowing request to Ready to Release?")) {
            return;
        }
        try {
            BorrowDao.setArchived(transaction.id(), false, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not restore the request:\n" + e.getMessage());
        }
    }

    private void processReturn() {
        BorrowTransaction transaction = returnTab.selectedOrWarn();
        if (transaction == null) {
            return;
        }
        ReturnDialog dialog = new ReturnDialog(SwingUtilities.getWindowAncestor(this), user,
                transaction);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            refresh();
        }
    }

    // ------------------------------------------------------------------
    // Damage reports
    // ------------------------------------------------------------------

    private JPanel buildDamageTab() {
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Open damage reports");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        Ui.slack(title);
        JLabel hint = new JLabel("Broken, condemned, missing or chipped units recorded at return");
        hint.setFont(Ui.font(Font.PLAIN, 11.5f));
        hint.setForeground(Ui.MUTED);
        Ui.slack(hint);
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(hint);
        head.add(titles, BorderLayout.WEST);

        JButton settle = Ui.secondary("Mark settled");
        settle.addActionListener(event -> settleDamage());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(settle);
        head.add(actions, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        damageTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        damageTable.getColumnModel().removeColumn(damageTable.getColumnModel().getColumn(0));
        damageTable.getColumnModel().getColumn(4).setCellRenderer(new BadgeRenderer());
        int[] widths = {110, 180, 60, 140, 90, 150, 120, 260};
        for (int i = 0; i < widths.length; i++) {
            damageTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        HoverPreview.install(damageTable, viewRow -> {
            int modelRow = damageTable.convertRowIndexToModel(viewRow);
            Object idValue = damageModel.getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            DamageReport report = damageById.get(id);
            if (report == null) {
                return null;
            }
            return "Report ID: " + report.id()
                    + "\nTransaction: " + (report.transactionNumber() == null ? "-" : report.transactionNumber())
                    + "\nBorrower: " + report.reportedBy()
                    + "\nItem name: " + report.itemName()
                    + "\nDamage description: " + (report.notes() == null || report.notes().isBlank() ? "-" : report.notes())
                    + "\nAssessment status: " + report.statusLabel()
                    + "\nAssociated fine: " + (report.settled() ? "Settled" : "Open")
                    + "\nSettlement status: " + report.statusLabel();
        });

        damageBody.setOpaque(false);
        damageBody.add(Ui.scroll(damageTable), "table");
        damageBody.add(Ui.emptyState("No open damage reports",
                "Damage recorded during a return appears here until it is settled."), "empty");
        card.add(damageBody, BorderLayout.CENTER);
        content.add(card, BorderLayout.CENTER);
        return content;
    }

    private void refreshDamage() {
        try {
            List<DamageReport> reports = DamageReportDao.list(true);
            damageById.clear();
            damageModel.setRowCount(0);
            for (DamageReport report : reports) {
                damageById.put(report.id(), report);
                damageModel.addRow(new Object[]{
                        report.id(),
                        report.transactionNumber() == null ? "" : report.transactionNumber(),
                        report.itemName(),
                        report.quantity(),
                        report.damageType(),
                        report.statusLabel(),
                        report.reportedBy(),
                        Ui.dateTime(report.reportedAt()),
                        report.notes() == null ? "" : report.notes()});
            }
            ((CardLayout) damageBody.getLayout())
                    .show(damageBody, reports.isEmpty() ? "empty" : "table");
        } catch (SQLException e) {
            Ui.error(this, "Could not load the damage reports:\n" + e.getMessage());
        }
    }

    private static List<BorrowTransaction> filter(List<BorrowTransaction> transactions, String term) {
        if (term == null || term.isBlank()) {
            return transactions;
        }
        List<BorrowTransaction> result = new ArrayList<>();
        for (BorrowTransaction transaction : transactions) {
            if (matches(transaction.number(), term)
                    || matches(transaction.borrowerName(), term)
                    || matches(transaction.borrowerContactNumber(), term)
                    || matches(transaction.borrowerIdNumber(), term)) {
                result.add(transaction);
            }
        }
        return result;
    }

    private static boolean matches(String value, String term) {
        return value != null && value.toLowerCase().contains(term);
    }

    private void settleDamage() {
        Integer id = Ui.selectedId(damageTable);
        if (id == null || !damageById.containsKey(id)) {
            Ui.error(this, "Select a damage report first.");
            return;
        }
        if (!Ui.confirm(this, "Mark this damage obligation as settled?")) {
            return;
        }
        try {
            DamageReportDao.settle(id, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not settle the report:\n" + e.getMessage());
        }
    }

    static void showItemDetails(Window owner, TransactionDetail detail, BorrowTransaction transaction) {
        try {
            JDialog dialog = new JDialog(owner, "Item details", Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            dialog.setResizable(true);

            JPanel content = new JPanel(new BorderLayout(0, 14));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));

            JPanel header = new JPanel(new BorderLayout(0, 4));
            header.setOpaque(false);
            JLabel title = new JLabel(detail.name());
            title.setFont(Ui.font(Font.BOLD, 17f));
            title.setForeground(Ui.TEXT);
            JLabel subtitle = new JLabel(detail.typeLabel() + "  |  ID " + detail.itemId()
                    + (transaction == null ? "" : "  |  " + transaction.number()));
            subtitle.setFont(Ui.font(Font.PLAIN, 12f));
            subtitle.setForeground(Ui.MUTED);
            header.add(title, BorderLayout.NORTH);
            header.add(subtitle, BorderLayout.CENTER);
            content.add(header, BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints gbc = new GridBagConstraints();
            gbc.insets = new Insets(6, 0, 6, 16);
            gbc.anchor = GridBagConstraints.NORTHWEST;
            gbc.fill = GridBagConstraints.HORIZONTAL;

            int row = 0;
            row = addSection(form, gbc, row, "Borrowing line");
            row = addRow(form, gbc, row, "Detail ID", String.valueOf(detail.id()));
            row = addRow(form, gbc, row, "Item ID", String.valueOf(detail.itemId()));
            row = addRow(form, gbc, row, "Item name", detail.name());
            row = addRow(form, gbc, row, "Item type", detail.typeLabel());
            row = addRow(form, gbc, row, "Requested quantity", detail.quantityText());
            row = addRow(form, gbc, row, "Returned quantity",
                    Ui.text(detail.quantityReturned()) + (detail.unit() == null ? "" : " " + detail.unit()));
            row = addRow(form, gbc, row, "Outstanding quantity", detail.outstandingText());
            row = addRow(form, gbc, row, "Condition on return",
                    detail.conditionOnReturn() == null || detail.conditionOnReturn().isBlank()
                            ? "Not returned yet" : detail.conditionOnReturn());

            if (transaction != null) {
                row = addSection(form, gbc, row, "Transaction");
                row = addRow(form, gbc, row, "Transaction number", transaction.number());
                row = addRow(form, gbc, row, "Borrower", transaction.borrowerName());
                if (transaction.borrowerIdNumber() != null && !transaction.borrowerIdNumber().isBlank()) {
                    row = addRow(form, gbc, row, "Borrower ID number", transaction.borrowerIdNumber());
                }
                if (transaction.borrowerContactNumber() != null && !transaction.borrowerContactNumber().isBlank()) {
                    row = addRow(form, gbc, row, "Contact number", transaction.borrowerContactNumber());
                }
                row = addRow(form, gbc, row, "Status", transaction.displayStatus());
                if (transaction.expectedReturnDate() != null) {
                    row = addRow(form, gbc, row, "Due date", Ui.date(transaction.expectedReturnDate()));
                }
                if (transaction.requestedAt() != null) {
                    row = addRow(form, gbc, row, "Requested at", Ui.dateTime(transaction.requestedAt()));
                }
            }

            if (detail.apparatus()) {
                ApparatusItem item = ApparatusDao.findById(detail.itemId());
                if (item != null) {
                    row = addSection(form, gbc, row, "Apparatus details");
                    row = addRow(form, gbc, row, "Category",
                            item.category() == null || item.category().isBlank() ? "-" : item.category());
                    row = addRow(form, gbc, row, "Description",
                            item.description() == null || item.description().isBlank() ? "-" : item.description());
                    row = addRow(form, gbc, row, "Capacity",
                            item.capacity() == null || item.capacity().isBlank() ? "-" : item.capacity());
                    row = addRow(form, gbc, row, "Condition", item.condition().label());
                    row = addRow(form, gbc, row, "Total quantity", String.valueOf(item.total()));
                    row = addRow(form, gbc, row, "Available quantity", String.valueOf(item.available()));
                    row = addRow(form, gbc, row, "Borrowed quantity", String.valueOf(item.borrowed()));
                    row = addRow(form, gbc, row, "Archived", item.archived() ? "Yes" : "No");
                }
            } else {
                Reagent item = ReagentDao.findById(detail.itemId());
                if (item != null) {
                    row = addSection(form, gbc, row, "Reagent details");
                    row = addRow(form, gbc, row, "Formula",
                            item.formula() == null || item.formula().isBlank() ? "-" : item.formula());
                    row = addRow(form, gbc, row, "Concentration",
                            item.concentration() == null || item.concentration().isBlank() ? "-" : item.concentration());
                    row = addRow(form, gbc, row, "Quantity on hand", Ui.text(item.quantity())
                            + (item.unit() == null ? "" : " " + item.unit()));
                    row = addRow(form, gbc, row, "Unit", item.unit() == null ? "-" : item.unit());
                    row = addRow(form, gbc, row, "Expiration",
                            item.expiration() == null ? "-" : Ui.date(item.expiration()));
                    row = addRow(form, gbc, row, "Minimum stock", Ui.text(item.minStock()));
                    row = addRow(form, gbc, row, "Contaminated", item.contaminated() ? "Yes" : "No");
                    row = addRow(form, gbc, row, "Storage notes",
                            item.storageNotes() == null || item.storageNotes().isBlank() ? "-" : item.storageNotes());
                    row = addRow(form, gbc, row, "Status", item.status());
                    row = addRow(form, gbc, row, "Archived", item.archived() ? "Yes" : "No");
                }
            }

            JScrollPane scroll = Ui.scroll(form);
            scroll.setPreferredSize(new Dimension(560, Math.min(520, Math.max(220, row * 26))));
            content.add(scroll, BorderLayout.CENTER);

            JPanel actions = Ui.buttonRow();
            JButton close = Ui.primary("Close");
            close.addActionListener(event -> dialog.dispose());
            actions.add(close);
            content.add(actions, BorderLayout.SOUTH);

            dialog.setContentPane(content);
            dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                    KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
            dialog.pack();
            dialog.setLocationRelativeTo(owner);
            dialog.setVisible(true);
        } catch (SQLException e) {
            Ui.error(owner, "Could not load item details:\n" + e.getMessage());
        }
    }

    private static int addSection(JPanel form, GridBagConstraints gbc, int row, String title) {
        if (row > 0) {
            row++;
        }
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.gridwidth = 2;
        gbc.weightx = 0;
        JLabel label = new JLabel(title);
        label.setFont(Ui.font(Font.BOLD, 12.5f));
        label.setForeground(Ui.BRAND);
        form.add(label, gbc);
        gbc.gridwidth = 1;
        return row + 1;
    }

    private static int addRow(JPanel form, GridBagConstraints gbc, int row, String label, String value) {
        gbc.gridwidth = 1;
        gbc.gridx = 0;
        gbc.gridy = row;
        gbc.weightx = 0;
        JLabel caption = new JLabel(label);
        caption.setFont(Ui.font(Font.PLAIN, 12f));
        caption.setForeground(Ui.MUTED);
        form.add(caption, gbc);

        gbc.gridx = 1;
        gbc.weightx = 1;
        JLabel val = new JLabel(value == null ? "" : value);
        val.setFont(Ui.font(Font.PLAIN, 13f));
        val.setForeground(Ui.TEXT);
        // allow long text to wrap by using HTML? Keep simple; set preferred width.
        form.add(val, gbc);
        return row + 1;
    }

    @Override
    public void refresh() {
        String term = searchField.getText().trim().toLowerCase();
        try {
            pendingTab.setTransactions(filter(BorrowDao.pending(), term));
            releaseTab.setTransactions(filter(BorrowDao.approved(showArchivedRelease.isSelected()), term));
            returnTab.setTransactions(filter(BorrowDao.activeLoans(), term));
            refreshDamage();
            if (pendingTab.transactionCount() > 0) {
                tabs.setTitleAt(0, "Pending review (" + pendingTab.transactionCount() + ")");
            } else {
                tabs.setTitleAt(0, "Pending review");
            }
        } catch (SQLException e) {
            Ui.error(this, "Could not load the borrowing desk:\n" + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Shared tab: a transaction table with its item lines underneath
    // ------------------------------------------------------------------

    private static final class DeskTab extends JPanel {

        private final DefaultTableModel listModel;
        private final JTable listTable;
        private final DefaultTableModel detailModel;
        private final JTable detailTable;
        private final JPanel listBody = new JPanel(new CardLayout());
        private final JPanel detailBody = new JPanel(new CardLayout());
        private final Ui.Pill count = Ui.pill("0 transactions", Ui.MUTED, Ui.SLATE_TINT);
        private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        private final Map<Integer, BorrowTransaction> loaded = new HashMap<>();
        private final Map<Integer, TransactionDetail> detailsById = new HashMap<>();

        private DeskTab(String title, String hint) {
            setOpaque(false);
            setLayout(new BorderLayout(0, 12));
            setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

            listModel = Ui.readOnlyModel("ID", "NUMBER", "BORROWER", "ID NUMBER", "STATUS", "DUE",
                    "ITEM", "OUTSTANDING");
            detailModel = Ui.readOnlyModel("ID", "ITEM", "TYPE", "REQUESTED", "RETURNED",
                    "OUTSTANDING", "CONDITION");
            listTable = Ui.table(listModel);
            detailTable = Ui.table(detailModel);
            detailTable.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            detailTable.setToolTipText("Double-click a row to view full item details");
            detailTable.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() != 2) {
                        return;
                    }
                    int viewRow = detailTable.rowAtPoint(event.getPoint());
                    if (viewRow < 0) {
                        return;
                    }
                    int modelRow = detailTable.convertRowIndexToModel(viewRow);
                    Object idValue = detailModel.getValueAt(modelRow, 0);
                    if (!(idValue instanceof Integer detailId)) {
                        return;
                    }
                    TransactionDetail detail = detailsById.get(detailId);
                    if (detail == null) {
                        return;
                    }
                    BorrowTransaction transaction = loaded.get(detail.transactionId());
                    Window owner = SwingUtilities.getWindowAncestor(detailTable);
                    BorrowingDeskPanel.showItemDetails(owner, detail, transaction);
                }
            });

            Surface listCard = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            head.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                    BorderFactory.createEmptyBorder(12, 18, 12, 18)));
            JPanel titles = new JPanel();
            titles.setOpaque(false);
            titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
            JLabel titleLabel = new JLabel(title);
            titleLabel.setFont(Ui.font(Font.BOLD, 14f));
            titleLabel.setForeground(Ui.TEXT);
            Ui.slack(titleLabel);
            JLabel hintLabel = new JLabel(hint);
            hintLabel.setFont(Ui.font(Font.PLAIN, 11.5f));
            hintLabel.setForeground(Ui.MUTED);
            Ui.slack(hintLabel);
            titles.add(titleLabel);
            titles.add(Box.createVerticalStrut(2));
            titles.add(hintLabel);
            head.add(titles, BorderLayout.WEST);

            actions.setOpaque(false);
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
            right.setOpaque(false);
            right.add(count);
            right.add(actions);
            head.add(right, BorderLayout.EAST);
            listCard.add(head, BorderLayout.NORTH);

            listTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            listTable.getColumnModel().removeColumn(listTable.getColumnModel().getColumn(0));
            listTable.getColumnModel().getColumn(3).setCellRenderer(new BadgeRenderer());
            int[] widths = {120, 190, 130, 120, 120, 65, 105};
            for (int i = 0; i < widths.length; i++) {
                listTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            }
            HoverPreview.install(listTable, viewRow -> {
                int modelRow = listTable.convertRowIndexToModel(viewRow);
                Object idValue = listModel.getValueAt(modelRow, 0);
                if (!(idValue instanceof Integer id)) {
                    return null;
                }
                BorrowTransaction transaction = loaded.get(id);
                if (transaction == null) {
                    return null;
                }
                return "Transaction ID: " + transaction.id()
                        + "\nTransaction number: " + transaction.number()
                        + "\nBorrower: " + transaction.borrowerName()
                        + "\nBorrower ID: " + (transaction.borrowerIdNumber() == null ? "-" : transaction.borrowerIdNumber())
                        + "\nStatus: " + transaction.displayStatus()
                        + "\nDue date: " + Ui.date(transaction.expectedReturnDate())
                        + "\nItems: " + transaction.lineCount()
                        + "\nOutstanding quantity: " + Ui.text(transaction.outstandingUnits());
            });

            listTable.getSelectionModel().addListSelectionListener(event -> {
                if (!event.getValueIsAdjusting()) {
                    loadDetails();
                }
            });

            listBody.setOpaque(false);
            listBody.add(Ui.scroll(listTable), "table");
            listBody.add(Ui.emptyState("Nothing here", hint), "empty");
            listCard.add(listBody, BorderLayout.CENTER);

            Surface detailCard = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
            detailCard.setPreferredSize(new Dimension(0, 230));
            JPanel detailHead = new JPanel(new BorderLayout());
            detailHead.setOpaque(false);
            detailHead.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                    BorderFactory.createEmptyBorder(10, 18, 9, 18)));
            JLabel detailTitle = new JLabel("Item lines");
            detailTitle.setFont(Ui.font(Font.BOLD, 13f));
            detailTitle.setForeground(Ui.TEXT);
            detailHead.add(detailTitle, BorderLayout.WEST);
            detailCard.add(detailHead, BorderLayout.NORTH);

            HoverPreview.install(detailTable, viewRow -> {
                int modelRow = detailTable.convertRowIndexToModel(viewRow);
                Object idValue = detailModel.getValueAt(modelRow, 0);
                if (!(idValue instanceof Integer detailId)) {
                    return null;
                }
                TransactionDetail detail = detailsById.get(detailId);
                if (detail == null) {
                    return null;
                }
                BorrowTransaction transaction = loaded.get(detail.transactionId());
                StringBuilder builder = new StringBuilder();
                builder.append("Item: ").append(detail.name())
                        .append("\nType: ").append(detail.typeLabel())
                        .append("\nRequested quantity: ").append(Ui.text(detail.quantity()))
                        .append("\nReturned quantity: ").append(Ui.text(detail.quantityReturned()))
                        .append("\nOutstanding quantity: ").append(detail.outstandingText())
                        .append("\nCondition on return: ").append(detail.conditionOnReturn() == null || detail.conditionOnReturn().isBlank() ? "Not returned yet" : detail.conditionOnReturn());
                if (transaction != null) {
                    builder.append("\nTransaction: ").append(transaction.number())
                            .append("\nBorrower: ").append(transaction.borrowerName());
                }
                return builder.toString();
            });

            detailBody.setOpaque(false);
            detailBody.add(Ui.scroll(detailTable), "table");
            detailBody.add(Ui.emptyState("No items",
                    "Select a transaction to see its item lines."), "empty");
            detailCard.add(detailBody, BorderLayout.CENTER);

            add(listCard, BorderLayout.CENTER);
            add(detailCard, BorderLayout.SOUTH);
        }

        private void addAction(JButton button) {
            actions.add(button);
        }

        public void addControl(JComponent component) {
            actions.add(component);
        }

        private void setTransactions(List<BorrowTransaction> transactions) {
            loaded.clear();
            listModel.setRowCount(0);
            for (BorrowTransaction transaction : transactions) {
                loaded.put(transaction.id(), transaction);
                listModel.addRow(new Object[]{
                        transaction.id(),
                        transaction.number(),
                        transaction.borrowerName(),
                        transaction.borrowerIdNumber() == null ? "" : transaction.borrowerIdNumber(),
                        transaction.displayStatus(),
                        Ui.date(transaction.expectedReturnDate()),
                        transaction.lineCount(),
                        Ui.text(transaction.outstandingUnits())});
            }
            count.setText(transactions.size()
                    + (transactions.size() == 1 ? " transaction" : " transactions"));
            ((CardLayout) listBody.getLayout())
                    .show(listBody, transactions.isEmpty() ? "empty" : "table");
            detailModel.setRowCount(0);
            ((CardLayout) detailBody.getLayout()).show(detailBody, "empty");
        }

        private int transactionCount() {
            return loaded.size();
        }

        private BorrowTransaction selectedOrWarn() {
            Integer id = Ui.selectedIdOrWarn(this, listTable);
            if (id == null) {
                return null;
            }
            BorrowTransaction transaction = loaded.get(id);
            if (transaction == null) {
                Ui.error(this, "That transaction is no longer in this list. Refresh and try again.");
            }
            return transaction;
        }

        private void loadDetails() {
            detailsById.clear();
            Integer id = Ui.selectedId(listTable);
            detailModel.setRowCount(0);
            if (id == null) {
                ((CardLayout) detailBody.getLayout()).show(detailBody, "empty");
                return;
            }
            try {
                List<TransactionDetail> details = BorrowDao.details(id);
                for (TransactionDetail detail : details) {
                    detailsById.put(detail.id(), detail);
                    detailModel.addRow(new Object[]{
                            detail.id(), detail.name(), detail.typeLabel(),
                            Ui.text(detail.quantity()), Ui.text(detail.quantityReturned()),
                            detail.outstandingText(),
                            detail.conditionOnReturn() == null ? "" : detail.conditionOnReturn()});
                }
                ((CardLayout) detailBody.getLayout())
                        .show(detailBody, details.isEmpty() ? "empty" : "table");
            } catch (SQLException e) {
                Ui.error(this, "Could not load the item lines:\n" + e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------
    // Return inspection dialog
    // ------------------------------------------------------------------

    private static final class ReturnDialog extends JDialog {

        private record Row(TransactionDetail detail, JTextField quantity,
                           JComboBox<ReturnCondition> condition) {
        }

        private final User user;
        private final BorrowTransaction transaction;
        private final List<Row> rows = new ArrayList<>();
        private final JTextField remarksField = Ui.textField("Inspection remarks (optional)");
        private boolean saved;

        private ReturnDialog(Window owner, User user, BorrowTransaction transaction) {
            super(owner, "Record return - " + transaction.number(),
                    ModalityType.APPLICATION_MODAL);
            this.user = user;
            this.transaction = transaction;
            setResizable(false);

            JPanel content = new JPanel(new BorderLayout(0, 16));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
            content.add(Ui.dialogHeading("Record return",
                    transaction.number() + " - " + transaction.borrowerName()
                            + ". Enter the inspected quantities."), BorderLayout.NORTH);

            JPanel list = new JPanel();
            list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
            list.setOpaque(false);
            try {
                for (TransactionDetail detail : BorrowDao.details(transaction.id())) {
                    if (!detail.apparatus() || detail.outstanding().signum() <= 0) {
                        continue;
                    }
                    list.add(buildRow(detail));
                    list.add(Box.createVerticalStrut(8));
                }
            } catch (SQLException e) {
                Ui.error(this, "Could not load the item lines:\n" + e.getMessage());
            }
            if (rows.isEmpty()) {
                JLabel none = new JLabel("No apparatus is outstanding on this transaction.");
                none.setFont(Ui.font(Font.PLAIN, 13f));
                none.setForeground(Ui.MUTED);
                list.add(none);
            }
            JScrollPane scroll = Ui.scroll(list);
            scroll.setPreferredSize(new Dimension(660, Math.min(340,
                    Math.max(120, rows.size() * 46))));
            content.add(scroll, BorderLayout.CENTER);

            JPanel south = new JPanel(new BorderLayout(0, 10));
            south.setOpaque(false);
            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            Ui.formField(form, constraints, 0, "Remarks", remarksField);
            south.add(form, BorderLayout.NORTH);

            JPanel actions = Ui.buttonRow();
            JButton cancel = Ui.secondary("Cancel");
            cancel.addActionListener(event -> dispose());
            JButton save = Ui.primary("Process return");
            save.addActionListener(event -> save());
            actions.add(cancel);
            actions.add(save);
            south.add(actions, BorderLayout.SOUTH);
            content.add(south, BorderLayout.SOUTH);

            setContentPane(content);
            getRootPane().setDefaultButton(save);
            pack();
            setLocationRelativeTo(owner);
        }

        private JPanel buildRow(TransactionDetail detail) {
            JPanel row = new JPanel(new GridBagLayout());
            row.setOpaque(false);
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.gridy = 0;
            constraints.anchor = GridBagConstraints.WEST;
            constraints.insets = new Insets(0, 0, 0, 10);

            JLabel name = new JLabel(detail.name() + "  (outstanding "
                    + detail.outstandingText() + ")");
            name.setFont(Ui.font(Font.PLAIN, 13f));
            name.setForeground(Ui.TEXT);
            constraints.gridx = 0;
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            row.add(name, constraints);

            JTextField quantity = Ui.textField("Qty");
            quantity.setText(detail.outstanding().stripTrailingZeros().toPlainString());
            quantity.setPreferredSize(new Dimension(80, 34));
            constraints.gridx = 1;
            constraints.weightx = 0;
            constraints.fill = GridBagConstraints.NONE;
            row.add(quantity, constraints);

            JComboBox<ReturnCondition> condition = new JComboBox<>(ReturnCondition.values());
            condition.setFont(Ui.font(Font.PLAIN, 12.5f));
            condition.setPreferredSize(new Dimension(170, 34));
            constraints.gridx = 2;
            row.add(condition, constraints);

            rows.add(new Row(detail, quantity, condition));
            return row;
        }

        private boolean isSaved() {
            return saved;
        }

        private void save() {
            List<ReturnLine> lines = new ArrayList<>();
            for (Row row : rows) {
                BigDecimal quantity;
                try {
                    quantity = new BigDecimal(row.quantity().getText().trim());
                } catch (NumberFormatException e) {
                    Ui.error(this, "Enter a number for " + row.detail().name() + ".");
                    return;
                }
                if (quantity.signum() <= 0) {
                    continue;
                }
                if (quantity.stripTrailingZeros().scale() > 0) {
                    Ui.error(this, "Apparatus quantities must be whole units ("
                            + row.detail().name() + ").");
                    return;
                }
                if (quantity.compareTo(row.detail().outstanding()) > 0) {
                    Ui.error(this, "Only " + row.detail().outstandingText() + " of "
                            + row.detail().name() + " is outstanding.");
                    return;
                }
                lines.add(new ReturnLine(row.detail().id(), quantity,
                        (ReturnCondition) row.condition().getSelectedItem(),
                        remarksField.getText().trim()));
            }
            if (lines.isEmpty()) {
                Ui.error(this, "Enter at least one returned quantity.");
                return;
            }
            try {
                BorrowDao.processReturn(transaction.id(), user.id(), lines);
                saved = true;
                Window owner = getOwner();
                if (owner instanceof MainFrame frame) {
                    frame.refreshModule("apparatus");
                    frame.refreshModule("overdue");
                    frame.refreshModule("clearance");
                }
                dispose();
            } catch (SQLException e) {
                Ui.error(this, "Could not record the return:\n" + e.getMessage());
            }
        }
    }
}
