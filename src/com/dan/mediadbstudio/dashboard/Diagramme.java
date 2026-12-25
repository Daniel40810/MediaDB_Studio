package com.dan.mediadbstudio.dashboard;

import com.dan.fbarchart.FBarChart;
import com.dan.fbarchart.FBarChartLegend;
import com.dan.flinechart.DefaultFLineChartModel;
import com.dan.flinechart.FLineChart;
import com.dan.fpiechart.FPieChart;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.oberflaeche.Look;

/**
 * Wie das Dashboard die Diagramme aus FStyle einsetzt (Befund J0 in ORD_Studio): Keines folgt dem Thema von selbst, also färbt
 * das Studio sie; sie stehen still, statt bei jedem Lesen neu aufzubauen; die Linie bekommt gerade Strecken und
 * eine runde Achse. Kopie aus ORD_Studio.
 */
public final class Diagramme {

    private Diagramme() {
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
