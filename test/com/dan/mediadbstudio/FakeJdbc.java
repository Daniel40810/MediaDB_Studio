package com.dan.mediadbstudio;

import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Eine Stellvertreter-Datenbank für die Prüfläufe ohne Oracle: JDBC-Schnittstellen
 * als {@link Proxy}, Antworten nach Teilen des SQL-Textes. Sie merkt sich jede
 * Anweisung mit Bindewerten und Faden, zählt COMMIT und ROLLBACK und lässt eine
 * Anweisung mit {@code SLEEP} so lange warten, bis sie abgebrochen wird.
 *
 * <p>Die Vorgaben bilden das MediaDB nach dem Ladelauf 1 nach: 92 Medien, 82
 * analysiert (8 mit Warnung), 10 Fehler, 4 Dubletten.</p>
 */
final class FakeJdbc {

    /** Antwort auf eine Anweisung: Zeilen oder eine Ausnahme. */
    interface Antwort {
        List<Object[]> zeilen(String sql, List<Object> binde) throws SQLException;
    }

    /** Eine ausgeführte Anweisung. */
    record Anweisung(String sql, List<Object> binde, String faden) {
    }

    private final Map<String, Antwort> antworten = new LinkedHashMap<>();
    private final List<Anweisung> ausgefuehrt = Collections.synchronizedList(new ArrayList<>());
    private final List<Verbindung> verbindungen = Collections.synchronizedList(new ArrayList<>());
    private volatile SQLException verbindenScheitert;
    private volatile String dbaWert = "FALSE";
    private final AtomicInteger geoeffnet = new AtomicInteger();

    /** Zustand einer Verbindung. */
    static final class Verbindung {
        final String url;
        final Properties eigenschaften;
        final String passwortBeimOeffnen;
        volatile boolean autoCommit = true;
        volatile boolean zu;
        final AtomicInteger commits = new AtomicInteger();
        final AtomicInteger rollbacks = new AtomicInteger();
        volatile Map<String, Class<?>> typen = new HashMap<>();
        Connection proxy;

        Verbindung(String url, Properties e) {
            this.url = url;
            this.eigenschaften = new Properties();
            this.eigenschaften.putAll(e);
            this.passwortBeimOeffnen = e.getProperty("password");
            this.eigenschaften.remove("password");
        }
    }

    FakeJdbc() {
        mediadb();
    }

    /**
     * Setzt die Antworten des Schemas MEDIADB mit den Probedaten: eine angelegte Mediatabelle ERKLAERVIDEO
     * (40 Filme, 80 Fassungen als BFILE, 40 als BLOB, eine als URL), ein Entwurf FOTO, sechs Quellen.
     */
    FakeJdbc mediadb() {
        antworten.clear();
        antwort("FROM dual", (s, b) -> zeilen(new Object[] {new BigDecimal(1)}));
        antwort("SYS_CONTEXT('USERENV','CON_NAME')", (s, b) -> zeilen(new Object[] {"MEDIADB", "PDBORCL", dbaWert, "ORCL"}));
        antwort("CLIENT_PROGRAM_NAME", (s, b) -> zeilen(new Object[] {"MediaDB_Studio"}));
        antwort("mdb_info.version", (s, b) -> zeilen(new Object[] {Version.SCHEMA_ERWARTET, "A", "A3", Version.SCHEMA_STAND}));
        antwort("FROM mdb_v_quelle", (s, b) -> zeilen(
                quelle("VIDEOS_ORD", "LESEN", "ORD_Studio\\docs\\videos"), quelle("VIDEOS_CTX", "LESEN", "CTX_Studio\\docs\\videos"),
                quelle("VIDEOS_GEOTIFF", "LESEN", "GeoTiffReader\\docs\\videos"),
                quelle("VIDEOS_ORADEV", "LESEN", "Oracle_Developer\\docs\\videos"),
                quelle("MEDIEN", "SCHREIBEN", "MediaDB_Studio\\medien"),
                quelle("STANDBILDER", "LESEN", "MediaDB_Studio\\medien\\standbilder")));
        antwort("FROM mdb_mediatabelle", (s, b) -> zeilen(new Object[] {"ERKLAERVIDEO", "Erklärvideos", "ANGELEGT"},
                new Object[] {"FOTO", "Fotos", "ENTWURF"}));
        antwort("FROM ERKLAERVIDEO GROUP BY art", (s, b) -> zeilen(new Object[] {"FILM", new BigDecimal(40)}));
        antwort("FROM ERKLAERVIDEO_FASSUNG", (s, b) -> zeilen(new Object[] {"BFILE", new BigDecimal(80),
            new BigDecimal(1_346_571_264L)}, new Object[] {"BLOB", new BigDecimal(40), new BigDecimal(1_242_449L)},
                new Object[] {"URL", new BigDecimal(1), new BigDecimal(0)}));
        antwort("FROM mdb_ladelauf", (s, b) -> zeilen(new Object[] {new BigDecimal(1), "ERKLAERVIDEO", "FERTIG",
            "24.12.2026 21:42", new BigDecimal(8), new BigDecimal(40), new BigDecimal(0), new BigDecimal(0),
            new BigDecimal(0)}));
        antwort("FROM session_roles", (s, b) -> zeilen(new Object[] {new BigDecimal(1)}));
        antwort("ordx.ordx_info.version", (s, b) -> zeilen(new Object[] {"1.0.0"}));
        // Modul Mediatabellen (B2): Katalog mit Spalten, DDL und DDL-Protokoll
        antwort("mdb_tabellen.anzahl(name)", (s, b) -> zeilen(
                new Object[] {"ERKLAERVIDEO", "Erklärvideos", null, "ANGELEGT", new BigDecimal(40)},
                new Object[] {"FOTO", "Fotos", "Urlaubsbilder", "ENTWURF", new BigDecimal(0)}));
        antwort("FROM mdb_spalte s JOIN", (s, b) -> zeilen(
                spalte("ERKLAERVIDEO", "REIHE", "Reihe", "TEXT", 100, "J", null, 1, "ANGELEGT"),
                spalte("ERKLAERVIDEO", "STAFFEL", "Staffel", "TEXT", 50, "N", null, 2, "ANGELEGT"),
                spalte("ERKLAERVIDEO", "STAND", "Stand der App", "TEXT", 200, "N", null, 3, "ANGELEGT"),
                spalte("ERKLAERVIDEO", "ERSTELLT", "Erstellt am", "DATUM", null, "N", null, 4, "ANGELEGT"),
                spalte("FOTO", "ORT", "Aufnahmeort", "TEXT", 100, "N", null, 1, "ENTWURF"),
                spalte("FOTO", "STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch", 2, "ENTWURF")));
        antwort("mdb_tabellen.ddl(", (s, b) -> zeilen(new Object[] {"CREATE TABLE " + String.valueOf(b.get(0))
            .toLowerCase(Locale.ROOT) + " (\n  medium_id NUMBER(10) NOT NULL\n);\n\n" + ("COMMENT ON TABLE "
            + String.valueOf(b.get(0)).toLowerCase(Locale.ROOT) + "_marke IS 'MediaDB: Sprungmarken (Kapitel, gesprochener"
            + " Text) zu den Medien einer Mediatabelle - eine lange Zeile, damit das Blatt auch quer rollt und noch"
            + " etwas weiter reicht als das Fenster breit ist';\n\n").repeat(40)}));
        antwort("FROM mdb_protokoll", (s, b) -> zeilen(new Object[] {"24.12.2026 21:42:46", "ANLEGEN", "OK",
            "CREATE TABLE erklaervideo (medium_id NUMBER(10) NOT NULL)", null}));
        antwort("FROM user_segments", (s, b) -> zeilen(new Object[] {"MEDIADB_DATA", new BigDecimal(20_971_520L)}));
        antwort("FROM user_ts_quotas", (s, b) -> zeilen(new Object[] {"MEDIADB_DATA", new BigDecimal(-1)}));
        bibliothek();
        return this;
    }

