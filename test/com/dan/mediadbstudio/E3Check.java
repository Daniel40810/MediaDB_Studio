package com.dan.mediadbstudio;

import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.E3Bibliothek;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.eigenschaften.Eigenschaften;
import com.dan.mediadbstudio.eigenschaften.EigenschaftenDienst;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.suche.E2Zugang;
import com.dan.mediadbstudio.suche.Suchausdruck;
import com.dan.mediadbstudio.suche.SucheDienst;
import com.dan.mediadbstudio.suche.SucheDienst.Filter;
import com.dan.mediadbstudio.suche.SucheDienst.Treffer;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.sun.net.httpserver.HttpServer;
import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe E3 – die Eigenschaften der Fassungen gegen PDBORCL, als MEDIADB.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.5.1: Version, Stand, das Paket MDB_EIGENSCHAFTEN, ORDX.</li>
 *   <li>Die Probedaten nach dem Nachtrag: Spalten und Sicht, jede eingelagerte und verwiesene Fassung gelesen, das
 *       Änderungsdatum unberührt; zwei Fassungen noch einmal im Studio gelesen und mit der Datenbank verglichen.
 *       Dort wird nur gelesen.</li>
 *   <li>Eine eigene Mediatabelle {@code E3CHECK} vom Generator: Die Datenbank liest beim Anlegen einer Fassung
 *       (BLOB, BFILE), das Studio liest die Adresse; was ORDX nicht kennt; Änderungsdatum; Sicht; Ablegen,
 *       Verwerfen, Nachlesen.</li>
 *   <li>Das Studio: Nachlesen über den Dienst, das Blatt „Fassungen“ der Bibliothek mit „Eigenschaften lesen“.</li>
 *   <li>Die Suche mit Filter: über den Dienst und im Modul, mit und ohne Suchwort.</li>
 *   <li>Entfernen, nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Voraussetzung: {@code db/nachtrag_0.5.1.sql} ist als MEDIADB gelaufen. Der Lauf legt die Mediatabelle
 * {@code E3CHECK} an und entfernt sie wieder; er schreibt eine Datei {@code e3check_film.avi} in den Ordner der
 * Quelle MEDIEN und löscht sie am Ende. Die Adresse, die er liest, zeigt auf einen Server, den er selbst startet
 * (127.0.0.1) – er braucht kein Netz. Während des Laufs gehen Fenster auf (Bibliothek, Suche), etwa eine halbe
 * Minute lang.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/e3_check.txt}; Bilder: {@code e3_check_bibliothek.png}, {@code e3_check_suche.png}.</p>
 */
public final class E3Check {

    private static final String PROTOKOLL = "e3_check.txt";
    private static final String T = "E3CHECK";
    private static final String E = "ERKLAERVIDEO";

