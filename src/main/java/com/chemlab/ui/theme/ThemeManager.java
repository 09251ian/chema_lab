package com.chemlab.ui.theme;

import com.chemlab.ui.Icons;
import com.chemlab.ui.Surface;
import com.chemlab.ui.Ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * Centralized Light / Dark theme for the whole application.
 *
 * <p>Every colour lives in {@link Ui} as a mutable token. Switching the theme swaps the
 * tokens, installs the matching FlatLaf look and feel, then re-colours the component
 * trees that already exist (components, surfaces, borders and drawn icons) so open
 * screens keep their selection and form state. The new theme fades in over the old
 * snapshot so the change is smooth rather than a hard flash.</p>
 */
public final class ThemeManager {

    public enum Theme {
        LIGHT, DARK
    }

    /** Named token used by components whose colours cannot be told apart by value alone. */
    public static final String TOKEN_PROPERTY = "chemlab.bgToken";

    private static final String SKIP_PROPERTY = "chemlab.noThemeRemap";

    private static final int FADE_MILLIS = 340;
    private static final int FADE_STEP_MILLIS = 16;

    private static Theme current = Theme.LIGHT;

    private static final Preferences PREFS =
            Preferences.userNodeForPackage(ThemeManager.class);

    private static final Map<String, Color> LIGHT_PALETTE = Map.ofEntries(
            Map.entry("CANVAS", new Color(0xF1F5F9)),
            Map.entry("SURFACE", new Color(0xFFFFFF)),
            Map.entry("SIDEBAR", new Color(0xFFFFFF)),
            Map.entry("ZEBRA", new Color(0xF8FAFC)),
            Map.entry("BORDER", new Color(0xE2E8F0)),
            Map.entry("SELECTION", new Color(0xDBEAFE)),
            Map.entry("TEXT", new Color(0x0F172A)),
            Map.entry("MUTED", new Color(0x64748B)),
            Map.entry("FAINT", new Color(0x94A3B8)),
            Map.entry("BRAND", new Color(0x2563EB)),
            Map.entry("BRAND_HOVER", new Color(0x3B82F6)),
            Map.entry("BRAND_TINT", new Color(0xE8F0FE)),
            Map.entry("SUCCESS", new Color(0x059669)),
            Map.entry("SUCCESS_TINT", new Color(0xECFDF5)),
            Map.entry("SUCCESS_BORDER", new Color(0xA7F3D0)),
            Map.entry("WARNING", new Color(0xB45309)),
            Map.entry("WARNING_TINT", new Color(0xFFFBEB)),
            Map.entry("WARNING_BORDER", new Color(0xFDE68A)),
            Map.entry("DANGER", new Color(0xDC2626)),
            Map.entry("DANGER_TINT", new Color(0xFEF2F2)),
            Map.entry("DANGER_BORDER", new Color(0xFECACA)),
            Map.entry("SLATE_TINT", new Color(0xF2F4F7)),
            Map.entry("INFO", new Color(0x1D4ED8)),
            Map.entry("INFO_TINT", new Color(0xEFF6FF))
    );

    private static final Map<String, Color> DARK_PALETTE = Map.ofEntries(
            Map.entry("CANVAS", new Color(0x0B1120)),
            Map.entry("SURFACE", new Color(0x111C2E)),
            Map.entry("SIDEBAR", new Color(0x0F172A)),
            Map.entry("ZEBRA", new Color(0x0E1829)),
            Map.entry("BORDER", new Color(0x1E2A3F)),
            Map.entry("SELECTION", new Color(0x1B2C48)),
            Map.entry("TEXT", new Color(0xE2E8F0)),
            Map.entry("MUTED", new Color(0x94A3B8)),
            Map.entry("FAINT", new Color(0x64748B)),
            Map.entry("BRAND", new Color(0x3B82F6)),
            Map.entry("BRAND_HOVER", new Color(0x5DA0F8)),
            Map.entry("BRAND_TINT", new Color(0x17263C)),
            Map.entry("SUCCESS", new Color(0x34D399)),
            Map.entry("SUCCESS_TINT", new Color(0x0F2A22)),
            Map.entry("SUCCESS_BORDER", new Color(0x1E4D3C)),
            Map.entry("WARNING", new Color(0xFBBF24)),
            Map.entry("WARNING_TINT", new Color(0x2A2110)),
            Map.entry("WARNING_BORDER", new Color(0x5A4520)),
            Map.entry("DANGER", new Color(0xF87171)),
            Map.entry("DANGER_TINT", new Color(0x2C1418)),
            Map.entry("DANGER_BORDER", new Color(0x5A242B)),
            Map.entry("SLATE_TINT", new Color(0x1A2436)),
            Map.entry("INFO", new Color(0x60A5FA)),
            Map.entry("INFO_TINT", new Color(0x132A46))
    );

    private ThemeManager() {
    }

    public static Theme currentTheme() {
        return current;
    }

    public static boolean isDark() {
        return current == Theme.DARK;
    }

    /** Applies the saved preference without animating, before the first window exists. */
    public static void applyStartupTheme() {
        applyTheme(loadPreference(), false, false);
    }

