package com.chemlab.ui;

import com.chemlab.dao.ReagentDao;
import com.chemlab.dao.ReagentDisposalDao;
import com.chemlab.model.Reagent;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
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
import java.awt.Window;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Module 3: reagent inventory, receipts and monitoring status. */
public final class ReagentPanel extends JPanel implements Refreshable {

    private static final String[] COLUMNS = {
            "ID", "NAME", "FORMULA", "CONCENTRATION", "QUANTITY", "UNIT",
            "EXPIRATION", "MIN STOCK", "STATUS"};

    private static final String[] UNITS = {"mL", "L", "g", "kg"};

    private final User user;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final Ui.SearchBox search = Ui.searchBox("Search by name, formula or concentration");
    private final JCheckBox showArchived = new JCheckBox("Archived records");
    private final Ui.Pill countLabel = Ui.pill("0 records", Ui.MUTED, Ui.SLATE_TINT);
    private final JPanel body = new JPanel(new CardLayout());
    private final Map<Integer, Reagent> loaded = new HashMap<>();

    public ReagentPanel(User user) {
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
            JButton receive = Ui.secondary("Receive stock");
            receive.addActionListener(event -> recordReceipt());
            JButton dispose = Ui.secondary("Record disposal");
            dispose.addActionListener(event -> recordDisposal());
            JButton edit = Ui.secondary("Edit");
            edit.addActionListener(event -> {
                Reagent selected = selectedReagent();
                if (selected != null) {
                    openEditor(selected);
                }
            });
            JButton add = Ui.primary("Add reagent",
                    Icons.of(Icons.Glyph.PLUS, Color.WHITE, 15));
            add.addActionListener(event -> openEditor(null));
            right.add(archive);
            right.add(receive);
            right.add(dispose);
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
        JLabel title = new JLabel("Reagent records");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        head.add(title, BorderLayout.WEST);
        JPanel headRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        headRight.setOpaque(false);
        showArchived.setOpaque(false);
        showArchived.setFont(Ui.font(Font.PLAIN, 12f));
        showArchived.setForeground(Ui.MUTED);
        showArchived.setFocusPainted(false);
        headRight.add(showArchived);
        headRight.add(countLabel);
        head.add(headRight, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        table.getColumnModel().getColumn(7).setCellRenderer(new BadgeRenderer());
        javax.swing.table.DefaultTableCellRenderer numeric = Ui.numericRenderer();
        table.getColumnModel().getColumn(3).setCellRenderer(numeric);
        table.getColumnModel().getColumn(6).setCellRenderer(numeric);
        Ui.alignHeader(table, 3, javax.swing.SwingConstants.RIGHT);
        Ui.alignHeader(table, 6, javax.swing.SwingConstants.RIGHT);
        int[] widths = {210, 100, 120, 90, 60, 110, 90, 110};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            Reagent item = loaded.get(id);
            if (item == null) {
                return null;
            }
            return "Item name: " + item.name()
                    + "\nFormula: " + (item.formula() == null || item.formula().isBlank() ? "-" : item.formula())
                    + "\nConcentration: " + (item.concentration() == null || item.concentration().isBlank() ? "-" : item.concentration())
                    + "\nTotal quantity: " + plain(item.quantity()) + " " + item.unit()
                    + "\nAvailable quantity: " + plain(item.quantity()) + " " + item.unit()
                    + "\nMinimum stock: " + plain(item.minStock())
                    + "\nExpiration: " + (item.expiration() == null ? "-" : item.expiration().toString())
                    + "\nItem condition: " + (item.contaminated() ? "Contaminated" : "Normal")
                    + "\nInventory status: " + (item.archived() ? "Archived" : item.status());
        });

        body.setOpaque(false);
        body.add(Ui.scroll(table), "table");
        body.add(Ui.emptyState("No reagents found",
                "Try a different search, or add a new reagent."), "empty");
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

    @Override
    public void refresh() {
        try {
            List<Reagent> reagents = ReagentDao.list(showArchived.isSelected(),
                    search.field().getText());
            loaded.clear();
            model.setRowCount(0);
            for (Reagent reagent : reagents) {
                loaded.put(reagent.id(), reagent);
                model.addRow(new Object[]{
                        reagent.id(), reagent.name(),
                        reagent.formula() == null ? "" : reagent.formula(),
                        reagent.concentration() == null ? "" : reagent.concentration(),
                        plain(reagent.quantity()), reagent.unit(),
                        reagent.expiration() == null ? "" : reagent.expiration().toString(),
                        plain(reagent.minStock()),
                        reagent.status()});
            }
            countLabel.setText(reagents.size()
                    + (reagents.size() == 1 ? " record" : " records"));
            ((CardLayout) body.getLayout()).show(body, reagents.isEmpty() ? "empty" : "table");
        } catch (SQLException e) {
            Ui.error(this, "Could not load reagents:\n" + e.getMessage());
        }
    }

