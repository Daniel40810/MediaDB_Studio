package com.dan.mediadbstudio;

import com.dan.mediadbstudio.abgleich.AbgleichDienst;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Zeile;
import com.dan.mediadbstudio.abgleich.F1Zugang;
import com.dan.mediadbstudio.abgleich.F2Zugang;
import com.dan.mediadbstudio.abgleich.UmlagerDienst;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Eintrag;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Kandidat;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.sun.net.httpserver.HttpServer;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JFrame;

/**
 * Stufe F2 gegen die Datenbank: das Umlagern zwischen den Speicherarten an einer eigenen Mediatabelle.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.6.1: Version, Stand (F2-2), die sechs Objekte des Umlagerns.</li>
 *   <li>Eine eigene Mediatabelle F2CHECK mit Dateien {@code f2check_…} im Ordner der Quelle MEDIEN: ein Medium aus
 *       einer Textdatei, zwei aus Dateien, dazu eingelagerte Fassungen und Adressen.</li>
 *   <li>Einlagern: Verweis → eingelagert; was bleibt, was sich ändert; die Fälle, in denen das Paket sich weigert;
 *       ein Verweis aus der Textdatei – und dass der Lader ihn danach lässt.</li>
 *   <li>Auslagern: eingelagert → Verweis; eine Datei, die schon da ist – mit gleichem und mit anderem Inhalt; eine
 *       Quelle nur zum Lesen; hin und zurück.</li>
 *   <li>Adressen: hereinholen in die Datenbank und als Datei; eine Adresse, die nicht antwortet.</li>
 *   <li>Ein Lauf über mehrere Fassungen und das Protokoll.</li>
 *   <li>Das Blatt „Umlagern“ am Bildschirm.</li>
 *   <li>Entfernen: Mit der Mediatabelle geht ihr Protokoll; die Dateien löscht der Check selbst.</li>
 * </ol>
 *
 * <p>ERKLAERVIDEO wird nur gezählt, nicht umgelagert. Bild: {@code docs/pruefung/f2_check_umlagern.png}. Protokoll:
 * {@code docs/pruefung/f2_check.txt}.</p>
 */
public final class F2Check {

    private static final String PROTOKOLL = "f2_check.txt";
    private static final String T = "F2CHECK";
    private static final String Q = "MEDIEN";
    private static final String E = "ERKLAERVIDEO";
    private static final String B = "MEDIEN/f2check_b";

