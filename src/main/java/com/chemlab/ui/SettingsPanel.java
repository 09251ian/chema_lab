package com.chemlab.ui;

import com.chemlab.db.Database;
import com.chemlab.db.DbSettings;
import com.chemlab.model.User;
import com.chemlab.ui.theme.ThemeManager;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;

/** Settings, appearance controls and the database connection location. */
public final class SettingsPanel extends JPanel {

    private final JLabel status = new JLabel(" ");
    private final JLabel databaseStatus = new JLabel(" ");
    private final JLabel databaseLocation = new JLabel(" ");

    public SettingsPanel(User user) {
        setOpaque(false);
        setLayout(new BorderLayout(0, 16));
        setBorder(BorderFactory.createEmptyBorder(22, 28, 24, 28));

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        add(stack, BorderLayout.NORTH);

        stackCard(stack, appearanceCard());
        stackCard(stack, databaseCard());

        refreshStatus();
        refreshDatabaseStatus();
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

    private Surface databaseCard() {
        Surface card = Ui.card(new BorderLayout(0, 14));

        JLabel title = new JLabel("Database connection");
        title.setFont(Ui.font(Font.BOLD, 16f));
        title.setForeground(Ui.TEXT);
        JLabel subtitle = new JLabel(
                "MySQL settings are stored in a file in your Windows profile, not in the program.");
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

        databaseStatus.setFont(Ui.font(Font.PLAIN, 13f));
        databaseStatus.setForeground(Ui.TEXT);
        Ui.slack(databaseStatus);
        databaseLocation.setFont(Ui.font(Font.PLAIN, 11f));
        databaseLocation.setForeground(Ui.FAINT);
        Ui.slack(databaseLocation);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(databaseStatus);
        body.add(Box.createVerticalStrut(4));
        body.add(databaseLocation);
        body.add(Box.createVerticalStrut(12));

        JButton change = Ui.secondary("Change database connection...");
        change.addActionListener(event -> openDatabaseSetup());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        buttons.add(change);
        body.add(buttons);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private void openDatabaseSetup() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        DatabaseSetupDialog dialog = new DatabaseSetupDialog(owner, null);
        dialog.setVisible(true);
        if (dialog.isReady()) {
            refreshDatabaseStatus();
        }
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
        refreshDatabaseStatus();
    }

    private void refreshStatus() {
        status.setText("Current theme: " + label(ThemeManager.currentTheme()) + " mode.");
    }

    private void refreshDatabaseStatus() {
        databaseLocation.setText("Settings file: " + Database.configFile());
        if (!Database.isConfigured()) {
            databaseStatus.setForeground(Ui.DANGER);
            databaseStatus.setText("Not configured yet. ChemLab will ask for the connection "
                    + "details the next time it starts.");
            return;
        }
        try {
            DbSettings settings = Database.settings();
            databaseStatus.setForeground(Ui.TEXT);
            databaseStatus.setText("Connected as " + settings.user() + " to "
                    + settings.host() + ":" + settings.port() + " / " + settings.database());
        } catch (RuntimeException e) {
            databaseStatus.setForeground(Ui.DANGER);
            databaseStatus.setText("The settings file could not be read: " + e.getMessage());
        }
    }

    private static String label(ThemeManager.Theme theme) {
        return theme == ThemeManager.Theme.DARK ? "dark" : "light";
    }
}
