package com.dan.mediadbstudio;

import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.F1Zugang;
import com.dan.mediadbstudio.abgleich.F2Zugang;
import com.dan.mediadbstudio.abgleich.UmlagerDienst;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Eintrag;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Kandidat;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.E3Bibliothek;
import com.dan.mediadbstudio.bibliothek.F2Bibliothek;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import com.sun.net.httpserver.HttpServer;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe F2 ohne Datenbank: das Umlagern zwischen den Speicherarten.
 *
 * <ol>
 *   <li>Der Dienst gegen den Stellvertreter: was sich in welche Richtung umlagern lässt; welche Aufrufe einlagern,
 *       auslagern und das Hereinholen einer Adresse machen; dass jede Fassung ihre eigene Transaktion ist; ein Lauf
 *       mit Fehlern und einer, der abgebrochen wird; das Protokoll.</li>
 *   <li>Das Blatt „Umlagern“ im Modul Abgleich: Pillen und Ziel, Wahl je Zeile, ein Lauf in jede Richtung, das
 *       Protokoll – und ob im Fenster von 1426 × 640 alles frei steht.</li>
 *   <li>Der Schalter „Umlagern …“ im Blatt „Fassungen“ der Bibliothek.</li>
 *   <li>Versionen und Skripte.</li>
 * </ol>
 *
 * <p>Der Stellvertreter spielt hier auch das Paket {@code MDB_UMLAGERN} – in vereinfachter Form: Er wechselt die
 * Speicherart und führt Protokoll, vergleicht aber nichts und schreibt keine Datei. Was das Paket wirklich tut,
 * prüft {@code F2Check} an der Datenbank. Bilder: {@code docs/pruefung/f2_umlagern.png},
 * {@code f2_umlagern_klein.png}, {@code f2_bibliothek_klein.png}. Protokoll: {@code docs/pruefung/f2_smoketest.txt}.</p>
 */
public final class F2SmokeTest {

    private static final String T = "ERKLAERVIDEO";
    /** Woran der Stellvertreter die Abfrage der Fassungen erkennt. */
    private static final String KANDIDATEN = "_fassung f join";

