package com.dan.mediadbstudio.dashboard;

import com.dan.fbarchart.FBarChart;
import java.awt.Graphics;

/**
 * {@code FBarChart} für einen Reiter, der rollt (seit 0.14.2): bleibt beim Malen in dem, was von ihm zu sehen ist, und
 * macht die Balken nicht breiter als {@value #BREIT} Pixel – bei einer einzigen Rubrik wären sie sonst so breit wie das
 * halbe Diagramm.
 */
final class Balkendiagramm extends FBarChart {

    private static final long serialVersionUID = 1L;
    /** So breit wird ein Balken höchstens. */
    static final int BREIT = 96;
    private final float luft = groupSpacing;

    /** Der Anteil einer Rubrik, der frei bleibt: der übliche, oder mehr, damit die Balken nicht zu breit werden. */
    static float luft(float ueblich, int flaeche, int rubriken, int reihen, float zwischen) {
        if (flaeche <= 0 || rubriken <= 0 || reihen <= 0) {
            return ueblich;
        }
        float rubrik = (float) flaeche / rubriken;
        return Math.max(ueblich, 1f - (reihen * BREIT + (reihen - 1) * zwischen) / rubrik);
    }

    @Override
    protected void paintComponent(Graphics g) {
        groupSpacing = getModel() == null ? luft : luft(luft, getWidth() - leftMargin - rightMargin, getModel()
                .getCategoryNames().length, getModel().getDatasets().size(), barSpacing);
        Diagramme.imAusschnitt(g, this, super::paintComponent);
    }
}
