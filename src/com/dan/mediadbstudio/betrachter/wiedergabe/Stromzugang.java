package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;

/**
 * Öffnet zu einer eingelagerten oder verwiesenen Fassung den {@link Datenstrom}, aus dem der Abspieler liest
 * (Entscheidung 5 zu Stufe D). Im Studio ist das ein {@link Datenbankstrom} auf einer zweiten Verbindung; das
 * Hauptfenster hängt ihn an das Modul Betrachter.
 */
public interface Stromzugang {

    /** Nicht auf dem EDT rufen: Das Öffnen baut eine Verbindung auf. */
    Datenstrom oeffnen(String tabelle, Fassung f) throws Exception;
}
