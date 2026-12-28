package com.chemlab.ui;

import com.chemlab.dao.FineDao;
import com.chemlab.model.Fine;
import com.chemlab.model.FinePayment;
import com.chemlab.model.FineSettings;
import com.chemlab.model.FineStatus;
import com.chemlab.model.FineType;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fines and settlement workspace. Managers see every fine and can settle,
 * waive, assess damage and change the rate; other roles see only what they may
 * read, and borrowers only see their own records.
 */
public final class FinesPanel extends JPanel implements Refreshable {

    private static final String[] COLUMNS = {
            "ID", "FINE ID", "BORROWER", "BORROWER ID", "ITEM", "TRANSACTION",
            "FINE TYPE", "DESCRIPTION", "AMOUNT", "AMOUNT PAID", "REMAINING",
            "PAYMENT STATUS", "DATE ISSUED", "ACTIONS"};

    private static final String[] PAYMENT_COLUMNS = {
            "ID", "REFERENCE", "PAYMENT DATE", "FINE", "AMOUNT", "METHOD",
            "RECEIVED BY", "REMARKS"};

    private final User user;
    private final boolean canViewAll;
    private final boolean manager;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final JPanel body = new JPanel(new CardLayout());
    private final Map<Integer, Fine> loaded = new HashMap<>();
    private final Ui.SearchBox search = Ui.searchBox("Search borrower, ID, item, transaction or description");
    private final JComboBox<String> typeBox = new JComboBox<>();
    private final JComboBox<String> statusBox = new JComboBox<>();
    private final JCheckBox showArchived = new JCheckBox("Archived records");
    private final JButton archiveButton = Ui.secondary("Archive");
    private final JButton restoreButton = Ui.secondary("Restore");
    private final Ui.Pill count = Ui.pill("0 fines", Ui.MUTED, Ui.SLATE_TINT);
    private final JLabel balance = new JLabel("PHP 0.00");
    private final JLabel policy = new JLabel(" ");

    private final DefaultTableModel paymentModel = Ui.readOnlyModel(PAYMENT_COLUMNS);
    private final JTable paymentTable = Ui.table(paymentModel);
    private final JPanel paymentBody = new JPanel(new CardLayout());
    private final Map<Integer, FinePayment> payments = new HashMap<>();
    private final JButton receiptButton = Ui.secondary("View receipt");

