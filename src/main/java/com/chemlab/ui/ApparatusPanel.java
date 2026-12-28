package com.chemlab.ui;

import com.chemlab.dao.ApparatusDao;
import com.chemlab.model.ApparatusCondition;
import com.chemlab.model.ApparatusItem;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Module 2: apparatus inventory. */
public final class ApparatusPanel extends JPanel implements Refreshable {

    private static final String[] COLUMNS = {
            "ID", "NAME", "CATEGORY", "CAPACITY", "CONDITION",
            "TOTAL", "AVAILABLE", "BORROWED", "UNAVAILABLE", "ARCHIVED"};

    private static final String[] CATEGORIES = {
            "Beakers", "Cylinders", "Flasks", "Burettes", "Pipettes",
            "Test Tubes", "Funnels", "Others"};

    private final User user;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final Ui.SearchBox search = Ui.searchBox("Search by name, category or description");
    private final JCheckBox showArchived = new JCheckBox("Archived records");
    private final Ui.Pill countLabel = Ui.pill("0 records", Ui.MUTED, Ui.SLATE_TINT);
    private final JPanel body = new JPanel(new CardLayout());
    private final Map<Integer, ApparatusItem> loaded = new HashMap<>();

    public ApparatusPanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout(0, 16));
        setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));

        add(buildToolbar(), BorderLayout.NORTH);
        add(buildTableCard(), BorderLayout.CENTER);
        refresh();
    }

    private Surface buildToolbar() {
        Surface bar = new Surface(new BorderLayout(12, 0), Ui.SURFACE, Ui.BORDER, 12);
        bar.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(search);
        bar.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        if (user.isStaff()) {
            JButton archive = Ui.secondary("Archive / restore");
            archive.addActionListener(event -> toggleArchive());
            JButton edit = Ui.secondary("Edit");
            edit.addActionListener(event -> {
                ApparatusItem selected = selectedItem();
                if (selected != null) {
                    openEditor(selected);
                }
            });
            JButton add = Ui.primary("Add apparatus",
                    Icons.of(Icons.Glyph.PLUS, Color.WHITE, 15));
            add.addActionListener(event -> openEditor(null));
            right.add(archive);
            right.add(edit);
            right.add(add);
        }
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private Surface buildTableCard() {
        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(15, 20, 13, 20)));
        JLabel title = new JLabel("Apparatus records");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        JPanel headRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        headRight.setOpaque(false);
        styleCheckBox(showArchived);
        headRight.add(showArchived);
        headRight.add(countLabel);
        head.add(headRight, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        table.getColumnModel().getColumn(3).setCellRenderer(new BadgeRenderer());
        javax.swing.table.DefaultTableCellRenderer numeric = Ui.numericRenderer();
        table.getColumnModel().getColumn(4).setCellRenderer(numeric);
        table.getColumnModel().getColumn(5).setCellRenderer(numeric);
        table.getColumnModel().getColumn(6).setCellRenderer(numeric);
        table.getColumnModel().getColumn(7).setCellRenderer(numeric);
        Ui.alignHeader(table, 4, javax.swing.SwingConstants.RIGHT);
        Ui.alignHeader(table, 5, javax.swing.SwingConstants.RIGHT);
        Ui.alignHeader(table, 6, javax.swing.SwingConstants.RIGHT);
        Ui.alignHeader(table, 7, javax.swing.SwingConstants.RIGHT);
        int[] widths = {200, 125, 105, 130, 70, 90, 90, 100, 80};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            ApparatusItem item = loaded.get(id);
            if (item == null) {
                return null;
            }
            return "Item name: " + item.name()
                    + "\nCategory: " + item.category()
                    + "\nItem description: " + (item.description() == null || item.description().isBlank() ? "-" : item.description())
                    + "\nTotal quantity: " + item.total()
                    + "\nAvailable quantity: " + item.available()
                    + "\nBorrowed quantity: " + item.borrowed()
                    + "\nItem condition: " + item.condition().label()
                    + "\nInventory status: " + (item.archived() ? "Archived" : "Active");
        });

        body.setOpaque(false);
        body.add(Ui.scroll(table), "table");
        body.add(Ui.emptyState("No apparatus records",
                "Try a different search, or add a new record."), "empty");
        card.add(body, BorderLayout.CENTER);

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
        showArchived.addActionListener(event -> refresh());
        return card;
    }

    private static void styleCheckBox(JCheckBox checkBox) {
        checkBox.setOpaque(false);
        checkBox.setFont(Ui.font(Font.PLAIN, 12f));
        checkBox.setForeground(Ui.MUTED);
        checkBox.setFocusPainted(false);
    }

    @Override
    public void refresh() {
        try {
            List<ApparatusItem> items = ApparatusDao.list(showArchived.isSelected(),
                    search.field().getText());
            loaded.clear();
            model.setRowCount(0);
            for (ApparatusItem item : items) {
                loaded.put(item.id(), item);
                model.addRow(new Object[]{
                        item.id(), item.name(), item.category(),
                        item.capacity() == null ? "" : item.capacity(),
                        item.condition().label(), item.total(), item.available(),
                        item.borrowed(), item.unavailable(),
                        item.archived() ? "Yes" : "No"});
            }
            countLabel.setText(items.size() + (items.size() == 1 ? " record" : " records"));
            ((CardLayout) body.getLayout()).show(body, items.isEmpty() ? "empty" : "table");
        } catch (SQLException e) {
            Ui.error(this, "Could not load apparatus records:\n" + e.getMessage());
        }
    }

    private ApparatusItem selectedItem() {
        Integer id = Ui.selectedIdOrWarn(this, table);
        return id == null ? null : loaded.get(id);
    }

    private void openEditor(ApparatusItem existing) {
        Window owner = SwingUtilities.getWindowAncestor(this);
        ApparatusDialog dialog = new ApparatusDialog(owner, user, existing);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            refresh();
        }
    }

    private void toggleArchive() {
        ApparatusItem selected = selectedItem();
        if (selected == null) {
            return;
        }
        boolean archive = !selected.archived();
        String question = archive
                ? "Archive \"" + selected.name() + "\"? It will no longer be listed for borrowing."
                : "Restore \"" + selected.name() + "\" to the active inventory?";
        if (!Ui.confirm(this, question)) {
            return;
        }
        try {
            ApparatusDao.setArchived(selected.id(), archive, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not update the record:\n" + e.getMessage());
        }
    }

    /** Add / edit form. Total quantity is edited; availability is recomputed by the DAO. */
    private static final class ApparatusDialog extends JDialog {

        private final User user;
        private final ApparatusItem existing;
        private boolean saved;

        private final JTextField nameField = Ui.textField("e.g. Beaker");
        private final JComboBox<String> categoryBox = combo(CATEGORIES);
        private final JTextField capacityField = Ui.textField("e.g. 250 mL");
        private final JTextField descriptionField = Ui.textField("Optional description");
        private final JComboBox<ApparatusCondition> conditionBox =
                combo(ApparatusCondition.values());
        private final JTextField totalField = Ui.textField("e.g. 20");

        ApparatusDialog(Window owner, User user, ApparatusItem existing) {
            super(owner, existing == null ? "Add apparatus" : "Edit apparatus",
                    ModalityType.APPLICATION_MODAL);
            this.user = user;
            this.existing = existing;
            setResizable(false);

            JPanel content = new JPanel(new BorderLayout(0, 18));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
            content.add(Ui.dialogHeading(
                    existing == null ? "Add apparatus" : "Edit apparatus",
                    existing == null
                            ? "Create a record for a piece of laboratory equipment."
                            : "Update the record; availability is recalculated automatically."),
                    BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            int row = 0;
            row = Ui.formField(form, constraints, row, "Name", nameField);
            row = Ui.formField(form, constraints, row, "Category", categoryBox);
            row = Ui.formField(form, constraints, row, "Capacity / size", capacityField);
            row = Ui.formField(form, constraints, row, "Description", descriptionField);
            row = Ui.formField(form, constraints, row, "Condition", conditionBox);
            row = Ui.formField(form, constraints, row, "Total quantity", totalField);

            if (existing != null) {
                JLabel note = new JLabel("Borrowed: " + existing.borrowed()
                        + " unit(s). Available is recalculated automatically.");
                note.setFont(Ui.font(Font.PLAIN, 11f));
                note.setForeground(Ui.MUTED);
                constraints.gridy = row;
                constraints.insets = new Insets(0, 0, 0, 0);
                form.add(note, constraints);

                nameField.setText(existing.name());
                categoryBox.setSelectedItem(existing.category());
                capacityField.setText(existing.capacity() == null ? "" : existing.capacity());
                descriptionField.setText(existing.description() == null ? "" : existing.description());
                conditionBox.setSelectedItem(existing.condition());
                totalField.setText(String.valueOf(existing.total()));
            } else {
                totalField.setText("1");
            }
            content.add(form, BorderLayout.CENTER);

            JPanel actions = Ui.buttonRow();
            JButton cancel = Ui.secondary("Cancel");
            cancel.addActionListener(event -> dispose());
            JButton save = Ui.primary(existing == null ? "Add apparatus" : "Save changes");
            save.addActionListener(event -> save());
            actions.add(cancel);
            actions.add(save);
            content.add(actions, BorderLayout.SOUTH);

            setContentPane(content);
            getRootPane().setDefaultButton(save);
            pack();
            setLocationRelativeTo(owner);
        }

        boolean isSaved() {
            return saved;
        }

        private void save() {
            String name = nameField.getText().trim();
            if (name.isEmpty()) {
                Ui.error(this, "Enter the apparatus name.");
                return;
            }

            int total;
            try {
                total = Integer.parseInt(totalField.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error(this, "Total quantity must be a whole number.");
                return;
            }
            if (total < 0) {
                Ui.error(this, "Total quantity cannot be negative.");
                return;
            }
            int borrowed = existing == null ? 0 : existing.borrowed();
            if (total < borrowed) {
                Ui.error(this, "Total quantity cannot be less than the " + borrowed
                        + " unit(s) already borrowed.");
                return;
            }

            String category = String.valueOf(categoryBox.getSelectedItem()).trim();
            ApparatusCondition condition =
                    (ApparatusCondition) conditionBox.getSelectedItem();

            ApparatusItem item = new ApparatusItem(
                    existing == null ? 0 : existing.id(),
                    name, category,
                    descriptionField.getText().trim(),
                    capacityField.getText().trim(),
                    condition, total, 0, borrowed,
                    existing != null && existing.archived());

            try {
                if (existing == null) {
                    ApparatusDao.create(item, user.id());
                } else {
                    ApparatusDao.update(item, user.id());
                }
                saved = true;
                dispose();
            } catch (SQLException e) {
                Ui.error(this, "Could not save the record:\n" + e.getMessage());
            }
        }

        private static <T> JComboBox<T> combo(T[] values) {
            JComboBox<T> box = new JComboBox<>(values);
            box.setFont(Ui.font(Font.PLAIN, 13f));
            box.setPreferredSize(new Dimension(320, 38));
            box.setBackground(Ui.SURFACE);
            box.putClientProperty("JComponent.roundRect", true);
            return box;
        }
    }
}
