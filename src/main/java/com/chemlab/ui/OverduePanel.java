package com.chemlab.ui;

import com.chemlab.dao.BorrowDao;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.TransactionDetail;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Technician view of every released transaction past its expected return date. */
public final class OverduePanel extends JPanel implements Refreshable {

    private static final String[] COLUMNS = {
            "ID", "NUMBER", "BORROWER", "RELEASED", "DUE", "DAYS OVERDUE", "OUTSTANDING"};
    private static final String[] DETAIL_COLUMNS = {
            "ID", "ITEM", "TYPE", "REQUESTED", "RETURNED", "OUTSTANDING", "CONDITION"};

    private final User user;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final Ui.SearchBox search = Ui.searchBox("Search by borrower or transaction number");
    private final Ui.Pill count = Ui.pill("0 transactions", Ui.MUTED, Ui.SLATE_TINT);
    private final JPanel body = new JPanel(new CardLayout());
    private final Map<Integer, BorrowTransaction> loaded = new HashMap<>();

    private final DefaultTableModel detailModel = Ui.readOnlyModel(DETAIL_COLUMNS);
    private final JTable detailTable = Ui.table(detailModel);
    private final JPanel detailBody = new JPanel(new CardLayout());

    public OverduePanel(User user) {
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
        JLabel title = new JLabel("Overdue borrowings");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        Ui.slack(title);
        JLabel hint = new JLabel("Released items whose expected return date has passed");
        hint.setFont(Ui.font(Font.PLAIN, 11.5f));
        hint.setForeground(Ui.MUTED);
        Ui.slack(hint);
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(hint);
        head.add(titles, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(count);
        JButton reminder = Ui.primary("Send reminder");
        reminder.addActionListener(event -> sendReminder());
        right.add(reminder);
        head.add(right, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        filters.setOpaque(false);
        filters.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        filters.add(search);
        card.add(filters, BorderLayout.SOUTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        table.getColumnModel().getColumn(4).setCellRenderer(Ui.numericRenderer());
        Ui.alignHeader(table, 4, javax.swing.SwingConstants.RIGHT);
        int[] widths = {120, 200, 130, 130, 100, 110};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            BorrowTransaction transaction = loaded.get(id);
            if (transaction == null) {
                return null;
            }
            return "Transaction ID: " + transaction.id()
                    + "\nTransaction number: " + transaction.number()
                    + "\nBorrower name: " + transaction.borrowerName()
                    + "\nBorrower ID: " + (transaction.borrowerIdNumber() == null ? "-" : transaction.borrowerIdNumber())
                    + "\nReleased: " + Ui.dateTime(transaction.releaseDate())
                    + "\nDue date: " + Ui.date(transaction.expectedReturnDate())
                    + "\nDays overdue: " + transaction.daysOverdue()
                    + "\nOutstanding quantity: " + Ui.text(transaction.outstandingUnits())
                    + "\nStatus: " + transaction.displayStatus();
        });

        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                loadDetails();
            }
        });
        body.setOpaque(false);
        body.add(Ui.scroll(table), "table");
        body.add(Ui.emptyState("Nothing is overdue",
                "Every released transaction is still inside its return window."), "empty");
        card.add(body, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);
        add(buildDetailCard(), BorderLayout.SOUTH);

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

    private Surface buildDetailCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        card.setPreferredSize(new Dimension(0, 210));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(10, 18, 9, 18)));
        JLabel title = new JLabel("Outstanding items");
        title.setFont(Ui.font(Font.BOLD, 13f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        card.add(head, BorderLayout.NORTH);

        HoverPreview.install(detailTable, viewRow -> {
            int modelRow = detailTable.convertRowIndexToModel(viewRow);
            return "Item: " + detailModel.getValueAt(modelRow, 1)
                    + "\nType: " + detailModel.getValueAt(modelRow, 2)
                    + "\nRequested quantity: " + detailModel.getValueAt(modelRow, 3)
                    + "\nReturned quantity: " + detailModel.getValueAt(modelRow, 4)
                    + "\nOutstanding quantity: " + detailModel.getValueAt(modelRow, 5)
                    + "\nCondition on return: " + detailModel.getValueAt(modelRow, 6);
        });

        detailBody.setOpaque(false);
        detailBody.add(Ui.scroll(detailTable), "table");
        detailBody.add(Ui.emptyState("No items",
                "Select an overdue transaction to see what is still out."), "empty");
        card.add(detailBody, BorderLayout.CENTER);
        return card;
    }

    @Override
    public void refresh() {
        try {
            List<BorrowTransaction> overdue = BorrowDao.overdue(search.field().getText());
            loaded.clear();
            model.setRowCount(0);
            for (BorrowTransaction transaction : overdue) {
                loaded.put(transaction.id(), transaction);
                model.addRow(new Object[]{
                        transaction.id(),
                        transaction.number(),
                        transaction.borrowerName(),
                        Ui.dateTime(transaction.releaseDate()),
                        Ui.date(transaction.expectedReturnDate()),
                        transaction.daysOverdue(),
                        Ui.text(transaction.outstandingUnits())});
            }
            count.setText(overdue.size()
                    + (overdue.size() == 1 ? " transaction" : " transactions"));
            ((CardLayout) body.getLayout()).show(body, overdue.isEmpty() ? "empty" : "table");
            detailModel.setRowCount(0);
            ((CardLayout) detailBody.getLayout()).show(detailBody, "empty");
        } catch (SQLException e) {
            Ui.error(this, "Could not load the overdue transactions:\n" + e.getMessage());
        }
    }

    private void loadDetails() {
        Integer id = Ui.selectedId(table);
        detailModel.setRowCount(0);
        if (id == null) {
            ((CardLayout) detailBody.getLayout()).show(detailBody, "empty");
            return;
        }
        try {
            List<TransactionDetail> details = BorrowDao.details(id);
            for (TransactionDetail detail : details) {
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

    private void sendReminder() {
        Integer id = Ui.selectedId(table);
        if (id == null) {
            Ui.error(this, "Select an overdue transaction first.");
            return;
        }
        BorrowTransaction transaction = loaded.get(id);
        if (transaction == null) {
            return;
        }
        if (!Ui.confirm(this, "Send " + transaction.borrowerName()
                + " a reminder for " + transaction.number() + "?")) {
            return;
        }
        try {
            BorrowDao.sendOverdueReminder(id, user.id());
            Ui.info(this, "Reminder sent to " + transaction.borrowerName() + ".");
        } catch (SQLException e) {
            Ui.error(this, "Could not send the reminder:\n" + e.getMessage());
        }
    }
}
