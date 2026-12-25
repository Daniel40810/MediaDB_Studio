package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.oberflaeche.Breitenhoehe;
import com.dan.mediadbstudio.oberflaeche.Stapel;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.LayoutManager;
import javax.swing.JComponent;
import javax.swing.JPanel;

/** Teile untereinander in voller Breite, jeder so hoch, wie er bei dieser Breite sein muss; Unsichtbares zählt nicht. */
final class Saeule extends JPanel implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private final int luecke;

    Saeule(int luecke, JComponent... teile) {
        this.luecke = luecke;
        setOpaque(false);
        setLayout(new Aufbau());
        for (JComponent c : teile) {
            add(c);
        }
    }

    @Override
    public int hoeheBei(int breite) {
        int h = 0;
        for (Component c : getComponents()) {
            if (c.isVisible()) {
                h += Stapel.hoehe(c, breite) + (h == 0 ? 0 : luecke);
            }
        }
        return h;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(300, hoeheBei(getWidth() > 0 ? getWidth() : 300));
    }

    private final class Aufbau implements LayoutManager {
        @Override
        public void addLayoutComponent(String name, Component comp) {
            // nichts zu merken
        }

        @Override
        public void removeLayoutComponent(Component comp) {
            // nichts zu merken
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return getPreferredSize();
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(160, 20);
        }

        @Override
        public void layoutContainer(Container parent) {
            int y = 0;
            for (Component c : getComponents()) {
                if (c.isVisible()) {
                    int h = Stapel.hoehe(c, getWidth());
                    c.setBounds(0, y, getWidth(), h);
                    y += h + luecke;
                }
            }
        }
    }
}
