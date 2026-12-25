package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.eigenschaften.EigenschaftenDienst;
import java.math.BigDecimal;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spielt nach, was beim Anlegen von Medien in der Datenbank geschieht: Es beantwortet die Aufrufe von {@code MDB_MEDIEN}
 * für eine Mediatabelle, die es nur im Film gibt, und danach die Fragen der Bibliothek nach ihrem Bestand. Größe,
 * SHA-256 und Eigenschaften sind echt; die Eigenschaften liest dieselbe Engine wie in der Datenbank.
 */
final class Medienspiel {

    /** Der Inhalt einer Datei, auf die eine Quelle oder eine Adresse zeigt; {@code null}, wenn es sie nicht gibt. */
    interface Dateien {
        byte[] von(String quelle, String datei) throws java.io.IOException;
    }

    private static final class Medium {
        long id;
        String kennung;
        String titel;
        String art;
        String schlagworte;
        String sprache;
        Object dauer;
        final Map<String, String> werte = new LinkedHashMap<>();
        final List<Fassung> fassungen = new ArrayList<>();
        String geaendert;
    }

    private static final class Fassung {
        long id;
        String bezeichnung;
        boolean haupt;
        String speicherart;
        String quelle;
        String datei;
        String url;
        String name;
        byte[] inhalt;
        String eigenschaften;
        String gelesenVon;

        /** Von einer Adresse kennt die Datenbank weder Größe noch Prüfsumme. */
        boolean bekannt() {
            return !"URL".equals(speicherart);
        }
    }

    private final Abspieler datenbank;
    private final Dateien dateien;
    private final String tabelle;
    private final String klein;
    private final List<String> spalten;
    private final String zeit;
    private final Map<String, String> vorgemerkt = new LinkedHashMap<>();
    private final List<Medium> medien = new ArrayList<>();
    private java.util.function.LongConsumer zahl = n -> { };
    private long naechstes;
    private long naechsteFassung;

    /**
     * @param spalten die eigenen Spalten in der Reihenfolge des Katalogs
     * @param zeit    wann alles angelegt wurde, wie die Bibliothek es zeigt
     */
    Medienspiel(Abspieler datenbank, Inhalte inhalte, Dateien dateien, String tabelle, List<String> spalten, String zeit) {
        this.datenbank = datenbank;
        this.dateien = dateien;
        this.tabelle = tabelle;
        this.klein = tabelle.toLowerCase(Locale.ROOT);
        this.spalten = spalten;
        this.zeit = zeit;
        datenbank.ergaenze(this::antworte);
        inhalte.ergaenze((t, id) -> tabelle.equals(t) ? alleFassungen().filter(f -> f.id == id).map(f -> f.inhalt).findFirst().orElse(null) : null);
    }

    /** Hört mit, wie viele Medien es gibt – für den Katalog. */
    void beiAnzahl(java.util.function.LongConsumer c) {
        zahl = c;
    }

    private java.util.stream.Stream<Fassung> alleFassungen() {
        return medien.stream().flatMap(m -> m.fassungen.stream());
    }

    // ------------------------------------------------------------------ antworten

