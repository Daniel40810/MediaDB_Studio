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
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Runder Knopf der Bedienleiste mit gemaltem Symbol (Entscheidung 9 zu Stufe D) – nach {@code FIconButton} aus
 * FMediaPlayer, als Kopie: die Farben kommen aus dem Thema des Studios statt aus festen Werten, dazu die Symbole
 * für ∓5 Sekunden und Vollbild und ein Zustand „nicht verfügbar“. Darüberfahren und Drücken laufen weich über einen
 * Takt von 16 ms, der nur läuft, solange sich etwas bewegt.
 */
public final class Symbolknopf extends JComponent {

    private static final long serialVersionUID = 1L;

    /** Was auf dem Knopf zu sehen ist. */
    public enum Symbol {
        SPIELEN, PAUSE, STOPP, ZURUECK, VOR, KAPITEL_ZURUECK, KAPITEL_VOR, LAUT, STUMM, VOLLBILD, VOLLBILD_AUS,
        /** Die Untertitelzeile: ein Rahmen mit zwei Zeilen. */
        UNTERTITEL,
        /** Die Listen der Sprungmarken. */
        LISTE,
        /** Das Standbild: eine Kamera. */
        KAMERA
    }

    private Symbol symbol;
    private boolean betont;
    private boolean an;
    private boolean drueber;
    private boolean gedrueckt;
    private boolean scharf;
    private double drueberP;
    private double druckP;
    private final Timer takt;
    private final transient List<Runnable> beobachter = new ArrayList<>();

