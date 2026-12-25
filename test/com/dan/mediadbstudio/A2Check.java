package com.dan.mediadbstudio;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import oracle.jdbc.OracleBfile;
import oracle.jdbc.OracleResultSet;

/**
 * Stufe A2 – Tabellen-Generator: Prüfung gegen die echte Datenbank, als MEDIADB.
 *
 * <p>Der Lauf legt die Mediatabelle {@code A2CHECK} wirklich an (Entscheidung 7 zu A2), prüft
 * sie und entfernt sie wieder:</p>
 *
 * <ol>
 *   <li>Schema: Version 0.2.0, die Objekte des Generators da und gültig.</li>
 *   <li>Entwurf: entwerfen, fünf eigene Spalten, die DDL-Vorschau; noch kein Objekt im Schema.
 *       Dazu die Fehlerfälle des Entwurfs.</li>
 *   <li>Anlegen: Tabellen, Sequenzen, Trigger, Sichten, Indizes da und gültig; LOBs als
 *       SecureFile; eigene Spalten mit den richtigen Typen; Protokoll.</li>
 *   <li>Daten: ein Medium mit Beschreibung, drei Fassungen (BFILE, URL, BLOB), zwei Marken;
 *       die Prüfbedingungen; der BFILE-Wert aus den Sichten, gelesen über JDBC.</li>
 *   <li>Spalten später: hinzufügen, Pflichtspalte bei Daten, entfernen nur wenn leer.</li>
 *   <li>Löschen und Entfernen: Fassungen und Marken gehen mit dem Medium; entfernen mit
 *       Daten nur ausdrücklich; danach ist nichts mehr da.</li>
 *   <li>Nichts geblieben: Katalog und Objekte wie vorher.</li>
 * </ol>
 *
 * <p>DDL lässt sich nicht zurückrollen. Bricht der Lauf ab, entfernt er {@code A2CHECK} am
 * Ende trotzdem; ein Rest aus einem früheren Lauf wird am Anfang entfernt. Was bleibt, sind
 * die Zeilen in {@code MDB_PROTOKOLL} – das ist ihr Zweck.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), anmelden als MEDIADB.
 * Protokoll: {@code docs/pruefung/a2_check.txt}.</p>
 */
public final class A2Check {

    private static final String PROTOKOLL = "a2_check.txt";
    private static final String T = "A2CHECK";
    private static final String AUSWAHL = "1 - Einstieg|2 - Arbeiten|3 - Vertiefen|Für Könner|Rock'n'Roll";

    private final Pruefer p = new Pruefer("MediaDB_Studio · A2 Check – Tabellen-Generator");
    private Connection c;
    private String letzte;
    private long protokollVorher;
    private boolean aktuell;

    public static void main(String[] args) {
        System.exit(new A2Check().laufen());
    }

