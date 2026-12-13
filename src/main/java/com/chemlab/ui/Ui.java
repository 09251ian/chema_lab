package com.chemlab.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Shared design tokens and component helpers for every screen. */
public final class Ui {

    // Canvas and surfaces - light palette by default; ThemeManager swaps every token.
    public static Color CANVAS = new Color(0xF1F5F9);
    public static Color SURFACE = new Color(0xFFFFFF);
    public static Color SIDEBAR = new Color(0xFFFFFF);
    public static Color ZEBRA = new Color(0xF8FAFC);
    public static Color BORDER = new Color(0xE2E8F0);
    public static Color SELECTION = new Color(0xDBEAFE);

    // Text
    public static Color TEXT = new Color(0x0F172A);
    public static Color MUTED = new Color(0x64748B);
    public static Color FAINT = new Color(0x94A3B8);

    // Brand and semantics
    public static Color BRAND = new Color(0x2563EB);
    public static Color BRAND_HOVER = new Color(0x3B82F6);
    public static Color BRAND_TINT = new Color(0xE8F0FE);
    public static Color SUCCESS = new Color(0x059669);
    public static Color SUCCESS_TINT = new Color(0xECFDF5);
    public static Color SUCCESS_BORDER = new Color(0xA7F3D0);
    public static Color WARNING = new Color(0xB45309);
    public static Color WARNING_TINT = new Color(0xFFFBEB);
    public static Color WARNING_BORDER = new Color(0xFDE68A);
    public static Color DANGER = new Color(0xDC2626);
    public static Color DANGER_TINT = new Color(0xFEF2F2);
    public static Color DANGER_BORDER = new Color(0xFECACA);
    public static Color SLATE_TINT = new Color(0xF2F4F7);
    public static Color INFO = new Color(0x1D4ED8);
    public static Color INFO_TINT = new Color(0xEFF6FF);

    private static final String FAMILY = "Segoe UI";

    private Ui() {
    }

    public static Font font(int style, float size) {
        return new Font(FAMILY, style, Math.round(size));
    }

