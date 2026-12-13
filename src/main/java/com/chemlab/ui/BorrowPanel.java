package com.chemlab.ui;

import com.chemlab.dao.ApparatusDao;
import com.chemlab.dao.BorrowDao;
import com.chemlab.dao.ReagentDao;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.BorrowStatus;
import com.chemlab.model.BorrowTransaction;
import com.chemlab.model.CartLine;
import com.chemlab.model.Reagent;
import com.chemlab.model.TransactionDetail;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JCheckBox;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dialog;
import java.awt.Insets;
import java.awt.Window;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Borrowing cart: browse apparatus and reagents, add several items, submit one
 * request, then follow its status and cancel it while it is still pending.
 */
public final class BorrowPanel extends JPanel implements Refreshable {

    private static final String[] CATALOG_COLUMNS = {
            "ID", "TYPE", "ITEM", "CATEGORY", "AVAILABLE", "STATUS"};
    private static final String[] CART_COLUMNS = {"#", "TYPE", "ITEM", "QUANTITY"};
    private static final String[] REQUEST_COLUMNS = {
            "ID", "NUMBER", "STATUS", "REQUESTED", "DUE", "ITEMS", "OUTSTANDING", "REMARKS"};
    private static final String[] DETAIL_COLUMNS = {
            "ID", "ITEM", "TYPE", "REQUESTED", "RETURNED", "OUTSTANDING", "CONDITION"};

    private final User user;
    private final JTabbedPane tabs = new JTabbedPane();

    private final Map<String, CartLine> cart = new LinkedHashMap<>();
    private String selectedCartKey;
    private final Map<Integer, CatalogEntry> catalogById = new HashMap<>();
    private final Map<Integer, BorrowTransaction> requestsById = new HashMap<>();

    private final DefaultTableModel catalogModel = Ui.readOnlyModel(CATALOG_COLUMNS);
    private final JTable catalogTable = Ui.table(catalogModel);
    private final Ui.SearchBox search = Ui.searchBox("Search apparatus and reagents");
    private final JTextField quantityField = Ui.textField("Qty");
    private final JPanel catalogBody = new JPanel(new CardLayout());

    private final DefaultTableModel cartModel = Ui.readOnlyModel(CART_COLUMNS);
    private final JTable cartTable = Ui.table(cartModel);
    private final JPanel cartBody = new JPanel(new CardLayout());
    private final Ui.Pill cartCount = Ui.pill("0 items", Ui.MUTED, Ui.SLATE_TINT);
    private final JTextField dueField = Ui.textField("yyyy-MM-dd");
    private final JTextField remarksField = Ui.textField("Purpose or remarks (optional)");

    private final DefaultTableModel requestModel = Ui.readOnlyModel(REQUEST_COLUMNS);
    private final JTable requestTable = Ui.table(requestModel);
    private final JPanel requestBody = new JPanel(new CardLayout());
    private final DefaultTableModel detailModel = Ui.readOnlyModel(DETAIL_COLUMNS);
    private final JTable detailTable = Ui.table(detailModel);
    private final JPanel detailBody = new JPanel(new CardLayout());
    private final JButton cancelButton = Ui.secondary("Cancel request");
    private final JCheckBox showArchived = new JCheckBox("Archived records");
    private final JButton archiveButton = Ui.secondary("Archive request");
    private final JButton restoreButton = Ui.secondary("Restore request");

    public BorrowPanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        quantityField.setPreferredSize(new Dimension(80, 38));
        dueField.setPreferredSize(new Dimension(150, 38));
        dueField.setText(LocalDate.now().plusDays(7).toString());