    int laufen() {
        try {
            c = Anmeldung.verbinden(p, "MediaDB_Studio · A2 Check", "mediadb", "MEDIADB",
                    "Anmelden als MEDIADB. Der Lauf legt die Mediatabelle A2CHECK an<br>"
                            + "und entfernt sie am Ende wieder.");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (c == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        try {
            c.setAutoCommit(false);
            schritt("1 Schema", this::schema);
            if (!aktuell) {
                p.info("abgebrochen – mit einem älteren Stand der Datenbank sagt der Rest nichts aus");
                return p.ende(PROTOKOLL);
            }
            String vorher = schnappschuss();
            schritt("2 Entwurf", this::entwurf);
            schritt("3 Anlegen", this::anlegen);
            schritt("4 Daten", this::daten);
            schritt("5 Spalten später", this::spalten);
            schritt("6 Löschen und Entfernen", this::entfernen);
            p.abschnitt("7 Nichts geblieben");
            aufraeumen(false);
            p.gleich("Katalog und Objekte vorher = nachher", vorher, schnappschuss());
            p.gleich("Quellen des Katalogs unberührt", "6", eins("SELECT COUNT(*) FROM mdb_quelle"));
            p.info("neue Zeilen in MDB_PROTOKOLL: " + eins("SELECT COUNT(*) FROM mdb_protokoll WHERE protokoll_id > ?",
                    protokollVorher) + " (bleiben stehen)");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
                c.rollback();
                c.close();
            } catch (SQLException ignoriert) {
                // Verbindung ist ohnehin weg
            }
        }
        return p.ende(PROTOKOLL);
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    /** Entfernt A2CHECK und die Namen der Fehlerfälle, falls sie im Katalog stehen. */
    private void aufraeumen(boolean melden) throws SQLException {
        if (!aktuell) {
            return;
        }
        c.rollback();
        if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = ?", T))) {
            rufe("BEGIN mdb_tabellen.entfernen(?, 'J'); END;", T);
            if (melden) {
                p.info("Rest eines früheren Laufs entfernt: " + T);
            }
        }
        streicheFehlversuche(melden);
    }

    /**
     * Streicht Entwürfe, die nur entstehen, wenn ein Fehlerfall nicht abgelehnt wurde – sonst blieben
     * sie im Katalog liegen und verfälschten den nächsten Lauf.
     */
    private void streicheFehlversuche(boolean melden) throws SQLException {
        String reste = eins("SELECT LISTAGG(name, ', ') WITHIN GROUP (ORDER BY name) FROM mdb_mediatabelle"
                + " WHERE zustand = 'ENTWURF' AND name IN ('BÄR', 'bild', 'SELECT', 'MDB_X', '1X')");
        if (reste != null) {
            aendere("DELETE FROM mdb_mediatabelle WHERE zustand = 'ENTWURF'"
                    + " AND name IN ('BÄR', 'bild', 'SELECT', 'MDB_X', '1X')");
            c.commit();
            if (melden) {
                p.info("Entwürfe aus nicht abgelehnten Fehlerfällen gestrichen: " + reste);
            }
        }
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT COUNT(*) FROM mdb_mediatabelle") + " Mediatabellen · "
                + eins("SELECT COUNT(*) FROM mdb_spalte") + " Spalten · "
                + eins("SELECT COUNT(*) FROM user_objects") + " Objekte";
    }

    private String objekte() throws SQLException {
        return eins("SELECT LISTAGG(anzahl || ' ' || object_type, ', ') WITHIN GROUP (ORDER BY object_type)"
                + " FROM (SELECT object_type, COUNT(*) anzahl FROM user_objects"
                + " WHERE object_name LIKE 'A2CHECK%' AND object_type <> 'LOB' GROUP BY object_type)");
    }

    // ================================================================ 1 Schema

    private void schema() throws SQLException {
        p.gleich("angemeldet als MEDIADB", "MEDIADB", eins("SELECT USER FROM dual"));
        aktuell = standAktuell();
        if (!aktuell) {
            return;
        }
        String[] v = zeilen("SELECT mdb_info.version, mdb_info.stufe, mdb_info.teilstufe FROM dual").get(0);
        p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, v[0]);
        p.info("Stufe " + v[1] + ", Teilstufe " + v[2] + " · Sortierung der Sitzung (NLS_SORT): "
                + eins("SELECT value FROM nls_session_parameters WHERE parameter = 'NLS_SORT'"));
        List<String> soll = Arrays.asList("MDB_MEDIATABELLE TABLE", "MDB_MEDIATABELLE_BIU TRIGGER",
                "MDB_MEDIATABELLE_SEQ SEQUENCE", "MDB_PROTOKOLL TABLE", "MDB_PROTOKOLL_BI TRIGGER",
                "MDB_PROTOKOLL_SEQ SEQUENCE", "MDB_SPALTE TABLE", "MDB_SPALTE_BI TRIGGER", "MDB_SPALTE_SEQ SEQUENCE",
                "MDB_TABELLEN PACKAGE", "MDB_TABELLEN PACKAGE BODY", "MDB_V_MEDIATABELLE VIEW");
        List<String> fehlt = new ArrayList<>(soll);
        List<String> ungueltig = new ArrayList<>();
        for (String[] r : zeilen("SELECT object_name || ' ' || object_type, status FROM user_objects"
                + " WHERE object_name LIKE 'MDB\\_%' ESCAPE '\\' AND object_type NOT IN ('INDEX', 'LOB')")) {
            fehlt.remove(r[0]);
            if (!"VALID".equals(r[1])) {
                ungueltig.add(r[0]);
            }
        }
        p.pruefe("alle " + soll.size() + " Objekte des Generators sind da", fehlt.isEmpty(),
                fehlt.isEmpty() ? null : "es fehlen " + fehlt);
        p.pruefe("alle Objekte des Katalogs sind gültig", ungueltig.isEmpty(),
                ungueltig.isEmpty() ? null : "ungültig: " + ungueltig);
        for (String[] r : zeilen("SELECT name, type, line, text FROM user_errors ORDER BY name, type, sequence")) {
            p.info("    " + r[0] + " (" + r[1] + ") Zeile " + r[2] + ": " + r[3].trim());
        }
        aufraeumen(true);
        protokollVorher = Long.parseLong(eins("SELECT NVL(MAX(protokoll_id), 0) FROM mdb_protokoll"));
    }

    // ================================================================ 2 Entwurf

