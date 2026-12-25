package com.dan.mediadbstudio.film;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Spielt nach, was beim Abgleich in der Datenbank geschieht: Es beantwortet die Aufrufe von {@code MDB_ABGLEICH} und führt
 * die Befunde nach. Die Ordner liegen dabei unter dem Heimordner des Films; das Studio sichtet sie wie sonst auch.
 *
 * <p>Für die aufgezeichnete Mediatabelle findet jeder Lauf, was der echte gefunden hat – die Ordner sind nach seinen
 * Namen und Größen gebaut, die Dateien darin leer. Für eine Mediatabelle, die es nur im Film gibt, entscheidet dieselbe
 * Folge von Regeln wie in {@code db/70_abgleich/73_mdb_abgleich.sql}.</p>
 */
final class Abgleichspiel {

    private static final String QUELLEN = "SELECT quelle, titel, art, pfad, letzter_abgleich FROM mdb_v_tabelle_quelle WHERE tabelle = ? ORDER BY quelle";
    private static final String LAUF = "SELECT abgleich_id, tabelle, quelle, art, gruendlich, ende, dauer_ms, dateien, verweise, unveraendert, neu, geaendert,"
            + " fehlt, hinweise FROM mdb_v_abgleich";
    private static final String LETZTE = LAUF + " WHERE tabelle = ? AND letzter = 'J' ORDER BY CASE WHEN art = 'ADRESSEN' THEN 1 ELSE 0 END, quelle";
    private static final String ZEILEN = "SELECT zeile_id, abgleich_id, quelle, art, datei, adresse, was, befund, medium_id, fassung_id, kennung, bezeichnung,"
            + " bytes_soll, bytes_ist, hinweis FROM mdb_v_abgleich_zeile WHERE tabelle = ? ORDER BY DECODE(befund, 'FEHLT', 1, 'GEAENDERT', 2, 'NEU', 3,"
            + " 'ZU_TEXT', 4, 'HINWEIS', 5, 'EINGELAGERT', 6, 7), quelle NULLS LAST, UPPER(NVL(datei, adresse)), zeile_id";
    private static final List<String> FOLGE = List.of("FEHLT", "GEAENDERT", "NEU", "ZU_TEXT", "HINWEIS", "EINGELAGERT");

    private final Abspieler datenbank;
    private final File ordner;
    private final Object spaltenLauf;
    private final Object spaltenZeile;
    private final Object spaltenQuelle;
    /** Je Mediatabelle die jüngsten Läufe und die Befunde. */
    private final Map<String, List<List<Object>>> laeufe = new LinkedHashMap<>();
    private final Map<String, List<List<Object>>> befunde = new LinkedHashMap<>();
    private final Map<String, Medienspiel> nachgespielt = new LinkedHashMap<>();
    /** Je Nummer der Lauf, der eben begonnen hat: Mediatabelle, Quelle, Art, gründlich – und wann. */
    private final Map<Long, List<Object>> offen = new LinkedHashMap<>();
    private final Map<Long, List<File>> gesehen = new LinkedHashMap<>();
    private long nummer = 100;
    private long zeile = 5000;
    private String zeit;

    Abgleichspiel(Abspieler datenbank, File ordner, String zeit) {
        this.datenbank = datenbank;
        this.ordner = ordner;
        this.zeit = zeit;
        spaltenLauf = datenbank.antwort("SELECT abgleich_id, tabelle, quelle, art, gruendlich", null).get("spalten");
        spaltenZeile = datenbank.antwort("SELECT zeile_id, abgleich_id, quelle", null).get("spalten");
        spaltenQuelle = datenbank.antwort("SELECT quelle, titel, art, pfad, letzter_abgleich", null).get("spalten");
        datenbank.ergaenze(this::antworte);
    }

    /** Der Ordner einer Quelle im Film. */
    File ordner(String quelle) {
        File f = new File(ordner, quelle);
        f.mkdirs();
        return f;
    }

