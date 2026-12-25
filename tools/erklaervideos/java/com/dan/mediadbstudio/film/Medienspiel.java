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
        String textdatei;
        String text;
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
    private String spaeter;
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
        this.spaeter = zeit;
        datenbank.ergaenze(this::antworte);
        inhalte.ergaenze((t, id) -> tabelle.equals(t) ? inhalt(id) : null);
    }

    /** Wann geschieht, was im Film geschieht. */
    void jetzt(String t) {
        spaeter = t;
    }

    /** Hört mit, wie viele Medien es gibt – für den Katalog. */
    void beiAnzahl(java.util.function.LongConsumer c) {
        zahl = c;
    }

    /** Stellt ein Medium hin, das es schon gibt – etwa das aus dem Film davor; seine Fassungen folgen mit {@link #eingelagert} und den anderen. */
    long vorhanden(String kennung, String titel, String art, Map<String, String> werte) {
        vorgemerkt.putAll(werte);
        return anlegen(liste(tabelle, kennung, titel, art, null, null, null));
    }

    void eingelagert(long medium, String bezeichnung, String datei, byte[] inhalt) throws java.io.IOException {
        Fassung f = neu(medium, bezeichnung, "BLOB");
        f.name = datei;
        f.inhalt = inhalt;
        lies(f.id);
    }

    void verwiesen(long medium, String bezeichnung, String quelle, String datei) throws java.io.IOException {
        fassung(liste(tabelle, medium, bezeichnung), "BFILE", quelle, datei, null);
    }

    void adresse(long medium, String bezeichnung, String url) throws java.io.IOException {
        lies(fassung(liste(tabelle, medium, bezeichnung), "URL", null, null, url));
    }

    /** Gibt einem Medium seine Textdatei in MEDIEN, wie „Textdatei anlegen …“. */
    String textdatei(long medium, String text) {
        return textAnlegen(medium(medium), text);
    }

    // ------------------------------------------------------------------ für den Abgleich

    /**
     * Was die Mediatabelle von einer Datei weiß, auf die sie zeigt.
     *
     * @param fassungId {@code null} für eine Textdatei
     */
    record Verweis(String datei, long mediumId, Long fassungId, String kennung, String bezeichnung, Long bytes, String sha256) {
    }

    /** Die Textdateien (nur in MEDIEN) und Verweise in eine Quelle, nach Kennung. */
    List<Verweis> verweise(String quelle) {
        List<Verweis> l = new ArrayList<>();
        List<Medium> sortiert = medien.stream().sorted(java.util.Comparator.comparing(m -> m.kennung)).toList();
        for (Medium m : sortiert) {
            if (m.textdatei != null && "MEDIEN".equals(quelle)) {
                l.add(new Verweis(m.textdatei, m.id, null, m.kennung, null, null, sha256(m.text.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
            }
        }
        for (Medium m : sortiert) {
            for (Fassung f : m.fassungen) {
                if ("BFILE".equals(f.speicherart) && quelle.equals(f.quelle)) {
                    l.add(new Verweis(f.datei, m.id, f.id, m.kennung, f.bezeichnung, (long) f.inhalt.length, sha256(f.inhalt)));
                }
            }
        }
        return l;
    }

    /** Wie {@code mdb_abgleich.medium_aus_datei}: ein Medium mit einem Verweis, benannt nach der Datei. */
    long ausDatei(String quelle, String datei) throws java.io.IOException {
        String stamm = datei.lastIndexOf('.') > 0 ? datei.substring(0, datei.lastIndexOf('.')) : datei;
        vorgemerkt.clear();
        long m = anlegen(liste(tabelle, quelle + "/" + stamm, stamm.replaceAll("[_-]+", " ").trim(), art(datei), null, null, null));
        verwiesen(m, "Original", quelle, datei);
        return m;
    }

    /** Wie {@code mdb_abgleich.fassung_auffrischen}: Größe, SHA-256 und Eigenschaften neu aus der Datei. */
    void auffrischen(long fassungId) throws java.io.IOException {
        Fassung f = alleFassungen().filter(y -> y.id == fassungId).findFirst().orElseThrow();
        f.inhalt = dateien.von(f.quelle, f.datei);
        lies(fassungId);
    }

    // ------------------------------------------------------------------ für das Umlagern

    /** Alle Fassungen, wie das Blatt „Umlagern“ sie liest. */
    List<List<Object>> kandidaten() {
        List<List<Object>> l = new ArrayList<>();
        medien.stream().sorted(java.util.Comparator.comparing(m -> m.kennung)).forEach(m -> m.fassungen.forEach(f -> l.add(liste(BigDecimal.valueOf(f.id),
                BigDecimal.valueOf(m.id), m.kennung, m.titel, f.bezeichnung, f.haupt ? "J" : "N", f.speicherart, f.quelle, f.datei, f.url, f.name,
                f.bekannt() ? BigDecimal.valueOf(f.inhalt.length) : null))));
        return l;
    }

    /** Eine Fassung, wie das Umlagern sie vorfindet: Kennung, Bezeichnung, Speicherart, Ort in Worten. */
    record Lage(String kennung, String bezeichnung, String speicherart, String ort, String datei, byte[] inhalt) {
    }

    Lage lage(long fassungId) {
        Medium m = medien.stream().filter(x -> x.fassungen.stream().anyMatch(f -> f.id == fassungId)).findFirst().orElseThrow();
        Fassung f = m.fassungen.stream().filter(y -> y.id == fassungId).findFirst().orElseThrow();
        String ort = switch (f.speicherart) {
            case "BFILE" -> f.quelle + "/" + f.datei;
            case "URL" -> f.url;
            default -> "in der Datenbank";
        };
        return new Lage(m.kennung, f.bezeichnung, f.speicherart, ort, f.name, f.inhalt);
    }

    /** Aus dem Verweis wird eine eingelagerte Fassung. */
    void einlagern(long fassungId, byte[] inhalt) {
        Fassung f = alleFassungen().filter(y -> y.id == fassungId).findFirst().orElseThrow();
        f.speicherart = "BLOB";
        f.inhalt = inhalt;
        f.quelle = null;
        f.datei = null;
    }

    /** Aus der eingelagerten Fassung wird ein Verweis. */
    void auslagern(long fassungId, String quelle, String datei) {
        Fassung f = alleFassungen().filter(y -> y.id == fassungId).findFirst().orElseThrow();
        f.speicherart = "BFILE";
        f.quelle = quelle;
        f.datei = datei;
        f.name = datei;
    }

    static String pruefsumme(byte[] b) {
        return sha256(b);
    }

    static String artVon(String datei) {
        return art(datei);
    }

    /** Ein Verweis liefert, was jetzt in seiner Datei steht, nicht, was beim Lesen darin stand. */
    private byte[] inhalt(long id) throws java.io.IOException {
        Fassung f = alleFassungen().filter(y -> y.id == id).findFirst().orElse(null);
        return f == null ? null : "BFILE".equals(f.speicherart) ? dateien.von(f.quelle, f.datei) : f.inhalt;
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
                case "SELECT mdb_medien.text_vorschlag(?, ?) FROM dual" -> tafel(1, List.of(liste(vorschlag(medium(p.get(1))))));
                case "BEGIN ? := mdb_medien.text_anlegen(?, ?, ?); END;" -> aus(textAnlegen(medium(p.get(1)), (String) p.get(2)));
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
                boolean mit = x.textdatei != null;
                List<Object> z = liste(BigDecimal.valueOf(x.id), x.kennung, x.titel, x.art, x.schlagworte, x.sprache, x.dauer, mit ? "MEDIEN" : null, x.textdatei,
                        mit ? sha256(x.text.getBytes(java.nio.charset.StandardCharsets.UTF_8)) : null, x.geaendert, mit ? BigDecimal.valueOf(x.text.length()) : null,
                        zeit, x.geaendert);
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
            return tafel(1, List.of(liste((Object) (x == null ? null : x.text))));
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
        Fassung f = neu(zahl(p.get(1)), (String) p.get(2), speicherart);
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
        return f.id;
    }

    private Fassung neu(long medium, String bezeichnung, String speicherart) {
        Medium m = medium(medium);
        Fassung f = new Fassung();
        f.id = ++naechsteFassung;
        f.bezeichnung = bezeichnung;
        f.haupt = m.fassungen.isEmpty();
        f.speicherart = speicherart;
        m.fassungen.add(f);
        return f;
    }

    private Medium medium(Object id) {
        return medien.stream().filter(y -> y.id == zahl(id)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ Textdatei

    /** Wie {@code mdb_medien.text_vorschlag}: Kopfzeilen aus Kern und eigenen Spalten, dazu ein leerer Abschnitt. */
    private String vorschlag(Medium m) {
        StringBuilder b = new StringBuilder("MEDIUM: " + m.kennung + "\nTITEL: " + m.titel + "\nART: " + m.art + "\n");
        if (m.sprache != null) {
            b.append("SPRACHE: ").append(m.sprache).append('\n');
        }
        if (m.schlagworte != null) {
            b.append("SCHLAGWORTE: ").append(m.schlagworte).append('\n');
        }
        for (String s : spalten) {
            if (m.werte.get(s) != null) {
                b.append(s).append(": ").append(m.werte.get(s)).append('\n');
            }
        }
        return b + "\n== KURZBESCHREIBUNG ==\n";
    }

    /** Wie {@code mdb_medien.text_anlegen}: schreibt die Datei nach MEDIEN und lädt das Medium daraus; nennt ihren Namen. */
    private String textAnlegen(Medium m, String text) {
        com.dan.mediadbstudio.bibliothek.Textdatei t = com.dan.mediadbstudio.bibliothek.Textdatei.lesen(text);
        m.textdatei = m.kennung.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_") + ".txt";
        m.text = text;
        m.titel = t.kopf("TITEL");
        m.art = t.kopf("ART") == null ? m.art : t.kopf("ART");
        m.schlagworte = t.kopf("SCHLAGWORTE");
        m.sprache = t.kopf("SPRACHE");
        spalten.forEach(s -> m.werte.put(s, t.kopf(s)));
        m.geaendert = spaeter;
        return m.textdatei;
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
            case "pdf", "txt", "csv" -> "DOKUMENT";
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
            case "csv" -> "text/csv";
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
    static Map<String, Object> tafel(int breite, List<List<Object>> zeilen) {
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