    private void entwurf() throws Exception {
        rufe("BEGIN mdb_tabellen.entwerfen(?, ?, ?); END;", "a2check", "Prüftabelle für A2", "wird wieder entfernt");
        rufe("BEGIN mdb_tabellen.spalte(?, 'reihe', 'Reihe', 'text', 100, 'j'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'STAFFEL', 'Staffel', 'AUSWAHL', NULL, 'N', ?); END;", T, AUSWAHL);
        rufe("BEGIN mdb_tabellen.spalte(?, 'FOLGE', 'Folge', 'ZAHL'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'ERSTELLT', 'Erstellt am', 'DATUM'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte(?, 'FREIGEGEBEN', 'Freigegeben', 'JANEIN'); END;", T);
        p.gleich("Entwurf im Katalog: Name groß, Titel mit Umlaut, Zustand, fünf Spalten",
                "A2CHECK · Prüftabelle für A2 · ENTWURF · 5",
                eins("SELECT name || ' · ' || titel || ' · ' || zustand || ' · ' || eigene_spalten"
                        + " FROM mdb_v_mediatabelle WHERE name = ?", T));
        p.gleich("Spalten in der Reihenfolge der Eingabe, Vorgaben gesetzt",
                "REIHE TEXT 100 J, STAFFEL AUSWAHL  N, FOLGE ZAHL  N, ERSTELLT DATUM  N, FREIGEGEBEN JANEIN  N",
                eins("SELECT LISTAGG(s.name || ' ' || s.art || ' ' || s.laenge || ' ' || s.pflicht, ', ')"
                        + " WITHIN GROUP (ORDER BY s.position) FROM mdb_spalte s JOIN mdb_mediatabelle t"
                        + " ON t.tabelle_id = s.tabelle_id WHERE t.name = ?", T));
        p.gleich("ein Entwurf erzeugt noch kein Objekt", null, objekte());
        p.gleich("anzahl eines Entwurfs ist leer", null, eins("SELECT mdb_tabellen.anzahl(?) FROM dual", T));

        String ddl = text("SELECT mdb_tabellen.ddl(?) FROM dual", T);
        List<String> fehlt = new ArrayList<>();
        for (String stueck : new String[] {"CREATE TABLE a2check (", "CREATE TABLE a2check_fassung (",
                "CREATE TABLE a2check_marke (", "CREATE SEQUENCE a2check_seq", "CREATE OR REPLACE VIEW a2check_v AS",
                "CREATE OR REPLACE VIEW a2check_fassung_v AS", "VARCHAR2(100 CHAR) NOT NULL",
                "CONSTRAINT a2check_freigegeben_ck CHECK (freigegeben IN ('J', 'N'))", "'Für Könner', 'Rock''n''Roll'",
                "LOB (inhalt) STORE AS SECUREFILE", "ON DELETE CASCADE", "COMMENT ON TABLE a2check IS"}) {
            if (ddl == null || !ddl.contains(stueck)) {
                fehlt.add(stueck);
            }
        }
        p.pruefe("DDL-Vorschau nennt Tabellen, Sequenzen, Sichten, eigene Spalten und Prüfbedingungen", fehlt.isEmpty(),
                fehlt.isEmpty() ? (ddl.length() + " Zeichen") : "es fehlt " + fehlt);
        p.gleich("DDL-Vorschau: vier Trigger (seit E1 mit dem der Suche), je mit / abgeschlossen", 4,
                ddl == null ? -1 : ddl.split("\n/\n", -1).length - 1);

        p.pruefe("reserviertes Wort als Name: ORA-20906",
                scheitert(20906, "BEGIN mdb_tabellen.entwerfen('SELECT', 't'); END;"), letzte);
        p.pruefe("Name mit MDB_: ORA-20906", scheitert(20906, "BEGIN mdb_tabellen.entwerfen('MDB_X', 't'); END;"), letzte);
        p.pruefe("Name mit 21 Zeichen: ORA-20906",
                scheitert(20906, "BEGIN mdb_tabellen.entwerfen('ABCDEFGHIJKLMNOPQRSTU', 't'); END;"), letzte);
        p.pruefe("Name beginnt mit Ziffer: ORA-20906",
                scheitert(20906, "BEGIN mdb_tabellen.entwerfen('1X', 't'); END;"), letzte);
        p.pruefe("Name mit Umlaut: ORA-20906", scheitert(20906, "BEGIN mdb_tabellen.entwerfen('BÄR', 't'); END;"), letzte);
        p.pruefe("Name in Kleinbuchstaben direkt in den Katalog: Prüfbedingung (auch bei deutscher Sortierung)",
                scheitert(2290, "INSERT INTO mdb_mediatabelle (name, titel) VALUES ('bild', 't')"), letzte);
        streicheFehlversuche(true);
        p.pruefe("Name steht schon im Katalog: ORA-20911",
                scheitert(20911, "BEGIN mdb_tabellen.entwerfen('A2CHECK', 't'); END;"), letzte);
        p.pruefe("eigene Spalte mit Namen des festen Kerns: ORA-20914",
                scheitert(20914, "BEGIN mdb_tabellen.spalte('A2CHECK', 'TITEL', 't', 'TEXT'); END;"), letzte);
        p.pruefe("unbekannte Spaltenart: ORA-20914",
                scheitert(20914, "BEGIN mdb_tabellen.spalte('A2CHECK', 'X1', 't', 'BILD'); END;"), letzte);
        p.pruefe("Textlänge 5000: ORA-20914",
                scheitert(20914, "BEGIN mdb_tabellen.spalte('A2CHECK', 'X1', 't', 'TEXT', 5000); END;"), letzte);
        p.pruefe("Länge bei ZAHL: ORA-20914",
                scheitert(20914, "BEGIN mdb_tabellen.spalte('A2CHECK', 'X1', 't', 'ZAHL', 10); END;"), letzte);
        p.pruefe("AUSWAHL ohne Werte: ORA-20914",
                scheitert(20914, "BEGIN mdb_tabellen.spalte('A2CHECK', 'X1', 't', 'AUSWAHL'); END;"), letzte);
        p.pruefe("AUSWAHL mit doppeltem Wert: ORA-20914", scheitert(20914,
                "BEGIN mdb_tabellen.spalte('A2CHECK', 'X1', 't', 'AUSWAHL', NULL, 'N', 'a|b|a'); END;"), letzte);
        p.pruefe("reserviertes Wort als Spalte: ORA-20906",
                scheitert(20906, "BEGIN mdb_tabellen.spalte('A2CHECK', 'COMMENT', 't', 'TEXT'); END;"), letzte);
        p.pruefe("Spalte zweimal: ORA-20911",
                scheitert(20911, "BEGIN mdb_tabellen.spalte('A2CHECK', 'FOLGE', 't', 'ZAHL'); END;"), letzte);
        p.pruefe("Spalte für unbekannte Mediatabelle: ORA-20910",
                scheitert(20910, "BEGIN mdb_tabellen.spalte('GIBTSNICHT', 'X1', 't', 'ZAHL'); END;"), letzte);
        p.pruefe("unbekannte Spalte entfernen: ORA-20915",
                scheitert(20915, "BEGIN mdb_tabellen.spalte_entfernen('A2CHECK', 'GIBTSNICHT'); END;"), letzte);

        rufe("BEGIN mdb_tabellen.spalte(?, 'ZUVIEL', 'Zu viel', 'TEXT'); END;", T);
        rufe("BEGIN mdb_tabellen.spalte_entfernen(?, 'zuviel'); END;", T);
        p.gleich("im Entwurf lässt sich eine Spalte wieder streichen", "5",
                eins("SELECT eigene_spalten FROM mdb_v_mediatabelle WHERE name = ?", T));
    }

