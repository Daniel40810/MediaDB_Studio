package com.dan.mediadbstudio.film;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Spielt nach, was beim Anlegen einer Mediatabelle in der Datenbank geschieht. Der Mitschnitt hat nur gelesen und jede
 * Änderung abgewiesen; hier beantwortet diese Klasse die Aufrufe von {@code MDB_TABELLEN} und führt den Katalog im
 * {@link Abspieler} nach. Die DDL ist die aufgezeichnete einer vorhandenen Mediatabelle, mit Namen, Titel und eigenen
 * Spalten der neuen – so schreibt sie auch der Generator in {@code db/30_generator/33_mdb_tabellen.sql}.
 */
final class Katalogspiel {

    private static final String SPALTEN = "SELECT t.name, s.name, s.titel, s.art, s.laenge, s.pflicht, s.auswahl, s.position, s.zustand FROM mdb_spalte s"
            + " JOIN mdb_mediatabelle t ON t.tabelle_id = s.tabelle_id ORDER BY t.name, s.position, s.spalte_id";
    private static final String TABELLEN = "SELECT name, titel, beschreibung, zustand, NVL(mdb_tabellen.anzahl(name), 0) FROM mdb_mediatabelle ORDER BY name";
    private static final String DDL = "SELECT mdb_tabellen.ddl(?) FROM dual";
    private static final String PROTOKOLL = "SELECT TO_CHAR(zeitpunkt, 'DD.MM.YYYY HH24:MI:SS'), vorgang, ergebnis, DBMS_LOB.SUBSTR(anweisung, 300, 1), meldung"
            + " FROM mdb_protokoll WHERE tabelle = ? ORDER BY protokoll_id DESC FETCH FIRST 200 ROWS ONLY";

    private final Abspieler datenbank;
    private final String vorbild;
    private final Map<String, Object> spaltenVorher;
    private final Map<String, Object> tabellenVorher;
    private final String ddlVorher;
    private final String titelVorher;
    /** Name, Titel, Beschreibung, Zustand, Zahl der Medien. */
    private List<Object> tabelle;
    /** Je Spalte: Name, Titel, Art, Länge, Pflicht, Auswahl. */
    private final List<List<Object>> spalten = new ArrayList<>();

    Katalogspiel(Abspieler datenbank, String vorbild) {
        this.datenbank = datenbank;
        this.vorbild = vorbild;
        spaltenVorher = datenbank.antwort(SPALTEN, List.of());
        tabellenVorher = datenbank.antwort(TABELLEN, List.of());
        ddlVorher = (String) zeilen(datenbank.antwort(DDL, List.of(vorbild))).get(0).get(0);
        titelVorher = (String) zeilen(tabellenVorher).stream().filter(z -> vorbild.equals(z.get(0))).findFirst().orElseThrow().get(1);
        datenbank.ergaenze(this::antworte);
    }

    /** Stellt eine Mediatabelle hin, die es schon gibt – etwa die aus dem Film davor. Je Spalte: Name, Titel, Art, Länge, Pflicht, Auswahl. */
    void vorhanden(String name, String titel, String beschreibung, List<List<Object>> eigene) {
        tabelle = liste(name, titel, beschreibung, "ANGELEGT", BigDecimal.ZERO);
        spalten.addAll(eigene);
        nachfuehren();
    }

    /** Wie viele Medien der Katalog für die neue Mediatabelle nennt. */
    void anzahl(long n) {
        tabelle.set(4, BigDecimal.valueOf(n));
        nachfuehren();
    }

    private Map<String, Object> antworte(String sql, List<Object> p) {
        switch (sql) {
            case "BEGIN mdb_tabellen.entwerfen(?, ?, ?); END;" -> tabelle = liste(p.get(0), p.get(1), p.get(2), "ENTWURF", BigDecimal.ZERO);
            case "BEGIN mdb_tabellen.spalte(?, ?, ?, ?, ?, ?, ?); END;" -> spalten.add(liste(p.get(1), p.get(2), p.get(3), p.get(4), p.get(5), p.get(6)));
            case "BEGIN mdb_tabellen.anlegen(?); END;" -> tabelle.set(3, "ANGELEGT");
            default -> {
                return null;
            }
        }
        nachfuehren();
        return new LinkedHashMap<>(Map.of("anzahl", 1));
    }

