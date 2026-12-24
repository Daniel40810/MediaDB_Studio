package com.dan.mediadbstudio.tabellen;

import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.verbindung.Abfrage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Die Datenschicht des Moduls Mediatabellen: liest den Katalog und ändert ihn
 * ausschließlich über das Paket {@code MDB_TABELLEN} – das Studio schreibt
 * keine eigene DDL. Alle Methoden laufen auf dem Faden der Sitzung.
 */
public final class TabellenDienst {

    /** Die Arten einer eigenen Spalte, wie der Generator sie kennt. */
    public static final String[] ARTEN = {"TEXT", "ZAHL", "DATUM", "JANEIN", "AUSWAHL"};

    /** Eine eigene Spalte einer Mediatabelle. */
    public record Spalte(String name, String titel, String art, Integer laenge, boolean pflicht, String auswahl,
            int position, boolean angelegt) {

        /** Die Art lesbar, z. B. „Text, 100 Zeichen“ oder „Auswahl: ruhig | stürmisch“. */
        public String artText() {
            switch (art == null ? "" : art) {
                case "TEXT":
                    return "Text, " + (laenge == null ? 200 : laenge) + " Zeichen";
                case "ZAHL":
                    return "Zahl";
                case "DATUM":
                    return "Datum";
                case "JANEIN":
                    return "Ja/Nein";
                case "AUSWAHL":
                    return "Auswahl: " + (auswahl == null ? "" : auswahl.replace("|", " | "));
                default:
                    return String.valueOf(art);
            }
        }
    }

    /** Eine Mediatabelle des Katalogs mit ihren eigenen Spalten. */
    public record Mediatabelle(String name, String titel, String beschreibung, String zustand, long medien,
            List<Spalte> spalten) {

        public boolean angelegt() {
            return "ANGELEGT".equals(zustand);
        }

        public Spalte spalte(String spaltenname) {
            for (Spalte s : spalten) {
                if (s.name().equalsIgnoreCase(spaltenname)) {
                    return s;
                }
            }
            return null;
        }
    }

    /** Eine Zeile des DDL-Protokolls. */
    public record Zeile(String zeit, String vorgang, String ergebnis, String anweisung, String meldung) {
    }

    /** Der gelesene Katalog mit der Version des Schemas. */
    public record Stand(String schemaVersion, List<Mediatabelle> tabellen) {

        /** Passt das Schema zu diesem Studio? Sonst ändert das Modul nichts. */
        public boolean passt() {
            return Version.SCHEMA_ERWARTET.equals(schemaVersion);
        }

        public Mediatabelle tabelle(String name) {
            for (Mediatabelle t : tabellen) {
                if (t.name().equalsIgnoreCase(name)) {
                    return t;
                }
            }
            return null;
        }
    }

    private TabellenDienst() {
    }

    // ------------------------------------------------------------------ lesen

    /** Liest den Katalog in drei Anweisungen. */
    public static Stand lesen(Abfrage a) throws SQLException {
        String version = a.text("SELECT mdb_info.version FROM dual");
        Map<String, List<Spalte>> spalten = new LinkedHashMap<>();
        for (Object[] z : a.zeilen("SELECT t.name, s.name, s.titel, s.art, s.laenge, s.pflicht, s.auswahl, s.position,"
                + " s.zustand FROM mdb_spalte s JOIN mdb_mediatabelle t ON t.tabelle_id = s.tabelle_id"
                + " ORDER BY t.name, s.position, s.spalte_id")) {
            spalten.computeIfAbsent(text(z[0]), k -> new ArrayList<>()).add(new Spalte(text(z[1]), text(z[2]),
                    text(z[3]), z[4] instanceof Number ? ((Number) z[4]).intValue() : null, "J".equals(text(z[5])),
                    text(z[6]), z[7] instanceof Number ? ((Number) z[7]).intValue() : 0, "ANGELEGT".equals(text(z[8]))));
        }
        List<Mediatabelle> tabellen = new ArrayList<>();
        for (Object[] z : a.zeilen("SELECT name, titel, beschreibung, zustand, NVL(mdb_tabellen.anzahl(name), 0)"
                + " FROM mdb_mediatabelle ORDER BY name")) {
            String name = text(z[0]);
            tabellen.add(new Mediatabelle(name, text(z[1]), text(z[2]), text(z[3]),
                    z[4] instanceof Number ? ((Number) z[4]).longValue() : 0L,
                    List.copyOf(spalten.getOrDefault(name, List.of()))));
        }
        return new Stand(version, tabellen);
    }

