package com.dan.mediadbstudio;

import com.dan.mediadbstudio.abgleich.AbgleichDienst;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Lauf;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Quelle;
import com.dan.mediadbstudio.abgleich.AbgleichDienst.Zeile;
import com.dan.mediadbstudio.abgleich.F1Zugang;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JFrame;

/**
 * Stufe F1 gegen die Datenbank: der Abgleich zwischen dem Ordner der Quelle MEDIEN und einer eigenen Mediatabelle.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.6.0: Version, Stand, die zwölf Objekte des Abgleichs.</li>
 *   <li>Die Probedaten: Der Nachtrag hat ERKLAERVIDEO seine Quellen zugeordnet; ob ihre Dateien da sind, liest der
 *       Check nur – er gleicht ERKLAERVIDEO nicht ab und schreibt dort nichts.</li>
 *   <li>Eine eigene Mediatabelle F1CHECK mit Dateien {@code f1check_…} im Ordner der Quelle MEDIEN: geladen,
 *       dann geändert, gelöscht und ergänzt.</li>
 *   <li>Der Abgleich: jeder Befund, den das Paket kennt; „Gründlich“; ohne Ordner; die Fehler des Pakets.</li>
 *   <li>Adressen.</li>
 *   <li>Die Folgen: neue Textdateien laden, Medien aus Dateien anlegen, Geändertes auffrischen.</li>
 *   <li>Das Modul am Bildschirm.</li>
 *   <li>Entfernen: Mit der Mediatabelle gehen Zuordnung und Abgleiche; die Dateien löscht der Check selbst.</li>
 * </ol>
 *
 * <p>Im Ordner der Quelle MEDIEN liegen auch andere Dateien. Für F1CHECK sind sie neu – der Check sieht deshalb nur
 * auf die Zeilen seiner eigenen Dateien. Bild: {@code docs/pruefung/f1_check_abgleich.png}. Protokoll:
 * {@code docs/pruefung/f1_check.txt}.</p>
 */
public final class F1Check {

    private static final String PROTOKOLL = "f1_check.txt";
    private static final String T = "F1CHECK";
    private static final String Q = "MEDIEN";
    private static final String E = "ERKLAERVIDEO";

