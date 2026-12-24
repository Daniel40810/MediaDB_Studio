package com.dan.mediadbstudio.modul;

import com.dan.ficons.FIcon;
import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.AlphaComposite;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.Timer;

/**
 * Die Modulleiste links (nach {@code FNavRail} aus CTX_Studio):
 * Glas-Leiste mit gleitendem Wähler, Abschnitten und Stufenmarken. Geplante
 * Module erscheinen blass; sie lassen sich trotzdem öffnen und zeigen ihren
 * geplanten Umfang.
 */
public class Modulleiste extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int EINTRAG_H = 40;
    private static final int ABSCHNITT_H = 30;
    private static final int OBEN = 12;
    private static final int BREITE = 214;

    /** Ein Eintrag oder eine Abschnittsüberschrift. */
    private record Punkt(String kennung, String titel, FIcon glyphe, String marke, boolean geplant, String taste) {
        boolean abschnitt() {
            return kennung == null;
        }
    }

    private final List<Punkt> punkte = new ArrayList<>();
    private final List<Consumer<String>> beobachter = new CopyOnWriteArrayList<>();
    private final transient FTheme.ThemeListener themaBeobachter = t -> repaint();
    private int gewaehlt = -1;
    private int ueber = -1;
    private float wahlY;
    private float wahlZiel;
    private float ueberAlpha;
    private final Timer timer;

    public Modulleiste() {
        setOpaque(true);
        timer = new Timer(16, e -> schritt());
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int i = stelleBei(e.getY());
                if (i != ueber) {
                    ueber = i;
                    ueberAlpha = 0f;
                    laufen();
                }
                setCursor(i >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                setToolTipText(i >= 0 ? tipp(punkte.get(i)) : null);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = -1;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int i = stelleBei(e.getY());
                if (i >= 0) {
                    waehlen(i, true);
                }
            }
        };
        addMouseListener(maus);
        addMouseMotionListener(maus);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themaBeobachter);
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themaBeobachter);
        super.removeNotify();
    }

    public void abschnitt(String titel) {
        punkte.add(new Punkt(null, titel, null, null, false, null));
        revalidate();
        repaint();
    }

    /** Hängt ein Modul an; {@code taste} erscheint im Tooltip (lesbar, z. B. „Alt+2“). */
    public void eintrag(Modul m, String taste) {
        punkte.add(new Punkt(m.kennung(), m.titel(), m.glyphe(), m.stufe(), m.geplant(), taste));
        if (gewaehlt < 0) {
            gewaehlt = punkte.size() - 1;
            wahlY = wahlZiel = yVon(gewaehlt);
        }
        revalidate();
        repaint();
    }

    /** Meldet die Kennung, wenn der Anwender ein Modul wählt. */
    public void beobachten(Consumer<String> b) {
        beobachter.add(b);
    }

    /** Wählt wie ein Klick (meldet an die Beobachter). */
    public void waehlen(String kennung) {
        int i = stelle(kennung);
        if (i >= 0) {
            waehlen(i, true);
        }
    }

    /** Setzt den Wähler, ohne zu melden – wenn das Dock die Wahl vorgibt. */
    public void markieren(String kennung) {
        int i = stelle(kennung);
        if (i >= 0) {
            waehlen(i, false);
        }
    }

    public String gewaehlt() {
        return gewaehlt >= 0 ? punkte.get(gewaehlt).kennung() : null;
    }

    /** Die Kennungen aller Module in ihrer Reihenfolge. */
    public List<String> kennungen() {
        List<String> l = new ArrayList<>();
        for (Punkt p : punkte) {
            if (!p.abschnitt()) {
                l.add(p.kennung());
            }
        }
        return l;
    }

    /** Die Abschnittsüberschriften. */
    public List<String> abschnitte() {
        List<String> l = new ArrayList<>();
        for (Punkt p : punkte) {
            if (p.abschnitt()) {
                l.add(p.titel());
            }
        }
        return l;
    }

    private void waehlen(int i, boolean melden) {
        if (i < 0 || i >= punkte.size() || punkte.get(i).abschnitt()) {
            return;
        }
        boolean anders = i != gewaehlt;
        gewaehlt = i;
        wahlZiel = yVon(i);
        laufen();
        if (melden) {
            String k = punkte.get(i).kennung();
            for (Consumer<String> b : beobachter) {
                b.accept(k);
            }
        } else if (anders) {
            repaint();
        }
    }

    private int stelle(String kennung) {
        for (int i = 0; i < punkte.size(); i++) {
            if (kennung.equals(punkte.get(i).kennung())) {
                return i;
            }
        }
        return -1;
    }

    private int yVon(int index) {
        int y = OBEN;
        for (int i = 0; i < index; i++) {
            y += punkte.get(i).abschnitt() ? ABSCHNITT_H : EINTRAG_H;
        }
        return y;
    }

    private int stelleBei(int py) {
        int y = OBEN;
        for (int i = 0; i < punkte.size(); i++) {
            int h = punkte.get(i).abschnitt() ? ABSCHNITT_H : EINTRAG_H;
            if (py >= y && py < y + h) {
                return punkte.get(i).abschnitt() ? -1 : i;
            }
            y += h;
        }
        return -1;
    }

    private static String tipp(Punkt p) {
        return p.titel() + " · Stufe " + p.marke() + (p.geplant() ? " (geplant)" : "")
                + (p.taste() == null ? "" : " · " + p.taste());
    }

    private void laufen() {
        if (!timer.isRunning()) {
            timer.start();
        }
    }

    private void schritt() {
        wahlY += (wahlZiel - wahlY) * 0.24f;
        if (Math.abs(wahlZiel - wahlY) < 0.3f) {
            wahlY = wahlZiel;
        }
        ueberAlpha = Math.min(1f, ueberAlpha + 0.12f);
        if (wahlY == wahlZiel && ueberAlpha >= 1f) {
            timer.stop();
        }
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(BREITE, yVon(punkte.size()) + OBEN);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            Look.glatt(g2);
            int w = getWidth();
            int h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, Look.flaeche(), 0, h, Look.grund()));
            g2.fillRect(0, 0, w, h);
            g2.setColor(Look.haarlinie());
            g2.fillRect(w - 1, 0, 1, h);

            if (gewaehlt >= 0) {
                RoundRectangle2D w1 = new RoundRectangle2D.Float(10, wahlY + 3, w - 22, EINTRAG_H - 6, 14, 14);
                g2.setColor(FColors.withAlpha(Look.primaer(), 26));
                g2.fill(new RoundRectangle2D.Float(7, wahlY, w - 16, EINTRAG_H, 18, 18));
                g2.setPaint(new GradientPaint(10, 0, FColors.withAlpha(Look.primaer(), 70), w - 12, 0,
                        FColors.withAlpha(Look.akzent(), 60)));
                g2.fill(w1);
                g2.setColor(FColors.withAlpha(Look.primaer(), 130));
                g2.draw(w1);
                g2.setPaint(new GradientPaint(0, wahlY + 8, Look.primaer(), 0, wahlY + EINTRAG_H - 8, Look.gold()));
                g2.fill(new RoundRectangle2D.Float(3, wahlY + 8, 4, EINTRAG_H - 16, 4, 4));
            }

            Font schrift = Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD);
            Font klein = Look.schrift(FFontRole.CAPTION);
            int y = OBEN;
            for (int i = 0; i < punkte.size(); i++) {
                Punkt p = punkte.get(i);
                if (p.abschnitt()) {
                    g2.setFont(klein.deriveFont(Font.BOLD));
                    g2.setColor(Look.leise());
                    g2.drawString(p.titel().toUpperCase(Locale.GERMANY), 20, y + 20);
                    y += ABSCHNITT_H;
                    continue;
                }
                if (i == ueber && i != gewaehlt) {
                    g2.setColor(FColors.withAlpha(Look.text(), (int) (14 * ueberAlpha)));
                    g2.fill(new RoundRectangle2D.Float(10, y + 3, w - 22, EINTRAG_H - 6, 14, 14));
                }
                Graphics2D gz = (Graphics2D) g2.create();
                if (p.geplant() && i != gewaehlt) {
                    gz.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
                }
                if (p.glyphe() != null) {
                    Graphics2D gi = (Graphics2D) gz.create();
                    gi.translate(20, y + EINTRAG_H / 2 - 10);
                    p.glyphe().paintGlyph(gi, 20);
                    gi.dispose();
                }
                gz.setFont(schrift);
                gz.setColor(i == gewaehlt ? Look.text() : Look.leise());
                FontMetrics fm = gz.getFontMetrics();
                gz.drawString(p.titel(), 50, y + (EINTRAG_H + fm.getAscent() - fm.getDescent()) / 2);
                if (p.marke() != null) {
                    gz.setFont(klein);
                    FontMetrics km = gz.getFontMetrics();
                    int mb = km.stringWidth(p.marke()) + 12;
                    RoundRectangle2D m = new RoundRectangle2D.Float(w - mb - 18, y + EINTRAG_H / 2f - 9, mb, 18, 18, 18);
                    gz.setColor(FColors.withAlpha(p.geplant() ? Look.leise() : Look.gold(), 45));
                    gz.fill(m);
                    gz.setColor(p.geplant() ? Look.leise() : Look.gold());
                    gz.drawString(p.marke(), (float) m.getX() + 6, y + EINTRAG_H / 2f + km.getAscent() / 2f - 2);
                }
                gz.dispose();
                y += EINTRAG_H;
            }
        } finally {
            g2.dispose();
        }
    }
}
