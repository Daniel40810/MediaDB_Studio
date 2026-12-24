package com.dan.mediadbstudio.oberflaeche;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Kennzahl-Karte (nach {@code FStatCard} aus CTX_Studio): Glyphe, Überschrift,
 * große Zahl, Untertitel; die Zahl zählt beim Setzen hoch.
 */
public class Kennzahl extends JComponent {

    private static final long serialVersionUID = 1L;

    private final FIcon glyphe;
    private final String ueberschrift;
    private String untertitel = "";
    private String text;
    private double wert;
    private double gezeigt;
    private Color akzent;
    private boolean kompakt;
    private boolean mini;
    private String kurztitel;
    private final Timer zaehler;
    private transient Runnable aktion;
    private transient java.awt.event.MouseListener klicker;

    public Kennzahl(FIcon glyphe, String ueberschrift) {
        this.glyphe = glyphe;
        this.ueberschrift = ueberschrift;
        setOpaque(false);
        zaehler = new Timer(16, e -> {
            gezeigt += (wert - gezeigt) * 0.18;
            if (Math.abs(wert - gezeigt) < 0.5) {
                gezeigt = wert;
                ((Timer) e.getSource()).stop();
            }
            repaint();
        });
    }

    /** Setzt die Zahl; sie zählt vom bisherigen Wert aus hoch. */
    public void setzeWert(long w) {
        text = null;
        wert = w;
        if (!zaehler.isRunning()) {
            zaehler.start();
        }
    }

    /** Setzt einen Text statt einer Zahl (etwa „132,7 MB“ oder „–“). */
    public void setzeText(String t) {
        text = t;
        zaehler.stop();
        repaint();
    }

    public void setzeUntertitel(String u) {
        untertitel = u == null ? "" : u;
        repaint();
    }

    /** Akzentfarbe des Streifens; {@code null} = Primärfarbe des Themas. */
    public void setzeAkzent(Color c) {
        akzent = c;
        repaint();
    }

    /** Die gesetzte Akzentfarbe oder {@code null} (für Prüfklassen). */
    public Color akzent() {
        return akzent;
    }

    /**
     * Kompakt: 64 statt 96 Pixel hoch, kleinere Zahl und Glyphe (seit D2 im Lade-Leitstand, wo die
     * Höhe für Zeitleiste und Schritte gebraucht wird).
     */
    public void setzeKompakt(boolean k) {
        kompakt = k;
        revalidate();
        repaint();
    }

    public boolean kompakt() {
        return kompakt;
    }

    /**
     * Mini: 46 Pixel hoch, nur Überschrift und Zahl (der Untertitel steht im Tooltip) – für einen
     * schmalen Leitstand, damit alle Karten in eine Reihe passen. Setzt das Layout des Kopfs; die
     * Größe bestimmt es selbst, darum hier kein {@code revalidate}.
     */
    public void setzeMini(boolean m) {
        if (mini != m) {
            mini = m;
            if (m) {
                javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
            } else {
                javax.swing.ToolTipManager.sharedInstance().unregisterComponent(this);
            }
            repaint();
        }
    }

    /** In der Mini-Form steht der Untertitel im Tooltip. */
    @Override
    public String getToolTipText(java.awt.event.MouseEvent e) {
        if (!mini) {
            return super.getToolTipText(e);
        }
        return untertitel.isBlank() ? ueberschrift + ": " + angezeigt() : ueberschrift + ": " + angezeigt() + " · "
                + untertitel;
    }

    public boolean mini() {
        return mini;
    }

    /** Die Überschrift in der Mini-Form, etwa „Warnung“ statt „Mit Warnung“; {@code null}: die Überschrift. */
    public void setzeKurztitel(String k) {
        kurztitel = k;
        repaint();
    }

