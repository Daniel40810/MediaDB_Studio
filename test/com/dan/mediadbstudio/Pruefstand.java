package com.dan.mediadbstudio;

import java.util.List;

/**
 * Was sich mit jeder Teilstufe ändert und was mehrere Prüfklassen wissen müssen – an einer Stelle, damit eine neue
 * Teilstufe nicht jede ältere Prüfklasse anfassen muss.
 */
final class Pruefstand {

    /** Die Module, die noch geplant sind (seit F1 ist der Abgleich gebaut). */
    static final List<String> GEPLANT = List.of("dashboard");

    /**
     * Der eine Nachtrag, der etwas tut: Er heißt wie die Version des Schemas; die älteren verweisen auf ihn.
     *
     * <p>Mit Absicht kein Festwert für den Übersetzer, sondern das Ergebnis eines Aufrufs: Einen Festwert schreibt
     * der Übersetzer in jede Klasse, die ihn benutzt. Ändert sich dann nur {@code Version}, kann eine Prüfklasse den
     * Namen von gestern behalten – so geschehen mit F2: {@code F2SmokeTest} suchte {@code nachtrag_0.6.0.sql}.</p>
     */
    static final String NACHTRAG = nachtrag();

    private Pruefstand() {
    }

    private static String nachtrag() {
        return "nachtrag_" + Version.SCHEMA_ERWARTET + ".sql";
    }
}