    private void nachfuehren() {
        String name = (String) tabelle.get(0);
        datenbank.setze(TABELLEN, List.of(), mit(tabellenVorher, List.of(tabelle)));
        List<List<Object>> s = new ArrayList<>();
        for (List<Object> z : spalten) {
            List<Object> l = liste(name);
            l.addAll(z);
            l.add(BigDecimal.valueOf(s.size() + 1L));
            l.add(tabelle.get(3));
            s.add(l);
        }
        datenbank.setze(SPALTEN, List.of(), mit(spaltenVorher, s));
        Map<String, Object> d = new LinkedHashMap<>(datenbank.antwort(DDL, List.of(vorbild)));
        String text = ddl();
        d.put("zeilen", List.of(List.of(text)));
        datenbank.setze(DDL, List.of(name), d);
        datenbank.setze(PROTOKOLL, List.of(name), protokoll());
    }

    private String ddl() {
        String n = ((String) tabelle.get(0)).toLowerCase(Locale.ROOT);
        String t = ddlVorher.replace(vorbild.toLowerCase(Locale.ROOT), n).replace(titelVorher, (String) tabelle.get(1));
        String vor = "  geaendert_am     DATE,\n";
        String nach = "  CONSTRAINT " + n + "_pk";
        int a = t.indexOf(vor) + vor.length();
        StringBuilder eigene = new StringBuilder();
        for (List<Object> z : spalten) {
            eigene.append("  ").append(definition(n, z)).append(",\n");
        }
        return t.substring(0, a) + eigene + t.substring(t.indexOf(nach, a));
    }

    /** Wie {@code spaltendef} im Generator, für die Arten, die in den Filmen vorkommen. */
    private static String definition(String tabelle, List<Object> z) {
        String n = ((String) z.get(0)).toLowerCase(Locale.ROOT);
        String art = switch ((String) z.get(2)) {
            case "TEXT" -> "VARCHAR2(" + (z.get(3) == null ? "200" : Ergebnis.zeichen(z.get(3))) + " CHAR)";
            case "DATUM" -> "DATE";
            case "AUSWAHL" -> "VARCHAR2(100 CHAR)";
            default -> throw new IllegalArgumentException("Art " + z.get(2) + " kommt noch in keinem Film vor");
        };
        String d = String.format("%-16s ", n) + art + ("J".equals(z.get(4)) ? " NOT NULL" : "");
        if ("AUSWAHL".equals(z.get(2))) {
            List<String> w = new ArrayList<>();
            for (String x : ((String) z.get(5)).split("\\|")) {
                w.add("'" + x.trim() + "'");
            }
            d += " CONSTRAINT " + tabelle + "_" + n + "_ck CHECK (" + n + " IN (" + String.join(", ", w) + "))";
        }
        return d;
    }

    /** Das Protokoll des Anlegens: dieselben Anweisungen wie beim Vorbild. */
    private Map<String, Object> protokoll() {
        Map<String, Object> m = new LinkedHashMap<>(datenbank.antwort(PROTOKOLL, List.of(vorbild)));
        List<List<Object>> l = new ArrayList<>();
        if ("ANGELEGT".equals(tabelle.get(3))) {
            for (List<Object> z : zeilen(m)) {
                if ("ANLEGEN".equals(z.get(1))) {
                    List<Object> k = new ArrayList<>(z);
                    k.set(3, ((String) z.get(3)).replace(vorbild.toLowerCase(Locale.ROOT), ((String) tabelle.get(0)).toLowerCase(Locale.ROOT))
                            .replace(titelVorher, (String) tabelle.get(1)));
                    l.add(k);
                }
            }
        }
        m.put("zeilen", l);
        return m;
    }

    private static Map<String, Object> mit(Map<String, Object> vorher, List<List<Object>> dazu) {
        Map<String, Object> m = new LinkedHashMap<>(vorher);
        List<List<Object>> l = new ArrayList<>(zeilen(vorher));
        l.addAll(dazu);
        l.sort(Comparator.comparing(z -> (String) z.get(0)));
        m.put("zeilen", l);
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<List<Object>> zeilen(Map<String, Object> m) {
        return (List<List<Object>>) m.get("zeilen");
    }

    static List<Object> liste(Object... o) {
        return new ArrayList<>(java.util.Arrays.asList(o));
    }
}
