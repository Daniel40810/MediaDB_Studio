package com.dan.mediadbstudio;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stufe A1 – Schema MEDIADB, Katalog der Quellen: Prüfung gegen die echte Datenbank, als MEDIADB.
 *
 * <ol>
 *   <li>Verbindung: angemeldet als MEDIADB, ohne DBA-Rolle.</li>
 *   <li>Schema: Version, Tablespace, alle Objekte aus A1 da und gültig (spätere Stufen
 *       bringen weitere mit).</li>
 *   <li>Rechte: Systemrechte, CTXAPP, Kontingent, DBMS_CRYPTO, ORDX.</li>
 *   <li>Katalog: die sechs Quellen mit Verzeichnisobjekt, Art, Rechten und Ordner; die
 *       Prüfbedingungen und der Trigger der Tabelle.</li>
 *   <li>Quellen lesen: Zustand, Probedatei, Länge, SHA-256 und Text je Videoordner – gegen
 *       die Dateien auf der Platte und gegen {@code videos.json}.</li>
 *   <li>Quelle MEDIEN: Schreibprobe, danach liegt keine Probedatei mehr im Ordner.</li>
 *   <li>Fehlerfälle: die Meldungen ORA-20901 bis ORA-20907; austragen und eintragen.</li>
 *   <li>Nichts verändert: Katalog vorher und nachher gleich, am Ende ROLLBACK.</li>
 * </ol>
 *
 * <p>Seit A3 gehört die Quelle STANDBILDER dazu (Ordner {@code medien/standbilder}). Sind die
 * Probedaten geladen, verweisen Medien auf die Videoordner – der Check prüft dann auch, dass sich
 * eine solche Quelle nicht austragen lässt (ORA-20908).</p>
 *
 * <p>Der Lauf ändert nichts Bleibendes: Schritt 6 legt über die Datenbank eine Probedatei im
 * Ordner {@code medien} an und löscht sie wieder; alles andere endet mit ROLLBACK.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), anmelden als MEDIADB.
 * Protokoll: {@code docs/pruefung/a1_check.txt}.</p>
 */
public final class A1Check {

    private static final String PROTOKOLL = "a1_check.txt";

    /** Eine erwartete Quelle des Katalogs. */
    private record Quelle(String name, String titel, String verzeichnis, String art, String probedatei,
            String rechte, String ordner) {
    }

    private static final List<Quelle> QUELLEN = Arrays.asList(
            new Quelle("VIDEOS_ORD", "Erklärvideos ORD_Studio", "MEDIADB_VIDEOS_ORD", "LESEN", "videos.json",
                    "READ", "../ORD_Studio/docs/videos"),
            new Quelle("VIDEOS_CTX", "Erklärvideos CTX Studio", "MEDIADB_VIDEOS_CTX", "LESEN", "videos.json",
                    "READ", "../CTX_Studio/docs/videos"),
            new Quelle("VIDEOS_GEOTIFF", "Erklärvideos GeoTIFF Studio", "MEDIADB_VIDEOS_GEOTIFF", "LESEN",
                    "videos.json", "READ", "../GeoTiffReader/docs/videos"),
            new Quelle("VIDEOS_ORADEV", "Erklärvideos Oracle_Developer", "MEDIADB_VIDEOS_ORADEV", "LESEN",
                    "videos.json", "READ", "../Oracle_Developer/docs/videos"),
            new Quelle("MEDIEN", "Eigene Medien von MediaDB_Studio", "MEDIADB_MEDIEN", "SCHREIBEN", null,
                    "READ, WRITE", "medien"),
            new Quelle("STANDBILDER", "Standbilder der Erklärvideos", "MEDIADB_STANDBILDER", "LESEN",
                    "e01_ctx_rundgang.jpg", "READ", "medien/standbilder"));

    /** Was A1 im Schema anlegt: Name → Objektarten. */
    private static final Map<String, List<String>> OBJEKTE = new LinkedHashMap<>();

    static {
        OBJEKTE.put("MDB_QUELLE", Arrays.asList("TABLE"));
        OBJEKTE.put("MDB_QUELLE_SEQ", Arrays.asList("SEQUENCE"));
        OBJEKTE.put("MDB_QUELLE_BIU", Arrays.asList("TRIGGER"));
        OBJEKTE.put("MDB_V_QUELLE", Arrays.asList("VIEW"));
        OBJEKTE.put("MDB_INFO", Arrays.asList("PACKAGE", "PACKAGE BODY"));
        OBJEKTE.put("MDB_FEHLER", Arrays.asList("PACKAGE"));
        OBJEKTE.put("MDB_QUELLEN", Arrays.asList("PACKAGE", "PACKAGE BODY"));
        OBJEKTE.put("MDB_DATEI", Arrays.asList("PACKAGE", "PACKAGE BODY"));
    }

