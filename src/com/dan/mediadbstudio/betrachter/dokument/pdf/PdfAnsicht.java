package com.dan.mediadbstudio.betrachter.dokument.pdf;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.betrachter.Zoombar;
import com.dan.mediadbstudio.betrachter.dokument.Durchsuchbar;
import com.dan.mediadbstudio.betrachter.dokument.Rollen;
import com.dan.mediadbstudio.betrachter.dokument.Suchmuster;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Pfeil;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * Die Seiten eines PDF (Entscheidung C1-10 A): eine Seite auf grauem Grund mit Schatten,
 * Seitenwechsel (◀ ▶, Bild↑, Bild↓), Zoom (Einpassen, Breite, 100 %, ±, Strg+Mausrad), die
 * Treffer der Suche auf der Seite markiert (C1b-5 A). 100 % heißt: 1 Punkt = 96/72 Bildpunkte.
 */
public class PdfAnsicht extends JPanel implements Durchsuchbar, Zoombar {

    private static final long serialVersionUID = 1L;
    /** Bildpunkte je Punkt bei 100 %. */
    public static final double DPI = 96.0 / 72.0;
    private static final double MIN = 0.125;
    private static final double MAX = 8;
    /** Darunter ist der Text einer Seite nicht mehr zu lesen. */
    private static final double LESBAR = 0.6;
    private static final int RAND = 24;
    private static final long CACHE_PIXEL = 16_000_000L;

    /** Einpassen: ganze Seite, Breite oder frei. */
    public enum Einpassen {
        SEITE, BREITE, FREI
    }

    /** Ein Treffer: Seite (ab 0) und Zeichen [anfang, ende) im Seitentext. */
    public record Fund(int seite, int anfang, int ende) {
    }

    private final PdfDokument dok;
    private final Flaeche flaeche = new Flaeche();
    private final FScrollPane rollen;
    private final JLabel seitenText = new JLabel(" ", SwingConstants.CENTER);
    private final JLabel zoomText = new JLabel(" ");
    private final FButton vorige = Pfeil.knopf(Pfeil.Richtung.LINKS, "vorige Seite (Bild↑)");
    private final FButton naechste = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächste Seite (Bild↓)");
    private final List<Fund> funde = new ArrayList<>();
    private final List<Runnable> beiSeite = new ArrayList<>();
    private final FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int seite;
    private double zoom = 1;
    private Einpassen einpassen = Einpassen.SEITE;
    /** Eine Fundstelle ist zu lesen: Eingepasst wird nur, solange die Schrift groß genug bleibt. */
    private boolean lesbar;
    private int vorn = -1;
    private BufferedImage cache;
    private int cacheSeite = -1;
    private double cacheSkala;

