package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.oberflaeche.Feldliste;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import java.awt.BorderLayout;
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
import java.util.List;
import java.util.function.LongConsumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/**
 * Die Sprungmarken neben der Wiedergabe (Entscheidung 10 zu Stufe D): zwei Listen, „Kapitel“ und „Gesprochener
 * Text“, umschaltbar. Die Marke, in der die Wiedergabe gerade steht, ist hervorgehoben und bleibt im Blick; ein
 * Klick auf eine Zeile springt dorthin.
 */
public final class Markenliste extends JPanel {

    private static final long serialVersionUID = 1L;
    static final String KAPITEL = "kapitel";
    static final String TEXT = "text";
    private static final int BREITE = 330;
    private static final int ZEITSPALTE = 58;

    private final Schalterleiste wahl = new Schalterleiste(true);
    private final Zeilen zeilen = new Zeilen();
    private final FScrollPane rollen = new FScrollPane(zeilen);
    private final transient List<Sprungmarke> kapitel = new ArrayList<>();
    private final transient List<Sprungmarke> texte = new ArrayList<>();
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();
    private transient LongConsumer beiWahl = ms -> { };
    private int laufendKapitel = -1;
    private int laufendText = -1;

    public Markenliste() {
        super(new BorderLayout());
        setOpaque(true);
        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.setBorder(BorderFactory.createEmptyBorder(8, 10, 6, 8));
        kopf.add(wahl, BorderLayout.WEST);
        add(kopf, BorderLayout.NORTH);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        rollen.getVerticalScrollBar().setUnitIncrement(24);
        add(rollen, BorderLayout.CENTER);
        wahl.beobachten(() -> {
            zeilen.neuAuslegen();
            zeigeLaufende();
        });
        faerben();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setBackground(Look.flaeche());
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Look.haarlinie()));
        rollen.getViewport().setBackground(Look.flaeche());
        zeilen.neuAuslegen();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(BREITE, 200);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(220, 100);
    }

    // ------------------------------------------------------------------ füllen und bedienen

    /** Wohin ein Klick auf eine Zeile springt, in Millisekunden. */
    public void beiWahl(LongConsumer c) {
        beiWahl = c == null ? ms -> { } : c;
    }

    /** Setzt die Marken; die Reihenfolge ist die der Zeit. */
    public void setzen(List<Sprungmarke> marken) {
        kapitel.clear();
        texte.clear();
        for (Sprungmarke m : marken) {
            (m.kapitel() ? kapitel : texte).add(m);
        }
        String vorher = wahl.gewaehlt();
        List<Schalterleiste.Schalter> s = new ArrayList<>();
        if (!kapitel.isEmpty()) {
            s.add(new Schalterleiste.Schalter(KAPITEL, "Kapitel", null, kapitel.size()));
        }
        if (!texte.isEmpty()) {
            s.add(new Schalterleiste.Schalter(TEXT, "Gesprochener Text", null, texte.size()));
        }
        wahl.setzen(s);
        if (!s.isEmpty()) {
            boolean gibtEs = s.stream().anyMatch(x -> x.kennung().equals(vorher));
            wahl.setzeAn(java.util.Set.of(gibtEs ? vorher : s.get(0).kennung()));
        }
        laufendKapitel = -1;
        laufendText = -1;
        zeilen.neuAuslegen();
    }

    public boolean leer() {
        return kapitel.isEmpty() && texte.isEmpty();
    }

    /** Sagt der Liste, wo die Wiedergabe steht: Sie hebt die laufenden Marken hervor und hält sie im Blick. */
    public void setzeZeit(long ms) {
        int k = laufende(kapitel, ms);
        int t = laufende(texte, ms);
        if (k != laufendKapitel || t != laufendText) {
            laufendKapitel = k;
            laufendText = t;
            zeigeLaufende();
            zeilen.repaint();
        }
    }

    /** Die letzte Marke, die an oder vor der Stelle beginnt; -1, wenn noch keine begonnen hat. */
    static int laufende(List<Sprungmarke> marken, long ms) {
        int i = -1;
        for (int n = 0; n < marken.size() && marken.get(n).abMs() <= ms; n++) {
            i = n;
        }
        return i;
    }

    private void zeigeLaufende() {
        int i = zeigtKapitel() ? laufendKapitel : laufendText;
        if (i >= 0 && i < zeilen.lagen.size() && zeilen.ueber < 0) {
            Rectangle r = new Rectangle(zeilen.lagen.get(i));
            r.grow(0, 24);
            zeilen.scrollRectToVisible(r);
        }
    }

    // ------------------------------------------------------------------ für Ansicht und Prüfklassen

    /** Zeigt die Liste gerade die Kapitel? Sonst den gesprochenen Text. */
    public boolean zeigtKapitel() {
        return !TEXT.equals(wahl.gewaehlt());
    }

    /** Schaltet auf „Kapitel“ oder „Gesprochener Text“, wie ein Klick auf den Schalter. */
    public void zeige(boolean kapitelListe) {
        String k = kapitelListe ? KAPITEL : TEXT;
        if (wahl.schalter().stream().anyMatch(s -> s.kennung().equals(k))) {
            wahl.umschalten(k);
        }
    }

    /** Die Beschriftungen der Schalter mit ihrer Zahl, z. B. „Kapitel 7“. */
    public List<String> schalter() {
        List<String> l = new ArrayList<>();
        wahl.schalter().forEach(s -> l.add(s.text() + " " + s.zahl()));
        return l;
    }

    private List<Sprungmarke> gezeigte() {
        return zeigtKapitel() ? kapitel : texte;
    }

    /** Die Zeilen der gezeigten Liste: Zeit und Text. */
    public List<String> zeilen() {
        List<String> l = new ArrayList<>();
        gezeigte().forEach(m -> l.add(Transportleiste.zeittext(m.abMs()) + " " + m.text()));
        return l;
    }

    /** Die hervorgehobene Zeile der gezeigten Liste; -1 für keine. */
    public int laufend() {
        return zeigtKapitel() ? laufendKapitel : laufendText;
    }

    /** Klickt auf eine Zeile der gezeigten Liste. */
    public void klicke(int zeile) {
        List<Sprungmarke> l = gezeigte();
        if (zeile >= 0 && zeile < l.size()) {
            beiWahl.accept(l.get(zeile).abMs());
        }
    }

    /** Wo die hervorgehobene Zeile liegt und was vom Blatt zu sehen ist – für die Prüfung „bleibt im Blick“. */
    public boolean laufendeImBlick() {
        int i = laufend();
        return i >= 0 && i < zeilen.lagen.size() && zeilen.getVisibleRect().intersects(zeilen.lagen.get(i));
    }

    /**
     * Wie viele Punkte die breiteste Zeile rechts über das Blatt ragte, wenn ihr Satz der laufende und damit fett wäre;
     * 0, wenn alle passen (für Prüfklassen).
     */
    int ueberhang() {
        int mehr = 0;
        FontMetrics fett = zeilen.getFontMetrics(zeilen.schrift().deriveFont(Font.BOLD));
        for (List<String> satz : zeilen.umbrueche) {
            for (String z : satz) {
                mehr = Math.max(mehr, ZEITSPALTE + fett.stringWidth(z) - zeilen.getWidth());
            }
        }
        return mehr;
    }

    /** Das Blatt mit den Zeilen: Zeit links, Text daneben, umbrochen. */
    private final class Zeilen extends JComponent implements Scrollable {

        private static final long serialVersionUID = 1L;
        private final transient List<Rectangle> lagen = new ArrayList<>();
        private final transient List<List<String>> umbrueche = new ArrayList<>();
        private int ausgelegtFuer = -1;
        private int hoehe;
        private int ueber = -1;

        Zeilen() {
            setOpaque(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter maus = new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    setzeUeber(zeileBei(e.getY()));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    setzeUeber(-1);
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getButton() == MouseEvent.BUTTON1) {
                        klicke(zeileBei(e.getY()));
                    }
                }
            };
            addMouseListener(maus);
            addMouseMotionListener(maus);
        }

        private void setzeUeber(int i) {
            if (i != ueber) {
                ueber = i;
                repaint();
            }
        }

        private int zeileBei(int y) {
            for (int i = 0; i < lagen.size(); i++) {
                if (y >= lagen.get(i).y && y < lagen.get(i).y + lagen.get(i).height) {
                    return i;
                }
            }
            return -1;
        }

        private Font schrift() {
            return Look.schrift(FFontRole.BODY).deriveFont(13.5f);
        }

        void neuAuslegen() {
            ausgelegtFuer = -1;
            revalidate();
            repaint();
        }

        private void auslegen(int breite) {
            if (breite == ausgelegtFuer) {
                return;
            }
            ausgelegtFuer = breite;
            lagen.clear();
            umbrueche.clear();
            // Der laufende Satz steht fett. Umbrochen wird deshalb jeder Satz nach der fetten Schrift: Er passt dann auch
            // hervorgehoben, und die Zeilen springen nicht, wenn die Hervorhebung weiterwandert (seit 0.14.3)
            FontMetrics fm = getFontMetrics(schrift().deriveFont(Font.BOLD));
            int zh = getFontMetrics(schrift()).getHeight() + 2;
            int y = 2;
            for (Sprungmarke m : gezeigte()) {
                List<String> u = Feldliste.umbrechen(fm, m.text(), Math.max(60, breite - ZEITSPALTE - 14));
                if (u.isEmpty()) {
                    u = List.of("");
                }
                int h = u.size() * zh + 10;
                umbrueche.add(u);
                lagen.add(new Rectangle(0, y, breite, h));
                y += h;
            }
            hoehe = y + 6;
        }

        @Override
        public Dimension getPreferredSize() {
            int b = getParent() == null ? BREITE : Math.max(120, getParent().getWidth());
            auslegen(b);
            return new Dimension(b, hoehe);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.flaeche());
                g2.fillRect(0, 0, getWidth(), getHeight());
                auslegen(getWidth());
                List<Sprungmarke> l = gezeigte();
                int laeuft = laufend();
                Font f = schrift();
                FontMetrics fm = g2.getFontMetrics(f);
                int zh = fm.getHeight() + 2;
                Rectangle sicht = g2.getClipBounds();
                for (int i = 0; i < l.size() && i < lagen.size(); i++) {
                    Rectangle r = lagen.get(i);
                    if (sicht != null && !sicht.intersects(r)) {
                        continue;
                    }
                    if (i == laeuft) {
                        g2.setColor(Look.alpha(Look.primaer(), 46));
                        g2.fillRect(r.x, r.y, r.width, r.height);
                        g2.setColor(Look.primaer());
                        g2.fillRect(r.x, r.y, 3, r.height);
                    } else if (i == ueber) {
                        g2.setColor(Look.alpha(Look.text(), 14));
                        g2.fillRect(r.x, r.y, r.width, r.height);
                    }
                    g2.setFont(Look.mono(12.5f));
                    g2.setColor(i == laeuft ? Look.gold() : Look.leise());
                    g2.drawString(Transportleiste.zeittext(l.get(i).abMs()), 12, r.y + 5 + fm.getAscent());
                    g2.setColor(i == laeuft ? Look.text() : Symbolknopf.misch(Look.leise(), Look.text(), 0.55));
                    int y = r.y + 5 + fm.getAscent();
                    for (String z : umbrueche.get(i)) {
                        g2.setFont(Look.fuerText(i == laeuft ? f.deriveFont(Font.BOLD) : f, z));
                        g2.drawString(z, ZEITSPALTE, y);
                        y += zh;
                    }
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle sicht, int richtung, int vor) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle sicht, int richtung, int vor) {
            return richtung == SwingConstants.VERTICAL ? Math.max(24, sicht.height - 24) : 24;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
