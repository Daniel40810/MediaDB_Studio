package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

/**
 * Name–Wert-Zeilen, gemalt; lange Werte brechen um. Ein Wert kann ein Sprungziel sein
 * (in der Primärfarbe, unterstrichen unter der Maus) und einen Farbpunkt tragen. Ein
 * Rechtsklick kopiert den Wert.
 */
public class Feldliste extends JComponent implements Breitenhoehe {

    private static final long serialVersionUID = 1L;
    private static final int ZEILENABSTAND = 5;

    /**
     * @param punkt Farbpunkt vor dem Wert oder {@code null}
     * @param farbe Farbe des Werts oder {@code null} (Text)
     * @param link  Sprung beim Klick oder {@code null}
     */
    public record Feld(String name, String wert, Color punkt, Color farbe, Runnable link, boolean mono) {
        public static Feld text(String name, String wert) {
            return new Feld(name, wert, null, null, null, false);
        }

        public static Feld mono(String name, String wert) {
            return new Feld(name, wert, null, null, null, true);
        }
    }

    private final List<Feld> felder = new ArrayList<>();
    private final List<Rectangle> links = new ArrayList<>();
    private final List<Feld> linkFelder = new ArrayList<>();
    private final List<int[]> zeilen = new ArrayList<>();
    private int ueber = -1;
    private int namenBreite = 128;

    public Feldliste() {
        setOpaque(false);
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int i = link(e.getX(), e.getY());
                if (i != ueber) {
                    ueber = i;
                    setCursor(i >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int i = link(e.getX(), e.getY());
                if (i >= 0 && e.getButton() == MouseEvent.BUTTON1) {
                    linkFelder.get(i).link().run();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                kopieren(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                kopieren(e);
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
    }

    public void setzen(List<Feld> neu) {
        felder.clear();
        felder.addAll(neu);
        revalidate();
        repaint();
    }

    public List<Feld> felder() {
        return Collections.unmodifiableList(felder);
    }

    /** Der Wert zu einem Namen oder {@code null} (Prüfklassen). */
    public String wert(String name) {
        for (Feld f : felder) {
            if (f.name().equals(name)) {
                return f.wert();
            }
        }
        return null;
    }

    public void setzeNamenBreite(int b) {
        namenBreite = b;
    }

    private int link(int x, int y) {
        for (int i = 0; i < links.size(); i++) {
            if (links.get(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private void kopieren(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        for (int i = 0; i < zeilen.size(); i++) {
            int[] z = zeilen.get(i);
            if (e.getY() >= z[0] && e.getY() < z[1]) {
                Feld f = felder.get(i);
                JPopupMenu m = new JPopupMenu();
                JMenuItem k = new JMenuItem("„" + f.name() + "“ kopieren");
                k.addActionListener(a -> Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(f.wert() == null ? "" : f.wert()), null));
                m.add(k);
                Faerber.faerbe(m);
                m.show(this, e.getX(), e.getY());
                return;
            }
        }
    }

    private Font namenSchrift() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(12f);
    }

    private Font wertSchrift(Feld f) {
        return f.mono() ? Look.mono(12f) : Look.schrift(FFontRole.BODY).deriveFont(12.5f);
    }

    private int nameBreite(int breite) {
        return Math.min(namenBreite, Math.max(80, breite * 2 / 5));
    }

    @Override
    public int hoeheBei(int breite) {
        int h = 0;
        for (Feld f : felder) {
            FontMetrics fm = Look.masse(this, wertSchrift(f));
            int wb = breite - nameBreite(breite) - 12 - (f.punkt() != null ? 14 : 0);
            int n = Math.max(1, umbrechen(fm, f.wert() == null ? "" : f.wert(), wb).size());
            h += n * fm.getHeight() + ZEILENABSTAND;
        }
        return Math.max(h, 4);
    }

    @Override
    public Dimension getPreferredSize() {
        int w = getWidth() > 0 ? getWidth() : 320;
        return new Dimension(w, hoeheBei(w));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            links.clear();
            linkFelder.clear();
            zeilen.clear();
            int nb = nameBreite(getWidth());
            int y = 0;
            int li = 0;
            for (Feld f : felder) {
                Font wf = wertSchrift(f);
                FontMetrics fm = g2.getFontMetrics(wf);
                int x = nb + 12;
                int wb = getWidth() - x - (f.punkt() != null ? 14 : 0);
                List<String> teile = umbrechen(fm, f.wert() == null ? "" : f.wert(), wb);
                int zh = Math.max(1, teile.size()) * fm.getHeight();
                zeilen.add(new int[] {y, y + zh + ZEILENABSTAND});
                g2.setFont(namenSchrift());
                FontMetrics fn = g2.getFontMetrics();
                g2.setColor(Look.leise());
                g2.drawString(kuerzen(fn, f.name(), nb), 0, y + fm.getAscent());
                if (f.punkt() != null) {
                    g2.setColor(f.punkt());
                    g2.fillOval(x, y + (fm.getAscent() - 8) / 2 + 1, 8, 8);
                    x += 14;
                }
                g2.setFont(wf);
                boolean link = f.link() != null;
                g2.setColor(link ? Look.primaer() : f.farbe() != null ? f.farbe() : Look.text());
                int ty = y + fm.getAscent();
                int maxw = 0;
                for (String t : teile) {
                    g2.drawString(t, x, ty);
                    maxw = Math.max(maxw, fm.stringWidth(t));
                    ty += fm.getHeight();
                }
                if (link) {
                    Rectangle r = new Rectangle(x, y, maxw, zh);
                    if (li == ueber) {
                        g2.fillRect(x, y + fm.getAscent() + 2, maxw, 1);
                    }
                    links.add(r);
                    linkFelder.add(f);
                    li++;
                }
                y += zh + ZEILENABSTAND;
            }
        } finally {
            g2.dispose();
        }
    }

    /** Bricht an Leerzeichen um; ein Wort, das allein zu breit ist, wird geteilt. */
    public static List<String> umbrechen(FontMetrics fm, String text, int breite) {
        List<String> l = new ArrayList<>();
        if (breite < 20) {
            l.add(text);
            return l;
        }
        for (String absatz : text.split("\n", -1)) {
            StringBuilder z = new StringBuilder();
            for (String wort : absatz.split(" ")) {
                String probe = z.length() == 0 ? wort : z + " " + wort;
                if (fm.stringWidth(probe) <= breite) {
                    z.setLength(0);
                    z.append(probe);
                    continue;
                }
                if (z.length() > 0) {
                    l.add(z.toString());
                    z.setLength(0);
                }
                String w = wort;
                while (fm.stringWidth(w) > breite && w.length() > 1) {
                    int n = w.length();
                    while (n > 1 && fm.stringWidth(w.substring(0, n)) > breite) {
                        n--;
                    }
                    l.add(w.substring(0, n));
                    w = w.substring(n);
                }
                z.append(w);
            }
            l.add(z.toString());
        }
        return l;
    }

    private static String kuerzen(FontMetrics fm, String s, int breite) {
        if (fm.stringWidth(s) <= breite) {
            return s;
        }
        int n = s.length();
        while (n > 1 && fm.stringWidth(s.substring(0, n) + "…") > breite) {
            n--;
        }
        return s.substring(0, n) + "…";
    }
}
