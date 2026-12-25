package com.dan.mediadbstudio.dashboard;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;

/**
 * Waagerechte Balken mit Namen davor und Zahl dahinter, auf einer gemeinsamen Skala. Für alles, was lange Namen
 * hat oder zugleich Legende ist – {@code FBarChart} steht nur senkrecht und kürzt die Namen (Befund J0 in ORD_Studio).
 * Ein Balken kann einen zweiten, helleren Wert tragen (belegt hinter benutzt). Ein Klick meldet die Zeile. Kopie
 * aus ORD_Studio.
 */
public final class Querbalken extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int RAND = 10;
    private static final int DICKE = 12;

    /**
     * Eine Zeile.
     *
     * @param hell  ein zweiter Wert, hell hinter dem ersten gemalt; 0: keiner
     * @param text  was hinter dem Balken steht
     * @param farbe die Farbe des Balkens und des Punkts vor dem Namen; {@code null}: die Primärfarbe
     * @param tipp  Tooltip oder {@code null}
     */
    public record Zeile(String schluessel, String name, String unter, long wert, long hell, String text, Color farbe,
            String tipp) {

        public Zeile(String schluessel, String name, long wert, String text, Color farbe) {
            this(schluessel, name, null, wert, 0, text, farbe, null);
        }
    }

    private transient List<Zeile> zeilen = List.of();
    private transient Consumer<Zeile> beiKlick;
    private int unterMaus = -1;
    private String markiert;
    private boolean punkt;
    private String leer = "";

    public Querbalken() {
        setToolTipText("");
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                merken(zeileBei(e.getY()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                merken(-1);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = zeileBei(e.getY());
                if (i >= 0 && beiKlick != null) {
                    beiKlick.accept(zeilen.get(i));
                }
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    private int hoehe() {
        for (Zeile z : zeilen) {
            if (z.unter() != null) {
                return 40;
            }
        }
        return 28;
    }

    private int zeileBei(int y) {
        int i = y / hoehe();
        return y >= 0 && i < zeilen.size() ? i : -1;
    }

    private void merken(int i) {
        if (unterMaus != i) {
            unterMaus = i;
            repaint();
        }
    }

    public void setzen(List<Zeile> l) {
        zeilen = List.copyOf(l);
        unterMaus = -1;
        revalidate();
        repaint();
    }

    public List<Zeile> zeilen() {
        return zeilen;
    }

    /** Ein Punkt in der Farbe der Zeile vor dem Namen: dann ist die Liste zugleich Legende. */
    public void mitPunkt(boolean ja) {
        punkt = ja;
        repaint();
    }

    /** Was dasteht, solange es keine Zeilen gibt. */
    public void leertext(String t) {
        leer = t == null ? "" : t;
        repaint();
    }

    public String leertext() {
        return leer;
    }

    public void beiKlick(Consumer<Zeile> c) {
        beiKlick = c;
        setCursor(c == null ? null : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    /** Hebt eine Zeile hervor, die übrigen treten zurück; {@code null}: keine. */
    public void markieren(String schluessel) {
        markiert = schluessel;
        repaint();
    }

    public String markiert() {
        return markiert;
    }

    /** Wie ein Klick auf die Zeile mit diesem Schlüssel; {@code false}, wenn es sie nicht gibt. */
    public boolean klicken(String schluessel) {
        for (Zeile z : zeilen) {
            if (z.schluessel().equals(schluessel)) {
                if (beiKlick != null) {
                    beiKlick.accept(z);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(260, Math.max(1, zeilen.size()) * hoehe() + 4);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(160, getPreferredSize().height);
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        int i = zeileBei(e.getY());
        return i < 0 ? null : zeilen.get(i).tipp();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            Font f = Look.schrift(FFontRole.BODY).deriveFont(12.5f);
            g2.setFont(f);
            FontMetrics fm = g2.getFontMetrics();
            if (zeilen.isEmpty()) {
                g2.setColor(Look.leise());
                g2.drawString(leer, RAND, 18);
                return;
            }
            int zh = hoehe();
            long max = 1;
            int name = 0;
            int text = 0;
            for (Zeile z : zeilen) {
                max = Math.max(max, Math.max(z.wert(), z.hell()));
                name = Math.max(name, fm.stringWidth(z.name()));
                if (z.unter() != null) {
                    // die Unterzeile ist kleiner gesetzt: neun Zehntel der Breite in der Schrift des Namens
                    name = Math.max(name, fm.stringWidth(z.unter()) * 9 / 10);
                }
                text = Math.max(text, z.text() == null ? 0 : fm.stringWidth(z.text()));
            }
            int vor = punkt ? 16 : 0;
            // der Name bekommt zwei Fünftel – und mehr, solange dem Balken 40 Pixel bleiben
            int frei = getWidth() - 2 * RAND - vor - text;
            name = Math.min(name, Math.max(60, Math.max(frei * 2 / 5, frei - 60)));
            int x0 = RAND + vor + name + 10;
            double breite = Math.max(40, getWidth() - x0 - text - 10 - RAND);
            for (int i = 0; i < zeilen.size(); i++) {
                Zeile z = zeilen.get(i);
                int y = i * zh;
                boolean an = z.schluessel().equals(markiert);
                if (an || (i == unterMaus && beiKlick != null)) {
                    g2.setColor(FColors.blend(Look.grund(), Look.primaer(), an ? 0.2f : 0.08f));
                    g2.fill(new RoundRectangle2D.Float(2, y + 1, getWidth() - 4, zh - 2, 10, 10));
                }
                boolean blass = markiert != null && !an;
                Color c = blass ? Look.leise() : z.farbe() == null ? Look.primaer() : z.farbe();
                int mitte = z.unter() == null ? y + zh / 2 : y + 14;
                if (punkt) {
                    g2.setColor(c);
                    g2.fill(new Ellipse2D.Float(RAND, mitte - 5, 10, 10));
                }
                g2.setFont(f);
                g2.setColor(Look.text());
                g2.drawString(kuerzen(fm, z.name(), name), RAND + vor, mitte + 4.5f);
                if (z.unter() != null) {
                    g2.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(11.5f));
                    g2.setColor(Look.leise());
                    g2.drawString(kuerzen(g2.getFontMetrics(), z.unter(), name), RAND + vor, y + 32);
                }
                double yb = y + (zh - DICKE) / 2.0;
                double wh = z.hell() * breite / max;
                double ww = z.wert() * breite / max;
                if (z.hell() > 0) {
                    g2.setColor(Look.alpha(c, 70));
                    g2.fill(new RoundRectangle2D.Double(x0, yb, Math.max(3, wh), DICKE, 6, 6));
                }
                g2.setColor(z.wert() > 0 ? c : Look.alpha(c, 70));
                g2.fill(new RoundRectangle2D.Double(x0, yb, Math.max(3, ww), DICKE, 6, 6));
                if (z.text() != null) {
                    g2.setFont(f);
                    g2.setColor(Look.text());
                    g2.drawString(z.text(), (float) (x0 + Math.max(3, Math.max(wh, ww)) + 10), y + zh / 2f + 4.5f);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    static String kuerzen(FontMetrics fm, String s, int breite) {
        if (s == null || fm.stringWidth(s) <= breite) {
            return s == null ? "" : s;
        }
        String t = s;
        while (t.length() > 1 && fm.stringWidth(t + "…") > breite) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
    }
}