    public FinesPanel(User user) {
        this.user = user;
        this.canViewAll = user.isStaff();
        this.manager = user.role() == com.chemlab.model.Role.ADMIN;
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(buildSummary(), BorderLayout.NORTH);
        top.add(buildToolbar(), BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);
        add(buildFineCard(), BorderLayout.CENTER);
        add(buildPaymentCard(), BorderLayout.SOUTH);

        typeBox.addItem("All types");
        for (FineType type : FineType.values()) {
            typeBox.addItem(type.label());
        }
        statusBox.addItem("All statuses");
        for (FineStatus status : FineStatus.values()) {
            statusBox.addItem(status.label());
        }
        typeBox.addActionListener(event -> refresh());
        statusBox.addActionListener(event -> refresh());

        Timer debounce = new Timer(250, event -> refresh());
        debounce.setRepeats(false);
        search.field().getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                debounce.restart();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                debounce.restart();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                debounce.restart();
            }
        });
        search.field().addActionListener(event -> refresh());
        refresh();
    }

    private Surface buildSummary() {
        Surface card = Ui.card(new BorderLayout(20, 0));
        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        JLabel caption = new JLabel(canViewAll
                ? "Total outstanding fines in the laboratory"
                : "Your outstanding fine balance");
        caption.setFont(Ui.font(Font.PLAIN, 12f));
        caption.setForeground(Ui.MUTED);
        Ui.slack(caption);
        balance.setFont(Ui.font(Font.BOLD, 24f));
        balance.setForeground(Ui.DANGER);
        Ui.slack(balance);
        left.add(caption);
        left.add(Box.createVerticalStrut(2));
        left.add(balance);

        policy.setFont(Ui.font(Font.PLAIN, 12f));
        policy.setForeground(Ui.MUTED);
        policy.setHorizontalAlignment(JLabel.RIGHT);
        card.add(left, BorderLayout.WEST);
        card.add(policy, BorderLayout.EAST);
        return card;
    }

    private Surface buildToolbar() {
        Surface bar = new Surface(new BorderLayout(12, 0), Ui.SURFACE, Ui.BORDER, 12);
        bar.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filters.setOpaque(false);
        filters.add(search);
        typeBox.setFont(Ui.font(Font.PLAIN, 13f));
        typeBox.setPreferredSize(new Dimension(130, 38));
        typeBox.setBackground(Ui.SURFACE);
        statusBox.setFont(Ui.font(Font.PLAIN, 13f));
        statusBox.setPreferredSize(new Dimension(145, 38));
        statusBox.setBackground(Ui.SURFACE);
        filters.add(typeBox);
        filters.add(statusBox);
        showArchived.setOpaque(false);
        showArchived.setFont(Ui.font(Font.PLAIN, 12f));
        showArchived.setForeground(Ui.MUTED);
        showArchived.setFocusPainted(false);
        showArchived.addActionListener(event -> refresh());
        filters.add(showArchived);
        bar.add(filters, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(count);
        if (manager) {
            JButton rate = Ui.secondary("Fine rate");
            rate.addActionListener(event -> editRate());
            JButton damage = Ui.secondary("Damage assessment");
            damage.addActionListener(event -> openDamageAssessment());
            JButton adjust = Ui.secondary("Adjust fine");
            adjust.addActionListener(event -> adjustSelected());
            JButton settle = Ui.primary("Settle fine");
            settle.addActionListener(event -> settleSelected());
            actions.add(rate);
            actions.add(damage);
            actions.add(adjust);
            actions.add(settle);
        }
        archiveButton.addActionListener(event -> archiveSelected());
        restoreButton.addActionListener(event -> restoreSelected());
        actions.add(archiveButton);
        actions.add(restoreButton);
        bar.add(actions, BorderLayout.EAST);
        return bar;
    }

    private Surface buildFineCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(11, 18, 10, 18)));
        JLabel title = new JLabel("Fines and penalties");
        title.setFont(Ui.font(Font.BOLD, 13f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        card.add(head, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        table.getColumnModel().getColumn(7).setCellRenderer(Ui.numericRenderer());
        table.getColumnModel().getColumn(8).setCellRenderer(Ui.numericRenderer());
        table.getColumnModel().getColumn(9).setCellRenderer(Ui.numericRenderer());
        Ui.alignHeader(table, 7, javax.swing.SwingConstants.RIGHT);
        Ui.alignHeader(table, 8, javax.swing.SwingConstants.RIGHT);
        Ui.alignHeader(table, 9, javax.swing.SwingConstants.RIGHT);
        table.getColumnModel().getColumn(10).setCellRenderer(new BadgeRenderer());
        table.getColumnModel().getColumn(12).setCellRenderer(new BadgeRenderer());
        int[] widths = {75, 140, 100, 200, 120, 90, 270, 105, 105, 105, 125, 115, 100};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            Fine fine = loaded.get(id);
            if (fine == null) {
                return null;
            }
            return "Fine ID: " + fine.id()
                    + "\nBorrower: " + fine.borrowerName()
                    + "\nBorrower ID: " + (fine.borrowerIdNumber() == null ? "-" : fine.borrowerIdNumber())
                    + "\nFine type: " + fine.type().label()
                    + "\nFine description: " + (fine.description() == null || fine.description().isBlank() ? "-" : fine.description())
                    + "\nOriginal amount: " + Ui.money(fine.amount())
                    + "\nAmount paid: " + Ui.money(fine.amountPaid())
                    + "\nRemaining balance: " + Ui.money(fine.balance())
                    + "\nPayment deadline: " + (fine.paymentDeadline() == null ? "-" : Ui.date(fine.paymentDeadline()))
                    + "\nPayment status: " + fine.status().label()
                    + "\nTransaction: " + (fine.transactionLabel() == null || fine.transactionLabel().isBlank() ? "-" : fine.transactionLabel());
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                int viewColumn = table.columnAtPoint(event.getPoint());
                int viewRow = table.rowAtPoint(event.getPoint());
                if (viewRow < 0) {
                    return;
                }
                table.setRowSelectionInterval(viewRow, viewRow);
                if (viewColumn == 12) {
                    actionForSelected();
                }
                loadPayments();
            }
        });
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                loadPayments();
            }
        });
        body.setOpaque(false);
        body.add(Ui.scroll(table), "table");
        body.add(Ui.emptyState("No fines found",
                "No fine matches the current filters."), "empty");
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private Surface buildPaymentCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        card.setPreferredSize(new Dimension(0, 220));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(10, 18, 9, 18)));
        JLabel title = new JLabel("Payment history and receipts");
        title.setFont(Ui.font(Font.BOLD, 13f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        receiptButton.setEnabled(false);
        receiptButton.addActionListener(event -> viewReceipt());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(receiptButton);
        head.add(actions, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        paymentTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        paymentTable.getColumnModel().removeColumn(paymentTable.getColumnModel().getColumn(0));
        paymentTable.getColumnModel().getColumn(4).setCellRenderer(Ui.numericRenderer());
        Ui.alignHeader(paymentTable, 4, javax.swing.SwingConstants.RIGHT);
        int[] widths = {150, 100, 90, 100, 90, 160, 330};
        for (int i = 0; i < widths.length; i++) {
            paymentTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(paymentTable, viewRow -> {
            int modelRow = paymentTable.convertRowIndexToModel(viewRow);
            Object idValue = paymentTable.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            FinePayment payment = payments.get(id);
            if (payment == null) {
                return null;
            }
            return "Payment reference: " + payment.referenceNo()
                    + "\nPayment date: " + payment.paymentDate()
                    + "\nFine: " + payment.itemName()
                    + "\nAmount: " + Ui.money(payment.amount())
                    + "\nMethod: " + payment.method().label()
                    + "\nReceived by: " + payment.receivedBy()
                    + "\nRemarks: " + (payment.remarks() == null || payment.remarks().isBlank() ? "-" : payment.remarks());
        });

        paymentTable.getSelectionModel().addListSelectionListener(event ->
                receiptButton.setEnabled(Ui.selectedId(paymentTable) != null));
        paymentTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    viewReceipt();
                }
            }
        });
        paymentBody.setOpaque(false);
        paymentBody.add(Ui.scroll(paymentTable), "table");
        paymentBody.add(Ui.emptyState("No payments yet",
                "Recorded payments and their receipts appear here."), "empty");
        card.add(paymentBody, BorderLayout.CENTER);
        return card;
    }

    @Override
    public void refresh() {
        try {
            // A loan that is still with the borrower accrues its fine as well, so
            // every overdue transaction below has a settleable record.
            if (canViewAll) {
                FineDao.syncOverdueFines(user.id());
            }
            FineType type = selectedType();
            FineStatus status = selectedStatus();
            List<Fine> fines = FineDao.list(search.field().getText(), type, status,
                    canViewAll ? null : user.id(), showArchived.isSelected());
            loaded.clear();
            model.setRowCount(0);
            for (Fine fine : fines) {
                loaded.put(fine.id(), fine);
                model.addRow(new Object[]{
                        fine.id(), fine.id(), fine.borrowerName(),
                        fine.borrowerIdNumber() == null ? "" : fine.borrowerIdNumber(),
                        fine.itemName(), fine.transactionLabel(), fine.type().label(),
                        fine.description(), Ui.money(fine.amount()),
                        Ui.money(fine.amountPaid()), Ui.money(fine.balance()),
                        fine.status().label(), Ui.dateTime(fine.issuedAt()),
                        actionLabel(fine)});
            }
            count.setText(fines.size() + (fines.size() == 1 ? " fine" : " fines"));
            ((CardLayout) body.getLayout()).show(body, fines.isEmpty() ? "empty" : "table");
            BigDecimal total = canViewAll ? FineDao.totalOutstandingBalance()
                    : FineDao.outstandingBalance(user.id());
            balance.setText(Ui.money(total));
            balance.setForeground(total.signum() > 0 ? Ui.DANGER : Ui.SUCCESS);
            if (manager) {
                FineSettings settings = FineDao.settings();
                policy.setText("Overdue rate: " + Ui.money(settings.overdueRatePerDay())
                        + " per day");
            } else {
                policy.setText(canViewAll
                        ? "Front Desk view: read-only fines information"
                        : "Only your own fines and payments are shown");
            }
        } catch (SQLException e) {
            Ui.error(this, "Could not load fines:\n" + e.getMessage());
        }
        loadPayments();
    }

    private FineType selectedType() {
        String value = (String) typeBox.getSelectedItem();
        for (FineType type : FineType.values()) {
            if (type.label().equals(value)) {
                return type;
            }
        }
        return null;
    }

    private FineStatus selectedStatus() {
        String value = (String) statusBox.getSelectedItem();
        for (FineStatus status : FineStatus.values()) {
            if (status.label().equals(value)) {
                return status;
            }
        }
        return null;
    }

    private String actionLabel(Fine fine) {
        if (!manager) {
            return "";
        }
        return switch (fine.status()) {
            case UNPAID, PARTIALLY_PAID -> "Settle";
            case PAID -> "Receipt";
            case WAIVED -> "Waived";
        };
    }

    private void loadPayments() {
        try {
            Integer fineId = Ui.selectedId(table);
            List<FinePayment> history;
            if (!canViewAll) {
                history = FineDao.paymentsForBorrower(user.id());
            } else if (fineId != null) {
                history = FineDao.paymentsForFine(fineId);
            } else {
                history = FineDao.allPayments();
            }
            payments.clear();
            paymentModel.setRowCount(0);
            for (FinePayment payment : history) {
                payments.put(payment.id(), payment);
                paymentModel.addRow(new Object[]{
                        payment.id(), payment.referenceNo(), payment.paymentDate(),
                        payment.itemName(), Ui.money(payment.amount()),
                        payment.method().label(), payment.receivedBy(),
                        payment.remarks() == null ? "" : payment.remarks()});
            }
            ((CardLayout) paymentBody.getLayout())
                    .show(paymentBody, history.isEmpty() ? "empty" : "table");
            receiptButton.setEnabled(false);
        } catch (SQLException e) {
            Ui.error(this, "Could not load payment history:\n" + e.getMessage());
        }
    }

    private void actionForSelected() {
        if (!manager) {
            return;
        }
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        if (fine.status() == FineStatus.PAID) {
            List<FinePayment> history;
            try {
                history = FineDao.paymentsForFine(fine.id());
                if (!history.isEmpty()) {
                    ReceiptDialog.show(this, fine, history.get(0));
                }
            } catch (SQLException e) {
                Ui.error(this, e.getMessage());
            }
        } else if (fine.status() == FineStatus.WAIVED) {
            Ui.info(this, "This fine was waived. Reason: " + fine.waiverReason());
        } else {
            settleSelected();
        }
    }

    private Fine selectedFine() {
        Integer id = Ui.selectedIdOrWarn(this, table);
        return id == null ? null : loaded.get(id);
    }

    private void settleSelected() {
        if (!manager) {
            return;
        }
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        if (fine.status() == FineStatus.PAID) {
            Ui.info(this, "This fine is already fully paid.");
            return;
        }
        if (fine.status() == FineStatus.WAIVED) {
            Ui.info(this, "This fine was waived.");
            return;
        }
        SettleFineDialog dialog = new SettleFineDialog(
                SwingUtilities.getWindowAncestor(this), user, fine, this::refreshAll);
        dialog.setVisible(true);
    }

    private void adjustSelected() {
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        Object[] options = {"Extend payment deadline", "Waive fine", "Cancel"};
        int choice = JOptionPane.showOptionDialog(this,
                "Choose the adjustment for fine #" + fine.id() + ".",
                "Adjust fine", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, options, options[0]);
        if (choice == 0) {
            extendSelected();
        } else if (choice == 1) {
            waiveSelected();
        }
    }

    private void waiveSelected() {
        if (!manager) {
            return;
        }
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        if (fine.status() == FineStatus.PAID || fine.status() == FineStatus.WAIVED) {
            Ui.error(this, "Only an unpaid or partially paid fine can be waived.");
            return;
        }
        JTextArea reason = new JTextArea(4, 32);
        reason.setFont(Ui.font(Font.PLAIN, 13f));
        reason.setLineWrap(true);
        reason.setWrapStyleWord(true);
        int result = JOptionPane.showConfirmDialog(this, new JScrollPane(reason),
                "Mandatory reason for waiving fine #" + fine.id(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            FineDao.waiveFine(fine.id(), user.id(), reason.getText());
            refreshAll();
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void extendSelected() {
        if (!manager) {
            return;
        }
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        if (fine.status() == FineStatus.PAID || fine.status() == FineStatus.WAIVED) {
            Ui.error(this, "Only an unpaid or partially paid fine can be extended.");
            return;
        }
        JTextField dateField = Ui.textField("yyyy-MM-dd");
        dateField.setText(LocalDate.now().plusDays(7).toString());
        JTextArea reason = new JTextArea(4, 32);
        reason.setFont(Ui.font(Font.PLAIN, 13f));
        reason.setLineWrap(true);
        reason.setWrapStyleWord(true);
        JPanel form = new JPanel(new java.awt.GridLayout(0, 1, 0, 8));
        form.setOpaque(false);
        form.add(new JLabel("New payment deadline"));
        form.add(dateField);
        form.add(new JLabel("Reason for the extension"));
        form.add(new JScrollPane(reason));
        int result = JOptionPane.showConfirmDialog(this, form,
                "Extend payment deadline for fine #" + fine.id(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            LocalDate newDeadline = LocalDate.parse(dateField.getText().trim());
            FineDao.extendPaymentDeadline(fine.id(), user.id(), newDeadline, reason.getText());
            refreshAll();
        } catch (java.time.format.DateTimeParseException e) {
            Ui.error(this, "Use yyyy-MM-dd for the new payment deadline.");
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void archiveSelected() {
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        if (!Ui.confirm(this, "Archive fine #" + fine.id() + "? It will be preserved but hidden from active lists.")) {
            return;
        }
        try {
            FineDao.setArchived(fine.id(), true, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void restoreSelected() {
        Fine fine = selectedFine();
        if (fine == null) {
            return;
        }
        if (!Ui.confirm(this, "Restore fine #" + fine.id() + "?")) {
            return;
        }
        try {
            FineDao.setArchived(fine.id(), false, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void editRate() {
        if (!manager) {
            return;
        }
        try {
            FineSettings settings = FineDao.settings();
            JTextField field = Ui.textField("Rate per overdue day");
            field.setText(settings.overdueRatePerDay().toPlainString());
            int result = JOptionPane.showConfirmDialog(this, field,
                    "Overdue fine rate per day (PHP)", JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return;
            }
            FineDao.updateOverdueRate(new BigDecimal(field.getText().trim()), user.id());
            refreshAll();
        } catch (NumberFormatException e) {
            Ui.error(this, "Enter a valid rate, for example 20.00.");
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void openDamageAssessment() {
        if (!manager) {
            return;
        }
        DamageAssessmentDialog dialog = new DamageAssessmentDialog(
                SwingUtilities.getWindowAncestor(this), user, this::refreshAll);
        dialog.setVisible(true);
    }

    private void viewReceipt() {
        Integer id = Ui.selectedIdOrWarn(this, paymentTable);
        if (id == null) {
            return;
        }
        FinePayment payment = payments.get(id);
        if (payment == null) {
            return;
        }
        try {
            Fine fine = FineDao.find(payment.fineId());
            ReceiptDialog.show(this, fine, payment);
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void refreshAll() {
        refresh();
        java.awt.Window window = SwingUtilities.getWindowAncestor(this);
        if (window instanceof MainFrame frame) {
            frame.refreshModule("clearance");
            frame.refreshModule("dashboard");
        }
    }
}
