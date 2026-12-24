package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.swing.JComponent;

/**
 * Gemalte Schalter als Pillen in einer Reihe (Vorbild: {@code PillBar} aus
 * Oracle_Developer). Entweder genau einer an ({@code einzeln}) oder beliebig viele;
 * „keiner an“ heißt bei mehreren „alle“. Optional mit Farbpunkt und Zahl je Schalter.
 */
public class Schalterleiste extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int HOEHE = 26;
    private static final int ABSTAND = 6;

    /** Ein Schalter; {@code farbe} malt einen Punkt davor, {@code zahl < 0} zeigt keine Zahl. */
    public record Schalter(String kennung, String text, Color farbe, int zahl) {
        public Schalter(String kennung, String text) {
            this(kennung, text, null, -1);
        }
    }

    private final boolean einzeln;
    private final List<Schalter> schalter = new ArrayList<>();
    private final Set<String> an = new LinkedHashSet<>();
    private final List<Rectangle> flaechen = new ArrayList<>();
    private final List<Runnable> beobachter = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private int ueber = -1;

    public Schalterleiste(boolean einzeln) {
        this.einzeln = einzeln;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = index(e.getX(), e.getY());
                if (i >= 0 && isEnabled()) {
                    umschalten(schalter.get(i).kennung());
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                int i = index(e.getX(), e.getY());
                if (i != ueber) {
                    ueber = i;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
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

    /** Ruft {@code r} nach jeder Änderung durch den Anwender oder {@link #umschalten}. */
    public void beobachten(Runnable r) {
        beobachter.add(r);
    }

    /** Setzt die Schalter neu; was an war und noch da ist, bleibt an. */
    public void setzen(List<Schalter> neu) {
        schalter.clear();
        schalter.addAll(neu);
        Set<String> da = new LinkedHashSet<>();
        for (Schalter s : neu) {
            da.add(s.kennung());
        }
        an.retainAll(da);
        if (einzeln && an.isEmpty() && !neu.isEmpty()) {
            an.add(neu.get(0).kennung());
        }
        revalidate();
        repaint();
    }

    public List<Schalter> schalter() {
        return Collections.unmodifiableList(schalter);
    }

    /** Die Kennungen der eingeschalteten Schalter. */
    public Set<String> an() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(an));
    }

    /** Der eingeschaltete Schalter bei {@code einzeln}, sonst der erste eingeschaltete oder {@code null}. */
    public String gewaehlt() {
        return an.isEmpty() ? null : an.iterator().next();
    }

    public boolean istAn(String kennung) {
        return an.contains(kennung);
    }

    /** Setzt den Zustand ohne Meldung an die Beobachter. */
    public void setzeAn(Set<String> kennungen) {
        an.clear();
        for (Schalter s : schalter) {
            if (kennungen.contains(s.kennung())) {
                an.add(s.kennung());
                if (einzeln) {
                    break;
                }
            }
        }
        if (einzeln && an.isEmpty() && !schalter.isEmpty()) {
            an.add(schalter.get(0).kennung());
        }
        repaint();
    }

    /** Wie ein Klick auf den Schalter (mit Meldung). */
    public void umschalten(String kennung) {
        if (einzeln) {
            if (an.contains(kennung)) {
                return;
            }
            an.clear();
            an.add(kennung);
        } else if (!an.remove(kennung)) {
            an.add(kennung);
        }
        repaint();
        for (Runnable r : beobachter) {
            r.run();
        }
    }

    private int index(int x, int y) {
        for (int i = 0; i < flaechen.size(); i++) {
            if (flaechen.get(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private Font schrift() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(12f);
    }

    private int breite(FontMetrics fm, Schalter s) {
        int w = 20 + fm.stringWidth(s.text());
        if (s.farbe() != null) {
            w += 14;
        }
        if (s.zahl() >= 0) {
            w += 8 + fm.stringWidth(Integer.toString(s.zahl()));
        }
        return w;
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = Look.masse(this, schrift());
        int w = 0;
        for (Schalter s : schalter) {
            w += breite(fm, s) + ABSTAND;
        }
        return new Dimension(Math.max(10, w - ABSTAND + 2), HOEHE + 2);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            g2.setFont(schrift());
            FontMetrics fm = g2.getFontMetrics();
            flaechen.clear();
            int x = 1;
            int y = (getHeight() - HOEHE) / 2;
            for (int i = 0; i < schalter.size(); i++) {
                Schalter s = schalter.get(i);
                int w = breite(fm, s);
                Rectangle r = new Rectangle(x, y, w, HOEHE);
                flaechen.add(r);
                boolean ein = an.contains(s.kennung());
                Color p = Look.primaer();
                if (ein) {
                    g2.setColor(Look.alpha(p, 70));
                    g2.fillRoundRect(r.x, r.y, r.width, r.height, HOEHE, HOEHE);
                } else if (i == ueber) {
                    g2.setColor(Look.alpha(p, 26));
                    g2.fillRoundRect(r.x, r.y, r.width, r.height, HOEHE, HOEHE);
                }
                g2.setStroke(new BasicStroke(1f));
                g2.setColor(ein ? Look.alpha(p, 200) : Look.haarlinie());
                g2.drawRoundRect(r.x, r.y, r.width - 1, r.height - 1, HOEHE, HOEHE);
                int tx = r.x + 10;
                if (s.farbe() != null) {
                    g2.setColor(s.farbe());
                    g2.fillOval(tx, r.y + HOEHE / 2 - 4, 8, 8);
                    tx += 14;
                }
                int base = r.y + (HOEHE + fm.getAscent() - fm.getDescent()) / 2;
                g2.setColor(!isEnabled() ? Look.alpha(Look.leise(), 140) : ein ? Look.text() : Look.leise());
                g2.drawString(s.text(), tx, base);
                if (s.zahl() >= 0) {
                    tx += fm.stringWidth(s.text()) + 8;
                    g2.setColor(ein ? Look.alpha(Look.text(), 190) : Look.alpha(Look.leise(), 170));
                    g2.drawString(Integer.toString(s.zahl()), tx, base);
                }
                x += w + ABSTAND;
            }
        } finally {
            g2.dispose();
        }
    }
}
