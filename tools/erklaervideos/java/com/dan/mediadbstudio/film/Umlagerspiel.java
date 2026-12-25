package com.dan.mediadbstudio.film;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Spielt nach, was beim Umlagern in der Datenbank geschieht: Es beantwortet die Aufrufe von {@code MDB_UMLAGERN} für eine
 * Mediatabelle, die es nur im Film gibt, und führt ihr Protokoll. Gelesen und geschrieben wird wirklich, in einem Ordner
 * unter dem Heimordner des Films; geprüft wird mit SHA-256, wie in {@code db/80_umlagern/83_mdb_umlagern.sql}.
 */
final class Umlagerspiel {

    private static final String PROTOKOLL = "SELECT * FROM (SELECT TO_CHAR(zeitpunkt, 'DD.MM.YYYY HH24:MI:SS'), kennung, bezeichnung, von, nach, herkunft, ziel,"
            + " bytes, ergebnis, meldung FROM mdb_umlagerung WHERE tabelle = ? ORDER BY umlagerung_id DESC) WHERE ROWNUM <= ?";
    private static final String DRINNEN = "in der Datenbank";

    /** Ein Fehler, wie ihn das Paket meldet: Nummer und Text. */
    private static final class Abgelehnt extends Exception {
        private static final long serialVersionUID = 1L;
        private final int nummer;

        Abgelehnt(int nummer, String text) {
            super(text);
            this.nummer = nummer;
        }
    }

    private final String tabelle;
    private final Medienspiel medien;
    private final String quelle;
    private final File ordner;
    /** Neueste zuerst. */
    private final List<List<Object>> protokoll = new ArrayList<>();
    private String zeit;
    private long lauf = 20;

    /**
     * @param quelle die eine Quelle der Mediatabelle, zum Schreiben
     * @param ordner ihr Ordner im Film
     * @param zeit   wann geschieht, was im Film geschieht: {@code TT.MM.JJJJ HH:MM:SS}
     */
    Umlagerspiel(Abspieler datenbank, String tabelle, Medienspiel medien, String quelle, File ordner, String zeit) {
        this.tabelle = tabelle;
        this.medien = medien;
        this.quelle = quelle;
        this.ordner = ordner;
        this.zeit = zeit;
        datenbank.ergaenze(this::antworte);
    }

    void jetzt(String t) {
        zeit = t;
    }

    private Map<String, Object> antworte(String sql, List<Object> p) {
        String s = sql.replaceAll("\\s+", " ").trim();
        String klein = tabelle.toLowerCase(Locale.ROOT);
        if (s.startsWith("SELECT f.fassung_id, f.medium_id, m.kennung, m.titel") && s.contains(" FROM " + klein + "_fassung f")) {
            return Medienspiel.tafel(12, medien.kandidaten());
        }
        if (s.equals(PROTOKOLL) && tabelle.equals(p.get(0))) {
            return Medienspiel.tafel(10, protokoll);
        }
        return switch (s) {
            case "BEGIN ? := mdb_umlagern.lauf; END;" -> new LinkedHashMap<>(Map.of("anzahl", 1, "aus", Map.of("1", BigDecimal.valueOf(++lauf))));
            case "BEGIN mdb_umlagern.einlagern(?, ?, ?); END;" -> tue(zahl(p.get(1)), "BLOB", this::einlagern);
            case "BEGIN mdb_umlagern.auslagern(?, ?, ?, ?, ?); END;" -> tue(zahl(p.get(1)), "BFILE", (id, l) -> auslagern(id, l, (String) p.get(3)));
            default -> null;
        };
    }

    private interface Schritt {
        /** Nennt das Ziel in Worten. */
        String tun(long fassungId, Medienspiel.Lage vorher) throws Abgelehnt, IOException;
    }

    /** Ein Schritt mit seiner Zeile im Protokoll – auch dann, wenn er scheitert. */
    private Map<String, Object> tue(long id, String nach, Schritt s) {
        Medienspiel.Lage l = medien.lage(id);
        try {
            String ziel = s.tun(id, l);
            protokoll.add(0, liste(zeit, l.kennung(), l.bezeichnung(), l.speicherart(), nach, l.ort(), ziel, BigDecimal.valueOf(medien.lage(id).inhalt().length), "OK", null));
            return new LinkedHashMap<>(Map.of("anzahl", 1));
        } catch (Abgelehnt x) {
            String text = "ORA-" + x.nummer + ": " + x.getMessage();
            protokoll.add(0, liste(zeit, l.kennung(), l.bezeichnung(), l.speicherart(), nach, l.ort(), null, null, "FEHLER", text));
            return new LinkedHashMap<>(Map.of("fehler", Map.of("text", text, "status", "72000", "nummer", BigDecimal.valueOf(x.nummer))));
        } catch (IOException x) {
            throw new IllegalStateException(x);
        }
    }

    private String einlagern(long id, Medienspiel.Lage l) throws Abgelehnt, IOException {
        File f = new File(ordner, l.datei());
        if (!f.isFile()) {
            throw new Abgelehnt(20904, "Die Datei " + l.datei() + " gibt es in der Quelle " + quelle + " nicht.");
        }
        byte[] b = Files.readAllBytes(f.toPath());
        if (!Medienspiel.pruefsumme(b).equals(Medienspiel.pruefsumme(l.inhalt()))) {
            throw new Abgelehnt(20943, "Die Datei " + l.datei() + " in " + quelle + " ist anders, als die Fassung sie kennt (SHA-256) - erst im Abgleich auffrischen,"
                    + " dann einlagern.");
        }
        medien.einlagern(id, b);
        return DRINNEN;
    }

    private String auslagern(long id, Medienspiel.Lage l, String name) throws Abgelehnt, IOException {
        String datei = name == null ? l.datei() : name;
        File f = new File(ordner, datei);
        if (f.isFile() && !Medienspiel.pruefsumme(Files.readAllBytes(f.toPath())).equals(Medienspiel.pruefsumme(l.inhalt()))) {
            throw new Abgelehnt(20931, "In der Quelle " + quelle + " liegt schon eine Datei " + datei + " mit anderem Inhalt - sie bleibt, wie sie ist. Bitte einen anderen"
                    + " Dateinamen nennen: in der Bibliothek, Blatt Fassungen, Umlagern.");
        }
        Files.write(f.toPath(), l.inhalt());
        medien.auslagern(id, quelle, datei);
        return quelle + "/" + datei;
    }

    private static long zahl(Object o) {
        return Ergebnis.zahl(o).longValue();
    }

    private static List<Object> liste(Object... o) {
        return new ArrayList<>(java.util.Arrays.asList(o));
    }
}
