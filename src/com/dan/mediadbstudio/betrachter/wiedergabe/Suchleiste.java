package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import javax.swing.JComponent;
import javax.swing.Timer;
import javax.swing.ToolTipManager;

/**
 * Flache Schiebeleiste für die Stelle im Medium und für die Lautstärke (Entscheidung 9 zu Stufe D) – nach
 * {@code FSeekBar} aus FMediaPlayer, als Kopie: die Farben kommen aus dem Thema, dazu Striche für Sprungmarken
 * (Entscheidung 10, gefüllt ab D3), ein Hinweis mit dem Wert unter dem Mauszeiger und ein Zustand „nicht
 * verfügbar“. {@link #setzeAnteil} setzt den Wert still; die Maus meldet an die {@link Beobachter}.
 */
public final class Suchleiste extends JComponent {

    private static final long serialVersionUID = 1L;

    /** Erfährt, wohin die Maus den Wert zieht. */
    public interface Beobachter {

        /**
         * @param anteil 0 bis 1
         * @param zieht  {@code true} während des Ziehens, {@code false} beim Loslassen
         */
        void gesetzt(double anteil, boolean zieht);
    }

    private double anteil;
    private boolean zieht;
    private boolean drueber;
    private double scheinP;
    private int dicke = 6;
    private double[] marken = new double[0];
    private final Timer takt;
    private final transient List<Beobachter> beobachter = new ArrayList<>();
    private transient DoubleFunction<String> hinweis;

    public Suchleiste() {
        setOpaque(false);
        setFocusable(false);
        setPreferredSize(new Dimension(220, 22));
        setMinimumSize(new Dimension(60, 18));
        takt = new Timer(16, e -> schritt());
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled() && e.getButton() == MouseEvent.BUTTON1) {
                    zieht = true;
                    von(e, true);
                    laufen();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (zieht) {
                    zieht = false;
                    von(e, false);
                    laufen();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (zieht) {
                    von(e, true);
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                drueber = true;
                laufen();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                drueber = false;
                laufen();
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
    }

    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    /** Was der Hinweis unter dem Mauszeiger zeigt, je Anteil – etwa die Zeit an dieser Stelle. */
    public void setzeHinweis(DoubleFunction<String> h) {
        hinweis = h;
        if (h == null) {
            ToolTipManager.sharedInstance().unregisterComponent(this);
        } else {
            ToolTipManager.sharedInstance().registerComponent(this);
        }
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        return hinweis == null || !isEnabled() ? null : hinweis.apply(anteilBei(e.getX()));
    }

    @Override
    public java.awt.Point getToolTipLocation(MouseEvent e) {
        return hinweis == null ? null : new java.awt.Point(e.getX() + 10, -22);
    }

    public double anteil() {
        return anteil;
    }

    /** Setzt den Wert still – für den Stand des Abspielers. Während die Maus zieht, bleibt ihr Wert stehen. */
    public void setzeAnteil(double a) {
        if (!zieht) {
            double neu = Math.max(0, Math.min(1, a));
            if (neu != anteil) {
                anteil = neu;
                repaint();
            }
        }
    }

    /** Zieht die Maus gerade? */
    public boolean zieht() {
        return zieht;
    }

    /** Setzt den Wert, als hätte die Maus ihn gesetzt – für die Prüfklassen. */
    public void setze(double a) {
        if (isEnabled()) {
            anteil = Math.max(0, Math.min(1, a));
            repaint();
            melde(false);
        }
    }

    /** Striche auf der Leiste, als Anteile von 0 bis 1 – die Sprungmarken. */
    public void setzeMarken(double[] m) {
        marken = m == null ? new double[0] : m.clone();
        repaint();
    }

    public double[] marken() {
        return marken.clone();
    }

    public void setzeDicke(int d) {
        dicke = Math.max(3, d);
        repaint();
    }

    @Override
    public void setEnabled(boolean an) {
        super.setEnabled(an);
        setCursor(Cursor.getPredefinedCursor(an ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        if (!an) {
            zieht = false;
        }
        repaint();
    }

    @Override
    public void removeNotify() {
        takt.stop();
        super.removeNotify();
    }

    private int rand() {
        return 11;
    }

    private double anteilBei(int x) {
        double w = Math.max(1, getWidth() - 2.0 * rand());
        return Math.max(0, Math.min(1, (x - rand()) / w));
    }

    private void von(MouseEvent e, boolean ziehtNoch) {
        anteil = anteilBei(e.getX());
        repaint();
        melde(ziehtNoch);
    }

    private void melde(boolean ziehtNoch) {
        for (Beobachter b : new ArrayList<>(beobachter)) {
            b.gesetzt(anteil, ziehtNoch);
        }
    }

    private void schritt() {
        double ziel = (drueber || zieht) && isEnabled() ? 1 : 0;
        scheinP += (ziel - scheinP) * 0.22;
        if (Math.abs(ziel - scheinP) < 0.004) {
            scheinP = ziel;
            takt.stop();
        }
        repaint();
    }

    private void laufen() {
        if (!takt.isRunning()) {
            takt.start();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            boolean an = isEnabled();
            int h = getHeight();
            int tx = rand();
            int tw = Math.max(1, getWidth() - 2 * rand());
            int ty = (h - dicke) / 2;
            RoundRectangle2D bahn = new RoundRectangle2D.Double(tx, ty, tw, dicke, dicke, dicke);
            g2.setColor(Look.alpha(Look.leise(), an ? 55 : 28));
            g2.fill(bahn);
            double fw = tw * anteil;
            Color a = Look.akzent();
            Color p = Look.primaer();
            if (fw > 0.5 && an) {
                g2.setPaint(new GradientPaint(tx, 0, a, tx + tw, 0, p));
                g2.fill(new RoundRectangle2D.Double(tx, ty, Math.max(dicke, fw), dicke, dicke, dicke));
            }
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(Look.alpha(Look.rand(), an ? 90 : 40));
            g2.draw(bahn);
            // Sprungmarken: kurze Striche über der Bahn
            g2.setColor(Look.alpha(Look.gold(), an ? 220 : 90));
            for (double m : marken) {
                if (m > 0.002 && m < 0.998) {
                    double mx = tx + tw * m;
                    g2.fill(new RoundRectangle2D.Double(mx - 1, ty - 3, 2, dicke + 6.0, 2, 2));
                }
            }
            if (an) {
                double kr = 5.5 + 2.5 * scheinP;
                double kx = tx + fw;
                double ky = h / 2.0;
                if (scheinP > 0.01) {
                    double gr = kr + 4 * scheinP;
                    g2.setColor(Look.alpha(p, (int) Math.round(90 * scheinP)));
                    g2.fill(new Ellipse2D.Double(kx - gr, ky - gr, gr * 2, gr * 2));
                }
                g2.setPaint(new GradientPaint(0, (float) (ky - kr), Symbolknopf.misch(Look.text(), Color.WHITE, 0.5), 0,
                        (float) (ky + kr), Symbolknopf.misch(Look.text(), p, 0.55)));
                g2.fill(new Ellipse2D.Double(kx - kr, ky - kr, kr * 2, kr * 2));
                g2.setStroke(new BasicStroke(1.2f));
                g2.setColor(Look.alpha(Look.grund(), 150));
                g2.draw(new Ellipse2D.Double(kx - kr, ky - kr, kr * 2, kr * 2));
            }
        } finally {
            g2.dispose();
        }
    }
}
