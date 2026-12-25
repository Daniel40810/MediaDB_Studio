package com.dan.mediadbstudio.modul;

import com.dan.ficons.FIcon;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.util.List;
import javax.swing.JComponent;

/**
 * Ein Modul des Studios (nach {@code StudioModule} aus CTX_Studio). Die
 * Modulleiste wählt es, das Dock zeigt seine Ansicht in der Mitte.
 */
public interface Modul {

    /** Eindeutige Kennung, z. B. {@code start}, {@code archiv}. */
    String kennung();

    String titel();

    FIcon glyphe();

    /** Studio-Stufe, in der das Modul entsteht, z. B. {@code A1}, {@code B}, {@code C1–C3}. */
    String stufe();

    /** Ist das Modul noch ein Platzhalter? */
    boolean geplant();

    JComponent ansicht();

    /** Eine Sitzung wurde geöffnet ({@code s != null}) oder geschlossen ({@code null}); auf dem EDT. */
    default void sitzungGeaendert(Sitzung s) {
    }

    /** Das Modul kam nach vorn; auf dem EDT. */
    default void gezeigt() {
    }

    /**
     * Kann „Ausführen“ (Strg+Enter) jetzt etwas tun? Der gemeinsame Befehl wirkt im vorderen Modul (seit E2):
     * im Labor die Methode, im Prüfstand die Anweisung der Konsole.
     */
    default boolean kannAusfuehren() {
        return false;
    }

    /** „Ausführen“ (Strg+Enter) im vorderen Modul; auf dem EDT. */
    default void ausfuehren() {
    }

    /** Das Studio wird beendet: freigeben, was das Modul hält; auf dem EDT. */
    default void beenden() {
    }

    /** Weitere Ansichten in Randzonen des Docks; sie öffnen und schließen mit dem Modul. */
    default List<Nebenansicht> nebenansichten() {
        return List.of();
    }
}
