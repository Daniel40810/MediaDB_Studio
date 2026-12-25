package com.dan.mediadbstudio;

import com.dan.mediadbstudio.abgleich.AbgleichDienst;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Datei;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Lauf;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Quelle;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Zeile;
import com.dan.mediadbstudio.abgleich.F1Zugang;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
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
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe F1 ohne Datenbank: der Abgleich zwischen Ordner und Mediatabelle.
 *
 * <ol>
 *   <li>Sichten und Adressen: was das Studio in einem Ordner sieht; was es zu einer Adresse sagt, die antwortet,
 *       anders antwortet oder fehlt.</li>
 *   <li>Der Dienst gegen den Stellvertreter: welche Aufrufe ein Abgleich macht – mit Ordner, ohne Ordner, mit einem
 *       anderen Ordner als die Datenbank; Adressen; laden, anlegen, auffrischen.</li>
 *   <li>Das Modul: Pillen und Zahlen, Wahl je Zeile, „Neue laden“, „Geänderte auffrischen“, Zuordnung, Sprung in
 *       die Bibliothek – und ob im Fenster von 1426 × 640 alles frei steht.</li>
 *   <li>Versionen und Skripte.</li>
 * </ol>
 *
 * <p>Der Stellvertreter spielt hier auch das Paket {@code MDB_ABGLEICH} – in vereinfachter Form. Was das Paket
 * wirklich entscheidet, prüft {@code F1Check} an der Datenbank. Bilder: {@code docs/pruefung/f1_abgleich.png},
 * {@code f1_abgleich_klein.png}. Protokoll: {@code docs/pruefung/f1_smoketest.txt}.</p>
 */
public final class F1SmokeTest {

    private static final String T = "ERKLAERVIDEO";