    /** Applies a theme, animates the change and remembers the choice. */
    public static void applyTheme(Theme theme) {
        applyTheme(theme, true, true);
    }

    /** Switches to the other theme. */
    public static void toggle() {
        applyTheme(current == Theme.LIGHT ? Theme.DARK : Theme.LIGHT, true, true);
    }

    private static synchronized void applyTheme(Theme theme, boolean persist, boolean animate) {
        // Snapshot the old look first: the overlay fades it out over the new theme.
        Map<Window, BufferedImage> snapshots = new HashMap<>();
        if (animate) {
            for (Window window : Window.getWindows()) {
                if (window.isShowing()) {
                    BufferedImage snapshot = snapshot(window);
                    if (snapshot != null) {
                        snapshots.put(window, snapshot);
                    }
                }
            }
        }

        Map<String, Color> oldPalette = palette(current);
        Map<String, Color> newPalette = palette(theme);

        Map<Color, Color> remap = new HashMap<>();
        for (String key : oldPalette.keySet()) {
            remap.put(oldPalette.get(key), newPalette.get(key));
        }
        // Cards and the sidebar are both pure white in light mode; cards win the plain
        // colour mapping and the sidebar corrects itself through its token property.
        remap.put(oldPalette.get("SURFACE"), newPalette.get("SURFACE"));

        for (String key : newPalette.keySet()) {
            setUiField(key, newPalette.get(key));
        }

        current = theme;
        if (persist) {
            savePreference(theme);
        }

        if (theme == Theme.DARK) {
            FlatDarkLaf.setup();
        } else {
            FlatLightLaf.setup();
        }
        installUiDefaults();

        for (Window window : Window.getWindows()) {
            SwingUtilities.updateComponentTreeUI(window);
            remapComponentTree(window, remap, newPalette);
            window.revalidate();
            window.repaint();
        }

        for (Map.Entry<Window, BufferedImage> entry : snapshots.entrySet()) {
            fadeIn(entry.getKey(), entry.getValue());
        }
    }

    private static Map<String, Color> palette(Theme theme) {
        return theme == Theme.DARK ? DARK_PALETTE : LIGHT_PALETTE;
    }

    private static void installUiDefaults() {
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

        UIManager.put("Component.borderColor", Ui.BORDER);
        UIManager.put("Component.disabledBorderColor", Ui.BORDER);
        UIManager.put("Component.focusedBorderColor", Ui.BRAND);
        UIManager.put("TextField.background", Ui.SURFACE);
        UIManager.put("TextField.foreground", Ui.TEXT);
        UIManager.put("PasswordField.background", Ui.SURFACE);
        UIManager.put("PasswordField.foreground", Ui.TEXT);
        UIManager.put("TextField.placeholderForeground", Ui.FAINT);
        UIManager.put("Table.background", Ui.SURFACE);
        UIManager.put("Table.foreground", Ui.TEXT);
        UIManager.put("Table.selectionBackground", Ui.SELECTION);
        UIManager.put("Table.selectionForeground", Ui.TEXT);
        UIManager.put("TableHeader.background", Ui.SURFACE);
        UIManager.put("ScrollPane.background", Ui.SURFACE);
        UIManager.put("OptionPane.background", Ui.SURFACE);
        UIManager.put("OptionPane.messageForeground", Ui.TEXT);
    }

    private static Theme loadPreference() {
        String value = PREFS.get("theme", "light");
        return "dark".equalsIgnoreCase(value) ? Theme.DARK : Theme.LIGHT;
    }

    private static void savePreference(Theme theme) {
        PREFS.put("theme", theme == Theme.DARK ? "dark" : "light");
        try {
            PREFS.flush();
        } catch (Exception ignored) {
        }
    }

    private static void setUiField(String name, Color value) {
        try {
            Field field = Ui.class.getField(name);
            field.set(null, value);
        } catch (Exception ignored) {
        }
    }