    public static JLabel title(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.BOLD, 20f));
        label.setForeground(TEXT);
        return label;
    }

    public static JLabel subtitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.PLAIN, 12.5f));
        label.setForeground(MUTED);
        return label;
    }

    public static JLabel sectionLabel(String text) {
        JLabel label = new JLabel(text.toUpperCase());
        label.setFont(font(Font.BOLD, 10f));
        label.setForeground(FAINT);
        return label;
    }

    public static JLabel body(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.PLAIN, 13f));
        label.setForeground(TEXT);
        return label;
    }

    /** White, bordered, rounded card with comfortable padding. */
    public static Surface card() {
        Surface card = new Surface(new BorderLayout(), SURFACE, BORDER, 12);
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        return card;
    }

    public static Surface card(java.awt.LayoutManager layout) {
        Surface card = new Surface(layout, SURFACE, BORDER, 12);
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        return card;
    }

    public static JButton primary(String text) {
        return primary(text, null);
    }

    public static JButton primary(String text, javax.swing.Icon icon) {
        JButton button = baseButton(text, icon);
        button.setBackground(BRAND);
        button.setForeground(Color.WHITE);
        installHover(button, BRAND, BRAND_HOVER);
        return button;
    }

    public static JButton secondary(String text) {
        return secondary(text, null);
    }

    public static JButton secondary(String text, javax.swing.Icon icon) {
        JButton button = baseButton(text, icon);
        button.setBackground(SURFACE);
        button.setForeground(TEXT);
        button.setBorder(new RoundedBorder(BORDER, 10, new Insets(8, 13, 8, 13)));
        installHover(button, SURFACE, SLATE_TINT);
        return button;
    }

    public static JButton iconButton(javax.swing.Icon icon, String tooltip) {
        JButton button = secondary("");
        button.setIcon(icon);
        button.setToolTipText(tooltip);
        button.setPreferredSize(new Dimension(36, 36));
        button.setBorder(new RoundedBorder(BORDER, 10, new Insets(0, 0, 0, 0)));
        return button;
    }

    private static JButton baseButton(String text, javax.swing.Icon icon) {
        JButton button = new JButton(text);
        button.setFont(font(Font.BOLD, 12f));
        button.setIcon(icon);
        button.setIconTextGap(8);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 14));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.putClientProperty("JComponent.roundRect", true);
        return button;
    }

    private static void installHover(JButton button, Color normal, Color hover) {
        button.putClientProperty("chemlab.normalBg", normal);
        button.putClientProperty("chemlab.hoverBg", hover);
        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                Color h = (Color) button.getClientProperty("chemlab.hoverBg");
                button.setBackground(h != null ? h : hover);
            }

            @Override
            public void mouseExited(MouseEvent event) {
                Color n = (Color) button.getClientProperty("chemlab.normalBg");
                button.setBackground(n != null ? n : normal);
            }
        });
    }

    /** Rounded tinted tile that holds one icon. */
    public static Surface tile(javax.swing.Icon icon, Color fill, int size) {
        Surface tile = new Surface(new GridBagLayout(), fill, null, Math.max(8, size / 3));
        tile.setPreferredSize(new Dimension(size, size));
        tile.setMinimumSize(new Dimension(size, size));
        tile.add(new JLabel(icon));
        return tile;
    }

    /** Circular initials avatar. */
    public static Surface avatar(String fullName, int size) {
        String initials = initials(fullName);
        Surface avatar = new Surface(new GridBagLayout(), BRAND_TINT, null, size);
        avatar.setPreferredSize(new Dimension(size, size));
        avatar.setMinimumSize(new Dimension(size, size));
        JLabel label = new JLabel(initials, SwingConstants.CENTER);
        label.setFont(font(Font.BOLD, size * 0.36f));
        label.setForeground(BRAND);
        avatar.add(label);
        return avatar;
    }

    /** Rounded count or label pill. */
    public static final class Pill extends Surface {

        private final JLabel label;

        private Pill(String text, Color foreground, Color background) {
            super(new GridBagLayout(), background, null, 20);
            setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
            label = new JLabel(text);
            label.setFont(font(Font.BOLD, 11f));
            label.setForeground(foreground);
            add(label);
        }

        public void setText(String text) {
            label.setText(text);
            revalidate();
        }
    }

    public static Pill pill(String text, Color foreground, Color background) {
        return new Pill(text, foreground, background);
    }

    /**
     * Adds a little right padding and lets BoxLayout stretch the label, so text is
     * never laid out at exactly its measured width (which clips on fractional metrics).
     */
    public static JLabel slack(JLabel label) {
        label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
        int height = label.getPreferredSize().height;
        if (height <= 0) {
            // Empty labels report no preferred height; keep them visible when filled later.
            height = label.getFontMetrics(label.getFont()).getHeight() + 2;
        }
        label.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return label;
    }

    /** Right-aligned numeric cell that keeps the zebra striping. */
    public static DefaultTableCellRenderer numericRenderer() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable owner, Object value, boolean selected,
                                                           boolean focused, int row, int column) {
                Component component = super.getTableCellRendererComponent(
                        owner, value, selected, focused, row, column);
                setHorizontalAlignment(SwingConstants.RIGHT);
                setOpaque(true);
                setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
                if (!selected) {
                    setBackground(row % 2 == 0 ? SURFACE : ZEBRA);
                    setForeground(TEXT);
                }
                return component;
            }
        };
    }

    public static JTable table(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(40);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setBackground(SURFACE);
        table.setForeground(TEXT);
        table.setFont(font(Font.PLAIN, 13f));
        table.setSelectionBackground(SELECTION);
        table.setSelectionForeground(TEXT);
        table.setAutoCreateRowSorter(true);
        table.setBorder(BorderFactory.createEmptyBorder());

        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setPreferredSize(new Dimension(0, 38));
        header.setBackground(SURFACE);
        header.setForeground(MUTED);
        header.setFont(font(Font.BOLD, 10f));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        header.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable owner, Object value, boolean selected,
                                                           boolean focused, int row, int column) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(
                        owner, value, selected, focused, row, column);
                label.setOpaque(true);
                label.setBackground(SURFACE);
                label.setForeground(MUTED);
                label.setFont(font(Font.BOLD, 10f));
                label.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
                return label;
            }
        });

        DefaultTableCellRenderer cell = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable owner, Object value, boolean selected,
                                                           boolean focused, int row, int column) {
                Component component = super.getTableCellRendererComponent(
                        owner, value, selected, focused, row, column);
                setOpaque(true);
                setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
                if (!selected) {
                    setBackground(row % 2 == 0 ? SURFACE : ZEBRA);
                    setForeground(TEXT);
                }
                return component;
            }
        };
        table.setDefaultRenderer(Object.class, cell);
        return table;
    }

    public static JScrollPane scroll(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(SURFACE);
        scroll.getViewport().setBackground(SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    /** Centered placeholder for an empty table or list. */
    public static JPanel emptyState(String heading, String detail) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        JPanel stack = new JPanel(new BorderLayout(0, 8));
        stack.setOpaque(false);
        JLabel title = new JLabel(heading, SwingConstants.CENTER);
        title.setFont(font(Font.BOLD, 14f));
        title.setForeground(TEXT);
        JLabel text = new JLabel(detail, SwingConstants.CENTER);
        text.setFont(font(Font.PLAIN, 12f));
        text.setForeground(MUTED);
        stack.add(title, BorderLayout.NORTH);
        stack.add(text, BorderLayout.CENTER);
        panel.add(stack);
        return panel;
    }

    /** Search field with a leading icon, used in the inventory toolbars. */
    public static final class SearchBox extends Surface {

        private final JTextField field = new JTextField();

        private SearchBox(String placeholder) {
            super(new BorderLayout(0, 0), SURFACE, BORDER, 10);
            setPreferredSize(new Dimension(320, 38));
            JLabel icon = new JLabel(Icons.of(Icons.Glyph.SEARCH, FAINT, 16));
            icon.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 8));
            field.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
            field.setOpaque(false);
            field.setFont(font(Font.PLAIN, 13f));
            field.setForeground(TEXT);
            field.putClientProperty("JTextField.placeholderText", placeholder);
            add(icon, BorderLayout.WEST);
            add(field, BorderLayout.CENTER);
        }

        public JTextField field() {
            return field;
        }
    }

    public static SearchBox searchBox(String placeholder) {
        return new SearchBox(placeholder);
    }

    /** Label-above-field row for the modern dialog forms. */
    public static int formField(JPanel form, GridBagConstraints constraints, int row,
                                String label, JComponent field) {
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.anchor = GridBagConstraints.WEST;
        constraints.insets = new Insets(0, 0, 4, 0);
        JLabel caption = new JLabel(label);
        caption.setFont(font(Font.PLAIN, 12f));
        caption.setForeground(MUTED);
        form.add(caption, constraints);

        constraints.gridy = row + 1;
        constraints.insets = new Insets(0, 0, 12, 0);
        form.add(field, constraints);
        return row + 2;
    }

    public static JTextField textField(String placeholder) {
        JTextField field = new JTextField();
        field.setFont(font(Font.PLAIN, 13f));
        field.setPreferredSize(new Dimension(320, 38));
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.putClientProperty("JComponent.roundRect", true);
        return field;
    }

    public static JPanel dialogHeading(String heading, String detail) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        JLabel title = new JLabel(heading);
        title.setFont(font(Font.BOLD, 17f));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel(detail);
        subtitle.setFont(font(Font.PLAIN, 12f));
        subtitle.setForeground(MUTED);
        panel.add(title, BorderLayout.NORTH);
        panel.add(subtitle, BorderLayout.CENTER);
        return panel;
    }

    public static JPanel buttonRow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        row.setOpaque(false);
        return row;
    }

    public static DefaultTableModel readOnlyModel(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    /** The id stored in column 0 of the selected row, or null when nothing is selected. */
    public static Integer selectedId(JTable table) {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        Object value = table.getModel().getValueAt(modelRow, 0);
        return value instanceof Integer id ? id : null;
    }

    public static Integer selectedIdOrWarn(Component parent, JTable table) {
        Integer id = selectedId(table);
        if (id == null) {
            JOptionPane.showMessageDialog(parent, "Select a row from the table first.",
                    "Nothing selected", JOptionPane.INFORMATION_MESSAGE);
        }
        return id;
    }

    public static void error(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, "Error", JOptionPane.ERROR_MESSAGE);
    }

    public static void info(Component parent, String message) {
        JOptionPane.showMessageDialog(parent, message, "Done",
                JOptionPane.INFORMATION_MESSAGE);
    }

    public static boolean confirm(Component parent, String message) {
        return JOptionPane.showConfirmDialog(parent, message, "Please confirm",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
    }

    /** Right-aligns a table header to match its numeric cells. */
    public static void alignHeader(JTable table, int column, int alignment) {
        // A dedicated renderer per column: the default header renderer is shared, so
        // changing its alignment would leak onto the other headers.
        DefaultTableCellRenderer renderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable owner, Object value, boolean selected,
                                                           boolean focused, int row, int col) {
                JLabel label = (JLabel) super.getTableCellRendererComponent(
                        owner, value, selected, focused, row, col);
                label.setOpaque(true);
                label.setBackground(SURFACE);
                label.setForeground(MUTED);
                label.setFont(font(Font.BOLD, 10f));
                label.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
                label.setHorizontalAlignment(alignment);
                return label;
            }
        };
        table.getColumnModel().getColumn(column).setHeaderRenderer(renderer);
    }

    /** Short date used in tables, e.g. "Dec 6, 2026". */
    public static String date(java.time.LocalDate value) {
        return value == null ? ""
                : value.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy",
                        java.util.Locale.ENGLISH));
    }

    /** Date and time used in tables, e.g. "Dec 6, 14:05". */
    public static String dateTime(java.time.LocalDateTime value) {
        return value == null ? ""
                : value.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm",
                        java.util.Locale.ENGLISH));
    }

    /** Decimals without trailing zeros, so 250.00 reads as 250. */
    public static String text(java.math.BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    /** Peso amount with two decimals, for fines and payments. */
    public static String money(java.math.BigDecimal value) {
        return "PHP " + (value == null ? "0.00"
                : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString());
    }

    /** Rounded outline used by secondary buttons and icon buttons. */
    private static final class RoundedBorder extends javax.swing.border.AbstractBorder {

        private final Color color;
        private final int arc;
        private final Insets insets;

        private RoundedBorder(Color color, int arc, Insets insets) {
            this.color = color;
            this.arc = arc;
            this.insets = insets;
        }

        @Override
        public void paintBorder(Component component, java.awt.Graphics graphics,
                                int x, int y, int width, int height) {
            java.awt.Graphics2D g = (java.awt.Graphics2D) graphics.create();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(color);
            g.drawRoundRect(x, y, width - 1, height - 1, arc, arc);
            g.dispose();
        }

        @Override
        public Insets getBorderInsets(Component component) {
            return insets;
        }

        @Override
        public Insets getBorderInsets(Component component, Insets target) {
            target.set(insets.top, insets.left, insets.bottom, insets.right);
            return target;
        }
    }

    private static String initials(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "?";
        }
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder initials = new StringBuilder();
        for (String part : parts) {
            if (!part.isBlank() && initials.length() < 2) {
                initials.append(Character.toUpperCase(part.charAt(0)));
            }
        }
        return initials.isEmpty() ? "?" : initials.toString();
    }
}
