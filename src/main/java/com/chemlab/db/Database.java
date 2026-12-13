package com.chemlab.db;

import com.chemlab.deploy.AppPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles the connection to the local MySQL server.
 *
 * <p>Connection settings live outside the application so an installed copy can be
 * reconfigured without touching the JAR, and so no password is ever packaged with the
 * program. Which file is used depends on how the program was started:</p>
 *
 * <ul>
 *   <li>A build tree (Maven, {@code target/classes}, {@code java -jar target/...}) reads
 *       and writes {@code db.properties} in the working directory; the file next to
 *       {@code pom.xml} is the one a developer edits.</li>
 *   <li>A packaged application folder reads and writes {@code config\db.properties} next to
 *       the launcher, falling back to {@code %APPDATA%\ChemLab\db.properties}.</li>
 *   <li>{@code -Dchemlab.config.dir=...} overrides both.</li>
 * </ul>
 */
public final class Database {

    private static final Pattern LEGACY_URL =
            Pattern.compile("^jdbc:mysql://([^/:?]+)(?::(\\d+))?/([^?]+).*$",
                    Pattern.CASE_INSENSITIVE);

    private static volatile DbSettings settings;
    private static volatile Path loadedFrom;

    private Database() {
    }

    /** Work that runs inside a single database transaction. */
    public interface TxWork {
        void run(Connection connection) throws SQLException;
    }

    /**
     * Location of the external settings file, shown by the setup dialog and settings page.
     *
     * <p>A build tree uses {@code db.properties} in the working directory when that file
     * exists, so the file next to {@code pom.xml} is the one that counts. A packaged folder
     * has no such source tree and uses {@link AppPaths#configFile()}.</p>
     */
    public static Path configFile() {
        if (!configDirOverridden() && AppPaths.appDir() == null) {
            Path development = Path.of("db.properties");
            if (Files.isRegularFile(development)) {
                return development.toAbsolutePath();
            }
        }
        return AppPaths.configFile();
    }

    private static boolean configDirOverridden() {
        String value = System.getProperty("chemlab.config.dir");
        return value != null && !value.isBlank();
    }

    /** True when the settings file this run uses exists. */
    public static boolean isConfigured() {
        return Files.isRegularFile(configFile());
    }

    /** File the current settings were read from, for diagnostics. */
    public static Path loadedFrom() {
        return loadedFrom;
    }

    public static DbSettings settings() {
        DbSettings current = settings;
        if (current == null) {
            synchronized (Database.class) {
                if (settings == null) {
                    settings = read();
                }
                current = settings;
            }
        }
        return current;
    }

    /** Drops the cached settings, so the next call reads the file again. */
    public static synchronized void reload() {
        settings = null;
    }

    /**
     * Saves the settings to {@link #configFile()}: the working-directory file in a build
     * tree, otherwise the installed location.
     *
     * <p>The password is written to that file only; it is never logged.</p>
     */
    public static synchronized void save(DbSettings updated) throws IOException {
        DbSettings clean = updated.validated();
        Path file = configFile();
        Files.createDirectories(file.getParent());

        Properties properties = new Properties();
        clean.asProperties().forEach(properties::setProperty);

        Path temporary = Files.createTempFile(file.getParent(), "db", ".properties");
        try (OutputStream out = Files.newOutputStream(temporary)) {
            properties.store(out, "ChemLab database connection. Keep this file private.");
        }
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
        loadedFrom = file;
        settings = clean;
    }

