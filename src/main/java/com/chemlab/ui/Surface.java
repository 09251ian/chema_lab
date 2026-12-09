package com.chemlab.ui;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/** A panel that paints a rounded, bordered surface behind its children. */
public class Surface extends JPanel {

    private Color fill;
    private Color stroke;
    private int radius;

    public Surface(LayoutManager layout, Color fill, Color stroke, int radius) {
        super(layout);
        this.fill = fill;
        this.stroke = stroke;
        this.radius = radius;
        setOpaque(false);
    }

    public void setFill(Color fill) {
        this.fill = fill;
        repaint();
    }

    public void setStroke(Color stroke) {
        this.stroke = stroke;
        repaint();
    }

    public void setRadius(int radius) {
        this.radius = radius;
        repaint();
    }

    public Color getFill() {
        return fill;
    }

    public Color getStroke() {
        return stroke;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int width = getWidth() - 1;
        int height = getHeight() - 1;
        if (fill != null) {
            g.setColor(fill);
            g.fillRoundRect(0, 0, width, height, radius, radius);
            g.setColor(new Color(255, 255, 255, 10));
            g.drawRoundRect(1, 1, width - 2, height - 2, radius, radius);
        }
        if (stroke != null) {
            g.setColor(stroke);
            g.drawRoundRect(0, 0, width, height, radius, radius);
        }
        g.dispose();
        super.paintComponent(graphics);
    }
}
