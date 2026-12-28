package com.chemlab;

import com.chemlab.db.Database;
import com.chemlab.db.DbSettings;
import com.chemlab.notify.OverdueNotificationScheduler;
import com.chemlab.deploy.AppLog;
import com.chemlab.ui.DatabaseSetupDialog;
import com.chemlab.ui.LoginFrame;
import com.chemlab.ui.Ui;
import com.chemlab.ui.theme.ThemeManager;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Font;
import java.awt.Insets;
import java.sql.SQLException;

/** Starts the Chemistry Laboratory System desktop application. */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        AppLog.init();
        ThemeManager.applyStartupTheme();
        UIManager.put("defaultFont", Ui.font(Font.PLAIN, 13f));
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 10);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("Table.showHorizontalLines", false);
        UIManager.put("Table.showVerticalLines", false);
        UIManager.put("TableHeader.height", 38);

        SwingUtilities.invokeLater(Main::start);
    }

    private static void start() {
        AppLog.info("ChemLab starting. Settings file: " + Database.configFile());
        if (!ensureDatabase()) {
            return;
        }
        OverdueNotificationScheduler.start();
        new LoginFrame().setVisible(true);
    }

    /** Makes sure a working connection exists before the sign-in screen opens. */
    private static boolean ensureDatabase() {
        if (!Database.isConfigured()) {
            AppLog.info("No database settings found; showing the setup dialog.");
            return openSetup(null);
        }

        try {
            Database.testConnection();
        } catch (SQLException | IllegalStateException error) {
            AppLog.error("Database connection failed", error);
            return openSetup(Database.explain(error));
        }

        try {
            DbSettings settings = Database.settings();
            if (!Database.schemaPresent(settings)) {
                AppLog.warn("Connected to " + settings.database()
                        + " but the ChemLab tables are missing.");
                JOptionPane.showMessageDialog(null,
                        "ChemLab reached MySQL, but the laboratory tables are missing from the \""
                                + settings.database() + "\" database.\n\n"
                                + "Import schema.sql and every script in db/migrations "
                                + "(001 to 005) once, with MySQL Workbench, the mysql command-line "
                                + "client or database/setup-database.bat. ChemLab never creates, "
                                + "resets or deletes your database.\n\n"
                                + "ChemLab will close now. Start it again once the schema is in place.",
                        "Database schema missing", JOptionPane.WARNING_MESSAGE);
                return false;
            }
        } catch (SQLException error) {
            AppLog.error("Could not read the database schema", error);
            Ui.error(null, "ChemLab connected to MySQL but could not read the laboratory tables:\n\n"
                    + Database.explain(error));
            return false;
        }
        return true;
    }

    private static boolean openSetup(String problem) {
        DatabaseSetupDialog dialog = new DatabaseSetupDialog(null, problem);
        dialog.setVisible(true);
        if (!dialog.isReady()) {
            AppLog.info("Database setup was not completed; exiting.");
            return false;
        }
        return true;
    }
}
