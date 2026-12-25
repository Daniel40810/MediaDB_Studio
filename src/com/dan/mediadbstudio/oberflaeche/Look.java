package com.dan.mediadbstudio.oberflaeche;

import com.dan.fstyle.FColors;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.steuerhaus.thema.Thema;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.Icon;
import javax.swing.UIManager;
import javax.swing.plaf.BorderUIResource;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.UIResource;

/**
 * Kurzwege zu den Farben und Schriften des aktuellen Themas. Die Flächen des
 * Studios lesen ihre Farben nur hier, damit ein Themenwechsel alles erreicht
 * (Vorbild: {@code OraLook} aus Oracle_Developer).
 */
public final class Look {

    /** Schriften, die einspringen, wenn der Schrift des Themas ein Zeichen fehlt (Emoji, Symbole). */
    private static final List<String> ERSATZ = List.of(Font.DIALOG, "Segoe UI Emoji", "Segoe UI Symbol", "Noto Emoji",
            "DejaVu Sans");

    /** Eine Schrift auf einem Bildschirm mit dieser Skalierung. */
    private record Messart(Font schrift, double sx, double sy) {
    }

    /** Kästchen mit Häkchen für Einträge zum Ankreuzen; das von Swing ist hell. Auf der gewählten Zeile dunkel. */
    private static final class Kaestchen implements Icon, UIResource {

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            AbstractButton b = (AbstractButton) c;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(x, y);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            boolean gewaehlt = b.getModel().isArmed();
            int deckung = b.isEnabled() ? 255 : 110;
            g2.setColor(FColors.withAlpha(gewaehlt ? grund() : leise(), deckung));
            g2.setStroke(new BasicStroke(1f));
            g2.draw(new RoundRectangle2D.Double(0.5, 0.5, 11, 11, 4, 4));
            if (b.isSelected()) {
                Path2D.Double haken = new Path2D.Double();
                haken.moveTo(3, 6.2);
                haken.lineTo(5.2, 8.5);
                haken.lineTo(9.2, 3.6);
                g2.setColor(FColors.withAlpha(gewaehlt ? grund() : primaer(), deckung));
                g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(haken);
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 12;
        }

        @Override
        public int getIconHeight() {
            return 12;
        }
    }

