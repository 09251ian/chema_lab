package com.chemlab.ui;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.JTable;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.util.function.IntFunction;

/** Shows a detailed, theme-aware preview popup while the pointer rests on a table row. */
public final class HoverPreview {

    private HoverPreview() {
    }

    public static void install(JTable table, IntFunction<String> textProvider) {
        if (table == null || textProvider == null) {
            return;
        }
        final Timer[] showTimer = new Timer[1];
        final Timer[] hideTimer = new Timer[1];
        final JWindow[] window = new JWindow[1];
        final int[] currentRow = new int[]{-1};
        final boolean[] mouseInPopup = new boolean[]{false};

        Runnable hide = () -> {
            if (showTimer[0] != null) {
                showTimer[0].stop();
            }
            if (hideTimer[0] != null) {
                hideTimer[0].stop();
            }
            if (window[0] != null) {
                window[0].setVisible(false);
                window[0].dispose();
                window[0] = null;
            }
            mouseInPopup[0] = false;
            currentRow[0] = -1;
        };

        Runnable scheduleHide = () -> {
            if (hideTimer[0] != null) {
                hideTimer[0].stop();
            }
            hideTimer[0] = new Timer(120, e -> {
                if (!mouseInPopup[0]) {
                    hide.run();
                }
            });
            hideTimer[0].setRepeats(false);
            hideTimer[0].start();
        };

        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                if (row < 0) {
                    if (currentRow[0] >= 0) {
                        scheduleHide.run();
                    }
                    return;
                }
                if (row == currentRow[0] && window[0] != null) {
                    return;
                }
                if (showTimer[0] != null) {
                    showTimer[0].stop();
                }
                if (window[0] != null) {
                    hide.run();
                }
                currentRow[0] = row;
                final int targetRow = row;
                final Point screenPoint = event.getLocationOnScreen();
                showTimer[0] = new Timer(500, e -> {
                    String text = textProvider.apply(targetRow);
                    if (text == null || text.isBlank()) {
                        hide.run();
                        return;
                    }
                    if (currentRow[0] != targetRow) {
                        return;
                    }
                    show(table, screenPoint, text, window, mouseInPopup, scheduleHide);
                });
                showTimer[0].setRepeats(false);
                showTimer[0].start();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseExited(MouseEvent event) {
                scheduleHide.run();
            }
        });
    }

    private static void show(JTable table, Point screenLocation, String text,
                             JWindow[] windowHolder, boolean[] mouseInPopup,
                             Runnable scheduleHide) {
        Window owner = SwingUtilities.getWindowAncestor(table);
        JWindow window = new JWindow(owner);
        window.setFocusableWindowState(false);
        JLabel label = new JLabel("<html>" + escape(text) + "</html>");
        label.setFont(Ui.font(Font.PLAIN, 12f));
        label.setForeground(Ui.TEXT);
        label.setBorder(javax.swing.BorderFactory.createEmptyBorder(10, 12, 10, 12));
        javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout());
        panel.setBackground(Ui.SURFACE);
        panel.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                javax.swing.BorderFactory.createLineBorder(Ui.BORDER, 1),
                javax.swing.BorderFactory.createEmptyBorder(0, 0, 0, 0)));
        panel.add(label, java.awt.BorderLayout.CENTER);
        window.setContentPane(panel);

        window.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                mouseInPopup[0] = true;
            }

            @Override
            public void mouseExited(MouseEvent event) {
                mouseInPopup[0] = false;
                scheduleHide.run();
            }
        });

        window.pack();
        Dimension size = window.getSize();
        Rectangle screen = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getBounds();
        int x = screenLocation.x + 18;
        int y = screenLocation.y + 18;
        if (x + size.width > screen.x + screen.width) {
            x = screenLocation.x - size.width - 8;
        }
        if (x < screen.x) {
            x = screen.x + 8;
        }
        if (y + size.height > screen.y + screen.height) {
            y = screenLocation.y - size.height - 8;
        }
        if (y < screen.y) {
            y = screen.y + 8;
        }
        window.setLocation(x, y);
        window.setVisible(true);
        windowHolder[0] = window;
    }

    private static String escape(String text) {
        StringBuilder builder = new StringBuilder();
        for (String line : text.split("\\n", -1)) {
            String escaped = line.replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;");
            builder.append(escaped).append("<br>");
        }
        return builder.toString();
    }
}
