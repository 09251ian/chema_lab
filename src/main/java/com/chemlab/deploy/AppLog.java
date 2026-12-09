package com.chemlab.deploy;

import java.io.IOException;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Writes startup and failure diagnostics to {@code %LOCALAPPDATA%\ChemLab\Logs}.
 *
 * <p>Never pass a password or a connection string containing one to these methods: the
 * log is a plain text file in the user profile.</p>
 */
public final class AppLog {

    private static final Logger LOGGER = Logger.getLogger("com.chemlab");
    private static boolean initialized;

    private AppLog() {
    }

    /** Installs the file handler once. Logging is best effort and never blocks startup. */
    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            FileHandler handler = new FileHandler(
                    AppPaths.logDir().resolve("chemlab.log").toString(), 1_000_000, 3, true);
            handler.setFormatter(new SimpleFormatter());
            LOGGER.addHandler(handler);
            LOGGER.setUseParentHandlers(false);
            LOGGER.setLevel(Level.INFO);
        } catch (IOException | SecurityException e) {
            // Logging is optional; the application must still start.
        }
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> error("Uncaught failure on " + thread.getName(), error));
    }

    public static void info(String message) {
        LOGGER.info(message);
    }

    public static void warn(String message) {
        LOGGER.warning(message);
    }

    public static void error(String message, Throwable error) {
        LOGGER.log(Level.SEVERE, message, error);
    }
}
