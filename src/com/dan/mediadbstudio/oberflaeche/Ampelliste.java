package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;

/**
 * Liste von Prüfpunkten mit Ampelpunkt, Name, Bewertung und Hinweis – für den
 * Umgebungscheck der Startübersicht. Der Hinweis erscheint als Tooltip, wenn er
 * nicht ganz in die Zeile passt.
 */
public class Ampelliste extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int ZEILE = 30;

    /** Ein Prüfpunkt. */
    public record Punkt(String name, Ampel ampel, String hinweis) {
    }

    private List<Punkt> punkte = new ArrayList<>();

    public Ampelliste() {
        setOpaque(false);
        setToolTipText("");
    }

    public void setzePunkte(List<Punkt> neu) {
        punkte = new ArrayList<>(neu);
        revalidate();
        repaint();
    }

    public List<Punkt> punkte() {
        return Collections.unmodifiableList(punkte);
    }

    /** Die schlechteste Bewertung der Liste (OK, wenn leer). */
    public Ampel gesamt() {
        Ampel a = Ampel.OK;
        for (Punkt p : punkte) {
            a = Ampel.schlechter(a, p.ampel());
        }
        return a;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(420, Math.max(ZEILE, punkte.size() * ZEILE + 4));
    }

    @Override
    public String getToolTipText(java.awt.event.MouseEvent e) {
        int i = e.getY() / ZEILE;
        return i >= 0 && i < punkte.size() ? punkte.get(i).name() + ": " + punkte.get(i).hinweis() : null;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            Font f = Look.schrift(FFontRole.BODY);
            Font fett = f.deriveFont(Font.BOLD);
            Font klein = Look.schrift(FFontRole.CAPTION);
            int nameB = Math.min(230, w / 3);
            int ampelB = 74;
            for (int i = 0; i < punkte.size(); i++) {
                Punkt p = punkte.get(i);
                int y = i * ZEILE;
                if (i % 2 == 1) {
                    g2.setColor(FColors.withAlpha(Look.rand(), 14));
                    g2.fillRoundRect(0, y + 1, w, ZEILE - 2, 10, 10);
                }
                int mitte = y + ZEILE / 2;
                g2.setColor(FColors.withAlpha(p.ampel().farbe(), 60));
                g2.fillOval(8, mitte - 7, 14, 14);
                g2.setColor(p.ampel().farbe());
                g2.fillOval(11, mitte - 4, 8, 8);
                g2.setFont(fett);
                FontMetrics fm = g2.getFontMetrics();
                int basis = mitte + (fm.getAscent() - fm.getDescent()) / 2;
                g2.setColor(Look.text());
                g2.drawString(kuerzen(p.name(), fm, nameB - 36), 30, basis);
                g2.setFont(klein);
                g2.setColor(p.ampel().farbe());
                g2.drawString(p.ampel().text().toUpperCase(java.util.Locale.GERMANY), nameB, basis);
                g2.setFont(f);
                g2.setColor(Look.leise());
                g2.drawString(kuerzen(p.hinweis(), g2.getFontMetrics(), w - nameB - ampelB - 8), nameB + ampelB, basis);
            }
        } finally {
            g2.dispose();
        }
    }

    private static String kuerzen(String s, FontMetrics fm, int breite) {
        if (s == null) {
            return "";
        }
        if (fm.stringWidth(s) <= breite) {
            return s;
        }
        String t = s;
        while (t.length() > 1 && fm.stringWidth(t + "…") > breite) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
    }
}