        tabs.setFont(Ui.font(Font.PLAIN, 12.5f));
        tabs.addTab("New request", buildNewRequestTab());
        tabs.addTab("My requests", buildMyRequestsTab());
        tabs.addChangeListener(event -> refresh());
        add(tabs, BorderLayout.CENTER);
        refresh();
    }

    // ------------------------------------------------------------------
    // New request tab
    // ------------------------------------------------------------------

    private JPanel buildNewRequestTab() {
        JPanel content = new JPanel(new BorderLayout(14, 0));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
        content.add(buildCatalogCard(), BorderLayout.CENTER);
        content.add(buildCartCard(), BorderLayout.EAST);
        return content;
    }

    private Surface buildCatalogCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);

        JPanel head = new JPanel(new BorderLayout(10, 0));
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)));
        head.add(search, BorderLayout.CENTER);

        JPanel add = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        add.setOpaque(false);
        add.add(quantityField);
        JButton addButton = Ui.primary("Add to cart", Icons.of(Icons.Glyph.PLUS, Color.WHITE, 15));
        addButton.addActionListener(event -> addSelectedToCart());
        add.add(addButton);
        head.add(add, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        catalogTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        catalogTable.getColumnModel().removeColumn(catalogTable.getColumnModel().getColumn(0));
        catalogTable.getColumnModel().getColumn(4).setCellRenderer(new BadgeRenderer());
        catalogTable.getColumnModel().getColumn(3).setCellRenderer(Ui.numericRenderer());
        Ui.alignHeader(catalogTable, 3, javax.swing.SwingConstants.RIGHT);
        int[] widths = {80, 260, 150, 100, 360};
        for (int i = 0; i < widths.length; i++) {
            catalogTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(catalogTable, viewRow -> {
            int modelRow = catalogTable.convertRowIndexToModel(viewRow);
            Object idValue = catalogModel.getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer compositeId)) {
                return null;
            }
            CatalogEntry entry = catalogById.get(compositeId);
            if (entry == null) {
                return null;
            }
            return "Item name: " + entry.name()
                    + "\nType: " + (entry.apparatus() ? "Apparatus" : "Reagent")
                    + "\nCategory: " + (entry.category() == null || entry.category().isBlank() ? "-" : entry.category())
                    + "\nAvailable: " + Ui.text(entry.available()) + (entry.unit() == null ? "" : " " + entry.unit())
                    + "\nStatus: " + entry.note();
        });

        catalogTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent event) {
                if (event.getClickCount() != 2) {
                    return;
                }
                int viewRow = catalogTable.rowAtPoint(event.getPoint());
                if (viewRow < 0) {
                    return;
                }
                int modelRow = catalogTable.convertRowIndexToModel(viewRow);
                Object idValue = catalogModel.getValueAt(modelRow, 0);
                if (!(idValue instanceof Integer compositeId)) {
                    return;
                }
                CatalogEntry entry = catalogById.get(compositeId);
                if (entry == null) {
                    return;
                }
                Window owner = SwingUtilities.getWindowAncestor(catalogTable);
                BorrowPanel.showItemDetails(owner, entry.apparatus(), entry.itemId());
            }
        });

        catalogBody.setOpaque(false);
        catalogBody.add(Ui.scroll(catalogTable), "table");
        catalogBody.add(Ui.emptyState("Nothing to borrow",
                "No apparatus or reagent matches this search."), "empty");
        card.add(catalogBody, BorderLayout.CENTER);

        Timer debounce = new Timer(250, event -> refreshCatalog());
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
        search.field().addActionListener(event -> refreshCatalog());
        quantityField.addActionListener(event -> addSelectedToCart());
        return card;
    }

    private Surface buildCartCard() {
        Surface card = new Surface(new BorderLayout(0, 12), Ui.SURFACE, Ui.BORDER, 12);
        card.setPreferredSize(new Dimension(410, 0));
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Borrowing cart");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        Ui.slack(title);
        JLabel hint = new JLabel("One request can hold several items.");
        hint.setFont(Ui.font(Font.PLAIN, 11.5f));
        hint.setForeground(Ui.MUTED);
        Ui.slack(hint);
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(hint);
        head.add(titles, BorderLayout.WEST);
        head.add(cartCount, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        cartTable.getColumnModel().getColumn(0).setMaxWidth(40);
        cartTable.getColumnModel().getColumn(1).setPreferredWidth(90);
        int[] widths = {40, 90, 200, 100};
        for (int i = 0; i < widths.length; i++) {
            cartTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        cartTable.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) {
                return;
            }
            int viewRow = cartTable.getSelectedRow();
            if (viewRow < 0) {
                return;
            }
            int modelRow = cartTable.convertRowIndexToModel(viewRow);
            List<CartLine> lines = new ArrayList<>(cart.values());
            if (modelRow >= 0 && modelRow < lines.size()) {
                selectedCartKey = lines.get(modelRow).key();
            }
        });
        cartBody.setOpaque(false);
        cartBody.add(Ui.scroll(cartTable), "table");
        cartBody.add(Ui.emptyState("Cart is empty",
                "Pick an item on the left and add it here."), "empty");
        card.add(cartBody, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(0, 10));
        footer.setOpaque(false);

        JPanel adjust = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        adjust.setOpaque(false);
        JButton decrease = Ui.secondary("-");
        decrease.setToolTipText("Decrease the selected quantity");
        decrease.addActionListener(event -> adjustQuantity(-1));
        JButton increase = Ui.secondary("+");
        increase.setToolTipText("Increase the selected quantity");
        increase.addActionListener(event -> adjustQuantity(1));
        JButton remove = Ui.secondary("Remove");
        remove.addActionListener(event -> removeSelected());
        adjust.add(decrease);
        adjust.add(increase);
        adjust.add(remove);
        footer.add(adjust, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        int row = Ui.formField(form, constraints, 0, "Expected return date", dueField);
        Ui.formField(form, constraints, row, "Remarks", remarksField);
        footer.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        JButton submit = Ui.primary("Submit request");
        submit.addActionListener(event -> submitRequest());
        actions.add(submit);
        footer.add(actions, BorderLayout.SOUTH);

        card.add(footer, BorderLayout.SOUTH);
        return card;
    }

    // ------------------------------------------------------------------
    // My requests tab
    // ------------------------------------------------------------------

    private JPanel buildMyRequestsTab() {
        JPanel content = new JPanel(new BorderLayout());
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));

        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));
        JLabel title = new JLabel("My borrowing requests");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        cancelButton.setEnabled(false);
        cancelButton.addActionListener(event -> cancelRequest());
        showArchived.setOpaque(false);
        showArchived.setFont(Ui.font(Font.PLAIN, 12f));
        showArchived.setForeground(Ui.MUTED);
        showArchived.setFocusPainted(false);
        showArchived.addActionListener(event -> refreshRequests());
        archiveButton.addActionListener(event -> archiveRequest());
        restoreButton.addActionListener(event -> restoreRequest());
        actions.add(showArchived);
        actions.add(archiveButton);
        actions.add(restoreButton);
        actions.add(cancelButton);
        head.add(actions, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        requestTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        requestTable.getColumnModel().removeColumn(requestTable.getColumnModel().getColumn(0));
        requestTable.getColumnModel().getColumn(1).setCellRenderer(new BadgeRenderer());
        int[] widths = {110, 130, 120, 120, 60, 100, 240};
        for (int i = 0; i < widths.length; i++) {
            requestTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(requestTable, viewRow -> {
            int modelRow = requestTable.convertRowIndexToModel(viewRow);
            Object idValue = requestModel.getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            BorrowTransaction transaction = requestsById.get(id);
            if (transaction == null) {
                return null;
            }
            return "Transaction ID: " + transaction.id()
                    + "\nTransaction number: " + transaction.number()
                    + "\nBorrower name: " + transaction.borrowerName()
                    + "\nBorrower ID: " + (transaction.borrowerIdNumber() == null ? "-" : transaction.borrowerIdNumber())
                    + "\nStatus: " + transaction.displayStatus()
                    + "\nRequested: " + Ui.dateTime(transaction.requestedAt())
                    + "\nDue date: " + Ui.date(transaction.expectedReturnDate())
                    + "\nItems: " + transaction.lineCount()
                    + "\nOutstanding quantity: " + Ui.text(transaction.outstandingUnits());
        });

        requestTable.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                loadRequestDetails();
            }
        });

        requestBody.setOpaque(false);
        requestBody.add(Ui.scroll(requestTable), "table");
        requestBody.add(Ui.emptyState("No requests yet",
                "Submit a borrowing request and it will appear here."), "empty");
        card.add(requestBody, BorderLayout.CENTER);
        card.add(buildDetailCard(), BorderLayout.SOUTH);
        content.add(card, BorderLayout.CENTER);
        return content;
    }

    private Surface buildDetailCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        card.setPreferredSize(new Dimension(0, 220));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(11, 18, 10, 18)));
        JLabel title = new JLabel("Requested items");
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
                "Select a request to see its item lines."), "empty");
        card.add(detailBody, BorderLayout.CENTER);
        return card;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    private void addSelectedToCart() {
        int viewRow = catalogTable.getSelectedRow();
        if (viewRow < 0) {
            Ui.error(this, "Select an item in the catalogue first.");
            return;
        }
        int modelRow = catalogTable.convertRowIndexToModel(viewRow);
        Object idValue = catalogModel.getValueAt(modelRow, 0);
        if (!(idValue instanceof Integer compositeId)) {
            return;
        }
        CatalogEntry entry = catalogById.get(compositeId);
        if (entry == null) {
            return;
        }
        if (!entry.borrowable()) {
            Ui.error(this, "\"" + entry.name() + "\" cannot be borrowed:\n" + entry.note());
            return;
        }
        BigDecimal quantity;
        try {
            quantity = new BigDecimal(quantityField.getText().trim());
        } catch (NumberFormatException e) {
            Ui.error(this, "Enter a quantity, for example 1 or 25.");
            return;
        }
        if (quantity.signum() <= 0) {
            Ui.error(this, "Quantities must be greater than zero.");
            return;
        }
        if (entry.apparatus() && quantity.stripTrailingZeros().scale() > 0) {
            Ui.error(this, "Apparatus quantities must be whole units.");
            return;
        }
        CartLine existing = cart.get(entry.key());
        BigDecimal requested = existing == null ? quantity
                : existing.safeQuantity().add(quantity);
        if (requested.compareTo(entry.available()) > 0) {
            Ui.error(this, "Only " + Ui.text(entry.available())
                    + (entry.unit() == null ? " unit(s)" : " " + entry.unit())
                    + " of \"" + entry.name() + "\" are available"
                    + (existing == null ? "." : " (including what is already in the cart)."));
            return;
        }
        cart.put(entry.key(), existing == null
                ? entry.asCartLine(requested)
                : existing.withQuantity(requested));
        selectedCartKey = entry.key();
        refreshCart();
        reselectCartKey(selectedCartKey);
    }

    private void adjustQuantity(int delta) {
        String key = resolveCartKey();
        if (key == null || !cart.containsKey(key)) {
            if (cart.isEmpty()) {
                return;
            }
            key = cart.keySet().iterator().next();
        }
        CartLine line = cart.get(key);
        if (line == null) {
            return;
        }
        BigDecimal next = line.safeQuantity().add(BigDecimal.valueOf(delta));
        if (next.signum() <= 0) {
            cart.remove(line.key());
            selectedCartKey = cart.isEmpty() ? null : cart.keySet().iterator().next();
            refreshCart();
            if (selectedCartKey != null) {
                reselectCartKey(selectedCartKey);
            }
            return;
        }
        if (next.compareTo(line.safeAvailable()) > 0) {
            Ui.error(this, "Only " + Ui.text(line.safeAvailable())
                    + (line.unit() == null ? " unit(s)" : " " + line.unit())
                    + " of \"" + line.name() + "\" are available.");
            return;
        }
        cart.put(line.key(), line.withQuantity(next));
        selectedCartKey = line.key();
        refreshCart();
        reselectCartKey(selectedCartKey);
    }

    private void removeSelected() {
        String key = resolveCartKey();
        if (key == null || !cart.containsKey(key)) {
            if (cart.isEmpty()) {
                return;
            }
            key = cart.keySet().iterator().next();
        }
        cart.remove(key);
        selectedCartKey = cart.isEmpty() ? null : cart.keySet().iterator().next();
        refreshCart();
        if (selectedCartKey != null) {
            reselectCartKey(selectedCartKey);
        }
    }

    private String resolveCartKey() {
        if (selectedCartKey != null && cart.containsKey(selectedCartKey)) {
            return selectedCartKey;
        }
        int viewRow = cartTable.getSelectedRow();
        if (viewRow >= 0) {
            int modelRow = cartTable.convertRowIndexToModel(viewRow);
            List<CartLine> lines = new ArrayList<>(cart.values());
            if (modelRow >= 0 && modelRow < lines.size()) {
                return lines.get(modelRow).key();
            }
        }
        if (cart.size() == 1) {
            return cart.keySet().iterator().next();
        }
        return null;
    }

    private void reselectCartKey(String key) {
        if (key == null) {
            return;
        }
        int i = 0;
        for (CartLine line : cart.values()) {
            if (line.key().equals(key)) {
                try {
                    int viewRow = cartTable.convertRowIndexToView(i);
                    if (viewRow < 0) {
                        viewRow = i;
                    }
                    cartTable.setRowSelectionInterval(viewRow, viewRow);
                } catch (Exception ignored) {
                }
                return;
            }
            i++;
        }
    }

    private Integer selectedCartIndex() {
        int viewRow = cartTable.getSelectedRow();
        if (viewRow < 0) {
            Ui.error(this, "Select an item in the cart first.");
            return null;
        }
        return cartTable.convertRowIndexToModel(viewRow);
    }

    private void submitRequest() {
        if (cart.isEmpty()) {
            Ui.error(this, "Add at least one item to the cart.");
            return;
        }
        LocalDate due;
        try {
            due = LocalDate.parse(dueField.getText().trim());
        } catch (DateTimeParseException e) {
            Ui.error(this, "Use yyyy-MM-dd for the expected return date, for example 2026-12-20.");
            return;
        }
        if (due.isBefore(LocalDate.now())) {
            Ui.error(this, "The expected return date cannot be in the past.\nChoose today or a later date.");
            return;
        }
        if (!Ui.confirm(this, "Submit " + cart.size() + " item line(s) for laboratory review?")) {
            return;
        }
        try {
            int transactionId = BorrowDao.submit(user.id(), new ArrayList<>(cart.values()), due,
                    remarksField.getText());
            cart.clear();
            refreshCart();
            remarksField.setText("");
            dueField.setText(LocalDate.now().plusDays(7).toString());
            refreshRequests();
            tabs.setSelectedIndex(1);
            JOptionPane.showMessageDialog(this,
                    "Request submitted. The laboratory will review it.\nTransaction #"
                            + transactionId + ".",
                    "Request submitted", JOptionPane.INFORMATION_MESSAGE);
        } catch (SQLException e) {
            Ui.error(this, "Could not submit the request:\n" + e.getMessage());
        }
    }

    private void cancelRequest() {
        Integer id = Ui.selectedId(requestTable);
        if (id == null) {
            Ui.error(this, "Select a request first.");
            return;
        }
        BorrowTransaction transaction = requestsById.get(id);
        if (transaction == null || transaction.status() != BorrowStatus.PENDING) {
            Ui.error(this, "Only pending requests can be cancelled.");
            return;
        }
        if (!Ui.confirm(this, "Cancel request " + transaction.number() + "?")) {
            return;
        }
        try {
            BorrowDao.cancel(id, user.id());
            refreshRequests();
            detailModel.setRowCount(0);
        } catch (SQLException e) {
            Ui.error(this, "Could not cancel the request:\n" + e.getMessage());
        }
    }

    private void archiveRequest() {
        Integer id = Ui.selectedId(requestTable);
        if (id == null) {
            Ui.error(this, "Select a request first.");
            return;
        }
        BorrowTransaction transaction = requestsById.get(id);
        if (transaction == null) {
            return;
        }
        if (!Ui.confirm(this, "Archive request " + transaction.number()
                + "? It will be hidden from your normal history but preserved in the system.")) {
            return;
        }
        try {
            BorrowDao.setArchived(id, true, user.id());
            refreshRequests();
            detailModel.setRowCount(0);
        } catch (SQLException e) {
            Ui.error(this, "Could not archive the request:\n" + e.getMessage());
        }
    }

    private void restoreRequest() {
        Integer id = Ui.selectedId(requestTable);
        if (id == null) {
            Ui.error(this, "Select a request first.");
            return;
        }
        BorrowTransaction transaction = requestsById.get(id);
        if (transaction == null) {
            return;
        }
        boolean cancelled = transaction.status() == BorrowStatus.CANCELLED;
        String confirmMessage = cancelled
                ? "Reinstate cancelled request " + transaction.number()
                        + " as a pending request?"
                : "Restore request " + transaction.number() + " to your history?";
        if (!Ui.confirm(this, confirmMessage)) {
            return;
        }
        try {
            if (cancelled) {
                BorrowDao.reinstateCancelled(id, user.id());
                showArchived.setSelected(false);
            } else {
                BorrowDao.setArchived(id, false, user.id());
            }
            refreshRequests();
            detailModel.setRowCount(0);
            JOptionPane.showMessageDialog(this,
                    cancelled
                            ? "Request " + transaction.number()
                                    + " has been reinstated as Pending."
                            : "Request " + transaction.number() + " has been restored.",
                    "Request restored", JOptionPane.INFORMATION_MESSAGE);
        } catch (SQLException e) {
            Ui.error(this, "Could not restore the request:\n" + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    @Override
    public void refresh() {
        refreshCatalog();
        refreshCart();
        refreshRequests();
    }

    private void refreshCatalog() {
        try {
            List<ApparatusItem> apparatus = ApparatusDao.list(false, search.field().getText());
            List<Reagent> reagents = ReagentDao.list(false, search.field().getText());
            catalogById.clear();
            catalogModel.setRowCount(0);
            for (ApparatusItem item : apparatus) {
                String reason = item.lockoutReason();
                int compositeId = item.id();
                catalogById.put(compositeId, new CatalogEntry("APPARATUS", item.id(), item.name(),
                        item.category(), BigDecimal.valueOf(item.available()), null,
                        reason == null ? "Available" : reason, reason == null));
                catalogModel.addRow(new Object[]{compositeId, "Apparatus", item.name(),
                        item.category(), item.available(), reason == null ? "Available" : reason});
            }
            for (Reagent reagent : reagents) {
                String reason = reagent.lockoutReason();
                String note = reason == null ? reagent.status() : reason;
                int compositeId = 100_000 + reagent.id();
                catalogById.put(compositeId, new CatalogEntry("REAGENT", reagent.id(),
                        reagent.name(), reagent.formula() == null ? "" : reagent.formula(),
                        reagent.quantity(), reagent.unit(), note, reason == null));
                catalogModel.addRow(new Object[]{compositeId, "Reagent", reagent.name(),
                        reagent.formula() == null ? "" : reagent.formula(),
                        Ui.text(reagent.quantity()) + " " + reagent.unit(), note});
            }
            show(catalogBody, catalogModel.getRowCount() == 0 ? "empty" : "table");
        } catch (SQLException e) {
            Ui.error(this, "Could not load the catalogue:\n" + e.getMessage());
        }
    }

    private void refreshCart() {
        cartModel.setRowCount(0);
        int index = 1;
        for (CartLine line : cart.values()) {
            cartModel.addRow(new Object[]{index++,
                    line.apparatus() ? "Apparatus" : "Reagent", line.name(), line.quantityText()});
        }
        cartCount.setText(cart.size() + (cart.size() == 1 ? " item" : " items"));
        show(cartBody, cart.isEmpty() ? "empty" : "table");
        if (selectedCartKey != null && cart.containsKey(selectedCartKey)) {
            reselectCartKey(selectedCartKey);
        } else if (!cart.isEmpty()) {
            selectedCartKey = cart.keySet().iterator().next();
            reselectCartKey(selectedCartKey);
        } else {
            selectedCartKey = null;
        }
    }

    private void refreshRequests() {
        try {
            List<BorrowTransaction> transactions = BorrowDao.listForBorrower(user.id(),
                    showArchived.isSelected());
            requestsById.clear();
            requestModel.setRowCount(0);
            for (BorrowTransaction transaction : transactions) {
                requestsById.put(transaction.id(), transaction);
                requestModel.addRow(new Object[]{
                        transaction.id(),
                        transaction.number(),
                        transaction.displayStatus(),
                        Ui.dateTime(transaction.requestedAt()),
                        Ui.date(transaction.expectedReturnDate()),
                        transaction.lineCount(),
                        Ui.text(transaction.outstandingUnits()),
                        transaction.remarks() == null ? "" : transaction.remarks()});
            }
            show(requestBody, transactions.isEmpty() ? "empty" : "table");
            detailModel.setRowCount(0);
            cancelButton.setEnabled(false);
        } catch (SQLException e) {
            Ui.error(this, "Could not load your requests:\n" + e.getMessage());
        }
    }

    private void loadRequestDetails() {
        Integer id = Ui.selectedId(requestTable);
        detailModel.setRowCount(0);
        if (id == null) {
            cancelButton.setEnabled(false);
            show(detailBody, "empty");
            return;
        }
        BorrowTransaction transaction = requestsById.get(id);
        cancelButton.setEnabled(transaction != null && transaction.status() == BorrowStatus.PENDING);
        try {
            List<TransactionDetail> details = BorrowDao.details(id);
            for (TransactionDetail detail : details) {
                detailModel.addRow(new Object[]{
                        detail.id(), detail.name(), detail.typeLabel(),
                        Ui.text(detail.quantity()), Ui.text(detail.quantityReturned()),
                        detail.outstandingText(),
                        detail.conditionOnReturn() == null ? "" : detail.conditionOnReturn()});
            }
            show(detailBody, details.isEmpty() ? "empty" : "table");
        } catch (SQLException e) {
            Ui.error(this, "Could not load the request items:\n" + e.getMessage());
        }
    }

    private static void show(JPanel body, String key) {
        ((CardLayout) body.getLayout()).show(body, key);
    }

    /** Catalogue row built from either an apparatus record or a reagent record. */
    private record CatalogEntry(String itemType, int itemId, String name, String category,
                                BigDecimal available, String unit, String note,
                                boolean borrowable) {

        boolean apparatus() {
            return "APPARATUS".equals(itemType);
        }

        String key() {
            return itemType + ":" + itemId;
        }

        CartLine asCartLine(BigDecimal quantity) {
            return new CartLine(itemType, itemId, name, unit, quantity, available);
        }
    }

    public static void showItemDetails(Window owner, boolean apparatus, int itemId) {
        try {
            JDialog dialog = new JDialog(owner, "Item details", Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            dialog.setResizable(true);

            JPanel content = new JPanel(new BorderLayout(0, 14));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));

            if (apparatus) {
                ApparatusItem item = ApparatusDao.findById(itemId);
                if (item == null) {
                    Ui.error(owner, "That item could not be found.");
                    return;
                }
                String availability = item.lockoutReason() == null ? "Available" : item.lockoutReason();
                JPanel header = new JPanel(new BorderLayout(0, 4));
                header.setOpaque(false);
                JLabel title = new JLabel(item.name());
                title.setFont(Ui.font(Font.BOLD, 17f));
                title.setForeground(Ui.TEXT);
                JLabel subtitle = new JLabel("Apparatus  |  ID " + item.id()
                        + (item.category() == null || item.category().isBlank() ? "" : "  |  " + item.category()));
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
                row = addSection(form, gbc, row, "Item information");
                row = addRow(form, gbc, row, "Item ID", String.valueOf(item.id()));
                row = addRow(form, gbc, row, "Item name", item.name());
                row = addRow(form, gbc, row, "Category",
                        item.category() == null || item.category().isBlank() ? "-" : item.category());
                row = addRow(form, gbc, row, "Description",
                        item.description() == null || item.description().isBlank() ? "-" : item.description());
                row = addRow(form, gbc, row, "Capacity",
                        item.capacity() == null || item.capacity().isBlank() ? "-" : item.capacity());
                row = addRow(form, gbc, row, "Condition", item.condition().label());
                row = addRow(form, gbc, row, "Borrowing availability", availability);
                row = addSection(form, gbc, row, "Quantities");
                row = addRow(form, gbc, row, "Total quantity", String.valueOf(item.total()));
                row = addRow(form, gbc, row, "Available quantity", String.valueOf(item.available()));
                row = addRow(form, gbc, row, "Borrowed quantity", String.valueOf(item.borrowed()));
                row = addRow(form, gbc, row, "Unavailable quantity", String.valueOf(item.unavailable()));
                row = addSection(form, gbc, row, "Status");
                row = addRow(form, gbc, row, "Archived", item.archived() ? "Yes" : "No");

                JScrollPane scroll = Ui.scroll(form);
                scroll.setPreferredSize(new Dimension(560, Math.min(520, Math.max(220, row * 26))));
                content.add(scroll, BorderLayout.CENTER);
            } else {
                Reagent item = ReagentDao.findById(itemId);
                if (item == null) {
                    Ui.error(owner, "That item could not be found.");
                    return;
                }
                JPanel header = new JPanel(new BorderLayout(0, 4));
                header.setOpaque(false);
                JLabel title = new JLabel(item.name());
                title.setFont(Ui.font(Font.BOLD, 17f));
                title.setForeground(Ui.TEXT);
                JLabel subtitle = new JLabel("Reagent  |  ID " + item.id()
                        + (item.formula() == null || item.formula().isBlank() ? "" : "  |  " + item.formula()));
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
                row = addSection(form, gbc, row, "Item information");
                row = addRow(form, gbc, row, "Item ID", String.valueOf(item.id()));
                row = addRow(form, gbc, row, "Reagent name", item.name());
                row = addRow(form, gbc, row, "Chemical formula",
                        item.formula() == null || item.formula().isBlank() ? "-" : item.formula());
                row = addRow(form, gbc, row, "Concentration",
                        item.concentration() == null || item.concentration().isBlank() ? "-" : item.concentration());
                row = addRow(form, gbc, row, "Borrowing availability", item.lockoutReason() == null ? "Available" : item.lockoutReason());
                row = addSection(form, gbc, row, "Quantities");
                row = addRow(form, gbc, row, "Available quantity and unit",
                        Ui.text(item.quantity()) + (item.unit() == null ? "" : " " + item.unit()));
                row = addRow(form, gbc, row, "Unit", item.unit() == null ? "-" : item.unit());
                row = addRow(form, gbc, row, "Minimum stock", Ui.text(item.minStock()));
                row = addSection(form, gbc, row, "Storage and expiry");
                row = addRow(form, gbc, row, "Expiration date",
                        item.expiration() == null ? "-" : Ui.date(item.expiration()));
                row = addRow(form, gbc, row, "Storage notes",
                        item.storageNotes() == null || item.storageNotes().isBlank() ? "-" : item.storageNotes());
                row = addSection(form, gbc, row, "Status");
                row = addRow(form, gbc, row, "Reagent status", item.status());
                row = addRow(form, gbc, row, "Contaminated", item.contaminated() ? "Yes" : "No");
                row = addRow(form, gbc, row, "Archived", item.archived() ? "Yes" : "No");

                JScrollPane scroll = Ui.scroll(form);
                scroll.setPreferredSize(new Dimension(560, Math.min(520, Math.max(220, row * 26))));
                content.add(scroll, BorderLayout.CENTER);
            }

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
        form.add(val, gbc);
        return row + 1;
    }
}
