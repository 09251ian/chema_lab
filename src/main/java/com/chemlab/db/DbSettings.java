package com.chemlab.db;

import java.util.LinkedHashMap;
import java.util.Map;

/** Connection details stored outside the application in {@code %APPDATA%\ChemLab\db.properties}. */
public record DbSettings(String host, int port, String database, String user, String password) {

    public static final String DEFAULT_HOST = "localhost";
    public static final int DEFAULT_PORT = 3306;
    public static final String DEFAULT_DATABASE = "chemlab";
    public static final String DEFAULT_USER = "chemlab_app";

    /** Values offered the first time the application runs. */
    public static DbSettings defaults() {
        return new DbSettings(DEFAULT_HOST, DEFAULT_PORT, DEFAULT_DATABASE, DEFAULT_USER, "");
    }

    /** Trims the text fields and checks them, with messages the setup dialog can show. */
    public DbSettings validated() {
        String cleanHost = trim(host);
        String cleanDatabase = trim(database);
        String cleanUser = trim(user);
        if (cleanHost.isEmpty()) {
            throw new IllegalArgumentException("Enter the MySQL host (usually localhost).");
        }
        if (cleanHost.contains("/") || cleanHost.contains(":")) {
            throw new IllegalArgumentException(
                    "The host must not contain ':' or '/'. Put the port in the port field.");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("The port must be a number between 1 and 65535.");
        }
        if (cleanDatabase.isEmpty()) {
            throw new IllegalArgumentException("Enter the database name (usually chemlab).");
        }
        if (!cleanDatabase.matches("[A-Za-z0-9_$-]+")) {
            throw new IllegalArgumentException(
                    "The database name may only contain letters, digits, '_', '$' and '-'.");
        }
        if (cleanUser.isEmpty()) {
            throw new IllegalArgumentException("Enter the MySQL user name.");
        }
        return new DbSettings(cleanHost, port, cleanDatabase, cleanUser, password == null ? "" : password);
    }

    /** JDBC URL for the local MySQL server, including the driver options the app needs. */
    public String jdbcUrl() {
        return jdbcUrl(database);
    }

    /**
     * Same server with a different default schema. An empty catalog connects to the server
     * without selecting a database, which the first-run import needs before it creates one.
     */
    public String jdbcUrl(String catalog) {
        return "jdbc:mysql://" + host + ":" + port + "/" + catalog
                + "?useSSL=false&allowPublicKeyRetrieval=true"
                + "&serverTimezone=Asia/Manila&characterEncoding=UTF-8";
    }

    /** Same details with a different password, used by the setup dialog. */
    public DbSettings withPassword(String newPassword) {
        return new DbSettings(host, port, database, user, newPassword == null ? "" : newPassword);
    }

    /** Keys written to db.properties. */
    public Map<String, String> asProperties() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("db.host", host);
        values.put("db.port", Integer.toString(port));
        values.put("db.name", database);
        values.put("db.user", user);
        values.put("db.password", password);
        return values;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
