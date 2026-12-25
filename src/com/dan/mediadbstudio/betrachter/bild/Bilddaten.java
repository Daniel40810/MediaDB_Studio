package com.dan.mediadbstudio.betrachter.bild;

import java.util.Collections;
import java.util.List;

/**
 * Ein dekodiertes Bild mit allen Einzelbildern.
 *
 * @param dekoder     {@code ImageIO} oder {@code ORDX}
 * @param format      Formatname des Lesers, z. B. {@code png}, oder das ORDX-Format
 * @param farbmodell  lesbar, z. B. „RGB, 16 Bit je Kanal“, „Palette, 256 Farben“
 * @param bits        Bits je Kanal im Original
 * @param warnungen   Meldungen des Dekoders (z. B. „Premature end of JPEG file“)
 */
public record Bilddaten(List<Einzelbild> bilder, String dekoder, String format, String farbmodell, int bits,
        boolean palette, List<String> warnungen) {

    public Bilddaten {
        bilder = Collections.unmodifiableList(bilder);
        warnungen = Collections.unmodifiableList(warnungen);
    }

    public Einzelbild erstes() {
        return bilder.get(0);
    }

    public int breite() {
        return erstes().breite();
    }

    public int hoehe() {
        return erstes().hoehe();
    }
}