    private final Pruefer p = new Pruefer("MediaDB_Studio · A1 Check – Schema MEDIADB, Katalog der Quellen");
    private Connection c;

    public static void main(String[] args) {
        System.exit(new A1Check().laufen());
    }

    int laufen() {
        try {
            c = Anmeldung.verbinden(p, "MediaDB_Studio · A1 Check", "mediadb", "MEDIADB",
                    "Anmelden als MEDIADB. Der Lauf endet mit ROLLBACK; die Schreibprobe im Ordner<br>"
                            + "medien legt eine Probedatei an und löscht sie wieder.");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (c == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        try {
            c.setAutoCommit(false);
            schritt("1 Verbindung", this::verbindung);
            String vorher = schnappschuss();
            schritt("2 Schema", this::schema);
            schritt("3 Rechte", this::rechte);
            schritt("4 Katalog der Quellen", this::katalog);
            schritt("5 Quellen lesen", this::lesen);
            schritt("6 Quelle MEDIEN: Schreibprobe", this::schreiben);
            schritt("7 Fehlerfälle", this::fehlerfaelle);
            p.abschnitt("8 Nichts verändert");
            c.rollback();
            p.gleich("Katalog vorher = nachher", vorher, schnappschuss());
            p.info("ROLLBACK ausgeführt");
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                c.rollback();
                c.close();
            } catch (SQLException ignoriert) {
                // Verbindung ist ohnehin weg
            }
        }
        return p.ende(PROTOKOLL);
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt s) {
        p.abschnitt(titel);
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // weiter mit dem nächsten Schritt
            }
        }
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT COUNT(*) || ' Quellen: ' || LISTAGG(name || '/' || verzeichnis || '/' || art, ', ')"
                + " WITHIN GROUP (ORDER BY quelle_id) FROM mdb_quelle");
    }

    // ================================================================ 1 Verbindung

    private void verbindung() throws SQLException {
        p.gleich("angemeldet als MEDIADB", "MEDIADB", eins("SELECT USER FROM dual"));
        p.gleich("ohne DBA-Rolle", "0", eins("SELECT COUNT(*) FROM session_roles WHERE role = 'DBA'"));
        p.info("Container " + eins("SELECT SYS_CONTEXT('USERENV','CON_NAME') FROM dual"));
        DatabaseMetaData md = c.getMetaData();
        p.info(md.getDatabaseProductVersion().replace('\n', ' '));
        p.info("JDBC " + md.getDriverName() + " " + md.getDriverVersion());
    }

    // ================================================================ 2 Schema

    private void schema() throws SQLException {
        standAktuell();
        String[] v = zeilen("SELECT mdb_info.version, mdb_info.stufe, mdb_info.teilstufe FROM dual").get(0);
        p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, v[0]);
        p.info("Stufe " + v[1] + ", Teilstufe " + v[2] + " (A1 ist darin enthalten)");
        p.gleich("Tablespace von MEDIADB", "MEDIADB_DATA", eins("SELECT default_tablespace FROM user_users"));

        Map<String, String> da = new LinkedHashMap<>();
        for (String[] r : zeilen("SELECT object_name, object_type, status FROM user_objects"
                + " WHERE object_type <> 'INDEX' ORDER BY object_name, object_type")) {
            da.put(r[0] + " (" + r[1] + ")", r[2]);
        }
        List<String> fehlt = new ArrayList<>();
        List<String> ungueltig = new ArrayList<>();
        int erwartet = 0;
        for (Map.Entry<String, List<String>> e : OBJEKTE.entrySet()) {
            for (String art : e.getValue()) {
                erwartet++;
                String status = da.remove(e.getKey() + " (" + art + ")");
                if (status == null) {
                    fehlt.add(e.getKey() + " (" + art + ")");
                } else if (!"VALID".equals(status)) {
                    ungueltig.add(e.getKey() + " (" + art + ")");
                }
            }
        }
        p.pruefe("alle " + erwartet + " Objekte von A1 sind da", fehlt.isEmpty(),
                fehlt.isEmpty() ? String.join(", ", OBJEKTE.keySet()) : "es fehlen " + fehlt);
        p.pruefe("alle Objekte sind gültig", ungueltig.isEmpty(), ungueltig.isEmpty() ? null : "ungültig: " + ungueltig);
        for (String[] r : zeilen("SELECT name, type, line, text FROM user_errors ORDER BY name, type, sequence")) {
            p.info("    " + r[0] + " (" + r[1] + ") Zeile " + r[2] + ": " + r[3].trim());
        }
        if (!da.isEmpty()) {
            p.info("darüber hinaus im Schema: " + da.keySet());
        }
    }

    // ================================================================ 3 Rechte

    private void rechte() throws SQLException {
        List<String> rechte = new ArrayList<>();
        for (String[] r : zeilen("SELECT privilege FROM session_privs ORDER BY privilege")) {
            rechte.add(r[0]);
        }
        List<String> noetig = Arrays.asList("CREATE SESSION", "CREATE TABLE", "CREATE VIEW", "CREATE SEQUENCE",
                "CREATE TRIGGER", "CREATE PROCEDURE", "CREATE TYPE");
        List<String> fehlt = new ArrayList<>(noetig);
        fehlt.removeAll(rechte);
        p.pruefe("Systemrechte für Tabellen, Sichten, Sequenzen, Trigger, Pakete, Typen", fehlt.isEmpty(),
                fehlt.isEmpty() ? rechte.size() + " Rechte in der Sitzung" : "es fehlen " + fehlt);
        p.gleich("Rolle CTXAPP (Oracle Text, Stufe E)", "1",
                eins("SELECT COUNT(*) FROM session_roles WHERE role = 'CTXAPP'"));
        p.gleich("Kontingent auf MEDIADB_DATA unbegrenzt", "-1",
                eins("SELECT MAX(max_bytes) FROM user_ts_quotas WHERE tablespace_name = 'MEDIADB_DATA'"));
        p.gleich("EXECUTE auf DBMS_CRYPTO direkt erteilt", "1", eins("SELECT COUNT(*) FROM user_tab_privs"
                + " WHERE table_name = 'DBMS_CRYPTO' AND privilege = 'EXECUTE' AND grantee = 'MEDIADB'"));
        String ordx = null;
        try {
            ordx = eins("SELECT ordx.ordx_info.version FROM dual");
        } catch (SQLException x) {
            p.info("ORDX: " + kurz(x));
        }
        p.pruefe("ORDX für MEDIADB aufrufbar (Entscheidung 10)", ordx != null, ordx == null ? null : "ORDX " + ordx);
        p.info("Rechte auf ORDX: " + eins("SELECT COUNT(*) FROM user_tab_privs WHERE owner = 'ORDX'"
                + " AND grantee = 'MEDIADB'") + " (ORD_DEMO hat 12; als SYSTEM installiert fehlt SELECT auf ORDX_FORMATE)");
    }

    // ================================================================ 4 Katalog

    private void katalog() throws Exception {
        Map<String, String[]> da = new LinkedHashMap<>();
        for (String[] r : zeilen("SELECT name, titel, verzeichnis, art, probedatei, rechte, pfad FROM mdb_v_quelle"
                + " ORDER BY quelle_id")) {
            da.put(r[0], r);
        }
        p.gleich("Quellen im Katalog", QUELLEN.size(), da.size());
        for (Quelle q : QUELLEN) {
            String[] r = da.get(q.name());
            if (r == null) {
                p.pruefe(q.name() + " eingetragen", false, "fehlt");
                continue;
            }
            String soll = q.titel() + " · " + q.verzeichnis() + " · " + q.art() + " · " + q.probedatei() + " · "
                    + q.rechte();
            String ist = r[1] + " · " + r[2] + " · " + r[3] + " · " + r[4] + " · " + r[5];
            p.gleich(q.name() + ": Titel, Verzeichnisobjekt, Art, Probedatei, Rechte", soll, ist);
            File ordner = new File(q.ordner()).getCanonicalFile();
            p.pruefe(q.name() + ": Ordner des Verzeichnisobjekts ist der im Projekt",
                    ordner.isDirectory() && ordner.getPath().equalsIgnoreCase(r[6]),
                    r[6] + (ordner.isDirectory() ? "" : " – hier fehlt " + ordner));
        }

        p.pruefe("Art außer LESEN und SCHREIBEN wird abgelehnt (Prüfbedingung)", scheitert(2290,
                "INSERT INTO mdb_quelle (name, titel, verzeichnis, art) VALUES ('A1CHECK', 't', 'A1CHECK_DIR', 'KOPIEREN')"),
                letzte);
        p.pruefe("Name in Kleinbuchstaben wird abgelehnt (Prüfbedingung, auch bei deutscher Sortierung)", scheitert(2290,
                "INSERT INTO mdb_quelle (name, titel, verzeichnis) VALUES ('bcheck', 't', 'A1CHECK_DIR')"), letzte);
        p.pruefe("derselbe Name zweimal wird abgelehnt (eindeutig)", scheitert(1,
                "INSERT INTO mdb_quelle (name, titel, verzeichnis) VALUES ('MEDIEN', 't', 'A1CHECK_DIR')"), letzte);
        aendere("INSERT INTO mdb_quelle (name, titel, verzeichnis) VALUES ('A1CHECK', 't', 'A1CHECK_DIR')");
        String[] neu = zeilen("SELECT quelle_id, art, TO_CHAR(angelegt_am, 'YYYY'), geaendert_am FROM mdb_quelle"
                + " WHERE name = 'A1CHECK'").get(0);
        p.pruefe("Trigger vergibt den Schlüssel, Vorgaben greifen (Art LESEN, angelegt_am)",
                neu[0] != null && "LESEN".equals(neu[1]) && neu[2] != null && neu[3] == null, "quelle_id " + neu[0]);
        aendere("UPDATE mdb_quelle SET titel = 'u' WHERE name = 'A1CHECK'");
        p.pruefe("Trigger setzt geaendert_am beim Ändern",
                eins("SELECT geaendert_am FROM mdb_quelle WHERE name = 'A1CHECK'") != null, null);
        c.rollback();
    }

    // ================================================================ 5 Quellen lesen

    private void lesen() throws Exception {
        for (Quelle q : QUELLEN) {
            if (!"LESEN".equals(q.art())) {
                continue;
            }
            String[] z = zeilen("SELECT mdb_quellen.zustand(?), mdb_quellen.hinweis(?) FROM dual", q.name(), q.name())
                    .get(0);
            if (!p.pruefe(q.name() + ": Zustand OK", "OK".equals(z[0]), "OK".equals(z[0]) ? z[1] : z[0] + " – " + z[1])) {
                continue;
            }
            File ordner = new File(q.ordner()).getCanonicalFile();
            File probe = new File(ordner, q.probedatei());
            p.pruefe(q.name() + ": " + q.probedatei() + " vorhanden, Länge wie auf der Platte",
                    "1".equals(eins("SELECT mdb_datei.vorhanden(?, ?) FROM dual", q.name(), q.probedatei()))
                            && String.valueOf(probe.length()).equals(
                                    eins("SELECT mdb_datei.laenge(?, ?) FROM dual", q.name(), q.probedatei())),
                    probe.length() + " Bytes");
            p.gleich(q.name() + ": eine Datei, die es nicht gibt, ist nicht vorhanden", "0",
                    eins("SELECT mdb_datei.vorhanden(?, 'gibt_es_nicht.txt') FROM dual", q.name()));
            if (!"videos.json".equals(q.probedatei())) {
                // kein Videoordner: SHA-256 gegen die Datei, ohne Text und ohne videos.json
                String hierBild;
                try (InputStream in = new FileInputStream(probe)) {
                    hierBild = sha(in);
                }
                p.gleich(q.name() + ": SHA-256 der Probedatei aus der Datenbank = Datei", hierBild,
                        eins("SELECT mdb_datei.sha256(?, ?) FROM dual", q.name(), q.probedatei()));
                continue;
            }

            File[] texte = ordner.listFiles((d, n) -> n.endsWith(".txt"));
            if (texte == null || texte.length == 0) {
                p.pruefe(q.name() + ": Textdatei im Ordner", false, ordner.getPath());
                continue;
            }
            Arrays.sort(texte);
            File text = texte[0];
            String hier;
            try (InputStream in = new FileInputStream(text)) {
                hier = sha(in);
            }
            String dort = eins("SELECT mdb_datei.sha256(?, ?) FROM dual", q.name(), text.getName());
            String json = new String(Files.readAllBytes(probe.toPath()), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("\"datei\"\\s*:\\s*\"" + Pattern.quote(text.getName())
                    + "\".*?\"sha256\"\\s*:\\s*\"([0-9a-f]{64})\"", Pattern.DOTALL).matcher(json);
            String soll = m.find() ? m.group(1) : "(nicht in videos.json)";
            p.pruefe(q.name() + ": SHA-256 aus der Datenbank = Datei = videos.json",
                    hier.equals(dort) && hier.equals(soll), text.getName() + " · " + String.valueOf(dort)
                            + (hier.equals(dort) && hier.equals(soll) ? "" : " · Datei " + hier + " · videos.json " + soll));

            String inhalt = new String(Files.readAllBytes(text.toPath()), StandardCharsets.UTF_8);
            String geladen = null;
            try (PreparedStatement ps = c.prepareStatement("SELECT mdb_datei.text(?, ?) FROM dual")) {
                ps.setString(1, q.name());
                ps.setString(2, text.getName());
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    Clob k = rs.getClob(1);
                    if (k != null) {
                        geladen = k.getSubString(1, (int) k.length());
                        k.free();
                    }
                }
            }
            p.pruefe(q.name() + ": Text aus der Datenbank Zeichen für Zeichen wie die Datei", inhalt.equals(geladen),
                    geladen == null ? "leer" : geladen.length() + " Zeichen");
        }
    }

    // ================================================================ 6 Schreibprobe

    private void schreiben() throws Exception {
        File ordner = new File("medien").getCanonicalFile();
        if (!p.pruefe("Ordner medien im Projekt vorhanden", ordner.isDirectory(), ordner.getPath())) {
            return;
        }
        String[] z = zeilen("SELECT mdb_quellen.zustand('MEDIEN'), mdb_quellen.hinweis('MEDIEN') FROM dual").get(0);
        p.pruefe("MEDIEN: Zustand OK – die Datenbank schreibt, liest zurück und löscht", "OK".equals(z[0]),
                "OK".equals(z[0]) ? z[1] : z[0] + " – " + z[1]);
        if (!"OK".equals(z[0])) {
            p.info("Abhilfe: tools\\rechte_medienordner.cmd einmal ausführen, dann diesen Check wiederholen");
        }
        String[] reste = ordner.list((d, n) -> n.startsWith("mdb_probe_"));
        p.pruefe("keine Probedatei bleibt im Ordner liegen", reste != null && reste.length == 0,
                reste == null ? "Ordner nicht lesbar" : Arrays.toString(reste));
    }

    // ================================================================ 7 Fehlerfälle

    private void fehlerfaelle() throws Exception {
        p.pruefe("unbekannte Quelle: ORA-20901", scheitert(20901, "SELECT mdb_quellen.zustand('GIBTSNICHT') FROM dual"),
                letzte);
        p.pruefe("Datei fehlt: ORA-20904",
                scheitert(20904, "SELECT mdb_datei.sha256('VIDEOS_ORD', 'gibt_es_nicht.txt') FROM dual"), letzte);
        p.pruefe("Dateiname mit Ordneranteil: ORA-20906",
                scheitert(20906, "SELECT mdb_datei.vorhanden('VIDEOS_ORD', '..\\videos.json') FROM dual"), letzte);
        p.pruefe("eintragen mit ungültigem Namen: ORA-20906",
                scheitert(20906, "BEGIN mdb_quellen.eintragen('1falsch', 't', 'MEDIADB_MEDIEN'); END;"), letzte);
        p.pruefe("eintragen mit unbekannter Art: ORA-20906",
                scheitert(20906, "BEGIN mdb_quellen.eintragen('A1CHECK', 't', 'MEDIADB_MEDIEN', 'KOPIEREN'); END;"),
                letzte);
        p.pruefe("eintragen ohne Verzeichnisobjekt: ORA-20902",
                scheitert(20902, "BEGIN mdb_quellen.eintragen('A1CHECK', 't', 'GIBT_ES_NICHT_DIR'); END;"), letzte);
        p.pruefe("eintragen als SCHREIBEN ohne WRITE: ORA-20902", scheitert(20902,
                "BEGIN mdb_quellen.eintragen('A1CHECK', 't', 'MEDIADB_VIDEOS_ORD', 'SCHREIBEN'); END;"), letzte);
        p.pruefe("eintragen, was schon eingetragen ist: ORA-20907",
                scheitert(20907, "BEGIN mdb_quellen.eintragen('MEDIEN', 't', 'MEDIADB_MEDIEN', 'SCHREIBEN'); END;"),
                letzte);
        p.pruefe("austragen einer unbekannten Quelle: ORA-20901",
                scheitert(20901, "BEGIN mdb_quellen.austragen('GIBTSNICHT'); END;"), letzte);

        // seit A3 mit STANDBILDER: auf die Videoordner verweisen die Probedaten, auf diese Quelle nichts
        aendere("BEGIN mdb_quellen.austragen('standbilder'); END;");
        p.gleich("austragen (auch klein geschrieben): eine Quelle weniger", String.valueOf(QUELLEN.size() - 1),
                eins("SELECT COUNT(*) FROM mdb_quelle"));
        aendere("BEGIN mdb_quellen.eintragen('standbilder', 'wieder da', 'mediadb_standbilder', 'lesen',"
                + " 'e01_ctx_rundgang.jpg'); END;");
        p.gleich("eintragen: wieder da, Name und Verzeichnisobjekt groß geschrieben, Zustand OK",
                "STANDBILDER · MEDIADB_STANDBILDER · LESEN · OK",
                eins("SELECT name || ' · ' || verzeichnis || ' · ' || art || ' · ' || mdb_quellen.zustand(name)"
                        + " FROM mdb_quelle WHERE titel = 'wieder da'"));
        c.rollback();

        String medien;
        try {
            medien = eins("SELECT COUNT(*) FROM erklaervideo");
        } catch (SQLException x) {
            medien = null;
        }
        if (medien == null || "0".equals(medien)) {
            p.info("Probedaten noch nicht geladen – der Fall ORA-20908 (Quelle in Benutzung) entfällt");
        } else {
            p.pruefe("austragen einer Quelle, auf die Medien verweisen: ORA-20908",
                    scheitert(20908, "BEGIN mdb_quellen.austragen('VIDEOS_ORD'); END;"), letzte);
            c.rollback();
        }
    }

    // ================================================================ Hilfen

    /** Vergleicht den Stand der Datenbank mit dem der Skripte; {@code false}, wenn install.sql neu laufen muss. */
    private boolean standAktuell() {
        String stand;
        try {
            stand = eins("SELECT mdb_info.stand FROM dual");
        } catch (SQLException x) {
            stand = "älter (kennt noch keinen Stand)";
        }
        boolean ok = p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand);
        if (!ok) {
            p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als SYSTEM @db/install.sql ausführen"
                    + " und den Check wiederholen.");
        }
        return ok;
    }

    /** Meldung des zuletzt erwarteten Fehlers, für das Protokoll. */
    private String letzte;

    /** Führt eine Anweisung aus, die mit dem genannten ORA-Fehler scheitern soll. */
    private boolean scheitert(int code, String sql) {
        letzte = "lief ohne Fehler durch";
        try {
            if (sql.startsWith("BEGIN")) {
                try (CallableStatement cs = c.prepareCall(sql)) {
                    cs.execute();
                }
            } else if (sql.startsWith("SELECT")) {
                zeilen(sql);
            } else {
                aendere(sql);
            }
            return false;
        } catch (SQLException x) {
            letzte = kurz(x);
            return x.getErrorCode() == code;
        }
    }

    private void aendere(String sql) throws SQLException {
        try (CallableStatement cs = c.prepareCall(sql)) {
            cs.execute();
        }
    }

    private List<String[]> zeilen(String sql, Object... werte) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                ps.setObject(i + 1, werte[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                List<String[]> aus = new ArrayList<>();
                while (rs.next()) {
                    String[] z = new String[n];
                    for (int i = 0; i < n; i++) {
                        z[i] = rs.getString(i + 1);
                    }
                    aus.add(z);
                }
                return aus;
            }
        }
    }

    private String eins(String sql, Object... werte) throws SQLException {
        List<String[]> z = zeilen(sql, werte);
        return z.isEmpty() ? null : z.get(0)[0];
    }

    /** Eine Oracle-Meldung in einer Zeile: ohne Aufrufkette und ohne Verweis auf die Hilfe. */
    private static String kurz(SQLException x) {
        StringBuilder s = new StringBuilder();
        for (String z : String.valueOf(x.getMessage()).split("\\R")) {
            String t = z.trim();
            if (!t.isEmpty() && !t.startsWith("ORA-06512") && !t.startsWith("https://")) {
                s.append(s.length() == 0 ? "" : " – ").append(t);
            }
        }
        return s.toString();
    }

    private static String sha(InputStream in) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] puffer = new byte[256 * 1024];
        int n;
        while ((n = in.read(puffer)) > 0) {
            md.update(puffer, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : md.digest()) {
            s.append(String.format(Locale.ROOT, "%02x", x & 0xFF));
        }
        return s.toString();
    }
}
