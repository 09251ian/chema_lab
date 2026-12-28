package com.chemlab.ui;

import com.chemlab.dao.ReportDao;
import com.chemlab.model.Report;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Inventory, borrowing and accountability reports with CSV export. */
public final class ReportsPanel extends JPanel implements Refreshable {

    private record Choice(String key, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private static final List<Choice> CHOICES = List.of(
            new Choice("apparatus", "Apparatus inventory"),
            new Choice("reagents", "Reagent inventory"),
            new Choice("damaged", "Damaged and unavailable apparatus"),
            new Choice("lowstock", "Low-stock reagents"),
            new Choice("expired", "Expired reagents"),
            new Choice("pending", "Pending requests"),
            new Choice("approved", "Approved requests"),
            new Choice("rejected", "Rejected requests"),
            new Choice("overdue", "Overdue transactions"),
            new Choice("history", "Borrowing history"),
            new Choice("unreturned", "Unreturned apparatus"),
            new Choice("damage", "Damage and loss reports"),
            new Choice("fines", "Fines and penalties"),
            new Choice("finepayments", "Fine payment ledger"),
            new Choice("movements", "Inventory movement history"),
            new Choice("activity", "System activity log"),
            new Choice("clearance", "Laboratory clearance"));

    private static final Set<String> DATED = Set.of("history", "movements", "activity");

    private final JComboBox<Choice> reportBox = new JComboBox<>(CHOICES.toArray(new Choice[0]));
    private final JTextField fromField = Ui.textField("From yyyy-MM-dd");
    private final JTextField toField = Ui.textField("To yyyy-MM-dd");
    private final JTextField searchField = Ui.textField("Borrower, number, contact or ID");
    private final JPanel tableBody = new JPanel(new BorderLayout());
    private final Ui.Pill count = Ui.pill("0 rows", Ui.MUTED, Ui.SLATE_TINT);
    private final JButton exportButton = Ui.secondary("Export CSV");
    private Report currentReport;

    public ReportsPanel() {
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        Surface toolbar = new Surface(new GridBagLayout(), Ui.SURFACE, Ui.BORDER, 12);
        toolbar.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));

        reportBox.setFont(Ui.font(Font.PLAIN, 13f));
        reportBox.setPreferredSize(new java.awt.Dimension(230, 38));
        reportBox.setMinimumSize(new java.awt.Dimension(180, 38));
        for (JTextField field : List.of(fromField, toField)) {
            field.setPreferredSize(new java.awt.Dimension(130, 38));
            field.setMinimumSize(new java.awt.Dimension(105, 38));
        }
        searchField.setPreferredSize(new java.awt.Dimension(180, 38));
        searchField.setMinimumSize(new java.awt.Dimension(120, 38));

        JButton load = Ui.primary("Load report");
        load.addActionListener(event -> loadReport());
        exportButton.setEnabled(false);
        exportButton.addActionListener(event -> exportCsv());

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(0, 4, 0, 4);

        gbc.gridx = 0;
        gbc.weightx = 0;
        toolbar.add(reportBox, gbc);

        gbc.gridx = 1;
        toolbar.add(fromField, gbc);

        gbc.gridx = 2;
        toolbar.add(toField, gbc);

        gbc.gridx = 3;
        gbc.weightx = 1;
        toolbar.add(searchField, gbc);

        gbc.gridx = 4;
        gbc.weightx = 0;
        toolbar.add(count, gbc);

        gbc.gridx = 5;
        toolbar.add(load, gbc);

        gbc.gridx = 6;
        toolbar.add(exportButton, gbc);
        add(toolbar, BorderLayout.NORTH);

        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Report");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        Ui.slack(title);
        JLabel hint = new JLabel("Read from the live database; nothing is precomputed");
        hint.setFont(Ui.font(Font.PLAIN, 11.5f));
        hint.setForeground(Ui.MUTED);
        Ui.slack(hint);
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(hint);
        head.add(titles, BorderLayout.WEST);
        card.add(head, BorderLayout.NORTH);

        tableBody.setOpaque(false);
        tableBody.add(Ui.emptyState("No report loaded",
                "Choose a report and press Load report."), BorderLayout.CENTER);
        card.add(tableBody, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);

