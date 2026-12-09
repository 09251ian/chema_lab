package com.chemlab.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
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
import com.chemlab.dao.UserDao;
import com.chemlab.model.ClearanceSummary;
import com.chemlab.model.TransactionDetail;
import com.chemlab.model.User;

/** Laboratory clearance: why a borrower is (or is not) cleared, from live records. */
public final class ClearancePanel extends JPanel implements Refreshable {

    private static final String[] OBLIGATION_COLUMNS = {
            "TRANSACTION", "ITEM", "RELEASED", "RETURNED", "OUTSTANDING"};

    private final User user;
    private final JComboBox<User> borrowerBox = new JComboBox<>();
    private final Surface statusCard = new Surface(new BorderLayout(0, 6), Ui.SLATE_TINT,
            Ui.BORDER, 12);
    private final JLabel statusTitle = new JLabel("Not checked");
    private final JLabel statusDetail = new JLabel("Check a borrower to see their obligations.");
    private final JPanel reasons = new JPanel();
    private final DefaultTableModel obligationModel = Ui.readOnlyModel(OBLIGATION_COLUMNS);
    private final JTable obligationTable = Ui.table(obligationModel);
    private final JPanel obligationBody = new JPanel(new CardLayout());

    public ClearancePanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new javax.swing.BoxLayout(top, javax.swing.BoxLayout.Y_AXIS));
        top.add(buildToolbar());
        top.add(javax.swing.Box.createVerticalStrut(12));
        top.add(buildStatusCard());
        add(top, BorderLayout.NORTH);
        add(buildObligationCard(), BorderLayout.CENTER);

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
            borrowerBox.addActionListener(event -> check());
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

    private Surface buildStatusCard() {
        statusTitle.setFont(Ui.font(Font.BOLD, 20f));
        statusTitle.setForeground(Ui.TEXT);
        statusDetail.setFont(Ui.font(Font.PLAIN, 12.5f));
        statusDetail.setForeground(Ui.MUTED);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new javax.swing.BoxLayout(header, javax.swing.BoxLayout.Y_AXIS));
        Ui.slack(statusTitle);
        Ui.slack(statusDetail);
        header.add(statusTitle);
        header.add(javax.swing.Box.createVerticalStrut(2));
        header.add(statusDetail);

        reasons.setOpaque(false);
        reasons.setLayout(new javax.swing.BoxLayout(reasons, javax.swing.BoxLayout.Y_AXIS));
        reasons.add(new JLabel(" "));

        statusCard.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        statusCard.add(header, BorderLayout.NORTH);
        statusCard.add(reasons, BorderLayout.CENTER);
        return statusCard;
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
        obligationBody.setOpaque(false);
        obligationBody.add(Ui.scroll(obligationTable), "table");
        obligationBody.add(Ui.emptyState("Nothing outstanding",
                "No apparatus is currently with this borrower."), "empty");
        card.add(obligationBody, BorderLayout.CENTER);
        return card;
    }

    @Override
    public void refresh() {
        reloadBorrowers();
        check();
    }

    private void reloadBorrowers() {
        if (!user.isStaff()) {
            return;
        }
        User previous = (User) borrowerBox.getSelectedItem();
        try {
            List<User> accounts = UserDao.listAll();
            borrowerBox.removeAllItems();
            for (User account : accounts) {
                borrowerBox.addItem(account);
            }
            if (previous != null) {
                for (int i = 0; i < borrowerBox.getItemCount(); i++) {
                    if (borrowerBox.getItemAt(i).id() == previous.id()) {
                        borrowerBox.setSelectedIndex(i);
                        break;
                    }
                }
            }
        } catch (SQLException e) {
            Ui.error(this, "Could not load the accounts:\n" + e.getMessage());
        }
    }

    private Integer selectedUserId() {
        if (!user.isStaff()) {
            return user.id();
        }
        User selected = (User) borrowerBox.getSelectedItem();
        return selected == null ? user.id() : selected.id();
    }

    private void check() {
        Integer borrowerId = selectedUserId();
        try {
            ClearanceSummary summary = BorrowDao.clearance(borrowerId);
            List<TransactionDetail> outstanding = BorrowDao.outstandingForBorrower(borrowerId);

            statusTitle.setText(summary.statusLabel());
            statusTitle.setForeground(summary.cleared() ? Ui.SUCCESS : Ui.DANGER);
            statusCard.setFill(summary.cleared() ? Ui.SUCCESS_TINT : Ui.DANGER_TINT);
            statusCard.setStroke(summary.cleared() ? Ui.SUCCESS_BORDER : Ui.DANGER_BORDER);
            statusDetail.setText(summary.cleared()
                    ? "No unreturned apparatus, overdue items or open damage obligations."
                    : "This borrower still has unresolved obligations:");

            reasons.removeAll();
            if (summary.cleared()) {
                JLabel ok = new JLabel("All borrowed apparatus has been returned and settled.");
                ok.setFont(Ui.font(Font.PLAIN, 12.5f));
                ok.setForeground(Ui.MUTED);
                reasons.add(ok);
            } else {
                for (String reason : summary.reasons()) {
                    JLabel line = new JLabel("- " + reason);
                    line.setFont(Ui.font(Font.PLAIN, 12.5f));
                    line.setForeground(Ui.TEXT);
                    line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
                    reasons.add(line);
                }
            }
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
        } catch (SQLException e) {
            Ui.error(this, "Could not check clearance:\n" + e.getMessage());
        }
    }
}
