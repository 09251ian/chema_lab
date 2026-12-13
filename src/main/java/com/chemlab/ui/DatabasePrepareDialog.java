package com.chemlab.ui;

import com.chemlab.db.DatabaseProvisioner;
import com.chemlab.deploy.AppLog;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Window;
import java.sql.SQLException;
import java.util.concurrent.ExecutionException;

/**
 * Runs the shipped schema, migration and account scripts from inside the application.
 *
 * <p>Needs a MySQL account that may create databases, tables and users, so it asks for the
 * administrator credentials separately from the connection the application itself uses. The
 * scripts only add what is missing; they never drop a table or delete a row.</p>
 */
public final class DatabasePrepareDialog extends JDialog {

    private final JTextField adminUserField = Ui.textField("root");
    private final JPasswordField adminPasswordField = new JPasswordField();
    private final JPasswordField accountPasswordField = new JPasswordField();

    private final JLabel status = new JLabel(" ");
    private final JButton prepareButton = Ui.primary("Create tables and account");
    private final JButton cancelButton = Ui.secondary("Cancel");

    private final String host;
    private final int port;

    private boolean prepared;
    private String accountPassword;

    public DatabasePrepareDialog(Window owner, String host, int port) {
        super(owner, "ChemLab - Create database", ModalityType.APPLICATION_MODAL);
        this.host = host;
        this.port = port;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        AppIcon.apply(this);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(Ui.SURFACE);
        root.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));

        String detail = "ChemLab will create the " + DatabaseProvisioner.DATABASE
                + " database on " + host + ":" + port + ": its tables, the schema upgrades and"
                + " the " + DatabaseProvisioner.ACCOUNT + " account. Existing records are kept;"
                + " nothing is dropped.";
        root.add(Ui.dialogHeading("Create the laboratory database", html(detail, 420)),
                BorderLayout.NORTH);

        adminPasswordField.setFont(Ui.font(Font.PLAIN, 13f));
        adminPasswordField.setPreferredSize(new Dimension(320, 38));
        adminPasswordField.putClientProperty("JComponent.roundRect", true);
        adminPasswordField.putClientProperty("JTextField.placeholderText",
                "MySQL administrator password");

        accountPasswordField.setFont(Ui.font(Font.PLAIN, 13f));
        accountPasswordField.setPreferredSize(new Dimension(320, 38));
        accountPasswordField.putClientProperty("JComponent.roundRect", true);
        accountPasswordField.putClientProperty("JTextField.placeholderText",
                "At least " + DatabaseProvisioner.MIN_PASSWORD_LENGTH + " characters");

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        int row = 0;
        row = Ui.formField(form, constraints, row, "MySQL administrator", adminUserField);
        row = Ui.formField(form, constraints, row, "Administrator password",
                adminPasswordField);
        row = Ui.formField(form, constraints, row,
                "New " + DatabaseProvisioner.ACCOUNT + " password", accountPasswordField);

        status.setFont(Ui.font(Font.PLAIN, 12f));
        status.setForeground(Ui.MUTED);
        status.setVerticalAlignment(JLabel.TOP);
        status.setPreferredSize(new Dimension(420, 54));
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.insets = new java.awt.Insets(0, 0, 4, 0);
        constraints.anchor = GridBagConstraints.WEST;
        form.add(status, constraints);
        root.add(form, BorderLayout.CENTER);

        JPanel buttons = Ui.buttonRow();
        buttons.add(cancelButton);
        buttons.add(prepareButton);
        root.add(buttons, BorderLayout.SOUTH);

        setContentPane(root);
        prepareButton.addActionListener(event -> prepare());
        cancelButton.addActionListener(event -> dispose());

        pack();
        setMinimumSize(new Dimension(520, getHeight()));
        setResizable(false);
        setLocationRelativeTo(owner);
        getRootPane().setDefaultButton(prepareButton);
        adminUserField.requestFocusInWindow();
    }

    /** True once the scripts and the account were created and verified. */
    public boolean isPrepared() {
        return prepared;
    }

    /** The password chosen for the application account; only set after a successful run. */
    public String accountPassword() {
        return accountPassword;
    }

    private void prepare() {
        String adminUser = adminUserField.getText().trim();
        char[] adminSecret = adminPasswordField.getPassword();
        char[] accountSecret = accountPasswordField.getPassword();

        if (adminUser.isEmpty()) {
            showStatus("Enter the MySQL administrator user name, usually root.", false);
            return;
        }
        if (accountSecret.length < DatabaseProvisioner.MIN_PASSWORD_LENGTH) {
            showStatus("Use at least " + DatabaseProvisioner.MIN_PASSWORD_LENGTH
                    + " characters for the " + DatabaseProvisioner.ACCOUNT
                    + " password.", false);
            return;
        }

        String newPassword = new String(accountSecret);
        String adminPassword = new String(adminSecret);
        setBusy(true);
        showStatus("Creating the tables and the account on " + host + ":" + port + "...", null);

        new SwingWorker<DatabaseProvisioner.Summary, Void>() {
            @Override
            protected DatabaseProvisioner.Summary doInBackground() throws Exception {
                return DatabaseProvisioner.prepare(host, port, adminUser, adminPassword,
                        newPassword);
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    DatabaseProvisioner.Summary summary = get();
                    prepared = true;
                    accountPassword = newPassword;
                    AppLog.info("Database prepared from the setup window: "
                            + summary.statements() + " statements, "
                            + summary.scripts() + " scripts.");
                    dispose();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showStatus("The database creation was interrupted. Nothing was saved.",
                            false);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String message = cause instanceof SQLException || cause instanceof
                            IllegalArgumentException || cause instanceof IllegalStateException
                            ? cause.getMessage()
                            : cause.toString();
                    AppLog.warn("Database preparation failed: " + message);
                    showStatus(message, false);
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        prepareButton.setEnabled(!busy);
        cancelButton.setEnabled(!busy);
        adminUserField.setEnabled(!busy);
        adminPasswordField.setEnabled(!busy);
        accountPasswordField.setEnabled(!busy);
        setCursor(Cursor.getPredefinedCursor(busy ? Cursor.WAIT_CURSOR : Cursor.DEFAULT_CURSOR));
    }

    private void showStatus(String text, Boolean success) {
        status.setForeground(success == null ? Ui.MUTED
                : success ? Ui.SUCCESS : Ui.DANGER);
        status.setText(html(text, 420));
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
