package com.chemlab.ui;

import com.chemlab.dao.TutorialDao;
import com.chemlab.model.User;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;
import java.util.List;

/** First-time borrower tutorial with Next, Back, Skip, Finish and window close. */
public final class TutorialDialog extends JDialog {

    public record Step(String title, String text) {
    }

    private static volatile TutorialDialog active;

    private final User user;
    private final String featureKey;
    private final List<Step> steps;
    private int index;

    private final JLabel stepLabel = new JLabel();
    private final JLabel titleLabel = new JLabel();
    private final JLabel bodyLabel = new JLabel();
    private final JButton backButton = Ui.secondary("Back");
    private final JButton nextButton = Ui.primary("Next");
    private final JButton skipButton = Ui.secondary("Skip tutorial");
    private final JButton finishButton = Ui.primary("Finish");

    private TutorialDialog(Window owner, User user, String featureKey, List<Step> steps) {
        super(owner, "Borrower tutorial", ModalityType.APPLICATION_MODAL);
        this.user = user;
        this.featureKey = featureKey;
        this.steps = List.copyOf(steps);
        this.index = 0;

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(Ui.SURFACE);
        content.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.setOpaque(false);
        JLabel heading = new JLabel("Borrower tutorial");
        heading.setFont(Ui.font(Font.BOLD, 20f));
        heading.setForeground(Ui.TEXT);
        stepLabel.setFont(Ui.font(Font.PLAIN, 12f));
        stepLabel.setForeground(Ui.MUTED);
        top.add(heading, BorderLayout.NORTH);
        top.add(stepLabel, BorderLayout.SOUTH);
        content.add(top, BorderLayout.NORTH);

        JPanel card = Ui.card(new BorderLayout(0, 10));
        titleLabel.setFont(Ui.font(Font.BOLD, 15f));
        titleLabel.setForeground(Ui.TEXT);
        bodyLabel.setFont(Ui.font(Font.PLAIN, 13f));
        bodyLabel.setForeground(Ui.TEXT);
        bodyLabel.setVerticalAlignment(SwingConstants.TOP);
        card.add(titleLabel, BorderLayout.NORTH);
        card.add(bodyLabel, BorderLayout.CENTER);
        content.add(card, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(skipButton);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(backButton);
        right.add(nextButton);
        right.add(finishButton);
        buttons.add(left, BorderLayout.WEST);
        buttons.add(right, BorderLayout.EAST);
        content.add(buttons, BorderLayout.SOUTH);

        setContentPane(content);

        backButton.addActionListener(event -> {
            if (index > 0) {
                index--;
                render();
            }
        });
        nextButton.addActionListener(event -> {
            if (index < steps.size() - 1) {
                index++;
                render();
            }
        });
        skipButton.addActionListener(event -> dispose());
        finishButton.addActionListener(event -> {
            try {
                TutorialDao.markCompleted(user.id(), featureKey);
            } catch (SQLException e) {
                Ui.error(this, "Could not save tutorial completion:\n" + e.getMessage());
            } finally {
                dispose();
            }
        });

        render();
        pack();
        setSize(new Dimension(560, 420));
        setLocationRelativeTo(owner);
    }

    private void render() {
        Step step = steps.get(index);
        stepLabel.setText("Step " + (index + 1) + " of " + steps.size());
        titleLabel.setText(step.title());
        bodyLabel.setText(toHtml(step.text()));

        backButton.setEnabled(index > 0);
        nextButton.setEnabled(index < steps.size() - 1);
        finishButton.setVisible(index == steps.size() - 1);
        finishButton.setEnabled(index == steps.size() - 1);
    }

    private static String toHtml(String text) {
        String escaped = text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        String withBreaks = escaped.replace("\n", "<br>");
        String color = toHex(Ui.TEXT);
        return "<html><div style='width:490px;color:" + color + "'>" + withBreaks + "</div></html>";
    }

    private static String toHex(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    public static synchronized TutorialDialog show(Window owner, User user, String featureKey,
                                                  List<Step> steps) {
        if (active != null && active.isDisplayable()) {
            active.toFront();
            active.requestFocus();
            return active;
        }
        TutorialDialog dialog = new TutorialDialog(owner, user, featureKey, steps);
        active = dialog;
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                synchronized (TutorialDialog.class) {
                    if (active == dialog) {
                        active = null;
                    }
                }
            }
        });
        dialog.setVisible(true);
        return dialog;
    }

    public static List<Step> borrowerSteps() {
        return List.of(
                new Step("Welcome",
                        "Welcome to ChemLab, the Chemistry Laboratory borrowing system.\n"
                                + "You can use it to browse apparatus and reagents, request items, follow your requests, "
                                + "check notifications, and view fines."),
                new Step("Dashboard",
                        "Your dashboard shows laboratory status and quick information.\n"
                                + "Use the menu on the left to open each part of the system."),
                new Step("Browse apparatus and reagents",
                        "Open Apparatus inventory or Reagent inventory from the menu.\n"
                                + "Use the search box to find items. Hover over or double-click a row to view item details, "
                                + "including availability and condition."),
                new Step("Select items",
                        "In the New request tab, select an item, enter the quantity in the Qty box, "
                                + "then click Add to cart.\nApparatus quantities must be whole units."),
                new Step("Borrowing request",
                        "Review your cart, choose an expected return date (today or a later date), "
                                + "add optional remarks, then click Submit request.\n"
                                + "You will receive a transaction number for tracking."),
                new Step("My borrowings",
                        "Open the My requests tab to monitor pending, approved, borrowed, and returned requests.\n"
                                + "Select a request to see its item lines. Pending requests can be cancelled."),
                new Step("Notifications",
                        "Open Notifications to read request decisions, release, return, overdue, and inventory alerts.\n"
                                + "The bell icon shows unread updates."),
                new Step("Fines and payments",
                        "Open Fines & settlement to view outstanding fines, balances, and payment history.\n"
                                + "Contact the laboratory front desk to settle a fine."),
                new Step("Return process",
                        "The laboratory processes item returns. Monitor your requests for return status.\n"
                                + "Return items on time to avoid overdue fines."),
                new Step("Completion",
                        "You now know the basic borrowing workflow.\n"
                                + "Click Finish to complete this tutorial. You can reopen it later using the Tutorial button.")
        );
    }
}
