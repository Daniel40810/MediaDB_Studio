package com.dan.mediadbstudio.verbindung;

import com.dan.mediadbstudio.protokoll.Protokoll;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Eine zweite Verbindung mit dem Profil der aktiven Sitzung (Stufe D, Entscheidung D-3 A):
 * auf ihr läuft ein Ladelauf, damit die Sitzung frei bleibt und den Fortschritt nachlesen
 * kann. Ohne eigenen Faden – wer sie öffnet, arbeitet auf seinem Faden; abbrechen geht von
 * jedem Faden aus. AUTOCOMMIT ist aus; {@link #close()} rollt zurück und schließt.
 */
public final class Nebenverbindung implements AutoCloseable {

    private final Connection verbindung;
    private final Abfrage abfrage;
    private final String beschreibung;
    private volatile boolean zu;

    Nebenverbindung(Connection verbindung, String beschreibung) throws SQLException {
        this.verbindung = verbindung;
        this.abfrage = new Abfrage(verbindung);
        this.beschreibung = beschreibung;
        verbindung.setAutoCommit(false);
    }

    public Abfrage abfrage() {
        return abfrage;
    }

    public String beschreibung() {
        return beschreibung;
    }

    /** Bricht die laufende Anweisung ab (ORA-01013); von jedem Faden aus. */
    public boolean abbrechen() {
        return abfrage.abbrechen();
    }

    public boolean geschlossen() {
        return zu;
    }

    @Override
    public void close() {
        if (zu) {
            return;
        }
        zu = true;
        try {
            if (!verbindung.isClosed()) {
                try {
                    verbindung.rollback();
                } catch (SQLException ignoriert) {
                    // die Verbindung ist ohnehin weg
                }
                verbindung.close();
            }
        } catch (SQLException | RuntimeException x) {
            Protokoll.warnung("Zweite Verbindung nicht sauber geschlossen: " + Protokoll.kurz(x));
        }
    }
}