    // ------------------------------------------------------------------ Bibliothek (C1)

    /** Ein Medium der Stellvertreter-Bibliothek ERKLAERVIDEO. */
    record Fakemedium(long id, String kennung, String titel, String schlagworte, long dauerMs, String reihe,
            String quelle, String datei) {
    }

    private static final String[][] REIHEN = {
        {"VIDEOS_CTX", "CTX Studio - Erklärvideos", "Oracle Text, CTXSYS, Suche", "ctx"},
        {"VIDEOS_GEOTIFF", "GeoTIFF Studio - Erklärvideos", "GeoTIFF, Höhenmodell, Karte", "geotiff"},
        {"VIDEOS_ORADEV", "Oracle Developer - Erklärvideos", "SQL, PL/SQL, Entwickler", "oradev"},
        {"VIDEOS_ORD", "ORD Studio - Erklärvideos", "Oracle Multimedia, ORDSYS, Bilder", "ord"}};
    private static final String[] FOLGEN = {"Rundgang", "Query-Labor", "Index anlegen", "Dokumente", "Thesaurus",
        "Klassifikation", "Textanalyse", "Dashboard", "SQL-Konsole", "Protokoll"};

    private volatile List<Fakemedium> medien = fakemedien(40);
    /** Fassungen, die über MDB_MEDIEN dazukamen, je Medium (seit C2). */
    private final Map<Long, List<Object[]>> neueFassungen = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong naechste = new java.util.concurrent.atomic.AtomicLong(9000);
    final java.util.concurrent.atomic.AtomicLong hochgeladen = new java.util.concurrent.atomic.AtomicLong();
    final AtomicInteger freigegeben = new AtomicInteger();
    /** Millisekunden Pause je hochgeladenem Stück – damit sich ein Einlagern abbrechen lässt. */
    volatile int langsam;

    /** Setzt die Zahl der Medien in ERKLAERVIDEO (Vorgabe 40) – mit mehr als 200 gibt es mehrere Seiten. */
    FakeJdbc medien(int anzahl) {
        medien = fakemedien(anzahl);
        neueFassungen.clear();
        texte.clear();
        textdateien.clear();
        inhalte.clear();
        return this;
    }

    List<Fakemedium> medien() {
        return medien;
    }

