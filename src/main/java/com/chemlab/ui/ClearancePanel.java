package com.chemlab.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

import com.chemlab.dao.BorrowDao;
import com.chemlab.dao.FineDao;
import com.chemlab.dao.UserDao;
import com.chemlab.model.ClearanceSummary;
import com.chemlab.model.Fine;
import com.chemlab.model.TransactionDetail;
import com.chemlab.model.User;

/** Laboratory clearance: why a borrower is (or is not) cleared, from live records. */
public final class ClearancePanel extends JPanel implements Refreshable {

    private static final String[] OBLIGATION_COLUMNS = {
            "TRANSACTION", "ITEM", "RELEASED", "RETURNED", "OUTSTANDING"};
    private static final String[] FINE_COLUMNS = {
            "FINE ID", "TYPE", "DESCRIPTION", "AMOUNT", "PAID", "BALANCE", "STATUS"};

    private final User user;
    private final JComboBox<User> borrowerBox = new JComboBox<>();
    private final Surface statusCard = new Surface(new BorderLayout(0, 6), Ui.SLATE_TINT,
            Ui.BORDER, 12);
    private final JLabel statusTitle = new JLabel("Not checked");
    private final JLabel statusDetail = new JLabel("Check a borrower to see their obligations.");
    private final JLabel statusBorrower = new JLabel();
    private final JLabel apparatusValue = metricValue();
    private final JLabel overdueValue = metricValue();
    private final JLabel damageValue = metricValue();
    private final JLabel overdueFineValue = metricValue();
    private final JLabel damageFineValue = metricValue();
    private final JLabel balanceValue = metricValue();
    private final JButton detailsToggle = new JButton("View clearance details");
    private final JPanel reasons = new JPanel();
    private final DefaultTableModel obligationModel = Ui.readOnlyModel(OBLIGATION_COLUMNS);
    private final JTable obligationTable = Ui.table(obligationModel);
    private final JPanel obligationBody = new JPanel(new CardLayout());
    private final DefaultTableModel fineModel = Ui.readOnlyModel(FINE_COLUMNS);
    private final JTable fineTable = Ui.table(fineModel);
    private final JPanel fineBody = new JPanel(new CardLayout());

    /** Suppresses the combo's action events while the account list is rebuilt. */
    private boolean loadingBorrowers;
    private boolean detailsVisible;
    private int detailCount;
    private String loadError = "";