    private F1SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-f1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · F1 SmokeTest – Abgleich mit den Ordnern, ohne Datenbank");
        byte[] bild = new byte[1000];
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            String pfad = x.getRequestURI().getPath();
            boolean kopf = "HEAD".equals(x.getRequestMethod());
            int status = pfad.contains("fehlt") ? 404 : pfad.contains("ohnekopf") && kopf ? 405 : 200;
            byte[] d = pfad.contains("anders") ? new byte[1200] : pfad.contains("inhalt") ? "x".repeat(1000).getBytes(
                    StandardCharsets.UTF_8) : bild;
            if (kopf) {
                if (status == 200) {
                    x.getResponseHeaders().add("Content-Length", String.valueOf(d.length));
                }
                x.sendResponseHeaders(status, -1);
            } else {
                x.sendResponseHeaders(status, status == 200 ? d.length : -1);
                if (status == 200) {
                    try (OutputStream aus = x.getResponseBody()) {
                        aus.write(d);
                    }
                }
            }
            x.close();
        });
        server.start();
        String basis = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        File ordner = Files.createTempDirectory("mediadbstudio-f1-ordner-").toFile();
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            lege(ordner);
            sichten(p, ordner, basis, bild);
            dienst(p, ordner, basis);
            if (GraphicsEnvironment.isHeadless()) {
                p.info("kein Bildschirm – das Modul wird nicht geprüft");
            } else {
                modul(p, ordner, basis);
            }
            skripte(p);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        } finally {
            server.stop(0);
        }
        System.exit(p.ende("f1_smoketest.txt"));
    }

    /** Der Ordner der Probe: was die Mediatabelle kennt, was neu ist, ein Unterordner und etwas Unbekanntes. */
    private static void lege(File ordner) throws Exception {
        String[][] d = {{"bekannt.txt", "300"}, {"anders.txt", "320"}, {"film_a.mp4", "5000"}, {"film_b.mp4", "6100"},
            {"neu.txt", "280"}, {"neu_film.mp4", "7000"}, {"bild1.jpg", "900"}, {"bild2.png", "950"},
            {"notiz.xyz", "12"}, {"standbild.jpg", "640"}, {"kaputt.txt", "30"}, {"doppelt.jpg", "77"}};
        for (String[] x : d) {
            Files.write(new File(ordner, x[0]).toPath(), new byte[Integer.parseInt(x[1])]);
        }
        Files.createDirectory(new File(ordner, "unter").toPath());
    }

    // ================================================================ 1 Sichten und Adressen

    private static void sichten(Pruefer p, File ordner, String basis, byte[] bild) throws Exception {
        p.abschnitt("1 Sichten und Adressen, ohne Datenbank");
        List<Datei> l = AbgleichDienst.sichte(ordner.getAbsolutePath());
        StringBuilder b = new StringBuilder();
        for (Datei d : l) {
            b.append(d.name()).append(d.ordner() ? "/" : ":" + d.bytes()).append(' ');
        }
        p.gleich("der Ordner: Dateien mit Größe und der Unterordner, nach Namen", "anders.txt:320 bekannt.txt:300"
                + " bild1.jpg:900 bild2.png:950 doppelt.jpg:77 film_a.mp4:5000 film_b.mp4:6100 kaputt.txt:30"
                + " neu.txt:280 neu_film.mp4:7000 notiz.xyz:12 standbild.jpg:640 unter/", b.toString().trim());
        p.pruefe("ein Ordner, den es nicht gibt, und ein leerer Pfad: nichts zu sichten", AbgleichDienst.sichte(
                new File(ordner, "gibt-es-nicht").getAbsolutePath()) == null && AbgleichDienst.sichte(" ") == null
                && AbgleichDienst.sichte(null) == null, null);

        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        String sha = FakeJdbc.sha(bild);
        p.gleich("Adresse antwortet, Größe stimmt", "UNVERAENDERT · 1000 · Antwortet; die Größe stimmt.", antwort(
                http, basis + "gleich.png", 1000L, sha, false));
        p.gleich("gründlich: auch SHA-256 stimmt", "UNVERAENDERT · 1000 · Antwortet; Größe und SHA-256 stimmen.",
                antwort(http, basis + "gleich.png", 1000L, sha, true));
        p.gleich("andere Größe: geändert", "GEAENDERT · 1200 · Hinter der Adresse liegen 1200 Byte, die Fassung nennt"
                + " 1000.", antwort(http, basis + "anders.png", 1000L, sha, false));
        p.gleich("gleiche Größe, anderer Inhalt: Das merkt nur „Gründlich“", "UNVERAENDERT · GEAENDERT · Gleiche"
                + " Größe, anderer Inhalt (SHA-256).", antwort(http, basis + "inhalt.png", 1000L, sha, false).substring(
                0, 12) + " · " + antwort(http, basis + "inhalt.png", 1000L, sha, true).replace(" · 1000", ""));
        p.gleich("404: fehlt", "FEHLT · null · Die Adresse antwortet mit 404 – dort liegt nichts mehr.", antwort(http,
                basis + "fehlt.png", 1000L, sha, false));
        p.gleich("ein Server, der HEAD nicht kennt: Dann holt das Studio den Inhalt", "UNVERAENDERT · 1000 ·"
                + " Antwortet; die Größe stimmt.", antwort(http, basis + "ohnekopf.png", 1000L, sha, false));
        p.gleich("die Fassung nennt keine Größe: antwortet, nichts zu vergleichen", "UNVERAENDERT · 1000 · Antwortet;"
                + " die Fassung nennt keine Größe zum Vergleichen.", antwort(http, basis + "gleich.png", null, null,
                false));
        String tot = antwort(http, "http://127.0.0.1:1/nichts.png", 1000L, sha, false);
        p.pruefe("niemand antwortet: fehlt, mit dem Grund", tot.startsWith("FEHLT · null · Die Adresse antwortet nicht"
                + " – "), tot);

        p.gleich("ein Lauf in einem Satz", "MEDIEN: 13 Dateien im Ordner, 5 geprüft – 4 neu, 2 geändert, 1 fehlt,"
                + " 2 Hinweise · gründlich · 42 ms", new Lauf(1, T, "MEDIEN", "ORDNER", true, null, 42, 13, 5, 2, 4, 2,
                1, 2).text());
        p.gleich("ohne Ordner, alles in Ordnung", "MEDIEN: Ordner nicht gesichtet, 5 geprüft – alles unverändert ·"
                + " 7 ms", new Lauf(1, T, "MEDIEN", "VERWEISE", false, null, 7, null, 5, 5, 0, 0, 0, 0).text());
    }

    private static String antwort(java.net.http.HttpClient http, String url, Long soll, String sha, boolean gruendlich)
            throws Exception {
        java.lang.reflect.Method m = AbgleichDienst.class.getDeclaredMethod("frage", java.net.http.HttpClient.class,
                String.class, Long.class, String.class, boolean.class);
        m.setAccessible(true);
        Object a = m.invoke(null, http, url, soll, sha, gruendlich);
        java.lang.reflect.Method befund = a.getClass().getDeclaredMethod("befund");
        java.lang.reflect.Method bytes = a.getClass().getDeclaredMethod("bytes");
        java.lang.reflect.Method hinweis = a.getClass().getDeclaredMethod("hinweis");
        befund.setAccessible(true);
        bytes.setAccessible(true);
        hinweis.setAccessible(true);
        return befund.invoke(a) + " · " + bytes.invoke(a) + " · " + hinweis.invoke(a);
    }

    // ================================================================ Stellvertreter für MDB_ABGLEICH

    /**
     * Spielt das Paket {@code MDB_ABGLEICH} für die Mediatabelle ERKLAERVIDEO und die Quelle MEDIEN – vereinfacht:
     * Es kennt zwei Textdateien und drei Verweise und bestimmt den Rest nach dem Namen.
     */
    private static final class Fakeabgleich {

        final File ordner;
        final String basis;
        final List<String> zugeordnet = new ArrayList<>(List.of("MEDIEN", "VIDEOS_CTX"));
        /** Datei → {was, Kennung, Bezeichnung, Bytes laut Tabelle, Fassung, „geändert“}. */
        final Map<String, Object[]> bekannt = new LinkedHashMap<>();
        final List<Object[]> gesehen = new ArrayList<>();
        final List<Object[]> zeilen = new ArrayList<>();
        final Map<Long, Object[]> laeufe = new TreeMap<>();
        final List<String> geladen = new ArrayList<>();
        long naechster = 100;
        long zeile = 5000;
        boolean andereGroesse;
        int ausBestand = 2;

        Fakeabgleich(FakeJdbc fake, File ordner, String basis) {
            this.ordner = ordner;
            this.basis = basis;
            bekannt.put("bekannt.txt", new Object[] {"TEXT", "MEDIEN/B01", null, null, null, false});
            bekannt.put("anders.txt", new Object[] {"TEXT", "MEDIEN/B02", null, null, null, true});
            bekannt.put("film_a.mp4", new Object[] {"MEDIEN", "MEDIEN/B01", "Original", 5000L, 9001L, false});
            bekannt.put("film_b.mp4", new Object[] {"MEDIEN", "MEDIEN/B02", "Original", 6000L, 9002L, false});
            bekannt.put("weg.mp4", new Object[] {"MEDIEN", "MEDIEN/B02", "Ohne Stimme", 4000L, 9003L, false});

            fake.antwort("mdb_abgleich.aus_bestand(", (s, b) -> {
                int n = ausBestand;
                ausBestand = 0;
                return FakeJdbc.zeilen(new Object[] {new BigDecimal(n)});
            });
            fake.antwort("from mdb_v_tabelle_quelle where tabelle", (s, b) -> {
                List<Object[]> l = new ArrayList<>();
                for (String q : new java.util.TreeSet<>(zugeordnet)) {
                    l.add(new Object[] {q, "Quelle " + q, "MEDIEN".equals(q) ? "SCHREIBEN" : "LESEN", "MEDIEN".equals(q)
                        ? ordner.getAbsolutePath() : new File(ordner, "gibt-es-nicht-" + q).getAbsolutePath(), null});
                }
                return l;
            });
            fake.antwort("select name, titel, art, pfad from mdb_v_quelle", (s, b) -> FakeJdbc.zeilen(
                    new Object[] {"MEDIEN", "Quelle MEDIEN", "SCHREIBEN", ordner.getAbsolutePath()},
                    new Object[] {"STANDBILDER", "Standbilder", "LESEN", "C:\\x\\standbilder"},
                    new Object[] {"VIDEOS_CTX", "Quelle VIDEOS_CTX", "LESEN", "C:\\x\\ctx"},
                    new Object[] {"VIDEOS_ORD", "Quelle VIDEOS_ORD", "LESEN", "C:\\x\\ord"}));
            fake.antwort("mdb_abgleich.zuordnen(", (s, b) -> {
                if (!zugeordnet.contains(text(b, 1))) {
                    zugeordnet.add(text(b, 1));
                }
                return List.of();
            });
            fake.antwort("mdb_abgleich.loesen(", (s, b) -> {
                if ("MEDIEN".equals(text(b, 1))) {
                    throw new SQLException("ORA-20908: Die Quelle MEDIEN bleibt der Mediatabelle ERKLAERVIDEO"
                            + " zugeordnet: 5 Textdateien und Verweise ihrer Medien liegen dort.", "72000", 20908);
                }
                zugeordnet.remove(text(b, 1));
                return List.of();
            });
            fake.antwort("select mdb_datei.vorhanden(?, ?), case when", (s, b) -> {
                File f = new File(ordner, text(b, 1));
                return FakeJdbc.zeilen(new Object[] {new BigDecimal(f.isFile() ? 1 : 0), f.isFile() ? new BigDecimal(
                        f.length() + (andereGroesse ? 1 : 0)) : null});
            });
            fake.antwort("mdb_abgleich.beginnen(", (s, b) -> {
                long id = ++naechster;
                boolean adressen = s.toUpperCase(Locale.ROOT).contains("'ADRESSEN'");
                // der Stellvertreter zählt nur, was gesetzt wird: Der Rückgabewert steht nicht in der Liste
                String quelle = adressen ? null : text(b, 1);
                String art = adressen ? "ADRESSEN" : text(b, 2);
                String gr = adressen ? text(b, 1) : text(b, 3);
                zeilen.removeIf(z -> java.util.Objects.equals(z[2], quelle) && ("ADRESSEN".equals(art)) == "ADRESSEN"
                        .equals(z[3]));
                gesehen.clear();
                laeufe.put(id, new Object[] {new BigDecimal(id), T, quelle, art, gr, null, new BigDecimal(12), null,
                    new BigDecimal(0), new BigDecimal(0), new BigDecimal(0), new BigDecimal(0), new BigDecimal(0),
                    new BigDecimal(0)});
                return FakeJdbc.zeilen(new Object[] {new BigDecimal(id)});
            });
            fake.antwort("mdb_abgleich.datei(", (s, b) -> {
                gesehen.add(new Object[] {text(b, 1), ((Number) b.get(2)).longValue(), text(b, 3)});
                return List.of();
            });
            fake.antwort("mdb_abgleich.auswerten(", (s, b) -> {
                werteAus(((Number) b.get(0)).longValue());
                return List.of();
            });
            fake.antwort("mdb_abgleich.adresse(", (s, b) -> {
                long id = ((Number) b.get(0)).longValue();
                long f = ((Number) b.get(1)).longValue();
                zeilen.add(new Object[] {new BigDecimal(++zeile), new BigDecimal(id), null, "ADRESSEN", null, basis
                    + (f == 9101 ? "gleich.png" : f == 9102 ? "anders.png" : "fehlt.png"), "ADRESSE", text(b, 2),
                    new BigDecimal(1), new BigDecimal(f), "VIDEOS_CTX/E01", "Standbild im Netz", new BigDecimal(1000),
                    b.get(3) == null ? null : new BigDecimal(((Number) b.get(3)).longValue()), text(b, 4)});
                return List.of();
            });
            fake.antwort("mdb_abgleich.beenden(", (s, b) -> {
                zaehle(((Number) b.get(0)).longValue(), null);
                return List.of();
            });
            fake.antwort("from mdb_v_abgleich where abgleich_id", (s, b) -> FakeJdbc.zeilen(laeufe.get(
                    ((Number) b.get(0)).longValue())));
            fake.antwort("from mdb_v_abgleich where tabelle", (s, b) -> {
                Map<String, Object[]> letzte = new TreeMap<>();
                for (Object[] l : laeufe.values()) {
                    if (l[5] != null) {
                        letzte.put("ADRESSEN".equals(l[3]) ? "~" : String.valueOf(l[2]), l);
                    }
                }
                return new ArrayList<>(letzte.values());
            });
            fake.antwort("from mdb_v_abgleich_zeile where tabelle", (s, b) -> {
                List<Object[]> l = new ArrayList<>(zeilen);
                l.sort(java.util.Comparator.comparing((Object[] z) -> List.of("FEHLT", "GEAENDERT", "NEU", "ZU_TEXT",
                        "HINWEIS", "EINGELAGERT", "UNVERAENDERT").indexOf(z[7])).thenComparing(z -> String.valueOf(
                        z[4] == null ? z[5] : z[4]).toUpperCase(Locale.ROOT)));
                return l;
            });
            fake.antwort("_fassung where speicherart = 'url'", (s, b) -> FakeJdbc.zeilen(
                    new Object[] {new BigDecimal(9101), basis + "gleich.png", new BigDecimal(1000), null},
                    new Object[] {new BigDecimal(9102), basis + "anders.png", new BigDecimal(1000), null},
                    new Object[] {new BigDecimal(9103), basis + "fehlt.png", new BigDecimal(1000), null}));
            fake.antwort("mdb_laden.lauf_beginnen(", (s, b) -> FakeJdbc.zeilen(new Object[] {new BigDecimal(77)}));
            fake.antwort("mdb_laden.lade(", (s, b) -> {
                String d = text(b, 2);
                geladen.add(d);
                if (!"kaputt.txt".equals(d)) {
                    bekannt.put(d, new Object[] {"TEXT", "MEDIEN/" + d.replace(".txt", "").toUpperCase(Locale.ROOT),
                        null, null, null, false});
                    if ("neu.txt".equals(d)) {
                        bekannt.put("neu_film.mp4", new Object[] {"MEDIEN", "MEDIEN/NEU", "Original", 7000L, 9010L,
                            false});
                    }
                }
                return List.of();
            });
            fake.antwort("mdb_laden.lauf_beenden(", (s, b) -> List.of());
            fake.antwort("from mdb_ladezeile where lauf_id", (s, b) -> geladen.contains("kaputt.txt") ? FakeJdbc.zeilen(
                    new Object[] {"MEDIEN/kaputt.txt: ORA-20921: Die Textdatei kaputt.txt hat keine Kopfzeilen (NAME:"
                        + " Wert)."}) : List.of());
            fake.antwort("mdb_abgleich.medium_aus_datei(", (s, b) -> {
                String d = text(b, 2);
                if ("doppelt.jpg".equals(d)) {
                    throw new SQLException("ORA-20926: Die Kennung MEDIEN/doppelt gibt es in ERKLAERVIDEO schon.", "72000",
                            20926);
                }
                bekannt.put(d, new Object[] {"MEDIEN", "MEDIEN/" + d.substring(0, d.lastIndexOf('.')), "Original",
                    new File(ordner, d).length(), ++zeile, false});
                return FakeJdbc.zeilen(new Object[] {new BigDecimal(300 + bekannt.size())});
            });
            fake.antwort("mdb_abgleich.fassung_auffrischen(", (s, b) -> {
                for (Map.Entry<String, Object[]> e : bekannt.entrySet()) {
                    if (e.getValue()[4] != null && ((Number) e.getValue()[4]).longValue() == ((Number) b.get(1))
                            .longValue()) {
                        e.getValue()[3] = new File(ordner, e.getKey()).length();
                    }
                }
                return List.of();
            });
        }

        private static String text(List<Object> b, int i) {
            return i < b.size() && b.get(i) != null ? String.valueOf(b.get(i)) : null;
        }

        private void zeile(long lauf, String datei, String was, String befund, Object[] k, Long ist, String hinweis) {
            zeilen.add(new Object[] {new BigDecimal(++zeile), new BigDecimal(lauf), "MEDIEN", laeufe.get(lauf)[3], datei,
                null, was, befund, k == null || k[1] == null ? null : new BigDecimal(1), k == null || k[4] == null ? null
                : new BigDecimal(((Number) k[4]).longValue()), k == null ? null : k[1], k == null ? null : k[2],
                k == null || k[3] == null ? null : new BigDecimal((Long) k[3]), ist == null ? null : new BigDecimal(ist),
                hinweis});
        }

        private void werteAus(long lauf) {
            boolean mitOrdner = "ORDNER".equals(laeufe.get(lauf)[3]);
            int verweise = 0;
            for (Map.Entry<String, Object[]> e : bekannt.entrySet()) {
                File f = new File(ordner, e.getKey());
                Object[] k = e.getValue();
                verweise++;
                if (!f.isFile()) {
                    zeile(lauf, e.getKey(), (String) k[0], "FEHLT", k, null, "Die Datei liegt nicht im Ordner der Quelle"
                            + " MEDIEN.");
                } else if ("TEXT".equals(k[0])) {
                    zeile(lauf, e.getKey(), "TEXT", (Boolean) k[5] ? "GEAENDERT" : "UNVERAENDERT", k, f.length(),
                            (Boolean) k[5] ? "Der Inhalt ist anders als beim Laden." : null);
                } else {
                    boolean anders = k[3] != null && (Long) k[3] != f.length();
                    zeile(lauf, e.getKey(), "MEDIEN", anders ? "GEAENDERT" : "UNVERAENDERT", k, f.length(), anders
                            ? "Die Datei hat " + f.length() + " Byte, die Fassung nennt " + k[3] + "." : null);
                }
            }
            if (mitOrdner) {
                boolean neuerText = false;
                for (Object[] g : gesehen) {
                    neuerText |= "neu.txt".equals(g[0]) && !bekannt.containsKey("neu.txt");
                }
                for (Object[] g : gesehen) {
                    String d = (String) g[0];
                    if (bekannt.containsKey(d)) {
                        continue;
                    }
                    if ("J".equals(g[2])) {
                        zeile(lauf, d, "ORDNER", "HINWEIS", null, null, "Unterordner - der Abgleich sieht nur die oberste"
                                + " Ebene: Ein Ordner ist eine Quelle.");
                    } else if ("neu.txt".equals(d)) {
                        zeile(lauf, d, "TEXT", "NEU", new Object[] {"TEXT", "MEDIEN/NEU", "Ein neuer Film", null, null,
                            false}, (Long) g[1], null);
                    } else if ("kaputt.txt".equals(d)) {
                        zeile(lauf, d, "TEXT", "NEU", new Object[] {"TEXT", "MEDIEN/KAPUTT", null, null, null, false},
                                (Long) g[1], null);
                    } else if ("neu_film.mp4".equals(d) && neuerText) {
                        zeile(lauf, d, "MEDIEN", "ZU_TEXT", new Object[] {"MEDIEN", "MEDIEN/NEU", null, null, null,
                            false}, (Long) g[1], "Zur neuen Textdatei neu.txt.");
                    } else if ("standbild.jpg".equals(d)) {
                        zeile(lauf, d, "MEDIEN", "EINGELAGERT", new Object[] {"MEDIEN", "MEDIEN/B01", "Standbild", 640L,
                            9004L, false}, (Long) g[1], "Liegt eingelagert in der Datenbank vor (Name und Bytes gleich).");
                    } else if (d.endsWith(".xyz")) {
                        zeile(lauf, d, "SONSTIGES", "HINWEIS", null, (Long) g[1], "Die Art der Datei ist an der Endung"
                                + " nicht zu erkennen.");
                    } else {
                        zeile(lauf, d, "MEDIEN", "NEU", null, (Long) g[1], null);
                    }
                }
            }
            zaehle(lauf, mitOrdner ? gesehen.size() - 1 : null);
            laeufe.get(lauf)[8] = new BigDecimal(verweise);
        }

        private void zaehle(long lauf, Integer dateien) {
            Object[] l = laeufe.get(lauf);
            int[] n = new int[5];
            int alle = 0;
            for (Object[] z : zeilen) {
                if (((BigDecimal) z[1]).longValue() == lauf) {
                    alle++;
                    int i = List.of("UNVERAENDERT", "NEU", "GEAENDERT", "FEHLT", "HINWEIS").indexOf(z[7]);
                    if (i >= 0) {
                        n[i]++;
                    }
                }
            }
            l[5] = Timestamp.valueOf("2026-12-25 08:15:00");
            l[7] = dateien == null ? null : new BigDecimal(dateien);
            l[8] = new BigDecimal(alle);
            for (int i = 0; i < 5; i++) {
                l[9 + i] = new BigDecimal(n[i]);
            }
        }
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

    private static FakeJdbc.Anweisung letzte(FakeJdbc fake, String teil) {
        FakeJdbc.Anweisung aus = null;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(Locale.ROOT).contains(teil.toLowerCase(Locale.ROOT))) {
                aus = a;
            }
        }
        return aus;
    }

    private static int imProtokoll(String teil) {
        int n = 0;
        for (Protokoll.Eintrag e : Protokoll.eintraege()) {
            if (String.valueOf(e).contains(teil)) {
                n++;
            }
        }
        return n;
    }

    // ================================================================ 2 Der Dienst

    private static void dienst(Pruefer p, File ordner, String basis) throws Exception {
        p.abschnitt("2 Der Dienst gegen den Stellvertreter");
        FakeJdbc fake = new FakeJdbc();
        Fakeabgleich f = new Fakeabgleich(fake, ordner, basis);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());

        List<Quelle> q = s.jetzt("Quellen", a -> AbgleichDienst.zugeordnet(a, T));
        p.pruefe("die Quellen der Mediatabelle: Vorher ordnet der Dienst zu, was die Medien benutzen, und schließt ab",
                q.size() == 2 && q.get(0).name().equals("MEDIEN") && q.get(0).schreibbar() && !q.get(1).schreibbar()
                && zaehle(fake, "mdb_abgleich.aus_bestand(") == 1 && zaehle(fake, "COMMIT") == 1, q.toString());
        p.gleich("alle Quellen des Katalogs", "[MEDIEN, STANDBILDER, VIDEOS_CTX, VIDEOS_ORD]", namen(s.jetzt("alle",
                AbgleichDienst::quellen)));

        fake.vergessen();
        Protokoll.leeren();
        List<String> meldungen = Collections.synchronizedList(new ArrayList<>());
        Lauf l = s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, q.get(0), false, meldungen::add));
        FakeJdbc.Anweisung beginn = letzte(fake, "mdb_abgleich.beginnen(");
        p.gleich("Abgleich mit Ordner: Art ORDNER, nicht gründlich", "[ERKLAERVIDEO, MEDIEN, ORDNER, N, Studio]",
                beginn == null ? null : beginn.binde().toString());
        p.gleich("jeder Eintrag des Ordners wird der Datenbank genannt – 12 Dateien und der Unterordner", "13",
                String.valueOf(zaehle(fake, "mdb_abgleich.datei(")));
        p.pruefe("vorher an drei Dateien geprüft: Studio und Datenbank sehen denselben Ordner", zaehle(fake,
                "mdb_datei.vorhanden(?, ?), CASE WHEN") == 3, String.valueOf(zaehle(fake, "mdb_datei.vorhanden(")));
        p.pruefe("die 13 Aufrufe stehen nicht einzeln im Protokoll, wohl aber ihre Zahl", imProtokoll(
                "mdb_abgleich.datei(") == 0 && imProtokoll("13 Einträge des Ordners genannt") == 1, imProtokoll(
                "mdb_abgleich.datei(") + " · " + imProtokoll("Einträge des Ordners"));
        p.pruefe("dann auswerten und abschließen, in dieser Reihenfolge", zaehle(fake, "mdb_abgleich.auswerten(") == 1
                && fake.ausgefuehrt().get(fake.ausgefuehrt().size() - 2).sql().equals("COMMIT"), null);
        p.gleich("der Lauf", "MEDIEN: 12 Dateien im Ordner, 5 geprüft – 5 neu, 2 geändert, 1 fehlt, 2 Hinweise · 12 ms",
                l.text());
        p.pruefe("unterwegs gemeldet: sichten, prüfen", meldungen.toString().equals("[MEDIEN: Ordner sichten …,"
                + " MEDIEN: prüfen …]"), meldungen.toString());

        List<Zeile> z = s.jetzt("Befunde", a -> AbgleichDienst.zeilen(a, T));
        StringBuilder b = new StringBuilder();
        for (Zeile x : z) {
            b.append(x.befund()).append(' ').append(x.name()).append(x.waehlbar() ? "*" : "").append(", ");
        }
        p.gleich("die Befunde: erst was fehlt, dann geändert, neu, der Rest; wählbar (*) ist, woraus etwas folgt",
                "FEHLT weg.mp4, GEAENDERT anders.txt*, GEAENDERT film_b.mp4*, NEU bild1.jpg*, NEU bild2.png*, NEU"
                + " doppelt.jpg*, NEU kaputt.txt*, NEU neu.txt*, ZU_TEXT neu_film.mp4, HINWEIS notiz.xyz, HINWEIS unter,"
                + " EINGELAGERT standbild.jpg, UNVERAENDERT bekannt.txt, UNVERAENDERT film_a.mp4, ", b.toString());

        // gründlich
        fake.vergessen();
        meldungen.clear();
        s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, q.get(0), true, meldungen::add));
        p.pruefe("gründlich: Das sagt der Dienst der Datenbank und dem Anwender", letzte(fake, "mdb_abgleich.beginnen(")
                .binde().get(3).equals("J") && meldungen.get(1).equals("MEDIEN: gründlich prüfen (SHA-256 jeder Datei)"
                + " …"), meldungen.toString());

        // ohne Ordner
        fake.vergessen();
        Protokoll.leeren();
        Lauf ohne = s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, q.get(1), false, null));
        p.pruefe("den Ordner gibt es vom Studio aus nicht: Art VERWEISE, keine Datei genannt, Warnung im Protokoll",
                "VERWEISE".equals(letzte(fake, "mdb_abgleich.beginnen(").binde().get(2)) && zaehle(fake,
                "mdb_abgleich.datei(") == 0 && imProtokoll("geprüft werden nur die Verweise") == 1 && ohne.text()
                .startsWith("VIDEOS_CTX: Ordner nicht gesichtet, "), ohne.text());
        f.andereGroesse = true;
        fake.vergessen();
        Protokoll.leeren();
        s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, q.get(0), false, null));
        p.pruefe("das Studio sieht andere Dateien als die Datenbank: ebenso – und nach der ersten Abweichung ist Schluss",
                "VERWEISE".equals(letzte(fake, "mdb_abgleich.beginnen(").binde().get(2)) && zaehle(fake,
                "mdb_abgleich.datei(") == 0 && zaehle(fake, "mdb_datei.vorhanden(?, ?), CASE WHEN") == 1 && imProtokoll(
                "andere Dateien als die Datenbank") == 1, null);
        f.andereGroesse = false;

        // Adressen
        fake.vergessen();
        Lauf ad = s.jetzt("Adressen", a -> AbgleichDienst.adressen(a, T, false, null));
        List<String> befunde = new ArrayList<>();
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().contains("mdb_abgleich.adresse(")) {
                befunde.add(a.binde().get(1) + " " + a.binde().get(2) + " " + a.binde().get(3));
            }
        }
        p.gleich("Adressen: je Adresse ein Befund an die Datenbank", "[9101 UNVERAENDERT 1000, 9102 GEAENDERT 1200,"
                + " 9103 FEHLT null]", befunde.toString());
        p.pruefe("Lauf ADRESSEN ohne Quelle, mit beenden und Abschluss", letzte(fake, "mdb_abgleich.beginnen(").sql()
                .contains("NULL, 'ADRESSEN'") && zaehle(fake, "mdb_abgleich.beenden(") == 1 && zaehle(fake, "COMMIT") == 1
                && ad.text().equals("Adressen: 3 geprüft – 1 geändert, 1 fehlt · 12 ms"), ad.text());

        // Folgen
        s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, q.get(0), false, null));
        List<Zeile> jetzt = s.jetzt("Befunde", a -> AbgleichDienst.zeilen(a, T));
        List<Zeile> texte = new ArrayList<>();
        List<Zeile> dateien = new ArrayList<>();
        List<Zeile> andere = new ArrayList<>();
        for (Zeile x : jetzt) {
            (x.neuerText() ? texte : x.neueDatei() ? dateien : x.geaenderteDatei() ? andere : new ArrayList<Zeile>())
                    .add(x);
        }
        fake.vergessen();
        Ergebnis et = s.jetzt("laden", a -> AbgleichDienst.ladeTexte(a, T, texte, null));
        p.pruefe("neue Textdateien: ein Ladelauf, je Datei ein Aufruf des Laders; ein Fehler hält die übrigen nicht auf",
                zaehle(fake, "mdb_laden.lauf_beginnen(") == 1 && zaehle(fake, "mdb_laden.lade(") == 2 && zaehle(fake,
                "mdb_laden.lauf_beenden(") == 1 && et.gut() == 1 && et.fehler().size() == 1 && et.fehler().get(0)
                .startsWith("MEDIEN/kaputt.txt: ORA-20921"), et.toString());
        fake.vergessen();
        Ergebnis ed = s.jetzt("anlegen", a -> AbgleichDienst.legeAn(a, T, dateien, null));
        p.pruefe("neue Mediendateien: je Datei ein Medium, jedes für sich abgeschlossen; der Fehler wird zurückgerollt",
                zaehle(fake, "mdb_abgleich.medium_aus_datei(") == 3 && zaehle(fake, "COMMIT") == 2 && zaehle(fake,
                "ROLLBACK") == 1 && ed.gut() == 2 && ed.fehler().toString().contains("MEDIEN/doppelt.jpg: "),
                ed.toString());
        fake.vergessen();
        Ergebnis ea = s.jetzt("auffrischen", a -> AbgleichDienst.frischeAuf(a, T, andere, null));
        p.pruefe("geänderter Verweis: auffrischen mit der Nummer der Fassung", zaehle(fake,
                "mdb_abgleich.fassung_auffrischen(") == 1 && letzte(fake, "fassung_auffrischen(").binde().toString()
                .equals("[ERKLAERVIDEO, 9002]") && ea.gut() == 1, ea.toString());

        fake.vergessen();
        s.jetzt("zuordnen", a -> {
            AbgleichDienst.zuordnen(a, T, "VIDEOS_ORD");
            return null;
        });
        String nein = null;
        try {
            s.jetzt("lösen", a -> {
                AbgleichDienst.loesen(a, T, "MEDIEN");
                return null;
            });
        } catch (Exception x) {
            nein = Protokoll.kurz(x);
        }
        p.pruefe("zuordnen schließt ab; lösen einer benutzten Quelle verweigert die Datenbank, und es wird zurückgerollt",
                f.zugeordnet.contains("VIDEOS_ORD") && nein != null && nein.contains("ORA-20908") && zaehle(fake,
                "COMMIT") == 1 && zaehle(fake, "ROLLBACK") == 1, nein);
        boolean falsch = false;
        try {
            s.jetzt("falscher Name", a -> AbgleichDienst.zeilen(a, "x; DROP TABLE y"));
        } catch (Exception x) {
            falsch = true;
        }
        p.pruefe("ein Name, der keiner Mediatabelle gehören kann, kommt nicht in eine Anweisung", falsch, null);
        v.schliessen();
    }

    private static String namen(List<Quelle> l) {
        List<String> n = new ArrayList<>();
        for (Quelle q : l) {
            n.add(q.name());
        }
        return n.toString();
    }

    // ================================================================ 3 Das Modul

    private static void modul(Pruefer p, File ordner, String basis) throws Exception {
        p.abschnitt("3 Das Modul „Abgleich“");
        Melder melder = C1SmokeTest.melder(p);
        FakeJdbc fake = new FakeJdbc();
        Fakeabgleich f = new Fakeabgleich(fake, ordner, basis);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        JFrame[] fenster = new JFrame[1];
        Modul m = F1Zugang.neu(s, fenster, 1600, 900);
        try {
            p.gleich("gezeigt: die erste Mediatabelle, ihre Quellen, noch kein Abgleich", "ERKLAERVIDEO · [alle 2 der"
                    + " Tabelle, MEDIEN · schreibbar, VIDEOS_CTX] · Alle 0 · Fehlt 0 · Geändert 0 · Neu 0 · Hinweise 0"
                    + " · Unverändert 0", F1Zugang.tabelle(m) + " · " + F1Zugang.quellen(m) + " · " + F1Zugang.pillen(m));
            p.pruefe("die Unterzeile sagt es; zuordnen lassen sich die übrigen Quellen des Katalogs", F1Zugang
                    .unterzeile(m).endsWith("ERKLAERVIDEO · 2 Quellen · noch nicht abgeglichen") && F1Zugang.zuordenbar(m)
                    .toString().equals("[#KEINE, STANDBILDER, VIDEOS_ORD]"), F1Zugang.unterzeile(m) + " · "
                    + F1Zugang.zuordenbar(m));
            p.gleich("frei sind: Abgleichen und Adressen prüfen", "Abgleichen · Adressen prüfen", F1Zugang.schalter(m));

            F1Zugang.quelle(m, "MEDIEN");
            F1Zugang.druecke(m, "abgleichen");
            p.gleich("„Abgleichen“ für die Quelle MEDIEN: die Zahlen in den Pillen", "Alle 14 · Fehlt 1 · Geändert 2 ·"
                    + " Neu 6 · Hinweise 2 · Unverändert 3", F1Zugang.pillen(m));
            p.gleich("die Meldung nennt den Lauf", "MEDIEN: 12 Dateien im Ordner, 5 geprüft – 5 neu, 2 geändert,"
                    + " 1 fehlt, 2 Hinweise · 12 ms", F1Zugang.meldung(m));
            p.pruefe("die Unterzeile nennt, wann zuletzt abgeglichen wurde", F1Zugang.unterzeile(m).endsWith(
                    "zuletzt abgeglichen 25.12.2026 08:15"), F1Zugang.unterzeile(m));
            p.gleich("erste Zeilen: was fehlt und was geändert ist – mit Medium und Größe", "[| Fehlt | weg.mp4 |"
                    + " Mediendatei | MEDIEN/B02 · Ohne Stimme | 3,9 KB, ● | Geändert | anders.txt | Textdatei |"
                    + " MEDIEN/B02 | 320 Byte, ● | Geändert | film_b.mp4 | Mediendatei | MEDIEN/B02 · Original |"
                    + " 6,0 KB statt 5,9 KB]", F1Zugang.zeilen(m).subList(0, 3).toString());
            p.gleich("eine neue Textdatei nennt die Kennung, die sie bekäme, und ihren Titel", "● | Neu | neu.txt |"
                    + " Textdatei | MEDIEN/NEU · Ein neuer Film | 280 Byte", F1Zugang.zeile(m, "neu.txt"));
            p.gleich("ihre Mediendatei gehört zu ihr und lässt sich nicht einzeln wählen", "| Zur Textdatei |"
                    + " neu_film.mp4 | Mediendatei | MEDIEN/NEU | 6,8 KB", F1Zugang.zeile(m, "neu_film.mp4"));
            p.gleich("von sich aus gewählt: alles Neue und Geänderte, woraus etwas folgt", "7 · Abgleichen · Neue laden"
                    + " (5) · Geänderte auffrischen (2) · Adressen prüfen · Zuordnung lösen", F1Zugang.gewaehlt(m)
                    + " · " + F1Zugang.schalter(m));

            F1Zugang.kippe(m, "kaputt.txt");
            F1Zugang.kippe(m, "doppelt.jpg");
            F1Zugang.kippe(m, "weg.mp4");
            p.gleich("zwei abgewählt (○); was fehlt, lässt sich nicht wählen", "○ | Neu | kaputt.txt · 5 · Neue laden"
                    + " (3)", F1Zugang.zeile(m, "kaputt.txt").substring(0, 20) + " · " + F1Zugang.gewaehlt(m) + " · "
                    + F1Zugang.schalter(m).split(" · ")[1]);

            F1Zugang.filter(m, "NEU");
            p.gleich("Pille „Neu“: nur die neuen Dateien und was zu ihnen gehört", "6", String.valueOf(
                    F1Zugang.gezeigt(m)));
            D2Ansicht.bild(fenster[0].getRootPane(), "f1_abgleich.png", melder);
            F1Zugang.filter(m, "#ALLE");

            List<String> rufe = Collections.synchronizedList(new ArrayList<>());
            F1Zugang.beiZeigen(m, rufe);
            F1Zugang.waehleZeile(m, "weg.mp4");
            F1Zugang.druecke(m, "bibliothek");
            p.gleich("was fehlt: „In der Bibliothek zeigen“ führt zum Medium", "[ERKLAERVIDEO/1]", rufe.toString());

            p.gleich("niedriges Fenster (1426 × 640): Kein Schalter ist abgeschnitten, keiner liegt über Tabelle oder"
                    + " Pillen", "[]", F1Zugang.auslegung(m, fenster[0], 1426, 640).toString());
            D2Ansicht.bild(fenster[0].getRootPane(), "f1_abgleich_klein.png", melder);
            p.gleich("Fenster von 1250 Punkten: Befund, Was, Größe und Quelle sind ganz zu lesen (seit 0.14.7)", "[]",
                    F1Zugang.gekuerzt(m, fenster[0], 1250, 640).toString());
            p.gleich("über einem gekürzten Hinweis zeigt die Sprechblase den ganzen Text",
                    "Die Datei liegt nicht im Ordner der Quelle MEDIEN.", F1Zugang.sprechblase(m, "weg.mp4", 7, 60));
            p.gleich("schmales Fenster (1010 × 560): ebenso", "[]", F1Zugang.auslegung(m, fenster[0], 1010, 560)
                    .toString());
            p.gleich("großes Fenster (1600 × 900): ebenso", "[]", F1Zugang.auslegung(m, fenster[0], 1600, 900)
                    .toString());

            fake.vergessen();
            F1Zugang.druecke(m, "laden");
            p.pruefe("„Neue laden“: die gewählte Textdatei über den Lader, die zwei gewählten Mediendateien als Medien –"
                    + " und gleich danach noch einmal abgeglichen", f.geladen.toString().equals("[neu.txt]") && zaehle(
                    fake, "mdb_abgleich.medium_aus_datei(") == 2 && zaehle(fake, "mdb_abgleich.auswerten(") == 1,
                    f.geladen + " · " + zaehle(fake, "medium_aus_datei(") + " · " + zaehle(fake, "auswerten("));
            p.gleich("die Meldung sagt, was geschah", "1 Textdatei geladen, 2 Medien angelegt.", F1Zugang.meldung(m));
            p.gleich("danach: Die drei sind bekannt, ihre Mediendatei auch; die zwei abgewählten bleiben neu und"
                    + " abgewählt", "Alle 14 · Fehlt 1 · Geändert 2 · Neu 2 · Hinweise 2 · Unverändert 7 · ○ | Neu |"
                    + " doppelt.jpg · 2", F1Zugang.pillen(m) + " · " + F1Zugang.zeile(m, "doppelt.jpg").substring(0, 21)
                    + " · " + F1Zugang.gewaehlt(m));

            fake.vergessen();
            F1Zugang.druecke(m, "auffrischen");
            p.pruefe("„Geänderte auffrischen“: die Textdatei neu über den Lader, der Verweis über fassung_auffrischen",
                    f.geladen.toString().equals("[neu.txt, anders.txt]") && zaehle(fake,
                    "mdb_abgleich.fassung_auffrischen(") == 1 && F1Zugang.meldung(m).equals("1 Textdatei neu geladen,"
                    + " 1 Verweis aufgefrischt."), f.geladen + " · " + F1Zugang.meldung(m));

            F1Zugang.kippe(m, "doppelt.jpg");
            F1Zugang.druecke(m, "laden");
            p.pruefe("ein Fehler beim Anlegen steht in der Meldung und im Protokoll; die Zeile bleibt neu", F1Zugang
                    .meldung(m).startsWith("0 Medien angelegt · 1 Fehler: MEDIEN/doppelt.jpg: ") && F1Zugang.meldung(m)
                    .contains("ORA-20926") && F1Zugang.zeile(m, "doppelt.jpg") != null, F1Zugang.meldung(m));

            F1Zugang.druecke(m, "adressen");
            p.gleich("„Adressen prüfen“: drei Zeilen kommen dazu", "Alle 17 · Fehlt 2 · Geändert 1 · Neu 2 · Hinweise 2"
                    + " · Unverändert 10 · Adressen: 3 geprüft – 1 geändert, 1 fehlt · 12 ms", F1Zugang.pillen(m)
                    + " · " + F1Zugang.meldung(m));
            F1Zugang.quelle(m, "VIDEOS_CTX");
            p.gleich("Quelle VIDEOS_CTX gewählt: gezeigt sind nur ihre Befunde und die Adressen", "3", String.valueOf(
                    F1Zugang.gezeigt(m)));

            F1Zugang.zuordnen(m, "VIDEOS_ORD");
            p.pruefe("„Quelle zuordnen“: Die Quelle gehört jetzt dazu und steht nicht mehr zur Wahl", F1Zugang
                    .quellen(m).contains("VIDEOS_ORD") && F1Zugang.zuordenbar(m).toString().equals("[#KEINE,"
                    + " STANDBILDER]") && F1Zugang.meldung(m).startsWith("Die Quelle VIDEOS_ORD gehört jetzt zu"
                    + " ERKLAERVIDEO"), F1Zugang.quellen(m) + " · " + F1Zugang.meldung(m));
            F1Zugang.quelle(m, "MEDIEN");
            F1Zugang.druecke(m, "loesen");
            p.pruefe("„Zuordnung lösen“ an einer benutzten Quelle: Die Datenbank weigert sich, die Meldung sagt warum",
                    F1Zugang.quellen(m).toString().contains("MEDIEN · schreibbar") && F1Zugang.meldung(m).contains(
                    "ORA-20908"), F1Zugang.meldung(m));
            F1Zugang.quelle(m, "VIDEOS_ORD");
            F1Zugang.druecke(m, "loesen");
            p.pruefe("an einer unbenutzten: gelöst", !F1Zugang.quellen(m).contains("VIDEOS_ORD") && F1Zugang.meldung(m)
                    .equals("Die Quelle VIDEOS_ORD gehört nicht mehr zu ERKLAERVIDEO."), F1Zugang.meldung(m));

            fake.antwort("mdb_tabellen.anzahl(name)", (s2, b) -> FakeJdbc.zeilen(
                    new Object[] {T, "Erklärvideos", null, "ANGELEGT", new BigDecimal(40)},
                    new Object[] {"FOTO", "Fotos", null, "ANGELEGT", new BigDecimal(0)}));
            F1Zugang.gelesen(m);
            F1Zugang.druecke(m, "adressen");
            String davor = F1Zugang.meldung(m);
            F1Zugang.waehleTabelle(m, "FOTO");
            p.gleich("eine andere Mediatabelle: Die Meldung der vorigen verschwindet (seit 0.14.7)", "Adressen: | ",
                    davor.substring(0, 9) + " | " + F1Zugang.meldung(m).strip());
        } finally {
            F1Zugang.schliessen(m, fenster[0]);
            v.schliessen();
        }
    }

    // ================================================================ 4 Versionen und Skripte

    private static void skripte(Pruefer p) throws Exception {
        p.abschnitt("4 Versionen und Skripte");
        p.pruefe("Studio ab 0.12.0, Schema ab 0.6.0", Version.mindestens("0.12.0") && Version.SCHEMA_ERWARTET
                .compareTo("0.6.0") >= 0, Version.STUDIO + " · " + Version.SCHEMA_ERWARTET + " · "
                + Version.SCHEMA_STAND);
        File db = new File("db");
        if (!db.isDirectory()) {
            p.info("Der Ordner db/ liegt nicht im Arbeitsverzeichnis – die Skripte werden nicht geprüft.");
            return;
        }
        String info = lies(new File(db, "20_katalog/20_mdb_info.sql"));
        p.pruefe("mdb_info nennt dieselbe Version und denselben Stand wie das Studio", info.contains("c_version   "
                + "CONSTANT VARCHAR2(20) := '" + Version.SCHEMA_ERWARTET + "'") && info.contains("c_stand     CONSTANT"
                + " VARCHAR2(20) := '" + Version.SCHEMA_STAND + "'"), null);
        String neuester = null;
        for (File f : db.listFiles()) {
            if (f.getName().matches("nachtrag_\\d+\\.\\d+\\.\\d+\\.sql") && Pattern.compile("(?m)^@db/").matcher(lies(f))
                    .find()) {
                neuester = neuester == null || f.getName().compareTo(neuester) > 0 ? f.getName() : neuester;
            }
        }
        p.pruefe("es gibt genau einen Nachtrag, der etwas tut – den neuesten; die älteren verweisen auf ihn", neuester
                != null && neuester.equals(Pruefstand.NACHTRAG) && !Pattern.compile("(?m)^@db/").matcher(lies(new File(db,
                "nachtrag_0.5.1.sql"))).find() && lies(new File(db, "nachtrag_0.5.1.sql")).contains(
                "@db/" + Pruefstand.NACHTRAG), neuester);
        for (String skript : List.of("install.sql", neuester)) {
            List<String> fehlt = new ArrayList<>();
            int n = 0;
            Matcher m = Pattern.compile("(?m)^@(db/\\S+\\.sql)\\s*$").matcher(lies(new File(db, skript)));
            while (m.find()) {
                n++;
                if (!new File(m.group(1)).isFile()) {
                    fehlt.add(m.group(1));
                }
            }
            p.pruefe("db/" + skript + ": jede der " + n + " aufgerufenen Dateien ist da", n > 0 && fehlt.isEmpty(),
                    fehlt.toString());
        }
        String install = lies(new File(db, "install.sql"));
        String nachtrag = lies(new File(db, Pruefstand.NACHTRAG));
        for (String[] x : new String[][] {{"install.sql", install}, {Pruefstand.NACHTRAG, nachtrag}}) {
            p.pruefe("db/" + x[0] + ": der Abgleich kommt nach Lader und MDB_MEDIEN – Sequenzen, Tabellen, Trigger, Paket,"
                    + " Sichten", vor(x[1], "44_mdb_laden.sql", "70_sequenzen.sql") && vor(x[1], "60_mdb_medien.sql",
                    "70_sequenzen.sql") && vor(x[1], "70_sequenzen.sql", "71_tabellen.sql") && vor(x[1],
                    "71_tabellen.sql", "72_trigger.sql") && vor(x[1], "72_trigger.sql", "73_mdb_abgleich.sql") && vor(
                    x[1], "73_mdb_abgleich.sql", "74_sichten.sql") && vor(x[1], "24_mdb_fehler.sql",
                    "73_mdb_abgleich.sql"), null);
        }
        p.pruefe("der Nachtrag ordnet jeder Mediatabelle ihre Quellen zu, schließt ab und prüft am Ende die zwölf"
                + " Objekte des Abgleichs", vor(nachtrag, "n := mdb_abgleich.aus_bestand(t.name);", "l_abgleich <> 12")
                && nachtrag.contains("mdb_info.version <> '" + Version.SCHEMA_ERWARTET + "'") && nachtrag.contains(
                "'0.5.1', '0.6.0'"), null);
        List<String> nichtAscii = new ArrayList<>();
        for (String d : List.of("70_abgleich/70_sequenzen.sql", "70_abgleich/71_tabellen.sql",
                "70_abgleich/72_trigger.sql", "70_abgleich/73_mdb_abgleich.sql", "70_abgleich/74_sichten.sql",
                Pruefstand.NACHTRAG, "nachtrag_0.5.1.sql", "install.sql")) {
            String t = lies(new File(db, d));
            if (!t.chars().allMatch(c -> c < 128) || t.contains("\r")) {
                nichtAscii.add(d);
            }
        }
        p.pruefe("die neuen Skripte sind ASCII mit Unix-Zeilenenden", nichtAscii.isEmpty(), nichtAscii.toString());
        String paket = lies(new File(db, "70_abgleich/73_mdb_abgleich.sql"));
        String tabellen = lies(new File(db, "70_abgleich/71_tabellen.sql"));
        p.pruefe("das Paket schließt nicht ab und löscht keine Datei; die Tabellen hängen an der Mediatabelle",
                !paket.contains("COMMIT;") && !paket.toUpperCase(Locale.ROOT).contains("FREMOVE") && zaehle(tabellen,
                "REFERENCES mdb_mediatabelle (name) ON DELETE CASCADE") == 2, null);
        // Nachgezogen mit dem Stand F1-2: Die Tabelle der Läufe hieß wie das Paket (ORA-00955 an der Datenbank).
        // Tabellen, Sichten, Sequenzen und Pakete teilen sich einen Namensraum – kein Name darf zweimal vorkommen.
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
        p.pruefe("kein Name ist in den Skripten zweimal vergeben – " + namen.size() + " Tabellen, Sichten, Sequenzen und"
                + " Pakete in einem Namensraum", doppelt.isEmpty() && "PACKAGE".equals(namen.get("MDB_ABGLEICH"))
                && "TABLE".equals(namen.get("MDB_ABGLEICHLAUF")), doppelt.toString());
        String sequenzen = lies(new File(db, "70_abgleich/70_sequenzen.sql"));
        p.pruefe("wo der Stand F1-1 gelaufen ist, räumt der Nachtrag ihn ab – nur dann, und bevor er anlegt", vor(
                sequenzen, "AND object_name = 'MDB_ABGLEICH';", "DROP TABLE mdb_abgleich_zeile PURGE") && vor(sequenzen,
                "DROP TABLE mdb_abgleich CASCADE CONSTRAINTS PURGE", "CREATE SEQUENCE mdb_abgleichlauf_seq")
                && zaehle(sequenzen, "DROP ") == 3, null);

        List<String> befunde = new ArrayList<>();
        for (String b : List.of(AbgleichDienst.NEU, AbgleichDienst.GEAENDERT, AbgleichDienst.FEHLT,
                AbgleichDienst.UNVERAENDERT, AbgleichDienst.EINGELAGERT, AbgleichDienst.ZU_TEXT, AbgleichDienst.HINWEIS)) {
            if (!tabellen.contains("''" + b + "''") || !paket.contains("'" + b + "'")) {
                befunde.add(b);
            }
        }
        p.pruefe("jeden Befund, den das Studio kennt, kennen auch die Tabelle und das Paket", befunde.isEmpty(),
                befunde.toString());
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
