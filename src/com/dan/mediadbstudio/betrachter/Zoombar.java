package com.dan.mediadbstudio.betrachter;

/**
 * Eine Ansicht, auf die die Zoom-Befehle des Betrachters wirken (Strg+0, Strg+1, Strg+Plus, Strg+Minus): die
 * Bildfläche und die PDF-Seiten. Aus ORD_Studio übernommen.
 */
public interface Zoombar {

    /** Ganz in die Fläche einpassen. */
    void einpassen();

    /** Zoom setzen; 1 = 100 %. */
    void setzeZoom(double z);

    void groesser();

    void kleiner();

    double zoom();
}