    /**
     * Macht die Karte zu einem Verweis (seit J1): Hand, Tooltip, und ein Klick führt weiter. Mit {@code null} ist sie
     * wieder nur eine Zahl.
     */
    public void beiKlick(String wohin, Runnable r) {
        if (klicker != null) {
            removeMouseListener(klicker);
            klicker = null;
        }
        aktion = r;
        setCursor(r == null ? null : java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        if (!mini) {
            setToolTipText(r == null ? null : wohin);
        }
        if (r != null) {
            klicker = new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    klicken();
                }
            };
            addMouseListener(klicker);
        }
    }

    /** Wie ein Klick auf die Karte; ohne Ziel geschieht nichts. */
    public void klicken() {
        if (aktion != null) {
            aktion.run();
        }
    }

    public boolean klickbar() {
        return aktion != null;
    }

    /** Was die Karte gerade zeigt (für Prüfklassen). */
    public String angezeigt() {
        return text != null ? text : String.format(Locale.GERMANY, "%,d", Math.round(wert));
    }

    public String untertitel() {
        return untertitel;
    }

    public String ueberschrift() {
        return ueberschrift;
    }

    @Override
    public Dimension getPreferredSize() {
        return mini ? new Dimension(72, 46) : kompakt ? new Dimension(150, 64) : new Dimension(180, 96);
    }

    /** Verkleinert die Schrift, bis {@code s} in {@code breite} passt, höchstens bis {@code min} Punkt. */
    private static Font passend(Graphics2D g2, Font f, String s, int breite, float min) {
        Font x = f;
        while (x.getSize2D() > min && g2.getFontMetrics(x).stringWidth(s) > breite) {
            x = x.deriveFont(x.getSize2D() - 0.5f);
        }
        return x;
    }

    private static String kuerzen(Graphics2D g2, String s, int breite) {
        if (g2.getFontMetrics().stringWidth(s) <= breite) {
            return s;
        }
        String t = s;
        while (t.length() > 1 && g2.getFontMetrics().stringWidth(t + "…") > breite) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D r = new RoundRectangle2D.Float(1, 1, w - 3, h - 4, 16, 16);
            g2.setColor(FColors.withAlpha(Color.BLACK, 40));
            g2.fill(new RoundRectangle2D.Float(2, 4, w - 3, h - 4, 16, 16));
            g2.setPaint(new GradientPaint(0, 0, FColors.blend(Look.flaeche(), Look.primaer(), 0.08f), 0, h,
                    Look.flaeche()));
            g2.fill(r);
            g2.setColor(FColors.withAlpha(Look.rand(), 70));
            g2.draw(r);
            Color a = akzent == null ? Look.primaer() : akzent;
            g2.setPaint(new GradientPaint(0, 10, a, 0, h - 10, FColors.withAlpha(a, 60)));
            if (mini) {
                g2.fill(new RoundRectangle2D.Float(1, 10, 4, h - 22, 4, 4));
                g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 9.5f));
                g2.setColor(Look.leise());
                String t = kurztitel == null ? ueberschrift : kurztitel;
                g2.drawString(kuerzen(g2, t.toUpperCase(Locale.GERMANY), w - 16), 10, 16);
                String v = text != null ? text : String.format(Locale.GERMANY, "%,d", Math.round(gezeigt));
                g2.setFont(passend(g2, Look.schrift(FFontRole.DISPLAY).deriveFont(16f), v, w - 16, 11f));
                g2.setColor(Look.text());
                g2.drawString(v, 10, 36);
                return;
            }
            g2.fill(new RoundRectangle2D.Float(1, 12, 4, h - 28, 4, 4));
            int glyphe0 = kompakt ? 16 : 22;
            int x = kompakt ? 13 : 16;
            if (glyphe != null) {
                Graphics2D gi = (Graphics2D) g2.create();
                gi.translate(w - (kompakt ? 26 : 36), kompakt ? 8 : 12);
                glyphe.paintGlyph(gi, glyphe0);
                gi.dispose();
            }
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD));
            g2.setColor(Look.leise());
            g2.drawString(kuerzen(g2, ueberschrift.toUpperCase(Locale.GERMANY), w - 24 - glyphe0 - 8), x,
                    kompakt ? 18 : 24);
            int platz = w - 28;
            String v = text != null ? text : String.format(Locale.GERMANY, "%,d", Math.round(gezeigt));
            g2.setFont(passend(g2, Look.schrift(FFontRole.DISPLAY).deriveFont(kompakt ? 19f : 26f), v,
                    platz - (kompakt ? 10 : 30), 13f));
            g2.setColor(Look.text());
            g2.drawString(v, x, kompakt ? 42 : 58);
            g2.setFont(passend(g2, Look.schrift(FFontRole.CAPTION), untertitel, platz, 9f));
            g2.setColor(Look.leise());
            g2.drawString(kuerzen(g2, untertitel, platz), x, h - (kompakt ? 9 : 14));
        } finally {
            g2.dispose();
        }
    }
}