    private static DbSettings read() {
        Path file = configFile();
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException("ChemLab has not been configured yet. "
                    + file + " does not exist.");
        }

        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Could not read " + file + ": " + e.getMessage(), e);
        }

        DbSettings loaded = parse(properties, file);
        loadedFrom = file;
        return loaded;
    }

    private static DbSettings parse(Properties properties, Path file) {
        String host = properties.getProperty("db.host", "").trim();
        String database = properties.getProperty("db.name", "").trim();
        int port = DbSettings.DEFAULT_PORT;

        if (host.isEmpty()) {
            // Older development files stored only db.url; keep them working.
            String url = properties.getProperty("db.url", "").trim();
            Matcher matcher = LEGACY_URL.matcher(url);
            if (!matcher.matches()) {
                throw new IllegalStateException(
                        "db.host (or a MySQL db.url) is missing from " + file + ".");
            }
            host = matcher.group(1);
            database = matcher.group(3);
            if (matcher.group(2) != null) {
                port = parsePort(matcher.group(2), file);
            }
        } else {
            port = parsePort(properties.getProperty("db.port",
                    Integer.toString(DbSettings.DEFAULT_PORT)).trim(), file);
        }

        String user = properties.getProperty("db.user", "").trim();
        String password = properties.getProperty("db.password", "");
        try {
            return new DbSettings(host, port, database, user, password).validated();
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    e.getMessage() + " (settings file: " + file + ")", e);
        }
    }

    private static int parsePort(String value, Path file) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "db.port must be a number in " + file + ", not \"" + value + "\".");
        }
    }

    public static Connection getConnection() throws SQLException {
        DbSettings current = settings();
        DriverManager.setLoginTimeout(8);
        return DriverManager.getConnection(current.jdbcUrl(), current.user(), current.password());
    }

    /** Opens and closes one connection, so startup fails fast when MySQL is down. */
    public static void testConnection() throws SQLException {
        testConnection(settings());
    }

    /** Tests the supplied details without saving them; used by the setup dialog. */
    public static void testConnection(DbSettings candidate) throws SQLException {
        DbSettings clean = candidate.validated();
        DriverManager.setLoginTimeout(8);
        try (Connection ignored =
                     DriverManager.getConnection(clean.jdbcUrl(), clean.user(), clean.password())) {
            // Opening the connection is the test.
        }
    }

    /** True when the tables ChemLab needs exist in the configured database. */
    public static boolean schemaPresent() throws SQLException {
        return schemaPresent(settings());
    }

    public static boolean schemaPresent(DbSettings candidate) throws SQLException {
        DbSettings clean = candidate.validated();
        // Every table the application queries must exist; an older database is
        // upgraded with schema.sql and the scripts in db/migrations.
        String sql = "SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = DATABASE() "
                + "AND table_name IN ('users', 'apparatus_items', 'borrow_transactions', "
                + "'damage_reports', 'fines', 'fine_payments', 'fine_settings')";
        DriverManager.setLoginTimeout(8);
        try (Connection connection =
                     DriverManager.getConnection(clean.jdbcUrl(), clean.user(), clean.password());
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            return rows.next() && rows.getInt(1) == 7;
        }
    }

    /**
     * Runs the work with auto-commit off: commits when it returns normally and
     * rolls back on any failure, so a multi-item request is saved completely or
     * not at all.
     */
    public static void inTransaction(TxWork work) throws SQLException {
        try (Connection connection = getConnection()) {
            connection.setAutoCommit(false);
            try {
                work.run(connection);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    /** A message a laboratory user can act on. Never contains the password. */
    public static String explain(Throwable error) {
        if (error instanceof SQLException sql) {
            return explain(sql, settingsOrNull());
        }
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.toString() : message;
    }

    /** A message a laboratory user can act on. Never contains the password. */
    public static String explain(SQLException error, DbSettings candidate) {
        String server = candidate == null
                ? "the configured MySQL server"
                : candidate.host() + ":" + candidate.port();
        String database = candidate == null ? "the configured database" : candidate.database();
        String user = candidate == null ? "the application user" : candidate.user();
        String state = error.getSQLState() == null ? "" : error.getSQLState();

        return switch (error.getErrorCode()) {
            case 1045 -> "MySQL rejected the user name or password for \"" + user
                    + "\" on " + server + ". Check the user name and its password "
                    + "(the MySQL root password is not usually the application password).";
            case 1049 -> "The database \"" + database + "\" does not exist on " + server
                    + ". Create it and import schema.sql once, then try again.";
            case 1044 -> "The MySQL user \"" + user
                    + "\" is not allowed to use the database \"" + database + "\".";
            default -> {
                if (state.startsWith("08") || error.getErrorCode() == 0) {
                    yield "MySQL could not be reached at " + server
                            + ". Make sure the MySQL service is running (Windows "
                            + "Services), then try again.";
                }
                String message = error.getMessage();
                yield message == null || message.isBlank() ? "MySQL error: " + error : message;
            }
        };
    }

    private static DbSettings settingsOrNull() {
        try {
            return settings();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
