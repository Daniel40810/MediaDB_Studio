package com.dan.mediadbstudio.dashboard;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import javax.swing.JComponent;

/**
 * Eine Kachel der Übersicht: ein Thema des Dashboards mit seiner wichtigsten Zahl, einem Streifen der Anteile und
 * bis zu drei Zeilen. Ein Klick öffnet die Ansicht. In den Kacheln stehen Zahlen und keine Diagramme: Unter 300
 * Pixeln sind die Diagramme aus FStyle nicht mehr zu lesen (Befund J0 in ORD_Studio). Kopie aus ORD_Studio.
 */
public final class Themenkachel extends JComponent {

    private static final long serialVersionUID = 1L;

    /** Ein Stück des Streifens. */
    public record Anteil(Color farbe, long wert) {
    }

    private final transient FIcon glyphe;
    private final String titel;
    private String zahl = "–";
    private String einheit = "";
    private transient List<String> zeilen = List.of();
    private transient List<Anteil> anteile = List.of();
    private boolean maus;
    private transient Runnable aktion;
    private String hinweis;

    public Themenkachel(FIcon glyphe, String titel) {
        this.glyphe = glyphe;
        this.titel = titel;
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                maus = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                maus = false;
                repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                klicken();
            }
        });
    }

    public void beiKlick(Runnable r) {
        aktion = r;
        setCursor(r == null ? null : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public void klicken() {
        if (aktion != null) {
            aktion.run();
        }
    }

    public void setzen(String zahl, String einheit, List<String> zeilen, List<Anteil> anteile) {
        this.zahl = zahl == null ? "–" : zahl;
        this.einheit = einheit == null ? "" : einheit;
        this.zeilen = List.copyOf(zeilen);
        this.anteile = List.copyOf(anteile);
        repaint();
    }

    public String titel() {
        return titel;
    }

    /** Was ein Klick tut; steht im Tooltip unter den Zeilen, die in einer schmalen Kachel gekürzt sind. */
    public void hinweis(String h) {
        hinweis = h;
        setToolTipText(h);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        if (zeilen.isEmpty()) {
            return hinweis;
        }
        StringBuilder s = new StringBuilder("<html>");
        for (String z : zeilen) {
            s.append(z.replace("&", "&amp;").replace("<", "&lt;")).append("<br>");
        }
        return s.append(hinweis == null ? "" : "<i>" + hinweis + "</i>").append("</html>").toString();
    }

    /** Zahl mit Einheit, wie sie dasteht. */
    public String zahl() {
        return einheit.isEmpty() ? zahl : zahl + " " + einheit;
    }

    public List<String> zeilen() {
        return zeilen;
    }

    public List<Anteil> anteile() {
        return anteile;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(300, 168);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D r = new RoundRectangle2D.Float(1, 1, w - 3, h - 4, 18, 18);
            g2.setColor(FColors.withAlpha(Color.BLACK, 40));
            g2.fill(new RoundRectangle2D.Float(2, 4, w - 3, h - 4, 18, 18));
            float glanz = maus && aktion != null ? 0.16f : 0.08f;
            g2.setPaint(new GradientPaint(0, 0, FColors.blend(Look.flaeche(), Look.primaer(), glanz), 0, h, Look.flaeche()));
            g2.fill(r);
            g2.setColor(FColors.withAlpha(maus && aktion != null ? Look.primaer() : Look.rand(), 90));
            g2.draw(r);
            int x = 18;
            if (glyphe != null) {
                Graphics2D gi = (Graphics2D) g2.create();
                gi.translate(x, 15);
                glyphe.paintGlyph(gi, 22);
                gi.dispose();
            }
            g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 12f));
            g2.setColor(Look.gold());
            g2.drawString(titel.toUpperCase(java.util.Locale.GERMANY), x + 30, 31);
            Font gross = Look.schrift(FFontRole.DISPLAY).deriveFont(32f);
            g2.setFont(gross);
            g2.setColor(Look.text());
            FontMetrics fg = g2.getFontMetrics();
            g2.drawString(zahl, x, 74);
            if (!einheit.isEmpty()) {
                int xe = x + fg.stringWidth(zahl) + 8;
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(13f));
                g2.setColor(Look.leise());
                g2.drawString(einheit, xe, 74);
            }
            int y = 88;
            long summe = anteile.stream().mapToLong(Anteil::wert).sum();
            if (summe > 0) {
                double breite = w - 2.0 * x;
                double xa = x;
                java.awt.Shape alt = g2.getClip();
                g2.clip(new RoundRectangle2D.Double(x, y, breite, 8, 8, 8));
                for (Anteil a : anteile) {
                    double b = a.wert() * breite / summe;
                    g2.setColor(a.farbe());
                    g2.fill(new java.awt.geom.Rectangle2D.Double(xa, y, b + 0.5, 8));
                    xa += b;
                }
                g2.setClip(alt);
            }
            y += 28;
            g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(12.5f));
            FontMetrics fm = g2.getFontMetrics();
            for (int i = 0; i < zeilen.size() && y < h - 10; i++) {
                g2.setColor(i == 0 ? Look.text() : Look.leise());
                g2.drawString(Querbalken.kuerzen(fm, zeilen.get(i), w - 2 * x), x, y);
                y += 19;
            }
        } finally {
            g2.dispose();
        }
    }
}
