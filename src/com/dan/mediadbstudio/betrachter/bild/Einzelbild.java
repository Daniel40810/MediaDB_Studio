package com.dan.mediadbstudio.betrachter.bild;

import java.awt.image.BufferedImage;

/**
 * Ein Einzelbild: die Anzeige als ARGB (8 Bit je Kanal) und – wenn ImageIO dekodiert
 * hat – das Original mit seinen eigenen Werten (16 Bit, Palette), bei GIF-Teilbildern mit
 * seinem Versatz auf der Fläche. Nach {@code Einzelbild} aus ORD_Studio, ohne die Kanäle
 * (Entscheidung 6 zu Stufe D).
 *
 * @param original     {@code null}, wenn nur 8-Bit-RGBA da ist (ORDX-Pixel-Senke)
 * @param versatzX     Lage des Originals auf der Fläche (GIF), sonst 0
 * @param verzoegerung Anzeigedauer in ms (GIF), sonst 0
 * @param transparent  hat das Bild durchscheinende Pixel?
 */
public record Einzelbild(BufferedImage anzeige, BufferedImage original, int versatzX, int versatzY,
        int verzoegerung, boolean transparent) {

    /** Neu aus einer ARGB-Anzeige. */
    public static Einzelbild aus(BufferedImage anzeige, BufferedImage original, int versatzX, int versatzY,
            int verzoegerung) {
        int w = anzeige.getWidth();
        int h = anzeige.getHeight();
        boolean durch = false;
        if (anzeige.getColorModel().hasAlpha()) {
            int[] zeile = new int[w];
            for (int y = 0; y < h && !durch; y++) {
                anzeige.getRGB(0, y, w, 1, zeile, 0, w);
                for (int p : zeile) {
                    if (p >>> 24 != 0xFF) {
                        durch = true;
                        break;
                    }
                }
            }
        }
        return new Einzelbild(anzeige, original, versatzX, versatzY, verzoegerung, durch);
    }

    public int breite() {
        return anzeige.getWidth();
    }

    public int hoehe() {
        return anzeige.getHeight();
    }
}
