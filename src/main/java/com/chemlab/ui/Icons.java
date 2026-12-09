package com.chemlab.ui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** Small line icons drawn with Java2D, so the UI needs no image assets. */
public final class Icons {

    public enum Glyph {
        DASHBOARD, FLASK, BOTTLE, CLOCK, ALERT, CALENDAR, BOX, SEARCH,
        PLUS, EDIT, ARCHIVE, LOGOUT, REFRESH, CHECK, CART, BELL, USERS,
        CHART, SHIELD, RETURN, SUN, MOON, SETTINGS
    }

    private Icons() {
    }

    public static Icon of(Glyph glyph, Color color, int size) {
        return new LineIcon(glyph, color, size);
    }

    /** Solid dot used by the activity feed. */
    public static Icon dot(Color color, int size) {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }

            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(color);
                g.fillOval(x, y, size, size);
                g.dispose();
            }
        };
    }

    /** Recolors a line icon when its color has a mapping in the supplied map. */
    public static Icon remap(Icon icon, java.util.Map<Color, Color> remap) {
        if (icon instanceof LineIcon lineIcon) {
            // Pure white icons (white-on-brand) are theme-independent: keep them white.
            if (lineIcon.color == Color.WHITE || lineIcon.color.equals(Color.WHITE)) {
                return icon;
            }
            Color mapped = remap.get(lineIcon.color);
            if (mapped != null && mapped != lineIcon.color) {
                return new LineIcon(lineIcon.glyph, mapped, lineIcon.size);
            }
        }
        return icon;
    }

    private static final class LineIcon implements Icon {

        private final Glyph glyph;
        private final Color color;
        private final int size;

        private LineIcon(Glyph glyph, Color color, int size) {
            this.glyph = glyph;
            this.color = color;
            this.size = size;
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.translate(x, y);
            double scale = size / 24.0;
            g.scale(scale, scale);
            g.setColor(color);
            g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            switch (glyph) {
                case DASHBOARD -> {
                    g.draw(new RoundRectangle2D.Double(3, 3, 7.5, 7.5, 2, 2));
                    g.draw(new RoundRectangle2D.Double(13.5, 3, 7.5, 7.5, 2, 2));
                    g.draw(new RoundRectangle2D.Double(3, 13.5, 7.5, 7.5, 2, 2));
                    g.draw(new RoundRectangle2D.Double(13.5, 13.5, 7.5, 7.5, 2, 2));
                }
                case FLASK -> {
                    Path2D flask = new Path2D.Double();
                    flask.moveTo(9, 3);
                    flask.lineTo(15, 3);
                    flask.lineTo(15, 6.5);
                    flask.lineTo(13, 9);
                    flask.lineTo(19.5, 19);
                    flask.quadTo(20, 20.2, 18.7, 20.2);
                    flask.lineTo(5.3, 20.2);
                    flask.quadTo(4, 20.2, 4.5, 19);
                    flask.lineTo(11, 9);
                    flask.lineTo(9, 6.5);
                    flask.closePath();
                    g.draw(flask);
                    g.draw(new Line2D.Double(7.6, 15.6, 16.4, 15.6));
                }
                case BOTTLE -> {
                    g.draw(new RoundRectangle2D.Double(6.5, 8, 11, 13, 2.5, 2.5));
                    g.draw(new Line2D.Double(9.5, 8, 9.5, 4));
                    g.draw(new Line2D.Double(14.5, 8, 14.5, 4));
                    g.draw(new Line2D.Double(9.5, 4, 14.5, 4));
                    g.draw(new Line2D.Double(9.5, 14, 14.5, 14));
                }
                case CLOCK -> {
                    g.draw(new Ellipse2D.Double(3, 3, 18, 18));
                    g.draw(new Line2D.Double(12, 7, 12, 12));
                    g.draw(new Line2D.Double(12, 12, 15.6, 14));
                }
                case ALERT -> {
                    Path2D triangle = new Path2D.Double();
                    triangle.moveTo(12, 3.5);
                    triangle.lineTo(21, 19.5);
                    triangle.quadTo(21.4, 20.4, 20.4, 20.4);
                    triangle.lineTo(3.6, 20.4);
                    triangle.quadTo(2.6, 20.4, 3, 19.5);
                    triangle.closePath();
                    g.draw(triangle);
                    g.draw(new Line2D.Double(12, 9.5, 12, 14.2));
                    g.fill(new Ellipse2D.Double(11.1, 16.4, 1.8, 1.8));
                }
                case CALENDAR -> {
                    g.draw(new RoundRectangle2D.Double(3.5, 5, 17, 15.5, 2.5, 2.5));
                    g.draw(new Line2D.Double(3.5, 9.5, 20.5, 9.5));
                    g.draw(new Line2D.Double(8, 2.8, 8, 6.5));
                    g.draw(new Line2D.Double(16, 2.8, 16, 6.5));
                    g.fill(new Ellipse2D.Double(10.9, 13.2, 2.2, 2.2));
                }
                case BOX -> {
                    g.draw(new RoundRectangle2D.Double(4, 7.5, 16, 12.5, 2, 2));
                    g.draw(new Line2D.Double(4, 7.5, 12, 4));
                    g.draw(new Line2D.Double(20, 7.5, 12, 4));
                    g.draw(new Line2D.Double(12, 12, 12, 20));
                }
                case SEARCH -> {
                    g.draw(new Ellipse2D.Double(4, 4, 12, 12));
                    g.draw(new Line2D.Double(15.5, 15.5, 20, 20));
                }
                case PLUS -> {
                    g.draw(new Line2D.Double(12, 5, 12, 19));
                    g.draw(new Line2D.Double(5, 12, 19, 12));
                }
                case EDIT -> {
                    Path2D pencil = new Path2D.Double();
                    pencil.moveTo(4, 20);
                    pencil.lineTo(5.6, 15);
                    pencil.lineTo(16, 4.4);
                    pencil.lineTo(19.6, 8);
                    pencil.lineTo(9, 18.4);
                    pencil.closePath();
                    g.draw(pencil);
                    g.draw(new Line2D.Double(13.6, 6.8, 17.2, 10.4));
                }
                case ARCHIVE -> {
                    g.draw(new RoundRectangle2D.Double(3.5, 4, 17, 4, 1.5, 1.5));
                    g.draw(new RoundRectangle2D.Double(5, 8, 14, 12, 2, 2));
                    g.draw(new Line2D.Double(9.5, 12, 14.5, 12));
                }
                case LOGOUT -> {
                    Path2D door = new Path2D.Double();
                    door.moveTo(4.5, 4);
                    door.lineTo(13, 4);
                    door.lineTo(13, 20);
                    door.lineTo(4.5, 20);
                    g.draw(door);
                    g.draw(new Line2D.Double(10, 12, 20, 12));
                    g.draw(new Line2D.Double(16.5, 8.5, 20, 12));
                    g.draw(new Line2D.Double(16.5, 15.5, 20, 12));
                }
                case REFRESH -> {
                    g.draw(new Arc2D.Double(4, 4, 16, 16, 45, 280, Arc2D.OPEN));
                    Path2D head = new Path2D.Double();
                    head.moveTo(16.5, 3.5);
                    head.lineTo(20.5, 5);
                    head.lineTo(18.6, 8.6);
                    g.draw(head);
                }
                case CHECK -> {
                    g.draw(new Line2D.Double(5, 12.5, 10, 17.5));
                    g.draw(new Line2D.Double(10, 17.5, 19, 7));
                }
                case CART -> {
                    Path2D basket = new Path2D.Double();
                    basket.moveTo(3, 4.5);
                    basket.lineTo(6.4, 4.5);
                    basket.lineTo(8.6, 14.2);
                    basket.lineTo(18.8, 14.2);
                    basket.lineTo(20.6, 7);
                    basket.lineTo(7.1, 7);
                    g.draw(basket);
                    g.fill(new Ellipse2D.Double(8.6, 17, 2.6, 2.6));
                    g.fill(new Ellipse2D.Double(16.6, 17, 2.6, 2.6));
                }
                case BELL -> {
                    Path2D bell = new Path2D.Double();
                    bell.moveTo(5.4, 17);
                    bell.quadTo(6.6, 15.8, 6.6, 12);
                    bell.quadTo(6.6, 7, 12, 7);
                    bell.quadTo(17.4, 7, 17.4, 12);
                    bell.quadTo(17.4, 15.8, 18.6, 17);
                    bell.closePath();
                    g.draw(bell);
                    g.draw(new Line2D.Double(10, 19.6, 14, 19.6));
                    g.draw(new Line2D.Double(12, 4.4, 12, 7));
                }
                case USERS -> {
                    g.draw(new Ellipse2D.Double(3.4, 5.6, 5.4, 5.4));
                    g.draw(new Arc2D.Double(1.6, 12, 9, 9, 0, 180, Arc2D.OPEN));
                    g.draw(new Ellipse2D.Double(13.2, 4.4, 6.4, 6.4));
                    g.draw(new Arc2D.Double(11, 12, 11.4, 11.4, 0, 180, Arc2D.OPEN));
                }
                case CHART -> {
                    g.draw(new Line2D.Double(4, 4, 4, 20));
                    g.draw(new Line2D.Double(4, 20, 20, 20));
                    g.fill(new RoundRectangle2D.Double(7.2, 12.4, 2.8, 5.6, 1, 1));
                    g.fill(new RoundRectangle2D.Double(12.2, 8.6, 2.8, 9.4, 1, 1));
                    g.fill(new RoundRectangle2D.Double(17.2, 5, 2.8, 13, 1, 1));
                }
                case SHIELD -> {
                    Path2D shield = new Path2D.Double();
                    shield.moveTo(12, 3);
                    shield.lineTo(20, 6);
                    shield.lineTo(20, 12);
                    shield.quadTo(20, 18, 12, 21);
                    shield.quadTo(4, 18, 4, 12);
                    shield.lineTo(4, 6);
                    shield.closePath();
                    g.draw(shield);
                    g.draw(new Line2D.Double(8.6, 11.8, 11, 14.4));
                    g.draw(new Line2D.Double(11, 14.4, 15.6, 9));
                }
                case SUN -> {
                    g.draw(new Ellipse2D.Double(8, 8, 8, 8));
                    for (int i = 0; i < 8; i++) {
                        double angle = Math.PI * 2 * i / 8;
                        double cos = Math.cos(angle);
                        double sin = Math.sin(angle);
                        g.draw(new Line2D.Double(12 + cos * 7.8, 12 + sin * 7.8,
                                12 + cos * 10.4, 12 + sin * 10.4));
                    }
                }
                case MOON -> {
                    java.awt.geom.Area crescent =
                            new java.awt.geom.Area(new Ellipse2D.Double(3.2, 3, 16.4, 16.4));
                    crescent.subtract(new java.awt.geom.Area(
                            new Ellipse2D.Double(9, 0.6, 16.4, 16.4)));
                    g.fill(crescent);
                }
                case RETURN -> {
                    g.draw(new Line2D.Double(5.5, 19, 5.5, 11));
                    g.draw(new Arc2D.Double(5.5, 4.5, 10, 11, -180, 180, Arc2D.OPEN));
                    g.draw(new Line2D.Double(15.5, 9.5, 15.5, 19));
                    g.draw(new Line2D.Double(11.5, 15, 15.5, 19));
                    g.draw(new Line2D.Double(19.5, 15, 15.5, 19));
                }
                case SETTINGS -> {
                    g.draw(new Ellipse2D.Double(8.6, 8.6, 6.8, 6.8));
                    for (int i = 0; i < 8; i++) {
                        double a = Math.toRadians(i * 45);
                        g.fill(new RoundRectangle2D.Double(12 + 8 * Math.cos(a) - 1.5,
                                12 + 8 * Math.sin(a) - 1.5, 3, 3, 1, 1));
                    }
                }
                default -> {
                    // No icon: nothing to paint.
                }
            }
            g.dispose();
        }
    }
}
