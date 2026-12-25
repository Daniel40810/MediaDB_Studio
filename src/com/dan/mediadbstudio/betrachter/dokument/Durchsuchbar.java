package com.dan.mediadbstudio.betrachter.dokument;

import java.util.ArrayList;
import java.util.List;

/**
 * Eine Ansicht, in der Strg+F sucht (aus ORD_Studio übernommen). Die Suche achtet nicht auf Groß- und
 * Kleinschreibung; F3 und Umschalt+F3 wandern durch die Treffer. Sie sucht auch nach mehreren Fundworten und sagt,
 * was um jeden Treffer herum steht – das braucht Stufe E für den Sprung von einem Treffer der Volltextsuche.
 */
public interface Durchsuchbar {

    /** So viele Zeichen gehen nach jeder Seite in {@link Stelle} ein. */
    int UMFELD = 120;

    /**
     * Ein Fundwort in der Ansicht. Steht es in einer Zelle oder einem Knoten, gehören mehrere Fundworte zu einem
     * Treffer.
     *
     * @param treffer die Nummer für {@link #zeigeTreffer}
     * @param wort    das Fundwort, wie es dasteht
     * @param einheit der ganze Text der Zeile, der Zelle oder des Knotens
     */
    record Stelle(int treffer, String wort, String davor, String danach, String einheit) {
    }

    /**
     * Sucht und markiert alle Treffer; ein leeres Muster hebt die Markierung auf.
     *
     * @return Zahl der Treffer
     */
    int suchen(Suchmuster muster);

    /** Sucht eine Zeichenfolge. */
    default int suchen(String muster) {
        return suchen(Suchmuster.text(muster));
    }

    /** Zeigt Treffer {@code i} (ab 0) und hebt ihn hervor. */
    void zeigeTreffer(int i);

    /** Was um die Treffer herum steht, in der Folge der Ansicht; leer, wenn sie es nicht weiß. */
    default List<Stelle> stellen() {
        return List.of();
    }

    /** Die Stellen in einem durchgehenden Text; {@code funde}: {@code [anfang, ende)}, je einer ein Treffer. */
    static List<Stelle> stellen(String text, List<int[]> funde) {
        List<Stelle> l = new ArrayList<>();
        for (int i = 0; i < funde.size(); i++) {
            l.add(stelle(i, text, funde.get(i)[0], funde.get(i)[1]));
        }
        return l;
    }

    static Stelle stelle(int treffer, String text, int von, int bis) {
        int a = text.lastIndexOf('\n', Math.max(0, von - 1)) + 1;
        int e = text.indexOf('\n', bis);
        return new Stelle(treffer, text.substring(von, bis), text.substring(Math.max(0, von - UMFELD), von), text
                .substring(bis, Math.min(text.length(), bis + UMFELD)), text.substring(Math.min(a, von), e < 0 ? text.length() : e));
    }
}
