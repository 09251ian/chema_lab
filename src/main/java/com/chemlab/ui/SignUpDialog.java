package com.chemlab.ui;

import com.chemlab.dao.UserDao;
import com.chemlab.model.Role;
import com.chemlab.security.Passwords;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

/**
 * Self-service account creation opened from the sign-in screen. The account type
 * list comes from {@link UserDao#selfServiceRoles()}, so the form and the DAO guard
 * cannot drift apart.
 */
public final class SignUpDialog extends JDialog {

    private final JTextField usernameField = Ui.textField("Choose a username");
    private final JTextField nameField = Ui.textField("Your full name");
    private final JTextField contactField = Ui.textField("Contact number");
    private final JTextField idField = Ui.textField("ID number");
    private final JComboBox<Role> roleBox;
    private final JPasswordField passwordField = new JPasswordField();
    private final JPasswordField confirmField = new JPasswordField();

    private boolean saved;
    private String createdUsername;

    public SignUpDialog(JFrame owner) {
        super(owner, "Create an account", true);
        List<Role> roles = UserDao.selfServiceRoles();
        roleBox = new JComboBox<>(roles.toArray(new Role[0]));
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(Ui.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
        content.add(Ui.dialogHeading("Create an account",
                "Choose the account type that matches how you use the laboratory."),
                BorderLayout.NORTH);

        for (JPasswordField field : List.of(passwordField, confirmField)) {
            field.setFont(Ui.font(Font.PLAIN, 13f));
            field.setPreferredSize(new Dimension(320, 38));
            field.putClientProperty("JComponent.roundRect", true);
        }
        passwordField.putClientProperty("JTextField.placeholderText",
                "At least " + Passwords.MIN_LENGTH + " characters");
        confirmField.putClientProperty("JTextField.placeholderText", "Repeat the password");
        roleBox.setFont(Ui.font(Font.PLAIN, 13f));
        roleBox.setPreferredSize(new Dimension(320, 38));
        roleBox.setBackground(Ui.SURFACE);
        roleBox.putClientProperty("JComponent.roundRect", true);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        int row = 0;
        row = Ui.formField(form, constraints, row, "Username", usernameField);
        row = Ui.formField(form, constraints, row, "Full name", nameField);
        row = Ui.formField(form, constraints, row, "Contact number", contactField);
        row = Ui.formField(form, constraints, row, "ID number", idField);
        row = Ui.formField(form, constraints, row, "Account type", roleBox);
        row = Ui.formField(form, constraints, row, "Password", passwordField);
        row = Ui.formField(form, constraints, row, "Confirm password", confirmField);

        JLabel note = new JLabel("<html>Laboratory technician and administrator accounts are"
                + " created by an administrator.</html>");
        note.setFont(Ui.font(Font.PLAIN, 11.5f));
        note.setForeground(Ui.MUTED);
        constraints.gridy = row;
        constraints.insets = new java.awt.Insets(0, 0, 0, 0);
        form.add(note, constraints);
        content.add(form, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(0, 10));
        footer.setOpaque(false);
        JLabel already = new JLabel("Already have an account? Sign in instead.");
        already.setFont(Ui.font(Font.PLAIN, 11.5f));
        already.setForeground(Ui.MUTED);
        footer.add(already, BorderLayout.NORTH);

        JPanel actions = Ui.buttonRow();
        JButton cancel = Ui.secondary("Cancel");
        cancel.addActionListener(event -> dispose());
        JButton create = Ui.primary("Create account");
        create.addActionListener(event -> save());
        actions.add(cancel);
        actions.add(create);
        footer.add(actions, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(create);
        pack();
        setLocationRelativeTo(owner);
        usernameField.requestFocusInWindow();
    }

    public boolean isSaved() {
        return saved;
    }

    /** Username of the created account, so the sign-in form can prefill it. */
    public String createdUsername() {
        return createdUsername;
    }

    private void save() {
        String username = usernameField.getText().trim();
        String fullName = nameField.getText().trim();
        String contactNumber = contactField.getText().trim();
        String idNumber = idField.getText().trim();
        char[] password = passwordField.getPassword();
        char[] confirmation = confirmField.getPassword();
        try {
            if (username.isEmpty()) {
                Ui.error(this, "Choose a username.");
                return;
            }
            if (fullName.isEmpty()) {
                Ui.error(this, "Enter your full name.");
                return;
            }
            if (password.length < Passwords.MIN_LENGTH) {
                Ui.error(this, "Password must be at least " + Passwords.MIN_LENGTH
                        + " characters.");
                return;
            }
            if (!Arrays.equals(password, confirmation)) {
                Ui.error(this, "The passwords do not match.");
                return;
            }
            UserDao.register(username, fullName, contactNumber, idNumber,
                    (Role) roleBox.getSelectedItem(), new String(password));
            saved = true;
            createdUsername = username;
            dispose();
        } catch (SQLException e) {
            Ui.error(this, "Could not create the account:\n" + e.getMessage());
        } finally {
            Arrays.fill(password, '\0');
            Arrays.fill(confirmation, '\0');
        }
    }
}
