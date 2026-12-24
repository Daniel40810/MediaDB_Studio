package com.dan.mediadbstudio.oberflaeche;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/**
 * Senkrechter Stapel, der die Breite des Sichtfensters übernimmt und jedem Kind seine
 * Höhe bei dieser Breite gibt ({@link Breitenhoehe}); so brechen Texte richtig um.
 */
public class Stapel extends JPanel implements Scrollable {

    private static final long serialVersionUID = 1L;

    private final int luecke;

    public Stapel(int luecke, Insets rand) {
        this.luecke = luecke;
        setLayout(new Aufbau());
        setBorder(javax.swing.BorderFactory.createEmptyBorder(rand.top, rand.left, rand.bottom, rand.right));
        setOpaque(false);
    }

    public static int hoehe(Component c, int breite) {
        if (!c.isVisible()) {
            return 0;
        }
        return c instanceof Breitenhoehe b ? b.hoeheBei(breite) : c.getPreferredSize().height;
    }

    private int breite() {
        if (getParent() instanceof JViewport vp && vp.getWidth() > 0) {
            return vp.getWidth();
        }
        return getWidth() > 0 ? getWidth() : 360;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? Math.max(24, visibleRect.height - 48) : visibleRect.width;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof JViewport vp && vp.getHeight() > getPreferredSize().height;
    }

    private final class Aufbau implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            Insets in = parent.getInsets();
            int w = breite() - in.left - in.right;
            int h = in.top + in.bottom;
            boolean erster = true;
            for (Component c : parent.getComponents()) {
                if (c.isVisible()) {
                    h += hoehe(c, w) + (erster ? 0 : luecke);
                    erster = false;
                }
            }
            return new Dimension(w + in.left + in.right, h);
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(120, 40);
        }

        @Override
        public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int w = parent.getWidth() - in.left - in.right;
            int y = in.top;
            for (Component c : parent.getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                int h = hoehe(c, w);
                c.setBounds(in.left, y, w, h);
                y += h + luecke;
            }
        }
    }
}
