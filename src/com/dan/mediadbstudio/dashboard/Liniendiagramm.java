package com.dan.mediadbstudio.dashboard;

import com.dan.flinechart.FLineChart;
import java.awt.Graphics;

/** {@code FLineChart} für einen Reiter, der rollt (seit 0.14.2): bleibt beim Malen in dem, was von ihm zu sehen ist. */
final class Liniendiagramm extends FLineChart {

    private static final long serialVersionUID = 1L;

    @Override
    protected void paintComponent(Graphics g) {
        Diagramme.imAusschnitt(g, this, super::paintComponent);
    }
}