    private Reagent selectedReagent() {
        Integer id = Ui.selectedIdOrWarn(this, table);
        return id == null ? null : loaded.get(id);
    }

    private void openEditor(Reagent existing) {
        Window owner = SwingUtilities.getWindowAncestor(this);
        ReagentDialog dialog = new ReagentDialog(owner, user, existing);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            refresh();
        }
    }

    private void recordReceipt() {
        Reagent selected = selectedReagent();
        if (selected == null) {
            return;
        }
        String input = JOptionPane.showInputDialog(this,
                "Quantity received for " + selected.name() + " (" + selected.unit() + "):",
                "Record received stock", JOptionPane.QUESTION_MESSAGE);
        if (input == null) {
            return;
        }
        BigDecimal quantity;
        try {
            quantity = new BigDecimal(input.trim());
        } catch (NumberFormatException e) {
            Ui.error(this, "Enter a number, for example 250 or 0.5.");
            return;
        }
        if (quantity.signum() <= 0) {
            Ui.error(this, "Received quantity must be greater than zero.");
            return;
        }
        try {
            ReagentDao.receive(selected.id(), quantity, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not record the stock:\n" + e.getMessage());
        }
    }

    private void recordDisposal() {
        Reagent selected = selectedReagent();
        if (selected == null) {
            return;
        }
        Window owner = SwingUtilities.getWindowAncestor(this);
        DisposalDialog dialog = new DisposalDialog(owner, user, selected);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            refresh();
        }
    }

    private void toggleArchive() {
        Reagent selected = selectedReagent();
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
            ReagentDao.setArchived(selected.id(), archive, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not update the record:\n" + e.getMessage());
        }
    }

    static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    /** Disposal form: removes stock and keeps the disposal record and movement. */
    private static final class DisposalDialog extends JDialog {

        private final User user;
        private final Reagent reagent;
        private boolean saved;

        private final JTextField quantityField = Ui.textField("e.g. 250");
        private final JComboBox<String> reasonBox = reasonCombo();
        private final JTextField notesField = Ui.textField("Optional notes");

        DisposalDialog(Window owner, User user, Reagent reagent) {
            super(owner, "Record disposal", ModalityType.APPLICATION_MODAL);
            this.user = user;
            this.reagent = reagent;
            setResizable(false);

            JPanel content = new JPanel(new BorderLayout(0, 18));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
            content.add(Ui.dialogHeading("Record disposal",
                    reagent.name() + " - " + plain(reagent.quantity()) + " "
                            + reagent.unit() + " on hand"), BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            int row = Ui.formField(form, constraints, 0, "Quantity to dispose ("
                    + reagent.unit() + ")", quantityField);
            row = Ui.formField(form, constraints, row, "Reason", reasonBox);
            Ui.formField(form, constraints, row, "Notes", notesField);
            content.add(form, BorderLayout.CENTER);

            JPanel actions = Ui.buttonRow();
            JButton cancel = Ui.secondary("Cancel");
            cancel.addActionListener(event -> dispose());
            JButton save = Ui.primary("Record disposal");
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
            BigDecimal quantity;
            try {
                quantity = new BigDecimal(quantityField.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error(this, "Enter a number, for example 250 or 0.5.");
                return;
            }
            if (quantity.signum() <= 0) {
                Ui.error(this, "Disposed quantity must be greater than zero.");
                return;
            }
            try {
                ReagentDisposalDao.dispose(reagent.id(), quantity,
                        String.valueOf(reasonBox.getSelectedItem()), notesField.getText(),
                        user.id());
                saved = true;
                dispose();
            } catch (SQLException e) {
                Ui.error(this, "Could not record the disposal:\n" + e.getMessage());
            }
        }

        private static JComboBox<String> reasonCombo() {
            JComboBox<String> box = new JComboBox<>(ReagentDisposalDao.reasons());
            box.setFont(Ui.font(Font.PLAIN, 13f));
            box.setPreferredSize(new Dimension(320, 38));
            box.setBackground(Ui.SURFACE);
            box.putClientProperty("JComponent.roundRect", true);
            return box;
        }
    }

    /** Add / edit form. Quantities on hand are only changed by receipts and dispensing. */
    private static final class ReagentDialog extends JDialog {

        private final User user;
        private final Reagent existing;
        private boolean saved;

        private final JTextField nameField = Ui.textField("e.g. Hydrochloric Acid");
        private final JTextField formulaField = Ui.textField("e.g. HCl");
        private final JTextField concentrationField = Ui.textField("e.g. 1 M");
        private final JTextField quantityField = Ui.textField("e.g. 500");
        private final JComboBox<String> unitBox = combo(UNITS);
        private final JTextField expirationField = Ui.textField("yyyy-MM-dd");
        private final JTextField minStockField = Ui.textField("e.g. 100");
        private final JCheckBox contaminatedBox = new JCheckBox("Contaminated (block dispensing)");
        private final JTextField notesField = Ui.textField("Storage or handling notes");

        ReagentDialog(Window owner, User user, Reagent existing) {
            super(owner, existing == null ? "Add reagent" : "Edit reagent",
                    ModalityType.APPLICATION_MODAL);
            this.user = user;
            this.existing = existing;
            setResizable(false);

            JPanel content = new JPanel(new BorderLayout(0, 18));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
            content.add(Ui.dialogHeading(
                    existing == null ? "Add reagent" : "Edit reagent",
                    "Track chemical identity, stock level and expiry."),
                    BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            int row = 0;
            row = Ui.formField(form, constraints, row, "Name", nameField);
            row = Ui.formField(form, constraints, row, "Formula", formulaField);
            row = Ui.formField(form, constraints, row, "Concentration / grade", concentrationField);
            row = Ui.formField(form, constraints, row, "Quantity on hand", quantityField);
            row = Ui.formField(form, constraints, row, "Unit", unitBox);
            row = Ui.formField(form, constraints, row, "Expiration date", expirationField);
            row = Ui.formField(form, constraints, row, "Minimum stock level", minStockField);
            contaminatedBox.setOpaque(false);
            contaminatedBox.setFont(Ui.font(Font.PLAIN, 12f));
            contaminatedBox.setForeground(Ui.TEXT);
            contaminatedBox.setFocusPainted(false);
            row = Ui.formField(form, constraints, row, "Handling", contaminatedBox);
            row = Ui.formField(form, constraints, row, "Storage notes", notesField);

            if (existing != null) {
                nameField.setText(existing.name());
                formulaField.setText(existing.formula() == null ? "" : existing.formula());
                concentrationField.setText(existing.concentration() == null
                        ? "" : existing.concentration());
                quantityField.setText(plain(existing.quantity()));
                unitBox.setSelectedItem(existing.unit());
                expirationField.setText(existing.expiration() == null
                        ? "" : existing.expiration().toString());
                minStockField.setText(plain(existing.minStock()));
                contaminatedBox.setSelected(existing.contaminated());
                notesField.setText(existing.storageNotes() == null ? "" : existing.storageNotes());
            } else {
                quantityField.setText("0");
                minStockField.setText("0");
            }
            content.add(form, BorderLayout.CENTER);

            JPanel actions = Ui.buttonRow();
            JButton cancel = Ui.secondary("Cancel");
            cancel.addActionListener(event -> dispose());
            JButton save = Ui.primary(existing == null ? "Add reagent" : "Save changes");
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
                Ui.error(this, "Enter the reagent name.");
                return;
            }

            BigDecimal quantity;
            BigDecimal minStock;
            try {
                quantity = new BigDecimal(quantityField.getText().trim());
                minStock = new BigDecimal(minStockField.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error(this, "Quantity and minimum stock must be numbers, for example 500 or 2.5.");
                return;
            }
            if (quantity.signum() < 0 || minStock.signum() < 0) {
                Ui.error(this, "Quantity and minimum stock cannot be negative.");
                return;
            }

            String expirationText = expirationField.getText().trim();
            LocalDate expiration = null;
            if (!expirationText.isEmpty()) {
                try {
                    expiration = LocalDate.parse(expirationText);
                } catch (DateTimeParseException e) {
                    Ui.error(this, "Use yyyy-MM-dd for the expiration date, for example 2027-03-15.");
                    return;
                }
            }

            Reagent reagent = new Reagent(
                    existing == null ? 0 : existing.id(),
                    name,
                    formulaField.getText().trim(),
                    concentrationField.getText().trim(),
                    quantity,
                    String.valueOf(unitBox.getSelectedItem()),
                    expiration,
                    minStock,
                    contaminatedBox.isSelected(),
                    notesField.getText().trim(),
                    existing != null && existing.archived());

            try {
                if (existing == null) {
                    ReagentDao.create(reagent, user.id());
                } else {
                    ReagentDao.update(reagent, user.id());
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
