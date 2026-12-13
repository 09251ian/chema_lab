package com.chemlab.deploy;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locations the installed application reads and writes.
 *
 * <p>Everything the application writes stays outside the read-only program files: the
 * connection settings are looked up in this order, first match wins.</p>
 *
 * <ol>
 *   <li>{@code -Dchemlab.config.dir=...}, used by tests and advanced setups.</li>
 *   <li>{@code config\db.properties} next to the launcher, so a copied application folder
 *       is self-contained and portable.</li>
 *   <li>{@code %APPDATA%\ChemLab\db.properties}, the per-user location an installation
 *       under Program Files uses.</li>
 *   <li>{@code config\} next to the launcher when it is writable (first run of a copied
 *       folder), otherwise {@code %APPDATA%\ChemLab}.</li>
 * </ol>
 */
public final class AppPaths {

    private static final String APP_FOLDER = "ChemLab";

    private AppPaths() {
    }

    /**
     * Folder that contains the launcher and the bundled {@code runtime} and {@code app}
     * folders, or {@code null} when running from a development build.
     */
    public static Path appDir() {
        try {
            Path location = Path.of(AppPaths.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            Path dir = Files.isDirectory(location) ? location : location.getParent();
            if (dir == null) {
                return null;
            }
            // Packaged layout: <application folder>/app/<jar>. A development build lives in
            // target/classes, which is not a distributable folder.
            Path name = dir.getFileName();
            if (name != null && name.toString().equals("app") && dir.getParent() != null) {
                return dir.getParent();
            }
            return null;
        } catch (URISyntaxException | RuntimeException e) {
            return null;
        }
    }

    /** {@code <application folder>/config}, or {@code null} for a development build. */
    public static Path portableConfigDir() {
        Path app = appDir();
        return app == null ? null : app.resolve("config");
    }

    /**
     * Settings folder for a packaged or installed copy; see the class comment for the order.
     *
     * <p>{@link com.chemlab.db.Database} prefers a {@code db.properties} in the working
     * directory when the program runs from a build tree, before falling back here.</p>
     */
    public static Path configDir() {
        Path override = propertyDirectory("chemlab.config.dir");
        if (override != null) {
            return ensure(override);
        }

        Path portable = portableConfigDir();
        if (portable != null && Files.isRegularFile(portable.resolve("db.properties"))) {
            return portable;
        }

        Path roaming = roamingRoot().resolve(APP_FOLDER);
        if (Files.isRegularFile(roaming.resolve("db.properties"))) {
            return ensure(roaming);
        }

        if (portable != null && writableDirectory(portable)) {
            return portable;
        }
        return ensure(roaming);
    }

    /** {@code %LOCALAPPDATA%\ChemLab\Logs}: diagnostic log files. */
    public static Path logDir() {
        return ensure(override("chemlab.log.dir",
                localRoot().resolve(APP_FOLDER).resolve("Logs")));
    }

    /** The settings file for this run, {@code db.properties} inside {@link #configDir()}. */
    public static Path configFile() {
        return configDir().resolve("db.properties");
    }

    private static Path propertyDirectory(String property) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Path.of(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Path override(String property, Path fallback) {
        Path value = propertyDirectory(property);
        return value == null ? fallback : value;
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

    /** True when the folder exists (or can be created) and the user may write in it. */
    private static boolean writableDirectory(Path dir) {
        try {
            Files.createDirectories(dir);
            return Files.isWritable(dir);
        } catch (IOException | RuntimeException e) {
            return false;
        }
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
