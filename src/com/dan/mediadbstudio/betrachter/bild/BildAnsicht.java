package com.dan.mediadbstudio.betrachter.bild;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.betrachter.Zoombar;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Pfeil;
import com.dan.mediadbstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.awt.Point;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Ein Bild im Betrachter (Entscheidung 6 zu Stufe D): die {@link Bildflaeche} aus ORD_Studio – einpassen, 1:1,
 * zoomen um die Mausposition, verschieben mit gedrückter Maus – unter einer Leiste mit den Schaltern dafür. Hat das
 * Bild mehrere Einzelbilder (GIF, TIFF), blättern die Pfeile. Histogramm, Kanäle und Pixelwerte bleiben in
 * ORD_Studio.
 */
public final class BildAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;

    private final Bilddaten daten;
    private final long bytes;
    private final Bildflaeche flaeche = new Bildflaeche();
    private final JLabel zoomText = new JLabel(" ");
    private final JLabel bildText = new JLabel(" ");
    private final JLabel info = new JLabel(" ");
    private final JLabel ort = new JLabel(" ");
    private final FButton vorher = Pfeil.knopf(Pfeil.Richtung.LINKS, "voriges Einzelbild");
    private final FButton nachher = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächstes Einzelbild");
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();
    private int einzelbild;

    /**
     * @param bytes Größe des Inhalts für die Infozeile
     */
    public BildAnsicht(Bilddaten daten, long bytes) {
        super(new BorderLayout());
        this.daten = daten;
        this.bytes = bytes;
        Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 6, 6, 6));
        werkzeuge.add(knopf("Einpassen", "Ganz in die Fläche einpassen (Strg+0)", flaeche::einpassen));
        werkzeuge.add(knopf("100 %", "Originalgröße (Strg+1)", () -> flaeche.setzeZoom(1)));
        werkzeuge.add(knopf("−", "Verkleinern (Strg+Minus)", flaeche::kleiner));
        werkzeuge.add(knopf("+", "Vergrößern (Strg+Plus)", flaeche::groesser));
        werkzeuge.add(zoomText);
        if (daten.bilder().size() > 1) {
            vorher.addActionListener(e -> zeigeEinzelbild(einzelbild - 1));
            nachher.addActionListener(e -> zeigeEinzelbild(einzelbild + 1));
            werkzeuge.add(vorher);
            werkzeuge.add(bildText);
            werkzeuge.add(nachher);
        }
        werkzeuge.add(ort);
        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(werkzeuge, BorderLayout.CENTER);
        info.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
        kopf.add(info, BorderLayout.EAST);
        add(kopf, BorderLayout.NORTH);
        add(flaeche, BorderLayout.CENTER);
        flaeche.beiZoom(this::zoomZeigen);
        flaeche.beiPixel(this::ortZeigen);
        info.setText(infoText());
        if (!daten.warnungen().isEmpty()) {
            info.setToolTipText(String.join(" · ", daten.warnungen()));
        }
        zeigeEinzelbild(0);
        faerben();
    }

    private FButton knopf(String text, String hilfe, Runnable r) {
        FButton b = new FButton(text);
        b.setVariant(FButtonVariant.GHOST);
        b.setToolTipText(hilfe);
        b.setFocusable(false);
        b.addActionListener(e -> r.run());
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
        for (JLabel l : new JLabel[] {zoomText, bildText, info, ort}) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        repaint();
    }

    /** Zeigt ein Einzelbild (ab 0); außerhalb des Bereichs geschieht nichts. */
    public void zeigeEinzelbild(int i) {
        if (i < 0 || i >= daten.bilder().size()) {
            return;
        }
        einzelbild = i;
        Einzelbild e = daten.bilder().get(i);
        flaeche.setzeBild(e.anzeige(), e.transparent(), true);
        bildText.setText("Bild " + (i + 1) + " von " + daten.bilder().size() + (e.verzoegerung() > 0 ? " · "
                + e.verzoegerung() + " ms" : ""));
        vorher.setEnabled(i > 0);
        nachher.setEnabled(i < daten.bilder().size() - 1);
        zoomZeigen();
    }

    private void zoomZeigen() {
        double z = flaeche.zoom();
        zoomText.setText(String.format(Locale.GERMANY, z >= 0.1 ? "%.0f %%" : "%.1f %%", z * 100)
                + (flaeche.eingepasst() ? " · eingepasst" : ""));
    }

    private void ortZeigen(Point p) {
        ort.setText(p == null ? " " : "x " + p.x + " · y " + p.y);
    }

    /** Format, Maße, Farbmodell, Größe – was rechts in der Leiste steht. */
    public String infoText() {
        return daten.format().toUpperCase(Locale.ROOT) + " · " + daten.breite() + " × " + daten.hoehe() + " · "
                + daten.farbmodell() + (daten.bilder().size() > 1 ? " · " + daten.bilder().size() + " Einzelbilder" : "")
                + " · " + groesse(bytes) + ("ImageIO".equals(daten.dekoder()) ? "" : " · gelesen mit " + daten.dekoder())
                + (daten.warnungen().isEmpty() ? "" : " · " + daten.warnungen().size() + (daten.warnungen().size() == 1
                        ? " Warnung" : " Warnungen"));
    }

    private static String groesse(long b) {
        if (b < 1024) {
            return b + " Byte";
        }
        double kb = b / 1024.0;
        return kb < 1024 ? String.format(Locale.GERMANY, "%.1f KB", kb) : String.format(Locale.GERMANY, "%.1f MB",
                kb / 1024.0);
    }

    public Bilddaten daten() {
        return daten;
    }

    public Bildflaeche flaeche() {
        return flaeche;
    }

    /** Worauf Strg+0, Strg+1, Strg+Plus und Strg+Minus wirken. */
    public Zoombar zoombar() {
        return flaeche;
    }

    public int einzelbild() {
        return einzelbild;
    }

    public String zoomText() {
        return zoomText.getText();
    }
}
