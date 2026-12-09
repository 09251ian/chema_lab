package com.chemlab.ui;

import com.chemlab.ui.theme.ThemeManager;

import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.FlowLayout;

/**
 * Sun / moon button that switches the application between light and dark mode.
 * The icon shows what a click will give you: a moon in light mode, a sun in dark mode.
 */
public final class ThemeToggle extends JPanel {

    private final JButton button;

    public ThemeToggle() {
        super(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        setOpaque(false);
        button = Ui.iconButton(Icons.of(Icons.Glyph.MOON, Ui.MUTED, 17), "Switch to dark mode");
        button.addActionListener(event -> ThemeManager.toggle());
        add(button);
        refreshTheme();
    }

    /** Rebuilds the icon and tooltip; called by {@link ThemeManager} after a switch. */
    public void refreshTheme() {
        boolean dark = ThemeManager.currentTheme() == ThemeManager.Theme.DARK;
        button.setIcon(Icons.of(dark ? Icons.Glyph.SUN : Icons.Glyph.MOON, Ui.MUTED, 17));
        button.setToolTipText(dark ? "Switch to light mode" : "Switch to dark mode");
        repaint();
    }
}
