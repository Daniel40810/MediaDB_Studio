package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.betrachter.wiedergabe.Symbolknopf.Symbol;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.fstyle.FTheme;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/**
 * Die Bedienleiste unter Film und Ton (Entscheidung 9 zu Stufe D) – nach {@code FTransportBar} aus FMediaPlayer,
 * als Kopie und in den Farben des Themas: Kapitel zurück, 5 Sekunden zurück, Wiedergabe, 5 Sekunden vor, Kapitel
 * vor, die Zeit, die Leiste für die Stelle, die Dauer, das Tempo, Ton aus und Lautstärke, seit D3 Untertitel,
 * Sprungmarken und Standbild, Vollbild. Die Leiste zeigt nur und meldet; was ein Knopf bewirkt, hängt die
 * {@link FilmAnsicht} an.
 */
public final class Transportleiste extends JPanel {

    private static final long serialVersionUID = 1L;
    /** Die Tempi zur Wahl. */
    static final float[] TEMPI = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    final Symbolknopf kapitelZurueck = new Symbolknopf(Symbol.KAPITEL_ZURUECK, "Zur Sprungmarke davor (Bild ↑)");
    final Symbolknopf zurueck = new Symbolknopf(Symbol.ZURUECK, "5 Sekunden zurück (←)");
    final Symbolknopf spielen = new Symbolknopf(Symbol.SPIELEN, "Wiedergabe (Leertaste)");
    final Symbolknopf vor = new Symbolknopf(Symbol.VOR, "5 Sekunden vor (→)");
    final Symbolknopf kapitelVor = new Symbolknopf(Symbol.KAPITEL_VOR, "Zur nächsten Sprungmarke (Bild ↓)");
    final Symbolknopf ton = new Symbolknopf(Symbol.LAUT, "Ton aus (M)");
    final Symbolknopf untertitel = new Symbolknopf(Symbol.UNTERTITEL, "Untertitel: den gesprochenen Text einblenden (U)");
    final Symbolknopf liste = new Symbolknopf(Symbol.LISTE, "Sprungmarken: Kapitel und gesprochener Text (L)");
    final Symbolknopf standbild = new Symbolknopf(Symbol.KAMERA, "Standbild: das Bild speichern oder einlagern"
            + " (Umschalt+S)");
    final Symbolknopf vollbild = new Symbolknopf(Symbol.VOLLBILD, "Vollbild (F11)");
    final Suchleiste stelle = new Suchleiste();
    final Suchleiste lautstaerke = new Suchleiste();
    final Auswahlpille tempo = new Auswahlpille("Tempo");
    private final JLabel zeit = new JLabel("0:00", SwingConstants.RIGHT);
    private final JLabel dauer = new JLabel("–:––", SwingConstants.LEFT);
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();

