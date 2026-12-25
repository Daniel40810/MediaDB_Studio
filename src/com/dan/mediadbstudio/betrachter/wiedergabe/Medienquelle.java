package com.dan.mediadbstudio.betrachter.wiedergabe;

/**
 * Woher der Abspieler ein Medium bekommt (Entscheidung 5 zu Stufe D): von einer Adresse, die er selbst abruft, oder
 * aus einem {@link Datenstrom} – so kommen eingelagerte und verwiesene Fassungen aus der Datenbank.
 */
public sealed interface Medienquelle {

    /** Eine Adresse mit {@code http} oder {@code https}; der Abspieler ruft sie selbst ab. */
    record Adresse(String url) implements Medienquelle {
    }

    /**
     * Ein Strom, aus dem der Abspieler stückweise liest. Der Abspieler schließt ihn, wenn er selbst geschlossen wird.
     *
     * @param name der Dateiname, für Meldungen
     */
    record Strom(Datenstrom strom, String name) implements Medienquelle {
    }
}
