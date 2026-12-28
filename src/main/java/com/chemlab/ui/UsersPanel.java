package com.chemlab.ui;

import com.chemlab.dao.UserDao;
import com.chemlab.model.Role;
import com.chemlab.model.User;
import com.chemlab.security.Passwords;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Window;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Administrator account management: create, deactivate/reactivate and reset passwords. */
public final class UsersPanel extends JPanel implements Refreshable {

    private static final String[] COLUMNS = {"ID", "USERNAME", "FULL NAME", "ID NUMBER", "CONTACT", "ROLE", "STATUS"};

    private final User user;
    private final DefaultTableModel model = Ui.readOnlyModel(COLUMNS);
    private final JTable table = Ui.table(model);
    private final JPanel body = new JPanel(new CardLayout());
    private final Map<Integer, User> loaded = new HashMap<>();
    private final Ui.Pill count = Ui.pill("0 accounts", Ui.MUTED, Ui.SLATE_TINT);
    private final JButton toggle = Ui.secondary("Deactivate");
    private final JButton delete = Ui.secondary("Delete");

    public UsersPanel(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(16, 28, 24, 28));

        Surface card = new Surface(new BorderLayout(), Ui.SURFACE, Ui.BORDER, 12);
        JPanel head = new JPanel(new BorderLayout(12, 0));
        head.setOpaque(false);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(12, 18, 12, 18)));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("User accounts");
        title.setFont(Ui.font(Font.BOLD, 14f));
        title.setForeground(Ui.TEXT);
        Ui.slack(title);
        JLabel hint = new JLabel("The last active SciLab Manager cannot be deactivated");
        hint.setFont(Ui.font(Font.PLAIN, 11.5f));
        hint.setForeground(Ui.MUTED);
        Ui.slack(hint);
        titles.add(title);
        titles.add(Box.createVerticalStrut(2));
        titles.add(hint);
        head.add(titles, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(count);
        boolean admin = user.role() == Role.ADMIN;
        JButton reset = Ui.secondary("Reset password");
        reset.addActionListener(event -> resetPassword());
        reset.setEnabled(admin);
        delete.addActionListener(event -> deleteAccount());
        delete.setEnabled(false);
        toggle.setEnabled(false);
        toggle.addActionListener(event -> toggleActive());
        JButton add = Ui.primary("Add account", Icons.of(Icons.Glyph.PLUS, Color.WHITE, 15));
        add.addActionListener(event -> openEditor());
        actions.add(toggle);
        actions.add(reset);
        actions.add(delete);
        actions.add(add);
        head.add(actions, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().removeColumn(table.getColumnModel().getColumn(0));
        table.getColumnModel().getColumn(3).setCellRenderer(new BadgeRenderer());
        int[] widths = {120, 180, 130, 130, 110, 90};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        HoverPreview.install(table, viewRow -> {
            int modelRow = table.convertRowIndexToModel(viewRow);
            Object idValue = table.getModel().getValueAt(modelRow, 0);
            if (!(idValue instanceof Integer id)) {
                return null;
            }
            User account = loaded.get(id);
            if (account == null) {
                return null;
            }
            return "Full name: " + account.fullName()
                    + "\nAccount ID: " + account.id()
                    + "\nRole: " + account.role().label()
                    + "\nUsername: " + account.username()
                    + "\nAccount status: " + (account.active() ? "Active" : "Deactivated");
        });

        table.getSelectionModel().addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) {
                return;
            }
            Integer id = Ui.selectedId(table);
            User account = id == null ? null : loaded.get(id);
            toggle.setEnabled(account != null && admin);
            toggle.setText(account != null && account.active() ? "Deactivate" : "Activate");
            delete.setEnabled(account != null && admin && (account.id() != user.id()));
        });

        body.setOpaque(false);
        body.add(Ui.scroll(table), "table");
        body.add(Ui.emptyState("No accounts", "Add the first account."), "empty");
        card.add(body, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);
        refresh();
    }

    @Override
    public void refresh() {
        try {
            List<User> accounts = UserDao.listAll();
            loaded.clear();
            model.setRowCount(0);
            for (User account : accounts) {
                loaded.put(account.id(), account);
                model.addRow(new Object[]{account.id(), account.username(), account.fullName(),
                        account.idNumber() == null ? "" : account.idNumber(),
                        account.contactNumber() == null ? "" : account.contactNumber(),
                        account.role().label(), account.active() ? "Active" : "Deactivated"});
            }
            count.setText(accounts.size()
                    + (accounts.size() == 1 ? " account" : " accounts"));
            ((CardLayout) body.getLayout()).show(body, accounts.isEmpty() ? "empty" : "table");
            toggle.setEnabled(false);
            toggle.setText("Deactivate");
            delete.setEnabled(false);
        } catch (SQLException e) {
            Ui.error(this, "Could not load the accounts:\n" + e.getMessage());
        }
    }

    private User selectedAccount() {
        Integer id = Ui.selectedIdOrWarn(this, table);
        return id == null ? null : loaded.get(id);
    }

    private void openEditor() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        UserDialog dialog = new UserDialog(owner, user);
        dialog.setVisible(true);
        if (dialog.isSaved()) {
            refresh();
        }
    }

    private void toggleActive() {
        User account = selectedAccount();
        if (account == null) {
            return;
        }
        boolean activate = !account.active();
        if (!Ui.confirm(this, (activate ? "Reactivate \"" : "Deactivate \"")
                + account.fullName() + "\"?")) {
            return;
        }
        try {
            UserDao.setActive(account.id(), activate, user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not update the account:\n" + e.getMessage());
        }
    }

    private void deleteAccount() {
        User account = selectedAccount();
        if (account == null) {
            return;
        }
        if (account.id() == user.id()) {
            Ui.error(this, "You cannot delete your own account.");
            return;
        }
        if (!Ui.confirm(this, "Permanently delete \"" + account.fullName()
                + "\"? This cannot be undone.")) {
            return;
        }
        try {
            UserDao.delete(account.id(), user.id());
            refresh();
        } catch (SQLException e) {
            Ui.error(this, "Could not delete the account:\n" + e.getMessage());
        }
    }

    private void resetPassword() {
        User account = selectedAccount();
        if (account == null) {
            return;
        }
        JPasswordField field = new JPasswordField();
        field.setFont(Ui.font(Font.PLAIN, 13f));
        field.setPreferredSize(new Dimension(320, 36));
        JPanel prompt = new JPanel(new BorderLayout(0, 6));
        prompt.setOpaque(false);
        JLabel caption = new JLabel("New password for " + account.fullName() + " (at least "
                + Passwords.MIN_LENGTH + " characters):");
        caption.setFont(Ui.font(Font.PLAIN, 12f));
        prompt.add(caption, BorderLayout.NORTH);
        prompt.add(field, BorderLayout.CENTER);
        int result = JOptionPane.showConfirmDialog(this, prompt, "Reset password",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return;
        }
        char[] value = field.getPassword();
        try {
            if (value.length == 0) {
                Ui.error(this, "Enter a new password.");
                return;
            }
            UserDao.resetPassword(account.id(), new String(value), user.id());
            Ui.info(this, "Password reset for " + account.fullName() + ".");
        } catch (SQLException e) {
            Ui.error(this, "Could not reset the password:\n" + e.getMessage());
        } finally {
            Arrays.fill(value, '\0');
            field.setText("");
        }
    }

    /** Create-account form. The role is chosen here; the DAO enforces admin rights. */
    private static final class UserDialog extends JDialog {

        private final User actor;
        private final JTextField usernameField = Ui.textField("e.g. student2");
        private final JTextField nameField = Ui.textField("Full name");
        private final JTextField contactField = Ui.textField("Contact number");
        private final JTextField idField = Ui.textField("ID number");
        private final JComboBox<Role> roleBox = new JComboBox<>(Role.values());
        private final JPasswordField passwordField = new JPasswordField();
        private boolean saved;

        private UserDialog(Window owner, User actor) {
            super(owner, "Add account", ModalityType.APPLICATION_MODAL);
            this.actor = actor;
            if (actor.role() != Role.ADMIN) {
                roleBox.removeAllItems();
                roleBox.addItem(Role.STUDENT);
                roleBox.addItem(Role.INSTRUCTOR);
            }
            setResizable(false);

            JPanel content = new JPanel(new BorderLayout(0, 18));
            content.setBackground(Ui.SURFACE);
            content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
            content.add(Ui.dialogHeading("Add account",
                    "The new user signs in with this password."), BorderLayout.NORTH);

            passwordField.setFont(Ui.font(Font.PLAIN, 13f));
            passwordField.setPreferredSize(new Dimension(320, 38));
            passwordField.putClientProperty("JComponent.roundRect", true);
            passwordField.putClientProperty("JTextField.placeholderText",
                    "At least " + Passwords.MIN_LENGTH + " characters");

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
            row = Ui.formField(form, constraints, row, "Role", roleBox);
            Ui.formField(form, constraints, row, "Password", passwordField);
            content.add(form, BorderLayout.CENTER);

            JPanel actions = Ui.buttonRow();
            JButton cancel = Ui.secondary("Cancel");
            cancel.addActionListener(event -> dispose());
            JButton save = Ui.primary("Add account");
            save.addActionListener(event -> save());
            actions.add(cancel);
            actions.add(save);
            content.add(actions, BorderLayout.SOUTH);

            setContentPane(content);
            getRootPane().setDefaultButton(save);
            pack();
            setLocationRelativeTo(owner);
        }

        private boolean isSaved() {
            return saved;
        }

        private void save() {
            String username = usernameField.getText().trim();
            String fullName = nameField.getText().trim();
            String contactNumber = contactField.getText().trim();
            String idNumber = idField.getText().trim();
            if (username.isEmpty()) {
                Ui.error(this, "Enter a username.");
                return;
            }
            if (fullName.isEmpty()) {
                Ui.error(this, "Enter the full name.");
                return;
            }
            char[] password = passwordField.getPassword();
            try {
                UserDao.create(username, fullName, contactNumber, idNumber,
                        (Role) roleBox.getSelectedItem(), new String(password), actor.id());
                saved = true;
                dispose();
            } catch (SQLException e) {
                Ui.error(this, "Could not create the account:\n" + e.getMessage());
            } finally {
                Arrays.fill(password, '\0');
            }
        }
    }
}