    private final Pruefer p = new Pruefer("MediaDB_Studio · E3 Check – Eigenschaften der Fassungen gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private File ordner;
    private File arbeit;
    private HttpServer server;
    private String basis;
    private Mediatabelle tab;
    private long filmId;
    private long bildId;
    private long unlesbarId;
    private String kFilm = "e3check_film";
    private String kBild = "e3check_bild";
    private String kUnlesbar = "e3check_unlesbar";

    public static void main(String[] args) {
        System.exit(new E3Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "E3 Check");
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
            p.abschnitt("1 Schema-Nachtrag 0.5.1");
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.5.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("Paket MDB_EIGENSCHAFTEN ist da und gültig", "MDB_EIGENSCHAFTEN PACKAGE VALID, MDB_EIGENSCHAFTEN"
                    + " PACKAGE BODY VALID", eins("SELECT LISTAGG(object_name || ' ' || object_type || ' ' || status,"
                    + " ', ') WITHIN GROUP (ORDER BY object_type) FROM user_objects WHERE object_name ="
                    + " 'MDB_EIGENSCHAFTEN'"));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String ordx = s.jetzt("ordx", EigenschaftenDienst::ordx);
            if (!p.pruefe("MEDIADB erreicht ORDX in dieser Datenbank", ordx != null, ordx == null ? "nicht erreichbar –"
                    + " die Datenbank liest dann nichts, alles bliebe dem Studio" : "ORDX " + ordx)) {
                p.info("Ohne ORDX in der Datenbank prüft dieser Lauf nicht weiter.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("Datenbank und Studio lesen gleich tief", EigenschaftenDienst.OPTIONEN, block(
                    "BEGIN ? := mdb_eigenschaften.c_optionen; END;"));
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = 'MEDIEN'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-e3check-").toFile();
            starteServer();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            String gelesenVorher = probedaten ? gelesen(E) : null;

            if (probedaten) {
                schritt("2 Die Probedaten nach dem Nachtrag: ERKLAERVIDEO", this::probedaten);
            } else {
                p.abschnitt("2 Die Probedaten nach dem Nachtrag: ERKLAERVIDEO");
                p.info("ERKLAERVIDEO ist nicht angelegt – Abschnitt übersprungen.");
            }
            schritt("3 Eine eigene Mediatabelle: Die Datenbank liest, das Studio liest", this::eigene);
            schritt("4 Das Studio: Nachlesen und das Blatt „Fassungen“", this::studio);
            schritt("5 Die Suche mit Filter", this::suche);

            p.abschnitt("6 Entfernen, nichts geblieben");
            aufraeumen(false);
            p.gleich("von E3CHECK ist nichts übrig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE"
                    + " 'E3CHECK%' OR object_name LIKE 'DR$E3CHECK%'"));
            p.gleich("Mediatabellen, Spalten, Objekte und Text-Indizes vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
                p.gleich("an den Eigenschaften von ERKLAERVIDEO hat der Lauf nichts geändert", gelesenVorher, gelesen(E));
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

    /** Ein Server im selben Rechner: {@code /netz.png} liefert ein Bild von 1280 × 720, {@code /fehlt…} nichts. */
    private void starteServer() throws Exception {
        byte[] png = D1Zugang.png(1280, 720, "E3 Check · im Netz");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            boolean da = !x.getRequestURI().getPath().contains("fehlt");
            byte[] d = da ? png : "nicht da".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", da ? "image/png" : "text/plain");
            x.sendResponseHeaders(da ? 200 : 404, d.length);
            try (OutputStream aus = x.getResponseBody()) {
                aus.write(d);
            }
        });
        server.start();
        basis = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    // ================================================================ 2 Probedaten

    private void probedaten() throws Exception {
        p.gleich("die drei Spalten der Eigenschaften an ERKLAERVIDEO_FASSUNG", "EIGENSCHAFTEN CLOB, EIG_GELESEN_AM DATE,"
                + " EIG_GELESEN_VON VARCHAR2", eins("SELECT LISTAGG(column_name || ' ' || data_type, ', ') WITHIN GROUP"
                + " (ORDER BY column_id) FROM user_tab_columns WHERE table_name = 'ERKLAERVIDEO_FASSUNG' AND"
                + " column_name LIKE 'EIG%'"));
        p.gleich("die Sicht zeigt die Werte als Spalten", "13", eins("SELECT COUNT(*) FROM user_tab_columns WHERE"
                + " table_name = 'ERKLAERVIDEO_FASSUNG_V' AND column_name LIKE 'EIG%'"));
        p.gleich("die Prüfbedingung IS JSON und der Trigger, der geaendert_am schont", "1 · 1", eins("SELECT (SELECT"
                + " COUNT(*) FROM user_constraints WHERE constraint_name = 'ERKLAERVIDEO_FASSUNG_EIG_CK') || ' · ' ||"
                + " (SELECT COUNT(*) FROM user_triggers WHERE trigger_name = 'ERKLAERVIDEO_FASSUNG_BIU' AND status ="
                + " 'ENABLED') FROM dual") + (eins("SELECT COUNT(*) FROM user_source WHERE name ="
                + " 'ERKLAERVIDEO_FASSUNG_BIU' AND UPPER(text) LIKE '%NOT UPDATING(''EIGENSCHAFTEN'')%'").equals("1") ? ""
                : " · der Trigger ist noch der alte"));
        String soll = eins("SELECT COUNT(*) FROM erklaervideo_fassung WHERE speicherart <> 'URL'");
        p.gleich("jede eingelagerte und jede verwiesene Fassung ist gelesen, von ORDX in der Datenbank", soll + " · "
                + soll, eins("SELECT COUNT(*) || ' · ' || COUNT(CASE WHEN eig_gelesen_von = 'ORDX' THEN 1 END) FROM"
                + " erklaervideo_fassung_v WHERE speicherart <> 'URL' AND eig_status IN ('OK', 'WARNUNG')"));
        p.info("gelesen: " + verbinde(zeilen("SELECT speicherart || ' ' || NVL(eig_art, '(nicht gelesen)') || ' '"
                + " || NVL(eig_format, '–') || ' ' || NVL(eig_status, '–') || ': ' || COUNT(*) FROM"
                + " erklaervideo_fassung_v GROUP BY speicherart, eig_art, eig_format, eig_status ORDER BY 1"), " · "));
        p.info("Beispiele: " + verbinde(zeilen("SELECT kennung || ' „' || bezeichnung || '“ ' || eig_breite || ' × '"
                + " || eig_hoehe || NVL2(eig_dauer_ms, ' · ' || eig_dauer_ms || ' ms', '') || ' · ' || eig_format ||"
                + " ' · ' || eig_kompression FROM erklaervideo_fassung_v WHERE fassung_id IN (SELECT MIN(fassung_id)"
                + " FROM erklaervideo_fassung GROUP BY speicherart) ORDER BY fassung_id"), " | "));
        p.gleich("die Filme: Breite, Höhe und Dauer als Zahlen in der Sicht", "0", eins("SELECT COUNT(*) FROM"
                + " erklaervideo_fassung_v WHERE speicherart = 'BFILE' AND (eig_art <> 'VIDEO' OR eig_breite IS NULL OR"
                + " eig_hoehe IS NULL OR NVL(eig_dauer_ms, 0) <= 0)"));
        p.info("Hauptfassungen, deren Dauer laut ORDX um mehr als zwei Sekunden von der Dauer am Medium abweicht: "
                + eins("SELECT COUNT(*) FROM erklaervideo_fassung_v f JOIN erklaervideo m ON m.medium_id = f.medium_id"
                + " WHERE f.hauptfassung = 'J' AND m.dauer_ms IS NOT NULL AND ABS(f.eig_dauer_ms - m.dauer_ms) > 2000")
                + " – die Dauer am Medium bleibt, wie sie eingetragen ist");
        // Nachgezogen am 25.12.2026: Die Prüfung zählte jede Fassung, die nach dem Lesen geändert wurde – auch eine,
        // die danach umgelagert ist (seit F2). Fasste das Lesen geaendert_am an, stünde dort die Zeit des Lesens.
        List<String> beimLesen = zeilen("SELECT kennung || ' „' || bezeichnung || '“' FROM erklaervideo_fassung_v WHERE"
                + " eig_gelesen_von = 'ORDX' AND geaendert_am BETWEEN eig_gelesen_am - 2 / 86400 AND eig_gelesen_am + 2 /"
                + " 86400 ORDER BY fassung_id").stream().map(z -> z[0]).toList();
        p.pruefe("das Lesen hat geaendert_am keiner Fassung angefasst", beimLesen.isEmpty(), beimLesen.isEmpty() ? null
                : beimLesen.size() + " im selben Augenblick gelesen und geändert: " + beimLesen.subList(0, Math.min(5,
                beimLesen.size())) + " – auch „Geänderte auffrischen“ tut beides zugleich");
        p.info("danach geändert, etwa umgelagert: " + eins("SELECT COUNT(*) || NVL2(MIN(kennung), ' – ' || MIN(kennung || '"
                + " „' || bezeichnung || '“ ' || TO_CHAR(geaendert_am, 'DD.MM.YYYY HH24:MI')), '') FROM"
                + " erklaervideo_fassung_v WHERE geaendert_am > eig_gelesen_am + 2 / 86400"));
        p.info("Medien/Fassungen/Marken/letzte Änderung der Medien: " + erklaervideo() + " (in e2_check.txt stand vor"
                + " dem Nachtrag 40/121/691/20261224214253)");
        p.info("Adressen (liest das Studio, „Alle nachlesen“ in der Bibliothek): " + eins("SELECT COUNT(*) || ', davon"
                + " gelesen ' || COUNT(CASE WHEN eigenschaften IS NOT NULL THEN 1 END) FROM erklaervideo_fassung WHERE"
                + " speicherart = 'URL'"));

        // zwei Fassungen noch einmal im Studio lesen und vergleichen – nichts wird geschrieben
        Mediatabelle e = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(E);
        for (String art : new String[] {"BLOB", "BFILE"}) {
            String[] z = zeile("SELECT medium_id, fassung_id FROM (SELECT medium_id, fassung_id FROM erklaervideo_fassung"
                    + " WHERE speicherart = '" + art + "' AND eigenschaften IS NOT NULL ORDER BY bytes, fassung_id) WHERE"
                    + " ROWNUM = 1");
            if (z == null) {
                p.info("keine gelesene Fassung der Speicherart " + art + " – nicht verglichen");
                continue;
            }
            Medium m = s.jetzt("lesen", a -> BibliothekDienst.medium(a, e, Long.parseLong(z[0])));
            Fassung f = m.fassungen().stream().filter(x -> x.id() == Long.parseLong(z[1])).findFirst().orElse(null);
            long t0 = System.nanoTime();
            Inhaltsdienst.Inhalt i = s.jetzt("holen", a -> Inhaltsdienst.lesen(a, E, f, EigenschaftenDienst.LESEN_BIS,
                    null));
            Eigenschaften studio = Eigenschaften.aus(EigenschaftenDienst.analysiere(i.daten(), Inhaltsdienst.name(f)));
            p.pruefe(m.kennung() + " „" + f.bezeichnung() + "“ (" + art + ", " + MedienDienst.groesse(i.bytes())
                    + "): Die Engine im Studio liest dasselbe wie ORDX in der Datenbank", studio.werte().equals(
                    f.eig().werte()) && f.eig().ok(), f.eig().kurz() + " · " + f.eig().werte().size() + " Werte · im"
                    + " Studio mit Holen " + ms(t0) + " ms" + (studio.werte().equals(f.eig().werte()) ? ""
                    : " · anders: " + unterschied(studio.werte(), f.eig().werte())));
        }
    }

    private static String unterschied(Map<String, Object> a, Map<String, Object> b) {
        List<String> l = new ArrayList<>();
        for (String k : new TreeSet<>(a.keySet())) {
            if (!String.valueOf(a.get(k)).equals(String.valueOf(b.get(k)))) {
                l.add(k + ": " + a.get(k) + " / " + b.get(k));
            }
        }
        for (String k : b.keySet()) {
            if (!a.containsKey(k)) {
                l.add(k + ": – / " + b.get(k));
            }
        }
        return l.toString();
    }

    // ================================================================ 3 Eigene Mediatabelle

    private void eigene() throws Exception {
        byte[] film = D2Medien.avi(640, 360, 100, 25, "MediaDB_Studio · E3 Check");
        Files.write(new File(ordner, "e3check_film.avi").toPath(), film);
        File plakat = new File(arbeit, "e3check_plakat.png");
        Files.write(plakat.toPath(), D1Zugang.png(640, 360, "E3 Check · Plakat"));
        File bild = new File(arbeit, "e3check_bild.png");
        Files.write(bild.toPath(), D1Zugang.png(1920, 1080, "E3 Check · Bild"));
        File notiz = new File(arbeit, "e3check_notiz.bin");
        Files.write(notiz.toPath(), new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});

        s.jetzt("entwerfen", a -> {
            TabellenDienst.entwerfen(a, T, "E3 Check", "Wird vom E3Check angelegt und wieder entfernt.");
            return null;
        });
        String ddl = s.jetzt("DDL", a -> TabellenDienst.ddl(a, T));
        p.pruefe("die DDL-Vorschau nennt die drei Spalten, die Prüfbedingung, den Trigger und die Sicht", ddl != null
                && ddl.contains("eigenschaften    CLOB") && ddl.contains("eig_gelesen_von  VARCHAR2(10)")
                && ddl.contains("e3check_fassung_eig_ck CHECK (eigenschaften IS JSON)") && ddl.contains(
                "ELSIF NOT UPDATING('EIGENSCHAFTEN') THEN") && ddl.contains("RETURNING NUMBER) AS eig_dauer_ms"),
                ddl == null ? "leer" : ddl.length() + " Zeichen");
        s.jetzt("anlegen", a -> {
            TabellenDienst.anlegen(a, T);
            return null;
        });
        tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        p.gleich("angelegt: Trigger und Sichten gültig, die Eigenschaften als SecureFile", "0 · YES", eins("SELECT"
                + " (SELECT COUNT(*) FROM user_objects WHERE object_name LIKE 'E3CHECK%' AND status <> 'VALID') || ' · '"
                + " || (SELECT securefile FROM user_lobs WHERE table_name = 'E3CHECK_FASSUNG' AND column_name ="
                + " 'EIGENSCHAFTEN') FROM dual"));

        long t0 = System.nanoTime();
        filmId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern(kFilm, "Rundfahrt durch den Hafen", "FILM",
                "Hafen, Schiff", null, null), null, Inhalt.verweis("Original", "MEDIEN", "e3check_film.avi"), null));
        long msVerweis = ms(t0);
        t0 = System.nanoTime();
        long plakatId = s.jetzt("fassung", a -> MedienDienst.fassung(a, T, filmId, Inhalt.einlagern("Plakat", plakat),
                null));
        long msBlob = ms(t0);
        long netzId = s.jetzt("fassung", a -> MedienDienst.fassung(a, T, filmId, Inhalt.adresse("Im Netz", basis
                + "netz.png"), null));
        bildId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern(kBild, "Möwen über dem Hafen", "BILD",
                "Möwe, Hafen", null, null), null, Inhalt.einlagern("Original", bild), null));
        unlesbarId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern(kUnlesbar, "Eine Datei ohne Format",
                "SONSTIGES", null, null, null), null, Inhalt.einlagern("Original", notiz), null));
        Medium m = lies(filmId);
        kFilm = m.kennung();
        kBild = lies(bildId).kennung();
        kUnlesbar = lies(unlesbarId).kennung();
        p.info("angelegt mit Lesen der Eigenschaften: Verweis " + msVerweis + " ms, eingelagert " + msBlob + " ms");

        Fassung original = fassung(m, "Original");
        p.gleich("ein Verweis (BFILE): beim Anlegen gelesen – Film, AVI, 640 × 360, vier Sekunden, von ORDX",
                "true · VIDEO · AVI · 640 · 360 · 4000 · ORDX", original.eig().ok() + " · " + original.eig().art() + " · "
                + original.eig().format() + " · " + original.eig().breite() + " · " + original.eig().hoehe() + " · "
                + original.eig().dauerMs() + " · " + original.gelesenVon());
        if (!original.eig().ok()) {
            p.info("Grund: " + original.eig().hinweis());
        }
        Fassung pl = fassung(m, "Plakat");
        p.gleich("eine eingelagerte Fassung (BLOB): beim Anlegen gelesen – Bild, PNG, 640 × 360, von ORDX",
                "true · BILD · PNGF · 640 × 360 · PNGF · ORDX", pl.eig().ok() + " · " + pl.eig().art() + " · "
                + pl.eig().format() + " · " + pl.eig().kurz() + " · " + pl.gelesenVon());
        Fassung netz = fassung(m, "Im Netz");
        p.pruefe("eine Adresse: Die Datenbank liest sie nicht – an der Fassung steht nichts", netz.eig().leer()
                && netz.gelesenVon() == null, String.valueOf(netz.eigenschaften()));
        p.gleich("mdb_eigenschaften.lies sagt dazu ADRESSE und ändert nichts", "ADRESSE · true", s.jetzt("lies", a ->
                EigenschaftenDienst.liesInDatenbank(a, T, netzId)) + " · " + fassung(lies(filmId), "Im Netz").eig()
                .leer());
        Fassung un = lies(unlesbarId).fassungen().get(0);
        p.pruefe("was ORDX nicht kennt: nicht lesbar, mit dem Grund an der Fassung – das Medium gibt es trotzdem",
                !un.eig().ok() && !un.eig().leer() && un.eig().hinweis() != null && "ORDX".equals(un.gelesenVon()),
                un.eig().hinweis());
        p.gleich("mdb_eigenschaften.lies sagt dazu NICHT_LESBAR", "NICHT_LESBAR", s.jetzt("lies", a -> {
            String e = EigenschaftenDienst.liesInDatenbank(a, T, un.id());
            a.ausfuehren("COMMIT");
            return e;
        }));

        p.gleich("die Sicht: Werte als Spalten, Zahlen als Zahlen", "Im Netz – – – | Original VIDEO AVI 640 360 4000 |"
                + " Plakat BILD PNGF 640 360 ", verbinde(zeilen("SELECT bezeichnung || ' ' || NVL(eig_art, '–') || ' '"
                + " || NVL(eig_format, '–') || ' ' || NVL(TO_CHAR(eig_breite), '–') || NVL2(eig_breite, ' ' ||"
                + " eig_hoehe || ' ' || eig_dauer_ms, '') FROM e3check_fassung_v WHERE medium_id = " + filmId
                + " ORDER BY bezeichnung"), " | "));
        p.gleich("filtern über die Sicht: Fassungen ab 1000 Punkten Höhe", "1", eins("SELECT COUNT(*) FROM"
                + " e3check_fassung_v WHERE eig_hoehe >= 1000"));

        // Änderungsdatum: Eigenschaften schreiben ist keine Änderung der Fassung und keine des Mediums
        String vorMedium = eins("SELECT NVL(TO_CHAR(geaendert_am, 'YYYYMMDDHH24MISS'), '-') FROM e3check WHERE"
                + " medium_id = ?", filmId);
        p.gleich("neu lesen: gelesen", "GELESEN", s.jetzt("lies", a -> EigenschaftenDienst.lies(a, T, plakatId)));
        p.gleich("danach: geaendert_am der Fassung ist leer wie zuvor, das Medium unberührt, gelesen am ist gesetzt",
                "- · " + vorMedium + " · 1", eins("SELECT NVL(TO_CHAR(f.geaendert_am, 'YYYYMMDDHH24MISS'), '-') || ' · '"
                + " || NVL(TO_CHAR(m.geaendert_am, 'YYYYMMDDHH24MISS'), '-') || ' · ' || NVL2(f.eig_gelesen_am, 1, 0)"
                + " FROM e3check_fassung f JOIN e3check m ON m.medium_id = f.medium_id WHERE f.fassung_id = ?",
                plakatId));
        s.jetzt("umbenennen", a -> {
            MedienDienst.fassungAendern(a, T, plakatId, "Plakat neu");
            return null;
        });
        p.gleich("eine echte Änderung setzt geaendert_am wie bisher – und lässt die Eigenschaften stehen", "1 · 1",
                eins("SELECT NVL2(geaendert_am, 1, 0) || ' · ' || CASE WHEN eigenschaften IS NOT NULL THEN 1 ELSE 0 END FROM"
                + " e3check_fassung WHERE"
                + " fassung_id = ?", plakatId));
        p.gleich("die Indizes der Suche hat das Lesen nicht berührt", "MARKEN INDEXED 0 0 · MEDIEN INDEXED 0 0",
                eins("SELECT LISTAGG(teil || ' ' || zustand || ' ' || ausstehend || ' ' || fehler, ' · ') WITHIN GROUP"
                + " (ORDER BY teil) FROM mdb_suche_v WHERE tabelle = ?", T));

        // Ablegen, Verwerfen, Nachlesen
        p.pruefe("ablegen mit etwas, das kein JSON ist: ORA-20934, und an der Fassung ändert sich nichts", scheitert(
                20934, () -> s.jetzt("ablegen", a -> a.ausfuehren("BEGIN mdb_eigenschaften.ablegen(?, ?, ?); END;", T,
                plakatId, "kein JSON"))) && fassung(lies(filmId), "Plakat neu").eig().ok(), null);
        p.pruefe("eine Fassung, die es nicht gibt: ORA-20929", scheitert(20929, () -> s.jetzt("lies", a ->
                EigenschaftenDienst.liesInDatenbank(a, T, 999_999L))), null);
        s.jetzt("verwerfen", a -> {
            a.ausfuehren("BEGIN mdb_eigenschaften.verwerfen(?, ?); END;", T, plakatId);
            a.ausfuehren("COMMIT");
            return null;
        });
        p.pruefe("verwerfen nimmt einer Fassung ihre Eigenschaften", fassung(lies(filmId), "Plakat neu").eig().leer(),
                null);
        p.gleich("nachlesen in der Datenbank: holt die eine nach, die Datei ohne Format bleibt nicht lesbar, die Adresse"
                + " bleibt dem Studio", "1 · 1 · 1", nachlesenInDatenbank("N"));
        p.gleich("nachlesen mit p_alle => J: liest alles neu", "3 · 1 · 1", nachlesenInDatenbank("J"));
    }

    private String nachlesenInDatenbank(String alle) throws Exception {
        return s.jetzt("nachlesen", a -> {
            String e = a.aufruf("BEGIN mdb_eigenschaften.nachlesen(?, ?, ?, ?, ?); END;", cs -> {
                cs.setString(1, T);
                cs.setString(2, alle);
                cs.registerOutParameter(3, java.sql.Types.NUMERIC);
                cs.registerOutParameter(4, java.sql.Types.NUMERIC);
                cs.registerOutParameter(5, java.sql.Types.NUMERIC);
                cs.execute();
                return cs.getInt(3) + " · " + cs.getInt(4) + " · " + cs.getInt(5);
            }, T, alle);
            a.ausfuehren("COMMIT");
            return e;
        });
    }

    // ================================================================ 4 Studio

    private void studio() throws Exception {
        if (tab == null || filmId == 0) {
            p.info("Die Mediatabelle des Laufs steht nicht – Abschnitt übersprungen.");
            return;
        }
        List<String> gemeldet = Collections.synchronizedList(new ArrayList<>());
        EigenschaftenDienst.Lauf lauf = s.jetzt("nachlesen", a -> EigenschaftenDienst.nachlesen(a, T, false, (i, n, was)
                -> gemeldet.add(i + "/" + n + " " + was)));
        p.gleich("Nachlesen über den Dienst: Der Datenbank bleibt die Datei ohne Format, das Studio liest die Adresse",
                "0 · 1 · 1", lauf.inDatenbank() + " · " + lauf.imStudio() + " · " + lauf.nichtLesbar());
        p.info(lauf.text() + " · gemeldet: " + gemeldet);
        Fassung netz = fassung(lies(filmId), "Im Netz");
        p.gleich("die Adresse: gelesen vom Studio – Bild, PNG, 1280 × 720", "true · 1280 × 720 · PNGF · STUDIO",
                netz.eig().ok() + " · " + netz.eig().kurz() + " · " + netz.gelesenVon());
        long netz2 = s.jetzt("fassung", a -> MedienDienst.fassung(a, T, bildId, Inhalt.adresse("Fehlt", basis
                + "fehlt.png"), null));
        p.gleich("eine Adresse, die nicht antwortet: nicht lesbar, der Grund steht an der Fassung", "NICHT_LESBAR · true",
                s.jetzt("lies", a -> EigenschaftenDienst.lies(a, T, netz2)) + " · " + String.valueOf(fassung(lies(bildId),
                "Fehlt").eig().hinweis()).startsWith("Die Adresse ließ sich nicht abrufen"));
        s.jetzt("entfernen", a -> {
            MedienDienst.fassungEntfernen(a, T, netz2);
            return null;
        });

        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – das Modul Bibliothek wird nicht geprüft");
            return;
        }
        JFrame[] fenster = new JFrame[1];
        Modul b = E3Bibliothek.neu(s, fenster);
        try {
            E3Bibliothek.zeige(b, T, filmId);
            E3Bibliothek.waehleFassung(b, "Original");
            List<String> eig = E3Bibliothek.eigenschaften(b);
            p.pruefe("Bibliothek, Blatt „Fassungen“: der Film mit Format, Bild, Dauer – und wer gelesen hat", eig.size()
                    >= 4 && eig.get(0).startsWith("Format: Film · AVI") && eig.get(1).startsWith("Bild: 640 × 360 Punkte")
                    && eig.get(2).startsWith("Dauer: 0:04") && eig.get(eig.size() - 1).endsWith("ORDX in der Datenbank"),
                    eig.toString());
            E3Bibliothek.waehleFassung(b, "Im Netz");
            p.info("die Adresse im Blatt: " + E3Bibliothek.eigenschaften(b));
            E3Bibliothek.lesen(b);
            E3Bibliothek.waehleFassung(b, "Im Netz");
            eig = E3Bibliothek.eigenschaften(b);
            p.pruefe("„Eigenschaften lesen“ an der Adresse: Das Studio liest sie neu, und das Blatt zeigt es",
                    E3Bibliothek.meldung(b).equals("Eigenschaften der Fassung „Im Netz“ gelesen.") && eig.size() >= 3
                    && eig.get(1).startsWith("Bild: 1280 × 720 Punkte") && eig.get(eig.size() - 1).endsWith(
                    "das Studio, mit der Engine von ORDX"), E3Bibliothek.meldung(b) + " · " + eig);
            Thread.sleep(200);
            D2Ansicht.bild(fenster[0].getRootPane(), "e3_check_bibliothek.png", C1SmokeTest.melder(p));
            E3Bibliothek.nachlesen(b);
            p.pruefe("„Alle nachlesen“: meldet das Ergebnis für die Mediatabelle", E3Bibliothek.meldung(b).startsWith(
                    T + ": "), E3Bibliothek.meldung(b));
        } finally {
            E3Bibliothek.schliessen(b, fenster[0]);
        }
    }

    // ================================================================ 5 Suche

    private void suche() throws Exception {
        if (tab == null || filmId == 0) {
            p.info("Die Mediatabelle des Laufs steht nicht – Abschnitt übersprungen.");
            return;
        }
        p.gleich("Filter „Film“: die Art des Mediums", "[" + kFilm + "]", gefiltert(new Filter("FILM", null, null,
                null, null, null, null)));
        p.gleich("Filter „ab Full HD“: das große Bild", "[" + kBild + "]", gefiltert(new Filter(null, null, null, 1920,
                1080, null, null)));
        p.gleich("Filter „ab HD“: dazu der Film, über seine Fassung im Netz (1280 × 720)", "[" + kBild + ", " + kFilm
                + "]", gefiltert(new Filter(null, null, null, 1280, 720, null, null)));
        p.gleich("Filter „kleiner als HD“: der Film (640 × 360); die Datei ohne Format zählt nicht", "[" + kFilm + "]",
                gefiltert(new Filter(null, null, null, null, null, 720, null)));
        p.gleich("Filter „unter 1 Minute“ / „ab 5 Minuten“", "[" + kFilm + "] · []", gefiltert(new Filter(null, null,
                60_000L, null, null, null, null)) + " · " + gefiltert(new Filter(null, 300_000L, null, null, null,
                null, null)));
        p.gleich("Filter Format PNGF: das Bild und der Film (sein Plakat)", "[" + kBild + ", " + kFilm + "]",
                gefiltert(new Filter(null, null, null, null, null, null, "PNGF")));
        p.gleich("Format AVI und ab HD zusammen: nichts – beides müsste an einer Fassung stimmen", "[]", gefiltert(
                new Filter(null, null, null, 1280, 720, null, "AVI")));
        p.gleich("die Formate für den Filter", "[AVI, PNGF]", s.jetzt("formate", a -> EigenschaftenDienst.formate(a,
                T)).toString());
        Suchausdruck q = Suchausdruck.aus("Hafen");
        p.gleich("„Hafen“ ohne Filter, mit Filter „Bild“, mit Filter „Film“", "[" + kBild + ", " + kFilm + "] · ["
                + kBild + "] · [" + kFilm + "]", gesucht(q, Filter.KEINER) + " · " + gesucht(q, new Filter("BILD", null,
                null, null, null, null, null)) + " · " + gesucht(q, new Filter("FILM", null, null, null, null, null,
                null)));
        Map<Long, String> merkmale = s.jetzt("merkmale", a -> SucheDienst.merkmale(a, T, List.of(filmId, bildId,
                unlesbarId)));
        p.gleich("die Eigenschaften der Hauptfassungen für die Trefferliste", "640 × 360 · 0:04 · AVI | 1920 × 1080 ·"
                + " PNGF | nicht lesbar", Eigenschaften.aus(merkmale.get(filmId)).kurz() + " | " + Eigenschaften.aus(
                merkmale.get(bildId)).kurz() + " | " + Eigenschaften.aus(merkmale.get(unlesbarId)).kurz());

        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – das Modul Suche wird nicht geprüft");
            return;
        }
        Modul m = E2Zugang.neu();
        JFrame[] f = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m.sitzungGeaendert(s);
            f[0] = new JFrame("E3 Check · Suche");
            f[0].getContentPane().setLayout(new BorderLayout());
            f[0].getContentPane().add(m.ansicht(), BorderLayout.CENTER);
            f[0].setSize(1500, 900);
            f[0].setVisible(true);
            m.gezeigt();
        });
        try {
            D2Ansicht.warte(() -> E2Zugang.fertig(m) && E2Zugang.stand(m).contains(T), 30_000);
            List<String> formate = E2Zugang.filterwerte(m, "FORMAT");
            p.pruefe("Modul Suche: Die Pille „Format“ bietet an, was es in den Fassungen gibt", formate.contains("AVI")
                    && formate.contains("PNGF") && "alle".equals(formate.get(0)), formate.toString());
            int n0 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "FORMAT", "AVI");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n0 && E2Zugang.fertig(m), 60_000);
            p.gleich("Format „AVI“ ohne Suchwort: der Film, mit seinen Eigenschaften in der Zeile", "[" + kFilm
                    + "] · 640 × 360 · 0:04 · AVI", E2Zugang.zeilen(m, T) + " · " + E2Zugang.merkmale(m, E2Zugang.zeile(m,
                    T, kFilm)));
            p.info(E2Zugang.unterzeile(m));
            E2Zugang.filterAufheben(m);
            D2Ansicht.warte(() -> E2Zugang.fertig(m), 30_000);
            int n1 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "ART", "FILM");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n1 && E2Zugang.fertig(m), 60_000);
            p.pruefe("„Art: Film“ ohne Suchwort über alle Mediatabellen: aus E3CHECK der Film", E2Zugang.zeilen(m, T)
                    .equals(List.of(kFilm)), E2Zugang.zeilen(m, T) + " · " + E2Zugang.pillen(m));
            p.info(E2Zugang.unterzeile(m));
            int n2 = E2Zugang.suchen(m);
            E2Zugang.suche(m, "Hafen", false);
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n2 && E2Zugang.fertig(m), 60_000);
            p.pruefe("dazu das Suchwort „Hafen“: aus E3CHECK nur der Film, mit Bewertung", E2Zugang.zeilen(m, T).equals(
                    List.of(kFilm)) && E2Zugang.unterzeile(m).contains("„Hafen“ · Filter Film"), E2Zugang.zeilen(m, T)
                    + " · " + E2Zugang.unterzeile(m));
            int n3 = E2Zugang.suchen(m);
            E2Zugang.filtere(m, "ART", "BILD");
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n3 && E2Zugang.fertig(m), 60_000);
            p.gleich("Wechsel auf „Art: Bild“ sucht neu: jetzt das Bild", "[" + kBild + "]", E2Zugang.zeilen(m, T)
                    .toString());
            int n4 = E2Zugang.suchen(m);
            E2Zugang.filterAufheben(m);
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n4 && E2Zugang.fertig(m), 60_000);
            p.gleich("„Filter aufheben“: wieder beide", "[" + kBild + ", " + kFilm + "]", E2Zugang.zeilen(m, T)
                    .toString());
            D2Ansicht.warte(() -> E2Zugang.bilder(m) >= 2, 20_000);
            Thread.sleep(200);
            D2Ansicht.bild(f[0].getRootPane(), "e3_check_suche.png", C1SmokeTest.melder(p));
            if ("1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO' AND zustand ="
                    + " 'ANGELEGT'"))) {
                E2Zugang.tippe(m, "");
                int n5 = E2Zugang.suchen(m);
                E2Zugang.filtere(m, "GROESSE", "FULLHD");
                D2Ansicht.warte(() -> E2Zugang.suchen(m) > n5 && E2Zugang.fertig(m), 60_000);
                p.info("„ab Full HD“ ohne Suchwort über alle Mediatabellen: " + E2Zugang.pillen(m) + " · "
                        + E2Zugang.unterzeile(m));
                p.info("erster Treffer: " + E2Zugang.beschreibe(m, 0) + " · " + E2Zugang.merkmale(m, 0));
            }
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                m.sitzungGeaendert(null);
                m.beenden();
                f[0].dispose();
            });
        }
    }

    private String gefiltert(Filter filter) throws Exception {
        return kennungen(s.jetzt("filtern", a -> SucheDienst.gefiltert(a, T, filter, 100)));
    }

    private String gesucht(Suchausdruck q, Filter filter) throws Exception {
        return kennungen(s.jetzt("suchen", a -> SucheDienst.medien(a, T, q, null, filter, 100)));
    }

    private static String kennungen(List<Treffer> l) {
        List<String> k = new ArrayList<>();
        for (Treffer t : l) {
            k.add(t.kennung());
        }
        Collections.sort(k);
        return k.toString();
    }

    // ================================================================ Hilfen

    private Medium lies(long id) throws Exception {
        return s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
    }

    private static Fassung fassung(Medium m, String bezeichnung) {
        for (Fassung f : m.fassungen()) {
            if (f.bezeichnung().equals(bezeichnung)) {
                return f;
            }
        }
        throw new IllegalStateException("Das Medium " + m.kennung() + " hat keine Fassung „" + bezeichnung + "“.");
    }

    /** Wie viele Fassungen einer Mediatabelle gelesen sind, von wem, und wann zuletzt. */
    private String gelesen(String tabelle) throws SQLException {
        // COUNT über einen CLOB geht nicht (ORA-00932): gezählt wird, wo er nicht leer ist
        return eins("SELECT COUNT(CASE WHEN eigenschaften IS NOT NULL THEN 1 END) || ' gelesen, ' || COUNT(CASE WHEN"
                + " eig_gelesen_von = 'ORDX' THEN 1 END)"
                + " || ' von ORDX, zuletzt ' || NVL(TO_CHAR(MAX(eig_gelesen_am), 'YYYYMMDDHH24MISS'), '-') FROM "
                + tabelle.toLowerCase(java.util.Locale.ROOT) + "_fassung");
    }

    private interface Lauf {
        void laufen() throws Exception;
    }

    private boolean scheitert(int code, Lauf lauf) {
        try {
            lauf.laufen();
            return false;
        } catch (SQLException x) {
            rollback();
            return x.getErrorCode() == code;
        } catch (Exception x) {
            rollback();
            return x.getCause() instanceof SQLException q && q.getErrorCode() == code;
        }
    }

    private void rollback() {
        try {
            s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        } catch (Exception ignoriert) {
            // die nächste Anweisung zeigt es
        }
    }

    private void schritt(String titel, Lauf lauf) {
        p.abschnitt(titel);
        try {
            lauf.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                v.ref.rollback();
            } catch (SQLException ignoriert) {
                // die nächste Anweisung zeigt es
            }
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
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("e3check_"));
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
        if (f.exists() && !f.delete()) {
            try (java.sql.CallableStatement cs = v.ref.prepareCall("DECLARE l_verz VARCHAR2(128); BEGIN SELECT verzeichnis"
                    + " INTO l_verz FROM mdb_quelle WHERE name = 'MEDIEN'; UTL_FILE.FREMOVE(l_verz, ?); END;")) {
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
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) FROM dual");
    }

    private String block(String sql) throws SQLException {
        try (java.sql.CallableStatement cs = v.ref.prepareCall(sql)) {
            cs.registerOutParameter(1, java.sql.Types.VARCHAR);
            cs.execute();
            return cs.getString(1);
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

    private String[] zeile(String sql) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null;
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