    private final Pruefer p = new Pruefer("MediaDB_Studio · F1 Check – Abgleich mit den Ordnern gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private File ordner;
    private File arbeit;
    private HttpServer server;
    private String basis;
    private Quelle medien;

    public static void main(String[] args) {
        System.exit(new F1Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "F1 Check");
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
            p.gleich("die zwölf Objekte des Abgleichs sind da und gültig", "MDB_ABGLEICH PACKAGE, MDB_ABGLEICH PACKAGE"
                    + " BODY, MDB_ABGLEICHLAUF TABLE, MDB_ABGLEICHLAUF_BI TRIGGER, MDB_ABGLEICHLAUF_SEQ SEQUENCE,"
                    + " MDB_ABGLEICH_ZEILE TABLE, MDB_ABGLEICH_ZEILE_BI TRIGGER, MDB_ABGLEICH_ZEILE_SEQ SEQUENCE,"
                    + " MDB_TABELLE_QUELLE TABLE, MDB_V_ABGLEICH VIEW, MDB_V_ABGLEICH_ZEILE VIEW, MDB_V_TABELLE_QUELLE VIEW", eins("SELECT"
                    + " LISTAGG(object_name || ' ' || object_type, ', ') WITHIN GROUP (ORDER BY NLSSORT(object_name,"
                    + " 'NLS_SORT=BINARY'), object_type) FROM user_objects WHERE status = 'VALID' AND object_type IN ('TABLE', 'VIEW',"
                    + " 'SEQUENCE', 'TRIGGER', 'PACKAGE', 'PACKAGE BODY') AND (object_name LIKE 'MDB\\_ABGLEICH%'"
                    + " ESCAPE '\\' OR object_name IN ('MDB_V_ABGLEICH', 'MDB_V_ABGLEICH_ZEILE', 'MDB_TABELLE_QUELLE',"
                    + " 'MDB_V_TABELLE_QUELLE'))"));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = '" + Q + "'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-f1check-").toFile();
            starteServer();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + E + "'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            String abgleichVorher = eins("SELECT COUNT(*) FROM mdb_abgleichlauf WHERE tabelle <> '" + T + "'");

            if (probedaten) {
                schritt("2 Die Probedaten nach dem Nachtrag: ERKLAERVIDEO", this::probedaten);
            } else {
                p.abschnitt("2 Die Probedaten nach dem Nachtrag: ERKLAERVIDEO");
                p.info("ERKLAERVIDEO ist nicht angelegt – Abschnitt übersprungen.");
            }
            schritt("3 Eine eigene Mediatabelle und ihre Dateien in MEDIEN", this::eigene);
            schritt("4 Der Abgleich", this::abgleich);
            schritt("5 Adressen", this::adressen);
            schritt("6 Die Folgen: laden, anlegen, auffrischen", this::folgen);
            if (GraphicsEnvironment.isHeadless()) {
                p.abschnitt("7 Das Modul am Bildschirm");
                p.info("kein Bildschirm – das Modul wird nicht geprüft");
            } else {
                schritt("7 Das Modul am Bildschirm", this::modul);
            }

            p.abschnitt("8 Entfernen, nichts geblieben");
            aufraeumen(false);
            p.gleich("mit der Mediatabelle sind ihre Zuordnung und ihre Abgleiche gegangen", "0 · 0 · 0", eins("SELECT"
                    + " (SELECT COUNT(*) FROM mdb_tabelle_quelle WHERE tabelle = '" + T + "') || ' · ' || (SELECT"
                    + " COUNT(*) FROM mdb_abgleichlauf WHERE tabelle = '" + T + "') || ' · ' || (SELECT COUNT(*) FROM"
                    + " mdb_abgleich_zeile z WHERE NOT EXISTS (SELECT 1 FROM mdb_abgleichlauf a WHERE a.abgleich_id ="
                    + " z.abgleich_id)) FROM dual"));
            p.gleich("von F1CHECK ist nichts übrig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE"
                    + " 'F1CHECK%' OR object_name LIKE 'DR$F1CHECK%'"));
            File[] reste = ordner.listFiles((d, n) -> n.startsWith("f1check_"));
            p.pruefe("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht", reste != null
                    && reste.length == 0, reste == null ? "Ordner nicht lesbar" : reste.length + " übrig");
            p.gleich("Mediatabellen, Spalten, Objekte und Text-Indizes vorher = nachher", vorher, schnappschuss());
            p.gleich("an den Abgleichen anderer Mediatabellen hat der Lauf nichts geändert", abgleichVorher, eins(
                    "SELECT COUNT(*) FROM mdb_abgleichlauf WHERE tabelle <> '" + T + "'"));
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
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

    /** Ein Server im selben Rechner: {@code /netz.png} liefert ein Bild, {@code /fehlt…} nichts. */
    private void starteServer() throws Exception {
        byte[] png = D1Zugang.png(320, 180, "F1 Check · im Netz");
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

    // ================================================================ 2 Probedaten

    private void probedaten() throws Exception {
        p.gleich("der Nachtrag hat ERKLAERVIDEO jede Quelle zugeordnet, die seine Medien benutzen", "0", eins("SELECT"
                + " COUNT(*) FROM (SELECT text_quelle_id AS q FROM erklaervideo WHERE text_quelle_id IS NOT NULL UNION"
                + " SELECT quelle_id FROM erklaervideo_fassung WHERE quelle_id IS NOT NULL) b WHERE NOT EXISTS (SELECT 1"
                + " FROM mdb_tabelle_quelle z WHERE z.tabelle = '" + E + "' AND z.quelle_id = b.q)"));
        p.info("Quellen von ERKLAERVIDEO: " + verbinde(zeilen("SELECT quelle || ' (' || art || ', ' || mdb_abgleich"
                + ".benutzt(tabelle, quelle) || ' Dateien' || NVL2(letzter_abgleich, ', abgeglichen', '') || ')' FROM"
                + " mdb_v_tabelle_quelle WHERE tabelle = '" + E + "' ORDER BY quelle"), " · "));
        probedateiVonErklaervideo();
        // nur gelesen: Der Check gleicht ERKLAERVIDEO nicht wirklich ab – das tust du im Studio
        try {
            p.info("Verweise von ERKLAERVIDEO, deren Datei die Datenbank nicht findet: " + eins("SELECT COUNT(*) FROM"
                    + " erklaervideo_fassung f JOIN mdb_quelle q ON q.quelle_id = f.quelle_id WHERE f.speicherart ="
                    + " 'BFILE' AND mdb_datei.vorhanden(q.name, f.datei) <> 1") + " · Textdateien: " + eins("SELECT"
                    + " COUNT(*) FROM erklaervideo m JOIN mdb_quelle q ON q.quelle_id = m.text_quelle_id WHERE"
                    + " m.text_datei IS NOT NULL AND mdb_datei.vorhanden(q.name, m.text_datei) <> 1"));
        } catch (SQLException x) {
            p.info("Die Dateien von ERKLAERVIDEO ließen sich nicht prüfen: " + Protokoll.kurz(x));
        }
        for (String[] q : zeilen("SELECT quelle || '|' || pfad FROM mdb_v_tabelle_quelle WHERE tabelle = '" + E
                + "' ORDER BY quelle")) {
            String[] t = q[0].split("\\|", 2);
            List<AbgleichDienst.Datei> l = AbgleichDienst.sichte(t.length > 1 ? t[1] : null);
            p.info("Ordner von " + t[0] + ": " + (l == null ? "vom Studio aus nicht zu sehen" : l.size()
                    + " Einträge, das Studio sieht " + (s.jetzt("derselbe", a -> AbgleichDienst.derselbe(a, t[0], l))
                    ? "denselben Ordner wie die Datenbank" : "andere Dateien als die Datenbank")));
        }
    }

    /**
     * Die Probedatei einer Quelle – in den Videoordnern {@code videos.json} – ist kein neues Medium, sondern ein Hinweis
     * (seit Stand F3-2). Der Abgleich dafür läuft in einer Transaktion, die zurückgerollt wird: Er bleibt nicht stehen.
     */
    private void probedateiVonErklaervideo() throws Exception {
        List<String[]> q = zeilen("SELECT q.name || '|' || q.probedatei FROM mdb_tabelle_quelle z JOIN mdb_quelle q ON"
                + " q.quelle_id = z.quelle_id WHERE z.tabelle = '" + E + "' AND LOWER(q.probedatei) LIKE '%.json' ORDER BY"
                + " q.name");
        if (q.isEmpty()) {
            p.info("Keine Quelle von ERKLAERVIDEO hat eine Probedatei .json – nichts zu prüfen.");
            return;
        }
        String[] t = q.get(0)[0].split("\\|", 2);
        try {
            Long id = abgleichMit(E, t[0], t[1]);
            p.gleich("die Probedatei " + t[1] + " von " + t[0] + " ist kein neues Medium, sondern ein Hinweis (Abgleich"
                    + " zurückgerollt)", "SONSTIGES HINWEIS · 0 neu, 1 Hinweis", eins("SELECT z.was || ' ' || z.befund ||"
                    + " ' · ' || a.neu || ' neu, ' || a.hinweise || ' Hinweis' FROM mdb_abgleich_zeile z JOIN"
                    + " mdb_abgleichlauf a ON a.abgleich_id = z.abgleich_id WHERE z.abgleich_id = ? AND z.datei = ?", id,
                    t[1]));
            p.info("Hinweis: " + eins("SELECT hinweis FROM mdb_abgleich_zeile WHERE abgleich_id = ? AND datei = ?", id,
                    t[1]));
        } finally {
            v.ref.rollback();
        }
    }

    /** Ein Abgleich auf der Vergleichsverbindung, dem nur diese Dateien genannt werden; ohne COMMIT. */
    private Long abgleichMit(String tabelle, String quelle, String... dateien) throws SQLException {
        Long id = Long.valueOf(block("BEGIN ? := mdb_abgleich.beginnen('" + tabelle + "', '" + quelle + "'); END;"));
        for (String d : dateien) {
            tue("BEGIN mdb_abgleich.datei(" + id + ", '" + d + "', 10); END;");
        }
        tue("BEGIN mdb_abgleich.auswerten(" + id + "); END;");
        return id;
    }

    // ================================================================ 3 Eigene Mediatabelle

    private static String text(String kennung, String titel, String... dateien) {
        StringBuilder b = new StringBuilder("KENNUNG: ").append(kennung).append("\nTITEL: ").append(titel).append("\n");
        for (int i = 0; i < dateien.length; i++) {
            b.append(i == 0 ? "DATEI: " : "DATEI_OHNE_STIMME: ").append(dateien[i]).append("\n");
        }
        return b.append("SCHLAGWORTE: Prüfung, Abgleich\n\n== KURZBESCHREIBUNG ==\nWird vom F1Check geschrieben und"
                + " wieder gelöscht.\n").toString();
    }

    private void schreibe(String datei, byte[] inhalt) throws Exception {
        Files.write(new File(ordner, datei).toPath(), inhalt);
    }

    private void schreibe(String datei, String inhalt) throws Exception {
        schreibe(datei, inhalt.getBytes(StandardCharsets.UTF_8));
    }

    private void eigene() throws Exception {
        s.jetzt("entwerfen", a -> {
            TabellenDienst.entwerfen(a, T, "F1 Check", "Wird vom F1Check angelegt und wieder entfernt.");
            return null;
        });
        s.jetzt("anlegen", a -> {
            TabellenDienst.anlegen(a, T);
            return null;
        });
        p.gleich("eine neue Mediatabelle hat noch keine Quelle", "[]", namen(s.jetzt("Quellen",
                a -> AbgleichDienst.zugeordnet(a, T))));

        // drei Medien mit Textdatei, geladen wie immer
        schreibe("f1check_a.avi", D2Medien.avi(320, 180, 25, 25, "F1 Check A"));
        schreibe("f1check_a.txt", text("F1A", "F1 Check A", "f1check_a.avi"));
        schreibe("f1check_b.png", D1Zugang.png(320, 180, "F1 Check B"));
        schreibe("f1check_b.txt", text("F1B", "F1 Check B", "f1check_b.png"));
        schreibe("f1check_w.png", D1Zugang.png(320, 180, "F1 Check W"));
        schreibe("f1check_w.txt", text("F1W", "F1 Check W", "f1check_w.png"));
        List<Zeile> laden = new ArrayList<>();
        for (String d : List.of("f1check_a.txt", "f1check_b.txt", "f1check_w.txt")) {
            laden.add(new Zeile(0, 0, Q, "ORDNER", d, null, "TEXT", "NEU", null, null, null, null, null, null, null));
        }
        Ergebnis e = s.jetzt("laden", a -> AbgleichDienst.ladeTexte(a, T, laden, null));
        p.pruefe("drei Textdateien geladen: drei Medien, jedes mit einem Verweis", e.gut() == 3 && e.fehler().isEmpty()
                && "3 · 3".equals(eins("SELECT (SELECT COUNT(*) FROM f1check) || ' · ' || (SELECT COUNT(*) FROM"
                + " f1check_fassung WHERE speicherart = 'BFILE') FROM dual")), e.toString());
        // dazu eingelagert: ein Plakat, das auch als Datei im Ordner liegt
        byte[] plakat = D1Zugang.png(200, 120, "F1 Check · Plakat");
        File lokal = new File(arbeit, "f1check_plakat.png");
        Files.write(lokal.toPath(), plakat);
        long a1 = Long.parseLong(eins("SELECT medium_id FROM f1check WHERE kennung = 'MEDIEN/F1A'"));
        s.jetzt("einlagern", a -> MedienDienst.fassung(a, T, a1, MedienDienst.Inhalt.einlagern("Plakat", lokal), null));
        schreibe("f1check_plakat.png", plakat);

        List<Quelle> q = s.jetzt("Quellen", a -> AbgleichDienst.zugeordnet(a, T));
        p.gleich("jetzt gehört MEDIEN dazu – zugeordnet aus dem Bestand", "[MEDIEN]", namen(q));
        medien = q.isEmpty() ? null : q.get(0);
        p.gleich("drei Textdateien und drei Verweise liegen dort", "6", eins("SELECT mdb_abgleich.benutzt(?, ?) FROM"
                + " dual", T, Q));

        // und jetzt ändert sich der Ordner
        schreibe("f1check_b.txt", text("F1B", "F1 Check B, geändert", "f1check_b.png"));
        schreibe("f1check_b.png", D1Zugang.png(400, 300, "F1 Check B, größer"));
        byte[] film = Files.readAllBytes(new File(ordner, "f1check_a.avi").toPath());
        film[film.length - 1] ^= 0x55;
        schreibe("f1check_a.avi", film);
        loesche("f1check_w.png");
        schreibe("f1check_c.png", D1Zugang.png(320, 180, "F1 Check C"));
        schreibe("f1check_c.txt", text("F1C", "F1 Check C", "f1check_c.png"));
        schreibe("f1check_f.txt", text("F1F", "F1 Check F", "f1check_f_gibt_es_nicht.png"));
        schreibe("f1check_d.png", D1Zugang.png(320, 180, "F1 Check D"));
        schreibe("f1check_d.jpg", D1Zugang.png(64, 36, "F1 Check D, klein"));
        schreibe("f1check_x.xyz", new byte[] {1, 2, 3});
        schreibe("f1check_leer.txt", "Nur ein Satz, keine Kopfzeilen.\n");
        new File(ordner, "f1check_unter").mkdir();
        p.info("im Ordner geändert: b.txt und b.png neu geschrieben, in a.avi ein Byte gedreht, w.png gelöscht; dazu"
                + " c.txt mit c.png, f.txt mit einer Datei, die fehlt, d.png, d.jpg, x.xyz, leer.txt, ein Unterordner");
    }

    // ================================================================ 4 Abgleich

    /** Die Befunde zu den Dateien des Laufs: Datei → Zeile. */
    private Map<String, Zeile> meine() throws Exception {
        Map<String, Zeile> m = new LinkedHashMap<>();
        for (Zeile z : s.jetzt("Befunde", a -> AbgleichDienst.zeilen(a, T))) {
            if (z.datei() != null && z.datei().startsWith("f1check_")) {
                m.put(z.datei().substring(8), z);
            }
        }
        return m;
    }

    private static String kurz(Map<String, Zeile> m) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Zeile> e : new java.util.TreeMap<>(m).entrySet()) {
            l.add(e.getKey() + " " + e.getValue().befund());
        }
        return String.join(", ", l);
    }