    /** Die aufgezeichnete Mediatabelle: ihre Ordner bekommen Dateien mit den aufgezeichneten Namen und Größen. */
    void aufgezeichnet(String tabelle) throws IOException {
        List<List<Object>> q = kopie(datenbank.antwort(QUELLEN, List.of(tabelle)));
        q.forEach(z -> z.set(3, ordner((String) z.get(0)).getPath()));
        datenbank.setze(QUELLEN, List.of(tabelle), tafel(spaltenQuelle, q));
        laeufe.put(tabelle, kopie(datenbank.antwort(LETZTE, List.of(tabelle))));
        befunde.put(tabelle, kopie(datenbank.antwort(ZEILEN, List.of(tabelle))));
        for (List<Object> z : befunde.get(tabelle)) {
            if (z.get(2) != null && z.get(4) != null) {
                try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(new File(ordner((String) z.get(2)), (String) z.get(4)), "rw")) {
                    f.setLength(Ergebnis.zahl(z.get(13)).longValue()); // leer, belegt keinen Platz
                }
            }
        }
    }

    /** Eine Mediatabelle aus dem Film mit einer Quelle, noch nicht abgeglichen. */
    void ausDemFilm(String tabelle, Medienspiel medien, String quelle, String titel, String art) {
        nachgespielt.put(tabelle, medien);
        laeufe.put(tabelle, new ArrayList<>());
        befunde.put(tabelle, new ArrayList<>());
        datenbank.setze(QUELLEN, List.of(tabelle), tafel(spaltenQuelle, List.of(liste(quelle, titel, art, ordner(quelle).getPath(), null))));
        nachfuehren(tabelle);
    }

    /** Ein Abgleich, der vor dem Film gelaufen ist. */
    void gelaufen(String tabelle, String quelle) throws IOException {
        offen.put(++nummer, liste(tabelle, quelle, "ORDNER", "N", System.nanoTime()));
        gesehen.put(nummer, new ArrayList<>(List.of(ordner(quelle).listFiles())));
        auswerten(nummer);
    }

    /** Wann geschieht, was im Film geschieht: {@code jjjj-mm-tt hh:mm:ss.0}. */
    void jetzt(String t) {
        zeit = t;
    }

    private void nachfuehren(String tabelle) {
        datenbank.setze(LETZTE, List.of(tabelle), tafel(spaltenLauf, laeufe.get(tabelle)));
        datenbank.setze(ZEILEN, List.of(tabelle), tafel(spaltenZeile, befunde.get(tabelle)));
    }

    // ------------------------------------------------------------------ antworten

    private Map<String, Object> antworte(String sql, List<Object> p) {
        String s = sql.replaceAll("\\s+", " ").trim();
        try {
            if (s.startsWith("SELECT mdb_datei.vorhanden(?, ?), CASE")) {
                File f = new File(ordner((String) p.get(0)), (String) p.get(1));
                return einfach(f.isFile() ? 1 : 0, f.isFile() ? BigDecimal.valueOf(f.length()) : null);
            }
            if (s.equals(LAUF + " WHERE abgleich_id = ?")) {
                long id = zahl(p.get(0));
                return tafel(spaltenLauf, laeufe.values().stream().flatMap(List::stream).filter(z -> zahl(z.get(0)) == id).toList());
            }
            return switch (s) {
                case "BEGIN ? := mdb_abgleich.aus_bestand(?); END;" -> aus(0);
                case "BEGIN ? := mdb_abgleich.beginnen(?, ?, ?, ?, ?); END;" -> {
                    offen.put(++nummer, liste(p.get(0), p.get(1), p.get(2), p.get(3), System.nanoTime()));
                    gesehen.put(nummer, new ArrayList<>());
                    yield aus(nummer);
                }
                case "BEGIN mdb_abgleich.datei(?, ?, ?, ?); END;" -> {
                    gesehen.get(zahl(p.get(0))).add(new File(ordner((String) offen.get(zahl(p.get(0))).get(1)), (String) p.get(1)));
                    yield getan();
                }
                case "BEGIN mdb_abgleich.auswerten(?); END;" -> {
                    auswerten(zahl(p.get(0)));
                    yield getan();
                }
                case "BEGIN ? := mdb_abgleich.medium_aus_datei(?, ?, ?); END;" -> aus(nachgespielt.get((String) p.get(0)).ausDatei((String) p.get(1), (String) p.get(2)));
                case "BEGIN mdb_abgleich.fassung_auffrischen(?, ?); END;" -> {
                    nachgespielt.get((String) p.get(0)).auffrischen(zahl(p.get(1)));
                    yield getan();
                }
                default -> null;
            };
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ auswerten

    private void auswerten(long id) throws IOException {
        List<Object> a = offen.remove(id);
        String t = (String) a.get(0);
        String q = (String) a.get(1);
        List<List<Object>> alt = befunde.get(t);
        List<List<Object>> neu = new ArrayList<>();
        int verweise;
        if (nachgespielt.containsKey(t)) {
            verweise = nachspielen(id, q, "J".equals(a.get(3)), nachgespielt.get(t), gesehen.get(id), neu);
        } else {
            alt.stream().filter(z -> q.equals(z.get(2))).forEach(z -> {
                List<Object> k = new ArrayList<>(z);
                k.set(0, BigDecimal.valueOf(++zeile));
                k.set(1, BigDecimal.valueOf(id));
                neu.add(k);
            });
            verweise = (int) neu.stream().filter(z -> z.get(8) != null && !"EINGELAGERT".equals(z.get(7))).count();
        }
        List<List<Object>> alle = new ArrayList<>(alt.stream().filter(z -> !q.equals(z.get(2))).toList());
        alle.addAll(neu);
        alle.sort(Comparator.comparingInt((List<Object> z) -> FOLGE.contains(z.get(7)) ? FOLGE.indexOf(z.get(7)) : 9)
                .thenComparing(z -> (String) z.get(2), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(z -> String.valueOf(z.get(4) != null ? z.get(4) : z.get(5)).toUpperCase(Locale.ROOT)));
        befunde.put(t, alle);
        List<Object> lauf = liste(BigDecimal.valueOf(id), t, q, a.get(2), a.get(3), zeit, null, BigDecimal.valueOf(gesehen.remove(id).stream().filter(File::isFile).count()),
                BigDecimal.valueOf(verweise));
        for (String b : List.of("UNVERAENDERT", "NEU", "GEAENDERT", "FEHLT", "HINWEIS")) {
            lauf.add(BigDecimal.valueOf(neu.stream().filter(z -> b.equals(z.get(7))).count()));
        }
        List<List<Object>> l = laeufe.get(t);
        // so lange, wie der aufgezeichnete Lauf zu dieser Quelle gedauert hat; ohne einen so lange wie hier
        lauf.set(6, l.stream().filter(z -> q.equals(z.get(2))).map(z -> z.get(6)).findFirst()
                .orElse(BigDecimal.valueOf(Math.max(1, (System.nanoTime() - (Long) a.get(4)) / 1_000_000))));
        l.removeIf(z -> q.equals(z.get(2)));
        l.add(lauf);
        nachfuehren(t);
    }

    /** Dieselben Schritte wie {@code auswerten} im Paket; liefert die Zahl der geprüften Verweise. */
    private int nachspielen(long id, String q, boolean gruendlich, Medienspiel medien, List<File> da, List<List<Object>> aus) throws IOException {
        List<Medienspiel.Verweis> bekannt = medien.verweise(q);
        for (Medienspiel.Verweis v : bekannt) {
            File f = new File(ordner(q), v.datei());
            String befund = "UNVERAENDERT";
            String hinweis = null;
            if (!f.isFile()) {
                befund = "FEHLT";
                hinweis = "Die Datei liegt nicht im Ordner der Quelle " + q + ".";
            } else if (v.bytes() == null ? !sha256(f).equals(v.sha256()) : f.length() != v.bytes()) {
                befund = "GEAENDERT";
                hinweis = v.bytes() == null ? "Der Inhalt ist anders als beim Laden." : "Die Datei hat " + f.length() + " Byte, die Fassung nennt " + v.bytes() + ".";
            } else if (v.bytes() != null && gruendlich && !sha256(f).equals(v.sha256())) {
                befund = "GEAENDERT";
                hinweis = "Bytes gleich, Inhalt anders (SHA-256).";
            }
            aus.add(befund(id, q, v.datei(), v.fassungId() == null ? "TEXT" : "MEDIEN", befund, v.mediumId(), v.fassungId(), v.kennung(), v.bezeichnung(), v.bytes(),
                    f.isFile() ? f.length() : null, hinweis));
        }
        for (File f : da) {
            String n = f.getName();
            if (bekannt.stream().anyMatch(v -> v.datei().equalsIgnoreCase(n))) {
                continue;
            }
            if (f.isDirectory()) {
                aus.add(befund(id, q, n, "ORDNER", "HINWEIS", null, null, null, null, null, null,
                        "Unterordner - der Abgleich sieht nur die oberste Ebene: Ein Ordner ist eine Quelle."));
            } else if (n.toLowerCase(Locale.ROOT).endsWith(".txt")) {
                // die einzige unbekannte Textdatei in den Filmen ist LIESMICH.txt
                aus.add(befund(id, q, n, "SONSTIGES", "HINWEIS", null, null, null, null, null, f.length(),
                        "Textdatei ohne Kopfzeilen (NAME: Wert) - keine Beschreibung eines Mediums."));
            } else {
                boolean medium = !"SONSTIGES".equals(Medienspiel.artVon(n));
                aus.add(befund(id, q, n, medium ? "MEDIEN" : "SONSTIGES", medium ? "NEU" : "HINWEIS", null, null, null, null, null, f.length(),
                        medium ? null : "Die Art der Datei ist an der Endung nicht zu erkennen."));
            }
        }
        return bekannt.size();
    }

    private static String sha256(File f) throws IOException {
        return Medienspiel.pruefsumme(Files.readAllBytes(f.toPath()));
    }

    private List<Object> befund(long id, String quelle, String datei, String was, String befund, Long medium, Long fassung, String kennung, String bezeichnung,
            Long soll, Long ist, String hinweis) {
        return liste(BigDecimal.valueOf(++zeile), BigDecimal.valueOf(id), quelle, "ORDNER", datei, null, was, befund, gross(medium), gross(fassung), kennung,
                bezeichnung, gross(soll), gross(ist), hinweis);
    }

    // ------------------------------------------------------------------ Hilfen

    private static BigDecimal gross(Long l) {
        return l == null ? null : BigDecimal.valueOf(l);
    }

    private static long zahl(Object o) {
        return Ergebnis.zahl(o).longValue();
    }

    private static Map<String, Object> getan() {
        return new LinkedHashMap<>(Map.of("anzahl", 1));
    }

    private static Map<String, Object> aus(long wert) {
        return new LinkedHashMap<>(Map.of("anzahl", 1, "aus", Map.of("1", BigDecimal.valueOf(wert))));
    }

    private static Map<String, Object> einfach(Object... werte) {
        List<Object> k = new ArrayList<>();
        for (int i = 1; i <= werte.length; i++) {
            k.add(List.of("S" + i, BigDecimal.valueOf(java.sql.Types.NUMERIC), "NUMBER"));
        }
        return tafel(k, List.of(liste(werte)));
    }

    private static Map<String, Object> tafel(Object spalten, List<List<Object>> zeilen) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("spalten", spalten);
        m.put("zeilen", new ArrayList<Object>(zeilen));
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<List<Object>> kopie(Map<String, Object> m) {
        List<List<Object>> l = new ArrayList<>();
        ((List<List<Object>>) m.get("zeilen")).forEach(z -> l.add(new ArrayList<>(z)));
        return l;
    }

    private static List<Object> liste(Object... o) {
        return new ArrayList<>(java.util.Arrays.asList(o));
    }
}