    /** {@code n} Medien, gleichmäßig auf vier Reihen verteilt und nach Kennung geordnet. */
    static List<Fakemedium> fakemedien(int n) {
        List<Fakemedium> l = new ArrayList<>();
        int je = (n + REIHEN.length - 1) / REIHEN.length;
        String muster = je > 99 ? "E%03d" : "E%02d";
        for (int r = 0; r < REIHEN.length; r++) {
            for (int f = 1; f <= je && l.size() < n; f++) {
                String folge = String.format(Locale.ROOT, muster, f);
                String titel = FOLGEN[(f - 1) % FOLGEN.length] + (f > FOLGEN.length ? " " + f : "");
                long id = l.size() + 1;
                l.add(new Fakemedium(id, REIHEN[r][0] + "/" + folge, titel, REIHEN[r][2], 60_000L + id * 1_300L,
                        REIHEN[r][1], REIHEN[r][0], folge.toLowerCase(Locale.ROOT) + "_" + REIHEN[r][3] + "_"
                        + titel.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_")));
            }
        }
        return Collections.unmodifiableList(l);
    }

    static BigDecimal bd(long w) {
        return new BigDecimal(w);
    }

    /** Die Medien, die alle Suchworte der Bindewerte enthalten (je Wort drei Bindewerte, {@code hinten} weitere). */
    private List<Fakemedium> gefiltert(List<Object> binde, int hinten) {
        List<String> worte = new ArrayList<>();
        for (int i = 0; i < binde.size() - hinten; i += 3) {
            worte.add(String.valueOf(binde.get(i)).replace("\\%", "%").replace("\\_", "_").replace("\\\\", "\\")
                    .toUpperCase(Locale.ROOT));
        }
        List<Fakemedium> l = new ArrayList<>();
        for (Fakemedium m : medien) {
            String heu = (m.kennung() + "\n" + m.titel() + "\n" + m.schlagworte()).toUpperCase(Locale.ROOT);
            if (worte.stream().allMatch(heu::contains)) {
                l.add(m);
            }
        }
        l.sort(java.util.Comparator.comparing(Fakemedium::kennung).thenComparing(Fakemedium::id));
        return l;
    }

    private Fakemedium fakemedium(List<Object> binde) {
        long id = binde.isEmpty() || !(binde.get(0) instanceof Number) ? -1 : ((Number) binde.get(0)).longValue();
        for (Fakemedium m : medien) {
            if (m.id() == id) {
                return m;
            }
        }
        return null;
    }

    private static boolean mitAdresse(Fakemedium m) {
        return "VIDEOS_CTX/E01".equals(m.kennung()) || "VIDEOS_CTX/E001".equals(m.kennung());
    }

    /** Der Text einer Folge, wie er als Textdatei neben dem Film liegt. */
    static String faketext(Fakemedium m) {
        return "KENNUNG: " + m.kennung().substring(m.kennung().indexOf('/') + 1) + "\nTITEL: " + m.titel() + "\nREIHE: "
                + m.reihe() + "\nSTAFFEL: 1 - Einstieg\nDATEI: " + m.datei() + ".mp4\nDATEI_OHNE_STIMME: " + m.datei()
                + "_ohne_stimme.mp4\nSPRACHE: de\nSTAND: Studio 1.0\nERSTELLT: 2026-12-24\nSCHLAGWORTE: "
                + m.schlagworte() + "\n\n== KURZBESCHREIBUNG ==\nDas Video führt einmal durch alle Bereiche: vom"
                + " Verbinden über die Startseite bis zum Protokoll. Diese Zeile ist absichtlich länger als das Blatt"
                + " breit ist, damit der Umbruch am Wort zu sehen ist.\n\n== KAPITEL ==\n0:00  Vorspann\n0:08  Verbinden\n"
                + "0:20  Indizieren\n0:31  Suchen\n0:43  Auswerten\n0:54  Werkzeuge\n1:03  Kurz gemerkt\n\n== SCHRITTE ==\n"
                + "1. Oben das Profil wählen, auf „Verbinden“ klicken und das Passwort eingeben.\n2. Links den Bereich"
                + " wechseln.\n3. Unten rechts „Protokoll“ anklicken.\n\n== GESPROCHENER TEXT ==\n"
                + "0:00  Willkommen zum Rundgang.\n0:08  Zuerst verbinden wir das Studio mit der Datenbank.\n";
    }

    private void bibliothek() {
        antwort("SELECT COUNT(*) FROM erklaervideo m", (s, b) -> zeilen(new Object[] {bd(gefiltert(b, 0).size())}));
        antwort("FROM (SELECT m.medium_id", (s, b) -> {
            int ab = ((Number) b.get(b.size() - 2)).intValue();
            int je = ((Number) b.get(b.size() - 1)).intValue();
            List<Fakemedium> l = gefiltert(b, 2);
            List<Object[]> z = new ArrayList<>();
            for (int i = ab; i < Math.min(l.size(), ab + je); i++) {
                Fakemedium m = l.get(i);
                List<Object[]> f = fassungen(m);
                java.util.TreeSet<String> arten = new java.util.TreeSet<>();
                f.forEach(x -> arten.add(String.valueOf(x[3])));
                z.add(new Object[] {bd(m.id()), m.kennung(), m.titel(), m.datei() == null ? "SONSTIGES" : "FILM",
                    m.dauerMs() == 0 ? null : bd(m.dauerMs()), bd(f.size()), arten.isEmpty() ? null
                    : String.join(" ", arten)});
            }
            return z;
        });
        antwort("FROM erklaervideo_v WHERE medium_id", (s, b) -> {
            Fakemedium m = fakemedium(b);
            if (m != null && m.datei() == null) {
                // über MDB_MEDIEN angelegt: ohne Textdatei – bis text_anlegen ihm eine gibt (C3)
                String[] td = textdateien.get(m.id());
                String text = texte.get(m.id());
                return zeilen(new Object[] {bd(m.id()), m.kennung(), m.titel(), "SONSTIGES", m.schlagworte(), null,
                    m.dauerMs() == 0 ? null : bd(m.dauerMs()), td == null ? null : td[0], td == null ? null : td[1],
                    td == null ? null : "7a7a".repeat(16), td == null ? null : "25.12.2026 00:40",
                    text == null ? null : bd(text.length()), "24.12.2026 23:30", null, m.reihe(), null, null, null});
            }
            String[] um = m == null ? null : textdateien.get(m.id());
            return m == null ? zeilen() : zeilen(new Object[] {bd(m.id()), m.kennung(), m.titel(), "FILM",
                m.schlagworte(), "de", bd(m.dauerMs()), um == null ? m.quelle() : um[0], um == null ? m.datei() + ".txt"
                : um[1],
                "5f2c".repeat(16), "24.12.2026 21:42", bd(faketext(m).length()), "24.12.2026 21:42", null,
                m.reihe(), "1 - Einstieg", null, "24.12.2026"});
        });
        antwort("FROM erklaervideo_fassung_v WHERE medium_id", (s, b) -> {
            Fakemedium m = fakemedium(b);
            return m == null ? zeilen() : fassungen(m);
        });
        antwort("FROM erklaervideo_marke WHERE medium_id", (s, b) -> fakemedium(b) == null
                || fakemedium(b).datei() == null ? zeilen() : zeilen(
                new Object[] {"KAPITEL", bd(0), "Vorspann"}, new Object[] {"TEXT", bd(0), "Willkommen zum Rundgang."},
                new Object[] {"KAPITEL", bd(8_000), "Verbinden"},
                new Object[] {"TEXT", bd(8_000), "Zuerst verbinden wir das Studio mit der Datenbank."},
                new Object[] {"KAPITEL", bd(20_000), "Indizieren"}, new Object[] {"KAPITEL", bd(31_000), "Suchen"},
                new Object[] {"KAPITEL", bd(43_000), "Auswerten"}, new Object[] {"KAPITEL", bd(54_000), "Werkzeuge"},
                new Object[] {"KAPITEL", bd(63_000), "Kurz gemerkt"}));
        antwort("SELECT text FROM erklaervideo WHERE medium_id", (s, b) -> {
            Fakemedium m = fakemedium(b);
            if (m != null && texte.containsKey(m.id())) {
                return zeilen(new Object[] {texte.get(m.id())});
            }
            return m == null || m.datei() == null ? zeilen() : zeilen(new Object[] {faketext(m)});
        });
        medienpaket();
        textpaket();
        inhaltspaket();
        eigenschaftenpaket();
    }

    // ------------------------------------------------------------------ Eigenschaften (E3)

    /** Womit die Adressen der Fassungen „Standbild im Netz“ beginnen – eine Prüfklasse setzt ihren eigenen Server. */
    volatile String adressenAnfang = "https://raw.githubusercontent.com/Daniel40810/MediaDB_Studio/main/medien/"
            + "standbilder/";

    /** Liest {@code offene} die Fassungen ohne Eigenschaften wirklich? Sonst nennt es keine (so bleiben ältere Prüfungen vom Netz weg). */
    volatile boolean offeneNennen;

    /** Alle Fassungen aller Medien. */
    private List<Object[]> alleFassungen() {
        List<Object[]> l = new ArrayList<>();
        for (Fakemedium m : medien) {
            l.addAll(fassungen(m));
        }
        return l;
    }

    private static boolean ok(Object json) {
        return json != null && (json.toString().contains("\"status\":\"OK\"") || json.toString().contains(
                "\"status\":\"WARNUNG\""));
    }

    /**
     * Antworten des Pakets MDB_EIGENSCHAFTEN und der Abfragen dazu (E3): Die „Datenbank“ liest BLOB und BFILE
     * (mit erfundenen Werten), eine Adresse bleibt dem Studio; was abgelegt wird, merkt sich der Stellvertreter.
     */
    private void eigenschaftenpaket() {
        antwort("mdb_eigenschaften.ordx", (s, b) -> zeilen(new Object[] {"1.0.0"}));
        antwort("mdb_eigenschaften.lies(", (s, b) -> {
            long id = zahl(b.get(1));
            for (Fakemedium m : medien) {
                for (Object[] f : fassungen(m)) {
                    if (zahl(f[0]) == id) {
                        if ("URL".equals(f[3])) {
                            return zeilen(new Object[] {"ADRESSE"});
                        }
                        String name = String.valueOf(f[7]);
                        boolean bild = name.endsWith(".jpg") || name.endsWith(".png");
                        boolean film = name.endsWith(".mp4") || name.endsWith(".avi");
                        String json = bild ? STANDBILD_EIGENSCHAFTEN : film ? film(m, true) : "{\"status\":\"FEHLER\","
                                + "\"fehlertext\":\"ORDX-0102: Format nicht erkannt: keine bekannte Signatur und kein"
                                + " Text\"}";
                        eigenschaften.put(id, new String[] {json, "25.12.2026 07:00", "ORDX"});
                        return zeilen(new Object[] {bild || film ? "GELESEN" : "NICHT_LESBAR"});
                    }
                }
            }
            throw new SQLException("ORA-20929: Die Mediatabelle ERKLAERVIDEO hat keine Fassung mit der Nummer " + id
                    + ".", "72000", 20929);
        });
        antwort("mdb_eigenschaften.ablegen(", (s, b) -> {
            eigenschaften.put(zahl(b.get(1)), new String[] {text(b.get(2)), "25.12.2026 07:01", "STUDIO"});
            return zeilen();
        });
        antwort("mdb_eigenschaften.nachlesen(", (s, b) -> {
            boolean alle = "J".equals(text(b.get(1)));
            int gelesen = 0;
            int offen = 0;
            for (Fakemedium m : medien) {
                for (Object[] f : fassungen(m)) {
                    if (!alle && ok(f[14])) {
                        continue;
                    }
                    if ("URL".equals(f[3])) {
                        offen++;
                    } else {
                        eigenschaften.put(zahl(f[0]), new String[] {String.valueOf(f[7]).endsWith(".jpg")
                            ? STANDBILD_EIGENSCHAFTEN : film(m, true), "25.12.2026 07:00", "ORDX"});
                        gelesen++;
                    }
                }
            }
            return zeilen(new Object[] {bd(gelesen), bd(0), bd(offen)});
        });
        antwort("_fassung WHERE medium_id = ? AND (eigenschaften IS", (s, b) -> {
            List<Object[]> z = new ArrayList<>();
            Fakemedium m = fakemedium(b);
            if (offeneNennen && m != null) {
                for (Object[] f : fassungen(m)) {
                    if (!ok(f[14])) {
                        z.add(new Object[] {f[0]});
                    }
                }
            }
            return z;
        });
        antwort("_fassung WHERE (speicherart = 'URL' OR", (s, b) -> {
            List<Object[]> z = new ArrayList<>();
            boolean ohneOrdx = zahl(b.get(0)) == 1;
            boolean alle = zahl(b.get(1)) == 1;
            for (Object[] f : alleFassungen()) {
                if (("URL".equals(f[3]) || ohneOrdx) && (alle || !ok(f[14]))) {
                    z.add(new Object[] {f[0]});
                }
            }
            return z;
        });
        antwort("eig_gelesen_von FROM erklaervideo_fassung_v WHERE fassung_id", (s, b) -> {
            long id = zahl(b.get(0));
            for (Object[] f : alleFassungen()) {
                if (zahl(f[0]) == id) {
                    return zeilen(f);
                }
            }
            return zeilen();
        });
        antwort("SELECT DISTINCT JSON_VALUE(eigenschaften, '$.format')", (s, b) -> zeilen(new Object[] {"JFIF"},
                new Object[] {"MP4"}));
        antwort("_fassung WHERE hauptfassung = 'J' AND eigenschaften IS NOT NULL", (s, b) -> {
            List<Object[]> z = new ArrayList<>();
            for (Object id : b) {
                for (Fakemedium m : medien) {
                    if (m.id() == zahl(id) && m.datei() != null) {
                        z.add(new Object[] {bd(m.id()), film(m, true)});
                    }
                }
            }
            return z;
        });
    }

    // ------------------------------------------------------------------ Inhalte (D1)

    /** Ein BFILE-Wert des Stellvertreters: die Datei, oder {@code null}, wenn sie fehlt. */
    record Bfilewert(byte[] daten) {
    }

    /** Inhalte der Fassungen nach ihrer Nummer – für BLOB und BFILE. */
    private final Map<Long, byte[]> inhalte = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile byte[] standbild;
    /** Millisekunden Pause je gelesenem Stück eines Inhalts – damit Fortschritt und Abbruch zu sehen sind. */
    volatile int lesenLangsam;

    /** Setzt den Inhalt einer Fassung; {@code null} nimmt ihn weg (eine Datei, die fehlt). */
    FakeJdbc inhalt(long fassungId, byte[] daten) {
        if (daten == null) {
            inhalte.remove(fassungId);
        } else {
            inhalte.put(fassungId, daten);
        }
        return this;
    }

    /**
     * Gibt einem Medium eine Fassung mit Inhalt, wie sie nach {@code MDB_MEDIEN} im Katalog stünde: Größe und
     * SHA-256 passen zum Inhalt. Für eine Adresse bleibt {@code daten} {@code null}.
     *
     * @return die Nummer der Fassung
     */
    long fassungMitInhalt(long medium, String bezeichnung, String art, String quelle, String datei, String url,
            String dateiname, String mime, byte[] daten) {
        medium(medium);
        long id = naechste.incrementAndGet();
        int bisher;
        Fakemedium m = medium(medium);
        bisher = fassungen(m).size();
        String sha = null;
        if (daten != null) {
            sha = sha(daten);
            inhalte.put(id, daten);
        }
        neueFassungen.computeIfAbsent(medium, k -> Collections.synchronizedList(new ArrayList<>())).add(new Object[] {
            bd(id), bezeichnung, bisher == 0 ? "J" : "N", art, quelle, datei, url, dateiname, mime,
            daten == null ? null : bd(daten.length), sha, bd(bisher + 1), "25.12.2026 01:30", null});
        return id;
    }

    /**
     * Eine Fassung, zu der nur der Katalog etwas sagt: mit Größe, ohne Inhalt – etwa ein Bild, das zum Ansehen zu
     * groß ist.
     */
    long fassungOhneInhalt(long medium, String bezeichnung, String art, String quelle, String datei, String dateiname,
            String mime, long bytes) {
        Fakemedium m = medium(medium);
        long id = naechste.incrementAndGet();
        int bisher = fassungen(m).size();
        neueFassungen.computeIfAbsent(medium, k -> Collections.synchronizedList(new ArrayList<>())).add(new Object[] {
            bd(id), bezeichnung, bisher == 0 ? "J" : "N", art, quelle, datei, null, dateiname, mime, bd(bytes),
            "0f".repeat(32), bd(bisher + 1), "25.12.2026 01:30", null});
        return id;
    }

    static String sha(byte[] daten) {
        try {
            StringBuilder h = new StringBuilder();
            for (byte x : java.security.MessageDigest.getInstance("SHA-256").digest(daten)) {
                h.append(String.format("%02x", x & 0xFF));
            }
            return h.toString();
        } catch (java.security.NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }

    private static final Map<Long, byte[]> STANDBILDER = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Das Standbild einer Folge, so groß wie im Katalog ({@code 27 148 + Nummer} Byte): das gemeinsame JPEG, dahinter
     * aufgefüllt – ein Bildleser hört am Ende des JPEG auf.
     */
    static byte[] standbild(long medium) {
        return STANDBILDER.computeIfAbsent(medium, k -> java.util.Arrays.copyOf(standbild(), (int) (27_148 + k)));
    }

    /** Das gemeinsame Standbild der Probedaten: ein JPEG 640 × 360. */
    static byte[] standbild() {
        byte[] b = standbild;
        if (b == null) {
            java.awt.image.BufferedImage bild = new java.awt.image.BufferedImage(640, 360,
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = bild.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(0x0E2A3B), 640, 360,
                    new java.awt.Color(0x1F6F8B)));
            g.fillRect(0, 0, 640, 360);
            g.setColor(new java.awt.Color(0xE8C36A));
            g.fillOval(470, 50, 90, 90);
            g.setColor(new java.awt.Color(255, 255, 255, 60));
            for (int i = 0; i < 6; i++) {
                g.fillRoundRect(40, 210 + i * 22, 560 - i * 60, 10, 10, 10);
            }
            g.setColor(java.awt.Color.WHITE);
            g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 34));
            g.drawString("Standbild", 40, 90);
            g.setFont(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 18));
            g.drawString("Stellvertreter der Probedaten", 40, 124);
            g.dispose();
            java.io.ByteArrayOutputStream aus = new java.io.ByteArrayOutputStream();
            try {
                javax.imageio.ImageIO.write(bild, "jpg", aus);
            } catch (java.io.IOException x) {
                throw new IllegalStateException(x);
            }
            b = aus.toByteArray();
            standbild = b;
        }
        return b;
    }

    private static long fassungId(List<Object> b) {
        return b.isEmpty() || !(b.get(0) instanceof Number) ? -1 : ((Number) b.get(0)).longValue();
    }

    /** Gibt es eine Fassung dieser Nummer – in den Probedaten oder über MDB_MEDIEN dazugekommen? */
    private Object[] fassungszeile(long id) {
        for (Fakemedium m : medien) {
            for (Object[] f : fassungen(m)) {
                if (zahl(f[0]) == id) {
                    return f;
                }
            }
        }
        return null;
    }

    /**
     * Die Inhalte: {@code SELECT inhalt FROM …_fassung} (BLOB) und {@code SELECT zeiger FROM …_fassung_v} (BFILE).
     * Die Standbilder der Probedaten haben von selbst einen Inhalt; ein Verweis ohne gesetzten Inhalt ist eine
     * Datei, die fehlt – das Öffnen scheitert dann wie bei Oracle mit ORA-22288.
     */
    private void inhaltspaket() {
        antwort("SELECT inhalt FROM", (s, b) -> {
            long id = fassungId(b);
            Object[] f = fassungszeile(id);
            if (f == null) {
                return zeilen();
            }
            byte[] d = inhalte.get(id);
            if (d == null && "BLOB".equals(f[3]) && "Standbild".equals(f[1])) {
                d = standbild(id / 10);
            }
            return zeilen(new Object[] {d});
        });
        antwort("SELECT zeiger FROM", (s, b) -> {
            long id = fassungId(b);
            Object[] f = fassungszeile(id);
            if (f == null) {
                return zeilen();
            }
            return zeilen(new Object[] {"BFILE".equals(f[3]) ? new Bfilewert(inhalte.get(id)) : null});
        });
    }

    /** Ein Strom, der in Stücken von höchstens 64 KB liefert und auf Wunsch je Stück wartet. */
    private java.io.InputStream strom(byte[] d) {
        return new java.io.ByteArrayInputStream(d) {
            @Override
            public synchronized int read(byte[] b, int off, int len) {
                if (lesenLangsam > 0) {
                    try {
                        Thread.sleep(lesenLangsam);
                    } catch (InterruptedException x) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.read(b, off, Math.min(len, 1 << 16));
            }
        };
    }

    private java.sql.Blob blob(byte[] d) {
        return proxy(java.sql.Blob.class, (q, mm, aa) -> {
            switch (mm.getName()) {
                case "length":
                    return (long) d.length;
                case "getBinaryStream":
                    return strom(d);
                case "getBytes":
                    lobStuecke.incrementAndGet();
                    return java.util.Arrays.copyOfRange(d, (int) ((Long) aa[0] - 1), (int) Math.min(d.length,
                            (Long) aa[0] - 1 + (Integer) aa[1]));
                case "free":
                    freigegeben.incrementAndGet();
                    return null;
                case "toString":
                    return "Blob(" + d.length + " Byte)";
                case "hashCode":
                    return System.identityHashCode(q);
                case "equals":
                    return q == aa[0];
                default:
                    return leer(mm.getReturnType());
            }
        });
    }

    private oracle.jdbc.OracleBfile bfile(Bfilewert w) {
        boolean[] offen = {false};
        return proxy(oracle.jdbc.OracleBfile.class, (q, mm, aa) -> {
            switch (mm.getName()) {
                case "openFile":
                    if (w.daten() == null) {
                        throw new SQLException("ORA-22288: Datei- oder LOB-Vorgang FILEOPEN nicht erfolgreich\n"
                                + "Das System kann die angegebene Datei nicht finden.", "99999", 22288);
                    }
                    offen[0] = true;
                    return null;
                case "closeFile":
                    offen[0] = false;
                    bfileGeschlossen.incrementAndGet();
                    return null;
                case "isFileOpen":
                    return offen[0];
                case "fileExists":
                    return w.daten() != null;
                case "length":
                    return w.daten() == null ? 0L : (long) w.daten().length;
                case "getBinaryStream":
                    if (!offen[0]) {
                        throw new SQLException("ORA-22289: Vorgang für nicht geöffnete Datei oder LOB nicht möglich",
                                "99999", 22289);
                    }
                    return strom(w.daten());
                case "getBytes":
                    if (!offen[0]) {
                        throw new SQLException("ORA-22289: Vorgang für nicht geöffnete Datei oder LOB nicht möglich",
                                "99999", 22289);
                    }
                    lobStuecke.incrementAndGet();
                    return java.util.Arrays.copyOfRange(w.daten(), (int) ((Long) aa[0] - 1), (int) Math.min(
                            w.daten().length, (Long) aa[0] - 1 + (Integer) aa[1]));
                case "toString":
                    return "Bfile(" + (w.daten() == null ? "fehlt" : w.daten().length + " Byte") + ")";
                case "hashCode":
                    return System.identityHashCode(q);
                case "equals":
                    return q == aa[0];
                default:
                    return leer(mm.getReturnType());
            }
        });
    }

    /** Zählt jeden BFILE, der nach dem Lesen wieder geschlossen wurde. */
    final AtomicInteger bfileGeschlossen = new AtomicInteger();
    /** Zählt jedes Stück, das mit {@code getBytes} aus einem BLOB oder BFILE geholt wurde (die Wiedergabe, seit D2). */
    final AtomicInteger lobStuecke = new AtomicInteger();

    /** Die Verbindungen, die noch offen sind, mit ihrem Programmnamen. */
    List<String> offeneProgramme() {
        List<String> l = new ArrayList<>();
        synchronized (verbindungen) {
            for (Verbindung v : verbindungen) {
                if (!v.zu) {
                    l.add(v.eigenschaften.getProperty("v$session.program"));
                }
            }
        }
        return l;
    }

    /** Die Fassungen eines Mediums: die der Probedaten und die, die über MDB_MEDIEN dazukamen. */
    private List<Object[]> fassungen(Fakemedium m) {
        List<Object[]> z = new ArrayList<>();
        if (m.datei() != null) {
            z.add(new Object[] {bd(m.id() * 10 + 1), "Original", "J", "BFILE", m.quelle(), m.datei() + ".mp4", null,
                m.datei() + ".mp4", "video/mp4", bd(16_900_000L + m.id() * 1000), "a1b2".repeat(16), bd(1),
                "24.12.2026 21:42", null, film(m, true), "25.12.2026 06:30", "ORDX"});
            z.add(new Object[] {bd(m.id() * 10 + 2), "Ohne Stimme", "N", "BFILE", m.quelle(),
                m.datei() + "_ohne_stimme.mp4", null, m.datei() + "_ohne_stimme.mp4", "video/mp4",
                bd(16_700_000L + m.id() * 1000), "c3d4".repeat(16), bd(2), "24.12.2026 21:42", null, film(m, false),
                "25.12.2026 06:30", "ORDX"});
            z.add(new Object[] {bd(m.id() * 10 + 3), "Standbild", "N", "BLOB", null, null, null, m.datei() + ".jpg",
                "image/jpeg", bd(27_148L + m.id()), sha(standbild(m.id())), bd(3), "24.12.2026 21:43", null,
                STANDBILD_EIGENSCHAFTEN, "25.12.2026 06:30", "ORDX"});
            if (mitAdresse(m)) {
                // eine Adresse liest die Datenbank nicht: ohne Eigenschaften, bis das Studio sie liest
                z.add(new Object[] {bd(m.id() * 10 + 4), "Standbild im Netz", "N", "URL", null, null,
                    adressenAnfang + m.datei()
                    + ".jpg", m.datei() + ".jpg", "image/jpeg", null, null, bd(4), "24.12.2026 21:43",
                    "24.12.2026 21:50", null, null, null});
            }
        }
        z.addAll(neueFassungen.getOrDefault(m.id(), List.of()));
        List<Object[]> aus = new ArrayList<>();
        for (Object[] f : z) {
            // seit E3 hat eine Fassung drei Spalten mehr; was abgelegt wurde, geht vor
            Object[] g = java.util.Arrays.copyOf(f, 17);
            String[] abgelegt = eigenschaften.get(zahl(g[0]));
            if (abgelegt != null) {
                g[14] = abgelegt[0];
                g[15] = abgelegt[1];
                g[16] = abgelegt[2];
            }
            aus.add(g);
        }
        return aus;
    }

    /** Was ORDX über ein Standbild der Probedaten sagt (wie in e0_check.txt). */
    static final String STANDBILD_EIGENSCHAFTEN = "{\"status\":\"OK\",\"art\":\"BILD\",\"format\":\"JFIF\","
            + "\"mime\":\"image/jpeg\",\"bytes\":27148,\"endung\":\"jpg\",\"breite\":640,\"hoehe\":360,"
            + "\"inhaltsformat\":\"24BITRGB\",\"kompression\":\"JPEG\",\"einzelbilder\":1,\"exif\":false,"
            + "\"xmp\":false,\"gps\":false,\"befunde\":[],\"ordx\":\"1.0.0\"}";

    /** Was ORDX über einen Film der Probedaten sagt: 1920 × 1080, 30 Bilder je Sekunde, mit oder ohne Ton. */
    static String film(Fakemedium m, boolean ton) {
        return "{\"status\":\"OK\",\"art\":\"VIDEO\",\"format\":\"MP4\",\"mime\":\"video/mp4\",\"bytes\":"
                + (16_900_000L + m.id() * 1000) + ",\"endung\":\"mp4\",\"kompression\":\"avc1\",\"breite\":1920,"
                + "\"hoehe\":1080,\"farbtiefe\":24,\"bildrate\":30,\"bildrate_genau\":\"30\",\"einzelbilder\":"
                + m.dauerMs() * 30 / 1000 + ",\"dauer_ms\":" + m.dauerMs() + ",\"dauer_s\":" + m.dauerMs() / 1000
                + ",\"bitrate\":2934176,\"ton\":" + ton + (ton ? ",\"ton_kompression\":\"MP4A\","
                + "\"ton_abtastrate\":48000,\"ton_kanaele\":2,\"ton_bits\":16" : "") + ",\"metadaten\":\"MP4-ILST\","
                + "\"gps\":false,\"befunde\":[],\"ordx\":\"1.0.0\"}";
    }

    /** Eigenschaften, die über MDB_EIGENSCHAFTEN abgelegt wurden: JSON, wann, von wem – nach der Nummer der Fassung. */
    private final Map<Long, String[]> eigenschaften = new java.util.concurrent.ConcurrentHashMap<>();

    /** Was an einer Fassung abgelegt wurde; {@code null}, wenn nichts. */
    String[] abgelegt(long fassungId) {
        return eigenschaften.get(fassungId);
    }

    private static long zahl(Object o) {
        return o instanceof Number n ? n.longValue() : -1;
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    /** Merkt eine neue Fassung; die erste eines Mediums ist seine Hauptfassung. */
    private List<Object[]> neueFassung(long medium, String bezeichnung, String art, String quelle, String datei,
            String url, String dateiname, Long bytes) {
        Fakemedium m = null;
        for (Fakemedium x : medien) {
            if (x.id() == medium) {
                m = x;
            }
        }
        if (m == null) {
            throw new IllegalStateException("ORA-20924: kein Medium mit der Nummer " + medium);
        }
        int bisher = fassungen(m).size();
        long id = naechste.incrementAndGet();
        neueFassungen.computeIfAbsent(medium, k -> Collections.synchronizedList(new ArrayList<>())).add(new Object[] {
            bd(id), bezeichnung, bisher == 0 ? "J" : "N", art, quelle, datei, url, dateiname,
            dateiname != null && dateiname.endsWith(".jpg") ? "image/jpeg" : "application/octet-stream",
            bytes == null ? null : bd(bytes), bytes == null ? null : "9f8e".repeat(16), bd(bisher + 1),
            "24.12.2026 23:31", null});
        return zeilen(new Object[] {bd(id)});
    }

    /** Antworten des Pakets MDB_MEDIEN (C2): Der Stellvertreter merkt sich, was angelegt, geändert, gelöscht wird. */
    private void medienpaket() {
        antwort("SELECT name, titel, art, pfad FROM mdb_v_quelle", (s, b) -> zeilen(
                new Object[] {"MEDIEN", "Eigene Medien", "SCHREIBEN", quellordner},
                new Object[] {"STANDBILDER", "Standbilder", "LESEN", quellordner + java.io.File.separator + "standbilder"},
                new Object[] {"VIDEOS_CTX", "CTX Studio", "LESEN", "C:\\gibt\\es\\nicht"}));
        antwort("mdb_laden.art(", (s, b) -> {
            String n = String.valueOf(b.get(0)).toLowerCase(Locale.ROOT);
            return zeilen(new Object[] {n.endsWith(".mp4") ? "FILM" : n.endsWith(".jpg") || n.endsWith(".png") ? "BILD"
                : n.endsWith(".mp3") ? "TON" : n.endsWith(".pdf") || n.endsWith(".txt") ? "DOKUMENT" : "SONSTIGES"});
        });
        antwort("SELECT stelle FROM (SELECT m.medium_id", (s, b) -> {
            List<Fakemedium> l = gefiltert(b, 1);
            long id = zahl(b.get(b.size() - 1));
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).id() == id) {
                    return zeilen(new Object[] {bd(i + 1)});
                }
            }
            return zeilen();
        });
        antwort("mdb_medien.anlegen(", (s, b) -> {
            long id = naechste.incrementAndGet();
            List<Fakemedium> l = new ArrayList<>(medien);
            l.add(new Fakemedium(id, text(b.get(1)), text(b.get(2)), text(b.get(4)), Math.max(0, zahl(b.get(6))),
                    gemerkt.get("REIHE"), null, null));
            medien = Collections.unmodifiableList(l);
            gemerkt.clear();
            return zeilen(new Object[] {bd(id)});
        });
        antwort("mdb_medien.wert(", (s, b) -> {
            gemerkt.put(text(b.get(0)), text(b.get(1)));
            return zeilen();
        });
        antwort("mdb_medien.werte_verwerfen", (s, b) -> {
            gemerkt.clear();
            return zeilen();
        });
        antwort("mdb_medien.aendern(", (s, b) -> {
            List<Fakemedium> l = new ArrayList<>();
            for (Fakemedium m : medien) {
                l.add(m.id() != zahl(b.get(1)) ? m : new Fakemedium(m.id(), text(b.get(2)), text(b.get(3)),
                        text(b.get(5)), Math.max(0, zahl(b.get(7))), gemerkt.getOrDefault("REIHE", m.reihe()), m.quelle(),
                        m.datei()));
            }
            medien = Collections.unmodifiableList(l);
            gemerkt.clear();
            return zeilen();
        });
        antwort("mdb_medien.loeschen(", (s, b) -> {
            List<Fakemedium> l = new ArrayList<>(medien);
            l.removeIf(m -> m.id() == zahl(b.get(1)));
            medien = Collections.unmodifiableList(l);
            neueFassungen.remove(zahl(b.get(1)));
            return zeilen();
        });
        antwort("mdb_medien.fassung_verweis(", (s, b) -> neueFassung(zahl(b.get(1)), text(b.get(2)), "BFILE",
                text(b.get(3)), text(b.get(4)), null, text(b.get(4)), 4711L));
        antwort("mdb_medien.fassung_adresse(", (s, b) -> neueFassung(zahl(b.get(1)), text(b.get(2)), "URL", null, null,
                text(b.get(3)), text(b.get(3)).substring(text(b.get(3)).lastIndexOf('/') + 1), null));
        antwort("mdb_medien.fassung_inhalt(", (s, b) -> neueFassung(zahl(b.get(1)), text(b.get(2)), "BLOB", null, null,
                null, text(b.get(3)), ((java.sql.Blob) b.get(4)).length()));
        antwort("mdb_medien.fassung_aendern(", (s, b) -> {
            neueFassungen.values().forEach(l -> l.forEach(f -> {
                if (zahl(f[0]) == zahl(b.get(1))) {
                    f[1] = text(b.get(2));
                }
            }));
            return zeilen();
        });
        antwort("mdb_medien.fassung_haupt(", (s, b) -> {
            for (List<Object[]> l : neueFassungen.values()) {
                if (l.stream().anyMatch(f -> zahl(f[0]) == zahl(b.get(1)))) {
                    l.forEach(f -> f[2] = zahl(f[0]) == zahl(b.get(1)) ? "J" : "N");
                }
            }
            return zeilen();
        });
        antwort("mdb_medien.fassung_entfernen(", (s, b) -> {
            neueFassungen.values().forEach(l -> l.removeIf(f -> zahl(f[0]) == zahl(b.get(1))));
            return zeilen();
        });
    }

    private final Map<String, String> gemerkt = Collections.synchronizedMap(new HashMap<>());
    /** Texte, die über MDB_MEDIEN geschrieben wurden, und wo die Textdatei jetzt liegt (seit C3). */
    private final Map<Long, String> texte = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Long, String[]> textdateien = new java.util.concurrent.ConcurrentHashMap<>();

    private Fakemedium medium(long id) {
        for (Fakemedium m : medien) {
            if (m.id() == id) {
                return m;
            }
        }
        throw new IllegalStateException("ORA-20924: kein Medium mit der Nummer " + id);
    }

    /** Setzt den Titel eines Mediums aus der Kopfzeile TITEL – das Laden aus der Textdatei im Kleinen. */
    private void ausText(long id, String text) {
        texte.put(id, text);
        java.util.regex.Matcher t = java.util.regex.Pattern.compile("(?m)^TITEL:\\s*(.+)$").matcher(text);
        if (t.find()) {
            String titel = t.group(1).trim();
            List<Fakemedium> l = new ArrayList<>();
            for (Fakemedium m : medien) {
                l.add(m.id() != id ? m : new Fakemedium(m.id(), m.kennung(), titel, m.schlagworte(), m.dauerMs(),
                        m.reihe(), m.quelle(), m.datei()));
            }
            medien = Collections.unmodifiableList(l);
        }
    }

    /** Antworten zur Textdatei (C3): Vorschlag, Anlegen, Speichern, Kopie nach MEDIEN. */
    private void textpaket() {
        antwort("mdb_medien.text_vorschlag(", (s, b) -> {
            Fakemedium m = medium(zahl(b.get(1)));
            return zeilen(new Object[] {"MEDIUM: " + m.kennung() + "\nTITEL: " + m.titel() + "\nART: SONSTIGES\n"
                + (m.reihe() == null ? "" : "REIHE: " + m.reihe() + "\n") + "\n== KURZBESCHREIBUNG ==\n"});
        });
        antwort("mdb_medien.text_anlegen(", (s, b) -> {
            Fakemedium m = medium(zahl(b.get(1)));
            String name = m.kennung().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_") + ".txt";
            textdateien.put(m.id(), new String[] {"MEDIEN", name});
            ausText(m.id(), text(b.get(2)));
            return zeilen(new Object[] {name});
        });
        antwort("mdb_medien.text_speichern(", (s, b) -> {
            Fakemedium m = medium(zahl(b.get(1)));
            String bisher = texte.containsKey(m.id()) ? texte.get(m.id()) : m.datei() == null ? null : faketext(m);
            if (text(b.get(2)).equals(bisher)) {
                return zeilen(new Object[] {"UNVERAENDERT"});
            }
            ausText(m.id(), text(b.get(2)));
            return zeilen(new Object[] {"AKTUALISIERT"});
        });
        antwort("mdb_medien.text_kopieren(", (s, b) -> {
            Fakemedium m = medium(zahl(b.get(1)));
            String name = b.get(3) != null ? text(b.get(3)) : m.datei() + ".txt";
            textdateien.put(m.id(), new String[] {b.get(2) == null ? "MEDIEN" : text(b.get(2)), name});
            texte.put(m.id(), "MEDIUM: " + m.kennung() + "\n" + faketext(m).replace("DATEI: ", "DATEI: " + m.quelle() + "/")
                    .replace("DATEI_OHNE_STIMME: ", "DATEI_OHNE_STIMME: " + m.quelle() + "/"));
            return zeilen(new Object[] {name});
        });
    }
    /** Der Ordner, den die Quelle MEDIEN im Stellvertreter hat – die Prüfklasse setzt einen echten. */
    volatile String quellordner = "C:\\NetBeansProjects\\MediaDB_Studio\\medien";

    private static Object[] spalte(String tabelle, String name, String titel, String art, Integer laenge, String pflicht,
            String auswahl, int position, String zustand) {
        return new Object[] {tabelle, name, titel, art, laenge == null ? null : new BigDecimal(laenge), pflicht, auswahl,
            new BigDecimal(position), zustand};
    }

    /** Eine Zeile aus {@code MDB_V_QUELLE} mit Zustand OK. */
    static Object[] quelle(String name, String art, String ordner) {
        return new Object[] {name, "Quelle " + name, art, "MEDIADB_" + name, "C:\\NetBeansProjects\\" + ordner, "OK|"};
    }

    static List<Object[]> zeilen(Object[]... z) {
        List<Object[]> l = new ArrayList<>();
        Collections.addAll(l, z);
        return l;
    }

    /** Antwort für SQL, das {@code teil} enthält (ohne Groß-/Kleinschreibung); spätere gehen vor. */
    FakeJdbc antwort(String teil, Antwort a) {
        String k = teil.toLowerCase(Locale.ROOT);
        antworten.remove(k);
        Map<String, Antwort> neu = new LinkedHashMap<>();
        neu.put(k, a);
        neu.putAll(antworten);
        antworten.clear();
        antworten.putAll(neu);
        return this;
    }

    /** Lässt eine Anweisung mit {@code teil} scheitern. */
    FakeJdbc scheitert(String teil, String meldung) {
        return antwort(teil, (s, b) -> {
            throw new SQLException(meldung);
        });
    }

    FakeJdbc dba(boolean ja) {
        dbaWert = ja ? "TRUE" : "FALSE";
        return this;
    }

    /** Das nächste Öffnen scheitert mit dieser Ausnahme ({@code null} = wieder erlauben). */
    FakeJdbc verbindenScheitert(SQLException x) {
        verbindenScheitert = x;
        return this;
    }

    Verbindungen.Fabrik fabrik() {
        return (url, e) -> {
            SQLException x = verbindenScheitert;
            if (x != null) {
                throw x;
            }
            Verbindung v = new Verbindung(url, e);
            v.proxy = proxy(Connection.class, new VerbindungsHandler(v));
            verbindungen.add(v);
            geoeffnet.incrementAndGet();
            return v.proxy;
        };
    }

    List<Anweisung> ausgefuehrt() {
        synchronized (ausgefuehrt) {
            return new ArrayList<>(ausgefuehrt);
        }
    }

    void vergessen() {
        ausgefuehrt.clear();
    }

    Verbindung letzte() {
        synchronized (verbindungen) {
            return verbindungen.isEmpty() ? null : verbindungen.get(verbindungen.size() - 1);
        }
    }

    int geoeffnet() {
        return geoeffnet.get();
    }

    /** Fäden, auf denen Anweisungen liefen, mit Anzahl. */
    Map<String, Integer> faeden() {
        Map<String, Integer> m = new TreeMap<>();
        for (Anweisung a : ausgefuehrt()) {
            m.merge(a.faden(), 1, Integer::sum);
        }
        return m;
    }

    // ------------------------------------------------------------------ Stellvertreter

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, InvocationHandler h) {
        return (T) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(), new Class<?>[] {typ}, h);
    }

    private static Object leer(Class<?> r) {
        if (r == boolean.class) {
            return false;
        }
        if (r == int.class) {
            return 0;
        }
        if (r == long.class) {
            return 0L;
        }
        if (r == double.class) {
            return 0d;
        }
        if (r == float.class) {
            return 0f;
        }
        if (r == short.class) {
            return (short) 0;
        }
        if (r == byte.class) {
            return (byte) 0;
        }
        return null;
    }

    private final class VerbindungsHandler implements InvocationHandler {
        private final Verbindung v;

        VerbindungsHandler(Verbindung v) {
            this.v = v;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "setAutoCommit":
                    v.autoCommit = (Boolean) a[0];
                    return null;
                case "getAutoCommit":
                    return v.autoCommit;
                case "getTypeMap":
                    return new HashMap<>(v.typen);
                case "setTypeMap":
                    @SuppressWarnings("unchecked")
                    Map<String, Class<?>> t = (Map<String, Class<?>>) a[0];
                    v.typen = new HashMap<>(t);
                    return null;
                case "getMetaData":
                    return proxy(DatabaseMetaData.class, (q, mm, aa) -> {
                        switch (mm.getName()) {
                            case "getDatabaseProductVersion":
                                return "Oracle Database 21c Enterprise Edition Release 21.0.0.0.0 - Production\n"
                                        + "Version 21.3.0.0.0";
                            case "getDriverVersion":
                                return "23.26.2.0.0";
                            case "getConnection":
                                return v.proxy;
                            default:
                                return leer(mm.getReturnType());
                        }
                    });
                case "prepareStatement":
                    pruefeOffen();
                    return proxy(PreparedStatement.class, new AnweisungsHandler((String) a[0]));
                case "prepareCall":
                    pruefeOffen();
                    return proxy(CallableStatement.class, new AnweisungsHandler((String) a[0]));
                case "createClob": {
                    StringBuilder inhalt = new StringBuilder();
                    return proxy(java.sql.Clob.class, (q, mm, aa) -> {
                        switch (mm.getName()) {
                            case "setString":
                                inhalt.setLength(0);
                                inhalt.append((String) aa[1]);
                                return inhalt.length();
                            case "length":
                                return (long) inhalt.length();
                            case "getSubString":
                                return inhalt.toString();
                            case "free":
                                return null;
                            case "toString":
                                return "Clob(" + inhalt.length() + " Zeichen)";
                            case "hashCode":
                                return System.identityHashCode(q);
                            case "equals":
                                return q == aa[0];
                            default:
                                return leer(mm.getReturnType());
                        }
                    });
                }
                case "createBlob": {
                    long[] bytes = {0};
                    java.io.OutputStream aus = new java.io.OutputStream() {
                        @Override
                        public void write(int b) {
                            bytes[0]++;
                        }

                        @Override
                        public void write(byte[] b, int off, int len) {
                            bytes[0] += len;
                            hochgeladen.addAndGet(len);
                            if (langsam > 0) {
                                try {
                                    Thread.sleep(langsam);
                                } catch (InterruptedException x) {
                                    Thread.currentThread().interrupt();
                                }
                            }
                        }
                    };
                    return proxy(java.sql.Blob.class, (q, mm, aa) -> {
                        switch (mm.getName()) {
                            case "setBinaryStream":
                                return aus;
                            case "length":
                                return bytes[0];
                            case "free":
                                freigegeben.incrementAndGet();
                                return null;
                            case "toString":
                                return "Blob(" + bytes[0] + " Byte)";
                            case "hashCode":
                                return System.identityHashCode(q);
                            case "equals":
                                return q == aa[0];
                            default:
                                return leer(mm.getReturnType());
                        }
                    });
                }
                case "commit":
                    v.commits.incrementAndGet();
                    return null;
                case "rollback":
                    v.rollbacks.incrementAndGet();
                    return null;
                case "close":
                    v.zu = true;
                    return null;
                case "isClosed":
                    return v.zu;
                case "isValid":
                    return !v.zu;
                case "unwrap":
                    return null;
                case "isWrapperFor":
                    return false;
                case "toString":
                    return "FakeJdbc-Verbindung " + v.url;
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }

        private void pruefeOffen() throws SQLException {
            if (v.zu) {
                throw new SQLException("Geschlossene Verbindung", "08003", 17008);
            }
        }
    }

    private final class AnweisungsHandler implements InvocationHandler {
        private final String sql;
        private final Map<Integer, Object> binde = new TreeMap<>();
        private final CountDownLatch abgebrochen = new CountDownLatch(1);
        private List<Object[]> letzte = Collections.emptyList();
        /** Die Stellen der OUT-Parameter in der Reihenfolge, in der sie angemeldet wurden: die n-te liest Spalte n. */
        private final List<Integer> aus = new ArrayList<>();
        /** Gibt die Funktion einen REF CURSOR zurück? */
        private boolean zeiger;

        private Object ausgabe(Object[] a) {
            int spalte = a != null && a.length > 0 && a[0] instanceof Integer i ? Math.max(0, aus.indexOf(i)) : 0;
            return letzte.isEmpty() || spalte >= letzte.get(0).length ? null : letzte.get(0)[spalte];
        }

        AnweisungsHandler(String sql) {
            this.sql = sql;
        }

        @Override
        public Object invoke(Object p, Method m, Object[] a) throws Throwable {
            String n = m.getName();
            if (n.startsWith("set") && a != null && a.length >= 2 && a[0] instanceof Integer) {
                Object wert = n.equals("setNull") ? null : a[1];
                if (wert instanceof java.io.Reader r) {
                    // ein Text als Strom (CLOB): ganz lesen
                    StringBuilder b = new StringBuilder();
                    char[] puffer = new char[4096];
                    for (int k = r.read(puffer); k > 0; k = r.read(puffer)) {
                        b.append(puffer, 0, k);
                    }
                    wert = b.toString();
                } else if (wert instanceof java.sql.Clob c) {
                    wert = c.getSubString(1, (int) c.length());
                }
                binde.put((Integer) a[0], wert);
                return null;
            }
            switch (n) {
                case "executeQuery":
                    return ergebnis(ausfuehren());
                case "executeUpdate":
                    ausfuehren();
                    return 0;
                case "execute":
                    letzte = ausfuehren();
                    return false;
                case "getString":
                    return ausgabe(a) == null ? null : ausgabe(a).toString();
                case "getLong":
                    // der Rückgabewert einer Funktion: BEGIN ? := … END;
                    return ausgabe(a) instanceof Number z ? z.longValue() : 0L;
                case "getInt":
                    return ausgabe(a) instanceof Number z ? z.intValue() : 0;
                case "getObject":
                    // ein REF CURSOR (seit F3): Die Zeilen der Antwort sind sein Inhalt
                    return zeiger ? ergebnis(letzte) : ausgabe(a);
                case "cancel":
                    abgebrochen.countDown();
                    return null;
                case "registerOutParameter":
                    if (a != null && a.length > 0 && a[0] instanceof Integer i && !aus.contains(i)) {
                        aus.add(i);
                    }
                    zeiger |= a != null && a.length > 1 && Integer.valueOf(oracle.jdbc.OracleTypes.CURSOR).equals(a[1]);
                    return null;
                case "close":
                    return null;
                case "toString":
                    return "FakeJdbc-Anweisung " + sql;
                case "hashCode":
                    return System.identityHashCode(p);
                case "equals":
                    return p == a[0];
                default:
                    return leer(m.getReturnType());
            }
        }

        private List<Object[]> ausfuehren() throws SQLException {
            List<Object> b = new ArrayList<>(binde.values());
            ausgefuehrt.add(new Anweisung(sql, b, Thread.currentThread().getName()));
            String klein = sql.toLowerCase(Locale.ROOT);
            if (klein.contains("sleep")) {
                try {
                    if (abgebrochen.await(10, TimeUnit.SECONDS)) {
                        throw new SQLException("ORA-01013: Benutzer hat Abbruch des aktuellen Vorgangs angefordert",
                                "72000", 1013);
                    }
                } catch (InterruptedException x) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("unterbrochen", x);
                }
                return Collections.emptyList();
            }
            for (Map.Entry<String, Antwort> e : antworten.entrySet()) {
                if (klein.contains(e.getKey())) {
                    return e.getValue().zeilen(sql, b);
                }
            }
            if (klein.startsWith("select")) {
                throw new SQLException("ORA-00942: Tabelle oder View nicht vorhanden (FakeJdbc kennt: " + sql + ")");
            }
            return Collections.emptyList();
        }
    }

    /** Der Wert einer Spalte; eine Spalte hinter dem Ende der Zeile ist leer. */
    private static Object spalte(Object[] zeile, Object[] a) {
        int i = (Integer) a[0] - 1;
        return i < zeile.length ? zeile[i] : null;
    }

    private ResultSet ergebnis(List<Object[]> zeilen) {
        int spalten = zeilen.isEmpty() ? 1 : zeilen.get(0).length;
        int[] pos = {-1};
        boolean[] warNull = {false};
        return proxy(ResultSet.class, (p, m, a) -> {
            switch (m.getName()) {
                case "next":
                    pos[0]++;
                    return pos[0] < zeilen.size();
                case "getObject": {
                    Object o = spalte(zeilen.get(pos[0]), a);
                    warNull[0] = o == null;
                    return o instanceof Bfilewert w ? bfile(w) : o;
                }
                case "getBlob": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    return o instanceof byte[] d ? blob(d) : null;
                }
                case "getString": {
                    Object o = spalte(zeilen.get(pos[0]), a);
                    warNull[0] = o == null;
                    return o == null ? null : o.toString();
                }
                case "getLong":
                case "getInt": {
                    Object o = zeilen.get(pos[0])[(Integer) a[0] - 1];
                    warNull[0] = o == null;
                    long w = o == null ? 0L : ((Number) o).longValue();
                    return m.getName().equals("getInt") ? (Object) (int) w : (Object) w;
                }
                case "getTimestamp": {
                    Object o = spalte(zeilen.get(pos[0]), a);
                    warNull[0] = o == null;
                    return o instanceof java.sql.Timestamp t ? t : null;
                }
                case "wasNull":
                    return warNull[0];
                case "getMetaData":
                    return proxy(ResultSetMetaData.class, (q, mm, aa) ->
                            "getColumnCount".equals(mm.getName()) ? spalten : leer(mm.getReturnType()));
                case "close":
                    return null;
                default:
                    return leer(m.getReturnType());
            }
        });
    }
}
