package com.chemlab.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

import com.chemlab.model.Fine;
import com.chemlab.model.FinePayment;

/** Printable payment receipt generated from an immutable payment row. */
final class ReceiptDialog {

    private ReceiptDialog() {
    }

    static void show(Component parent, Fine fine, FinePayment payment) {
        Window owner = parent == null ? null
                : javax.swing.SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, "Payment receipt", JDialog.ModalityType.APPLICATION_MODAL);
        dialog.setResizable(false);

        JTextArea receipt = new JTextArea(text(fine, payment), 20, 54);
        receipt.setEditable(false);
        receipt.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        receipt.setForeground(Ui.TEXT);
        receipt.setBackground(Ui.SURFACE);
        receipt.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        JPanel content = new JPanel(new BorderLayout(0, 14));
        content.setBackground(Ui.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        JLabel heading = new JLabel("Payment receipt");
        heading.setFont(Ui.font(Font.BOLD, 17f));
        heading.setForeground(Ui.TEXT);
        content.add(heading, BorderLayout.NORTH);
        content.add(new JScrollPane(receipt), BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton print = Ui.primary("Print");
        print.addActionListener(event -> {
            try {
                receipt.print();
            } catch (java.awt.print.PrinterException | RuntimeException e) {
                Ui.error(dialog, "Could not open the printer:\n" + e.getMessage());
            }
        });
        JButton close = Ui.secondary("Close");
        close.addActionListener(event -> dialog.dispose());
        buttons.add(close);
        buttons.add(print);
        content.add(buttons, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(close);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
    }

    static String text(Fine fine, FinePayment payment) {
        DateTimeFormatter stamp = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm",
                Locale.ENGLISH);
        StringBuilder text = new StringBuilder();
        text.append("              CHEMLAB LABORATORY\n");
        text.append("           Fines and Settlement Receipt\n");
        text.append("----------------------------------------------------\n");
        text.append("Receipt no.   : ").append(payment.referenceNo()).append('\n');
        text.append("Payment date  : ").append(payment.paymentDate()).append('\n');
        text.append("Recorded at   : ")
                .append(payment.recordedAt() == null ? "" : payment.recordedAt().format(stamp))
                .append('\n');
        text.append("Borrower      : ").append(payment.borrowerName()).append('\n');
        if (fine != null && fine.borrowerIdNumber() != null) {
            text.append("Borrower ID   : ").append(fine.borrowerIdNumber()).append('\n');
        }
        text.append("Fine ID       : ").append(fine == null ? payment.fineId() : fine.id())
                .append('\n');
        text.append("Item          : ").append(payment.itemName()).append('\n');
        if (fine != null) {
            text.append("Transaction   : ").append(fine.transactionLabel()).append('\n');
        }
        text.append("Fine type     : ").append(payment.fineType().label()).append('\n');
        text.append("----------------------------------------------------\n");
        if (fine != null) {
            text.append("Total fine    : ").append(Ui.money(fine.amount())).append('\n');
            java.math.BigDecimal paidBefore = fine.amount()
                    .subtract(payment.balanceAfter()).subtract(payment.amount());
            text.append("Previously paid: ").append(Ui.money(paidBefore)).append('\n');
        }
        text.append("Amount paid   : ").append(Ui.money(payment.amount())).append('\n');
        text.append("Method        : ").append(payment.method().label()).append('\n');
        text.append("Balance after : ").append(Ui.money(payment.balanceAfter())).append('\n');
        text.append("Received by   : ").append(payment.receivedBy()).append('\n');
        if (payment.remarks() != null && !payment.remarks().isBlank()) {
            text.append("Remarks       : ").append(payment.remarks()).append('\n');
        }
        text.append("----------------------------------------------------\n");
        text.append("This receipt is generated from the ChemLab payment ledger.\n");
        text.append("Keep it for your records.\n");
        return text.toString();
    }
}
