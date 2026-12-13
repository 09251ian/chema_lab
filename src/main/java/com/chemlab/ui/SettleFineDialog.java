package com.chemlab.ui;

import com.chemlab.dao.FineDao;
import com.chemlab.model.Fine;
import com.chemlab.model.FinePayment;
import com.chemlab.model.PaymentMethod;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Full or partial settlement of one fine by a SciLab Manager. */
final class SettleFineDialog extends JDialog {

    private final User manager;
    private final Fine fine;
    private final Runnable onSaved;
    private final JTextField amountField = Ui.textField("Payment amount");
    private final JComboBox<PaymentMethod> methodBox = new JComboBox<>(PaymentMethod.values());
    private final JTextField dateField = Ui.textField("yyyy-MM-dd");
    private final JTextArea remarksField = new JTextArea(3, 32);

    SettleFineDialog(Window owner, User manager, Fine fine, Runnable onSaved) {
        super(owner, "Settle fine", ModalityType.APPLICATION_MODAL);
        this.manager = manager;
        this.fine = fine;
        this.onSaved = onSaved;
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(Ui.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
        content.add(Ui.dialogHeading("Settle fine",
                "Record a full or partial payment. The balance updates automatically."),
                BorderLayout.NORTH);

        amountField.setText(fine.balance().toPlainString());
        dateField.setText(LocalDate.now().toString());
        methodBox.setFont(Ui.font(Font.PLAIN, 13f));
        methodBox.setPreferredSize(new Dimension(320, 38));
        methodBox.setBackground(Ui.SURFACE);

        remarksField.setFont(Ui.font(Font.PLAIN, 13f));
        remarksField.setLineWrap(true);
        remarksField.setWrapStyleWord(true);
        remarksField.setForeground(Ui.TEXT);
        remarksField.setBackground(Ui.SURFACE);
        remarksField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Ui.BORDER), BorderFactory.createEmptyBorder(7, 9, 7, 9)));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        int row = 0;
        row = Ui.formField(form, constraints, row, "Borrower", readOnly(fine.borrowerName()
                + (fine.borrowerIdNumber() == null || fine.borrowerIdNumber().isBlank()
                        ? "" : "  |  ID " + fine.borrowerIdNumber())));
        row = Ui.formField(form, constraints, row, "Fine details",
                readOnly(fine.type().label() + " - " + fine.itemName()
                        + "  |  " + fine.transactionLabel()));
        row = Ui.formField(form, constraints, row, "Total fine", readOnly(Ui.money(fine.amount())));
        row = Ui.formField(form, constraints, row, "Previously paid",
                readOnly(Ui.money(fine.amountPaid())));
        row = Ui.formField(form, constraints, row, "Remaining balance",
                readOnly(Ui.money(fine.balance())));
        row = Ui.formField(form, constraints, row, "Payment amount", amountField);
        row = Ui.formField(form, constraints, row, "Payment method", methodBox);
        row = Ui.formField(form, constraints, row, "Payment date", dateField);
        row = Ui.formField(form, constraints, row, "Received by", readOnly(manager.fullName()));
        JPanel remarks = new JPanel(new BorderLayout());
        remarks.setOpaque(false);
        remarks.add(new JScrollPane(remarksField), BorderLayout.CENTER);
        Ui.formField(form, constraints, row, "Optional remarks", remarks);
        content.add(form, BorderLayout.CENTER);

        JPanel actions = Ui.buttonRow();
        JButton cancel = Ui.secondary("Cancel");
        cancel.addActionListener(event -> dispose());
        JButton save = Ui.primary("Record payment");
        save.addActionListener(event -> save());
        actions.add(cancel);
        actions.add(save);
        content.add(actions, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(save);
        pack();
        setLocationRelativeTo(owner);
    }

    private static JLabel readOnly(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Ui.font(Font.PLAIN, 13f));
        label.setForeground(Ui.TEXT);
        label.setBorder(BorderFactory.createEmptyBorder(7, 0, 7, 0));
        return label;
    }

    private void save() {
        BigDecimal amount;
        LocalDate date;
        try {
            amount = new BigDecimal(amountField.getText().trim());
        } catch (NumberFormatException e) {
            Ui.error(this, "Enter a valid payment amount.");
            return;
        }
        try {
            date = LocalDate.parse(dateField.getText().trim());
        } catch (DateTimeParseException e) {
            Ui.error(this, "Use yyyy-MM-dd for the payment date.");
            return;
        }
        try {
            FinePayment payment = FineDao.settleFine(fine.id(), manager.id(), amount,
                    (PaymentMethod) methodBox.getSelectedItem(), date, remarksField.getText());
            dispose();
            if (onSaved != null) {
                onSaved.run();
            }
            Fine updated = FineDao.find(fine.id());
            ReceiptDialog.show(null, updated == null ? fine : updated, payment);
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }
}