    // ================================================================ 3 Anlegen

    private void anlegen() throws Exception {
        rufe("BEGIN mdb_tabellen.anlegen(?); END;", "a2check");
        p.gleich("Zustand nach anlegen, erzeugt_am gesetzt, Spalten angelegt", "ANGELEGT · 1 · 5",
                eins("SELECT t.zustand || ' · ' || NVL2(t.erzeugt_am, 1, 0) || ' · ' || (SELECT COUNT(*) FROM mdb_spalte s"
                        + " WHERE s.tabelle_id = t.tabelle_id AND s.zustand = 'ANGELEGT') FROM mdb_mediatabelle t"
                        + " WHERE t.name = ?", T));
        p.gleich("erzeugte Objekte (seit E1 mit zwei Text-Indizes und dem Trigger der Suche)",
                "9 INDEX, 3 SEQUENCE, 3 TABLE, 4 TRIGGER, 2 VIEW", objekte());
        p.gleich("alle erzeugten Objekte gültig", "0",
                eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE 'A2CHECK%' AND status <> 'VALID'"));
        p.gleich("LOBs als SecureFile in MEDIADB_DATA (seit E3 mit den Eigenschaften der Fassungen)",
                "A2CHECK.TEXT YES MEDIADB_DATA, A2CHECK_FASSUNG.EIGENSCHAFTEN YES MEDIADB_DATA,"
                        + " A2CHECK_FASSUNG.INHALT YES MEDIADB_DATA",
                eins("SELECT LISTAGG(table_name || '.' || column_name || ' ' || securefile || ' ' || tablespace_name, ', ')"
                        + " WITHIN GROUP (ORDER BY table_name, column_name) FROM user_lobs WHERE table_name LIKE"
                        + " 'A2CHECK%'"));
        p.gleich("eigene Spalten mit Typ, Länge und Pflicht",
                "ERSTELLT DATE Y, FOLGE NUMBER Y, FREIGEGEBEN CHAR Y, REIHE VARCHAR2 100 N, STAFFEL VARCHAR2 100 Y",
                eins("SELECT LISTAGG(column_name || ' ' || data_type || CASE WHEN data_type = 'VARCHAR2' THEN ' ' ||"
                        + " char_length END || ' ' || nullable, ', ') WITHIN GROUP (ORDER BY column_name)"
                        + " FROM user_tab_columns WHERE table_name = 'A2CHECK' AND column_name IN"
                        + " ('REIHE', 'STAFFEL', 'FOLGE', 'ERSTELLT', 'FREIGEGEBEN')"));
        p.gleich("Protokoll: 19 Anweisungen ANLEGEN (seit E1 mit den dreien der Suche), alle OK", "19 · 0",
                eins("SELECT SUM(CASE WHEN ergebnis = 'OK' THEN 1 ELSE 0 END) || ' · ' || SUM(CASE WHEN ergebnis = 'OK'"
                        + " THEN 0 ELSE 1 END) FROM mdb_protokoll WHERE protokoll_id > ? AND tabelle = ?"
                        + " AND vorgang = 'ANLEGEN'", protokollVorher, T));
        p.gleich("anzahl einer leeren Tabelle", "0", eins("SELECT mdb_tabellen.anzahl(?) FROM dual", T));
        p.pruefe("ein zweites Mal anlegen: ORA-20912", scheitert(20912, "BEGIN mdb_tabellen.anlegen('A2CHECK'); END;"),
                letzte);
        p.pruefe("eine Mediatabelle, deren Namen A2CHECK schon belegt (A2CHECK_FASSUNG): ORA-20911",
                scheitert(20911, "BEGIN mdb_tabellen.entwerfen('A2CHECK_FASSUNG', 't'); END;"), letzte);
    }

    // ================================================================ 4 Daten

    private void daten() throws Exception {
        String quelle = eins("SELECT quelle_id FROM mdb_quelle WHERE name = 'VIDEOS_ORD'");
        File ordner = new File("../ORD_Studio/docs/videos").getCanonicalFile();
        File[] filme = ordner.listFiles((d, n) -> n.endsWith(".mp4") && !n.contains("_ohne_stimme"));
        if (quelle == null || filme == null || filme.length == 0) {
            p.pruefe("Quelle VIDEOS_ORD und ein Film im Ordner", false, ordner.getPath());
            return;
        }
        Arrays.sort(filme);
        File film = filme[0];

        aendere("INSERT INTO a2check (kennung, titel, art, reihe, staffel, folge, erstellt, freigegeben,"
                + " text_quelle_id, text_datei) VALUES ('P1', 'Prüfmedium Größe', 'FILM', 'ORD_Studio', 'Rock''n''Roll',"
                + " 1, DATE '2026-12-24', 'J', ?, 'videos.json')", quelle);
        String medium = eins("SELECT medium_id FROM a2check WHERE kennung = 'P1'");
        p.pruefe("Medium angelegt, Trigger vergibt den Schlüssel, Auswahlwert mit Apostroph geht", medium != null,
                "medium_id " + medium);

        p.pruefe("unbekannte Art: Prüfbedingung", scheitert(2290,
                "INSERT INTO a2check (kennung, titel, art, reihe) VALUES ('P2', 't', 'HOLOGRAMM', 'r')"), letzte);
        p.pruefe("Wert außerhalb der Auswahl: Prüfbedingung", scheitert(2290,
                "INSERT INTO a2check (kennung, titel, reihe, staffel) VALUES ('P2', 't', 'r', '9 - Gibt es nicht')"), letzte);
        p.pruefe("Ja/Nein mit X: Prüfbedingung", scheitert(2290,
                "INSERT INTO a2check (kennung, titel, reihe, freigegeben) VALUES ('P2', 't', 'r', 'X')"), letzte);
        p.pruefe("Pflichtspalte leer: ORA-01400",
                scheitert(1400, "INSERT INTO a2check (kennung, titel) VALUES ('P2', 't')"), letzte);
        p.pruefe("Kennung zweimal: eindeutig",
                scheitert(1, "INSERT INTO a2check (kennung, titel, reihe) VALUES ('P1', 't', 'r')"), letzte);
        p.pruefe("Textdatei ohne Quelle: Prüfbedingung", scheitert(2290,
                "INSERT INTO a2check (kennung, titel, reihe, text_datei) VALUES ('P2', 't', 'r', 'x.txt')"), letzte);
        p.pruefe("Quelle, die es nicht gibt: Fremdschlüssel", scheitert(2291,
                "INSERT INTO a2check (kennung, titel, reihe, text_quelle_id, text_datei) VALUES ('P2', 't', 'r', -1, 'x')"),
                letzte);

        aendere("INSERT INTO a2check_fassung (medium_id, bezeichnung, hauptfassung, speicherart, quelle_id, datei,"
                + " dateiname, mime, bytes) VALUES (?, 'mit Stimme', 'J', 'BFILE', ?, ?, ?, 'video/mp4', ?)", medium,
                quelle, film.getName(), film.getName(), film.length());
        aendere("INSERT INTO a2check_fassung (medium_id, bezeichnung, speicherart, url) VALUES (?, 'im Netz', 'URL',"
                + " 'https://example.org/film.mp4')", medium);
        aendere("INSERT INTO a2check_fassung (medium_id, bezeichnung, speicherart, inhalt, dateiname, mime, bytes)"
                + " VALUES (?, 'Notiz', 'BLOB', UTL_RAW.CAST_TO_RAW('MediaDB'), 'notiz.txt', 'text/plain', 7)", medium);
        p.gleich("drei Fassungen: BFILE, URL und BLOB (7 Byte)", "3 · 7",
                eins("SELECT COUNT(*) || ' · ' || MAX(DBMS_LOB.GETLENGTH(inhalt)) FROM a2check_fassung WHERE medium_id = ?",
                        medium));

        p.pruefe("zweite Hauptfassung: eindeutig", scheitert(1, "INSERT INTO a2check_fassung (medium_id, bezeichnung,"
                + " hauptfassung, speicherart, url) VALUES (" + medium + ", 'zweite', 'J', 'URL', 'https://example.org/x')"),
                letzte);
        p.pruefe("Bezeichnung zweimal je Medium: eindeutig", scheitert(1, "INSERT INTO a2check_fassung (medium_id,"
                + " bezeichnung, speicherart, url) VALUES (" + medium + ", 'im Netz', 'URL', 'https://example.org/x')"),
                letzte);
        p.pruefe("BLOB ohne Inhalt: Prüfbedingung", scheitert(2290, "INSERT INTO a2check_fassung (medium_id,"
                + " bezeichnung, speicherart) VALUES (" + medium + ", 'leer', 'BLOB')"), letzte);
        p.pruefe("BFILE mit URL dazu: Prüfbedingung", scheitert(2290, "INSERT INTO a2check_fassung (medium_id,"
                + " bezeichnung, speicherart, quelle_id, datei, url) VALUES (" + medium + ", 'beides', 'BFILE', " + quelle
                + ", 'x.mp4', 'https://example.org/x')"), letzte);
        p.pruefe("unbekannte Speicherart: Prüfbedingung", scheitert(2290, "INSERT INTO a2check_fassung (medium_id,"
                + " bezeichnung, speicherart, url) VALUES (" + medium + ", 'ftp', 'FTP', 'ftp://example.org/x')"), letzte);
        p.pruefe("SHA-256 in Großbuchstaben: Prüfbedingung (auch bei deutscher Sortierung)", scheitert(2290,
                "UPDATE a2check_fassung SET sha256 = RPAD('A', 64, 'A') WHERE medium_id = " + medium
                        + " AND bezeichnung = 'Notiz'"), letzte);
        p.pruefe("SHA-256 mit 63 Stellen: Prüfbedingung", scheitert(2290, "UPDATE a2check_fassung SET sha256 ="
                + " RPAD('a', 63, 'a') WHERE medium_id = " + medium + " AND bezeichnung = 'Notiz'"), letzte);
        aendere("UPDATE a2check_fassung SET sha256 = RPAD('0a', 64, 'f') WHERE medium_id = ? AND bezeichnung = 'Notiz'",
                medium);

        aendere("INSERT INTO a2check_marke (medium_id, art, ab_ms, text) VALUES (?, 'KAPITEL', 0, 'Vorspann')", medium);
        aendere("INSERT INTO a2check_marke (medium_id, art, ab_ms, text) VALUES (?, 'TEXT', 1000, 'Willkommen …')", medium);
        p.pruefe("unbekannte Markenart: Prüfbedingung", scheitert(2290, "INSERT INTO a2check_marke (medium_id, art,"
                + " ab_ms, text) VALUES (" + medium + ", 'WERBUNG', 0, 'x')"), letzte);
        p.pruefe("Marke vor dem Anfang: Prüfbedingung", scheitert(2290, "INSERT INTO a2check_marke (medium_id, art,"
                + " ab_ms, text) VALUES (" + medium + ", 'KAPITEL', -1, 'x')"), letzte);

        p.gleich("Sicht A2CHECK_V: Quelle, Zähler, eigene Spalte, Umlaut im Titel",
                "VIDEOS_ORD · MEDIADB_VIDEOS_ORD · 3 · 2 · Rock'n'Roll · Prüfmedium Größe",
                eins("SELECT text_quelle || ' · ' || text_verzeichnis || ' · ' || fassungen || ' · ' || marken || ' · '"
                        + " || staffel || ' · ' || titel FROM a2check_v WHERE kennung = 'P1'"));
        File json = new File(ordner, "videos.json");
        p.gleich("BFILE aus A2CHECK_V (Beschreibung), gelesen über JDBC: SHA-256 wie die Datei", sha(json),
                bfileSha("SELECT text_zeiger FROM a2check_v WHERE kennung = 'P1'"));
        long t0 = System.nanoTime();
        String dort = bfileSha("SELECT zeiger FROM a2check_fassung_v WHERE kennung = 'P1' AND speicherart = 'BFILE'");
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.pruefe("BFILE aus A2CHECK_FASSUNG_V (Film), gelesen über JDBC: SHA-256 wie die Datei", sha(film).equals(dort),
                film.getName() + " · " + String.format(Locale.GERMANY, "%.1f MB", film.length() / 1048576.0) + " in "
                        + ms + " ms");
        p.gleich("Fassungen ohne Datei haben keinen BFILE-Wert", "2", eins("SELECT COUNT(*) FROM a2check_fassung_v"
                + " WHERE kennung = 'P1' AND zeiger IS NULL"));

        aendere("UPDATE a2check SET titel = 'Prüfmedium, geändert' WHERE kennung = 'P1'");
        p.pruefe("Trigger setzt geaendert_am beim Ändern",
                eins("SELECT geaendert_am FROM a2check WHERE kennung = 'P1'") != null, null);
        c.commit();
        p.gleich("anzahl nach dem Speichern", "1", eins("SELECT mdb_tabellen.anzahl(?) FROM dual", T));
    }

    // ================================================================ 5 Spalten später

    private void spalten() throws Exception {
        rufe("BEGIN mdb_tabellen.spalte(?, 'NOTIZ', 'Notiz', 'TEXT'); END;", T);
        p.gleich("neue Spalte in Tabelle und Sicht, Vorgabe 200 Zeichen", "A2CHECK 200, A2CHECK_V 200",
                eins("SELECT LISTAGG(table_name || ' ' || char_length, ', ') WITHIN GROUP (ORDER BY table_name)"
                        + " FROM user_tab_columns WHERE table_name IN ('A2CHECK', 'A2CHECK_V') AND column_name = 'NOTIZ'"));
        p.gleich("nach dem Hinzufügen sind Sichten und Trigger gültig", null, eins("SELECT LISTAGG(object_name, ', ')"
                + " WITHIN GROUP (ORDER BY object_name) FROM user_objects WHERE object_name LIKE 'A2CHECK%'"
                + " AND status <> 'VALID'"));
        p.gleich("Katalog führt sie als angelegt", "6 · ANGELEGT",
                eins("SELECT (SELECT eigene_spalten FROM mdb_v_mediatabelle WHERE name = 'A2CHECK') || ' · ' || s.zustand"
                        + " FROM mdb_spalte s WHERE s.name = 'NOTIZ'"));
        p.pruefe("Pflichtspalte in eine Tabelle mit Medien: ORA-20914", scheitert(20914,
                "BEGIN mdb_tabellen.spalte('A2CHECK', 'MUSS', 'Muss', 'ZAHL', NULL, 'J'); END;"), letzte);
        p.pruefe("Spalte mit Werten entfernen: ORA-20913",
                scheitert(20913, "BEGIN mdb_tabellen.spalte_entfernen('A2CHECK', 'REIHE'); END;"), letzte);
        rufe("BEGIN mdb_tabellen.spalte_entfernen(?, 'NOTIZ'); END;", T);
        p.gleich("leere Spalte entfernt: aus Tabelle, Sicht und Katalog", "0 · 5",
                eins("SELECT (SELECT COUNT(*) FROM user_tab_columns WHERE table_name IN ('A2CHECK', 'A2CHECK_V')"
                        + " AND column_name = 'NOTIZ') || ' · ' || (SELECT eigene_spalten FROM mdb_v_mediatabelle"
                        + " WHERE name = 'A2CHECK') FROM dual"));
        p.gleich("Sichten und Trigger danach gültig", null, eins("SELECT LISTAGG(object_name, ', ') WITHIN GROUP"
                + " (ORDER BY object_name) FROM user_objects WHERE object_name LIKE 'A2CHECK%' AND status <> 'VALID'"));
        p.gleich("Sicht liefert das Medium weiter", "P1", eins("SELECT kennung FROM a2check_v"));
    }

    // ================================================================ 6 Löschen und Entfernen

    private void entfernen() throws Exception {
        p.pruefe("entfernen mit Medien darin: ORA-20913", scheitert(20913, "BEGIN mdb_tabellen.entfernen('A2CHECK'); END;"),
                letzte);
        aendere("DELETE FROM a2check WHERE kennung = 'P1'");
        p.gleich("Medium gelöscht: Fassungen und Marken gehen mit", "0 · 0",
                eins("SELECT (SELECT COUNT(*) FROM a2check_fassung) || ' · ' || (SELECT COUNT(*) FROM a2check_marke)"
                        + " FROM dual"));
        c.rollback();
        p.gleich("nach ROLLBACK ist das Medium wieder da", "1 · 3 · 2",
                eins("SELECT (SELECT COUNT(*) FROM a2check) || ' · ' || (SELECT COUNT(*) FROM a2check_fassung) || ' · '"
                        + " || (SELECT COUNT(*) FROM a2check_marke) FROM dual"));
        rufe("BEGIN mdb_tabellen.entfernen(?, 'J'); END;", T);
        p.gleich("entfernen mit p_mit_daten => 'J': kein Objekt bleibt", null, objekte());
        p.gleich("Katalog ohne A2CHECK", "0 · 0",
                eins("SELECT (SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'A2CHECK') || ' · ' || (SELECT COUNT(*)"
                        + " FROM mdb_spalte s WHERE NOT EXISTS (SELECT 1 FROM mdb_mediatabelle t"
                        + " WHERE t.tabelle_id = s.tabelle_id)) FROM dual"));
        p.gleich("nichts im Papierkorb (PURGE)", "0", eins("SELECT COUNT(*) FROM user_recyclebin"
                + " WHERE original_name LIKE 'A2CHECK%'"));
        p.gleich("Protokoll: acht Anweisungen ENTFERNEN, alle OK", "8 · 0",
                eins("SELECT SUM(CASE WHEN ergebnis = 'OK' THEN 1 ELSE 0 END) || ' · ' || SUM(CASE WHEN ergebnis = 'OK'"
                        + " THEN 0 ELSE 1 END) FROM mdb_protokoll WHERE protokoll_id > ? AND tabelle = ?"
                        + " AND vorgang = 'ENTFERNEN'", protokollVorher, T));
        p.pruefe("unbekannte Mediatabelle entfernen: ORA-20910",
                scheitert(20910, "BEGIN mdb_tabellen.entfernen('A2CHECK'); END;"), letzte);

        rufe("BEGIN mdb_tabellen.entwerfen(?, 'nur ein Entwurf'); END;", T);
        rufe("BEGIN mdb_tabellen.entfernen(?); END;", T);
        p.gleich("ein Entwurf lässt sich ohne Weiteres entfernen", "0",
                eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = ?", T));
    }

    // ================================================================ Hilfen

    /** Vergleicht den Stand der Datenbank mit dem der Skripte; {@code false}, wenn install.sql neu laufen muss. */
    private boolean standAktuell() {
        String stand;
        try {
            stand = eins("SELECT mdb_info.stand FROM dual");
        } catch (SQLException x) {
            stand = "älter (kennt noch keinen Stand)";
        }
        boolean ok = p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand);
        if (!ok) {
            p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als SYSTEM @db/install.sql ausführen"
                    + " und den Check wiederholen.");
        }
        return ok;
    }

