package com.chemlab.ui;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Window;
import java.io.IOException;
import java.sql.SQLException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

import com.chemlab.db.Database;
import com.chemlab.db.DatabaseProvisioner;
import com.chemlab.db.DbSettings;
import com.chemlab.deploy.AppLog;

/**
 * First-run (and later) editor for the external MySQL connection.
 *
 * <p>The settings are written to the file {@link Database#configFile()} reports: the
 * application folder's {@code config\db.properties}, {@code %APPDATA%\ChemLab\db.properties}
 * when that folder is read-only, or the working directory's {@code db.properties} in a
 * development build. Nothing is
 * saved until a test connection succeeds, and the password never leaves this machine.</p>
 */
public final class DatabaseSetupDialog extends JDialog {

    private final JTextField hostField = Ui.textField("localhost");
    private final JTextField portField = Ui.textField("3306");
    private final JTextField databaseField = Ui.textField("chemlab");
    private final JTextField userField = Ui.textField("MySQL user name");
    private final JPasswordField passwordField = new JPasswordField();

    private final JLabel status = new JLabel(" ");
    private final JButton testButton = Ui.secondary("Test connection");
    private final JButton prepareButton = Ui.secondary("Create tables…");
    private final JButton saveButton = Ui.primary("Save and continue");
    private final JButton exitButton = Ui.secondary("Exit");

    private boolean ready;

    public DatabaseSetupDialog(Window owner, String problem) {
        super(owner, "ChemLab - Database setup", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        AppIcon.apply(this);

        JPanel root = new JPanel(new BorderLayout(0, 16));
        root.setBackground(Ui.SURFACE);
        root.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));

        String detail = problem == null || problem.isBlank()
                ? "ChemLab stores its MySQL connection settings in a file on this computer."
                : problem;
        root.add(Ui.dialogHeading("Connect ChemLab to MySQL", html(detail, 400)),
                BorderLayout.NORTH);

        passwordField.setFont(Ui.font(Font.PLAIN, 13f));
        passwordField.setPreferredSize(new Dimension(320, 38));
        passwordField.putClientProperty("JComponent.roundRect", true);
        passwordField.putClientProperty("JTextField.placeholderText", "MySQL password");

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        int row = 0;
        row = Ui.formField(form, constraints, row, "MySQL host", hostField);
        row = Ui.formField(form, constraints, row, "Port", portField);
        row = Ui.formField(form, constraints, row, "Database name", databaseField);
        row = Ui.formField(form, constraints, row, "User name", userField);
        row = Ui.formField(form, constraints, row, "Password", passwordField);

        status.setFont(Ui.font(Font.PLAIN, 12f));
        status.setForeground(Ui.MUTED);
        status.setVerticalAlignment(JLabel.TOP);
        status.setPreferredSize(new Dimension(400, 46));
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.insets = new java.awt.Insets(0, 0, 4, 0);
        constraints.anchor = GridBagConstraints.WEST;
        form.add(status, constraints);

        root.add(form, BorderLayout.CENTER);

        JLabel location = new JLabel("Settings file: " + Database.configFile());
        location.setFont(Ui.font(Font.PLAIN, 11f));
        location.setForeground(Ui.FAINT);
        Ui.slack(location);

        JPanel footer = new JPanel(new BorderLayout(0, 12));
        footer.setOpaque(false);
        footer.add(location, BorderLayout.NORTH);