    public ClearancePanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout(0, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 28, 16, 28));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new javax.swing.BoxLayout(top, javax.swing.BoxLayout.Y_AXIS));
        top.add(buildToolbar());
        top.add(javax.swing.Box.createVerticalStrut(10));
        top.add(buildStatusCard());
        add(top, BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);

        if (user.isStaff()) {
            borrowerBox.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value,
                                                              int index, boolean selected,
                                                              boolean focused) {
                    super.getListCellRendererComponent(list, value, index, selected, focused);
                    if (value instanceof User account) {
                        String suffix = account.idNumber() == null || account.idNumber().isBlank()
                                ? "" : " - ID " + account.idNumber();
                        setText(account.fullName() + " (" + account.role().label() + ")" + suffix);
                    }
                    return this;
                }
            });
            // Populating the combo fires action events too. Only a real selection made
            // by the user may run a check, otherwise a transient item would be checked.
            borrowerBox.addActionListener(event -> {
                if (!loadingBorrowers) {
                    check();
                }
            });
        }
        refresh();
    }

    private Surface buildToolbar() {
        Surface bar = new Surface(new BorderLayout(12, 0), Ui.SURFACE, Ui.BORDER, 12);
        bar.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        if (user.isStaff()) {
            JLabel label = new JLabel("Borrower");
            label.setFont(Ui.font(Font.PLAIN, 12f));
            label.setForeground(Ui.MUTED);
            left.add(label);
            borrowerBox.setFont(Ui.font(Font.PLAIN, 13f));
            borrowerBox.setPreferredSize(new Dimension(300, 38));
            left.add(borrowerBox);
        } else {
            JLabel label = new JLabel("Your clearance status");
            label.setFont(Ui.font(Font.BOLD, 13f));
            label.setForeground(Ui.TEXT);
            left.add(label);
        }
        bar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        JButton check = Ui.primary("Check clearance");
        check.addActionListener(event -> check());
        right.add(check);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    /** Warning summary: title, borrower line, six compact metrics and collapsed reasons. */
    private Surface buildStatusCard() {
        statusTitle.setFont(Ui.font(Font.BOLD, 18f));
        statusTitle.setForeground(Ui.TEXT);
        statusDetail.setFont(Ui.font(Font.PLAIN, 12f));
        statusDetail.setForeground(Ui.MUTED);
        Ui.slack(statusDetail);
        statusDetail.setAlignmentX(Component.LEFT_ALIGNMENT);
        statusBorrower.setFont(Ui.font(Font.BOLD, 12f));
        statusBorrower.setForeground(Ui.MUTED);
        statusBorrower.setHorizontalAlignment(JLabel.RIGHT);

        JPanel header = new JPanel(new BorderLayout(12, 2));
        header.setOpaque(false);
        Ui.slack(statusTitle);
        header.add(statusTitle, BorderLayout.WEST);
        header.add(statusBorrower, BorderLayout.EAST);
        header.add(statusDetail, BorderLayout.SOUTH);

        reasons.setOpaque(false);
        reasons.setLayout(new javax.swing.BoxLayout(reasons, javax.swing.BoxLayout.Y_AXIS));
        reasons.add(new JLabel(" "));
        reasons.setVisible(false);

        detailsToggle.setFont(Ui.font(Font.PLAIN, 11.5f));
        detailsToggle.setForeground(Ui.MUTED);
        detailsToggle.setBorderPainted(false);
        detailsToggle.setContentAreaFilled(false);
        detailsToggle.setFocusPainted(false);
        detailsToggle.setMargin(new Insets(2, 0, 2, 0));
        detailsToggle.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        detailsToggle.addActionListener(event -> {
            detailsVisible = !detailsVisible;
            updateDetailsToggle();
        });
        JPanel toggleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        toggleRow.setOpaque(false);
        toggleRow.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        toggleRow.add(detailsToggle);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.add(buildMetrics());
        body.add(toggleRow);
        body.add(reasons);

        statusCard.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        statusCard.add(header, BorderLayout.NORTH);
        statusCard.add(body, BorderLayout.CENTER);
        return statusCard;
    }

    /** Three compact caption-over-value groups per row; the card stays two rows tall. */
    private JPanel buildMetrics() {
        JPanel grid = new JPanel(new GridLayout(0, 3, 18, 3));
        grid.setOpaque(false);
        grid.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        addMetric(grid, "Apparatus outstanding", apparatusValue);
        addMetric(grid, "Overdue transactions", overdueValue);
        addMetric(grid, "Damage reports", damageValue);
        addMetric(grid, "Overdue fines", overdueFineValue);
        addMetric(grid, "Damage fines", damageFineValue);
        addMetric(grid, "Total balance", balanceValue);
        return grid;
    }

    private static void addMetric(JPanel grid, String caption, JLabel value) {
        JPanel group = new JPanel();
        group.setOpaque(false);
        group.setLayout(new javax.swing.BoxLayout(group, javax.swing.BoxLayout.Y_AXIS));
        JLabel label = new JLabel(caption);
        label.setFont(Ui.font(Font.PLAIN, 11f));
        label.setForeground(Ui.MUTED);
        Ui.slack(label);
        group.add(label);
        group.add(javax.swing.Box.createVerticalStrut(1));
        group.add(value);
        grid.add(group);
    }

    private static JLabel metricValue() {
        JLabel label = new JLabel("—");
        label.setFont(Ui.font(Font.BOLD, 12f));
        label.setForeground(Ui.TEXT);
        Ui.slack(label);
        return label;
    }

    /** The two record tables share the remaining height and are never fixed or clipped. */
    private JPanel buildContent() {
        JPanel content = new JPanel(new GridBagLayout());
        content.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.BOTH;
        constraints.insets = new Insets(0, 0, 10, 0);
        constraints.gridy = 0;
        constraints.weighty = 0.62;
        content.add(buildObligationCard(), constraints);
        constraints.gridy = 1;
        constraints.weighty = 0.38;
        constraints.insets = new Insets(0, 0, 0, 0);
        content.add(buildFineCard(), constraints);
        return content;
    }

    private Surface buildObligationCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(11, 18, 10, 18)));
        JLabel title = new JLabel("Outstanding apparatus");
        title.setFont(Ui.font(Font.BOLD, 13f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        card.add(head, BorderLayout.NORTH);

        obligationTable.getColumnModel().getColumn(4).setCellRenderer(Ui.numericRenderer());
        Ui.alignHeader(obligationTable, 4, javax.swing.SwingConstants.RIGHT);
        int[] widths = {130, 300, 100, 100, 110};
        for (int i = 0; i < widths.length; i++) {
            obligationTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(obligationTable, viewRow -> {
            int modelRow = obligationTable.convertRowIndexToModel(viewRow);
            return "Transaction: " + obligationModel.getValueAt(modelRow, 0)
                    + "\nItem: " + obligationModel.getValueAt(modelRow, 1)
                    + "\nReleased: " + obligationModel.getValueAt(modelRow, 2)
                    + "\nReturned: " + obligationModel.getValueAt(modelRow, 3)
                    + "\nOutstanding: " + obligationModel.getValueAt(modelRow, 4);
        });

        obligationBody.setOpaque(false);
        obligationBody.add(Ui.scroll(obligationTable), "table");
        obligationBody.add(Ui.emptyState("Nothing outstanding",
                "No apparatus is currently with this borrower."), "empty");
        card.add(obligationBody, BorderLayout.CENTER);
        return card;
    }

    private Surface buildFineCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(10, 18, 9, 18)));
        JLabel title = new JLabel("Outstanding fines");
        title.setFont(Ui.font(Font.BOLD, 13f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        card.add(head, BorderLayout.NORTH);

        fineTable.getColumnModel().getColumn(5).setCellRenderer(Ui.numericRenderer());
        Ui.alignHeader(fineTable, 5, javax.swing.SwingConstants.RIGHT);
        int[] widths = {80, 95, 350, 100, 100, 110, 120};
        for (int i = 0; i < widths.length; i++) {
            fineTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(fineTable, viewRow -> {
            int modelRow = fineTable.convertRowIndexToModel(viewRow);
            return "Fine ID: " + fineModel.getValueAt(modelRow, 0)
                    + "\nFine type: " + fineModel.getValueAt(modelRow, 1)
                    + "\nDescription: " + fineModel.getValueAt(modelRow, 2)
                    + "\nAmount: " + fineModel.getValueAt(modelRow, 3)
                    + "\nPaid: " + fineModel.getValueAt(modelRow, 4)
                    + "\nBalance: " + fineModel.getValueAt(modelRow, 5)
                    + "\nStatus: " + fineModel.getValueAt(modelRow, 6);
        });

        fineBody.setOpaque(false);
        fineBody.add(Ui.scroll(fineTable), "table");
        fineBody.add(Ui.emptyState("No outstanding fines",
                "No unpaid or partially paid fines are on this account."), "empty");
        card.add(fineBody, BorderLayout.CENTER);
        return card;
    }

    @Override
    public void refresh() {
        if (user.isStaff() && !reloadBorrowers()) {
            showFailure("Could not load the borrower accounts:\n" + loadError, false);
            return;
        }
        check();
    }

    /**
     * Rebuilds the account list while keeping the borrower the user picked.
     * Returns {@code false} when the accounts could not be loaded, so the check
     * is not run against a stale or unrelated account.
     */
    private boolean reloadBorrowers() {
        if (!user.isStaff()) {
            return true;
        }
        User previous = (User) borrowerBox.getSelectedItem();
        loadingBorrowers = true;
        try {
            List<User> accounts = UserDao.listAll();
            borrowerBox.removeAllItems();
            int restore = -1;
            for (User account : accounts) {
                borrowerBox.addItem(account);
                if (previous != null && account.id() == previous.id()) {
                    restore = borrowerBox.getItemCount() - 1;
                }
            }
            if (restore >= 0) {
                borrowerBox.setSelectedIndex(restore);
            } else if (borrowerBox.getItemCount() > 0) {
                borrowerBox.setSelectedIndex(0);
            }
            loadError = "";
            return true;
        } catch (SQLException e) {
            borrowerBox.removeAllItems();
            loadError = e.getMessage();
            return false;
        } finally {
            loadingBorrowers = false;
        }
    }

    /** The selected borrower, or the signed-in account for a borrower's own check. */
    private Integer selectedUserId() {
        if (!user.isStaff()) {
            return user.id();
        }
        User selected = (User) borrowerBox.getSelectedItem();
        return selected == null ? null : selected.id();
    }

    private void check() {
        Integer borrowerId = selectedUserId();
        if (borrowerId == null) {
            showNoBorrower();
            return;
        }
        try {
            // Outstanding loans accrue their overdue fine here, so the check always
            // reports the balance the borrower would have to settle today.
            if (user.isStaff()) {
                FineDao.syncOverdueFines(user.id(), borrowerId);
            }
            ClearanceSummary summary = BorrowDao.clearance(borrowerId);
            List<TransactionDetail> outstanding = BorrowDao.outstandingForBorrower(borrowerId);
            render(summary, outstanding);
        } catch (SQLException e) {
            showFailure("Could not check clearance:\n" + e.getMessage(), true);
        }
    }

    private void render(ClearanceSummary summary, List<TransactionDetail> outstanding)
            throws SQLException {
        boolean cleared = summary.cleared();
        statusTitle.setText(cleared ? "CLEARED" : "NOT CLEARED");
        statusTitle.setForeground(cleared ? Ui.SUCCESS : Ui.DANGER);
        statusCard.setFill(cleared ? Ui.SUCCESS_TINT : Ui.DANGER_TINT);
        statusCard.setStroke(cleared ? Ui.SUCCESS_BORDER : Ui.DANGER_BORDER);
        statusBorrower.setText(summary.borrowerIdNumber() == null
                || summary.borrowerIdNumber().isBlank()
                ? summary.borrowerName()
                : summary.borrowerName() + "  ·  ID " + summary.borrowerIdNumber());
        statusDetail.setText(cleared
                ? "All apparatus has been returned and every fine is settled."
                : money(summary.outstandingFines()) + " outstanding across "
                        + summary.reasons().size() + " obligation(s).");

        setMetric(apparatusValue, summary.outstandingUnits() + " unit(s) / "
                + summary.outstandingLoans() + " loan(s)",
                summary.outstandingUnits() > 0 ? Ui.DANGER : Ui.TEXT);
        setMetric(overdueValue, Integer.toString(summary.overdueTransactions()),
                summary.overdueTransactions() > 0 ? Ui.DANGER : Ui.TEXT);
        setMetric(damageValue, Integer.toString(summary.unresolvedDamageReports()),
                summary.unresolvedDamageReports() > 0 ? Ui.DANGER : Ui.TEXT);
        setMetric(overdueFineValue, money(summary.overdueFineBalance())
                + " (" + summary.overdueFineCount() + ")",
                summary.overdueFineCount() > 0 ? Ui.DANGER : Ui.TEXT);
        setMetric(damageFineValue, money(summary.damageFineBalance())
                + " (" + summary.damageFineCount() + ")",
                summary.damageFineCount() > 0 ? Ui.DANGER : Ui.TEXT);
        setMetric(balanceValue, money(summary.outstandingFines()),
                summary.outstandingFines().signum() > 0 ? Ui.DANGER : Ui.SUCCESS);

        reasons.removeAll();
        if (cleared) {
            JLabel ok = new JLabel("All borrowed apparatus has been returned and settled.");
            ok.setFont(Ui.font(Font.PLAIN, 12f));
            ok.setForeground(Ui.MUTED);
            reasons.add(ok);
        } else {
            for (String reason : summary.reasons()) {
                JLabel line = new JLabel("- " + reason);
                line.setFont(Ui.font(Font.PLAIN, 12f));
                line.setForeground(Ui.TEXT);
                line.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
                reasons.add(line);
            }
        }
        detailsVisible = false;
        detailCount = cleared ? 1 : summary.reasons().size();
        updateDetailsToggle();
        reasons.revalidate();
        reasons.repaint();

        obligationModel.setRowCount(0);
        for (TransactionDetail detail : outstanding) {
            obligationModel.addRow(new Object[]{
                    detail.transactionNumber(),
                    detail.name(),
                    Ui.text(detail.quantity()),
                    Ui.text(detail.quantityReturned()),
                    detail.outstandingText()});
        }
        ((CardLayout) obligationBody.getLayout())
                .show(obligationBody, outstanding.isEmpty() ? "empty" : "table");

        fineModel.setRowCount(0);
        int openFines = 0;
        for (Fine fine : FineDao.forBorrower(summary.borrowerId())) {
            if (!fine.status().blocksClearance()) {
                continue;
            }
            openFines++;
            fineModel.addRow(new Object[]{
                    fine.id(), fine.type().label(), fine.description(),
                    "PHP " + fine.amount().toPlainString(),
                    "PHP " + fine.amountPaid().toPlainString(),
                    "PHP " + fine.balance().toPlainString(),
                    fine.status().label()});
        }
        ((CardLayout) fineBody.getLayout())
                .show(fineBody, openFines == 0 ? "empty" : "table");
    }

    private void showNoBorrower() {
        statusTitle.setText("Select a borrower");
        statusTitle.setForeground(Ui.TEXT);
        statusCard.setFill(Ui.SLATE_TINT);
        statusCard.setStroke(Ui.BORDER);
        statusDetail.setText(borrowerBox.getItemCount() == 0
                ? "No borrower accounts are available to check."
                : "Choose a borrower above, then check clearance.");
        statusBorrower.setText("");
        resetMetrics();
        reasons.removeAll();
        detailsVisible = false;
        detailCount = 0;
        updateDetailsToggle();
        reasons.revalidate();
        reasons.repaint();
        clearTables();
    }

    /** Never leaves the previous borrower's result or a green "Cleared" on screen. */
    private void showFailure(String message, boolean dialog) {
        statusTitle.setText("Check failed");
        statusTitle.setForeground(Ui.DANGER);
        statusCard.setFill(Ui.DANGER_TINT);
        statusCard.setStroke(Ui.DANGER_BORDER);
        statusDetail.setText("The clearance result could not be read from the database.");
        statusBorrower.setText("");
        resetMetrics();
        reasons.removeAll();
        JLabel error = new JLabel("No clearance result is available: " + firstLine(message));
        error.setFont(Ui.font(Font.PLAIN, 12f));
        error.setForeground(Ui.DANGER);
        reasons.add(error);
        // A failure has to stay readable, so its one-line detail is expanded.
        detailsVisible = true;
        detailCount = 1;
        updateDetailsToggle();
        reasons.revalidate();
        reasons.repaint();
        clearTables();
        if (dialog) {
            Ui.error(this, message);
        }
    }

    private void resetMetrics() {
        for (JLabel label : List.of(apparatusValue, overdueValue, damageValue,
                overdueFineValue, damageFineValue, balanceValue)) {
            setMetric(label, "—", Ui.MUTED);
        }
    }

    private void updateDetailsToggle() {
        detailsToggle.setText((detailsVisible ? "Hide clearance details"
                : "View clearance details") + " (" + detailCount + ")");
        detailsToggle.setEnabled(detailCount > 0);
        reasons.setVisible(detailsVisible && detailCount > 0);
        revalidate();
        repaint();
    }

    private static void setMetric(JLabel label, String text, Color color) {
        label.setText(text);
        label.setForeground(color);
        label.setToolTipText(text);
    }

    private void clearTables() {
        obligationModel.setRowCount(0);
        fineModel.setRowCount(0);
        ((CardLayout) obligationBody.getLayout()).show(obligationBody, "empty");
        ((CardLayout) fineBody.getLayout()).show(fineBody, "empty");
    }

    private static String money(BigDecimal value) {
        return "PHP " + (value == null ? BigDecimal.ZERO : value).toPlainString();
    }

    private static String firstLine(String message) {
        int breakAt = message.indexOf('\n');
        return breakAt < 0 ? message : message.substring(0, breakAt);
    }
}
