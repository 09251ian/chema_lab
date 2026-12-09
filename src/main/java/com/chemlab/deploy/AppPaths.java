package com.chemlab.deploy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Per-user Windows locations for the installed application.
 *
 * <p>Everything the application writes lives in the user profile, never next to the
 * installation under Program Files, so ChemLab works without administrator rights.</p>
 */
public final class AppPaths {

    private static final String APP_FOLDER = "ChemLab";

    private AppPaths() {
    }

    /** {@code %APPDATA%\ChemLab}: the external connection settings. */
    public static Path configDir() {
        return ensure(override("chemlab.config.dir", roamingRoot().resolve(APP_FOLDER)));
    }

    /** {@code %LOCALAPPDATA%\ChemLab\Logs}: diagnostic log files. */
    public static Path logDir() {
        return ensure(override("chemlab.log.dir",
                localRoot().resolve(APP_FOLDER).resolve("Logs")));
    }

    /** {@code %APPDATA%\ChemLab\db.properties}. */
    public static Path configFile() {
        return configDir().resolve("db.properties");
    }

    private static Path override(String property, Path fallback) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Path.of(value);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static Path roamingRoot() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData);
        }
        String home = System.getProperty("user.home", ".");
        return isWindows()
                ? Path.of(home, "AppData", "Roaming")
                : Path.of(home, ".config");
    }

    private static Path localRoot() {
        String appData = System.getenv("LOCALAPPDATA");
        if (appData != null && !appData.isBlank()) {
            return Path.of(appData);
        }
        String home = System.getProperty("user.home", ".");
        return isWindows()
                ? Path.of(home, "AppData", "Local")
                : Path.of(home, ".local", "share");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static Path ensure(Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            // A read-only profile is reported by the caller when the write fails.
        }
        return dir;
    }
}