    private Map<String, Object> antworte(String sql, List<Object> p) {
        try {
            return switch (sql) {
                case "BEGIN mdb_medien.werte_verwerfen; END;" -> {
                    vorgemerkt.clear();
                    yield getan();
                }
                case "BEGIN mdb_medien.wert(?, ?); END;" -> {
                    vorgemerkt.put((String) p.get(0), (String) p.get(1));
                    yield getan();
                }
                case "SELECT mdb_laden.art(?) FROM dual" -> tafel(1, List.of(liste(art((String) p.get(0)))));
                case "BEGIN ? := mdb_medien.anlegen(?, ?, ?, ?, ?, ?, ?); END;" -> aus(anlegen(p));
                case "BEGIN ? := mdb_medien.fassung_inhalt(?, ?, ?, ?, ?); END;" -> aus(fassung(p, "BLOB", null, (String) p.get(3), null));
                case "BEGIN ? := mdb_medien.fassung_verweis(?, ?, ?, ?, ?); END;" -> aus(fassung(p, "BFILE", (String) p.get(3), (String) p.get(4), null));
                case "BEGIN ? := mdb_medien.fassung_adresse(?, ?, ?, ?); END;" -> aus(fassung(p, "URL", null, null, (String) p.get(3)));
                case "BEGIN ? := mdb_eigenschaften.lies(?, ?); END;" -> tabelle.equals(p.get(0)) ? aus(lies(zahl(p.get(1)))) : null;
                case "COMMIT", "ROLLBACK" -> getan();
                default -> lesen(sql.replaceAll("\\s+", " ").trim(), p);
            };
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final Pattern NACH_MEDIUM = Pattern.compile("WHERE medium_id = \\?");

    private Map<String, Object> lesen(String s, List<Object> p) {
        if (s.equals("SELECT COUNT(*) FROM " + klein + " m")) {
            return tafel(1, List.of(liste(BigDecimal.valueOf(medien.size()))));
        }
        if (s.startsWith("SELECT s.medium_id, s.kennung") && s.contains(" FROM " + klein + "_fassung f") && !s.contains(" LIKE ")) {
            List<List<Object>> l = new ArrayList<>();
            medien.stream().sorted(java.util.Comparator.comparing(m -> m.kennung)).forEach(m -> l.add(liste(BigDecimal.valueOf(m.id), m.kennung, m.titel, m.art, m.dauer,
                    BigDecimal.valueOf(m.fassungen.size()), m.fassungen.isEmpty() ? null : String.join(" ", m.fassungen.stream().map(f -> f.speicherart)
                            .distinct().sorted().toList()))));
            return tafel(7, l);
        }
        Matcher m = NACH_MEDIUM.matcher(s);
        if (!m.find()) {
            return null;
        }
        Medium x = medien.stream().filter(y -> y.id == zahl(p.get(0))).findFirst().orElse(null);
        if (s.startsWith("SELECT medium_id, kennung") && s.contains(" FROM " + klein + "_v ")) {
            List<List<Object>> l = new ArrayList<>();
            if (x != null) {
                List<Object> z = liste(BigDecimal.valueOf(x.id), x.kennung, x.titel, x.art, x.schlagworte, x.sprache, x.dauer, null, null, null, null,
                        null, zeit, x.geaendert);
                spalten.forEach(k -> z.add(x.werte.get(k)));
                l.add(z);
            }
            return tafel(14 + spalten.size(), l);
        }
        if (s.startsWith("SELECT fassung_id, bezeichnung") && s.contains(" FROM " + klein + "_fassung_v ")) {
            List<List<Object>> l = new ArrayList<>();
            if (x != null) {
                for (Fassung f : x.fassungen) {
                    l.add(liste(BigDecimal.valueOf(f.id), f.bezeichnung, f.haupt ? "J" : "N", f.speicherart, f.quelle, f.datei, f.url, f.name, mime(f.name),
                            f.bekannt() ? BigDecimal.valueOf(f.inhalt.length) : null, f.bekannt() ? sha256(f.inhalt) : null, BigDecimal.valueOf(l.size() + 1L), zeit,
                            null, f.eigenschaften, f.eigenschaften == null ? null : zeit, f.gelesenVon));
                }
            }
            return tafel(17, l);
        }
        if (s.contains(" FROM " + klein + "_marke ")) {
            return tafel(3, List.of());
        }
        if (s.equals("SELECT text FROM " + klein + " WHERE medium_id = ?")) {
            return tafel(1, List.of(liste((Object) null)));
        }
        if (s.startsWith("SELECT fassung_id FROM " + klein + "_fassung WHERE medium_id = ? AND (eigenschaften IS NULL")) {
            List<List<Object>> l = new ArrayList<>();
            if (x != null) {
                x.fassungen.stream().filter(f -> f.eigenschaften == null).forEach(f -> l.add(liste(BigDecimal.valueOf(f.id))));
            }
            return tafel(1, l);
        }
        return null;
    }

    // ------------------------------------------------------------------ schreiben

    private long anlegen(List<Object> p) {
        Medium m = new Medium();
        m.id = ++naechstes;
        m.kennung = (String) p.get(1);
        m.titel = (String) p.get(2);
        m.art = p.get(3) == null ? "SONSTIGES" : (String) p.get(3);
        m.schlagworte = (String) p.get(4);
        m.sprache = (String) p.get(5);
        m.dauer = p.get(6);
        m.werte.putAll(vorgemerkt);
        vorgemerkt.clear();
        medien.add(m);
        zahl.accept(medien.size());
        return m.id;
    }

    private long fassung(List<Object> p, String speicherart, String quelle, String datei, String url) throws java.io.IOException {
        Medium m = medien.stream().filter(y -> y.id == zahl(p.get(1))).findFirst().orElseThrow();
        Fassung f = new Fassung();
        f.id = ++naechsteFassung;
        f.bezeichnung = (String) p.get(2);
        f.haupt = m.fassungen.isEmpty();
        f.speicherart = speicherart;
        f.quelle = quelle;
        f.url = url;
        f.name = url == null ? datei : url.substring(url.lastIndexOf('/') + 1);
        f.datei = "BFILE".equals(speicherart) ? datei : null;
        f.inhalt = "BLOB".equals(speicherart) ? datenbank.hochgeladen() : dateien.von(quelle == null ? url : quelle, f.name);
        if (f.inhalt == null) {
            throw new java.io.IOException("Dazu gibt es im Film keine Datei: " + p);
        }
        if (f.bekannt()) {
            f.eigenschaften = EigenschaftenDienst.analysiere(f.inhalt, f.name);
            f.gelesenVon = "ORDX";
        }
        m.fassungen.add(f);
        return f.id;
    }

    /** Eine Adresse liest nicht die Datenbank, sondern das Studio; im Film kommt der Inhalt aus der Datei. */
    private String lies(long id) {
        Fassung f = alleFassungen().filter(y -> y.id == id).findFirst().orElseThrow();
        f.eigenschaften = EigenschaftenDienst.analysiere(f.inhalt, f.name);
        f.gelesenVon = f.bekannt() ? "ORDX" : "STUDIO";
        return EigenschaftenDienst.GELESEN;
    }

    // ------------------------------------------------------------------ Hilfen

    private static String endung(String name) {
        return name == null ? "" : name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private static String art(String name) {
        return switch (endung(name)) {
            case "jpg", "jpeg", "png" -> "BILD";
            case "mp4" -> "FILM";
            case "pdf", "txt", "docx" -> "DOKUMENT";
            default -> "SONSTIGES";
        };
    }

    private static String mime(String name) {
        return switch (endung(name)) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "mp4" -> "video/mp4";
            case "pdf" -> "application/pdf";
            case "txt" -> "text/plain";
            default -> "application/octet-stream";
        };
    }

    private static String sha256(byte[] b) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long zahl(Object o) {
        return Ergebnis.zahl(o).longValue();
    }

    private static Map<String, Object> getan() {
        return new LinkedHashMap<>(Map.of("anzahl", 1));
    }

    private static Map<String, Object> aus(Object wert) {
        return new LinkedHashMap<>(Map.of("anzahl", 1, "aus", Map.of("1", wert instanceof Long l ? BigDecimal.valueOf(l) : wert)));
    }

    /** Ein Ergebnis mit so vielen Spalten; Texte und Zahlen nimmt das Studio, wie sie sind. */
    private static Map<String, Object> tafel(int breite, List<List<Object>> zeilen) {
        List<Object> k = new ArrayList<>();
        for (int i = 1; i <= breite; i++) {
            k.add(List.of("S" + i, BigDecimal.valueOf(Types.VARCHAR), "VARCHAR2"));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("spalten", k);
        m.put("zeilen", new ArrayList<Object>(zeilen));
        return m;
    }

    private static List<Object> liste(Object... o) {
        return new ArrayList<>(java.util.Arrays.asList(o));
    }
}