    public Transportleiste() {
        super(new GridBagLayout());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        spielen.betonen(true);
        spielen.setPreferredSize(new Dimension(44, 44));
        for (Symbolknopf k : new Symbolknopf[] {ton, untertitel, liste, standbild, vollbild}) {
            k.setPreferredSize(new Dimension(32, 32));
        }
        lautstaerke.setPreferredSize(new Dimension(92, 20));
        lautstaerke.setzeDicke(5);
        lautstaerke.setzeHinweis(a -> "Lautstärke " + Math.round(a * 100) + " %  (↑ ↓)");
        List<Schalterleiste.Schalter> werte = new ArrayList<>();
        for (float t : TEMPI) {
            werte.add(new Schalterleiste.Schalter(Float.toString(t), tempoText(t)));
        }
        tempo.setzen(werte);
        tempo.waehle("1.0");
        tempo.betonen(false);
        tempo.setToolTipText("Tempo der Wiedergabe");

        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.insets = new Insets(0, 2, 0, 2);
        int spalte = 0;
        for (Symbolknopf k : new Symbolknopf[] {kapitelZurueck, zurueck, spielen, vor, kapitelVor}) {
            c.gridx = spalte++;
            add(k, c);
        }
        c.gridx = spalte++;
        c.insets = new Insets(0, 12, 0, 4);
        add(zeit, c);
        c.gridx = spalte++;
        c.insets = new Insets(0, 0, 0, 0);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        add(stelle, c);
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.gridx = spalte++;
        c.insets = new Insets(0, 4, 0, 10);
        add(dauer, c);
        c.gridx = spalte++;
        c.insets = new Insets(0, 2, 0, 8);
        add(tempo, c);
        c.gridx = spalte++;
        c.insets = new Insets(0, 2, 0, 0);
        add(ton, c);
        c.gridx = spalte++;
        c.insets = new Insets(0, 0, 0, 8);
        add(lautstaerke, c);
        c.insets = new Insets(0, 1, 0, 1);
        for (Symbolknopf k : new Symbolknopf[] {untertitel, liste, standbild, vollbild}) {
            c.gridx = spalte++;
            add(k, c);
        }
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
        zeit.setFont(Look.mono(12.5f));
        dauer.setFont(Look.mono(12.5f));
        zeit.setForeground(Look.text());
        dauer.setForeground(Look.leise());
        Dimension d = new Dimension(Look.masse(this, Look.mono(12.5f)).stringWidth("0:00:00") + 6, 20);
        zeit.setPreferredSize(d);
        dauer.setPreferredSize(d);
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D form = new RoundRectangle2D.Double(3, 3, w - 6.0, h - 6.0, 16, 16);
            g2.setPaint(new GradientPaint(0, 0, Look.alpha(Symbolknopf.misch(Look.flaeche(), Look.text(), 0.04), 240),
                    0, h, Look.alpha(Symbolknopf.misch(Look.flaeche(), Look.grund(), 0.6), 240)));
            g2.fill(form);
            g2.setStroke(new BasicStroke(1.1f));
            g2.setColor(Look.alpha(Look.rand(), 90));
            g2.draw(form);
        } finally {
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ zeigen

    /** Zeigt Zeit und Dauer in Millisekunden; eine Dauer unter 1 heißt: noch nicht bekannt. */
    public void setzeZeiten(long zeitMs, long dauerMs) {
        String z = zeittext(zeitMs);
        if (!z.equals(zeit.getText())) {
            zeit.setText(z);
        }
        String d = dauerMs > 0 ? zeittext(dauerMs) : "–:––";
        if (!d.equals(dauer.getText())) {
            dauer.setText(d);
        }
        stelle.setzeAnteil(dauerMs > 0 ? (double) zeitMs / dauerMs : 0);
    }

    public void setzeSpielt(boolean ja) {
        spielen.setzeSymbol(ja ? Symbol.PAUSE : Symbol.SPIELEN);
        spielen.setToolTipText(ja ? "Pause (Leertaste)" : "Wiedergabe (Leertaste)");
    }

    public void setzeStumm(boolean ja) {
        ton.setzeSymbol(ja ? Symbol.STUMM : Symbol.LAUT);
        ton.setToolTipText(ja ? "Ton an (M)" : "Ton aus (M)");
    }

    public void setzeVollbild(boolean ja) {
        vollbild.setzeSymbol(ja ? Symbol.VOLLBILD_AUS : Symbol.VOLLBILD);
        vollbild.setToolTipText(ja ? "Vollbild verlassen (Esc)" : "Vollbild (F11)");
    }

    public String zeit() {
        return zeit.getText();
    }

    public String dauer() {
        return dauer.getText();
    }

    /** {@code m:ss}, ab einer Stunde {@code h:mm:ss}. */
    public static String zeittext(long ms) {
        long s = Math.max(0, ms) / 1000;
        long h = s / 3600;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, s % 3600 / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    static String tempoText(float t) {
        String s = t == Math.rint(t) ? Integer.toString((int) t) : Float.toString(t).replace('.', ',');
        return s + "×";
    }
}