    public Symbolknopf(Symbol symbol, String hinweis) {
        this.symbol = symbol;
        setOpaque(false);
        setFocusable(false);
        setPreferredSize(new Dimension(36, 36));
        setMinimumSize(new Dimension(24, 24));
        setToolTipText(hinweis);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        takt = new Timer(16, e -> schritt());
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                drueber = true;
                laufen();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                drueber = false;
                scharf = false;
                gedrueckt = false;
                laufen();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled() && e.getButton() == MouseEvent.BUTTON1) {
                    gedrueckt = true;
                    scharf = true;
                    laufen();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                gedrueckt = false;
                boolean aus = scharf && isEnabled() && contains(e.getPoint());
                scharf = false;
                laufen();
                if (aus) {
                    druecken();
                }
            }
        });
    }

    public void beobachten(Runnable r) {
        beobachter.add(r);
    }

    /** Löst den Knopf aus, wie ein Klick – auch für die Tasten; nicht verfügbar geschieht nichts. */
    public void druecken() {
        if (isEnabled()) {
            for (Runnable r : new ArrayList<>(beobachter)) {
                r.run();
            }
        }
    }

    public Symbol symbol() {
        return symbol;
    }

    public void setzeSymbol(Symbol s) {
        if (s != symbol) {
            symbol = s;
            repaint();
        }
    }

    /** Zeigt einen Schalter als eingeschaltet: Rand und Symbol in der Farbe des Themas. */
    public void setzeAn(boolean ja) {
        if (an != ja) {
            an = ja;
            repaint();
        }
    }

    public boolean an() {
        return an;
    }

    /** Hebt den Knopf hervor (Wiedergabe). */
    public void betonen(boolean ja) {
        betont = ja;
        repaint();
    }

    @Override
    public void setEnabled(boolean an) {
        super.setEnabled(an);
        setCursor(Cursor.getPredefinedCursor(an ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    @Override
    public void removeNotify() {
        takt.stop();
        super.removeNotify();
    }

    private void schritt() {
        double dz = drueber && isEnabled() ? 1 : 0;
        double pz = gedrueckt ? 1 : 0;
        drueberP += (dz - drueberP) * 0.25;
        druckP += (pz - druckP) * 0.25;
        if (Math.abs(dz - drueberP) < 0.004 && Math.abs(pz - druckP) < 0.004) {
            drueberP = dz;
            druckP = pz;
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
            int w = getWidth();
            int h = getHeight();
            int d = Math.min(w, h) - 6;
            int x = (w - d) / 2;
            int y = (h - d) / 2 + (int) Math.round(druckP * 1.5);
            Color haupt = Look.primaer();

            double schein = an ? Math.max(drueberP, betont ? 0.3 : 0) : 0;
            if (schein > 0.01) {
                Color c = druckP > 0.5 ? Look.akzent() : haupt;
                int r = (int) Math.round(schein * 3);
                g2.setColor(Look.alpha(c, (int) Math.round(90 * schein)));
                g2.fill(new Ellipse2D.Double(x - r, y - r, d + 2.0 * r, d + 2.0 * r));
            }
            Ellipse2D form = new Ellipse2D.Double(x, y, d, d);
            Color oben = misch(Look.flaeche(), Look.text(), 0.10);
            Color unten = misch(Look.flaeche(), Look.grund(), 0.55);
            if (betont && an) {
                oben = misch(oben, haupt, 0.45);
                unten = misch(unten, haupt, 0.25);
            }
            g2.setPaint(new GradientPaint(0, y, oben, 0, y + d, unten));
            g2.fill(form);
            Area glanz = new Area(form);
            glanz.intersect(new Area(new RoundRectangle2D.Double(x, y, d, d * 0.5, d, d)));
            g2.setColor(new Color(255, 255, 255, an ? (int) Math.round(16 + 22 * drueberP) : 8));
            g2.fill(glanz);
            g2.setStroke(new BasicStroke(1.2f));
            g2.setColor(this.an && an ? haupt : Look.alpha(Look.rand(), an ? (betont ? 200 : 140) : 60));
            g2.draw(form);
            male(g2, x + d / 2.0, y + d / 2.0, d * 0.40, !an ? Look.alpha(Look.leise(), 110) : this.an
                    ? misch(Look.text(), haupt, 0.55) : Look.text());
        } finally {
            g2.dispose();
        }
    }

    private void male(Graphics2D g2, double cx, double cy, double s, Color c) {
        g2.setColor(c);
        g2.setStroke(new BasicStroke((float) Math.max(1.6, s * 0.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (symbol) {
            case SPIELEN: {
                double r = s * 0.92;
                g2.fill(dreieck(cx - r * 0.5, cx + r * 0.72, cy, r * 0.62));
                break;
            }
            case PAUSE: {
                double bw = s * 0.34;
                double bh = s * 1.3;
                double luecke = s * 0.36;
                g2.fill(new RoundRectangle2D.Double(cx - luecke - bw, cy - bh / 2, bw, bh, bw * 0.5, bw * 0.5));
                g2.fill(new RoundRectangle2D.Double(cx + luecke, cy - bh / 2, bw, bh, bw * 0.5, bw * 0.5));
                break;
            }
            case STOPP: {
                double q = s * 1.1;
                g2.fill(new RoundRectangle2D.Double(cx - q / 2, cy - q / 2, q, q, q * 0.22, q * 0.22));
                break;
            }
            case ZURUECK: {
                double r = s * 0.62;
                g2.fill(dreieck(cx + r * 0.05, cx - r * 1.05, cy, r * 0.85));
                g2.fill(dreieck(cx + r * 1.1, cx, cy, r * 0.85));
                break;
            }
            case VOR: {
                double r = s * 0.62;
                g2.fill(dreieck(cx - r * 0.05, cx + r * 1.05, cy, r * 0.85));
                g2.fill(dreieck(cx - r * 1.1, cx, cy, r * 0.85));
                break;
            }
            case KAPITEL_ZURUECK: {
                double r = s * 0.78;
                g2.fill(dreieck(cx + r * 0.6, cx - r * 0.3, cy, r * 0.7));
                g2.fill(new RoundRectangle2D.Double(cx - r * 0.75, cy - r * 0.7, s * 0.24, r * 1.4, 2, 2));
                break;
            }
            case KAPITEL_VOR: {
                double r = s * 0.78;
                g2.fill(dreieck(cx - r * 0.6, cx + r * 0.3, cy, r * 0.7));
                g2.fill(new RoundRectangle2D.Double(cx + r * 0.75 - s * 0.24, cy - r * 0.7, s * 0.24, r * 1.4, 2, 2));
                break;
            }
            case LAUT:
            case STUMM: {
                double bx = cx - s * 0.95;
                Path2D p = new Path2D.Double();
                p.moveTo(bx, cy - s * 0.35);
                p.lineTo(bx + s * 0.45, cy - s * 0.35);
                p.lineTo(bx + s * 0.95, cy - s * 0.8);
                p.lineTo(bx + s * 0.95, cy + s * 0.8);
                p.lineTo(bx + s * 0.45, cy + s * 0.35);
                p.lineTo(bx, cy + s * 0.35);
                p.closePath();
                g2.fill(p);
                if (symbol == Symbol.LAUT) {
                    g2.setStroke(new BasicStroke((float) Math.max(1.4, s * 0.16), BasicStroke.CAP_ROUND,
                            BasicStroke.JOIN_ROUND));
                    for (int i = 1; i <= 2; i++) {
                        double rr = s * (0.35 + i * 0.42);
                        g2.draw(new Arc2D.Double(cx + s * 0.1 - rr, cy - rr, rr * 2, rr * 2, -45, 90, Arc2D.OPEN));
                    }
                } else {
                    double mx = cx + s * 0.6;
                    g2.draw(new Line2D.Double(mx - s * 0.3, cy - s * 0.3, mx + s * 0.3, cy + s * 0.3));
                    g2.draw(new Line2D.Double(mx + s * 0.3, cy - s * 0.3, mx - s * 0.3, cy + s * 0.3));
                }
                break;
            }
            case VOLLBILD:
            case VOLLBILD_AUS: {
                // vier Winkel: nach außen offen für „Vollbild“, nach innen für „zurück“
                double a = s * 0.85;
                double l = s * 0.5;
                boolean aus = symbol == Symbol.VOLLBILD_AUS;
                for (int ix = -1; ix <= 1; ix += 2) {
                    for (int iy = -1; iy <= 1; iy += 2) {
                        double ex = cx + ix * (aus ? a - l : a);
                        double ey = cy + iy * (aus ? a - l : a);
                        double rx = aus ? ix : -ix;
                        double ry = aus ? iy : -iy;
                        g2.draw(new Line2D.Double(ex, ey, ex + rx * l, ey));
                        g2.draw(new Line2D.Double(ex, ey, ex, ey + ry * l));
                    }
                }
                break;
            }
            case UNTERTITEL: {
                double b = s * 1.75;
                double h = s * 1.3;
                g2.setStroke(new BasicStroke((float) Math.max(1.3, s * 0.15), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                g2.draw(new RoundRectangle2D.Double(cx - b / 2, cy - h / 2, b, h, s * 0.4, s * 0.4));
                g2.draw(new Line2D.Double(cx - b * 0.28, cy - h * 0.02, cx + b * 0.28, cy - h * 0.02));
                g2.draw(new Line2D.Double(cx - b * 0.16, cy + h * 0.24, cx + b * 0.16, cy + h * 0.24));
                break;
            }
            case LISTE: {
                double b = s * 1.5;
                for (int i = -1; i <= 1; i++) {
                    double yy = cy + i * s * 0.6;
                    g2.fill(new Ellipse2D.Double(cx - b / 2, yy - s * 0.11, s * 0.22, s * 0.22));
                    g2.fill(new RoundRectangle2D.Double(cx - b / 2 + s * 0.42, yy - s * 0.09, b - s * 0.42, s * 0.18, 3,
                            3));
                }
                break;
            }
            case KAMERA: {
                double b = s * 1.8;
                double h = s * 1.2;
                g2.setStroke(new BasicStroke((float) Math.max(1.3, s * 0.15), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                g2.draw(new RoundRectangle2D.Double(cx - b / 2, cy - h / 2 + s * 0.12, b, h, s * 0.35, s * 0.35));
                g2.fill(new RoundRectangle2D.Double(cx - s * 0.38, cy - h / 2 - s * 0.16, s * 0.76, s * 0.34, 2, 2));
                g2.draw(new Ellipse2D.Double(cx - s * 0.34, cy - s * 0.22, s * 0.68, s * 0.68));
                break;
            }
            default:
        }
    }

    /** Ein Dreieck mit der Grundseite bei {@code xFuss} und der Spitze bei {@code xSpitze}. */
    private static Path2D dreieck(double xFuss, double xSpitze, double cy, double halb) {
        Path2D p = new Path2D.Double();
        p.moveTo(xFuss, cy - halb);
        p.lineTo(xFuss, cy + halb);
        p.lineTo(xSpitze, cy);
        p.closePath();
        return p;
    }

    static Color misch(Color a, Color b, double t) {
        double u = Math.max(0, Math.min(1, t));
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * u), (int) Math.round(a.getGreen()
                + (b.getGreen() - a.getGreen()) * u), (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * u));
    }
}