        reportBox.addActionListener(event -> updateFilters());
        fromField.addActionListener(event -> loadReport());
        toField.addActionListener(event -> loadReport());
        searchField.addActionListener(event -> loadReport());
        updateFilters();
        refresh();
    }

    private void updateFilters() {
        Choice choice = (Choice) reportBox.getSelectedItem();
        boolean dated = choice != null && DATED.contains(choice.key());
        fromField.setEnabled(dated);
        toField.setEnabled(dated);
        searchField.setEnabled(choice != null && "history".equals(choice.key()));
    }

    @Override
    public void refresh() {
        loadReport();
    }

    private void loadReport() {
        Choice choice = (Choice) reportBox.getSelectedItem();
        if (choice == null) {
            return;
        }
        LocalDate from;
        LocalDate to;
        try {
            from = optionalDate(fromField.getText());
            to = optionalDate(toField.getText());
        } catch (DateTimeParseException e) {
            Ui.error(this, "Use yyyy-MM-dd for the date filters, for example 2026-01-31.");
            return;
        }
        if (from != null && to != null && to.isBefore(from)) {
            Ui.error(this, "The To date cannot be before the From date.");
            return;
        }
        try {
            Report report = switch (choice.key()) {
                case "reagents" -> ReportDao.reagentInventory();
                case "damaged" -> ReportDao.damagedApparatus();
                case "lowstock" -> ReportDao.lowStockReagents();
                case "expired" -> ReportDao.expiredReagents();
                case "pending" -> ReportDao.requests("PENDING");
                case "approved" -> ReportDao.requests("APPROVED");
                case "rejected" -> ReportDao.requests("REJECTED");
                case "overdue" -> ReportDao.overdueLoans();
                case "history" -> ReportDao.loans(from, to, searchField.getText());
                case "unreturned" -> ReportDao.unreturnedApparatus();
                case "damage" -> ReportDao.damageReports();
                case "fines" -> ReportDao.fines();
                case "finepayments" -> ReportDao.finePayments();
                case "movements" -> ReportDao.movementHistory(from, to);
                case "activity" -> ReportDao.auditLog(from, to);
                case "clearance" -> ReportDao.clearances();
                default -> ReportDao.apparatusInventory();
            };
            show(report);
        } catch (SQLException e) {
            Ui.error(this, "Could not build the report:\n" + e.getMessage());
        }
    }

    private void show(Report report) {
        currentReport = report;
        DefaultTableModel model = new DefaultTableModel(
                report.columns().toArray(new String[0]), 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (List<String> row : report.rows()) {
            model.addRow(row.toArray());
        }
        JTable table = Ui.table(model);
        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            StringBuilder builder = new StringBuilder();
            for (int column = 0; column < model.getColumnCount(); column++) {
                builder.append(model.getColumnName(column))
                        .append(": ")
                        .append(model.getValueAt(modelRow, column))
                        .append("\n");
            }
            return builder.toString().trim();
        });
        tableBody.removeAll();
        tableBody.add(Ui.scroll(table), BorderLayout.CENTER);
        tableBody.revalidate();
        tableBody.repaint();
        count.setText(report.rowCount() + (report.rowCount() == 1 ? " row" : " rows"));
        exportButton.setEnabled(!report.isEmpty());
    }

    private void exportCsv() {
        if (currentReport == null) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export report as CSV");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV files", "csv"));
        chooser.setSelectedFile(new File(fileName(currentReport.title())));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = chooser.getSelectedFile();
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            file = new File(file.getParentFile(), file.getName() + ".csv");
        }
        try {
            Files.writeString(file.toPath(), toCsv(currentReport), StandardCharsets.UTF_8);
            JOptionPane.showMessageDialog(this,
                    "Report saved to:\n" + file.getAbsolutePath(), "Export complete",
                    JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException e) {
            Ui.error(this, "Could not write the file:\n" + e.getMessage());
        }
    }

    private static String fileName(String title) {
        return title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-") + ".csv";
    }

    private static String toCsv(Report report) {
        StringBuilder csv = new StringBuilder();
        csv.append(report.columns().stream().map(ReportsPanel::escape)
                .collect(Collectors.joining(","))).append("\r\n");
        for (List<String> row : report.rows()) {
            csv.append(row.stream().map(ReportsPanel::escape)
                    .collect(Collectors.joining(","))).append("\r\n");
        }
        return csv.toString();
    }

    private static String escape(String value) {
        return "\"" + (value == null ? "" : value.replace("\"", "\"\"")) + "\"";
    }

    private static LocalDate optionalDate(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : LocalDate.parse(value);
    }
}