    private boolean scheitert(int code, String sql) {
        letzte = "lief ohne Fehler durch";
        try {
            try (CallableStatement cs = c.prepareCall(sql)) {
                cs.execute();
            }
            return false;
        } catch (SQLException x) {
            letzte = kurz(x);
            return x.getErrorCode() == code;
        }
    }

    private void rufe(String sql, Object... werte) throws SQLException {
        try (CallableStatement cs = c.prepareCall(sql)) {
            for (int i = 0; i < werte.length; i++) {
                cs.setObject(i + 1, werte[i]);
            }
            cs.execute();
        }
    }

    private void aendere(String sql, Object... werte) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                ps.setObject(i + 1, werte[i]);
            }
            ps.executeUpdate();
        }
    }

    private List<String[]> zeilen(String sql, Object... werte) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                ps.setObject(i + 1, werte[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                List<String[]> aus = new ArrayList<>();
                while (rs.next()) {
                    String[] z = new String[n];
                    for (int i = 0; i < n; i++) {
                        z[i] = rs.getString(i + 1);
                    }
                    aus.add(z);
                }
                return aus;
            }
        }
    }

    private String eins(String sql, Object... werte) throws SQLException {
        List<String[]> z = zeilen(sql, werte);
        return z.isEmpty() ? null : z.get(0)[0];
    }

    /** Liest einen CLOB als Text. */
    private String text(String sql, Object... werte) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                ps.setObject(i + 1, werte[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Clob k = rs.getClob(1);
                if (k == null) {
                    return null;
                }
                try {
                    return k.getSubString(1, (int) k.length());
                } finally {
                    k.free();
                }
            }
        }
    }

    /** Liest die Datei hinter einem BFILE-Wert über JDBC und gibt ihre SHA-256 zurück. */
    private String bfileSha(String sql) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                return "(keine Zeile)";
            }
            OracleBfile b = rs.unwrap(OracleResultSet.class).getBfile(1);
            if (b == null) {
                return "(kein BFILE-Wert)";
            }
            b.openFile();
            try (InputStream in = b.getBinaryStream()) {
                return sha(in);
            } finally {
                b.closeFile();
            }
        }
    }

    private static String kurz(SQLException x) {
        StringBuilder s = new StringBuilder();
        for (String z : String.valueOf(x.getMessage()).split("\\R")) {
            String t = z.trim();
            if (!t.isEmpty() && !t.startsWith("ORA-06512") && !t.startsWith("https://")) {
                s.append(s.length() == 0 ? "" : " – ").append(t);
            }
        }
        return s.toString();
    }

    private static String sha(File datei) throws Exception {
        try (InputStream in = new FileInputStream(datei)) {
            return sha(in);
        }
    }

    private static String sha(InputStream in) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] puffer = new byte[256 * 1024];
        int n;
        while ((n = in.read(puffer)) > 0) {
            md.update(puffer, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) {
            s.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        }
        return s.toString();
    }
}
