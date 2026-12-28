package com.chemlab.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.chemlab.dao.BorrowDao;
import com.chemlab.dao.NotificationDao;
import com.chemlab.dao.TutorialDao;
import com.chemlab.model.BorrowStatus;
import com.chemlab.model.User;
import com.chemlab.ui.theme.ThemeManager;

/** Signed-in shell: sidebar navigation, page header and the module screens. */
public final class MainFrame extends JFrame {

    private record Module(String key, String title, String subtitle, Icons.Glyph glyph,
                          JComponent panel) {
    }

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel(cardLayout);
    private final JLabel pageTitle = new JLabel();
    private final JLabel pageSubtitle = new JLabel();
    private final User user;
    private final List<NavButton> navigation = new ArrayList<>();
    private final List<Module> modules;

    public MainFrame(User user) {
        super("ChemLab - " + user.fullName());
        this.user = user;
        AppIcon.apply(this);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1120, 720));
        setSize(1280, 820);
        getContentPane().setBackground(Ui.CANVAS);

        modules = new ArrayList<>();
        modules.add(new Module("dashboard", "Overview", "Laboratory status at a glance",
                Icons.Glyph.DASHBOARD, new DashboardPanel(user)));
        if (!user.isStaff()) {
            modules.add(new Module("borrow", "Borrow items",
                    "Build a request and follow its status", Icons.Glyph.CART,
                    new BorrowPanel(user)));
        }
        modules.add(new Module("apparatus", "Apparatus inventory",
                "Glassware and equipment records", Icons.Glyph.FLASK,
                new ApparatusPanel(user)));
        modules.add(new Module("reagents", "Reagent inventory",
                "Chemical stock, expiry and condition", Icons.Glyph.BOTTLE,
                new ReagentPanel(user)));
        if (user.isStaff()) {
            modules.add(new Module("desk", "Borrowing desk",
                    "Review, release and inspect returns", Icons.Glyph.CHECK,
                    new BorrowingDeskPanel(user)));
            modules.add(new Module("overdue", "Overdue",
                    "Borrowings past the return date", Icons.Glyph.ALERT,
                    new OverduePanel(user)));
        }
        modules.add(new Module("clearance", "Clearance",
                "Outstanding laboratory obligations", Icons.Glyph.SHIELD,
                new ClearancePanel(user)));
        modules.add(new Module("fines", "Fines & settlement",
                "Fines, assessments, balances and receipts", Icons.Glyph.CHART,
                new FinesPanel(user)));
        modules.add(new Module("notifications", "Notifications",
                "Request, return and stock alerts", Icons.Glyph.BELL,
                new NotificationsPanel(user)));
        modules.add(new Module("settings", "Settings",
                "Appearance and preferences", Icons.Glyph.SETTINGS,
                new SettingsPanel(user)));
        if (user.isStaff()) {
            modules.add(new Module("reports", "Reports",
                    "Inventory, borrowing and accountability", Icons.Glyph.CHART,
                    new ReportsPanel()));
        }
        if (user.isStaff()) {
            modules.add(new Module("users", "User accounts",
                    "Create, deactivate and reset accounts", Icons.Glyph.USERS,
                    new UsersPanel(user)));
        }

        cards.setBackground(Ui.CANVAS);
        for (Module module : modules) {
            cards.add(module.panel(), module.key());
        }

        add(buildSidebar(user), BorderLayout.WEST);
        add(buildMain(), BorderLayout.CENTER);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (Ui.confirm(MainFrame.this, "Close the application?")) {
                    System.exit(0);
                }
            }
        });

        setLocationRelativeTo(null);
        selectModule(0);
        javax.swing.Timer indicatorTimer = new javax.swing.Timer(5000, event -> updateIndicators());
        indicatorTimer.setInitialDelay(1000);
        indicatorTimer.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                indicatorTimer.stop();
            }
        });
        updateIndicators();
        if (!user.isStaff()) {
            SwingUtilities.invokeLater(this::maybeShowBorrowerTutorial);
        }
    }

    private JPanel buildSidebar(User user) {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(Ui.SIDEBAR);
        // Both cards and sidebar are white in light mode but differ in dark mode, so
        // name the token instead of relying on the colour value alone.
        sidebar.putClientProperty(ThemeManager.TOKEN_PROPERTY, "SIDEBAR");
        sidebar.setPreferredSize(new Dimension(256, 0));
        sidebar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Ui.BORDER));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createEmptyBorder(22, 20, 22, 16));
        brand.add(Ui.tile(Icons.of(Icons.Glyph.FLASK, Color.WHITE, 20), Ui.BRAND, 38));

        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new BoxLayout(names, BoxLayout.Y_AXIS));
        JLabel name = new JLabel("ChemLab");
        name.setFont(Ui.font(Font.BOLD, 15f));
        name.setForeground(Ui.TEXT);
        JLabel descriptor = new JLabel("Laboratory system");
        descriptor.setFont(Ui.font(Font.PLAIN, 11f));
        descriptor.setForeground(Ui.MUTED);
        names.add(name);
        names.add(Box.createVerticalStrut(2));
        names.add(descriptor);
        brand.add(names);
        sidebar.add(brand, BorderLayout.NORTH);

        JPanel nav = new JPanel();
        nav.setOpaque(false);
        nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
        nav.setBorder(BorderFactory.createEmptyBorder(4, 12, 0, 12));
        JLabel menuLabel = Ui.sectionLabel("Menu");
        menuLabel.setBorder(BorderFactory.createEmptyBorder(0, 10, 8, 0));
        menuLabel.setAlignmentX(LEFT_ALIGNMENT);
        nav.add(menuLabel);

        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            NavButton button = new NavButton(module.title(), module.glyph());
            int index = i;
            button.addActionListener(event -> selectModule(index));
            button.setAlignmentX(LEFT_ALIGNMENT);
            navigation.add(button);
            nav.add(button);
            nav.add(Box.createVerticalStrut(4));
        }

        JPanel navWrapper = new JPanel(new BorderLayout());
        navWrapper.setOpaque(false);
        navWrapper.add(nav, BorderLayout.NORTH);
        sidebar.add(navWrapper, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(14, 16, 16, 16)));
        footer.add(Ui.avatar(user.fullName(), 34), BorderLayout.WEST);

        JPanel identity = new JPanel();
        identity.setOpaque(false);
        identity.setLayout(new BoxLayout(identity, BoxLayout.Y_AXIS));
        JLabel person = Ui.slack(new JLabel(user.fullName()));
        person.setFont(Ui.font(Font.BOLD, 11.5f));
        person.setForeground(Ui.TEXT);
        person.setToolTipText(user.fullName());
        JLabel role = Ui.slack(new JLabel(user.role().label()));
        role.setFont(Ui.font(Font.PLAIN, 10.5f));
        role.setForeground(Ui.MUTED);
        identity.add(person);
        identity.add(Box.createVerticalStrut(2));
        identity.add(role);
        footer.add(identity, BorderLayout.CENTER);

        JButton logOut = Ui.iconButton(Icons.of(Icons.Glyph.LOGOUT, Ui.MUTED, 16), "Log out");
        logOut.setPreferredSize(new Dimension(34, 34));
        logOut.addActionListener(event -> {
            if (Ui.confirm(this, "Log out of the system?")) {
                new LoginFrame().setVisible(true);
                dispose();
            }
        });
        footer.add(logOut, BorderLayout.EAST);
        sidebar.add(footer, BorderLayout.SOUTH);
        return sidebar;
    }

    private JPanel buildMain() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Ui.SURFACE);
        header.setPreferredSize(new Dimension(0, 78));
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Ui.BORDER),
                BorderFactory.createEmptyBorder(0, 28, 0, 28)));

        JPanel titles = new JPanel(new BorderLayout(0, 3));
        titles.setOpaque(false);
        pageTitle.setFont(Ui.font(Font.BOLD, 19f));
        pageTitle.setForeground(Ui.TEXT);
        pageSubtitle.setFont(Ui.font(Font.PLAIN, 12f));
        pageSubtitle.setForeground(Ui.MUTED);
        titles.add(pageTitle, BorderLayout.NORTH);
        titles.add(pageSubtitle, BorderLayout.CENTER);
        header.add(titles, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        actions.add(new ThemeToggle());
        JLabel today = new JLabel(LocalDate.now()
                .format(DateTimeFormatter.ofPattern("EEE, MMM d yyyy", Locale.ENGLISH)));
        today.setFont(Ui.font(Font.PLAIN, 12f));
        today.setForeground(Ui.MUTED);
        actions.add(today);
        JButton refresh = Ui.iconButton(Icons.of(Icons.Glyph.REFRESH, Ui.MUTED, 16), "Refresh");
        refresh.addActionListener(event -> refreshCurrentModule());
        actions.add(refresh);
        if (!user.isStaff()) {
            JButton tutorial = Ui.secondary("Tutorial");
            tutorial.addActionListener(event -> TutorialDialog.show(this, user,
                    TutorialDao.BORROWER_TUTORIAL, TutorialDialog.borrowerSteps()));
            actions.add(tutorial);
        }
        header.add(actions, BorderLayout.EAST);

        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(Ui.CANVAS);
        main.add(header, BorderLayout.NORTH);
        main.add(cards, BorderLayout.CENTER);
        return main;
    }

    /** Refreshes every registered module that implements {@link Refreshable}, or just the
     *  one named by {@code key} when it is non-null. Used to keep the inventory table
     *  in sync after a release or return performed from the borrowing desk. */
    public void refreshModule(String key) {
        for (Module module : modules) {
            if ((key == null || key.equals(module.key()))
                    && module.panel() instanceof Refreshable refreshable) {
                refreshable.refresh();
            }
        }
    }

    private void refreshCurrentModule() {
        Module module = modules.get(Math.max(0, navigation.indexOf(activeButton())));
        if (module.panel() instanceof Refreshable refreshable) {
            refreshable.refresh();
        }
    }

    private NavButton activeButton() {
        for (NavButton button : navigation) {
            if (button.isActive()) {
                return button;
            }
        }
        return navigation.get(0);
    }

    private void selectModule(int index) {
        for (int i = 0; i < navigation.size(); i++) {
            navigation.get(i).setActive(i == index);
        }
        Module module = modules.get(index);
        cardLayout.show(cards, module.key());
        pageTitle.setText(module.title());
        pageSubtitle.setText(module.subtitle());
        if (module.panel() instanceof Refreshable refreshable) {
            refreshable.refresh();
        }
    }

    private void maybeShowBorrowerTutorial() {
        try {
            if (TutorialDao.isCompleted(user.id(), TutorialDao.BORROWER_TUTORIAL)) {
                return;
            }
        } catch (SQLException ignored) {
            return;
        }
        TutorialDialog.show(this, user, TutorialDao.BORROWER_TUTORIAL,
                TutorialDialog.borrowerSteps());
    }

    private void updateIndicators() {
        if (user.isStaff()) {
            try {
                NotificationDao.syncInventoryAlerts(user.id());
                NotificationDao.syncOverdueAlerts();
            } catch (SQLException ignored) {
            }
        }
        for (int i = 0; i < modules.size(); i++) {
            Module module = modules.get(i);
            NavButton button = navigation.get(i);
            int badge = 0;
            try {
                if ("notifications".equals(module.key())) {
                    badge = NotificationDao.unreadCount(user.id());
                } else if ("desk".equals(module.key()) && user.isStaff()) {
                    badge = BorrowDao.pending().size() + BorrowDao.approved().size();
                } else if ("borrow".equals(module.key()) && !user.isStaff()) {
                    badge = (int) BorrowDao.listForBorrower(user.id()).stream()
                            .filter(t -> t.status() == BorrowStatus.PENDING
                                    || t.status() == BorrowStatus.APPROVED)
                            .count();
                } else if ("overdue".equals(module.key()) && user.isStaff()) {
                    badge = BorrowDao.overdue(null).size();
                }
            } catch (SQLException ignored) {
            }
            button.setBadge(badge);
        }
    }

    /** Sidebar item with a soft active pill instead of the default selection look. */
    private static final class NavButton extends JButton {

        private final Icons.Glyph glyph;
        private javax.swing.Icon idleIcon;
        private javax.swing.Icon activeIcon;
        private boolean active;
        private int badgeCount;

        private NavButton(String text, Icons.Glyph glyph) {
            super(text);
            this.glyph = glyph;
            this.idleIcon = Icons.of(glyph, Ui.MUTED, 18);
            this.activeIcon = Icons.of(glyph, Ui.BRAND, 18);
            setIcon(idleIcon);
            setHorizontalAlignment(LEFT);
            setIconTextGap(12);
            setFont(Ui.font(Font.PLAIN, 13f));
            setForeground(Ui.MUTED);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 12));
            setPreferredSize(new Dimension(220, 42));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        }

        private boolean isActive() {
            return active;
        }

        private void setActive(boolean active) {
            this.active = active;
            setFont(Ui.font(active ? Font.BOLD : Font.PLAIN, 13f));
            setForeground(active ? Ui.BRAND : Ui.MUTED);
            setIcon(active ? activeIcon : idleIcon);
            repaint();
        }

        private void setBadge(int count) {
            if (badgeCount != count) {
                badgeCount = count;
                repaint();
            }
        }

        private void refreshTheme() {
            idleIcon = Icons.of(glyph, Ui.MUTED, 18);
            activeIcon = Icons.of(glyph, Ui.BRAND, 18);
            setIcon(active ? activeIcon : idleIcon);
            setForeground(active ? Ui.BRAND : Ui.MUTED);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (active) {
                g.setColor(Ui.BRAND_TINT);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                g.setColor(Ui.BRAND);
                g.fillRoundRect(0, 10, 3, getHeight() - 20, 3, 3);
            } else if (getModel().isRollover()) {
                g.setColor(Ui.SLATE_TINT);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
            }
            g.dispose();
            super.paintComponent(graphics);
            if (badgeCount > 0) {
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                String text = badgeCount > 99 ? "99+" : String.valueOf(badgeCount);
                Font font = Ui.font(Font.BOLD, 10f);
                g2.setFont(font);
                java.awt.FontMetrics fm = g2.getFontMetrics();
                int w = Math.max(16, fm.stringWidth(text) + 8);
                int h = 16;
                int x = getWidth() - w - 10;
                int y = (getHeight() - h) / 2;
                g2.setColor(Ui.DANGER);
                g2.fillRoundRect(x, y, w, h, h, h);
                // Light red needs dark ink in dark mode, white ink in light mode.
                g2.setColor(ThemeManager.isDark() ? Ui.CANVAS : Color.WHITE);
                g2.drawString(text, x + (w - fm.stringWidth(text)) / 2,
                        y + (h + fm.getAscent() - fm.getDescent()) / 2);
                g2.dispose();
            }
        }
    }
}