    /** Die Anweisungen, die {@code anlegen} ausführt oder ausgeführt hat. */
    public static String ddl(Abfrage a, String name) throws SQLException {
        return a.text("SELECT mdb_tabellen.ddl(?) FROM dual", name);
    }

    /** Die letzten 200 Zeilen des DDL-Protokolls einer Mediatabelle, die jüngste zuerst. */
    public static List<Zeile> protokoll(Abfrage a, String name) throws SQLException {
        List<Zeile> l = new ArrayList<>();
        for (Object[] z : a.zeilen("SELECT TO_CHAR(zeitpunkt, 'DD.MM.YYYY HH24:MI:SS'), vorgang, ergebnis,"
                + " DBMS_LOB.SUBSTR(anweisung, 300, 1), meldung FROM mdb_protokoll WHERE tabelle = ?"
                + " ORDER BY protokoll_id DESC FETCH FIRST 200 ROWS ONLY", name)) {
            l.add(new Zeile(text(z[0]), text(z[1]), text(z[2]), einzeilig(text(z[3])), text(z[4])));
        }
        return l;
    }

    // ------------------------------------------------------------------ ändern (nur über MDB_TABELLEN)

    public static void entwerfen(Abfrage a, String name, String titel, String beschreibung) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.entwerfen(?, ?, ?); END;", name, titel, beschreibung);
    }

    public static void titelAendern(Abfrage a, String name, String titel, String beschreibung) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.titel_aendern(?, ?, ?); END;", name, titel, beschreibung);
    }

    public static void spalte(Abfrage a, String tabelle, Spalte s) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.spalte(?, ?, ?, ?, ?, ?, ?); END;", tabelle, s.name(), s.titel(), s.art(),
                s.laenge(), s.pflicht() ? "J" : "N", s.auswahl());
    }

    /** Ändert im Entwurf alles außer dem Namen. */
    public static void spalteAendern(Abfrage a, String tabelle, Spalte s) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.spalte_aendern(?, ?, ?, ?, ?, ?, ?); END;", tabelle, s.name(), s.titel(),
                s.art(), s.laenge(), s.pflicht() ? "J" : "N", s.auswahl());
    }

    /** Ändert nur den Titel einer Spalte – das geht auch nach dem Anlegen. */
    public static void spaltentitel(Abfrage a, String tabelle, String spalte, String titel) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.spalte_aendern(?, ?, ?); END;", tabelle, spalte, titel);
    }

    public static void spalteVerschieben(Abfrage a, String tabelle, String spalte, int position) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.spalte_verschieben(?, ?, ?); END;", tabelle, spalte, position);
    }

    public static void spalteEntfernen(Abfrage a, String tabelle, String spalte) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.spalte_entfernen(?, ?); END;", tabelle, spalte);
    }

    public static void anlegen(Abfrage a, String name) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.anlegen(?); END;", name);
    }

    public static void entfernen(Abfrage a, String name, boolean mitDaten) throws SQLException {
        a.ausfuehren("BEGIN mdb_tabellen.entfernen(?, ?); END;", name, mitDaten ? "J" : "N");
    }

    // ------------------------------------------------------------------ Prüfungen vor dem Weg zur Datenbank

    /**
     * Prüft einen Namen so, wie es das Paket tut – damit der Assistent es sagen kann, bevor er fragt.
     *
     * @return die Meldung oder {@code null}, wenn der Name taugt
     */
    public static String nameFehler(String name, int hoechstens, String was) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return "Der Name " + was + " fehlt.";
        }
        if (n.length() > hoechstens) {
            return "Der Name " + was + " hat höchstens " + hoechstens + " Zeichen.";
        }
        if (!n.toUpperCase(java.util.Locale.ROOT).matches("[A-Z][A-Z0-9_]*")) {
            return "Der Name " + was + " beginnt mit einem Buchstaben und besteht aus A–Z, 0–9 und _.";
        }
        return null;
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    private static String einzeilig(String s) {
        return s == null ? null : s.replaceAll("\\s+", " ").trim();
    }
}