    private static void remapComponentTree(Component component, Map<Color, Color> remap,
                                           Map<String, Color> palette) {
        if (component instanceof JComponent jc
                && Boolean.TRUE.equals(jc.getClientProperty(SKIP_PROPERTY))) {
            // Theme-independent subtree (the login brand panel): keep its own colours
            // but let it redraw with the new theme.
            invokeRefreshTheme(component);
            return;
        }

        if (component instanceof JComponent jc) {
            Object token = jc.getClientProperty(TOKEN_PROPERTY);
            if (token instanceof String name && palette.containsKey(name)) {
                jc.setBackground(palette.get(name));
            } else {
                Color background = jc.getBackground();
                if (background != null && remap.containsKey(background)) {
                    jc.setBackground(remap.get(background));
                }
            }

            Color foreground = jc.getForeground();
            // Pure white foregrounds (white-on-brand text) are theme-independent: keep them.
            if (foreground != null && !isWhite(foreground) && remap.containsKey(foreground)) {
                jc.setForeground(remap.get(foreground));
            }

            Border border = jc.getBorder();
            Border themedBorder = remapBorder(border, remap);
            if (themedBorder != border) {
                jc.setBorder(themedBorder);
            }

            if (jc instanceof JButton) {
                for (String prop : new String[]{"chemlab.normalBg", "chemlab.hoverBg"}) {
                    Object value = jc.getClientProperty(prop);
                    if (value instanceof Color color && remap.containsKey(color)) {
                        jc.putClientProperty(prop, remap.get(color));
                    }
                }
            }

            if (jc instanceof javax.swing.JLabel label) {
                Icon icon = label.getIcon();
                Icon mapped = Icons.remap(icon, remap);
                if (mapped != icon) {
                    label.setIcon(mapped);
                }
            } else if (jc instanceof AbstractButton button) {
                Icon icon = button.getIcon();
                Icon mapped = Icons.remap(icon, remap);
                if (mapped != icon) {
                    button.setIcon(mapped);
                }
            }
        }

        if (component instanceof Surface surface) {
            Color fill = surface.getFill();
            if (fill != null && remap.containsKey(fill)) {
                surface.setFill(remap.get(fill));
            }
            Color stroke = surface.getStroke();
            if (stroke != null && remap.containsKey(stroke)) {
                surface.setStroke(remap.get(stroke));
            }
        }

        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                remapComponentTree(child, remap, palette);
            }
        }

        invokeRefreshTheme(component);
    }

    private static boolean isWhite(Color color) {
        return color.getRGB() == Color.WHITE.getRGB();
    }

    /** Rebuilds the theme-coloured parts of a border, leaving others untouched. */
    private static Border remapBorder(Border border, Map<Color, Color> remap) {
        if (border instanceof MatteBorder matte) {
            Color mapped = remap.get(matte.getMatteColor());
            if (mapped != null && !mapped.equals(matte.getMatteColor())) {
                return new MatteBorder(matte.getBorderInsets(), mapped);
            }
            return border;
        }
        if (border instanceof LineBorder line) {
            Color mapped = remap.get(line.getLineColor());
            if (mapped != null && !mapped.equals(line.getLineColor())) {
                return new LineBorder(mapped, line.getThickness(), line.getRoundedCorners());
            }
            return border;
        }
        if (border instanceof CompoundBorder compound) {
            Border outside = remapBorder(compound.getOutsideBorder(), remap);
            Border inside = remapBorder(compound.getInsideBorder(), remap);
            if (outside != compound.getOutsideBorder()
                    || inside != compound.getInsideBorder()) {
                return new CompoundBorder(outside, inside);
            }
        }
        return border;
    }

    private static void invokeRefreshTheme(Component component) {
        try {
            Method method = component.getClass().getDeclaredMethod("refreshTheme");
            method.setAccessible(true);
            method.invoke(component);
        } catch (NoSuchMethodException ignored) {
        } catch (Exception ignored) {
        }
    }

    private static BufferedImage snapshot(Window window) {
        Component content = window instanceof RootPaneContainer container
                ? container.getContentPane() : window;
        int width = content.getWidth();
        int height = content.getHeight();
        if (width <= 0 || height <= 0) {
            return null;
        }
        try {
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setComposite(AlphaComposite.Src);
            content.printAll(graphics);
            graphics.dispose();
            return image;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Fades the pre-switch snapshot out over the freshly themed window. */
    private static void fadeIn(Window window, BufferedImage snapshot) {
        if (!(window instanceof RootPaneContainer container)) {
            return;
        }
        JRootPane root = container.getRootPane();
        Component existing = root.getGlassPane();
        // A second switch can land mid-fade; never restore the overlay itself.
        final Component previous = existing instanceof FadeOverlay ? new JPanel() : existing;
        final boolean previousVisible = previous != null && previous.isVisible();

        FadeOverlay overlay = new FadeOverlay(snapshot, previous, previousVisible);
        root.setGlassPane(overlay);
        overlay.setVisible(true);

        long start = System.nanoTime();
        Timer timer = new Timer(FADE_STEP_MILLIS, null);
        timer.addActionListener(event -> {
            long elapsed = (System.nanoTime() - start) / 1_000_000L;
            float remaining = 1f - (float) elapsed / FADE_MILLIS;
            if (remaining <= 0f) {
                timer.stop();
                if (previous != null) {
                    root.setGlassPane(previous);
                    previous.setVisible(previousVisible);
                }
                root.repaint();
                return;
            }
            overlay.setAlpha(remaining);
        });
        timer.start();
    }

    /** Transparent glass pane that paints the previous theme fading away. */
    private static final class FadeOverlay extends JPanel {

        private final BufferedImage snapshot;
        private final Component previous;
        private final boolean previousVisible;
        private float alpha = 1f;

        private FadeOverlay(BufferedImage snapshot, Component previous, boolean previousVisible) {
            super(null);
            this.snapshot = snapshot;
            this.previous = previous;
            this.previousVisible = previousVisible;
            setOpaque(false);
        }

        private void setAlpha(float alpha) {
            this.alpha = Math.max(0f, Math.min(1f, alpha));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g.drawImage(snapshot, 0, 0, getWidth(), getHeight(), null);
            g.dispose();
        }
    }
}
