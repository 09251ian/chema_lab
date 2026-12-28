package com.chemlab.db;

import com.chemlab.deploy.AppLog;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Creates (or upgrades) the laboratory database from inside the application.
 *
 * <p>The same scripts that ship in {@code database/} are executed, so the in-app path and the
 * documented manual path cannot drift apart. They only add what is missing: tables use
 * {@code IF NOT EXISTS}, demo rows use {@code INSERT IGNORE} and the migrations check
 * {@code information_schema} before every change. No table is dropped and no row is
 * deleted.</p>
 *
 * <p>An account that may create databases, tables and users is required for this, which is
 * why the caller supplies MySQL administrator credentials rather than the application
 * account.</p>
 */
public final class DatabaseProvisioner {

    /** The account the running application connects with. */
    public static final String ACCOUNT = "chemlab_app";

    /** Scripts define the schema as {@code chemlab}; the prepared database has that name. */
    public static final String DATABASE = DbSettings.DEFAULT_DATABASE;

    /** The scripts refuse to create the account with a shorter password. */
    public static final int MIN_PASSWORD_LENGTH = 12;

    private static final String CREATE_DATABASE =
            "CREATE DATABASE IF NOT EXISTS `" + DATABASE + "` "
                    + "CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci";

    private static final List<String> SCRIPTS = List.of(
            "db/schema.sql",
            "db/migrations/001_hardening.sql",
            "db/migrations/002_workflow.sql",
            "db/migrations/003_soft_delete.sql",
            "db/migrations/004_user_contact_and_id.sql",
            "db/migrations/005_fines.sql",
            "db/migrations/006_payment_deadline_and_extensions.sql",
            "db/migrations/007_archive_fines_and_damage.sql",
            "db/migrations/008_tutorial_completions.sql");

    private static final String ACCOUNT_SCRIPT = "db/create_app_user.sql";

    /** What a run did, so the caller can report more than "done". */
    public record Summary(int statements, int scripts) {
    }

    private DatabaseProvisioner() {
    }

    /**
     * Creates the database, the tables, the migrations and the application account.
     *
     * @param host            MySQL server, usually {@code localhost}
     * @param port            server port, usually 3306
     * @param adminUser       an account allowed to create databases and users
     * @param adminPassword   that account's password
     * @param accountPassword the password to set for {@link #ACCOUNT}
     * @throws IllegalArgumentException when the supplied values cannot be used
     * @throws SQLException when MySQL refuses a statement or the new account fails to connect
     */
    public static Summary prepare(String host, int port, String adminUser, String adminPassword,
                                  String accountPassword) throws SQLException {
        DbSettings admin = new DbSettings(host, port, DATABASE, adminUser, adminPassword)
                .validated();
        String accountSecret = validateAccountPassword(accountPassword);

        DriverManager.setLoginTimeout(8);
        try (Connection server = DriverManager.getConnection(
                admin.jdbcUrl(""), admin.user(), admin.password())) {
            try (Statement statement = server.createStatement()) {
                statement.execute(CREATE_DATABASE);
            }
        } catch (SQLException e) {
            throw new SQLException(Database.explain(e, admin), e.getSQLState(), e.getErrorCode());
        }

        int statements = 0;
        try (Connection connection = DriverManager.getConnection(
                admin.jdbcUrl(DATABASE), admin.user(), admin.password())) {
            for (String script : SCRIPTS) {
                statements += run(connection, script);
            }
            // The account script builds CREATE USER from this variable, so the password
            // travels as a bound parameter instead of being spliced into SQL here.
            try (PreparedStatement setPassword =
                         connection.prepareStatement("SET @app_password = ?")) {
                setPassword.setString(1, accountSecret);
                setPassword.execute();
            }
            statements += run(connection, ACCOUNT_SCRIPT);
        }

        DbSettings app = new DbSettings(host, port, DATABASE, ACCOUNT, accountSecret).validated();
        try {
            Database.testConnection(app);
            if (!Database.schemaPresent(app)) {
                throw new SQLException("The tables could not be verified after the import.");
            }
        } catch (SQLException e) {
            throw new SQLException("The scripts ran, but the new account could not open the "
                    + DATABASE + " database:\n" + Database.explain(e, app),
                    e.getSQLState(), e.getErrorCode());
        }

        AppLog.info("Prepared database " + DATABASE + " on " + host + ":" + port + " with "
                + statements + " statements; account " + ACCOUNT + " verified.");
        return new Summary(statements, SCRIPTS.size() + 1);
    }

    private static String validateAccountPassword(String password) {
        String clean = password == null ? "" : password;
        if (clean.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Use at least " + MIN_PASSWORD_LENGTH
                    + " characters for the " + ACCOUNT + " password.");
        }
        // The account script builds CREATE USER from the value, so a quote would end the
        // literal and a backslash would be read as an escape by MySQL.
        if (clean.contains("'") || clean.contains("\\")) {
            throw new IllegalArgumentException("The application account password must not "
                    + "contain a single quote (') or a backslash (\\) for now.");
        }
        return clean;
    }

    /** Runs one bundled script and returns how many statements it executed. */
    private static int run(Connection connection, String resource) throws SQLException {
        String script = read(resource);
        int executed = 0;
        for (String statement : SqlScript.statements(script)) {
            if (SqlScript.selectsDatabase(statement)) {
                continue;
            }
            try (Statement jdbc = connection.createStatement()) {
                jdbc.execute(statement);
                executed++;
            } catch (SQLException e) {
                throw new SQLException("Could not run " + resource + " at:\n"
                        + shorten(statement) + "\n\n" + e.getMessage(),
                        e.getSQLState(), e.getErrorCode());
            }
        }
        return executed;
    }

    private static String read(String resource) throws SQLException {
        try (InputStream in = DatabaseProvisioner.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (in == null) {
                throw new SQLException("The database script " + resource
                        + " is missing from this build.");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SQLException("Could not read " + resource + ": " + e.getMessage(), e);
        }
    }

    private static String shorten(String statement) {
        String flat = statement.replaceAll("\\s+", " ").trim();
        return flat.length() <= 140 ? flat : flat.substring(0, 137) + "...";
    }
}
