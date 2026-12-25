package com.dan.mediadbstudio.betrachter.dokument;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.geom.Rectangle2D;
import javax.swing.JComponent;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

/**
 * Hält einen Treffer im sichtbaren Teil einer gerollten Fläche, auch in einer schmalen Spalte.
 * <p>
 * Einmal rollen genügt nicht: Die Schreibmarke eines Textes rollt nach {@code setCaretPosition} von sich aus zu ihrer
 * Stelle, aber erst mit dem nächsten Ereignis, und in einem eben geöffneten Dokument verschiebt sich danach noch die
 * Teilung zur Seitenleiste. Darum wird sofort gerollt, mit dem nächsten Ereignis noch einmal, und wieder, sobald sich
 * die Größe des Ausschnitts ändert – es sei denn, jemand hat inzwischen selbst gerollt.
 */
public final class Rollen {

    private static final int RAND_X = 40;
    private static final int RAND_Y = 60;

    private Rollen() {
    }

    /** Hält die Zeichen {@code [von, bis)} im Bild; reicht der Platz nicht, den Anfang. */
    static void halte(JTextComponent c, int von, int bis) {
        halte(c, () -> {
            try {
                Rectangle2D a = c.modelToView2D(von);
                Rectangle2D e = c.modelToView2D(bis);
                if (a != null && e != null) {
                    // über einen Zeilenwechsel hinweg zählt die erste Zeile
                    int w = a.getY() == e.getY() ? (int) Math.ceil(e.getX() - a.getX()) : 1;
                    zeige(c, new Rectangle((int) a.getX(), (int) a.getY(), Math.max(1, w), (int) Math.ceil(a.getHeight())));
                }
            } catch (BadLocationException x) {
                // der Text ist inzwischen ein anderer
            }
        });
    }

    /**
     * Rollt das Rechteck mit etwas Rand ins Bild. Der Rand schrumpft mit dem Platz: Von einem Rechteck, das nicht
     * hineinpasst, zeigt {@code scrollRectToVisible} nur irgendeinen Teil.
     */
    public static void zeige(JComponent c, Rectangle r) {
        Rectangle v = c.getVisibleRect();
        if (v.width <= 0 || v.height <= 0) {
            // noch nicht ausgelegt
            return;
        }
        int rx = Math.max(0, Math.min(RAND_X, (v.width - r.width) / 2 - 1));
        int ry = Math.max(0, Math.min(RAND_Y, (v.height - r.height) / 2 - 1));
        c.scrollRectToVisible(new Rectangle(r.x - rx, r.y - ry, Math.min(v.width, r.width + 2 * rx), Math.min(v.height, r.height
                + 2 * ry)));
    }

    /** Führt {@code rollen} jetzt, gleich danach und bei jeder neuen Größe des Ausschnitts aus. */
    public static void halte(JComponent c, Runnable rollen) {
        Halter h = (Halter) c.getClientProperty(Halter.class);
        if (h == null) {
            h = new Halter(c);
            c.putClientProperty(Halter.class, h);
        }
        h.setze(rollen);
    }

    /** Kein Treffer mehr: Der Ausschnitt bleibt, wo er ist. */
    public static void lasse(JComponent c) {
        if (c.getClientProperty(Halter.class) instanceof Halter h) {
            h.rollen = null;
        }
    }

    private static final class Halter extends ComponentAdapter {

        private final JComponent c;
        private JViewport ausschnitt;
        private Runnable rollen;
        /** Wohin zuletzt gerollt wurde. */
        private Point dort = new Point();

        Halter(JComponent c) {
            this.c = c;
        }

        void setze(Runnable r) {
            rollen = r;
            JViewport v = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, c);
            if (v != ausschnitt) {
                if (ausschnitt != null) {
                    ausschnitt.removeComponentListener(this);
                }
                ausschnitt = v;
                if (v != null) {
                    v.addComponentListener(this);
                }
            }
            rolle();
            nochmal();
        }

        private void rolle() {
            rollen.run();
            if (ausschnitt != null) {
                dort = ausschnitt.getViewPosition();
            }
        }

        private void nochmal() {
            Runnable r = rollen;
            SwingUtilities.invokeLater(() -> {
                if (r == rollen) {
                    rolle();
                }
            });
        }

        @Override
        public void componentResized(ComponentEvent e) {
            if (rollen != null && unberuehrt()) {
                nochmal();
            }
        }

        /** Steht der Ausschnitt noch dort, oder nur so weit daneben, wie ihn seine neue Größe drängt? */
        private boolean unberuehrt() {
            Point p = ausschnitt.getViewPosition();
            int x = Math.min(dort.x, Math.max(0, c.getWidth() - ausschnitt.getWidth()));
            int y = Math.min(dort.y, Math.max(0, c.getHeight() - ausschnitt.getHeight()));
            return p.equals(dort) || p.x == x && p.y == y;
        }
    }
}