    private static final Map<Messart, FontMetrics> MASSE = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f,
            true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Messart, FontMetrics> e) {
            return size() > 200;
        }
    });

    private static String monoFamilie;

    private Look() {
    }

    private static FTheme t() {
        return FTheme.getInstance();
    }

    public static Color grund() {
        return t().getBackground();
    }

    public static Color flaeche() {
        return t().getSurface();
    }

    public static Color primaer() {
        return t().getPrimary();
    }

    public static Color akzent() {
        return t().getAccent();
    }

    public static Color text() {
        return t().getText();
    }

    public static Color leise() {
        return t().getTextMuted();
    }

    public static Color rand() {
        return t().getGlassRim();
    }

    /** Feine Trennlinie. */
    public static Color haarlinie() {
        return FColors.withAlpha(t().getGlassRim(), 60);
    }

    public static Color ok() {
        return new Color(0x4CC38A);
    }

    public static Color warnung() {
        return new Color(0xE8A33D);
    }

    public static Color fehler() {
        return new Color(0xE5566B);
    }

    /** Gold der Programmsymbole und der Leuchtfeuer. */
    public static Color gold() {
        return new Color(0xDDB45C);
    }

    /** Ist das Thema Nautik aktiv? */
    public static boolean nautik() {
        return Thema.aktuell() == Thema.NAUTIK;
    }

    public static Font schrift(FFontRole rolle) {
        return t().getFont(rolle);
    }

    /**
     * Aufklappende Listen und Kontextmenüs in den Farben des Themas; ohne das malt Swing sie hell, denn der
     * {@code Faerber} erreicht sie nicht. Gilt für jedes Menü, das danach entsteht – also nach jedem Themenwechsel neu
     * rufen. Die Farbe der gewählten Zeile setzt die Menüleiste.
     */
    public static void menues() {
        ColorUIResource grund = new ColorUIResource(flaeche());
        ColorUIResource zu = new ColorUIResource(FColors.blend(flaeche(), leise(), 0.6f));
        for (String art : List.of("MenuItem", "CheckBoxMenuItem")) {
            UIManager.put(art + ".background", grund);
            UIManager.put(art + ".foreground", new ColorUIResource(text()));
            UIManager.put(art + ".disabledForeground", zu);
            UIManager.put(art + ".font", new FontUIResource(schrift(FFontRole.BODY).deriveFont(12.5f)));
            UIManager.put(art + ".border", new BorderUIResource.EmptyBorderUIResource(3, 6, 3, 12));
        }
        UIManager.put("CheckBoxMenuItem.checkIcon", new Kaestchen());
        UIManager.put("PopupMenu.background", grund);
        UIManager.put("Separator.foreground", new ColorUIResource(FColors.blend(flaeche(), rand(), 0.25f)));
        UIManager.put("Separator.background", grund);
    }

    /** Dicktengleiche Schrift für Protokoll und Hex-Ansicht. */
    public static Font mono(float groesse) {
        if (monoFamilie == null) {
            monoFamilie = Font.MONOSPACED;
            if (!GraphicsEnvironment.isHeadless()) {
                String[] gewuenscht = {"JetBrains Mono", "Cascadia Mono", "Consolas"};
                String[] da = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
                aussen:
                for (String g : gewuenscht) {
                    for (String h : da) {
                        if (h.equalsIgnoreCase(g)) {
                            monoFamilie = h;
                            break aussen;
                        }
                    }
                }
            }
        }
        return new Font(monoFamilie, Font.PLAIN, 12).deriveFont(groesse);
    }

    /**
     * Glättung für Flächen und Schrift. Mit gebrochenen Zeichenbreiten ist ein Text bei jeder Skalierung gleich breit;
     * gerundete hängen davon ab: bei 125 % gemessen und mit 100 % gemalt fehlte am Wortende ein Pixel.
     */
    public static void glatt(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    /**
     * Die Maße einer Schrift, wie {@code paintComponent} sie nach {@link #glatt} bekommt. Wer in
     * {@code getPreferredSize} oder beim Umbrechen misst und selbst mit {@code glatt} malt, misst hiermit:
     * {@link Component#getFontMetrics} rechnet mit der Glättung des Betriebssystems und gerundeten Zeichenbreiten,
     * und ein Pixel zu wenig kürzt ein Wort. Für Text, den Swing malt
     * ({@code JTextArea}, {@code JLabel}), bleibt {@code getFontMetrics} richtig.
     */
    public static FontMetrics masse(Component c, Font f) {
        GraphicsConfiguration gc = c == null ? null : c.getGraphicsConfiguration();
        if (gc == null && !GraphicsEnvironment.isHeadless()) {
            gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        }
        AffineTransform t = gc == null ? new AffineTransform() : gc.getDefaultTransform();
        return masse(f, t.getScaleX(), t.getScaleY());
    }

    /** Wie {@link #masse(Component, Font)} für eine Skalierung des Bildschirms (1,25 bei 125 %). */
    public static FontMetrics masse(Font f, double sx, double sy) {
        return MASSE.computeIfAbsent(new Messart(f, sx, sy), k -> {
            Graphics2D g2 = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
            try {
                g2.scale(k.sx(), k.sy());
                glatt(g2);
                return g2.getFontMetrics(k.schrift());
            } finally {
                g2.dispose();
            }
        });
    }

    /**
     * {@code f}, wenn sie jedes Zeichen von {@code text} hat, sonst die erste Ersatzschrift, die alle hat – damit
     * 🌊 nicht als Kästchen erscheint. Hat keine alle, bleibt es bei {@code f}.
     */
    public static Font fuerText(Font f, String text) {
        String t = text == null ? "" : text.replaceAll("\\s", " ");
        if (f.canDisplayUpTo(t) < 0) {
            return f;
        }
        for (String n : ERSATZ) {
            Font e = new Font(n, f.getStyle(), f.getSize()).deriveFont(f.getSize2D());
            if (e.canDisplayUpTo(t) < 0) {
                return e;
            }
        }
        return f;
    }

    /** Farbe mit Deckkraft 0–255. */
    public static Color alpha(Color c, int a) {
        return FColors.withAlpha(c, a);
    }

    /** Dieselbe Farbe als Schrift: aufgehellt, bis sie sich mit mindestens 5 : 1 vom Grund abhebt. */
    public static Color lesbar(Color c, Color grund) {
        Color f = c;
        for (int i = 1; i <= 20 && kontrast(f, grund) < 5; i++) {
            f = FColors.blend(c, Color.WHITE, i / 20f);
        }
        return f;
    }

    /** Der Kontrast zweier Farben nach WCAG, von 1 (gleich) bis 21 (Schwarz auf Weiß). */
    public static double kontrast(Color a, Color b) {
        double x = helligkeit(a);
        double y = helligkeit(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double helligkeit(Color c) {
        double[] v = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
        for (int i = 0; i < 3; i++) {
            v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }
}
