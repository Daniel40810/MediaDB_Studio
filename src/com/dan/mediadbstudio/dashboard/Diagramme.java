package com.dan.mediadbstudio.dashboard;

import com.dan.fbarchart.FBarChart;
import com.dan.fbarchart.FBarChartLegend;
import com.dan.flinechart.DefaultFLineChartModel;
import com.dan.flinechart.FLineChart;
import com.dan.fpiechart.FPieChart;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Transparency;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import javax.swing.JComponent;

/**
 * Wie das Dashboard die Diagramme aus FStyle einsetzt (Befund J0 in ORD_Studio): Keines folgt dem Thema von selbst, also färbt
 * das Studio sie; sie stehen still, statt bei jedem Lesen neu aufzubauen; die Linie bekommt gerade Strecken und
 * eine runde Achse. Kopie aus ORD_Studio.
 */
public final class Diagramme {

    private Diagramme() {
    }

    /**
     * Malt ein Diagramm in ein Bild und das Bild an seinen Platz. {@code FBarChart} und {@code FLineChart} aus FStyle
     * setzen für ihre Balken und Linien einen eigenen Ausschnitt ({@code setClip}), statt den vorhandenen zu verkleinern
     * ({@code clipRect}). In einem Reiter, der rollt, malten sie deshalb über Kennzahlen und Reiter hinweg. Ein Bild kann
     * das nicht. Es hat die Auflösung des Bildschirms, damit die Schrift auch bei 125 oder 150 % scharf bleibt.
     */
    static void imAusschnitt(Graphics g, JComponent c, Consumer<Graphics> maler) {
        int w = c.getWidth();
        int h = c.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D ziel = (Graphics2D) g.create();
        try {
            AffineTransform t = ziel.getTransform();
            double sx = t.getScaleX() > 0 ? t.getScaleX() : 1;
            double sy = t.getScaleY() > 0 ? t.getScaleY() : 1;
            int bw = (int) Math.ceil(w * sx);
            int bh = (int) Math.ceil(h * sy);
            GraphicsConfiguration k = c.getGraphicsConfiguration();
            BufferedImage bild = k == null ? new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB_PRE)
                    : k.createCompatibleImage(bw, bh, Transparency.TRANSLUCENT);
            Graphics2D b = bild.createGraphics();
            try {
                b.setRenderingHints(ziel.getRenderingHints());
                b.scale(sx, sy);
                b.setFont(ziel.getFont());
                b.setColor(ziel.getColor());
                maler.accept(b);
            } finally {
                b.dispose();
            }
            // Punkt für Punkt, ohne noch einmal zu skalieren
            ziel.setTransform(AffineTransform.getTranslateInstance(Math.round(t.getTranslateX()), Math.round(t
                    .getTranslateY())));
            ziel.drawImage(bild, 0, 0, null);
        } finally {
            ziel.dispose();
        }
    }

    static void faerben(FBarChart b) {
        b.setAnimated(false);
        b.setBackgroundDark(Look.grund());
        b.setGlassRim(Look.alpha(Look.rand(), 90));
        b.setGridColor(Look.haarlinie());
        b.setLabelColor(Look.text());
        b.axisColor = Look.leise();
        b.valueLabelColor = Look.text();
        b.axisFont = Look.schrift(FFontRole.CAPTION).deriveFont(11.5f);
        b.integerAxis = true;
        b.niceAxis = true;
        b.repaint();
    }

    static void faerben(FBarChartLegend l) {
        l.legendBackground = Look.grund();
        l.rimColor = Look.alpha(Look.rand(), 0);
        l.textColor = Look.text();
        l.repaint();
    }

    /** Ein Ring statt einer Torte; die Zahl in der Mitte braucht beide Farben, sonst ist sie fast unsichtbar. */
    static void faerben(FPieChart r) {
        r.animated = false;
        r.setInnerRadiusRatio(0.58f);
        r.setBackgroundDark(Look.grund());
        r.setCenterTextColor(Look.text());
        r.centerSubColor = Look.text();
        r.repaint();
    }

    static void faerben(FLineChart l) {
        l.setAnimated(false);
        l.setBezier(false);
        l.yGridLines = 4;
        l.setBackgroundDark(Look.grund());
        l.setGlassRim(Look.alpha(Look.rand(), 90));
        l.axisColor = Look.leise();
        l.axisFont = Look.schrift(FFontRole.CAPTION).deriveFont(11.5f);
        l.repaint();
    }

    /**
     * Das nächste runde Achsenende, das sich in vier gleiche Schritte teilen lässt (64,4 → 80: 0, 20, 40, 60, 80).
     * {@code FLineChart} nähme das größte Datum und beschriftete 12.9, 25.8, 38.6, 51.5.
     */
    public static double rund(double max) {
        if (!(max > 0)) {
            return 4;
        }
        double zehner = Math.pow(10, Math.floor(Math.log10(max / 4)));
        for (double f : new double[] {1, 2, 2.5, 3, 4, 5, 10}) {
            if (4 * f * zehner >= max) {
                return 4 * f * zehner;
            }
        }
        return 40 * zehner;
    }

    /** Ein Modell für die Linie, dessen Achse bei null beginnt und rund endet. */
    static DefaultFLineChartModel linie(String titel, String[] namen, double max) {
        double ende = rund(max);
        return new DefaultFLineChartModel(titel, namen) {
            @Override
            public double getMaxValue() {
                return ende;
            }

            @Override
            public double getMinValue() {
                return 0;
            }
        };
    }
}
