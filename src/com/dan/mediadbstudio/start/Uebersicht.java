package com.dan.mediadbstudio.start;

import com.dan.mediadbstudio.Version;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Was die Startübersicht aus der Datenbank liest: Sitzung, Schema MEDIADB, Quellen,
 * Mediatabellen mit ihren Medien und Fassungen, letzter Ladelauf, Platz. Gelesen
 * vom {@link UebersichtLader}; reine Daten, ohne Oberfläche.
 */
public final class Uebersicht {

    /** Eine Quelle des Katalogs mit dem Zustand, den {@code mdb_quellen.zustand} meldet. */
    public record Quelle(String name, String titel, String art, String verzeichnis, String pfad, String zustand,
            String hinweis) {

        public boolean ok() {
            return "OK".equals(zustand);
        }
    }

    /** Eine Mediatabelle des Katalogs; {@code medien} ist bei einem Entwurf 0. */
    public record Tabelle(String name, String titel, String zustand, long medien) {

        public boolean angelegt() {
            return "ANGELEGT".equals(zustand);
        }
    }

    /** Fassungen einer Speicherart über alle Mediatabellen. */
    public record Fassungen(long anzahl, long bytes) {
    }

    /** Der letzte Ladelauf aus {@code MDB_LADELAUF}. */
    public record Ladelauf(long id, String tabelle, String zustand, String beginn, long sekunden, long geladen,
            long aktualisiert, long unveraendert, long fehler) {

        public long dateien() {
            return geladen + aktualisiert + unveraendert + fehler;
        }
    }

    // Sitzung
    public String benutzer = "";
    public String container = "";
    public boolean dba;

    // Schema MEDIADB
    public String schemaVersion;
    public String schemaStufe;
    public String schemaStand;

    // Katalog
    public final List<Quelle> quellen = new ArrayList<>();
    public final List<Tabelle> tabellen = new ArrayList<>();

    // Bestand über alle angelegten Mediatabellen
    public long medien;
    public final Map<String, Long> jeArt = new LinkedHashMap<>();
    public final Map<String, Fassungen> jeSpeicherart = new LinkedHashMap<>();
    public Ladelauf lauf;

    // Was das Studio später braucht
    public boolean ctxapp;
    public String ordxVersion;

    // Platz
    public long belegtBytes;
    public final Map<String, Long> jeTablespace = new LinkedHashMap<>();
    /** Kontingent je Tablespace in Byte; -1 = unbegrenzt. */
    public final Map<String, Long> kontingent = new LinkedHashMap<>();

    /** Was sich nicht lesen ließ (Teil: Meldung). */
    public final List<String> probleme = new ArrayList<>();
    /** Gelesen in ms. */
    public long dauerMs;

    public List<String> probleme() {
        return Collections.unmodifiableList(probleme);
    }

    /** Ist das Schema MEDIADB erreichbar? */
    public boolean schemaDa() {
        return schemaVersion != null;
    }

    /** Hat das Schema die Version, die dieses Studio erwartet? */
    public boolean schemaPasst() {
        return Version.SCHEMA_ERWARTET.equals(schemaVersion);
    }

    /** Ist die Datenbank auf dem Stand der Skripte unter {@code db/}? */
    public boolean standPasst() {
        return Version.SCHEMA_STAND.equals(schemaStand);
    }

    public long angelegt() {
        return tabellen.stream().filter(Tabelle::angelegt).count();
    }

    public long entwuerfe() {
        return tabellen.size() - angelegt();
    }

    public Fassungen fassungen(String speicherart) {
        return jeSpeicherart.getOrDefault(speicherart, new Fassungen(0, 0));
    }
}
