package com.chemlab.ui;

import com.chemlab.dao.DamageReportDao;
import com.chemlab.dao.FineDao;
import com.chemlab.model.DamageReport;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Window;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** SciLab Manager review of open damage reports, converting accepted ones into fines. */
final class DamageAssessmentDialog extends JDialog {

    private static final String[] COLUMNS = {
            "ID", "TRANSACTION", "ITEM", "QTY", "TYPE", "NOTES", "REPORTED BY", "REPORTED AT"};

    private final User manager;
    private final Runnable onSaved;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final JPanel body = new JPanel(new BorderLayout());
    private final Map<Integer, DamageReport> loaded = new HashMap<>();

    DamageAssessmentDialog(Window owner, User manager, Runnable onSaved) {
        super(owner, "Damage assessment", ModalityType.APPLICATION_MODAL);
        this.manager = manager;
        this.onSaved = onSaved;
        setSize(new Dimension(980, 560));
        setMinimumSize(new Dimension(840, 480));

        JPanel content = new JPanel(new BorderLayout(0, 14));
        content.setBackground(Ui.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        content.add(Ui.dialogHeading("Damage assessment",
                "Review open damage reports. A penalty is charged only after you assess it."),
                BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        int[] widths = {120, 240, 60, 130, 270, 140, 120};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            DamageReport report = loaded.get(id);
            if (report == null) {
                return null;
            }
            return "Report ID: " + report.id()
                    + "\nTransaction: " + (report.transactionNumber() == null ? "-" : report.transactionNumber())
                    + "\nItem name: " + report.itemName()
                    + "\nDamage description: " + (report.notes() == null || report.notes().isBlank() ? "-" : report.notes())
                    + "\nAssessment status: " + report.statusLabel()
                    + "\nReported by: " + report.reportedBy()
                    + "\nReported at: " + Ui.dateTime(report.reportedAt());
        });

        body.setOpaque(false);
        body.add(Ui.scroll(table), BorderLayout.CENTER);
        body.add(Ui.emptyState("No open damage reports",
                "Every damage report has been assessed or dismissed."), BorderLayout.SOUTH);
        content.add(body, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton dismiss = Ui.secondary("Dismiss report");
        dismiss.addActionListener(event -> dismiss());
        JButton assess = Ui.primary("Assess penalty");
        assess.addActionListener(event -> assess());
        JButton close = Ui.secondary("Close");
        close.addActionListener(event -> dispose());
        actions.add(dismiss);
        actions.add(assess);
        actions.add(close);
        content.add(actions, BorderLayout.SOUTH);

        setContentPane(content);
        setLocationRelativeTo(owner);
        reload();
    }

    private void reload() {
        try {
            List<DamageReport> reports = DamageReportDao.list(true);
            model.setRowCount(0);
            loaded.clear();
            for (DamageReport report : reports) {
                loaded.put(report.id(), report);
                model.addRow(new Object[]{
                        report.id(), report.transactionNumber(), report.itemName(),
                        report.quantity(), report.damageType(), report.notes(),
                        report.reportedBy(), Ui.dateTime(report.reportedAt())});
            }
        } catch (SQLException e) {
            Ui.error(this, "Could not load damage reports:\n" + e.getMessage());
        }
    }

    private DamageReport selected() {
        Integer id = Ui.selectedIdOrWarn(this, table);
        return id == null ? null : loaded.get(id);
    }

    private void assess() {
        DamageReport report = selected();
        if (report == null) {
            return;
        }
        JTextField amount = Ui.textField("e.g. 250.00");
        JTextArea reason = new JTextArea(4, 30);
        reason.setFont(Ui.font(Font.PLAIN, 13f));
        reason.setLineWrap(true);
        reason.setWrapStyleWord(true);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 8));
        form.setOpaque(false);
        form.add(new JLabel("Penalty amount"));
        form.add(amount);
        form.add(new JLabel("Reason for the penalty"));
        form.add(new JScrollPane(reason));
        int result = JOptionPane.showConfirmDialog(this, form, "Assess damage penalty",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            BigDecimal value = new BigDecimal(amount.getText().trim());
            FineDao.assessDamage(report.id(), manager.id(), value, reason.getText());
            reload();
            if (onSaved != null) {
                onSaved.run();
            }
        } catch (NumberFormatException e) {
            Ui.error(this, "Enter a valid penalty amount.");
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }

    private void dismiss() {
        DamageReport report = selected();
        if (report == null) {
            return;
        }
        JTextArea reason = new JTextArea(4, 30);
        reason.setFont(Ui.font(Font.PLAIN, 13f));
        reason.setLineWrap(true);
        reason.setWrapStyleWord(true);
        int result = JOptionPane.showConfirmDialog(this, new JScrollPane(reason),
                "Reason for dismissing the report", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            FineDao.dismissDamage(report.id(), manager.id(), reason.getText());
            reload();
            if (onSaved != null) {
                onSaved.run();
            }
        } catch (SQLException e) {
            Ui.error(this, e.getMessage());
        }
    }
}