        JPanel buttons = Ui.buttonRow();
        buttons.add(exitButton);
        buttons.add(prepareButton);
        buttons.add(testButton);
        buttons.add(saveButton);
        footer.add(buttons, BorderLayout.CENTER);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);

        testButton.addActionListener(event -> verify(false));
        saveButton.addActionListener(event -> verify(true));
        exitButton.addActionListener(event -> dispose());
        prepareButton.addActionListener(event -> openPrepare());

        prefill();
        pack();
        setMinimumSize(new Dimension(500, getHeight()));
        setResizable(false);
        setLocationRelativeTo(owner);
        getRootPane().setDefaultButton(saveButton);
        hostField.requestFocusInWindow();
    }

    /** True once valid settings were saved, so the caller may continue to the login screen. */
    public boolean isReady() {
        return ready;
    }

    private void prefill() {
        DbSettings defaults = DbSettings.defaults();
        hostField.setText(defaults.host());
        portField.setText(Integer.toString(defaults.port()));
        databaseField.setText(defaults.database());
        userField.setText(defaults.user());
        try {
            if (Database.isConfigured()) {
                DbSettings saved = Database.settings();
                hostField.setText(saved.host());
                portField.setText(Integer.toString(saved.port()));
                databaseField.setText(saved.database());
                userField.setText(saved.user());
                passwordField.setText(saved.password());
            }
        } catch (RuntimeException e) {
            showStatus("The existing settings file could not be read: " + e.getMessage(), false);
        }
    }

    private void verify(boolean saveAndContinue) {
        DbSettings candidate;
        try {
            candidate = new DbSettings(hostField.getText(), port(), databaseField.getText(),
                    userField.getText(), new String(passwordField.getPassword())).validated();
        } catch (IllegalArgumentException e) {
            showStatus(e.getMessage(), false);
            return;
        }

        setBusy(true);
        showStatus("Connecting to " + candidate.host() + ":" + candidate.port()
                + "/" + candidate.database() + "...", null);
        try {
            Database.testConnection(candidate);
            boolean schema = Database.schemaPresent(candidate);
            if (saveAndContinue) {
                Database.save(candidate);
                Database.reload();
                AppLog.info("Database settings saved to " + Database.configFile()
                        + " (host " + candidate.host() + ", database " + candidate.database() + ")");
                ready = true;
                dispose();
                return;
            }
            if (schema) {
                showStatus("Connected. The ChemLab tables were found.", true);
            } else {
                showStatus("Connected, but the ChemLab tables are missing. Press \"Create "
                        + "tables…\" to let ChemLab import schema.sql and the migrations, or "
                        + "import them yourself and test again.", false);
            }
        } catch (SQLException e) {
            String message = Database.explain(e, candidate);
            AppLog.warn("Database connection test failed: " + message);
            showStatus(message, false);
        } catch (IOException e) {
            showStatus("Could not save " + Database.configFile() + ": " + e.getMessage(), false);
        } finally {
            setBusy(false);
        }
    }

    /**
     * Opens the import window, then fills in the application account it created. Saving stays
     * an explicit step, so the same tested path writes the settings file.
     */
    private void openPrepare() {
        DbSettings target;
        try {
            target = new DbSettings(hostField.getText(), port(), databaseField.getText(),
                    userField.getText(), "").validated();
        } catch (IllegalArgumentException e) {
            showStatus(e.getMessage(), false);
            return;
        }

        DatabasePrepareDialog dialog = new DatabasePrepareDialog(this, target.host(),
                target.port());
        dialog.setVisible(true);
        if (!dialog.isPrepared()) {
            return;
        }

        databaseField.setText(DatabaseProvisioner.DATABASE);
        userField.setText(DatabaseProvisioner.ACCOUNT);
        passwordField.setText(dialog.accountPassword());
        showStatus("Tables and the " + DatabaseProvisioner.ACCOUNT + " account are ready in "
                + "the " + DatabaseProvisioner.DATABASE + " database. Press \"Save and "
                + "continue\" to finish.", true);
    }

    private int port() {
        try {
            return Integer.parseInt(portField.getText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("The port must be a number, for example 3306.");
        }
    }

    private void setBusy(boolean busy) {
        testButton.setEnabled(!busy);
        prepareButton.setEnabled(!busy);
        saveButton.setEnabled(!busy);
        exitButton.setEnabled(!busy);
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    private void showStatus(String text, Boolean success) {
        status.setForeground(success == null ? Ui.MUTED
                : success ? Ui.SUCCESS : Ui.DANGER);
        status.setText(html(text, 400));
    }

    /** Wraps text for a Swing label without letting MySQL messages break the markup. */
    private static String html(String text, int width) {
        String escaped = text == null ? "" : text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\n", "<br>");
        return "<html><body style='width:" + width + "px'>" + escaped + "</body></html>";
    }
}
