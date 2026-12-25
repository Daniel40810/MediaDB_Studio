package com.dan.mediadbstudio.betrachter;

import com.dan.fbutton.FButton;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Was der Betrachter zeigt, wenn er eine Fassung nicht selbst darstellt (Entscheidung 7 zu Stufe D): eine Karte mit
 * Art, Überschrift und ein paar Zeilen – dazu die Schalter, die trotzdem gehen („Extern öffnen“, „Speichern
 * unter …“). Dieselbe Karte zeigt, dass gerade geholt wird, mit einem Balken für den Fortschritt, und was
 * schiefging.
 */
public final class Kennkarte extends JComponent {

    private static final long serialVersionUID = 1L;

    /** Wofür die Karte steht. */
    public enum Zustand {
        /** Der Inhalt wird gerade geholt oder gelesen. */
        HOLT,
        /** Der Betrachter stellt diese Art nicht dar. */
        HINWEIS,
        /** Holen oder Lesen ist gescheitert. */
        FEHLER
    }

    private final Zustand zustand;
    private final String art;
    private final String titel;
    private final List<String> zeilen = new ArrayList<>();
    private final JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
    private final transient FTheme.ThemeListener themenBeobachter = t -> repaint();
    private double anteil = -1;
    private String stand = "";

    /**
     * @param art    groß über der Karte, z. B. „Film“
     * @param titel  die Überschrift
     * @param zeilen der Text darunter, eine Zeile je Eintrag (lange Zeilen brechen um)
     */
    public Kennkarte(Zustand zustand, String art, String titel, List<String> zeilen, List<FButton> schalter) {
        this.zustand = zustand;
        this.art = art == null ? "" : art;
        this.titel = titel == null ? "" : titel;
        this.zeilen.addAll(zeilen);
        setOpaque(true);
        setLayout(null);
        knoepfe.setOpaque(false);
        for (FButton b : schalter) {
            knoepfe.add(b);
        }
        add(knoepfe);
    }

    public Zustand zustand() {
        return zustand;
    }

    public String art() {
        return art;
    }

    public String titel() {
        return titel;
    }

    public List<String> zeilen() {
        return List.copyOf(zeilen);
    }

    /** Alles, was auf der Karte steht – für Prüfklassen. */
    public String text() {
        return art + " | " + titel + " | " + String.join(" | ", zeilen) + (stand.isEmpty() ? "" : " | " + stand);
    }

    /** Die Beschriftungen der Schalter auf der Karte. */
    public List<String> schalter() {
        List<String> l = new ArrayList<>();
        for (java.awt.Component c : knoepfe.getComponents()) {
            if (c instanceof FButton b) {
                l.add(b.getText());
            }
        }
        return l;
    }

    /**
     * Setzt den Fortschritt beim Holen.
     *
     * @param anteil 0 bis 1; negativ, wenn die Länge nicht bekannt ist
     * @param stand  z. B. „3,2 von 16,9 MB“
     */
    public void fortschritt(double anteil, String stand) {
        this.anteil = anteil;
        this.stand = stand == null ? "" : stand;
        repaint();
    }

    public String stand() {
        return stand;
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(640, 420);
    }

    private int breite() {
        return Math.max(260, Math.min(640, getWidth() - 48));
    }

    @Override
    public void doLayout() {
        Dimension d = knoepfe.getPreferredSize();
        int b = breite();
        int h = hoehe(b);
        int y0 = Math.max(16, (getHeight() - h) / 2);
        knoepfe.setBounds((getWidth() - b) / 2, y0 + h - d.height - 22, b, d.height);
        knoepfe.setVisible(knoepfe.getComponentCount() > 0);
    }

    private Font fArt() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD, 12f);
    }

    private Font fTitel() {
        return Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 18f);
    }

    private Font fText() {
        return Look.schrift(FFontRole.BODY).deriveFont(14f);
    }

    private List<String> umbrochen(int b) {
        FontMetrics fm = getFontMetrics(fText());
        List<String> l = new ArrayList<>();
        for (String z : zeilen) {
            l.addAll(com.dan.mediadbstudio.oberflaeche.Feldliste.umbrechen(fm, z, b - 56));
        }
        return l;
    }

    private int hoehe(int b) {
        int h = 28 + 20 + 8 + 28 + 10 + umbrochen(b).size() * 22;
        if (zustand == Zustand.HOLT) {
            h += 38;
        }
        if (knoepfe.getComponentCount() > 0) {
            h += 18 + knoepfe.getPreferredSize().height;
        }
        return h + 24;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setColor(Look.grund());
            g2.fillRect(0, 0, getWidth(), getHeight());
            int b = breite();
            int h = hoehe(b);
            int x = (getWidth() - b) / 2;
            int y = Math.max(16, (getHeight() - h) / 2);
            RoundRectangle2D form = new RoundRectangle2D.Double(x, y, b, h, 16, 16);
            g2.setColor(Look.flaeche());
            g2.fill(form);
            g2.setColor(zustand == Zustand.FEHLER ? Look.alpha(Look.fehler(), 150) : Look.rand());
            g2.draw(form);

            int tx = x + 28;
            int ty = y + 28;
            g2.setFont(fArt());
            g2.setColor(zustand == Zustand.FEHLER ? Look.fehler() : Look.gold());
            g2.drawString(art.toUpperCase(java.util.Locale.ROOT), tx, ty + 12);
            ty += 20 + 8;
            g2.setFont(Look.fuerText(fTitel(), titel));
            g2.setColor(Look.text());
            String t = titel;
            FontMetrics fm = g2.getFontMetrics();
            while (t.length() > 4 && fm.stringWidth(t) > b - 56) {
                t = t.substring(0, t.length() - 2) + "…";
            }
            g2.drawString(t, tx, ty + 20);
            ty += 28 + 10;
            g2.setColor(Look.leise());
            for (String z : umbrochen(b)) {
                g2.setFont(Look.fuerText(fText(), z));
                g2.drawString(z, tx, ty + 16);
                ty += 22;
            }
            if (zustand == Zustand.HOLT) {
                ty += 12;
                int bw = b - 56;
                g2.setColor(Look.alpha(Look.leise(), 60));
                g2.fill(new RoundRectangle2D.Double(tx, ty, bw, 6, 6, 6));
                g2.setColor(Look.primaer());
                if (anteil >= 0) {
                    g2.fill(new RoundRectangle2D.Double(tx, ty, Math.max(6, bw * Math.min(1, anteil)), 6, 6, 6));
                } else {
                    g2.fill(new RoundRectangle2D.Double(tx + bw * 0.35, ty, bw * 0.3, 6, 6, 6));
                }
                if (!stand.isEmpty()) {
                    g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
                    g2.setColor(Look.leise());
                    g2.drawString(stand, tx, ty + 24);
                }
            }
        } finally {
            g2.dispose();
        }
    }
}
