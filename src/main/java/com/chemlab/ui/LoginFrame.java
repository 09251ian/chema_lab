package com.chemlab.ui;

import com.chemlab.dao.UserDao;
import com.chemlab.ui.theme.ThemeManager;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;

/** Module 1: login. */
public final class LoginFrame extends JFrame {

    private final JTextField usernameField = Ui.textField("Enter your username");
    private final JPasswordField passwordField = new JPasswordField();
    private final JLabel statusLabel = new JLabel(" ");
    private final JButton loginButton = Ui.primary("Sign in");

    public LoginFrame() {
        super("ChemLab - Sign in");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        AppIcon.apply(this);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Ui.SURFACE);

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setOpaque(false);
        topBar.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 12));
        topBar.add(new ThemeToggle(), BorderLayout.EAST);

        // The switcher sits above the form, so the branding panel runs the full height.
        JPanel formSide = new JPanel(new BorderLayout());
        formSide.setBackground(Ui.SURFACE);
        formSide.add(topBar, BorderLayout.NORTH);
        formSide.add(buildForm(), BorderLayout.CENTER);

        root.add(new BrandPanel(), BorderLayout.WEST);
        root.add(formSide, BorderLayout.CENTER);
        setContentPane(root);

        setSize(new Dimension(980, 620));
        setResizable(false);
        setLocationRelativeTo(null);
        getRootPane().setDefaultButton(loginButton);
        loginButton.addActionListener(this::attemptLogin);
    }

    private JPanel buildForm() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setBackground(Ui.SURFACE);

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setPreferredSize(new Dimension(360, 512));

        JLabel heading = new JLabel("Welcome back");
        heading.setFont(Ui.font(Font.BOLD, 24f));
        heading.setForeground(Ui.TEXT);
        heading.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.slack(heading);

        JLabel subtitle = new JLabel("Sign in to manage the laboratory.");
        subtitle.setFont(Ui.font(Font.PLAIN, 13f));
        subtitle.setForeground(Ui.MUTED);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.slack(subtitle);

        usernameField.setPreferredSize(new Dimension(360, 40));
        passwordField.setPreferredSize(new Dimension(360, 40));
        passwordField.setFont(Ui.font(Font.PLAIN, 13f));
        passwordField.putClientProperty("JTextField.placeholderText", "Enter your password");
        passwordField.putClientProperty("JComponent.roundRect", true);

        statusLabel.setFont(Ui.font(Font.PLAIN, 12f));
        statusLabel.setForeground(Ui.DANGER);
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        statusLabel.setPreferredSize(new Dimension(360, 18));
        statusLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 18));

        loginButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginButton.setPreferredSize(new Dimension(360, 42));
        loginButton.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        form.add(heading);
        form.add(Box.createVerticalStrut(6));
        form.add(subtitle);
        form.add(Box.createVerticalStrut(26));
        form.add(fieldBlock("Username", usernameField));
        form.add(Box.createVerticalStrut(14));
        form.add(fieldBlock("Password", passwordField));
        form.add(Box.createVerticalStrut(8));
        form.add(statusLabel);
        form.add(Box.createVerticalStrut(12));
        form.add(loginButton);
        form.add(Box.createVerticalStrut(18));

        wrapper.add(form);
        return wrapper;
    }

    private JPanel fieldBlock(String label, JComponent field) {
        JPanel block = new JPanel(new BorderLayout(0, 6));
        block.setOpaque(false);
        JLabel caption = new JLabel(label);
        caption.setFont(Ui.font(Font.PLAIN, 12f));
        caption.setForeground(Ui.MUTED);
        block.add(caption, BorderLayout.NORTH);
        block.add(field, BorderLayout.CENTER);
        block.setAlignmentX(Component.LEFT_ALIGNMENT);
        block.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        return block;
    }

    private void attemptLogin(ActionEvent ignored) {
        statusLabel.setForeground(Ui.DANGER);
        String username = usernameField.getText().trim();
        char[] password = passwordField.getPassword();
        if (username.isEmpty() || password.length == 0) {
            statusLabel.setText("Enter your username and password.");
            return;
        }

        loginButton.setEnabled(false);
        statusLabel.setText(" ");
        try {
            Optional<User> account = UserDao.authenticate(username, new String(password));
            Arrays.fill(password, '\0');
            passwordField.setText("");

            if (account.isEmpty()) {
                statusLabel.setText("Invalid username or password, or the account is deactivated.");
                return;
            }
            User user = account.get();
            new MainFrame(user).setVisible(true);
            dispose();
        } catch (SQLException e) {
            if ("28000".equals(e.getSQLState())) {
                // Throttling message from UserDao, not a connection problem.
                statusLabel.setText(e.getMessage());
            } else {
                statusLabel.setText("Cannot reach the database.");
                Ui.error(this, "Could not connect to MySQL:\n" + e.getMessage()
                        + "\n\nCheck db.properties and that the MySQL service is running.");
            }
        } finally {
            loginButton.setEnabled(true);
        }
    }

    /** Left branding panel: glowing navy in dark mode, solid blue in light mode. */
    private static final class BrandPanel extends JPanel {

        private BrandPanel() {
            putClientProperty("chemlab.noThemeRemap", Boolean.TRUE);
            setPreferredSize(new Dimension(430, 0));
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(46, 44, 34, 40));

            JPanel logo = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
            logo.setOpaque(false);
            logo.setAlignmentX(Component.LEFT_ALIGNMENT);
            logo.add(Ui.tile(Icons.of(Icons.Glyph.FLASK, Ui.BRAND, 21), Color.WHITE, 40));
            JLabel name = new JLabel("ChemLab");
            name.setFont(Ui.font(Font.BOLD, 17f));
            name.setForeground(Color.WHITE);
            logo.add(name);
            add(logo);

            add(Box.createVerticalStrut(46));

            JLabel headline = new JLabel("<html>Chemistry laboratory,<br>organized.</html>");
            headline.setFont(Ui.font(Font.BOLD, 30f));
            headline.setForeground(Color.WHITE);
            headline.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(headline);

            add(Box.createVerticalStrut(14));

            JLabel blurb = new JLabel(
                    "<html>Apparatus and reagent borrowing, inventory and accountability in one place.</html>");
            blurb.setFont(Ui.font(Font.PLAIN, 13f));
            blurb.setForeground(new Color(0xDCE7FF));
            blurb.setAlignmentX(Component.LEFT_ALIGNMENT);
            blurb.setPreferredSize(new Dimension(340, 56));
            blurb.setMaximumSize(new Dimension(340, 56));
            add(blurb);

            add(Box.createVerticalStrut(30));
            add(feature("Track apparatus and reagents"));
            add(Box.createVerticalStrut(12));
            add(feature("Approve, release and return requests"));
            add(Box.createVerticalStrut(12));
            add(feature("Keep a full activity trail"));

            add(Box.createVerticalGlue());

            JLabel footer = new JLabel("Chemistry Department · Laboratory System");
            footer.setFont(Ui.font(Font.PLAIN, 11f));
            footer.setForeground(new Color(0xC3D4F7));
            footer.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(footer);
        }

        private JPanel feature(String text) {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(new JLabel(Icons.of(Icons.Glyph.CHECK, new Color(0xC7D8FB), 15)));
            JLabel label = new JLabel(text);
            label.setFont(Ui.font(Font.PLAIN, 13f));
            label.setForeground(new Color(0xE8EFFF));
            label.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
            row.add(label);
            return row;
        }

        /** Redrawn by {@code ThemeManager} whenever the theme changes. */
        public void refreshTheme() {
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int width = getWidth();
            int height = getHeight();
            if (ThemeManager.currentTheme() == ThemeManager.Theme.DARK) {
                // Night mode: deep navy with soft blue glows behind the copy.
                g.setPaint(new GradientPaint(0, 0, new Color(0x0B1220),
                        width, height, new Color(0x111C33)));
                g.fillRect(0, 0, width, height);
                g.setColor(new Color(59, 130, 246, 30));
                g.fillOval(-90, height / 2 - 130, 380, 380);
                g.setColor(new Color(59, 130, 246, 16));
                g.fillOval(width - 190, height - 200, 340, 340);
                g.setColor(new Color(255, 255, 255, 12));
                g.fillOval(width - 270, height - 90, 240, 240);
            } else {
                // Light mode: a confident, solid blue panel.
                g.setPaint(new GradientPaint(0, 0, new Color(0x2563EB),
                        width, height, new Color(0x1D4ED8)));
                g.fillRect(0, 0, width, height);
                g.setColor(new Color(255, 255, 255, 20));
                g.fillOval(-90, height / 2 - 130, 380, 380);
                g.setColor(new Color(255, 255, 255, 12));
                g.fillOval(width - 190, height - 200, 340, 340);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }
}
