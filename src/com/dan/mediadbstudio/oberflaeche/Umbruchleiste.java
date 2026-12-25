package com.dan.mediadbstudio.oberflaeche;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Eine Leiste, deren Teile von links nach rechts stehen und bei wenig Platz in weitere
 * Zeilen umbrechen; ihre bevorzugte Höhe folgt der Breite, die sie bekommt.
 */
public class Umbruchleiste extends JPanel implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private final int luecke;
    private final int zeilenluecke;
    /** So viele Zeilen nahm an, wer die Leiste zuletzt fragte, bevor sie ihre Breite hatte. */
    private int angenommen = 1;

    public Umbruchleiste(int luecke, int zeilenluecke, Insets rand) {
        this.luecke = luecke;
        this.zeilenluecke = zeilenluecke;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(rand.top, rand.left, rand.bottom, rand.right));
        setLayout(new Aufbau());
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                // BorderLayout gibt ihr beim Auslegen gleich die richtige Höhe; zu klein ist dann nur, was darum liegt
                int z = zeilen();
                boolean anders = z != angenommen;
                angenommen = z;
                if (anders || getPreferredSize().height != getHeight()) {
                    SwingUtilities.invokeLater(() -> {
                        revalidate();
                        repaint();
                    });
                }
            }
        });
    }

    /** Die Höhe, die die Teile bei dieser Breite brauchen – so fragt ein {@link Stapel}, bevor er auslegt. */
    @Override
    public int hoeheBei(int breite) {
        Insets in = getInsets();
        return ((Aufbau) getLayout()).hoehe(Math.max(1, breite - in.left - in.right));
    }

    /** Wie viele Zeilen die Teile bei dieser Breite brauchen. */
    public int zeilen() {
        return ((Aufbau) getLayout()).zeilen(breite());
    }

    private int breite() {
        Insets in = getInsets();
        return (getWidth() > 0 ? getWidth() : 4000) - in.left - in.right;
    }

    private final class Aufbau implements LayoutManager {

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }

        int zeilen(int w) {
            return lauf(w, false);
        }

        /** Legt die Teile aus (oder zählt nur) und gibt die Zahl der Zeilen zurück. */
        private int lauf(int w, boolean setzen) {
            Insets in = getInsets();
            int x = 0;
            int y = in.top;
            int zeilen = 0;
            int start = 0;
            int hoch = 0;
            int n = getComponentCount();
            for (int i = 0; i <= n; i++) {
                Component c = i < n ? getComponent(i) : null;
                if (c != null && !c.isVisible()) {
                    continue;
                }
                Dimension d = c == null ? null : c.getPreferredSize();
                if (c == null || (x > 0 && x + d.width > w)) {
                    if (setzen) {
                        int xx = in.left;
                        for (int j = start; j < i; j++) {
                            Component k = getComponent(j);
                            if (!k.isVisible()) {
                                continue;
                            }
                            Dimension kd = k.getPreferredSize();
                            k.setBounds(xx, y + (hoch - kd.height) / 2, Math.min(kd.width, w), kd.height);
                            xx += kd.width + luecke;
                        }
                    }
                    if (hoch > 0) {
                        zeilen++;
                        y += hoch + zeilenluecke;
                    }
                    start = i;
                    x = 0;
                    hoch = 0;
                }
                if (c != null) {
                    x += d.width + luecke;
                    hoch = Math.max(hoch, d.height);
                }
            }
            return Math.max(1, zeilen);
        }

        private int hoehe(int w) {
            Insets in = getInsets();
            int x = 0;
            int summe = 0;
            int hoch = 0;
            int zeilen = 0;
            for (Component c : getComponents()) {
                if (!c.isVisible()) {
                    continue;
                }
                Dimension d = c.getPreferredSize();
                if (x > 0 && x + d.width > w) {
                    summe += hoch;
                    zeilen++;
                    x = 0;
                    hoch = 0;
                }
                x += d.width + luecke;
                hoch = Math.max(hoch, d.height);
            }
            summe += hoch;
            zeilen++;
            return in.top + in.bottom + summe + (zeilen - 1) * zeilenluecke;
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            int w = breite();
            Insets in = getInsets();
            int breit = in.left + in.right;
            for (Component c : getComponents()) {
                if (c.isVisible()) {
                    breit += c.getPreferredSize().width + luecke;
                }
            }
            return new Dimension(Math.min(breit, w + in.left + in.right), hoehe(w));
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            Insets in = getInsets();
            return new Dimension(in.left + in.right + 120, hoehe(breite()));
        }

        @Override
        public void layoutContainer(Container parent) {
            lauf(breite(), true);
        }
    }
}
