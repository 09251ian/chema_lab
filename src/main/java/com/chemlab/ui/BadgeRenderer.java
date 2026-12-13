package com.chemlab.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.table.TableCellRenderer;

/** Paints a status value as a soft pill instead of plain cell text. */
public final class BadgeRenderer extends JComponent implements TableCellRenderer {

    private String text = "";
    private Color textColor = Ui.MUTED;
    private Color fillColor = Ui.SLATE_TINT;
    private boolean selected;
    private int row;

    public BadgeRenderer() {
        setFont(Ui.font(java.awt.Font.BOLD, 11f));
        setOpaque(true);
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        this.text = value == null ? "" : value.toString();
        this.selected = isSelected;
        this.row = row;
        switch (text) {
            case "Intact", "OK", "Approved", "Cleared", "Paid" -> {
                textColor = Ui.SUCCESS;
                fillColor = Ui.SUCCESS_TINT;
            }
            case "Chipped / Cracked", "Low stock", "Pending", "Partially returned",
                 "Under repair", "Expiring soon", "Partially Paid", "Settle" -> {
                textColor = Ui.WARNING;
                fillColor = Ui.WARNING_TINT;
            }
            case "Broken", "Expired", "Contaminated", "Rejected", "Overdue",
                 "Condemned", "Missing", "Not cleared", "Open", "Unpaid" -> {
                textColor = Ui.DANGER;
                fillColor = Ui.DANGER_TINT;
            }
            case "Borrowed", "Available", "New" -> {
                textColor = Ui.INFO;
                fillColor = Ui.INFO_TINT;
            }
            case "Empty", "Returned", "Read" -> {
                textColor = Ui.MUTED;
                fillColor = Ui.SLATE_TINT;
            }
            case "Archived", "Cancelled", "Settled", "Waived", "Receipt" -> {
                textColor = Ui.MUTED;
                fillColor = Ui.SLATE_TINT;
            }
            default -> {
                textColor = Ui.MUTED;
                fillColor = Ui.SLATE_TINT;
            }
        }
        return this;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(selected ? Ui.SELECTION : (row % 2 == 0 ? Ui.SURFACE : Ui.ZEBRA));
        g.fillRect(0, 0, getWidth(), getHeight());

        java.awt.FontMetrics metrics = getFontMetrics(getFont());
        int pillHeight = 22;
        int pillWidth = metrics.stringWidth(text) + 22;
        int x = 14;
        int y = (getHeight() - pillHeight) / 2;
        g.setColor(fillColor);
        g.fillRoundRect(x, y, pillWidth, pillHeight, pillHeight, pillHeight);
        g.setColor(textColor);
        g.setFont(getFont());
        int textX = x + 11;
        int textY = y + (pillHeight - metrics.getHeight()) / 2 + metrics.getAscent();
        g.drawString(text, textX, textY);
        g.dispose();
    }
}