    private F2SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-f2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · F2 SmokeTest – Umlagern zwischen den Speicherarten, ohne Datenbank");
        byte[] bild = new byte[1000];
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            boolean da = !x.getRequestURI().getPath().contains("fehlt");
            x.sendResponseHeaders(da ? 200 : 404, da ? bild.length : -1);
            if (da) {
                try (OutputStream aus = x.getResponseBody()) {
                    aus.write(bild);
                }
            }
            x.close();
        });
        server.start();
        String basis = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            dienst(p, basis);
            if (GraphicsEnvironment.isHeadless()) {
                p.info("kein Bildschirm – das Blatt und die Bibliothek werden nicht geprüft");
            } else {
                blatt(p, basis);
                bibliothek(p, basis);
            }
            skripte(p);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        } finally {
            server.stop(0);
        }
        System.exit(p.ende("f2_smoketest.txt"));
    }

    // ================================================================ Der Stellvertreter für MDB_UMLAGERN

    /** Spielt das Paket: wechselt die Speicherart, führt Protokoll – und weigert sich bei drei Fassungen. */
    private static final class Fakeumlagern {

        /** Nummer, Medium, Kennung, Titel, Bezeichnung, Haupt, Speicherart, Quelle, Datei, Adresse, Dateiname, Bytes. */
        final List<Object[]> fassungen = new ArrayList<>();
        /** Neueste zuerst: Zeit, Kennung, Bezeichnung, von, nach, Herkunft, Ziel, Bytes, Ergebnis, Meldung. */
        final List<Object[]> protokoll = new ArrayList<>();
        final List<String> laeufe = Collections.synchronizedList(new ArrayList<>());
        long lauf = 40;

        Fakeumlagern(FakeJdbc fake, String basis) {
            f(9001, 1, "VIDEOS_CTX/E01", "Der erste Film", "Original", "J", "BFILE", "VIDEOS_CTX", "e01.mp4", null,
                    "e01.mp4", 5000L);
            f(9002, 1, "VIDEOS_CTX/E01", "Der erste Film", "Ohne Stimme", "N", "BFILE", "VIDEOS_CTX", "e01_stumm.mp4",
                    null, "e01_stumm.mp4", 4000L);
            f(9003, 1, "VIDEOS_CTX/E01", "Der erste Film", "Standbild", "N", "BLOB", null, null, null, "e01.png", 900L);
            f(9004, 1, "VIDEOS_CTX/E01", "Der erste Film", "Standbild im Netz", "N", "URL", null, null,
                    basis + "bild.png", "bild.png", 1000L);
            f(9005, 2, "VIDEOS_CTX/E02", "Der zweite Film", "Original", "J", "BLOB", null, null, null, "e02.mp4", 6000L);
            f(9006, 2, "VIDEOS_CTX/E02", "Der zweite Film", "Plakat", "N", "BLOB", null, null, null, "schon_da.png",
                    4000L);
            f(9007, 2, "VIDEOS_CTX/E02", "Der zweite Film", "Plakat im Netz", "N", "URL", null, null,
                    basis + "fehlt.png", null, null);
            f(9008, 3, "MEDIEN/B01", "Ein Film ohne Textdatei", "Original", "J", "BFILE", "MEDIEN", "b01.mp4", null,
                    "b01.mp4", 7000L);

            // was das Modul Abgleich beim Öffnen liest
            fake.antwort("mdb_abgleich.aus_bestand(", (s, b) -> FakeJdbc.zeilen(new Object[] {new BigDecimal(0)}));
            fake.antwort("from mdb_v_tabelle_quelle where tabelle", (s, b) -> FakeJdbc.zeilen(
                    new Object[] {"MEDIEN", "Quelle MEDIEN", "SCHREIBEN", "C:\\x\\medien", null},
                    new Object[] {"VIDEOS_CTX", "Quelle VIDEOS_CTX", "LESEN", "C:\\x\\ctx", null}));
            fake.antwort("select name, titel, art, pfad from mdb_v_quelle", (s, b) -> FakeJdbc.zeilen(
                    new Object[] {"AUSGANG", "Ausgang", "SCHREIBEN", "C:\\x\\ausgang"},
                    new Object[] {"MEDIEN", "Quelle MEDIEN", "SCHREIBEN", "C:\\x\\medien"},
                    new Object[] {"VIDEOS_CTX", "Quelle VIDEOS_CTX", "LESEN", "C:\\x\\ctx"}));
            fake.antwort("from mdb_v_abgleich where tabelle", (s, b) -> List.of());
            fake.antwort("from mdb_v_abgleich_zeile where tabelle", (s, b) -> List.of());

            fake.antwort(KANDIDATEN, (s, b) -> new ArrayList<>(fassungen));
            fake.antwort("from mdb_quelle where art = 'schreiben'", (s, b) -> FakeJdbc.zeilen(new Object[] {"AUSGANG"},
                    new Object[] {"MEDIEN"}));
            fake.antwort("mdb_umlagern.lauf", (s, b) -> FakeJdbc.zeilen(new Object[] {new BigDecimal(++lauf)}));
            fake.antwort("mdb_umlagern.einlagern(", (s, b) -> {
                Object[] f = fassung(b.get(1));
                laeufe.add("einlagern " + f[0] + " Lauf " + wert(b, 2));
                if (zahl(f[0]) == 9008) {
                    throw scheitert(f, "BLOB", "ORA-20943: Die Datei b01.mp4 in MEDIEN ist anders, als die Fassung sie"
                            + " kennt (SHA-256) - erst im Abgleich auffrischen, dann einlagern.", 20943);
                }
                merke(f, "BLOB", "in der Datenbank", null);
                f[6] = "BLOB";
                f[7] = null;
                f[8] = null;
                return List.of();
            });
            fake.antwort("mdb_umlagern.auslagern(", (s, b) -> {
                Object[] f = fassung(b.get(1));
                String q = String.valueOf(b.get(2));
                Object name = wert(b, 3);
                laeufe.add("auslagern " + f[0] + " nach " + q + (name == null ? "" : " als " + name) + " Lauf "
                        + wert(b, 4));
                if (zahl(f[0]) == 9006 && name == null) {
                    throw scheitert(f, "BFILE", "ORA-20931: In der Quelle " + q + " liegt schon eine Datei schon_da.png"
                            + " mit anderem Inhalt - sie bleibt, wie sie ist. Bitte einen anderen Dateinamen nennen: in"
                            + " der Bibliothek, Blatt Fassungen, Umlagern.", 20931);
                }
                if (name != null) {
                    f[10] = name;
                }
                merke(f, "BFILE", q + "/" + f[10], null);
                f[6] = "BFILE";
                f[7] = q;
                f[8] = f[10];
                return List.of();
            });
            fake.antwort("mdb_umlagern.aus_adresse(", (s, b) -> {
                Object[] f = fassung(b.get(1));
                Object q = wert(b, 3);
                laeufe.add("aus_adresse " + f[0] + (q == null ? " in die Datenbank" : " nach " + q) + " Lauf "
                        + wert(b, 5));
                merke(f, q == null ? "BLOB" : "BFILE", q == null ? "in der Datenbank" : q + "/" + f[10], null);
                f[6] = q == null ? "BLOB" : "BFILE";
                f[7] = q;
                f[8] = q == null ? null : f[10];
                f[9] = null;
                return List.of();
            });
            fake.antwort("mdb_umlagern.gescheitert(", (s, b) -> {
                Object[] f = fassung(b.get(1));
                laeufe.add("gescheitert " + f[0] + " nach " + b.get(2) + " Lauf " + wert(b, 4));
                merke(f, String.valueOf(b.get(2)), null, String.valueOf(b.get(3)));
                return List.of();
            });
            fake.antwort("from mdb_umlagerung where tabelle", (s, b) -> new ArrayList<>(protokoll));
        }

        private void f(long id, long medium, Object... rest) {
            Object[] z = new Object[12];
            z[0] = new BigDecimal(id);
            z[1] = new BigDecimal(medium);
            for (int i = 0; i < rest.length; i++) {
                z[i + 2] = rest[i] instanceof Long l ? new BigDecimal(l) : rest[i];
            }
            fassungen.add(z);
        }

        Object[] fassung(Object id) throws SQLException {
            for (Object[] f : fassungen) {
                if (zahl(f[0]) == zahl(id)) {
                    return f;
                }
            }
            throw new SQLException("ORA-20929: In ERKLAERVIDEO gibt es keine Fassung mit der Nummer " + id + ".", "72000",
                    20929);
        }

        private String ort(Object[] f) {
            return "BFILE".equals(f[6]) ? f[7] + "/" + f[8] : "URL".equals(f[6]) ? String.valueOf(f[9])
                    : "in der Datenbank";
        }

        private void merke(Object[] f, String nach, String ziel, String meldung) {
            protokoll.add(0, new Object[] {"25.12.2026 09:" + String.format("%02d", 10 + protokoll.size()) + ":00", f[2],
                f[4], f[6], nach, ort(f), ziel, meldung == null ? f[11] : null, meldung == null ? "OK" : "FEHLER",
                meldung});
        }

        private SQLException scheitert(Object[] f, String nach, String meldung, int code) {
            merke(f, nach, null, meldung);
            return new SQLException(meldung, "72000", code);
        }

        String art(long id) throws SQLException {
            return String.valueOf(fassung(id)[6]);
        }
    }

    private static long zahl(Object o) {
        return ((Number) o).longValue();
    }

    private static Object wert(List<Object> b, int i) {
        return i < b.size() ? b.get(i) : null;
    }

    private static int zaehle(FakeJdbc fake, String teil) {
        int n = 0;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(Locale.ROOT).contains(teil.toLowerCase(Locale.ROOT))) {
                n++;
            }
        }
        return n;
    }

    /** Die Aufrufe des Pakets und die Abschlüsse in ihrer Reihenfolge, kurz. */
    private static String ablauf(FakeJdbc fake) {
        List<String> l = new ArrayList<>();
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            String s = a.sql().toLowerCase(Locale.ROOT);
            Matcher m = Pattern.compile("mdb_umlagern\\.([a-z_]+)").matcher(s);
            if (s.contains(KANDIDATEN) || s.contains("from mdb_")) {
                continue;
            }
            if (m.find()) {
                l.add(m.group(1));
            } else if (s.trim().equals("commit") || s.trim().equals("rollback")) {
                l.add(s.trim().toUpperCase(Locale.ROOT));
            }
        }
        return String.join(" ", l);
    }

    private static Kandidat k(List<Kandidat> l, long id) {
        for (Kandidat k : l) {
            if (k.fassungId() == id) {
                return k;
            }
        }
        throw new IllegalStateException("keine Fassung " + id);
    }

    private static String scheitert(Sitzung s, Kandidat k, boolean ein, String quelle) {
        try {
            s.jetzt("umlagern", a -> {
                UmlagerDienst.lagere(a, T, k, ein, quelle, null);
                return null;
            });
            return "(kein Fehler)";
        } catch (Exception x) {
            Throwable t = x;
            while (t.getCause() != null && !(t instanceof SQLException) && !(t instanceof IllegalArgumentException)) {
                t = t.getCause();
            }
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    // ================================================================ 1 Der Dienst

    private static void dienst(Pruefer p, String basis) throws Exception {
        p.abschnitt("1 Der Dienst gegen den Stellvertreter");
        FakeJdbc fake = new FakeJdbc();
        Fakeumlagern f = new Fakeumlagern(fake, basis);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        try {
            List<Kandidat> l = s.jetzt("Fassungen", a -> UmlagerDienst.kandidaten(a, T));
            StringBuilder b = new StringBuilder();
            for (Kandidat k : l) {
                b.append(k.fassungId()).append(' ').append(k.speicherart()).append(k.hindernis(true) == null ? " ein"
                        : "").append(k.hindernis(false) == null ? " aus" : "").append(" · ");
            }
            p.gleich("die Fassungen der Mediatabelle und wohin sich jede umlagern lässt: ein Verweis nur hinein, eine"
                    + " eingelagerte nur hinaus, eine Adresse beides",
                    "9001 BFILE ein · 9002 BFILE ein · 9003 BLOB aus · 9004 URL ein aus · 9005 BLOB aus · 9006 BLOB aus ·"
                    + " 9007 URL ein aus · 9008 BFILE ein ·", b.toString().trim());
            p.gleich("wo der Inhalt liegt, in Worten", "VIDEOS_CTX/e01.mp4 | in der Datenbank · e01.png | " + basis
                    + "bild.png", k(l, 9001).ort() + " | " + k(l, 9003).ort() + " | " + k(l, 9004).ort());
            p.gleich("warum nicht: die zwei Gründe", "ist schon eingelagert | ist schon ein Verweis", k(l, 9003)
                    .hindernis(true) + " | " + k(l, 9002).hindernis(false));
            p.gleich("auslagern lässt sich in die Quellen zum Schreiben", "[AUSGANG, MEDIEN]", s.jetzt("Quellen",
                    UmlagerDienst::schreibquellen).toString());
            p.gleich("was die Bibliothek für eine Fassung anböte: Verweis, eingelagert, Adresse – und eingelagert, wenn"
                    + " es keine Quelle zum Schreiben gibt", "[In die Datenbank einlagern] | [Als Datei nach AUSGANG"
                    + " auslagern, Als Datei nach MEDIEN auslagern] | [In die Datenbank einlagern, Als Datei nach AUSGANG"
                    + " auslagern, Als Datei nach MEDIEN auslagern] | []", F2Bibliothek.zieleFuer(k(l, 9002), List.of(
                    "AUSGANG", "MEDIEN")) + " | " + F2Bibliothek.zieleFuer(k(l, 9003), List.of("AUSGANG", "MEDIEN"))
                    + " | " + F2Bibliothek.zieleFuer(k(l, 9004), List.of("AUSGANG", "MEDIEN")) + " | " + F2Bibliothek
                    .zieleFuer(k(l, 9003), List.of()));

            fake.vergessen();
            s.jetzt("einlagern", a -> {
                UmlagerDienst.lagere(a, T, k(l, 9002), true, null, null);
                return null;
            });
            p.gleich("einlagern: ein Aufruf des Pakets, dann der Abschluss – ohne Laufnummer", "einlagern COMMIT |"
                    + " [einlagern 9002 Lauf null] | BLOB", ablauf(fake) + " | " + f.laeufe + " | " + f.art(9002));
            fake.vergessen();
            f.laeufe.clear();
            String x = scheitert(s, k(l, 9008), true, null);
            p.pruefe("weigert sich das Paket (die Datei ist anders, ORA-20943), nimmt der Dienst zurück und reicht den"
                    + " Fehler weiter; die Fassung bleibt ein Verweis", x.startsWith("SQLException: ORA-20943") && ablauf(
                    fake).equals("einlagern ROLLBACK") && f.art(9008).equals("BFILE"), x + " | " + ablauf(fake));
            fake.vergessen();
            String y = scheitert(s, k(l, 9003), false, " ") + " | " + scheitert(s, k(l, 9003), true, null) + " | "
                    + scheitert(s, k(l, 9001), false, "MEDIEN");
            p.pruefe("was nicht geht, fragt der Dienst gar nicht erst an: Auslagern ohne Quelle, Einlagern von"
                    + " Eingelagertem, Auslagern eines Verweises", y.equals("IllegalArgumentException: Zum Auslagern"
                    + " fehlt die Quelle. | IllegalArgumentException: Die Fassung „Standbild“ von VIDEOS_CTX/E01 ist schon"
                    + " eingelagert. | IllegalArgumentException: Die Fassung „Original“ von VIDEOS_CTX/E01 ist schon ein"
                    + " Verweis.") && ablauf(fake).isEmpty(), y + " | " + ablauf(fake));

            fake.vergessen();
            f.laeufe.clear();
            s.jetzt("auslagern", a -> {
                UmlagerDienst.lagere(a, T, k(l, 9003), false, "MEDIEN", null);
                return null;
            });
            p.gleich("auslagern: mit der Quelle, ohne eigenen Dateinamen – das Paket nimmt den der Fassung",
                    "auslagern COMMIT | [auslagern 9003 nach MEDIEN Lauf null] | BFILE MEDIEN/e01.png", ablauf(fake)
                    + " | " + f.laeufe + " | " + f.art(9003) + " " + f.fassung(9003)[7] + "/" + f.fassung(9003)[8]);

            fake.vergessen();
            f.laeufe.clear();
            String da = scheitert(s, k(l, 9006), false, "MEDIEN");
            s.jetzt("auslagern", a -> {
                UmlagerDienst.lagere(a, T, k(l, 9006), false, "MEDIEN", " plakat_e02.png ", null);
                return null;
            });
            p.pruefe("liegt am Ziel schon eine andere Datei des Namens (ORA-20931), geht es unter einem anderen"
                    + " Dateinamen – die Fassung trägt ihn danach", da.startsWith("SQLException: ORA-20931") && f.laeufe
                    .toString().equals("[auslagern 9006 nach MEDIEN Lauf null, auslagern 9006 nach MEDIEN als"
                    + " plakat_e02.png Lauf null]") && ablauf(fake).equals("auslagern ROLLBACK auslagern COMMIT")
                    && "MEDIEN/plakat_e02.png".equals(f.fassung(9006)[7] + "/" + f.fassung(9006)[8]), da + " | "
                    + f.laeufe + " | " + ablauf(fake));
            p.gleich("welche Dateinamen taugen: ohne Ordneranteil, nicht leer", "null | Der Dateiname fehlt. | Ein"
                    + " Dateiname ohne Ordneranteil wird erwartet – ohne /, \\ und ohne zwei Punkte hintereinander. |"
                    + " true | true", UmlagerDienst.dateinameFehler("plakat e02.png") + " | " + UmlagerDienst
                    .dateinameFehler("  ") + " | " + UmlagerDienst.dateinameFehler("unter/x.png") + " | "
                    + (UmlagerDienst.dateinameFehler("..\\x.png") != null) + " | " + (UmlagerDienst.dateinameFehler(
                    "x".repeat(256)) != null));

            fake.vergessen();
            f.laeufe.clear();
            long vorher = fake.hochgeladen.get();
            s.jetzt("Adresse", a -> {
                UmlagerDienst.lagere(a, T, k(l, 9004), true, null, null);
                return null;
            });
            p.gleich("eine Adresse hereinholen: Das Studio ruft sie ab, lädt die 1000 Byte hoch und reicht sie dem"
                    + " Paket", "aus_adresse COMMIT | [aus_adresse 9004 in die Datenbank Lauf null] | 1000 | BLOB",
                    ablauf(fake) + " | " + f.laeufe + " | " + (fake.hochgeladen.get() - vorher) + " | " + f.art(9004));
            fake.vergessen();
            f.laeufe.clear();
            String z = scheitert(s, k(l, 9007), false, "MEDIEN");
            p.gleich("antwortet die Adresse nicht (404), erfährt es die Datenbank für ihr Protokoll; die Fassung bleibt"
                    + " eine Adresse", "SQLException: Die Adresse antwortet mit 404. | gescheitert ROLLBACK |"
                    + " [gescheitert 9007 nach BFILE Lauf null] | URL", z + " | " + ablauf(fake) + " | " + f.laeufe
                    + " | " + f.art(9007));

            List<Eintrag> e = s.jetzt("Protokoll", a -> UmlagerDienst.protokoll(a, T, 10));
            p.pruefe("das Protokoll der Datenbank, das Neueste zuerst: sieben Zeilen, drei davon gescheitert – mit dem"
                    + " Grund", e.size() == 7 && !e.get(0).gut() && e.get(0).meldung().equals("Die Adresse antwortet mit"
                    + " 404.") && "URL".equals(e.get(0).von()) && "BFILE".equals(e.get(0).nach()) && e.get(1).gut()
                    && "in der Datenbank".equals(e.get(1).ziel()) && e.get(2).gut() && "MEDIEN/plakat_e02.png".equals(
                    e.get(2).ziel()) && !e.get(3).gut() && e.get(3).meldung().startsWith("ORA-20931") && e.get(4).gut()
                    && "MEDIEN/e01.png".equals(e.get(4).ziel()) && !e.get(5).gut() && e.get(5).meldung().startsWith(
                    "ORA-20943") && e.get(6).gut() && "VIDEOS_CTX/e01_stumm.mp4".equals(e.get(6).herkunft())
                    && Long.valueOf(4000).equals(e.get(6).bytes()), e.toString());
        } finally {
            v.schliessen();
        }

        // ein Lauf über mehrere Fassungen: frischer Stand
        FakeJdbc fake2 = new FakeJdbc();
        Fakeumlagern f2 = new Fakeumlagern(fake2, basis);
        Verbindungen v2 = new Verbindungen(fake2.fabrik());
        Sitzung s2 = v2.oeffnen(Profil.vorschlag(), "x".toCharArray());
        try {
            List<Kandidat> l = s2.jetzt("Fassungen", a -> UmlagerDienst.kandidaten(a, T));
            List<Kandidat> wen = List.of(k(l, 9002), k(l, 9008), k(l, 9004), k(l, 9007));
            List<String> meldungen = Collections.synchronizedList(new ArrayList<>());
            fake2.vergessen();
            Protokoll.leeren();
            Ergebnis e = s2.jetzt("Lauf", a -> UmlagerDienst.sammle(a, T, wen, true, null, meldungen::add, null));
            p.gleich("ein Lauf über vier Fassungen: jede für sich abgeschlossen oder zurückgenommen – ein Fehler hält die"
                    + " übrigen nicht auf", "lauf einlagern COMMIT einlagern ROLLBACK aus_adresse COMMIT gescheitert"
                    + " ROLLBACK", ablauf(fake2));
            p.gleich("alle vier tragen die Laufnummer", "[einlagern 9002 Lauf 41, einlagern 9008 Lauf 41, aus_adresse"
                    + " 9004 in die Datenbank Lauf 41, gescheitert 9007 nach BLOB Lauf 41]", f2.laeufe.toString());
            p.pruefe("das Ergebnis: zwei gelungen, zwei nicht – mit Medium, Fassung und Grund", e.gut() == 2
                    && e.fehler().size() == 2 && e.fehler().get(0).startsWith("MEDIEN/B01 „Original“: ") && e.fehler()
                    .get(0).contains("ORA-20943") && e.fehler().get(1).startsWith("VIDEOS_CTX/E02 „Plakat im Netz“: ")
                    && e.fehler().get(1).contains("Die Adresse antwortet mit 404."), e.fehler().toString());
            p.gleich("unterwegs meldet der Dienst jede Fassung", "[Einlagern: 1 von 4 – VIDEOS_CTX/E01 „Ohne Stimme“,"
                    + " Einlagern: 2 von 4 – MEDIEN/B01 „Original“, Einlagern: 3 von 4 – VIDEOS_CTX/E01 „Standbild im"
                    + " Netz“, Einlagern: 4 von 4 – VIDEOS_CTX/E02 „Plakat im Netz“]", meldungen.toString());
            String text = F2Zugang.text(e, true, null);
            p.pruefe("so meldet es das Blatt", text.startsWith("2 Fassungen eingelagert · ") && text.contains(" ms ·"
                    + " 2 nicht, die erste: MEDIEN/B01 „Original“: ") && F2Zugang.text(new Ergebnis(1, List.of(), 7),
                    false, "MEDIEN").equals("1 Fassung ausgelagert nach MEDIEN · 7 ms"), text);

            fake2.vergessen();
            f2.laeufe.clear();
            List<Kandidat> l2 = s2.jetzt("Fassungen", a -> UmlagerDienst.kandidaten(a, T));
            int[] gefragt = new int[1];
            Ergebnis ab = s2.jetzt("Lauf", a -> UmlagerDienst.sammle(a, T, List.of(k(l2, 9003), k(l2, 9005), k(l2,
                    9006)), false, "AUSGANG", null, () -> gefragt[0]++ >= 1));
            p.gleich("„Abbrechen“ wirkt vor der nächsten Fassung: Die erste ist ausgelagert und abgeschlossen, die"
                    + " übrigen sind unberührt", "1 · [abgebrochen nach 1 von 3] · lauf auslagern COMMIT · [auslagern"
                    + " 9003 nach AUSGANG Lauf 42] · BLOB", ab.gut() + " · " + ab.fehler() + " · " + ablauf(fake2) + " · "
                    + f2.laeufe + " · " + f2.art(9005));
        } finally {
            v2.schliessen();
        }
    }

    // ================================================================ 2 Das Blatt „Umlagern“

    private static void blatt(Pruefer p, String basis) throws Exception {
        p.abschnitt("2 Das Blatt „Umlagern“ im Modul Abgleich");
        Melder melder = C1SmokeTest.melder(p);
        FakeJdbc fake = new FakeJdbc();
        Fakeumlagern f = new Fakeumlagern(fake, basis);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        JFrame[] fenster = new JFrame[1];
        Modul m = F1Zugang.neu(s, fenster, 1600, 900);
        try {
            p.pruefe("das Modul zeigt zuerst den Abgleich; das Blatt „Umlagern“ hat noch nichts gelesen", F2Zugang
                    .vorn(m).equals("ABGLEICH") && zaehle(fake, KANDIDATEN) == 0 && F1Zugang
                    .schalter(m).startsWith("Abgleichen"), F2Zugang.vorn(m) + " · " + F1Zugang.schalter(m));
            p.gleich("der Abgleich mit den zwei Wahlknöpfen im niedrigen Fenster (1426 × 640): Nichts ist abgeschnitten"
                    + " oder verdeckt", "[]", F1Zugang.auslegung(m, fenster[0], 1426, 640).toString());
            F1Zugang.auslegung(m, fenster[0], 1600, 900);

            F2Zugang.blatt(m, "UMLAGERN");
            p.gleich("Wahlknopf „Umlagern“: Das Blatt liest die Fassungen der Mediatabelle – einmal", "UMLAGERN · 1 ·"
                    + " Alle 8 · Verweise 3 · Eingelagert 3 · Adressen 2", F2Zugang.vorn(m) + " · " + zaehle(fake,
                    KANDIDATEN) + " · " + F2Zugang.arten(m));
            p.gleich("das Ziel: in die Datenbank oder in eine der Quellen zum Schreiben", "[in die Datenbank einlagern,"
                    + " als Datei nach AUSGANG auslagern, als Datei nach MEDIEN auslagern]", F2Zugang.ziele(m)
                    .toString());
            p.gleich("gewählt ist anfangs nichts; „Abgleichen“ gehört zum anderen Blatt und ruht", "0 · Alle wählen ·"
                    + " Protokoll", F2Zugang.gewaehlt(m) + " · " + F2Zugang.schalter(m));
            p.gleich("ein Verweis beim Ziel „einlagern“: wählbar (○) – auch die Hauptfassung", "○ | VIDEOS_CTX/E01 ·"
                    + " Der erste Film | Original · Hauptfassung | Verweis | VIDEOS_CTX/e01.mp4 | 4,9 KB |",
                    F2Zugang.zeile(m, 9001));
            p.gleich("eine eingelagerte Fassung beim Ziel „einlagern“: nicht wählbar", "| VIDEOS_CTX/E01 · Der erste"
                    + " Film | Standbild | Eingelagert | in der Datenbank · e01.png | 900 Byte | Ist schon eingelagert.",
                    F2Zugang.zeile(m, 9003));
            p.gleich("eine Adresse ohne bekannte Größe", "○ | VIDEOS_CTX/E02 · Der zweite Film | Plakat im Netz |"
                    + " Adresse | " + basis + "fehlt.png | – |", F2Zugang.zeile(m, 9007));

            F2Zugang.kippe(m, 9003);
            F2Zugang.kippe(m, 9002);
            p.gleich("ein Klick wählt nur, was sich umlagern lässt; der Schalter zählt mit", "1 · ● | VIDEOS_CTX/E01 ·"
                    + " Einlagern (1) · Alle wählen · Protokoll", F2Zugang.gewaehlt(m) + " · " + F2Zugang.zeile(m, 9002)
                    .substring(0, 18) + " · " + F2Zugang.schalter(m));
            F2Zugang.alleWaehlen(m);
            p.gleich("„Alle wählen“: die drei Verweise und die zwei Adressen", "5 · Einlagern (5) · Alle wählen ·"
                    + " Protokoll", F2Zugang.gewaehlt(m) + " · " + F2Zugang.schalter(m));
            D2Ansicht.bild(fenster[0].getRootPane(), "f2_umlagern.png", melder);

            fake.vergessen();
            Protokoll.leeren();
            F2Zugang.umlagern(m);
            p.gleich("der Lauf: fünf Fassungen in der Reihenfolge der Tabelle, jede für sich – danach liest das Blatt"
                    + " neu", "lauf einlagern COMMIT einlagern COMMIT aus_adresse COMMIT gescheitert ROLLBACK einlagern"
                    + " ROLLBACK · 1", ablauf(fake) + " · " + zaehle(fake, KANDIDATEN));
            String meldung = F1Zugang.meldung(m);
            p.pruefe("die Meldung nennt, was gelang und was nicht – mit dem ersten Grund", meldung.startsWith(
                    "3 Fassungen eingelagert · ") && meldung.endsWith(" ms · 2 nicht, die erste: VIDEOS_CTX/E02 „Plakat im"
                    + " Netz“: Die Adresse antwortet mit 404."), meldung);
            int warnungen = 0;
            for (Protokoll.Eintrag e : Protokoll.eintraege()) {
                if (String.valueOf(e).contains("Umlagern: ") && (String.valueOf(e).contains("ORA-20943") || String
                        .valueOf(e).contains("antwortet mit 404"))) {
                    warnungen++;
                }
            }
            p.pruefe("beide Gründe stehen im Protokoll des Studios", warnungen >= 2, String.valueOf(warnungen));
            p.gleich("danach: drei mehr eingelagert, nichts mehr gewählt", "Alle 8 · Verweise 1 · Eingelagert 6 ·"
                    + " Adressen 1 · 0 · Alle wählen · Protokoll", F2Zugang.arten(m) + " · " + F2Zugang.gewaehlt(m) + " · "
                    + F2Zugang.schalter(m));
            p.gleich("die Adresse ist jetzt eingelagert, unter ihrem Dateinamen", "| VIDEOS_CTX/E01 · Der erste Film |"
                    + " Standbild im Netz | Eingelagert | in der Datenbank · bild.png | 1000 Byte | Ist schon"
                    + " eingelagert.", F2Zugang.zeile(m, 9004));

            F2Zugang.ziel(m, "MEDIEN");
            p.gleich("Ziel „nach MEDIEN auslagern“: Jetzt sind die eingelagerten wählbar, die Verweise nicht",
                    "○ | VIDEOS_CTX/E01 · | | MEDIEN/B01 · Ein Film ohne Textdatei | Original · Hauptfassung | Verweis |"
                    + " MEDIEN/b01.mp4 | 6,8 KB | Ist schon ein Verweis.", F2Zugang.zeile(m, 9003).substring(0, 20)
                    + " | " + F2Zugang.zeile(m, 9008));
            F2Zugang.filter(m, "BLOB");
            F2Zugang.alleWaehlen(m);
            p.gleich("Pille „Eingelagert“ und „Alle wählen“: die sechs gezeigten", "6 · 6 · Auslagern (6) · Alle wählen ·"
                    + " Protokoll", F2Zugang.gezeigt(m) + " · " + F2Zugang.gewaehlt(m) + " · " + F2Zugang.schalter(m));
            F2Zugang.alleWaehlen(m);
            p.gleich("noch einmal „Alle wählen“: wieder keine", "0", String.valueOf(F2Zugang.gewaehlt(m)));
            F2Zugang.filter(m, "#ALLE");
            F2Zugang.kippe(m, 9003);
            F2Zugang.kippe(m, 9005);
            F2Zugang.kippe(m, 9006);
            F2Zugang.kippe(m, 9007);
            F2Zugang.ziel(m, null);
            p.gleich("wechselt das Ziel, bleibt nur gewählt, was dorthin geht: von vier gewählten die Adresse", "1 ·"
                    + " Einlagern (1)", F2Zugang.gewaehlt(m) + " · " + F2Zugang.schalter(m).split(" · ")[0]);
            F2Zugang.ziel(m, "MEDIEN");
            F2Zugang.kippe(m, 9007);
            F2Zugang.kippe(m, 9003);
            F2Zugang.kippe(m, 9005);
            F2Zugang.kippe(m, 9006);
            fake.vergessen();
            f.laeufe.clear();
            F2Zugang.umlagern(m);
            p.gleich("der Lauf nach MEDIEN: drei Fassungen mit einer Laufnummer", "lauf auslagern COMMIT auslagern COMMIT"
                    + " auslagern ROLLBACK · [auslagern 9003 nach MEDIEN Lauf 42, auslagern 9005 nach MEDIEN Lauf 42,"
                    + " auslagern 9006 nach MEDIEN Lauf 42]", ablauf(fake) + " · " + f.laeufe);
            meldung = F1Zugang.meldung(m);
            p.pruefe("die Meldung: zwei ausgelagert, eine nicht – am Ziel liegt schon eine andere Datei des Namens"
                    + " (ORA-20931)", meldung.startsWith("2 Fassungen ausgelagert nach MEDIEN · ") && meldung.contains(
                    " ms · 1 nicht: VIDEOS_CTX/E02 „Plakat“: ") && meldung.contains("ORA-20931"), meldung);
            p.gleich("die ausgelagerte Fassung ist ein Verweis in MEDIEN, unter ihrem Dateinamen", "| VIDEOS_CTX/E01 ·"
                    + " Der erste Film | Standbild | Verweis | MEDIEN/e01.png | 900 Byte | Ist schon ein Verweis.",
                    F2Zugang.zeile(m, 9003));

            p.gleich("niedriges Fenster (1426 × 640): Kein Schalter ist abgeschnitten, keiner liegt über Tabelle oder"
                    + " Pillen", "[]", F2Zugang.auslegung(m, fenster[0], 1426, 640).toString());
            D2Ansicht.bild(fenster[0].getRootPane(), "f2_umlagern_klein.png", melder);
            p.gleich("Fenster von 1250 Punkten: Fassung, Speicherart und Größe sind ganz zu lesen (seit 0.14.7)", "[]",
                    F2Zugang.gekuerzt(m, fenster[0], 1250, 640).toString());
            p.gleich("schmales Fenster (1010 × 560): ebenso", "[]", F2Zugang.auslegung(m, fenster[0], 1010, 560)
                    .toString());
            p.gleich("großes Fenster (1600 × 900): ebenso", "[]", F2Zugang.auslegung(m, fenster[0], 1600, 900)
                    .toString());

            F2Zugang.protokoll(m);
            List<String> z = F2Zugang.zeilen(m);
            p.pruefe("„Protokoll“: statt der Fassungen die acht Zeilen der Datenbank, das Neueste zuerst – auch was"
                    + " scheiterte, mit dem Grund", F2Zugang.protokollSicht(m) && z.size() == 8 && z.get(0).startsWith(
                    "25.12.2026 09:17:00 | VIDEOS_CTX/E02 | Plakat | Eingelagert → Verweis | in der Datenbank |  | – |"
                    + " gescheitert | ORA-20931") && z.get(2).equals("25.12.2026 09:15:00 | VIDEOS_CTX/E01 | Standbild |"
                    + " Eingelagert → Verweis | in der Datenbank | MEDIEN/e01.png | 900 Byte | in Ordnung |") && z.get(4)
                    .contains("| Adresse → Eingelagert | " + basis + "fehlt.png |  | – | gescheitert | Die Adresse"
                    + " antwortet mit 404."), z.toString());
            p.gleich("solange das Protokoll gezeigt ist, lässt sich nichts umlagern; der Schalter führt zurück",
                    "Fassungen", F2Zugang.schalter(m));
            p.gleich("auch das Protokoll steht im niedrigen Fenster frei", "[]", F2Zugang.auslegung(m, fenster[0], 1426,
                    640).toString());
            p.gleich("die Rückfrage zählt richtig: eine Fassung als Datei, zwei als Dateien (seit 0.14.8)", "1 Fassung"
                    + " (1,0 KB) als Datei nach MEDIEN auslagern? | 2 Fassungen (2,0 KB) als Dateien nach MEDIEN"
                    + " auslagern? | 1 Fassung in die Datenbank einlagern?", F2Zugang.frage(1, 1024, "MEDIEN") + " | "
                    + F2Zugang.frage(2, 2048, "MEDIEN") + " | " + F2Zugang.frage(1, 0, null));
            p.gleich("im Protokoll sind Zeit, Fassung, Weg, Größe und Ergebnis ganz zu lesen (seit 0.14.7)", "[]",
                    F2Zugang.gekuerzt(m, fenster[0], 1250, 640).toString());
            F2Zugang.auslegung(m, fenster[0], 1600, 900);
            F2Zugang.protokoll(m);
            p.gleich("zurück: wieder die acht Fassungen", "false · 8 · Alle wählen · Protokoll", F2Zugang.protokollSicht(m)
                    + " · " + F2Zugang.zeilen(m).size() + " · " + F2Zugang.schalter(m));

            F2Zugang.blatt(m, "ABGLEICH");
            p.pruefe("Wahlknopf „Abgleich“: das andere Blatt, „Abgleichen“ ist wieder frei", F2Zugang.vorn(m).equals(
                    "ABGLEICH") && F1Zugang.schalter(m).startsWith("Abgleichen"), F1Zugang.schalter(m));
            int gelesen = zaehle(fake, KANDIDATEN);
            F1Zugang.druecke(m, "aktualisieren");
            p.gleich("liest der Abgleich neu, gilt das Blatt „Umlagern“ als überholt – gelesen wird es aber erst, wenn"
                    + " es gezeigt wird", "0", String.valueOf(zaehle(fake, KANDIDATEN) - gelesen));
            F2Zugang.blatt(m, "UMLAGERN");
            p.gleich("dann einmal", "1", String.valueOf(zaehle(fake, KANDIDATEN) - gelesen));
        } finally {
            F1Zugang.schliessen(m, fenster[0]);
            v.schliessen();
        }
    }

    // ================================================================ 3 Die Bibliothek

    private static void bibliothek(Pruefer p, String basis) throws Exception {
        p.abschnitt("3 Der Schalter „Umlagern …“ in der Bibliothek, Blatt „Fassungen“");
        Melder melder = C1SmokeTest.melder(p);
        FakeJdbc fake = new FakeJdbc();
        Map<Long, Object[]> zeilen = new TreeMap<>();
        List<String> rufe = Collections.synchronizedList(new ArrayList<>());
        fake.antwort(KANDIDATEN, (s, b) -> new ArrayList<>(zeilen.values()));
        fake.antwort("from mdb_quelle where art = 'schreiben'", (s, b) -> FakeJdbc.zeilen(new Object[] {"AUSGANG"},
                new Object[] {"MEDIEN"}));
        fake.antwort("mdb_umlagern.auslagern(", (s, b) -> {
            rufe.add("auslagern " + b.get(1) + " nach " + b.get(2) + (wert(b, 3) == null ? "" : " als " + wert(b, 3))
                    + " Lauf " + wert(b, 4));
            return List.of();
        });
        fake.antwort("mdb_umlagern.aus_adresse(", (s, b) -> {
            rufe.add("aus_adresse " + b.get(1));
            throw new SQLException("ORA-20943: Hinter der Adresse liegt etwas anderes, als die Fassung kennt (SHA-256)"
                    + " - sie bleibt eine Adresse.", "72000", 20943);
        });
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        JFrame[] fenster = new JFrame[1];
        Modul m = E3Bibliothek.neu(s, fenster);
        try {
            String kennung = E3Bibliothek.medium(m);
            E3Bibliothek.waehleFassung(m, "Original");
            long original = E3Bibliothek.fassung(m);
            E3Bibliothek.waehleFassung(m, "Standbild");
            long standbild = E3Bibliothek.fassung(m);
            E3Bibliothek.waehleFassung(m, "Standbild im Netz");
            long netz = E3Bibliothek.fassung(m);
            zeilen.put(original, new Object[] {new BigDecimal(original), new BigDecimal(1), kennung, "Titel", "Original",
                "J", "BFILE", "VIDEOS_CTX", "e01.mp4", null, "e01.mp4", new BigDecimal(5000)});
            zeilen.put(standbild, new Object[] {new BigDecimal(standbild), new BigDecimal(1), kennung, "Titel",
                "Standbild", "N", "BLOB", null, null, null, "e01.jpg", new BigDecimal(27149)});
            zeilen.put(netz, new Object[] {new BigDecimal(netz), new BigDecimal(1), kennung, "Titel",
                "Standbild im Netz", "N", "URL", null, null, basis + "bild.png", "bild.png", null});

            p.pruefe("„Eigenschaften nachlesen …“ gilt der ganzen Mediatabelle und steht jetzt im Kopf der Bibliothek",
                    F2Bibliothek.nachlesenImKopf(m), null);
            E3Bibliothek.waehleFassung(m, "Original");
            p.gleich("ein Verweis – auch einer, den die Textdatei nennt: „Umlagern …“ ist frei und bietet das Einlagern",
                    "frei · [In die Datenbank einlagern]", F2Bibliothek.schalter(m).split(" · ")[0] + " · "
                    + F2Bibliothek.ziele(m));
            E3Bibliothek.waehleFassung(m, "Standbild");
            p.gleich("eine eingelagerte Fassung: Das Menü bietet die Quellen zum Schreiben", "[Als Datei nach AUSGANG auslagern, Als Datei nach"
                    + " MEDIEN auslagern]", F2Bibliothek.ziele(m).toString());
            E3Bibliothek.waehleFassung(m, "Standbild im Netz");
            p.gleich("für eine Adresse: beides", "[In die Datenbank einlagern, Als Datei nach AUSGANG auslagern, Als"
                    + " Datei nach MEDIEN auslagern]", F2Bibliothek.ziele(m).toString());

            Kandidat k = s.jetzt("Fassung", a -> UmlagerDienst.kandidat(a, T, standbild));
            fake.vergessen();
            F2Bibliothek.umlagere(m, k, "MEDIEN", null);
            p.gleich("die Wahl „nach MEDIEN“: ein Aufruf des Pakets ohne Laufnummer, der Abschluss, die Meldung – und"
                    + " das Medium wird neu gelesen", "[auslagern " + standbild + " nach MEDIEN Lauf null] · 1 · Die"
                    + " Fassung „Standbild“ liegt jetzt als Datei in MEDIEN.", rufe + " · " + zaehle(fake, "COMMIT")
                    + " · " + E3Bibliothek.meldung(m));
            rufe.clear();
            F2Bibliothek.umlagere(m, k, "AUSGANG", "standbild_e01.jpg");
            p.gleich("mit einem eigenen Dateinamen: Er geht an das Paket, die Meldung nennt ihn", "[auslagern "
                    + standbild + " nach AUSGANG als standbild_e01.jpg Lauf null] · Die Fassung „Standbild“ liegt jetzt"
                    + " als Datei in AUSGANG, unter dem Namen standbild_e01.jpg.", rufe + " · " + E3Bibliothek.meldung(
                    m));
            Kandidat adresse = s.jetzt("Fassung", a -> UmlagerDienst.kandidat(a, T, netz));
            fake.vergessen();
            rufe.clear();
            F2Bibliothek.umlagere(m, adresse, null, null);
            p.pruefe("weigert sich die Datenbank (hinter der Adresse liegt etwas anderes), steht der Grund in der"
                    + " Meldung, und es ist zurückgenommen", rufe.toString().equals("[aus_adresse " + netz + "]")
                    && zaehle(fake, "ROLLBACK") == 1 && zaehle(fake, "COMMIT") == 0 && E3Bibliothek.meldung(m)
                    .contains("ORA-20943"), rufe + " · " + E3Bibliothek.meldung(m));

            E3Bibliothek.waehleFassung(m, "Standbild");
            p.gleich("niedriges Fenster (1426 × 640): Die sieben Schalter des Blatts brauchen höchstens zwei Zeilen,"
                    + " keiner ist abgeschnitten oder liegt über Tabelle und Feldern", "[] · true", E3Bibliothek
                    .auslegung(m, fenster[0], 1426, 640) + " · " + (E3Bibliothek.schalterzeilen(m) <= 2));
            D2Ansicht.bild(fenster[0].getRootPane(), "f2_bibliothek_klein.png", melder);
            p.gleich("schmales Fenster (1010 × 560): nichts abgeschnitten oder verdeckt", "[]", E3Bibliothek.auslegung(
                    m, fenster[0], 1010, 560).toString());
            p.gleich("großes Fenster (1600 × 900): ebenso", "[] · true", E3Bibliothek.auslegung(m, fenster[0], 1600, 900)
                    + " · " + (E3Bibliothek.schalterzeilen(m) <= 2));
        } finally {
            E3Bibliothek.schliessen(m, fenster[0]);
            v.schliessen();
        }
    }

    // ================================================================ 4 Versionen und Skripte

    private static void skripte(Pruefer p) throws Exception {
        p.abschnitt("4 Versionen und Skripte");
        p.pruefe("Studio ab 0.13.0, Schema ab 0.6.1", Version.mindestens("0.13.0") && Version.SCHEMA_ERWARTET
                .compareTo("0.6.1") >= 0, Version.STUDIO + " · " + Version.SCHEMA_ERWARTET + " · "
                + Version.SCHEMA_STAND);
        // Nachgezogen am 25.12.2026: Bei dir suchte diese Klasse nachtrag_0.6.0.sql. Der Name war ein Festwert in
        // Pruefstand, und NetBeans hatte ihn hier eingesetzt, bevor es Pruefstand zur neuen Version übersetzt hatte.
        File quelltext = new File("test/com/dan/mediadbstudio/Pruefstand.java");
        p.pruefe("der Name des Nachtrags passt zur Version des Schemas und wird erst beim Lauf gelesen – kein Festwert,"
                + " den eine Prüfklasse von gestern behalten könnte", Pruefstand.NACHTRAG.equals("nachtrag_"
                + Version.SCHEMA_ERWARTET + ".sql") && (!quelltext.isFile() || lies(quelltext).contains(
                "static final String NACHTRAG = nachtrag();")), Pruefstand.NACHTRAG + (Pruefstand.NACHTRAG.equals(
                "nachtrag_" + Version.SCHEMA_ERWARTET + ".sql") ? "" : " – die Prüfklassen sind älter als Version.java:"
                + " in NetBeans „Clean and Build“ und noch einmal"));
        File db = new File("db");
        if (!db.isDirectory()) {
            p.info("Der Ordner db/ liegt nicht im Arbeitsverzeichnis – die Skripte werden nicht geprüft.");
            return;
        }
        String info = lies(new File(db, "20_katalog/20_mdb_info.sql"));
        p.pruefe("mdb_info nennt dieselbe Version und denselben Stand wie das Studio", info.contains("c_version   "
                + "CONSTANT VARCHAR2(20) := '" + Version.SCHEMA_ERWARTET + "'") && info.contains("c_stand     CONSTANT"
                + " VARCHAR2(20) := '" + Version.SCHEMA_STAND + "'"), null);
        List<String> tun = new ArrayList<>();
        List<String> zeigen = new ArrayList<>();
        for (File f : db.listFiles()) {
            if (f.getName().matches("nachtrag_\\d+\\.\\d+\\.\\d+\\.sql")) {
                if (Pattern.compile("(?m)^@db/").matcher(lies(f)).find()) {
                    tun.add(f.getName());
                } else if (!lies(f).contains("@db/" + Pruefstand.NACHTRAG)) {
                    zeigen.add(f.getName());
                }
            }
        }
        p.pruefe("es gibt genau einen Nachtrag, der etwas tut – " + Pruefstand.NACHTRAG + "; alle älteren verweisen auf"
                + " ihn", tun.equals(List.of(Pruefstand.NACHTRAG)) && zeigen.isEmpty(), tun + " · " + zeigen);
        String install = lies(new File(db, "install.sql"));
        String nachtrag = lies(new File(db, Pruefstand.NACHTRAG));
        for (String[] x : new String[][] {{"install.sql", install}, {Pruefstand.NACHTRAG, nachtrag}}) {
            List<String> fehlt = new ArrayList<>();
            Matcher m = Pattern.compile("(?m)^@(db/\\S+\\.sql)\\s*$").matcher(x[1]);
            while (m.find()) {
                if (!new File(m.group(1)).isFile()) {
                    fehlt.add(m.group(1));
                }
            }
            p.pruefe("db/" + x[0] + ": jede aufgerufene Datei ist da; das Umlagern kommt nach dem Abgleich, den Fehlern"
                    + " und den Eigenschaften – Sequenzen, Tabelle, Trigger, Paket", fehlt.isEmpty() && vor(x[1],
                    "74_sichten.sql", "80_sequenzen.sql") && vor(x[1], "80_sequenzen.sql", "81_tabellen.sql") && vor(
                    x[1], "81_tabellen.sql", "82_trigger.sql") && vor(x[1], "82_trigger.sql", "83_mdb_umlagern.sql")
                    && vor(x[1], "24_mdb_fehler.sql", "83_mdb_umlagern.sql") && vor(x[1], "32b_mdb_eigenschaften.sql",
                    "83_mdb_umlagern.sql") && vor(x[1], "73_mdb_abgleich.sql", "83_mdb_umlagern.sql"), fehlt.toString());
        }
        // MDB_DATEI und MDB_TEXT sind seit Stufe A unverändert: Der Nachtrag übersetzt sie nicht neu
        p.pruefe("db/install.sql: MDB_DATEI und MDB_TEXT, auf die das Paket baut, kommen vor ihm", vor(install,
                "26_mdb_datei.sql", "83_mdb_umlagern.sql") && vor(install, "43_mdb_text.sql", "83_mdb_umlagern.sql"),
                null);
        p.pruefe("der Nachtrag nimmt 0.6.0 und 0.6.1 an, prüft am Ende die sechs Objekte des Umlagerns und setzt die"
                + " Version", nachtrag.contains("'0.6.0', '0.6.1'") && nachtrag.contains("l_umlagern <> 6") && nachtrag
                .contains("mdb_info.version <> '" + Version.SCHEMA_ERWARTET + "'"), null);
        List<String> nichtAscii = new ArrayList<>();
        for (String d : List.of("80_umlagern/80_sequenzen.sql", "80_umlagern/81_tabellen.sql",
                "80_umlagern/82_trigger.sql", "80_umlagern/83_mdb_umlagern.sql", Pruefstand.NACHTRAG,
                "nachtrag_0.6.0.sql", "install.sql", "20_katalog/24_mdb_fehler.sql", "20_katalog/20_mdb_info.sql")) {
            String t = lies(new File(db, d));
            if (!t.chars().allMatch(c -> c < 128) || t.contains("\r")) {
                nichtAscii.add(d);
            }
        }
        p.pruefe("die neuen und geänderten Skripte sind ASCII mit Unix-Zeilenenden", nichtAscii.isEmpty(),
                nichtAscii.toString());

        String paket = lies(new File(db, "80_umlagern/83_mdb_umlagern.sql"));
        String rumpf = paket.substring(paket.indexOf("CREATE OR REPLACE PACKAGE BODY"));
        String fehlerzeile = rumpf.substring(rumpf.indexOf("PROCEDURE merke_fehler("), rumpf.indexOf(
                "END merke_fehler;"));
        p.pruefe("das Paket schließt nicht ab – außer in der eigenen Transaktion, die einen Fehler festhält", zaehle(
                rumpf, "COMMIT;") == 1 && fehlerzeile.contains("PRAGMA AUTONOMOUS_TRANSACTION;") && zaehle(fehlerzeile,
                "COMMIT;") == 1 && zaehle(rumpf, "PRAGMA AUTONOMOUS_TRANSACTION") == 1, zaehle(rumpf, "COMMIT;") + " · "
                + zaehle(rumpf, "PRAGMA AUTONOMOUS_TRANSACTION"));
        // Nachgezogen mit dem Stand F2-2: Ein bloßes RAISE verlor an der Datenbank die Fehlernummer, wenn die
        // Prozedur, die den Fehler festhält, dabei selbst einen Fehler abfing – beim Aufrufer kam ORA-06512 an.
        int weiter = 0;
        Matcher reicht = Pattern.compile("reiche_weiter\\(l_code, l_fehler\\);\\s+RAISE;").matcher(rumpf);
        while (reicht.find()) {
            weiter++;
        }
        p.pruefe("im Fehlerzweig hält das Paket erst Nummer und Meldung fest und reicht eigene Fehler mit beidem neu"
                + " weiter – vor jedem der fünf RAISE; und die Prozedur für das Protokoll fängt im gewöhnlichen Ablauf"
                + " nichts ab: Sie fragt mit COUNT und MAX, statt Fehler zu fangen", weiter == 5 && zaehle(rumpf,
                "RAISE;") == 5 && zaehle(rumpf, "l_code   := SQLCODE;") == 5 && !fehlerzeile.contains(":= tabelle(")
                && !fehlerzeile.contains(":= lies(") && zaehle(fehlerzeile, "EXCEPTION") == 1 && fehlerzeile.contains(
                "SELECT COUNT(*), MAX(name)") && fehlerzeile.contains("'SELECT MAX(f.medium_id),") && rumpf.contains(
                "RAISE_APPLICATION_ERROR(p_code, SUBSTRB(REGEXP_REPLACE(l_text, '^ORA-[0-9]+: '), 1, 2000));"),
                weiter + " · " + zaehle(rumpf, "RAISE;"));
        // PLS-00231: Eine Funktion, die nur der Rumpf kennt, darf nicht in einer SQL-Anweisung stehen
        List<String> inSql = new ArrayList<>();
        Matcher sql = Pattern.compile("(?s)\\b(INSERT INTO|SELECT COUNT|UPDATE mdb_|DELETE FROM)\\b.*?;").matcher(rumpf);
        while (sql.find()) {
            for (String privat : List.of("ort(", "ms_seit(", "einzeilig(", "name_aus(", "schreibquelle(",
                    "tabelle(")) {
                if (Pattern.compile("(?<![A-Za-z_.])" + Pattern.quote(privat)).matcher(sql.group()).find()) {
                    inSql.add(privat + " in: " + sql.group().substring(0, Math.min(40, sql.group().length())));
                }
            }
        }
        p.pruefe("keine Funktion, die nur der Rumpf kennt, steht in einer SQL-Anweisung (PLS-00231)", inSql.isEmpty(),
                inSql.toString());
        p.pruefe("überschrieben wird nie: Vor dem Schreiben fragt das Paket, ob die Datei da ist; bei anderem Inhalt"
                + " bricht es ab (ORA-20931)", vor(rumpf, "IF mdb_datei.vorhanden(q.name, p_datei) = 1 THEN",
                "schreibe(q, p_datei, p_inhalt);") && vor(rumpf, "mdb_fehler.c_datei_vorhanden",
                "schreibe(q, p_datei, p_inhalt);") && zaehle(rumpf, "UTL_FILE.FOPEN(") == 1, null);
        String aus = rumpf.substring(rumpf.indexOf("PROCEDURE auslagern("), rumpf.indexOf("END auslagern;"));
        p.pruefe("auslagern: erst die Datei ablegen und vergleichen, dann den Inhalt leeren; scheitert das Umstellen,"
                + " nimmt das Paket die eigene Datei zurück", vor(aus, "lege_ab(q, l_datei, l_inhalt, l_sha,"
                + " l_geschrieben);", "inhalt = NULL") && vor(aus, "inhalt = NULL", "nimm_zurueck(q, l_datei,"
                + " l_geschrieben);") && vor(rumpf, "p_geschrieben := TRUE;", "IF mdb_datei.sha256(q.name, p_datei) <>"
                + " p_sha THEN") && vor(rumpf.substring(rumpf.indexOf("PROCEDURE nimm_zurueck(")), "IF p_geschrieben THEN",
                "UTL_FILE.FREMOVE(q.verzeichnis, p_datei);"), null);
        String ein = rumpf.substring(rumpf.indexOf("PROCEDURE einlagern("), rumpf.indexOf("END einlagern;"));
        p.pruefe("einlagern: Die SHA-256 muss stimmen, bevor etwas geändert wird (ORA-20943), und keine Datei wird"
                + " entfernt; eine Sperre für Verweise aus der Textdatei gibt es nicht – der Lader lässt Eingelagertes,"
                + " wie es ist", vor(ein, "mdb_datei.inhalt(r.quelle, r.datei)", "mdb_fehler.c_inhalt_anders") && vor(
                ein, "mdb_fehler.c_inhalt_anders", "UPDATE ") && !ein.contains("FREMOVE") && !rumpf.contains(
                "c_aus_textdatei") && lies(new File(db, "40_lader/44_mdb_laden.sql")).contains("IF l_art <> 'BFILE'"
                + " THEN\n      RETURN;"), null);
        String fehler = lies(new File(db, "20_katalog/24_mdb_fehler.sql"));
        p.pruefe("die zwei neuen Fehler stehen in MDB_FEHLER: ORA-20942 und ORA-20943", fehler.contains(
                "c_umlagern_falsch     CONSTANT PLS_INTEGER := -20942;") && fehler.contains("c_inhalt_anders      "
                + " CONSTANT PLS_INTEGER := -20943;"), null);
        String tabellen = lies(new File(db, "80_umlagern/81_tabellen.sql"));
        p.pruefe("das Protokoll hängt an der Mediatabelle und kennt nur die zwei Ziele und zwei Ergebnisse", zaehle(
                tabellen, "REFERENCES mdb_mediatabelle (name) ON DELETE CASCADE") == 1 && tabellen.contains(
                "CHECK (nach IN (''BLOB'', ''BFILE''))") && tabellen.contains("CHECK (ergebnis IN (''OK'',"
                + " ''FEHLER''))"), null);

        // Tabellen, Sichten, Sequenzen und Pakete teilen sich einen Namensraum (ORA-00955, Stand F1-1)
        Map<String, String> namen = new TreeMap<>();
        List<String> doppelt = new ArrayList<>();
        List<File> alle = new ArrayList<>();
        sammle(db, alle);
        Pattern anlegen = Pattern.compile("(?i)CREATE\\s+(?:OR\\s+REPLACE\\s+)?(?:FORCE\\s+)?(TABLE|VIEW|SEQUENCE|PACKAGE(?!\\s+BODY)"
                + "|PROCEDURE|FUNCTION|TYPE(?!\\s+BODY))\\s+(?:mediadb\\.)?([A-Za-z][A-Za-z0-9_$#]*)");
        for (File f : alle) {
            Matcher m = anlegen.matcher(lies(f));
            while (m.find()) {
                String art = m.group(1).toUpperCase(Locale.ROOT);
                String name = m.group(2).toUpperCase(Locale.ROOT);
                String vorher = namen.putIfAbsent(name, art);
                if (vorher != null && !vorher.equals(art) && !doppelt.contains(name)) {
                    doppelt.add(name + " (" + vorher + " und " + art + ")");
                }
            }
        }
        p.pruefe("kein Name ist in den Skripten zweimal vergeben – " + namen.size() + " Namen in einem Namensraum; das"
                + " Paket heißt MDB_UMLAGERN, die Tabelle MDB_UMLAGERUNG", doppelt.isEmpty() && "PACKAGE".equals(namen
                .get("MDB_UMLAGERN")) && "TABLE".equals(namen.get("MDB_UMLAGERUNG")) && "SEQUENCE".equals(namen.get(
                "MDB_UMLAGERLAUF_SEQ")) && "SEQUENCE".equals(namen.get("MDB_UMLAGERUNG_SEQ")), doppelt.toString());
    }

    private static void sammle(File ordner, List<File> l) {
        File[] d = ordner.listFiles();
        if (d != null) {
            for (File f : d) {
                if (f.isDirectory()) {
                    sammle(f, l);
                } else if (f.getName().endsWith(".sql")) {
                    l.add(f);
                }
            }
        }
    }

    private static int zaehle(String text, String teil) {
        int n = 0;
        for (int i = text.indexOf(teil); i >= 0; i = text.indexOf(teil, i + 1)) {
            n++;
        }
        return n;
    }

    private static boolean vor(String text, String erst, String dann) {
        int a = text.indexOf(erst);
        int b = text.indexOf(dann);
        return a >= 0 && b > a;
    }

    private static String lies(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
