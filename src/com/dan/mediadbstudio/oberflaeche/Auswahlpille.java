package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;

/**
 * Eine Pille wie in der {@link Schalterleiste}, die eine Auswahl aus vielen zeigt
 * („Schritt: Analyse ▾“) und beim Klick eine Liste aufklappt – für Filter mit vielen
 * Werten, die in einer schmalen Leiste keinen Platz für je eine eigene Pille haben (seit E1
 * im Reiter „Schritte“ des Leitstands).
 */
public class Auswahlpille extends JComponent {

    private static final long serialVersionUID = 1L;
    private static final int HOEHE = 26;

    private final String titel;
    private final List<Schalterleiste.Schalter> werte = new ArrayList<>();
    private final List<Runnable> beobachter = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> repaint();
    private String gewaehlt;
    private boolean ueber;
    private JPopupMenu offen;
    /** {@code null}: hervorgehoben, sobald nicht der erste Wert gewählt ist (Filter). */
    private Boolean betont;

    /** @param titel steht vor dem Wert („Schritt“); leer: nur der Wert (Werkstatt, F1) */
    public Auswahlpille(String titel) {
        this.titel = titel;
        setOpaque(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        MouseAdapter maus = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled()) {
                    aufklappen();
                }
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                ueber = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                ueber = false;
                repaint();
            }
        };
        addMouseListener(maus);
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

    public void beobachten(Runnable r) {
        beobachter.add(r);
    }

    /** Hebt die Pille hervor oder nicht, egal welcher Wert gewählt ist (Werkstatt: Angabe an oder aus). */
    public void betonen(boolean ja) {
        betont = ja;
        repaint();
    }

    /** Setzt die Werte; der erste ist gewählt, wenn der bisherige fehlt. */
    public void setzen(List<Schalterleiste.Schalter> neu) {
        werte.clear();
        werte.addAll(neu);
        if (gewaehlt == null || werte.stream().noneMatch(s -> s.kennung().equals(gewaehlt))) {
            gewaehlt = werte.isEmpty() ? null : werte.get(0).kennung();
        }
        revalidate();
        repaint();
    }

    public List<Schalterleiste.Schalter> werte() {
        return List.copyOf(werte);
    }

    public String gewaehlt() {
        return gewaehlt;
    }

    /** Wählt einen Wert wie ein Klick in der Liste (meldet an die Beobachter). */
    public void waehle(String kennung) {
        if (werte.stream().noneMatch(s -> s.kennung().equals(kennung))) {
            return;
        }
        boolean anders = !kennung.equals(gewaehlt);
        gewaehlt = kennung;
        revalidate();
        repaint();
        if (anders) {
            for (Runnable r : beobachter) {
                r.run();
            }
        }
    }

    /** Die aufgeklappte Liste oder {@code null} (für Prüfklassen). */
    public JPopupMenu liste() {
        return offen != null && offen.isVisible() ? offen : null;
    }

    /** Klappt die Liste auf (wie ein Klick). */
    public void aufklappen() {
        JPopupMenu m = new JPopupMenu();
        for (Schalterleiste.Schalter s : werte) {
            JMenuItem i = new JMenuItem(s.text(), s.farbe() == null ? null : punkt(s.farbe()));
            i.setFont(schrift());
            if (s.kennung().equals(gewaehlt)) {
                i.setFont(schrift().deriveFont(Font.BOLD));
            }
            i.addActionListener(e -> waehle(s.kennung()));
            m.add(i);
        }
        Faerber.faerbe(m);
        offen = m;
        m.show(this, 0, getHeight());
    }

    private static Icon punkt(Color c) {
        return new Icon() {
            @Override
            public void paintIcon(Component k, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                Look.glatt(g2);
                g2.setColor(c);
                g2.fillOval(x + 1, y + 1, 8, 8);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 10;
            }

            @Override
            public int getIconHeight() {
                return 10;
            }
        };
    }

    private Schalterleiste.Schalter wert() {
        for (Schalterleiste.Schalter s : werte) {
            if (s.kennung().equals(gewaehlt)) {
                return s;
            }
        }
        return null;
    }

    /** Was die Pille zeigt („Schritt: Analyse“). */
    public String text() {
        Schalterleiste.Schalter s = wert();
        return (titel == null || titel.isEmpty() ? "" : titel + ": ") + (s == null ? "–" : s.text());
    }

    private Font schrift() {
        return Look.schrift(FFontRole.CAPTION).deriveFont(12f);
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = Look.masse(this, schrift());
        Schalterleiste.Schalter s = wert();
        int w = 20 + fm.stringWidth(text()) + 16 + (s != null && s.farbe() != null ? 14 : 0);
        return new Dimension(w, HOEHE + 2);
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
            int y = (getHeight() - HOEHE) / 2;
            int w = getWidth() - 2;
            Schalterleiste.Schalter s = wert();
            boolean gefiltert = betont != null ? betont
                    : !werte.isEmpty() && s != null && !s.kennung().equals(werte.get(0).kennung());
            Color p = Look.primaer();
            if (gefiltert) {
                g2.setColor(Look.alpha(p, 70));
                g2.fillRoundRect(1, y, w, HOEHE, HOEHE, HOEHE);
            } else if (ueber) {
                g2.setColor(Look.alpha(p, 26));
                g2.fillRoundRect(1, y, w, HOEHE, HOEHE, HOEHE);
            }
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(gefiltert ? Look.alpha(p, 200) : Look.haarlinie());
            g2.drawRoundRect(1, y, w - 1, HOEHE - 1, HOEHE, HOEHE);
            int tx = 11;
            if (s != null && s.farbe() != null) {
                g2.setColor(s.farbe());
                g2.fillOval(tx, y + HOEHE / 2 - 4, 8, 8);
                tx += 14;
            }
            int base = y + (HOEHE + fm.getAscent() - fm.getDescent()) / 2;
            g2.setColor(!isEnabled() ? Look.alpha(Look.leise(), 140) : gefiltert ? Look.text() : Look.leise());
            g2.drawString(text(), tx, base);
            // Pfeil nach unten
            int ax = getWidth() - 16;
            int ay = y + HOEHE / 2 - 2;
            g2.fillPolygon(new int[] {ax, ax + 7, ax + 3}, new int[] {ay, ay, ay + 4}, 3);
        } finally {
            g2.dispose();
        }
    }
}