    public PdfAnsicht(PdfDokument dok) {
        super(new BorderLayout());
        this.dok = dok;
        rollen = new FScrollPane(flaeche);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.getVerticalScrollBar().setUnitIncrement(24);
        rollen.getHorizontalScrollBar().setUnitIncrement(24);
        rollen.getViewport().addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (einpassen != Einpassen.FREI) {
                    passen();
                }
            }
        });
        add(rollen, BorderLayout.CENTER);
        vorige.addActionListener(e -> zeigeSeite(seite - 1));
        naechste.addActionListener(e -> zeigeSeite(seite + 1));
        faerben();
        anzeigen();
    }

    private static FButton knopf(String text, String hilfe) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        return b;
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
        setBackground(Look.grund());
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        for (JLabel l : List.of(seitenText, zoomText)) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        repaint();
    }

    /** Die Bausteine für die Werkzeugleiste: Seitenwechsel und Zoom. */
    public List<JComponent> werkzeuge() {
        FButton seiteGanz = knopf("Einpassen", "ganze Seite (Strg+0)");
        seiteGanz.addActionListener(e -> einpassen());
        FButton breite = knopf("Breite", "Seitenbreite");
        breite.addActionListener(e -> breite());
        FButton hundert = knopf("100 %", "Originalgröße (Strg+1)");
        hundert.addActionListener(e -> setzeZoom(1));
        FButton minus = knopf("−", "Verkleinern (Strg+Minus)");
        minus.addActionListener(e -> kleiner());
        FButton plus = knopf("+", "Vergrößern (Strg+Plus)");
        plus.addActionListener(e -> groesser());
        List<JComponent> l = new ArrayList<>();
        if (dok.seitenzahl() > 1) {
            l.add(vorige);
            l.add(seitenText);
            l.add(naechste);
        } else {
            l.add(seitenText);
        }
        l.add(seiteGanz);
        l.add(breite);
        l.add(hundert);
        l.add(minus);
        l.add(plus);
        l.add(zoomText);
        return l;
    }

    // ------------------------------------------------------------------ Seiten

    public PdfDokument dokument() {
        return dok;
    }

    /** Die gezeigte Seite (ab 0). */
    public int seite() {
        return seite;
    }

    public PdfSeite seiteVorn() {
        return dok.seitenzahl() == 0 ? null : dok.seiten().get(seite);
    }

    /** Zeigt Seite {@code i} (ab 0); außerhalb wird sie begrenzt. */
    public void zeigeSeite(int i) {
        int n = dok.seitenzahl();
        if (n == 0) {
            return;
        }
        int neu = Math.max(0, Math.min(n - 1, i));
        if (neu != seite) {
            seite = neu;
            if (einpassen != Einpassen.FREI) {
                passen();
            }
            anzeigen();
            rollen.getViewport().setViewPosition(new Point(rollen.getViewport().getViewPosition().x, 0));
            for (Runnable r : beiSeite) {
                r.run();
            }
        }
    }

    /** Wird nach jedem Seitenwechsel gerufen. */
    public void beiSeite(Runnable r) {
        beiSeite.add(r);
    }

    private void anzeigen() {
        int n = dok.seitenzahl();
        seitenText.setText(n == 0 ? "keine Seiten" : "Seite " + (seite + 1) + " / " + n);
        vorige.setEnabled(seite > 0);
        naechste.setEnabled(seite < n - 1);
        zoomText.setText((einpassen == Einpassen.SEITE ? "eingepasst · " : einpassen == Einpassen.BREITE
                ? "Breite · " : "") + String.format(Locale.GERMANY, "%.0f %%", zoom * 100));
        flaeche.revalidate();
        flaeche.repaint();
    }

    public String seitenText() {
        return seitenText.getText();
    }

    public String zoomText() {
        return zoomText.getText();
    }

    // ------------------------------------------------------------------ Zoom

    @Override
    public double zoom() {
        return zoom;
    }

    public Einpassen eingepasst() {
        return einpassen;
    }

    @Override
    public void einpassen() {
        lesbar = false;
        einpassen = Einpassen.SEITE;
        passen();
    }

    public void breite() {
        einpassen = Einpassen.BREITE;
        passen();
    }

    /** Für eine Fundstelle: Ist die eingepasste Seite zu klein zum Lesen, gilt die Breite. */
    public void lesbar() {
        lesbar = true;
        if (einpassen == Einpassen.SEITE) {
            passen();
        }
    }

    /** Der sichtbare Teil der Fläche, in denselben Bildpunkten wie {@link #flaechen}. */
    public Rectangle sichtbereich() {
        return flaeche.getVisibleRect();
    }

    private void passen() {
        PdfSeite s = seiteVorn();
        JViewport v = rollen.getViewport();
        if (s == null || v.getWidth() <= 0) {
            anzeigen();
            return;
        }
        double w = (v.getWidth() - 2.0 * RAND) / (s.breite() * DPI);
        double h = (v.getHeight() - 2.0 * RAND) / (s.hoehe() * DPI);
        if (lesbar && einpassen == Einpassen.SEITE && Math.min(w, h) < LESBAR) {
            einpassen = Einpassen.BREITE;
        }
        double z = einpassen == Einpassen.BREITE ? w - 0.012 : Math.min(w, h);
        zoom = Math.max(MIN, Math.min(MAX, z));
        anzeigen();
    }

    @Override
    public void setzeZoom(double z) {
        einpassen = Einpassen.FREI;
        zoom = Math.max(MIN, Math.min(MAX, z));
        anzeigen();
    }

    @Override
    public void groesser() {
        setzeZoom(stufe(zoom, 1));
    }

    @Override
    public void kleiner() {
        setzeZoom(stufe(zoom, -1));
    }

    /** Nächste Viertelstufe (2^(1/4)) nach oben oder unten. */
    private static double stufe(double z, int richtung) {
        double k = Math.log(z) / Math.log(2) * 4;
        double n = richtung > 0 ? Math.floor(k + 1e-6) + 1 : Math.ceil(k - 1e-6) - 1;
        return Math.pow(2, n / 4);
    }

    /** Bildpunkte je Punkt bei diesem Zoom. */
    public double skala() {
        return zoom * DPI;
    }

    // ------------------------------------------------------------------ Suche

    @Override
    public int suchen(Suchmuster muster) {
        Rollen.lasse(flaeche);
        funde.clear();
        if (!muster.leer()) {
            for (int s = 0; s < dok.seitenzahl(); s++) {
                PdfSeite p = dok.seiten().get(s);
                dok.seiteLesen(p);
                for (int[] t : muster.finden(p.text().text())) {
                    funde.add(new Fund(s, t[0], t[1]));
                }
            }
        }
        vorn = funde.isEmpty() ? -1 : 0;
        flaeche.repaint();
        return funde.size();
    }

    @Override
    public void zeigeTreffer(int i) {
        if (funde.isEmpty()) {
            return;
        }
        vorn = ((i % funde.size()) + funde.size()) % funde.size();
        Fund f = funde.get(vorn);
        zeigeSeite(f.seite());
        flaeche.repaint();
        Rollen.halte(flaeche, () -> {
            List<Shape> l = f.seite() == seite ? flaechen(f) : List.of();
            if (!l.isEmpty()) {
                Rectangle r = l.get(0).getBounds();
                for (Shape s : l) {
                    r = r.union(s.getBounds());
                }
                Rollen.zeige(flaeche, r);
            }
        });
    }

    /** Der Text aller Seiten hintereinander. */
    @Override
    public List<Stelle> stellen() {
        StringBuilder b = new StringBuilder();
        List<int[]> l = new ArrayList<>();
        int i = 0;
        for (int s = 0; s < dok.seitenzahl() && i < funde.size(); s++) {
            for (; i < funde.size() && funde.get(i).seite() == s; i++) {
                l.add(new int[] {b.length() + funde.get(i).anfang(), b.length() + funde.get(i).ende()});
            }
            b.append(dok.seiten().get(s).text().text()).append('\n');
        }
        return Durchsuchbar.stellen(b.toString(), l);
    }

    public List<Fund> funde() {
        return java.util.Collections.unmodifiableList(funde);
    }

    /** Die markierten Flächen eines Funds in Bildpunkten der Fläche. */
    public List<Shape> flaechen(Fund f) {
        List<Shape> l = new ArrayList<>();
        PdfSeite s = dok.seiten().get(f.seite());
        AffineTransform t = AffineTransform.getTranslateInstance(flaeche.x0(), RAND);
        t.concatenate(s.geraet(skala()));
        for (Shape sh : s.text().flaechen(f.anfang(), f.ende())) {
            l.add(t.createTransformedShape(sh));
        }
        return l;
    }

    // ------------------------------------------------------------------ Bild

    /** Malt eine Seite in ein Bild (Prüfklassen, Vorschauen). */
    public BufferedImage seitenbild(int i, double skala) {
        PdfSeite s = dok.seiten().get(i);
        BufferedImage bi = new BufferedImage(Math.max(1, (int) Math.ceil(s.breite() * skala)),
                Math.max(1, (int) Math.ceil(s.hoehe() * skala)), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = bi.createGraphics();
        try {
            dok.malen(s, g, skala);
        } finally {
            g.dispose();
        }
        return bi;
    }

    public JComponent flaeche() {
        return flaeche;
    }

    /** Die Fläche, auf der die Seite liegt. */
    private final class Flaeche extends JComponent implements Scrollable {
        private static final long serialVersionUID = 1L;

        Flaeche() {
            setOpaque(true);
            addMouseWheelListener(e -> {
                if ((e.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0) {
                    // feine Räder und Touchpads melden Bruchteile; erst eine ganze Rastung ist eine Stufe
                    if (e.getWheelRotation() < 0) {
                        groesser();
                    } else if (e.getWheelRotation() > 0) {
                        kleiner();
                    }
                    e.consume();
                } else {
                    JScrollPane sp = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
                    if (sp != null) {
                        MouseWheelEvent w = (MouseWheelEvent) SwingUtilities.convertMouseEvent(this, e, sp);
                        sp.dispatchEvent(w);
                    }
                }
            });
        }

        int x0() {
            PdfSeite s = seiteVorn();
            int w = s == null ? 0 : (int) Math.ceil(s.breite() * skala());
            return Math.max(RAND, (getWidth() - w) / 2);
        }

        @Override
        public Dimension getPreferredSize() {
            PdfSeite s = seiteVorn();
            if (s == null) {
                return new Dimension(400, 300);
            }
            return new Dimension((int) Math.ceil(s.breite() * skala()) + 2 * RAND,
                    (int) Math.ceil(s.hoehe() * skala()) + 2 * RAND);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                PdfSeite s = seiteVorn();
                if (s == null) {
                    g2.setColor(Look.leise());
                    g2.drawString(dok.verschluesselt() ? "verschlüsselt – keine Seiten" : "keine Seiten", RAND, RAND + 20);
                    return;
                }
                double k = skala();
                int w = (int) Math.ceil(s.breite() * k);
                int h = (int) Math.ceil(s.hoehe() * k);
                int x = x0();
                int y = RAND;
                // Schatten
                for (int i = 6; i >= 1; i--) {
                    g2.setColor(new Color(0, 0, 0, 10 + (6 - i) * 4));
                    g2.fillRoundRect(x - i + 3, y - i + 5, w + 2 * i - 2, h + 2 * i - 2, 6 + i, 6 + i);
                }
                // bei vergrößerter Anzeige in Windows (125 %, 150 % …) in deren Auflösung, sonst wäre die Schrift unscharf
                double geraet = Math.max(1, g2.getTransform().getScaleX());
                if ((double) w * h * geraet * geraet <= CACHE_PIXEL) {
                    if (cache == null || cacheSeite != seite || cacheSkala != k * geraet) {
                        cache = seitenbild(seite, k * geraet);
                        cacheSeite = seite;
                        cacheSkala = k * geraet;
                    }
                    AffineTransform t = AffineTransform.getTranslateInstance(x, y);
                    t.scale(1 / geraet, 1 / geraet);
                    g2.drawImage(cache, t, null);
                } else {
                    Graphics2D gs = (Graphics2D) g2.create();
                    try {
                        gs.translate(x, y);
                        gs.clip(new Rectangle(0, 0, w, h));
                        dok.malen(s, gs, k);
                    } finally {
                        gs.dispose();
                    }
                }
                // Treffer
                for (int i = 0; i < funde.size(); i++) {
                    Fund f = funde.get(i);
                    if (f.seite() != seite) {
                        continue;
                    }
                    g2.setColor(i == vorn ? new Color(255, 140, 40, 120) : new Color(255, 214, 102, 110));
                    for (Shape sh : flaechen(f)) {
                        g2.fill(sh);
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
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return o == SwingConstants.VERTICAL ? r.height - 48 : r.width - 48;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() instanceof JViewport v && v.getWidth() > getPreferredSize().width;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport v && v.getHeight() > getPreferredSize().height;
        }
    }
}
