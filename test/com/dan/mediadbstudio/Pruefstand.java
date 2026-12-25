package com.dan.mediadbstudio;

import java.util.List;

/**
 * Was sich mit jeder Teilstufe ändert und was mehrere Prüfklassen wissen müssen – an einer Stelle, damit eine neue
 * Teilstufe nicht jede ältere Prüfklasse anfassen muss.
 */
final class Pruefstand {

    /** Die Module, die noch geplant sind (seit F1 ist der Abgleich gebaut). */
    static final List<String> GEPLANT = List.of("dashboard");

    /** Der eine Nachtrag, der etwas tut: Er heißt wie die Version des Schemas; die älteren verweisen auf ihn. */
    static final String NACHTRAG = "nachtrag_" + Version.SCHEMA_ERWARTET + ".sql";

    private Pruefstand() {
    }
}