    private final Pruefer p = new Pruefer("MediaDB_Studio · F2 Check – Umlagern zwischen den Speicherarten gegen"
            + " PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private File ordner;
    private File arbeit;
    private HttpServer server;
    private String basis;
    private byte[] netz;
    private String bAmAnfang;
    private String aAmAnfang;

    public static void main(String[] args) {
        System.exit(new F2Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "F2 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        s = v.s;
        try {
            p.abschnitt("1 Schema-Nachtrag " + Version.SCHEMA_ERWARTET);
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/" + Pruefstand.NACHTRAG
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("die sechs Objekte des Umlagerns sind da und gültig", "MDB_UMLAGERLAUF_SEQ SEQUENCE, MDB_UMLAGERN"
                    + " PACKAGE, MDB_UMLAGERN PACKAGE BODY, MDB_UMLAGERUNG TABLE, MDB_UMLAGERUNG_BI TRIGGER,"
                    + " MDB_UMLAGERUNG_SEQ SEQUENCE", eins("SELECT LISTAGG(object_name || ' ' || object_type, ', ')"
                    + " WITHIN GROUP (ORDER BY NLSSORT(object_name, 'NLS_SORT=BINARY'), object_type) FROM user_objects"
                    + " WHERE status = 'VALID' AND object_type IN ('TABLE', 'VIEW', 'SEQUENCE', 'TRIGGER', 'PACKAGE',"
                    + " 'PACKAGE BODY') AND object_name LIKE 'MDB\\_UMLAGER%' ESCAPE '\\'"));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = '" + Q + "'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-f2check-").toFile();
            starteServer();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + E + "'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            String fremdVorher = eins("SELECT COUNT(*) FROM mdb_umlagerung WHERE tabelle <> '" + T + "'");
            if (probedaten) {
                p.info("ERKLAERVIDEO vor dem Lauf: " + eins("SELECT LISTAGG(speicherart || ' ' || n, ', ') WITHIN GROUP"
                        + " (ORDER BY speicherart) FROM (SELECT speicherart, COUNT(*) AS n FROM erklaervideo_fassung"
                        + " GROUP BY speicherart)") + " – der Check lagert dort nichts um");
            }

            schritt("2 Eine eigene Mediatabelle, ihre Dateien in MEDIEN und ihre Fassungen", this::eigene);
            schritt("3 Einlagern: Verweis → eingelagert", this::einlagern);
            schritt("4 Auslagern: eingelagert → Verweis", this::auslagern);
            schritt("5 Adressen hereinholen", this::adressen);
            schritt("6 Ein Lauf über mehrere Fassungen und das Protokoll", this::lauf);
            if (GraphicsEnvironment.isHeadless()) {
                p.abschnitt("7 Das Blatt „Umlagern“ am Bildschirm");
                p.info("kein Bildschirm – das Blatt wird nicht geprüft");
            } else {
                schritt("7 Das Blatt „Umlagern“ am Bildschirm", this::blatt);
            }

            p.abschnitt("8 Entfernen, nichts geblieben");
            aufraeumen(false);
            p.gleich("mit der Mediatabelle ist ihr Protokoll des Umlagerns gegangen", "0", eins("SELECT COUNT(*) FROM"
                    + " mdb_umlagerung WHERE tabelle = '" + T + "'"));
            p.gleich("von F2CHECK ist nichts übrig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE"
                    + " 'F2CHECK%' OR object_name LIKE 'DR$F2CHECK%'"));
            File[] reste = ordner.listFiles((d, n) -> n.startsWith("f2check_"));
            p.pruefe("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht – auch die, die die"
                    + " Datenbank geschrieben hat", reste != null && reste.length == 0, reste == null
                    ? "Ordner nicht lesbar" : reste.length + " übrig: " + Arrays.toString(reste));
            p.gleich("Mediatabellen, Spalten, Objekte und Text-Indizes vorher = nachher", vorher, schnappschuss());
            p.gleich("am Protokoll anderer Mediatabellen hat der Lauf nichts geändert", fremdVorher, eins(
                    "SELECT COUNT(*) FROM mdb_umlagerung WHERE tabelle <> '" + T + "'"));
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung/Speicherarten)",
                        erklaervideoVorher, erklaervideo());
            }
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            if (server != null) {
                server.stop(0);
            }
            v.close();
        }
        return p.ende(PROTOKOLL);
    }

    /** Ein Server im selben Rechner: liefert zu jedem Pfad dasselbe Bild, zu {@code /fehlt…} nichts. */
    private void starteServer() throws Exception {
        netz = D1Zugang.png(320, 180, "F2 Check · im Netz");
        byte[] png = netz;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            boolean da = !x.getRequestURI().getPath().contains("fehlt");
            boolean kopf = "HEAD".equals(x.getRequestMethod());
            if (da && kopf) {
                x.getResponseHeaders().add("Content-Length", String.valueOf(png.length));
            }
            x.sendResponseHeaders(da ? 200 : 404, kopf || !da ? -1 : png.length);
            if (da && !kopf) {
                try (OutputStream aus = x.getResponseBody()) {
                    aus.write(png);
                }
            }
            x.close();
        });
        server.start();
        basis = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    // ================================================================ 2 Eigene Mediatabelle

    private void schreibe(String datei, byte[] inhalt) throws Exception {
        Files.write(new File(ordner, datei).toPath(), inhalt);
    }

    private byte[] lies(String datei) throws Exception {
        return Files.readAllBytes(new File(ordner, datei).toPath());
    }

    private File lokal(String datei, byte[] inhalt) throws Exception {
        File f = new File(arbeit, datei);
        Files.write(f.toPath(), inhalt);
        return f;
    }

    /** Die Nummer einer Fassung nach Kennung des Mediums und Bezeichnung. */
    private long fassung(String kennung, String bezeichnung) throws SQLException {
        String id = eins("SELECT f.fassung_id FROM f2check_fassung f JOIN f2check m ON m.medium_id = f.medium_id WHERE"
                + " m.kennung = ? AND f.bezeichnung = ?", kennung, bezeichnung);
        if (id == null) {
            throw new SQLException("Der Check findet die Fassung „" + bezeichnung + "“ von " + kennung + " nicht.");
        }
        return Long.parseLong(id);
    }

    /** Speicherart | Quelle | Datei | Adresse? | Dateiname | Bytes | SHA-256 | Länge des eingelagerten Inhalts. */
    private String zustand(long fassungId) throws SQLException {
        return eins("SELECT f.speicherart || ' | ' || NVL(q.name, '-') || ' | ' || NVL(f.datei, '-') || ' | ' ||"
                + " NVL2(f.url, 'Adresse', '-') || ' | ' || NVL(f.dateiname, '-') || ' | ' || NVL(TO_CHAR(f.bytes), '-')"
                + " || ' | ' || NVL(f.sha256, '-') || ' | ' || NVL(TO_CHAR(DBMS_LOB.GETLENGTH(f.inhalt)), '-') FROM"
                + " f2check_fassung f LEFT JOIN mdb_quelle q ON q.quelle_id = f.quelle_id WHERE f.fassung_id = ?",
                fassungId);
    }

    /** Die jüngste Zeile des Protokolls zu einer Fassung: von → nach, Ergebnis, Herkunft → Ziel, Lauf. */
    private String juengste(long fassungId) throws SQLException {
        return eins("SELECT * FROM (SELECT NVL(von, '?') || ' → ' || nach || ' ' || ergebnis || ' | ' ||"
                + " NVL(herkunft, '-') || ' → ' || NVL(ziel, '-') || ' | Lauf ' || NVL(TO_CHAR(lauf_id), '-') FROM"
                + " mdb_umlagerung WHERE tabelle = '" + T + "' AND fassung_id = ? ORDER BY umlagerung_id DESC) WHERE"
                + " ROWNUM = 1", fassungId);
    }

    private String juengsteMeldung(long fassungId) throws SQLException {
        return eins("SELECT * FROM (SELECT ergebnis || ': ' || meldung FROM mdb_umlagerung WHERE tabelle = '" + T
                + "' AND fassung_id = ? ORDER BY umlagerung_id DESC) WHERE ROWNUM = 1", fassungId);
    }

    private Kandidat kandidat(long fassungId) throws Exception {
        Kandidat k = s.jetzt("Fassung", a -> UmlagerDienst.kandidat(a, T, fassungId));
        if (k == null) {
            throw new SQLException("Der Dienst findet die Fassung " + fassungId + " nicht.");
        }
        return k;
    }

    private void lagere(long fassungId, boolean ein, String quelle) throws Exception {
        Kandidat k = kandidat(fassungId);
        s.jetzt("umlagern", a -> {
            UmlagerDienst.lagere(a, T, k, ein, quelle, null);
            return null;
        });
    }

    private static byte[] textA(String titel) {
        return ("KENNUNG: F2A\nTITEL: " + titel + "\nDATEI: f2check_a.png\nSCHLAGWORTE: Prüfung, Umlagern\n\n"
                + "== KURZBESCHREIBUNG ==\nWird vom F2Check geschrieben und wieder gelöscht.\n").getBytes(
                StandardCharsets.UTF_8);
    }

    /** Lädt die Textdatei von F2A über den Lader, wie der Abgleich es tut. */
    private Ergebnis ladeA() throws Exception {
        return s.jetzt("laden", a -> AbgleichDienst.ladeTexte(a, T, List.of(new Zeile(0, 0, Q, "ORDNER",
                "f2check_a.txt", null, "TEXT", "NEU", null, null, null, null, null, null, null)), null));
    }

    private void eigene() throws Exception {
        s.jetzt("entwerfen", a -> {
            TabellenDienst.entwerfen(a, T, "F2 Check", "Wird vom F2Check angelegt und wieder entfernt.");
            return null;
        });
        s.jetzt("anlegen", a -> {
            TabellenDienst.anlegen(a, T);
            return null;
        });
        // ein Medium aus einer Textdatei – sein Verweis gehört der Textdatei
        schreibe("f2check_a.png", D1Zugang.png(320, 180, "F2 Check A"));
        schreibe("f2check_a.txt", textA("F2 Check A"));
        Ergebnis e = ladeA();
        // zwei Medien aus Dateien, ohne Textdatei
        schreibe("f2check_b.png", D1Zugang.png(400, 240, "F2 Check B"));
        schreibe("f2check_c.png", D1Zugang.png(320, 180, "F2 Check C"));
        for (String d : List.of("f2check_b.png", "f2check_c.png")) {
            block("BEGIN ? := mdb_abgleich.medium_aus_datei('" + T + "', '" + Q + "', '" + d + "'); END;");
        }
        v.ref.commit();
        p.gleich("drei Medien, jedes mit einem Verweis als Hauptfassung – eines aus einer Textdatei, zwei aus Dateien",
                "1 · MEDIEN/F2A BFILE f2check_a.png J | MEDIEN/f2check_b BFILE f2check_b.png J | MEDIEN/f2check_c BFILE"
                + " f2check_c.png J", e.gut() + " · " + verbinde(zeilen("SELECT m.kennung || ' ' || f.speicherart || ' '"
                + " || f.datei || ' ' || f.hauptfassung FROM f2check m JOIN f2check_fassung f ON f.medium_id ="
                + " m.medium_id ORDER BY NLSSORT(m.kennung, 'NLS_SORT=BINARY')"), " | "));

        // dazu am Medium B: drei eingelagerte Fassungen und drei Adressen
        long b = Long.parseLong(eins("SELECT medium_id FROM f2check WHERE kennung = '" + B + "'"));
        byte[] plakat = D1Zugang.png(200, 120, "F2 Check · Plakat");
        byte[] gleich = D1Zugang.png(200, 120, "F2 Check · gleich da");
        byte[] da = D1Zugang.png(200, 120, "F2 Check · schon da");
        File fPlakat = lokal("f2check_plakat.png", plakat);
        File fGleich = lokal("f2check_gleich.png", gleich);
        File fDa = lokal("f2check_da.png", da);
        s.jetzt("einlagern", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.einlagern("Plakat", fPlakat), null));
        s.jetzt("einlagern", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.einlagern("Gleich da", fGleich),
                null));
        s.jetzt("einlagern", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.einlagern("Schon da", fDa), null));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.adresse("Im Netz", basis
                + "f2check_netz.png"), null));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.adresse("Im Netz 2", basis
                + "f2check_netz2.png"), null));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, b, MedienDienst.Inhalt.adresse("Netz fehlt", basis
                + "fehlt/f2check_x.png"), null));
        // im Ordner liegt schon: dieselbe Datei wie „Gleich da“ und eine andere unter dem Namen von „Schon da“
        schreibe("f2check_gleich.png", gleich);
        schreibe("f2check_da.png", D1Zugang.png(640, 360, "F2 Check · eine ganz andere Datei"));
        p.gleich("am Medium B: der Verweis, drei eingelagerte Fassungen, drei Adressen", "BFILE 1, BLOB 3, URL 3",
                eins("SELECT LISTAGG(speicherart || ' ' || n, ', ') WITHIN GROUP (ORDER BY speicherart) FROM (SELECT"
                + " speicherart, COUNT(*) AS n FROM f2check_fassung WHERE medium_id = ? GROUP BY speicherart)", b));

        List<Kandidat> l = s.jetzt("Fassungen", a -> UmlagerDienst.kandidaten(a, T));
        int hinein = 0;
        int hinaus = 0;
        for (Kandidat k : l) {
            hinein += k.hindernis(true) == null ? 1 : 0;
            hinaus += k.hindernis(false) == null ? 1 : 0;
        }
        p.gleich("der Dienst liest die neun Fassungen: einlagern lassen sich drei Verweise und drei Adressen, auslagern"
                + " drei eingelagerte und drei Adressen", "9 · 6 · 6", l.size() + " · " + hinein + " · " + hinaus);
        p.pruefe("auslagern ginge in die Quellen zum Schreiben – MEDIEN ist dabei", s.jetzt("Quellen",
                UmlagerDienst::schreibquellen).contains(Q), null);
    }

    // ================================================================ 3 Einlagern

    private void einlagern() throws Exception {
        long id = fassung(B, "Original");
        bAmAnfang = zustand(id);
        byte[] datei = lies("f2check_b.png");
        String sha = FakeJdbc.sha(datei);
        String eigenschaften = eins("SELECT eigenschaften FROM f2check_fassung WHERE fassung_id = ?", id);
        String rest = eins("SELECT bezeichnung || ' ' || hauptfassung || ' ' || position || ' ' || NVL(mime, '-') FROM"
                + " f2check_fassung WHERE fassung_id = ?", id);
        p.gleich("vorher: ein Verweis mit Größe und SHA-256 der Datei", "BFILE | MEDIEN | f2check_b.png | - |"
                + " f2check_b.png | " + datei.length + " | " + sha + " | -", bAmAnfang);
        long t0 = System.nanoTime();
        lagere(id, true, null);
        p.gleich("einlagern: dieselbe Fassung ist jetzt eingelagert – ohne Quelle und Datei, mit ihrem Dateinamen,"
                + " derselben Größe und derselben SHA-256", "BLOB | - | - | - | f2check_b.png | " + datei.length + " | "
                + sha + " | " + datei.length, zustand(id));
        p.info("eingelagert in " + ms(t0) + " ms");
        p.gleich("der Inhalt in der Tabelle ist der der Datei (SHA-256, von der Datenbank gerechnet)", sha, eins(
                "SELECT mdb_datei.sha256(inhalt) FROM f2check_fassung WHERE fassung_id = ?", id));
        p.pruefe("die Datei liegt unverändert im Ordner", Arrays.equals(datei, lies("f2check_b.png")), null);
        p.pruefe("Bezeichnung, Hauptfassung, Reihenfolge, Typ und Eigenschaften der Fassung sind geblieben", rest
                .equals(eins("SELECT bezeichnung || ' ' || hauptfassung || ' ' || position || ' ' || NVL(mime, '-') FROM"
                + " f2check_fassung WHERE fassung_id = ?", id)) && java.util.Objects.equals(eigenschaften, eins("SELECT"
                + " eigenschaften FROM f2check_fassung WHERE fassung_id = ?", id)), rest + " · Eigenschaften: "
                + (eigenschaften == null ? "keine" : eigenschaften.length() + " Zeichen"));
        p.gleich("das Protokoll hält es fest: woher, wohin, ohne Laufnummer", "BFILE → BLOB OK | MEDIEN/f2check_b.png →"
                + " in der Datenbank | Lauf -", juengste(id));

        // ein Verweis, den die Textdatei nennt: Der Lader lässt eine Fassung, die nicht mehr BFILE ist, wie sie ist
        long a = fassung("MEDIEN/F2A", "Original");
        aAmAnfang = zustand(a);
        lagere(a, true, null);
        p.pruefe("auch ein Verweis, den die Textdatei des Mediums nennt, lässt sich einlagern", zustand(a).startsWith(
                "BLOB | - | - | - | f2check_a.png | "), zustand(a));
        schreibe("f2check_a.txt", textA("F2 Check A, neu geladen"));
        Ergebnis neu = ladeA();
        p.gleich("wird die Textdatei danach geändert und neu geladen, trägt das Medium den neuen Titel – und die"
                + " Fassung bleibt eingelagert, obwohl die Textdatei ihre Datei nennt", "1 · F2 Check A, neu geladen ·"
                + " BLOB", neu.gut() + " · " + eins("SELECT titel FROM f2check WHERE kennung = 'MEDIEN/F2A'") + " · "
                + eins("SELECT speicherart FROM f2check_fassung WHERE fassung_id = ?", a));

        long c = fassung("MEDIEN/f2check_c", "Original");
        String cVorher = zustand(c);
        byte[] anders = lies("f2check_c.png");
        anders[anders.length - 1] ^= 0x55;
        schreibe("f2check_c.png", anders);
        p.pruefe("ist die Datei anders, als die Fassung sie kennt, bleibt alles, wie es war (ORA-20943)", scheitert(
                20943, () -> lagere(c, true, null)) && cVorher.equals(zustand(c)), zustand(c));
        String meldung = juengsteMeldung(c);
        p.pruefe("der Versuch steht trotzdem im Protokoll – in eigener Transaktion, mit dem Grund", meldung != null
                && meldung.startsWith("FEHLER: ORA-20943") && "BFILE → BLOB FEHLER | MEDIEN/f2check_c.png → - | Lauf -"
                .equals(juengste(c)), meldung + " · " + juengste(c));
        p.pruefe("eine eingelagerte Fassung lässt sich nicht einlagern (ORA-20942) – der Dienst fragt dafür gar nicht"
                + " erst an", scheitert(20942, () -> tue("BEGIN mdb_umlagern.einlagern('" + T + "', " + id + "); END;"))
                && fragtNicht(id, true, null), null);
        // Nachgezogen am 25.12.2026, Stand F2-2: Beide Aufrufe kamen mit ORA-06512 statt mit der eigenen Nummer an.
        // In beiden fing die Prozedur, die den Fehler festhält, selbst einen Fehler ab, bevor das Paket den ersten
        // mit RAISE weiterreichte. Jetzt reicht das Paket Nummer und Meldung ausdrücklich weiter.
        String ohneFassung = kommt(() -> tue("BEGIN mdb_umlagern.einlagern('" + T + "', -1); END;"));
        p.gleich("eine Fassung, die es nicht gibt: Nummer und Meldung kommen an (ORA-20929)", "Fehlercode 20929 ·"
                + " ORA-20929: In F2CHECK gibt es keine Fassung mit der Nummer -1.", ohneFassung);
        p.gleich("im Protokoll steht derselbe Grund", "FEHLER: ORA-20929: In F2CHECK gibt es keine Fassung mit der"
                + " Nummer -1.", juengsteMeldung(-1));
        String ohneTabelle = kommt(() -> tue("BEGIN mdb_umlagern.einlagern('F2GIBTESNICHT', 1); END;"));
        p.gleich("eine Mediatabelle, die es nicht gibt (ORA-20910)", "Fehlercode 20910 · ORA-20910: Die Mediatabelle"
                + " F2GIBTESNICHT steht nicht im Katalog.", ohneTabelle);
        // Zwei Proben ohne das Paket halten fest, wie sich die Datenbank verhält – der Grund für das Weiterreichen
        // mit Nummer. Sie legen nichts an und ändern nichts.
        p.info("So verhält sich die Datenbank bei bloßem RAISE, nachdem ein Unterprogramm einen eigenen Fehler"
                + " abgefangen hat (ausgelöst war ORA-20999): " + kommt(() -> tue(probe(2))));
        p.info("Ebenso, wenn das Unterprogramm zurücknimmt und umkehrt: " + kommt(() -> tue(probe(1))));
    }

    /** Ein Block, der nichts anlegt und nichts ändert: dasselbe Muster wie im Paket, nur mit eigenen Fehlernummern. */
    private static String probe(int art) {
        return "DECLARE"
                + " PROCEDURE wirft IS n NUMBER; BEGIN"
                + "   BEGIN SELECT 1 INTO n FROM dual WHERE 1 = 0;"
                + "   EXCEPTION WHEN NO_DATA_FOUND THEN RAISE_APPLICATION_ERROR(-20998, 'innen'); END;"
                + " END;"
                + " PROCEDURE merkt(p_art NUMBER) IS PRAGMA AUTONOMOUS_TRANSACTION; BEGIN"
                + "   BEGIN wirft;"
                + "   EXCEPTION WHEN OTHERS THEN IF p_art = 1 THEN ROLLBACK; RETURN; END IF; END;"
                + "   COMMIT;"
                + " END;"
                + " BEGIN RAISE_APPLICATION_ERROR(-20999, 'aussen');"
                + " EXCEPTION WHEN OTHERS THEN merkt(" + art + "); RAISE; END;";
    }

    /** Was ein Schritt wirft: Fehlercode und erste Zeile der Meldung – oder „kein Fehler“. Nimmt danach zurück. */
    private String kommt(Schritt lauf) {
        try {
            lauf.laufen();
            rollback();
            return "kein Fehler";
        } catch (Exception x) {
            rollback();
            Throwable t = x;
            while (t.getCause() != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            String meldung = String.valueOf(t.getMessage()).split("\\R")[0].trim();
            return (t instanceof SQLException q ? "Fehlercode " + q.getErrorCode() : t.getClass().getSimpleName())
                    + " · " + meldung;
        }
    }

    /** Ob der Dienst eine Fassung ablehnt, ohne die Datenbank zu fragen. */
    private boolean fragtNicht(long fassungId, boolean ein, String quelle) throws Exception {
        String vorher = eins("SELECT COUNT(*) FROM mdb_umlagerung WHERE tabelle = '" + T + "'");
        try {
            lagere(fassungId, ein, quelle);
            return false;
        } catch (Exception x) {
            Throwable t = x;
            while (t.getCause() != null && !(t instanceof IllegalArgumentException)) {
                t = t.getCause();
            }
            rollback();
            return t instanceof IllegalArgumentException && vorher.equals(eins("SELECT COUNT(*) FROM mdb_umlagerung"
                    + " WHERE tabelle = '" + T + "'"));
        }
    }

    // ================================================================ 4 Auslagern

    private void auslagern() throws Exception {
        long plakat = fassung(B, "Plakat");
        byte[] inhalt = Files.readAllBytes(new File(arbeit, "f2check_plakat.png").toPath());
        String sha = FakeJdbc.sha(inhalt);
        p.gleich("vorher: eingelagert, mit dem Dateinamen der Datei, aus der sie kam", "BLOB | - | - | - |"
                + " f2check_plakat.png | " + inhalt.length + " | " + sha + " | " + inhalt.length, zustand(plakat));
        p.pruefe("im Ordner liegt noch keine Datei dieses Namens", !new File(ordner, "f2check_plakat.png").exists(),
                null);
        long t0 = System.nanoTime();
        lagere(plakat, false, Q);
        p.gleich("auslagern nach MEDIEN: dieselbe Fassung ist jetzt ein Verweis; der Inhalt in der Tabelle ist geleert",
                "BFILE | MEDIEN | f2check_plakat.png | - | f2check_plakat.png | " + inhalt.length + " | " + sha + " | -",
                zustand(plakat));
        p.info("ausgelagert in " + ms(t0) + " ms");
        p.pruefe("die Datenbank hat die Datei geschrieben – Byte für Byte der Inhalt", new File(ordner,
                "f2check_plakat.png").isFile() && Arrays.equals(inhalt, lies("f2check_plakat.png")), null);
        p.gleich("das Protokoll hält es fest", "BLOB → BFILE OK | in der Datenbank → MEDIEN/f2check_plakat.png |"
                + " Lauf -", juengste(plakat));
        p.gleich("die Quelle ist der Mediatabelle zugeordnet", "1", eins("SELECT COUNT(*) FROM mdb_v_tabelle_quelle"
                + " WHERE tabelle = '" + T + "' AND quelle = '" + Q + "'"));

        long gleich = fassung(B, "Gleich da");
        File schonDa = new File(ordner, "f2check_gleich.png");
        long stand = schonDa.lastModified();
        Thread.sleep(1100);
        lagere(gleich, false, Q);
        p.pruefe("liegt am Ziel schon dieselbe Datei, wird nur verwiesen – sie wird nicht neu geschrieben", zustand(
                gleich).startsWith("BFILE | MEDIEN | f2check_gleich.png | ") && schonDa.lastModified() == stand,
                zustand(gleich));

        long da = fassung(B, "Schon da");
        String daVorher = zustand(da);
        byte[] fremd = lies("f2check_da.png");
        p.pruefe("liegt dort eine andere Datei des Namens, bricht das Paket ab (ORA-20931): Die Fassung bleibt"
                + " eingelagert, die fremde Datei bleibt, wie sie ist", scheitert(20931, () -> lagere(da, false, Q))
                && daVorher.equals(zustand(da)) && daVorher.startsWith("BLOB | ") && Arrays.equals(fremd, lies(
                "f2check_da.png")), zustand(da));
        String meldung = juengsteMeldung(da);
        p.pruefe("im Protokoll steht der Versuch mit dem Grund", meldung != null && meldung.startsWith("FEHLER:"
                + " ORA-20931"), meldung);

        String lesen = eins("SELECT MIN(name) FROM mdb_quelle WHERE art = 'LESEN'");
        if (lesen == null) {
            p.info("Es gibt keine Quelle nur zum Lesen – ORA-20905 wird nicht geprüft.");
        } else {
            p.pruefe("in eine Quelle nur zum Lesen (" + lesen + ") wird nichts ausgelagert (ORA-20905)", scheitert(
                    20905, () -> tue("BEGIN mdb_umlagern.auslagern('" + T + "', " + da + ", '" + lesen + "'); END;"))
                    && daVorher.equals(zustand(da)), null);
        }
        p.pruefe("ein Dateiname mit Ordneranteil (ORA-20906) und eine Quelle, die es nicht gibt (ORA-20901)",
                scheitert(20906, () -> tue("BEGIN mdb_umlagern.auslagern('" + T + "', " + da + ", '" + Q + "',"
                + " 'unter/f2check_x.png'); END;")) && scheitert(20901, () -> tue("BEGIN mdb_umlagern.auslagern('" + T
                + "', " + da + ", 'F2GIBTESNICHT'); END;")) && !new File(ordner, "unter").exists(), null);
        p.pruefe("unter einem anderen Namen geht es: p_datei nennt ihn, die Fassung trägt ihn danach", gelingt(
                () -> tue("BEGIN mdb_umlagern.auslagern('" + T + "', " + da + ", '" + Q + "', 'f2check_da_neu.png');"
                + " COMMIT; END;")) && zustand(da).startsWith("BFILE | MEDIEN | f2check_da_neu.png | - |"
                + " f2check_da_neu.png | ") && new File(ordner, "f2check_da_neu.png").isFile() && Arrays.equals(fremd,
                lies("f2check_da.png")), zustand(da));
        p.pruefe("ein Verweis lässt sich nicht auslagern (ORA-20942)", scheitert(20942, () -> tue("BEGIN mdb_umlagern"
                + ".auslagern('" + T + "', " + plakat + ", '" + Q + "'); END;")), null);

        long original = fassung(B, "Original");
        lagere(original, false, Q);
        p.gleich("hin und zurück: Die Hauptfassung von B, vorhin eingelagert, ist wieder der Verweis vom Anfang – die"
                + " Datei lag ja noch da", bAmAnfang, zustand(original));
        long a = fassung("MEDIEN/F2A", "Original");
        lagere(a, false, Q);
        p.gleich("ebenso der Verweis von F2A, den die Textdatei nennt", aAmAnfang, zustand(a));
    }

    private boolean gelingt(Schritt lauf) {
        try {
            lauf.laufen();
            return true;
        } catch (Exception x) {
            p.info("gescheitert: " + Protokoll.kurz(x));
            rollback();
            return false;
        }
    }

    // ================================================================ 5 Adressen

    private void adressen() throws Exception {
        String sha = FakeJdbc.sha(netz);
        long eins = fassung(B, "Im Netz");
        p.pruefe("vorher: eine Adresse, die Datenbank kennt weder Größe noch Inhalt", zustand(eins).startsWith(
                "URL | - | - | Adresse | "), zustand(eins));
        String name = eins("SELECT NVL(dateiname, '-') FROM f2check_fassung WHERE fassung_id = ?", eins);
        lagere(eins, true, null);
        p.gleich("eine Adresse hereinholen: Das Studio ruft sie ab, die Datenbank nimmt den Inhalt – eingelagert, mit"
                + " Größe und SHA-256", "BLOB | - | - | - | " + ("-".equals(name) ? "f2check_netz.png" : name) + " | "
                + netz.length + " | " + sha + " | " + netz.length, zustand(eins));
        p.pruefe("im Protokoll: von der Adresse in die Datenbank", String.valueOf(juengste(eins)).startsWith(
                "URL → BLOB OK | " + basis + "f2check_netz.png → in der Datenbank"), juengste(eins));
        p.info("Eigenschaften der hereingeholten Fassung: " + eins("SELECT NVL(eig_gelesen_von, 'nicht gelesen') FROM"
                + " f2check_fassung WHERE fassung_id = ?", eins));

        long zwei = fassung(B, "Im Netz 2");
        lagere(zwei, false, Q);
        p.pruefe("eine Adresse als Datei nach MEDIEN: Die Datenbank schreibt die Datei, die Fassung ist ein Verweis",
                zustand(zwei).startsWith("BFILE | MEDIEN | f2check_netz2.png | - | f2check_netz2.png | " + netz.length
                + " | " + sha) && Arrays.equals(netz, lies("f2check_netz2.png")), zustand(zwei));

        long fehlt = fassung(B, "Netz fehlt");
        String vorher = zustand(fehlt);
        String grund = null;
        try {
            lagere(fehlt, true, null);
        } catch (Exception x) {
            Throwable t = x;
            while (t.getCause() != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            grund = t.getMessage();
            rollback();
        }
        p.pruefe("antwortet die Adresse nicht, bleibt die Fassung eine Adresse; der Grund kommt im Studio an",
                grund != null && grund.contains("404") && vorher.equals(zustand(fehlt)), grund);
        String meldung = juengsteMeldung(fehlt);
        p.pruefe("und die Datenbank weiß es: eine Zeile im Protokoll, obwohl sie den Inhalt nie bekam", meldung != null
                && meldung.startsWith("FEHLER: ") && meldung.contains("404") && String.valueOf(juengste(fehlt))
                .startsWith("URL → BLOB FEHLER | "), meldung + " · " + juengste(fehlt));
        p.pruefe("ohne Inhalt nimmt das Paket nichts an (ORA-20906); was keine Adresse ist, auch nicht (ORA-20942)",
                scheitert(20906, () -> tue("BEGIN mdb_umlagern.aus_adresse('" + T + "', " + fehlt + ", EMPTY_BLOB());"
                + " END;")) && scheitert(20942, () -> tue("BEGIN mdb_umlagern.aus_adresse('" + T + "', " + eins
                + ", TO_BLOB(HEXTORAW('78'))); END;")) && vorher.equals(zustand(fehlt)), null);
    }

    // ================================================================ 6 Lauf und Protokoll

    private void lauf() throws Exception {
        long original = fassung(B, "Original");
        long c = fassung("MEDIEN/f2check_c", "Original");
        long fehlt = fassung(B, "Netz fehlt");
        List<Kandidat> wen = List.of(kandidat(original), kandidat(c), kandidat(fehlt));
        List<String> meldungen = java.util.Collections.synchronizedList(new ArrayList<>());
        Ergebnis e = s.jetzt("Lauf", a -> UmlagerDienst.sammle(a, T, wen, true, null, meldungen::add, null));
        p.pruefe("ein Lauf über drei Fassungen: Eine gelingt, zwei scheitern – die geänderte Datei und die Adresse,"
                + " die nicht antwortet; der Fehler hält die übrigen nicht auf", e.gut() == 1 && e.fehler().size() == 2
                && e.fehler().get(0).contains("ORA-20943") && e.fehler().get(1).contains("404") && meldungen.size()
                == 3, e.fehler().toString());
        p.pruefe("die gelungene ist abgeschlossen, die anderen sind, wie sie waren", zustand(original).startsWith(
                "BLOB | ") && zustand(c).startsWith("BFILE | ") && zustand(fehlt).startsWith("URL | "), zustand(
                original));
        p.gleich("alle drei stehen unter einer Laufnummer im Protokoll: eine in Ordnung, zwei gescheitert", "3 · 1 · 2",
                eins("SELECT COUNT(*) || ' · ' || SUM(CASE ergebnis WHEN 'OK' THEN 1 ELSE 0 END) || ' · ' || SUM(CASE"
                + " ergebnis WHEN 'FEHLER' THEN 1 ELSE 0 END) FROM mdb_umlagerung WHERE tabelle = '" + T + "' AND"
                + " lauf_id = (SELECT MAX(lauf_id) FROM mdb_umlagerung WHERE tabelle = '" + T + "')"));
        int[] gefragt = new int[1];
        List<Kandidat> zwei = List.of(kandidat(original), kandidat(fassung(B, "Im Netz")));
        Ergebnis ab = s.jetzt("Lauf", a -> UmlagerDienst.sammle(a, T, zwei, false, Q, null, () -> gefragt[0]++ >= 1));
        p.pruefe("„Abbrechen“ wirkt vor der nächsten Fassung: Die erste ist wieder ein Verweis, die zweite unberührt",
                ab.gut() == 1 && ab.fehler().toString().equals("[abgebrochen nach 1 von 2]") && bAmAnfang.equals(
                zustand(original)) && zustand(fassung(B, "Im Netz")).startsWith("BLOB | "), ab.fehler().toString());

        List<Eintrag> l = s.jetzt("Protokoll", a -> UmlagerDienst.protokoll(a, T, 500));
        int gut = 0;
        for (Eintrag x : l) {
            gut += x.gut() ? 1 : 0;
        }
        p.gleich("der Dienst liest das Protokoll, das Neueste zuerst – so viele Zeilen, wie die Tabelle hat",
                eins("SELECT COUNT(*) || ' · ' || SUM(CASE ergebnis WHEN 'OK' THEN 1 ELSE 0 END) FROM mdb_umlagerung"
                + " WHERE tabelle = '" + T + "'"), l.size() + " · " + gut);
        p.pruefe("die jüngste Zeile ist die des letzten Laufs", !l.isEmpty() && l.get(0).gut() && "BLOB".equals(l.get(0)
                .von()) && "BFILE".equals(l.get(0).nach()) && "MEDIEN/f2check_b.png".equals(l.get(0).ziel()),
                l.isEmpty() ? "leer" : l.get(0).toString());
        p.info("Protokoll von F2CHECK: " + l.size() + " Zeilen, davon " + gut + " in Ordnung");
        p.gleich("jede Zeile nennt Benutzer und Zeitpunkt; gescheiterte nennen den Grund", "0", eins("SELECT COUNT(*)"
                + " FROM mdb_umlagerung WHERE tabelle = '" + T + "' AND (benutzer IS NULL OR zeitpunkt IS NULL OR"
                + " (ergebnis = 'FEHLER' AND meldung IS NULL))"));
        String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
        p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
    }

    // ================================================================ 7 Das Blatt

    private void blatt() throws Exception {
        Melder melder = C1SmokeTest.melder(p);
        JFrame[] fenster = new JFrame[1];
        Modul m = F1Zugang.neu(s, fenster, 1600, 900);
        try {
            F1Zugang.waehleTabelle(m, T);
            F2Zugang.blatt(m, "UMLAGERN");
            String soll = eins("SELECT 'Alle ' || COUNT(*) || ' · Verweise ' || SUM(CASE speicherart WHEN 'BFILE' THEN 1"
                    + " ELSE 0 END) || ' · Eingelagert ' || SUM(CASE speicherart WHEN 'BLOB' THEN 1 ELSE 0 END) ||"
                    + " ' · Adressen ' || SUM(CASE speicherart WHEN 'URL' THEN 1 ELSE 0 END) FROM f2check_fassung");
            p.gleich("das Blatt zeigt die Fassungen von F2CHECK – die Pillen zählen wie die Tabelle", soll, F2Zugang
                    .arten(m));
            p.pruefe("zur Wahl steht auch das Auslagern nach MEDIEN", F2Zugang.ziele(m).contains("als Datei nach MEDIEN"
                    + " auslagern"), F2Zugang.ziele(m).toString());
            long a = fassung("MEDIEN/F2A", "Original");
            p.pruefe("ein Verweis ist beim Ziel „einlagern“ wählbar (○), eine eingelagerte Fassung nicht – der Hinweis"
                    + " sagt warum", String.valueOf(F2Zugang.zeile(m, a)).startsWith("○ | MEDIEN/F2A") && String.valueOf(
                    F2Zugang.zeile(m, fassung(B, "Im Netz"))).endsWith("Ist schon eingelagert."), F2Zugang.zeile(m, a)
                    + " · " + F2Zugang.zeile(m, fassung(B, "Im Netz")));
            F2Zugang.ziel(m, Q);
            long netz1 = fassung(B, "Im Netz");
            F2Zugang.kippe(m, netz1);
            p.gleich("Ziel MEDIEN, eine eingelagerte Fassung gewählt", "Auslagern (1)", F2Zugang.schalter(m).split(
                    " · ")[0]);
            D2Ansicht.bild(fenster[0].getRootPane(), "f2_check_umlagern.png", melder);
            F2Zugang.umlagern(m);
            p.pruefe("der Lauf im Blatt: Die Meldung nennt ihn, die Fassung ist ein Verweis", F1Zugang.meldung(m)
                    .startsWith("1 Fassung ausgelagert nach MEDIEN · ") && zustand(netz1).startsWith("BFILE | MEDIEN |"
                    + " f2check_netz.png | "), F1Zugang.meldung(m) + " · " + zustand(netz1));
            p.gleich("niedriges Fenster (1426 × 640): Kein Schalter ist abgeschnitten, keiner liegt über Tabelle oder"
                    + " Pillen", "[]", F2Zugang.auslegung(m, fenster[0], 1426, 640).toString());
            F2Zugang.protokoll(m);
            p.gleich("„Protokoll“ zeigt so viele Zeilen, wie die Datenbank festgehalten hat", eins("SELECT COUNT(*) FROM"
                    + " mdb_umlagerung WHERE tabelle = '" + T + "'"), String.valueOf(F2Zugang.zeilen(m).size()));
        } finally {
            F1Zugang.schliessen(m, fenster[0]);
        }
    }

    // ================================================================ Helfer

    private interface Schritt {
        void laufen() throws Exception;
    }

    private boolean scheitert(int code, Schritt lauf) {
        try {
            lauf.laufen();
            rollback();
            return false;
        } catch (SQLException x) {
            rollback();
            return x.getErrorCode() == code;
        } catch (Exception x) {
            rollback();
            Throwable t = x;
            while (t.getCause() != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            return t instanceof SQLException q && q.getErrorCode() == code;
        }
    }

    private void rollback() {
        try {
            v.ref.rollback();
            s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        } catch (Exception ignoriert) {
            // die nächste Anweisung zeigt es
        }
    }

    private void schritt(String titel, Schritt lauf) {
        p.abschnitt(titel);
        try {
            lauf.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            rollback();
        }
    }

    /** Entfernt die Mediatabelle des Laufs und seine Dateien. */
    private void aufraeumen(boolean melden) throws Exception {
        v.ref.rollback();
        s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + T + "'"))) {
            s.jetzt("aufräumen", a -> {
                TabellenDienst.entfernen(a, T, true);
                return null;
            });
            if (melden) {
                p.info("Rest eines früheren Laufs entfernt: " + T);
            }
        }
        // das Ladeprotokoll behält seine Läufe, auch wenn die Mediatabelle entfernt ist: die eigenen nimmt der Check mit
        try (PreparedStatement ps = v.ref.prepareStatement("DELETE FROM mdb_ladelauf WHERE tabelle = '" + T + "'")) {
            ps.executeUpdate();
        }
        v.ref.commit();
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("f2check_"));
        if (reste != null) {
            for (File f : reste) {
                loesche(f.getName());
                if (melden && !f.exists()) {
                    p.info("Datei eines früheren Laufs gelöscht: " + f.getName());
                }
            }
        }
        if (!melden && arbeit != null) {
            File[] eigene = arbeit.listFiles();
            if (eigene != null) {
                for (File f : eigene) {
                    f.delete();
                }
            }
            arbeit.delete();
        }
    }

    /** Löscht eine Datei im Ordner der Quelle MEDIEN – gehört sie dem Datenbankdienst, löscht er sie. */
    private void loesche(String datei) {
        File f = new File(ordner, datei);
        if (f.exists() && !f.delete() && f.isFile()) {
            try (java.sql.CallableStatement cs = v.ref.prepareCall("DECLARE l_verz VARCHAR2(128); BEGIN SELECT verzeichnis"
                    + " INTO l_verz FROM mdb_quelle WHERE name = '" + Q + "'; UTL_FILE.FREMOVE(l_verz, ?); END;")) {
                cs.setString(1, datei);
                cs.execute();
            } catch (SQLException x) {
                p.info("Die Datei " + datei + " ließ sich nicht löschen: " + Protokoll.kurz(x));
            }
        }
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM mdb_mediatabelle) || ' Mediatabellen, ' || (SELECT COUNT(*)"
                + " FROM mdb_spalte) || ' Spalten, ' || (SELECT COUNT(*) FROM user_objects) || ' Objekte, ' ||"
                + " (SELECT COUNT(*) FROM ctx_user_indexes) || ' Text-Indizes, ' || (SELECT COUNT(*) FROM"
                + " user_recyclebin) || ' im Papierkorb' FROM dual");
    }

    private String erklaervideo() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM erklaervideo_fassung)"
                + " || '/' || (SELECT COUNT(*) FROM erklaervideo_marke) || '/' || (SELECT TO_CHAR(MAX(NVL(geaendert_am,"
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM"
                + " erklaervideo_fassung WHERE speicherart = 'BFILE') || '-' || (SELECT COUNT(*) FROM"
                + " erklaervideo_fassung WHERE speicherart = 'BLOB') || '-' || (SELECT COUNT(*) FROM"
                + " erklaervideo_fassung WHERE speicherart = 'URL') FROM dual");
    }

    /** Ein Block mit einem Rückgabewert an erster Stelle. */
    private String block(String sql) throws SQLException {
        try (java.sql.CallableStatement cs = v.ref.prepareCall(sql)) {
            cs.registerOutParameter(1, java.sql.Types.VARCHAR);
            cs.execute();
            return cs.getString(1);
        }
    }

    /** Ein Block ohne Rückgabe. */
    private void tue(String sql) throws SQLException {
        try (java.sql.CallableStatement cs = v.ref.prepareCall(sql)) {
            cs.execute();
        }
    }

    private String eins(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private List<String[]> zeilen(String sql) throws SQLException {
        List<String[]> l = new ArrayList<>();
        try (PreparedStatement ps = v.ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                l.add(new String[] {rs.getString(1)});
            }
        }
        return l;
    }

    private static String verbinde(List<String[]> zeilen, String trenner) {
        StringBuilder b = new StringBuilder();
        for (String[] z : zeilen) {
            b.append(b.length() == 0 ? "" : trenner).append(z[0]);
        }
        return b.toString();
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
