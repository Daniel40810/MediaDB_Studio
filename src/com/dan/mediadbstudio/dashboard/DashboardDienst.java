package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Abfrage;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Liest die Zahlen des Dashboards aus dem Paket {@code MDB_DASHBOARD}. Jede Funktion des Pakets für sich: Scheitert
 * eine, steht sie in {@link Stand#probleme()}, und die übrigen Ansichten zeigen trotzdem ihre Zahlen. Alle Methoden
 * laufen auf dem Faden der Sitzung und ändern nichts.
 */
public final class DashboardDienst {

    public static final String BFILE = "BFILE";
    public static final String BLOB = "BLOB";
    public static final String URL = "URL";

    public static final String LADEN = "LADEN";
    public static final String ABGLEICH = "ABGLEICH";
    public static final String UMLAGERN = "UMLAGERN";
    public static final String EINZELN = "EINZELN";

    /** Die Arten eines Mediums in der Folge der Anzeige. */
    public static final List<String> ARTEN = List.of("FILM", "TON", "BILD", "DOKUMENT", "SONSTIGES");
    /** Die Speicherarten in der Folge der Anzeige. */
    public static final List<String> SPEICHERARTEN = List.of(BFILE, BLOB, URL);

    static final int GROESSTE = 10;
    static final int DOPPELTE = 500;
    /** So viele Läufe zeigt das Dashboard höchstens, die jüngsten. */
    public static final int LAEUFE = 200;
    static final int LAUFZEILEN = 200;
    static final int OFFENE = 200;

    private DashboardDienst() {
    }

    // ------------------------------------------------------------------ Bestand

    /** Eine Mediatabelle des Katalogs; ein Entwurf hat keine Medien. */
    public record Tabelle(String name, String titel, String zustand, LocalDateTime erzeugtAm, long medien, long mitText,
            long fassungen, long marken, long bytes, LocalDateTime zuletzt) {

        public boolean angelegt() {
            return "ANGELEGT".equals(zustand);
        }
    }

    /** Medien einer Art in einer Mediatabelle, mit ihrer Laufzeit zusammen. */
    public record Artzahl(String tabelle, String art, long medien, long dauerMs) {
    }

    /** Fassungen einer Speicherart, je Art des Mediums und Mediatabelle. */
    public record Speicherzahl(String tabelle, String art, String speicherart, long fassungen, long bytes,
            long ohneGroesse) {
    }

    /** Fassungen eines Formats, wie ORDX es nennt; Art und Format fehlen, wo nichts gelesen ist. */
    public record Formatzahl(String tabelle, String art, String format, long fassungen, long medien, long bytes) {
    }

    /** Was an einem Tag dazukam und heute noch da ist. */
    public record Zuwachs(String tabelle, LocalDate tag, long medien, long fassungen, long bytes) {
    }

    // ------------------------------------------------------------------ Speicher

    /** Belegter Platz: INHALT, TEXT, SUCHE oder ZEILEN einer Mediatabelle; ohne sie KATALOG oder UEBRIGE. */
    public record Platz(String tabelle, String teil, long segmente, long bytes) {
    }

    /** Belegter Platz in einem Tablespace; Kontingent -1: unbegrenzt, {@code null}: keines genannt. */
    public record Tablespace(String name, long bytes, Long kontingent) {
    }

    /** Eine Quelle; {@code dateien} und {@code bytes} zählen eine Datei einmal, auch bei mehreren Verweisen. */
    public record Quelle(String name, String titel, String art, String pfad, String befund, long tabellen,
            long verweise, long dateien, long bytes, long texte) {

        public boolean ok() {
            return befund != null && befund.startsWith("OK|");
        }
    }

    /** Der letzte fertige Abgleich einer Quelle; ohne Nummer gab es noch keinen. */
    public record Abgleichstand(String tabelle, String quelle, Long id, String art, boolean gruendlich,
            LocalDateTime ende, Long dateien, long verweise, long unveraendert, long neu, long geaendert, long fehlt,
            long hinweise, Long ordnerBytes) {

        public long offen() {
            return neu + geaendert + fehlt;
        }
    }

    /** Eine große oder doppelte Fassung; {@code sha256} und {@code stelle} nur bei den doppelten. */
    public record Fassung(String tabelle, long mediumId, String kennung, String titel, String art, String bezeichnung,
            String speicherart, String ort, long bytes, String sha256, String stelle) {
    }

    // ------------------------------------------------------------------ Läufe

    /**
     * Ein Lauf aus einem der drei Protokolle.
     *
     * @param was        LADEN, ABGLEICH, UMLAGERN oder EINZELN (eine einzeln umgelagerte Fassung)
     * @param gegenstand Bemerkung des Ladelaufs, Quelle des Abgleichs ({@code null}: Adressen) oder Ziel des Umlagerns
     * @param neu        geladen, neu gefunden oder umgelagert
     * @param geaendert  aktualisiert oder geändert gefunden
     * @param fehler     gescheitert oder fehlend
     */
    public record Lauf(String was, long id, String tabelle, String gegenstand, LocalDateTime beginn, Long dauerMs,
            String zustand, long gesamt, long neu, long geaendert, long unveraendert, long fehler, long hinweise,
            String benutzer) {

        public boolean fertig() {
            return "FERTIG".equals(zustand);
        }

        public boolean laeuft() {
            return "LAEUFT".equals(zustand);
        }

        /** Laden oder Umlagern ist gescheitert; ein Abgleich, dem eine Datei fehlt, ist kein Fehler des Laufs. */
        public boolean mitFehler() {
            return fehler > 0 && !ABGLEICH.equals(was);
        }
    }

    /** Eine Zeile aus dem Protokoll eines Laufs. */
    public record Laufzeile(String datei, String kennung, Long mediumId, String ergebnis, String hinweis, Long bytes,
            Long dauerMs) {
    }

    /** Die Zeilen eines Laufs, was scheiterte zuerst; {@code alle}: so viele gibt es im Ganzen. */
    public record Laufzeilen(List<Laufzeile> zeilen, long alle) {
    }

    // ------------------------------------------------------------------ Zustand

    /** Ein Bereich des Zustands, wie das Paket ihn nennt. */
    public enum Bereich {
        SCHEMA("Schema", "gültig", "Tabellen, Pakete, Sichten und Trigger von MEDIADB"),
        QUELLEN("Quellen", "erreichbar", "Verzeichnisobjekte, die der Datenbankdienst lesen und beschreiben kann"),
        SUCHE("Volltextsuche", "bereit", "zwei Text-Indizes je Mediatabelle, für die Medien und für die Marken"),
        ABGLEICH("Abgleich", "ohne offenen Befund", "die Quellen der Mediatabellen nach ihrem letzten Abgleich"),
        ADRESSEN("Adressen", "in Ordnung", "Fassungen mit einer Adresse, nach der letzten Prüfung"),
        EIGENSCHAFTEN("Eigenschaften", "gelesen", "was ORDX über die Dateien der Fassungen weiß"),
        PRUEFSUMMEN("Prüfsummen", "vorhanden", "SHA-256 der eingelagerten und verwiesenen Fassungen");

        private final String titel;
        private final String gut;
        private final String inhalt;

        Bereich(String titel, String gut, String inhalt) {
            this.titel = titel;
            this.gut = gut;
            this.inhalt = inhalt;
        }

        public String titel() {
            return titel;
        }

        /** Wie das heißt, was in Ordnung ist. */
        public String gut() {
            return gut;
        }

        public String inhalt() {
            return inhalt;
        }

        static Bereich von(String name) {
            for (Bereich b : values()) {
                if (b.name().equals(name)) {
                    return b;
                }
            }
            return null;
        }
    }

    /** Die Zahlen eines Bereichs, je Mediatabelle oder ({@code tabelle} leer) für das ganze Schema. */
    public record Zustandszahl(Bereich bereich, String tabelle, long gesamt, long gut, LocalDateTime zuletzt) {
    }

    /** Was in einem Bereich nicht in Ordnung ist. */
    public record Offen(Bereich bereich, String tabelle, Long mediumId, String kennung, String was, String grund,
            long neu, long geaendert, long fehlt, String hinweis) {

        /** Der Gegenstand: Medium mit Fassung, Quelle, Index oder Objekt. */
        public String gegenstand() {
            switch (bereich) {
                case SUCHE:
                    return "MARKEN".equals(was) ? "Index der Marken" : "Index der Medien";
                case SCHEMA:
                    return kennung + (was == null ? "" : " (" + was + ")");
                default:
                    return kennung + (was == null || was.isBlank() ? "" : " · " + was);
            }
        }

        /** Was nicht in Ordnung ist, in einem Satz. */
        public String text() {
            switch (grund == null ? "" : grund) {
                case "UNGELESEN":
                    return "Eigenschaften noch nicht gelesen";
                case "NICHT_LESBAR":
                    return "nicht lesbar" + (hinweis == null ? "" : ": " + hinweis);
                case "OHNE_SHA":
                    return "ohne Prüfsumme";
                case "INDEX_FEHLT":
                    return "den Index gibt es nicht";
                case "INDEX_ZUSTAND":
                    return "der Index ist nicht bereit" + (hinweis == null ? "" : " (" + hinweis + ")");
                case "INDEX_FEHLER":
                    return fehlt + (fehlt == 1 ? " Dokument" : " Dokumente") + " nicht indiziert" + (hinweis == null ? ""
                            : ": " + hinweis);
                case "AUSSTEHEND":
                    return neu + (neu == 1 ? " Dokument steht" : " Dokumente stehen") + " noch aus";
                case "NIE":
                    return bereich == Bereich.ADRESSEN ? "noch nie geprüft" : "noch nie abgeglichen";
                case "BEFUNDE":
                    return befunde(neu, geaendert, fehlt);
                case "UNGUELTIG":
                    return "ungültig – der Nachtrag übersetzt neu";
                case "FEHLT":
                    return hinweis == null ? "antwortet nicht" : hinweis;
                case "GEAENDERT":
                    return hinweis == null ? "der Inhalt hat sich geändert" : hinweis;
                default:
                    return hinweis == null || hinweis.isBlank() ? grund : hinweis;
            }
        }
    }

    /** „3 neu, 1 geändert, 2 fehlen“; ohne Befund „nichts offen“. */
    public static String befunde(long neu, long geaendert, long fehlt) {
        List<String> l = new ArrayList<>();
        if (neu > 0) {
            l.add(neu + " neu");
        }
        if (geaendert > 0) {
            l.add(geaendert + " geändert");
        }
        if (fehlt > 0) {
            l.add(fehlt + (fehlt == 1 ? " fehlt" : " fehlen"));
        }
        return l.isEmpty() ? "nichts offen" : String.join(", ", l);
    }

    // ------------------------------------------------------------------ alles zusammen

    /** Was das Dashboard mit einem Lesen erfährt; danach unveränderlich. */
    public static final class Stand {

        private String schemaVersion;
        private String schemaStand;
        private String ordx;
        private List<Tabelle> tabellen = List.of();
        private List<Artzahl> arten = List.of();
        private List<Speicherzahl> speicherarten = List.of();
        private List<Formatzahl> formate = List.of();
        private List<Zuwachs> zuwachs = List.of();
        private List<Platz> platz = List.of();
        private List<Tablespace> tablespaces = List.of();
        private List<Quelle> quellen = List.of();
        private List<Abgleichstand> abgleiche = List.of();
        private List<Fassung> groesste = List.of();
        private List<Fassung> doppelte = List.of();
        private List<Lauf> laeufe = List.of();
        private long laeufeAlle;
        private List<Zustandszahl> zustand = List.of();
        private List<Offen> offen = List.of();
        private long offenAlle;
        private final Map<String, String> probleme = new LinkedHashMap<>();
        private LocalDateTime gelesenUm = LocalDateTime.now();
        private long dauerMs;

        public String schemaVersion() {
            return schemaVersion;
        }

        public String schemaStand() {
            return schemaStand;
        }

        /** Kennt die Datenbank das Paket, das dieses Studio fragt? */
        public boolean passt() {
            return Version.SCHEMA_ERWARTET.equals(schemaVersion);
        }

        /** Die Version von ORDX oder {@code null}, wenn MEDIADB es nicht erreicht. */
        public String ordx() {
            return ordx;
        }

        public List<Tabelle> tabellen() {
            return tabellen;
        }

        /** Die angelegten Mediatabellen, nach Namen. */
        public List<Tabelle> angelegte() {
            return tabellen.stream().filter(Tabelle::angelegt).toList();
        }

        public boolean angelegt(String name) {
            return name != null && tabellen.stream().anyMatch(t -> t.angelegt() && t.name().equals(name));
        }

        /** Die Stelle einer angelegten Mediatabelle in der Folge der Namen; -1, wenn es sie nicht gibt. */
        public int stelle(String name) {
            List<Tabelle> l = angelegte();
            for (int i = 0; i < l.size(); i++) {
                if (l.get(i).name().equals(name)) {
                    return i;
                }
            }
            return -1;
        }

        public long medien() {
            return tabellen.stream().mapToLong(Tabelle::medien).sum();
        }

        public long fassungen() {
            return tabellen.stream().mapToLong(Tabelle::fassungen).sum();
        }

        public long marken() {
            return tabellen.stream().mapToLong(Tabelle::marken).sum();
        }

        /** Größe aller Fassungen, wie sie an ihnen steht; Adressen ohne Größe zählen nicht. */
        public long bytes() {
            return tabellen.stream().mapToLong(Tabelle::bytes).sum();
        }

        public long laufzeitMs() {
            return arten.stream().mapToLong(Artzahl::dauerMs).sum();
        }

        public List<Artzahl> arten() {
            return arten;
        }

        public long medien(String tabelle, String art) {
            return arten.stream().filter(a -> (tabelle == null || a.tabelle().equals(tabelle)) && a.art().equals(art))
                    .mapToLong(Artzahl::medien).sum();
        }

        public List<Speicherzahl> speicherarten() {
            return speicherarten;
        }

        public long fassungen(String speicherart) {
            return speicherarten.stream().filter(s -> s.speicherart().equals(speicherart)).mapToLong(
                    Speicherzahl::fassungen).sum();
        }

        public long bytes(String speicherart) {
            return speicherarten.stream().filter(s -> s.speicherart().equals(speicherart)).mapToLong(Speicherzahl::bytes)
                    .sum();
        }

        public long ohneGroesse(String speicherart) {
            return speicherarten.stream().filter(s -> s.speicherart().equals(speicherart)).mapToLong(
                    Speicherzahl::ohneGroesse).sum();
        }

        public List<Formatzahl> formate() {
            return formate;
        }

        public List<Zuwachs> zuwachs() {
            return zuwachs;
        }

        public List<Platz> platz() {
            return platz;
        }

        public long platz(String tabelle, String teil) {
            return platz.stream().filter(p -> (tabelle == null || tabelle.equals(p.tabelle())) && (teil == null || teil
                    .equals(p.teil()))).mapToLong(Platz::bytes).sum();
        }

        /** Belegter Platz des Schemas in Byte. */
        public long belegt() {
            return tablespaces.stream().mapToLong(Tablespace::bytes).sum();
        }

        public List<Tablespace> tablespaces() {
            return tablespaces;
        }

        public List<Quelle> quellen() {
            return quellen;
        }

        public List<Abgleichstand> abgleiche() {
            return abgleiche;
        }

        public List<Fassung> groesste() {
            return groesste;
        }

        public List<Fassung> doppelte() {
            return doppelte;
        }

        /** Wie viele Stellen übrig sind, wenn jeder Inhalt nur einmal daläge. */
        public long doppelteStellen() {
            return doppelteZaehlen(false);
        }

        /** Wie viele Byte die doppelten Inhalte über den ersten hinaus brauchen. */
        public long doppelteBytes() {
            return doppelteZaehlen(true);
        }

        private long doppelteZaehlen(boolean bytes) {
            Map<String, Set<String>> stellen = new TreeMap<>();
            long summe = 0;
            for (Fassung f : doppelte) {
                Set<String> s = stellen.computeIfAbsent(f.sha256(), k -> new HashSet<>());
                boolean erste = s.isEmpty();
                if (s.add(f.stelle()) && !erste) {
                    summe += bytes ? f.bytes() : 1;
                }
            }
            return summe;
        }

        public List<Lauf> laeufe() {
            return laeufe;
        }

        /** So viele Läufe stehen in den Protokollen; {@link #laeufe()} nennt höchstens die jüngsten {@value #LAEUFE}. */
        public long laeufeAlle() {
            return laeufeAlle;
        }

        public long laeufe(Predicate<Lauf> p) {
            return laeufe.stream().filter(p).count();
        }

        public Lauf letzter(String... was) {
            for (Lauf l : laeufe) {
                if (was.length == 0 || List.of(was).contains(l.was())) {
                    return l;
                }
            }
            return null;
        }

        public List<Zustandszahl> zustand() {
            return zustand;
        }

        public long gesamt(Bereich b) {
            return zustand.stream().filter(z -> b == null || z.bereich() == b).mapToLong(Zustandszahl::gesamt).sum();
        }

        public long gut(Bereich b) {
            return zustand.stream().filter(z -> b == null || z.bereich() == b).mapToLong(Zustandszahl::gut).sum();
        }

        /** Wann in diesem Bereich zuletzt etwas geschah, oder {@code null}. */
        public LocalDateTime zuletzt(Bereich b) {
            LocalDateTime t = null;
            for (Zustandszahl z : zustand) {
                if (z.bereich() == b && z.zuletzt() != null && (t == null || z.zuletzt().isAfter(t))) {
                    t = z.zuletzt();
                }
            }
            return t;
        }

        public List<Offen> offen() {
            return offen;
        }

        /** So vieles ist offen; {@link #offen()} nennt höchstens die ersten {@value #OFFENE}. */
        public long offenAlle() {
            return offenAlle;
        }

        /** Was sich nicht lesen ließ: Funktion des Pakets und Grund. */
        public Map<String, String> probleme() {
            return java.util.Collections.unmodifiableMap(probleme);
        }

        /** Der Grund, wenn eine dieser Funktionen nicht zu lesen war, sonst {@code null}. */
        public String problem(String... funktionen) {
            for (String f : funktionen) {
                if (probleme.containsKey(f)) {
                    return probleme.get(f);
                }
            }
            return null;
        }

        public LocalDateTime gelesenUm() {
            return gelesenUm;
        }

        public long dauerMs() {
            return dauerMs;
        }
    }

    private interface Teil {
        void lesen() throws SQLException;
    }

    /**
     * Liest alles, was das Dashboard zeigt. Passt die Version des Schemas nicht, liest es nur diese. Ein Abbruch
     * (ORA-01013) beendet das Lesen; jeder andere Fehler nimmt nur die eine Funktion heraus.
     *
     * <p>Ob die Quellen erreichbar sind, prüft die Datenbank zu Beginn einmal für alle Funktionen (seit 0.14.1);
     * danach vergisst sie es wieder.</p>
     */
    public static Stand lesen(Abfrage a) throws SQLException {
        long t0 = System.nanoTime();
        Stand s = new Stand();
        Object[] k = a.zeilen("SELECT mdb_info.version, mdb_info.stufe, mdb_info.teilstufe, mdb_info.stand FROM dual")
                .get(0);
        s.schemaVersion = text(k[0]);
        s.schemaStand = k.length < 4 ? null : text(k[3]);
        if (s.passt()) {
            boolean geprueft = pruefeQuellen(a, s);
            try {
                alles(a, s);
            } finally {
                if (geprueft) {
                    vergissQuellen(a);
                }
            }
        }
        s.gelesenUm = LocalDateTime.now();
        s.dauerMs = (System.nanoTime() - t0) / 1_000_000L;
        return s;
    }

    /**
     * Lässt die Datenbank jede Quelle einmal prüfen und den Befund behalten. Gelingt das nicht oder ist die Datenbank
     * älter als die Skripte, prüft jede Funktion für sich, wie vor 0.14.1 – das dauert nur länger.
     */
    private static boolean pruefeQuellen(Abfrage a, Stand s) throws SQLException {
        if (!Version.SCHEMA_STAND.equals(s.schemaStand)) {
            return false;
        }
        try {
            a.ausfuehren("BEGIN mdb_dashboard.quellen_pruefen; END;");
            return true;
        } catch (SQLException x) {
            if (x.getErrorCode() == 1013) {
                throw x;
            }
            return false;
        }
    }

    private static void vergissQuellen(Abfrage a) {
        try {
            a.ausfuehren("BEGIN mdb_dashboard.quellen_vergessen; END;");
        } catch (SQLException x) {
            // steht im Protokoll; nach 60 Sekunden gelten die Befunde ohnehin nicht mehr
        }
    }

    private static void alles(Abfrage a, Stand s) throws SQLException {
        teil(s, "ordx", () -> s.ordx = a.text("SELECT mdb_eigenschaften.ordx FROM dual"));
        teil(s, "tabellen", () -> s.tabellen = a.zeiger("mdb_dashboard.tabellen", r -> new Tabelle(r.getString(1),
                r.getString(2), r.getString(3), zeit(r, 4), r.getLong(5), r.getLong(6), r.getLong(7), r.getLong(8),
                r.getLong(9), zeit(r, 10))));
        teil(s, "arten", () -> s.arten = a.zeiger("mdb_dashboard.arten", r -> new Artzahl(r.getString(1),
                r.getString(2), r.getLong(3), r.getLong(4))));
        teil(s, "speicherarten", () -> s.speicherarten = a.zeiger("mdb_dashboard.speicherarten",
                r -> new Speicherzahl(r.getString(1), r.getString(2), r.getString(3), r.getLong(4), r.getLong(5),
                        r.getLong(6))));
        teil(s, "formate", () -> s.formate = a.zeiger("mdb_dashboard.formate", r -> new Formatzahl(r.getString(1),
                r.getString(2), r.getString(3), r.getLong(4), r.getLong(5), r.getLong(6))));
        teil(s, "zuwachs", () -> s.zuwachs = a.zeiger("mdb_dashboard.zuwachs", r -> {
            LocalDateTime t = zeit(r, 2);
            return new Zuwachs(r.getString(1), t == null ? null : t.toLocalDate(), r.getLong(3), r.getLong(4),
                    r.getLong(5));
        }).stream().filter(z -> z.tag() != null).toList());
        teil(s, "platz", () -> s.platz = a.zeiger("mdb_dashboard.platz", r -> new Platz(r.getString(1),
                r.getString(2), r.getLong(3), r.getLong(4))));
        teil(s, "tablespaces", () -> s.tablespaces = a.zeiger("mdb_dashboard.tablespaces", r -> new Tablespace(
                r.getString(1), r.getLong(2), zahl(r, 3))));
        teil(s, "quellen", () -> s.quellen = a.zeiger("mdb_dashboard.quellen", r -> new Quelle(r.getString(1),
                r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getLong(6), r.getLong(7),
                r.getLong(8), r.getLong(9), r.getLong(10))));
        teil(s, "abgleiche", () -> s.abgleiche = a.zeiger("mdb_dashboard.abgleiche", r -> new Abgleichstand(
                r.getString(1), r.getString(2), zahl(r, 3), r.getString(4), "J".equals(r.getString(5)), zeit(r, 6),
                zahl(r, 7), r.getLong(8), r.getLong(9), r.getLong(10), r.getLong(11), r.getLong(12), r.getLong(13),
                zahl(r, 14))));
        teil(s, "groesste", () -> s.groesste = a.zeiger("mdb_dashboard.groesste(?)", r -> fassung(r, false),
                GROESSTE));
        teil(s, "doppelte", () -> s.doppelte = a.zeiger("mdb_dashboard.doppelte(?)", r -> fassung(r, true),
                DOPPELTE));
        teil(s, "laeufe", () -> {
            long[] alle = {0};
            s.laeufe = a.zeiger("mdb_dashboard.laeufe(?)", r -> {
                alle[0] = r.getLong(15);
                return new Lauf(r.getString(1), r.getLong(2), r.getString(3), r.getString(4), zeit(r, 5), zahl(r, 6),
                        r.getString(7), r.getLong(8), r.getLong(9), r.getLong(10), r.getLong(11), r.getLong(12),
                        r.getLong(13), r.getString(14));
            }, LAEUFE);
            s.laeufeAlle = alle[0];
        });
        teil(s, "zustand", () -> s.zustand = a.zeiger("mdb_dashboard.zustand", r -> new Zustandszahl(Bereich.von(
                r.getString(1)), r.getString(2), r.getLong(3), r.getLong(4), zeit(r, 5))).stream().filter(
                        z -> z.bereich() != null).toList());
        teil(s, "offen", () -> {
            long[] alle = {0};
            s.offen = a.zeiger("mdb_dashboard.offen(?)", r -> {
                alle[0] = r.getLong(11);
                return new Offen(Bereich.von(r.getString(1)), r.getString(2), zahl(r, 3), r.getString(4),
                        r.getString(5), r.getString(6), r.getLong(7), r.getLong(8), r.getLong(9), r.getString(10));
            }, OFFENE).stream().filter(o -> o.bereich() != null).toList();
            s.offenAlle = alle[0];
        });
    }

    /** Die Zeilen eines Laufs, was scheiterte zuerst. */
    public static Laufzeilen laufzeilen(Abfrage a, String was, long id) throws SQLException {
        long[] alle = {0};
        List<Laufzeile> l = a.zeiger("mdb_dashboard.laufzeilen(?, ?, ?)", r -> {
            alle[0] = r.getLong(8);
            return new Laufzeile(r.getString(1), r.getString(2), zahl(r, 3), r.getString(4), r.getString(5), zahl(r, 6),
                    zahl(r, 7));
        }, was, id, LAUFZEILEN);
        return new Laufzeilen(List.copyOf(l), alle[0]);
    }

    private static void teil(Stand s, String funktion, Teil t) throws SQLException {
        try {
            t.lesen();
        } catch (SQLException x) {
            if (x.getErrorCode() == 1013) {
                throw x;
            }
            s.probleme.put(funktion, Protokoll.kurz(x));
        } catch (RuntimeException x) {
            s.probleme.put(funktion, Protokoll.kurz(x));
        }
    }

    private static Fassung fassung(ResultSet r, boolean doppelt) throws SQLException {
        return new Fassung(r.getString(1), r.getLong(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
                r.getString(7), r.getString(8), r.getLong(9), doppelt ? r.getString(10) : null, doppelt ? r.getString(11)
                        : null);
    }

    private static LocalDateTime zeit(ResultSet r, int spalte) throws SQLException {
        Timestamp t = r.getTimestamp(spalte);
        return t == null ? null : t.toLocalDateTime();
    }

    private static Long zahl(ResultSet r, int spalte) throws SQLException {
        long n = r.getLong(spalte);
        return r.wasNull() ? null : n;
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    // ------------------------------------------------------------------ Worte

    /** „Film“, „Ton“, „Bild“, „Dokument“, „Sonstiges“ – die Art eines Mediums. */
    public static String artText(String art) {
        switch (art == null ? "" : art) {
            case "FILM":
                return "Film";
            case "TON":
                return "Ton";
            case "BILD":
                return "Bild";
            case "DOKUMENT":
                return "Dokument";
            case "SONSTIGES":
                return "Sonstiges";
            default:
                return art == null ? "" : art;
        }
    }

    public static String artMehrzahl(String art) {
        switch (art == null ? "" : art) {
            case "FILM":
                return "Filme";
            case "TON":
                return "Töne";
            case "BILD":
                return "Bilder";
            case "DOKUMENT":
                return "Dokumente";
            default:
                return artText(art);
        }
    }

    /** Die Speicherart einer einzelnen Fassung; {@link #speicherText} nennt alle einer Art. */
    static String speicherEine(String art) {
        return BFILE.equals(art) ? "Verweis" : URL.equals(art) ? "Adresse" : speicherText(art);
    }

    /** „Verweise“, „Eingelagert“, „Adressen“ – wie überall im Studio. */
    public static String speicherText(String speicherart) {
        switch (speicherart == null ? "" : speicherart) {
            case BFILE:
                return "Verweise";
            case BLOB:
                return "Eingelagert";
            case URL:
                return "Adressen";
            default:
                return speicherart == null ? "" : speicherart;
        }
    }

    public static String teilText(String teil) {
        switch (teil == null ? "" : teil) {
            case "INHALT":
                return "Eingelagerte Inhalte";
            case "TEXT":
                return "Beschreibungen";
            case "SUCHE":
                return "Volltext-Indizes";
            case "ZEILEN":
                return "Zeilen und Schlüssel";
            case "KATALOG":
                return "Katalog, Protokolle";
            case "UEBRIGE":
                return "Übriges";
            default:
                return teil == null ? "" : teil;
        }
    }

    public static String laufText(String was) {
        switch (was == null ? "" : was) {
            case LADEN:
                return "Laden";
            case ABGLEICH:
                return "Abgleich";
            case UMLAGERN:
            case EINZELN:
                return "Umlagern";
            default:
                return was == null ? "" : was;
        }
    }
}
