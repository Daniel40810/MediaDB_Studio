package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JComponent;

/**
 * Die Fläche, auf der Film und Ton zu sehen sind (Entscheidung 4 zu Stufe D): Sie malt das Bild, das der
 * {@link Abspieler} liefert, eingepasst und mit schwarzen Rändern – wie jedes andere Bild im Studio, also ohne
 * eigenes Fenster darunter. Ohne Bild (vor dem Start, bei Ton) zeigt sie Titel und Zustand.
 */
public final class Videoflaeche extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final Color SCHWARZ = new Color(6, 8, 12);

    private final transient Abspieler abspieler;
    private final boolean ton;
    private final String titel;
    private final String unterzeile;
    private String fehler;
    private long gemalt;

    Videoflaeche(Abspieler abspieler, boolean ton, String titel, String unterzeile) {
        this.abspieler = abspieler;
        this.ton = ton;
        this.titel = titel == null ? "" : titel;
        this.unterzeile = unterzeile == null ? "" : unterzeile;
        setOpaque(true);
        setFocusable(true);
        setMinimumSize(new Dimension(160, 90));
        setPreferredSize(new Dimension(960, 540));
    }

    void setzeFehler(String text) {
        fehler = text;
        repaint();
    }

    /** Wie oft die Fläche ein Bild des Abspielers gemalt hat. */
    public long gemalt() {
        return gemalt;
    }

    /** Wo das Bild in der Fläche liegt; {@code null} ohne Bild. */
    public Rectangle bildlage() {
        Dimension d = ton ? null : abspieler.bildgroesse();
        if (d == null || getWidth() < 2 || getHeight() < 2) {
            return null;
        }
        double f = Math.min((double) getWidth() / d.width, (double) getHeight() / d.height);
        int b = Math.max(1, (int) Math.round(d.width * f));
        int h = Math.max(1, (int) Math.round(d.height * f));
        return new Rectangle((getWidth() - b) / 2, (getHeight() - h) / 2, b, h);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setColor(SCHWARZ);
            g2.fillRect(0, 0, getWidth(), getHeight());
            Zustand z = abspieler.zustand();
            Rectangle lage = bildlage();
            boolean bild = lage != null;
            if (bild) {
                abspieler.male(g2, lage);
                gemalt++;
            }
            Look.glatt(g2);
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            if (z == Zustand.FEHLER) {
                zeilen(g2, cx, cy, "Die Wiedergabe ist gescheitert", fehler == null ? "" : fehler, Look.fehler());
                return;
            }
            if (ton) {
                scheibe(g2, cx, cy - 34, 44, z == Zustand.SPIELT ? 255 : 170);
                note(g2, cx, cy - 34, 20);
                zeilen(g2, cx, cy + 44, titel, unterzeile.isEmpty() ? zustandstext(z) : unterzeile + " · "
                        + zustandstext(z), Look.text());
                return;
            }
            if (z == Zustand.SPIELT) {
                return;
            }
            if (z == Zustand.LAEDT) {
                if (!bild) {
                    zeilen(g2, cx, cy, "lädt …", "", Look.leise());
                }
                return;
            }
            if (z == Zustand.PAUSE && bild) {
                // in der Pause bleibt das Bild frei: Wer anhält, will es ansehen
                return;
            }
            // noch nicht gestartet, angehalten oder zu Ende: der Knopf in der Mitte
            scheibe(g2, cx, bild ? cy : cy - 34, 40, bild ? 215 : 255);
            dreieck(g2, cx, bild ? cy : cy - 34, 17);
            if (!bild) {
                zeilen(g2, cx, cy + 40, titel, z == Zustand.ENDE ? "zu Ende – Leertaste oder Klick spielt von vorn"
                        : unterzeile.isEmpty() ? "Leertaste oder Klick startet die Wiedergabe" : unterzeile
                        + " · Leertaste oder Klick startet die Wiedergabe", Look.text());
            }
        } finally {
            g2.dispose();
        }
    }

    static String zustandstext(Zustand z) {
        switch (z) {
            case BEREIT:
            case GESTOPPT:
                return "Leertaste oder Klick startet die Wiedergabe";
            case ENDE:
                return "zu Ende – Leertaste oder Klick spielt von vorn";
            default:
                return z.text();
        }
    }

    private void scheibe(Graphics2D g2, int cx, int cy, int r, int deckung) {
        g2.setColor(new Color(10, 14, 20, Math.min(200, deckung)));
        g2.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2.0, r * 2.0));
        g2.setStroke(new BasicStroke(2f));
        g2.setColor(Look.alpha(Look.primaer(), deckung));
        g2.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2.0, r * 2.0));
    }

    private void dreieck(Graphics2D g2, int cx, int cy, int s) {
        Path2D p = new Path2D.Double();
        p.moveTo(cx - s * 0.62, cy - s);
        p.lineTo(cx - s * 0.62, cy + s);
        p.lineTo(cx + s * 1.05, cy);
        p.closePath();
        g2.setColor(new Color(240, 246, 250));
        g2.fill(p);
    }

    private void note(Graphics2D g2, int cx, int cy, int s) {
        g2.setColor(new Color(240, 246, 250));
        double kx = cx - s * 0.55;
        double ky = cy + s * 0.62;
        g2.fill(new Ellipse2D.Double(kx - s * 0.42, ky - s * 0.3, s * 0.84, s * 0.6));
        g2.fill(new RoundRectangle2D.Double(kx + s * 0.28, cy - s * 0.9, s * 0.14, s * 1.55, 2, 2));
        Path2D f = new Path2D.Double();
        f.moveTo(kx + s * 0.28, cy - s * 0.9);
        f.curveTo(kx + s * 0.9, cy - s * 0.8, kx + s * 1.25, cy - s * 0.35, kx + s * 1.05, cy + s * 0.15);
        f.curveTo(kx + s * 1.0, cy - s * 0.25, kx + s * 0.75, cy - s * 0.45, kx + s * 0.28, cy - s * 0.5);
        f.closePath();
        g2.fill(f);
    }

    private void zeilen(Graphics2D g2, int cx, int y, String oben, String unten, Color farbe) {
        Font fo = Look.fuerText(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 17f), oben);
        g2.setFont(fo);
        FontMetrics fm = g2.getFontMetrics();
        String o = gekuerzt(oben, fm, getWidth() - 48);
        g2.setColor(farbe);
        g2.drawString(o, cx - fm.stringWidth(o) / 2, y + fm.getAscent());
        if (!unten.isEmpty()) {
            Font fu = Look.fuerText(Look.schrift(FFontRole.BODY).deriveFont(13.5f), unten);
            g2.setFont(fu);
            FontMetrics fn = g2.getFontMetrics();
            String u = gekuerzt(unten, fn, getWidth() - 48);
            g2.setColor(new Color(170, 182, 196));
            g2.drawString(u, cx - fn.stringWidth(u) / 2, y + fm.getHeight() + 6 + fn.getAscent());
        }
    }

    private static String gekuerzt(String s, FontMetrics fm, int breite) {
        String t = s;
        while (t.length() > 4 && fm.stringWidth(t) > breite) {
            t = t.substring(0, t.length() - 2) + "…";
        }
        return t;
    }
}
