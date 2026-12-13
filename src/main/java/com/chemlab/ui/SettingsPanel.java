package com.chemlab.ui;

import com.chemlab.model.User;
import com.chemlab.ui.theme.ThemeManager;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;

/** Settings and appearance controls. */
public final class SettingsPanel extends JPanel {

    private final JLabel status = new JLabel(" ");

    public SettingsPanel(User user) {
        setOpaque(false);
        setLayout(new BorderLayout(0, 16));
        setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        add(stack, BorderLayout.NORTH);

        stackCard(stack, appearanceCard());

        refreshStatus();
    }

    private void stackCard(JPanel stack, Surface card) {
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        stack.add(card);
        stack.add(Box.createVerticalStrut(16));
    }

    private Surface appearanceCard() {
        Surface card = Ui.card(new BorderLayout(0, 14));

        JLabel title = new JLabel("Appearance");
        title.setFont(Ui.font(Font.BOLD, 16f));
        title.setForeground(Ui.TEXT);
        JLabel subtitle = new JLabel(
                "Choose how ChemLab looks. The preference is saved automatically.");
        subtitle.setFont(Ui.font(Font.PLAIN, 12f));
        subtitle.setForeground(Ui.MUTED);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        Ui.slack(title);
        Ui.slack(subtitle);
        header.add(title);
        header.add(Box.createVerticalStrut(4));
        header.add(subtitle);
        card.add(header, BorderLayout.NORTH);

        JPanel controls = new JPanel();
        controls.setOpaque(false);
        controls.setLayout(new BoxLayout(controls, BoxLayout.X_AXIS));

        JButton light = Ui.secondary("Light mode");
        light.addActionListener(event -> switchTheme(ThemeManager.Theme.LIGHT));
        JButton dark = Ui.secondary("Dark mode");
        dark.addActionListener(event -> switchTheme(ThemeManager.Theme.DARK));
        controls.add(light);
        controls.add(Box.createHorizontalStrut(10));
        controls.add(dark);

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.add(controls, BorderLayout.NORTH);

        status.setFont(Ui.font(Font.PLAIN, 12f));
        status.setForeground(Ui.MUTED);
        Ui.slack(status);
        center.add(status, BorderLayout.CENTER);
        card.add(center, BorderLayout.CENTER);
        return card;
    }

    private void switchTheme(ThemeManager.Theme theme) {
        if (ThemeManager.currentTheme() == theme) {
            status.setText("Already using " + label(theme) + " mode.");
            return;
        }
        ThemeManager.applyTheme(theme);
        refreshStatus();
    }

    /** Re-reads the active theme, including switches made from the header toggle. */
    public void refreshTheme() {
        refreshStatus();
    }

    private void refreshStatus() {
        status.setText("Current theme: " + label(ThemeManager.currentTheme()) + " mode.");
    }

    private static String label(ThemeManager.Theme theme) {
        return theme == ThemeManager.Theme.DARK ? "dark" : "light";
    }
}