    private void abgleich() throws Exception {
        if (!p.pruefe("das Studio sieht den Ordner der Quelle wie die Datenbank", medien != null && s.jetzt("derselbe",
                a -> AbgleichDienst.derselbe(a, Q, AbgleichDienst.sichte(medien.pfad()))), medien == null ? "keine"
                + " Quelle" : medien.pfad())) {
            return;
        }
        long t0 = System.nanoTime();
        Lauf l = s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, medien, false, null));
        p.pruefe("Abgleich: Art ORDNER, sechs Verweise geprüft, der Lauf ist fertig", "ORDNER".equals(l.art())
                && l.verweise() == 6 && l.ende() != null && l.dateien() != null && l.dateien() >= 12, l.text() + " · mit"
                + " Sichten " + ms(t0) + " ms");
        Map<String, Zeile> m = meine();
        p.gleich("jede Datei des Laufs hat ihren Befund", "a.avi UNVERAENDERT, a.txt UNVERAENDERT, b.png GEAENDERT,"
                + " b.txt GEAENDERT, c.png ZU_TEXT, c.txt NEU, d.jpg NEU, d.png NEU, f.txt NEU, leer.txt HINWEIS,"
                + " plakat.png EINGELAGERT, unter HINWEIS, w.png FEHLT, w.txt UNVERAENDERT, x.xyz HINWEIS", kurz(m));
        Zeile c = m.get("c.txt");
        p.pruefe("die neue Textdatei nennt Kennung und Titel, die sie bekäme; ihre Datei gehört zu ihr", c != null
                && "TEXT".equals(c.was()) && "MEDIEN/F1C".equals(c.kennung()) && "F1 Check C".equals(c.bezeichnung())
                && m.get("c.png") != null && "MEDIEN/F1C".equals(m.get("c.png").kennung()) && !m.get("c.png")
                .waehlbar(), c == null ? "fehlt" : c.kennung() + " · " + c.bezeichnung());
        Zeile f = m.get("f.txt");
        p.pruefe("eine neue Textdatei, deren Datei fehlt, sagt es im Hinweis", f != null && f.hinweis() != null
                && f.hinweis().contains("f1check_f_gibt_es_nicht.png"), f == null ? "fehlt" : f.hinweis());
        Zeile b = m.get("b.png");
        p.pruefe("geänderte Mediendatei: Größe laut Fassung und im Ordner, mit Nummer der Fassung", b != null
                && b.bytesSoll() != null && b.bytesIst() != null && !b.bytesSoll().equals(b.bytesIst())
                && b.fassungId() != null && b.bytesIst() == new File(ordner, "f1check_b.png").length(), b == null
                ? "fehlt" : b.bytesIst() + " statt " + b.bytesSoll() + " · " + b.hinweis());
        Zeile w = m.get("w.png");
        p.pruefe("was fehlt, nennt sein Medium und seine Fassung", w != null && "MEDIEN/F1W".equals(w.kennung())
                && "Original".equals(w.bezeichnung()) && w.mediumId() != null, w == null ? "fehlt" : w.kennung());
        Zeile pl = m.get("plakat.png");
        p.pruefe("was eingelagert vorliegt, nennt die Fassung und ist nicht neu", pl != null && "Plakat".equals(
                pl.bezeichnung()) && pl.fassungId() != null && !pl.waehlbar(), pl == null ? "fehlt" : pl.hinweis());
        p.info("Hinweise: " + m.get("leer.txt").hinweis() + " | " + m.get("unter").hinweis() + " | " + m.get("x.xyz")
                .hinweis());
        p.pruefe("in a.avi ist ein Byte gedreht – an der Größe ist das nicht zu sehen", "UNVERAENDERT".equals(
                m.get("a.avi").befund()), null);

        t0 = System.nanoTime();
        Lauf g = s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, medien, true, null));
        Map<String, Zeile> mg = meine();
        p.pruefe("„Gründlich“ sieht es an der SHA-256", g.gruendlich() && "GEAENDERT".equals(mg.get("a.avi").befund())
                && mg.get("a.avi").hinweis().contains("SHA-256"), mg.get("a.avi").hinweis() + " · " + ms(t0) + " ms");
        p.gleich("die Befunde des vorigen Laufs sind ersetzt, seine Zahlen bleiben", "1 · 2", eins("SELECT (SELECT"
                + " COUNT(DISTINCT z.abgleich_id) FROM mdb_abgleich_zeile z JOIN mdb_abgleichlauf a ON a.abgleich_id ="
                + " z.abgleich_id WHERE a.tabelle = ?) || ' · ' || (SELECT COUNT(*) FROM mdb_abgleichlauf WHERE tabelle = ?)"
                + " FROM dual", T, T));
        p.gleich("die Sicht nennt den jüngsten Lauf je Quelle", String.valueOf(g.id()), eins("SELECT abgleich_id FROM"
                + " mdb_v_abgleich WHERE tabelle = ? AND letzter = 'J'", T));

        // ohne Ordner: nur die Verweise
        long id = Long.parseLong(block("BEGIN ? := mdb_abgleich.beginnen('" + T + "', '" + Q + "', 'VERWEISE'); END;"));
        v.ref.commit();
        p.pruefe("einem Lauf VERWEISE nennt das Studio keine Datei (ORA-20941)", scheitert(20941, () -> tue("BEGIN"
                + " mdb_abgleich.datei(" + id + ", 'x.png', 1); END;")), null);
        tue("BEGIN mdb_abgleich.auswerten(" + id + "); END;");
        v.ref.commit();
        p.gleich("Lauf VERWEISE: sechs geprüft, nichts Neues, kein Ordner gezählt", "VERWEISE · 6 · 0 · –", eins(
                "SELECT art || ' · ' || verweise || ' · ' || neu || ' · ' || NVL(TO_CHAR(dateien), '–') FROM"
                + " mdb_v_abgleich WHERE abgleich_id = ?", id));
        p.pruefe("ein beendeter Lauf lässt sich nicht noch einmal auswerten (ORA-20941), einen unbekannten gibt es"
                + " nicht (ORA-20940)", scheitert(20941, () -> tue("BEGIN mdb_abgleich.auswerten(" + id + "); END;"))
                && scheitert(20940, () -> tue("BEGIN mdb_abgleich.auswerten(-1); END;")), null);
        p.pruefe("eine Art, die es nicht gibt (ORA-20906); eine Quelle, die es nicht gibt (ORA-20901)", scheitert(20906,
                () -> block("BEGIN ? := mdb_abgleich.beginnen('" + T + "', '" + Q + "', 'ALLES'); END;")) && scheitert(
                20901, () -> block("BEGIN ? := mdb_abgleich.beginnen('" + T + "', 'GIBT_ES_NICHT'); END;")), null);
        p.pruefe("MEDIEN lässt sich nicht lösen, solange Medien dort liegen (ORA-20908)", scheitert(20908,
                () -> s.jetzt("lösen", a -> {
                    AbgleichDienst.loesen(a, T, Q);
                    return null;
                })), null);
        s.jetzt("zuordnen", a -> {
            AbgleichDienst.zuordnen(a, T, "STANDBILDER");
            AbgleichDienst.zuordnen(a, T, "STANDBILDER");
            return null;
        });
        String zwei = namen(s.jetzt("Quellen", a -> AbgleichDienst.zugeordnet(a, T)));
        s.jetzt("lösen", a -> {
            AbgleichDienst.loesen(a, T, "STANDBILDER");
            return null;
        });
        p.gleich("eine weitere Quelle zuordnen – zweimal ist kein Fehler – und wieder lösen", "[MEDIEN, STANDBILDER]"
                + " · [MEDIEN]", zwei + " · " + namen(s.jetzt("Quellen", a -> AbgleichDienst.zugeordnet(a, T))));

        // die Probedatei: MEDIEN hat keine, deshalb nur in dieser Transaktion
        String stand = "SELECT (SELECT MAX(abgleich_id) FROM mdb_abgleichlauf WHERE tabelle = '" + T + "') || ' · ' ||"
                + " (SELECT NVL(probedatei, '–') FROM mdb_quelle WHERE name = '" + Q + "') FROM dual";
        String standVorher = eins(stand);
        List<String> probe = new ArrayList<>();
        try {
            for (String d : List.of("F1Check_Index.json", "f1check_probe.png")) {
                tue("UPDATE mdb_quelle SET probedatei = '" + d + "' WHERE name = '" + Q + "'");
                Long lauf = abgleichMit(T, Q, "f1check_index.json", "f1check_neben.json", "f1check_probe.png");
                probe.add(verbinde(zeilen("SELECT SUBSTR(datei, 9) || ' ' || befund FROM mdb_abgleich_zeile WHERE"
                        + " abgleich_id = " + lauf + " AND datei IN ('f1check_index.json', 'f1check_neben.json',"
                        + " 'f1check_probe.png') ORDER BY datei"), ", "));
            }
        } finally {
            v.ref.rollback();
        }
        p.gleich("die Probedatei einer Quelle ist ein Hinweis, wenn sie ein Dokument ist – ohne Rücksicht auf Groß und Klein;"
                + " jedes andere Dokument ist neu, und ein Bild ist es auch als Probedatei", "[index.json HINWEIS, neben.json"
                + " NEU, probe.png NEU, index.json NEU, neben.json NEU, probe.png NEU]", probe.toString());
        p.gleich("davon bleibt nichts: der letzte Abgleich und die Quelle MEDIEN sind wie vorher", standVorher, eins(stand));
    }

    // ================================================================ 5 Adressen

    private void adressen() throws Exception {
        long a1 = Long.parseLong(eins("SELECT medium_id FROM f1check WHERE kennung = 'MEDIEN/F1A'"));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, a1, MedienDienst.Inhalt.adresse("Im Netz", basis
                + "netz.png"), null));
        s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, a1, MedienDienst.Inhalt.adresse("Verschwunden", basis
                + "fehlt.png"), null));
        Lauf l = s.jetzt("Adressen", a -> AbgleichDienst.adressen(a, T, false, null));
        List<String> b = new ArrayList<>();
        for (Zeile z : s.jetzt("Befunde", a -> AbgleichDienst.zeilen(a, T))) {
            if ("ADRESSE".equals(z.was())) {
                b.add(z.bezeichnung() + " " + z.befund());
            }
        }
        java.util.Collections.sort(b);
        p.gleich("zwei Adressen: Eine antwortet, eine ist verschwunden", "[Im Netz UNVERAENDERT, Verschwunden FEHLT]",
                b.toString());
        p.pruefe("der Lauf ADRESSEN zählt für sich; die Befunde des Ordners stehen daneben", "ADRESSEN".equals(l.art())
                && l.verweise() == 2 && l.fehlt() == 1 && !meine().isEmpty(), l.text());
    }

    // ================================================================ 6 Folgen

    private void folgen() throws Exception {
        s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, medien, false, null));
        Map<String, Zeile> m = meine();
        Ergebnis et = s.jetzt("laden", a -> AbgleichDienst.ladeTexte(a, T, List.of(m.get("c.txt"), m.get("f.txt")),
                null));
        p.pruefe("neue Textdateien laden: c.txt wird ein Medium; f.txt scheitert an der Datei, die fehlt – und hält"
                + " c.txt nicht auf", et.gut() == 1 && et.fehler().size() == 1 && et.fehler().get(0).contains(
                "f1check_f.txt") && "1 · 0".equals(eins("SELECT (SELECT COUNT(*) FROM f1check WHERE kennung ="
                + " 'MEDIEN/F1C') || ' · ' || (SELECT COUNT(*) FROM f1check WHERE kennung = 'MEDIEN/F1F') FROM dual")),
                et.toString());
        Ergebnis ed = s.jetzt("anlegen", a -> AbgleichDienst.legeAn(a, T, List.of(m.get("d.jpg"), m.get("d.png")),
                null));
        p.gleich("neue Mediendateien: je Datei ein Medium mit einem Verweis; die zweite gleichen Namens bekommt die"
                + " Endung in die Kennung", "2 · MEDIEN/f1check_d BILD „f1check d“ BFILE f1check_d.jpg J |"
                + " MEDIEN/f1check_d.png BILD „f1check d“ BFILE f1check_d.png J", ed.gut() + " · " + verbinde(zeilen(
                "SELECT m.kennung || ' ' || m.art || ' „' || m.titel || '“ ' || f.speicherart || ' ' || f.datei || ' '"
                + " || f.hauptfassung FROM f1check m JOIN f1check_fassung f ON f.medium_id = m.medium_id WHERE m.kennung"
                + " LIKE 'MEDIEN/f1check\\_d%' ESCAPE '\\' ORDER BY m.kennung"), " | "));
        p.pruefe("der neue Verweis trägt Größe und SHA-256 der Datei", "1".equals(eins("SELECT COUNT(*) FROM"
                + " f1check_fassung f WHERE f.datei = 'f1check_d.png' AND f.bytes = ? AND f.sha256 = mdb_datei.sha256('"
                + Q + "', 'f1check_d.png')", new File(ordner, "f1check_d.png").length())), ed.fehler().toString());
        p.info("Eigenschaften der neuen Verweise: " + verbinde(zeilen("SELECT datei || ' ' || NVL(eig_status,"
                + " '(nicht gelesen)') || ' ' || NVL(eig_format, '–') FROM f1check_fassung_v WHERE datei LIKE"
                + " 'f1check\\_d%' ESCAPE '\\' ORDER BY datei"), " · "));

        String vorher = eins("SELECT bytes || ' ' || sha256 FROM f1check_fassung WHERE datei = 'f1check_b.png'");
        Ergebnis ea = s.jetzt("auffrischen", a -> AbgleichDienst.frischeAuf(a, T, List.of(m.get("b.png")), null));
        String nachher = eins("SELECT bytes || ' ' || sha256 FROM f1check_fassung WHERE datei = 'f1check_b.png'");
        p.pruefe("geänderten Verweis auffrischen: Größe und SHA-256 sind die der Datei", ea.gut() == 1
                && !nachher.equals(vorher) && nachher.equals(new File(ordner, "f1check_b.png").length() + " " + eins(
                "SELECT mdb_datei.sha256('" + Q + "', 'f1check_b.png') FROM dual")), vorher + " → " + nachher);
        Ergebnis eb = s.jetzt("neu laden", a -> AbgleichDienst.ladeTexte(a, T, List.of(m.get("b.txt")), null));
        p.gleich("geänderte Textdatei neu laden: Das Medium trägt den neuen Titel", "1 · F1 Check B, geändert",
                eb.gut() + " · " + eins("SELECT titel FROM f1check WHERE kennung = 'MEDIEN/F1B'"));
        p.pruefe("eine Datei, die es nicht gibt, wird kein Medium (ORA-20904)", scheitert(20904, () -> block("BEGIN"
                + " ? := mdb_abgleich.medium_aus_datei('" + T + "', '" + Q + "', 'f1check_gibt_es_nicht.png'); END;")),
                null);

        Lauf l = s.jetzt("abgleichen", a -> AbgleichDienst.abgleichen(a, T, medien, false, null));
        p.gleich("danach: geladen, angelegt und aufgefrischt ist unverändert; es bleibt, woraus nichts wurde", "a.avi"
                + " UNVERAENDERT, a.txt UNVERAENDERT, b.png UNVERAENDERT, b.txt UNVERAENDERT, c.png UNVERAENDERT, c.txt"
                + " UNVERAENDERT, d.jpg UNVERAENDERT, d.png UNVERAENDERT, f.txt NEU, leer.txt HINWEIS, plakat.png"
                + " EINGELAGERT, unter HINWEIS, w.png FEHLT, w.txt UNVERAENDERT, x.xyz HINWEIS", kurz(meine()));
        p.info(l.text());
        p.info("a.avi gilt wieder als unverändert: Die Größe stimmt, und nur „Gründlich“ sieht auf den Inhalt.");
    }

    // ================================================================ 7 Modul

    private void modul() throws Exception {
        Melder melder = C1SmokeTest.melder(p);
        JFrame[] fenster = new JFrame[1];
        Modul m = F1Zugang.neu(s, fenster, 1600, 900);
        try {
            F1Zugang.waehleTabelle(m, T);
            p.pruefe("das Modul zeigt F1CHECK mit seiner Quelle und den Befunden des letzten Abgleichs", T.equals(
                    F1Zugang.tabelle(m)) && F1Zugang.quellen(m).toString().contains("MEDIEN · schreibbar")
                    && F1Zugang.zeile(m, "f1check_w.png") != null, F1Zugang.unterzeile(m) + " · " + F1Zugang.pillen(m));
            F1Zugang.druecke(m, "abgleichen");
            p.pruefe("„Abgleichen“ im Modul: Die Meldung nennt den Lauf, die Pillen zählen", F1Zugang.meldung(m)
                    .startsWith("MEDIEN: ") && F1Zugang.pillen(m).contains("Fehlt 2"), F1Zugang.meldung(m) + " · "
                    + F1Zugang.pillen(m));
            p.gleich("die Zeile, die fehlt", "| Fehlt | f1check_w.png | Mediendatei | MEDIEN/F1W · Original", F1Zugang
                    .zeile(m, "f1check_w.png").replaceAll(" \\| [^|]*$", ""));
            F1Zugang.filter(m, "FEHLT");
            D2Ansicht.bild(fenster[0].getRootPane(), "f1_check_abgleich.png", melder);
            F1Zugang.filter(m, "#ALLE");
            p.gleich("niedriges Fenster (1426 × 640): Kein Schalter ist abgeschnitten, keiner liegt über Tabelle oder"
                    + " Pillen", "[]", F1Zugang.auslegung(m, fenster[0], 1426, 640).toString());
        } finally {
            F1Zugang.schliessen(m, fenster[0]);
        }
    }

    // ================================================================ Helfer

    private static String namen(List<Quelle> l) {
        List<String> n = new ArrayList<>();
        for (Quelle q : l) {
            n.add(q.name());
        }
        return n.toString();
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private boolean scheitert(int code, Schritt lauf) {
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
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("f1check_"));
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

    /** Löscht eine Datei oder einen leeren Unterordner im Ordner der Quelle MEDIEN – gehört sie dem Datenbankdienst, löscht er sie. */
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
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) FROM dual");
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
