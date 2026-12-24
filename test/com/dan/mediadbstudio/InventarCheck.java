package com.dan.mediadbstudio;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.BufferedReader;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import oracle.jdbc.OracleBfile;
import oracle.jdbc.OracleResultSet;

/**
 * Stufe 0 – Inventar: Was findet MediaDB_Studio in der Datenbank und auf diesem Rechner vor?
 *
 * <ol>
 *   <li>Verbindung: Version, Zeichensatz, Parameter; läuft die Datenbank auf diesem Rechner?</li>
 *   <li>Schema und Speicher: Ist MEDIADB frei? Tablespaces und ihr Platz.</li>
 *   <li>Verzeichnisobjekte, die schon in die NetBeans-Projekte zeigen.</li>
 *   <li>BFILE: Liest der Datenbankdienst die vier Videoordner? Text als CLOB, Film als Strom
 *       und als BLOB – jeweils gegen die Datei auf der Platte.</li>
 *   <li>ORDX und ORDSYS: Stand, Pakete, wer darf was.</li>
 *   <li>Oracle Text: Stand, Rolle CTXAPP, vorhandene Indizes.</li>
 *   <li>Hilfspakete: UTL_FILE, DBMS_CRYPTO, DBMS_LOB, UTL_HTTP.</li>
 *   <li>Wiedergabe auf diesem Rechner: VLC, vlcj, JavaFX.</li>
 *   <li>Nichts verändert.</li>
 * </ol>
 *
 * <p>Der Lauf liest nur – mit einer Ausnahme: Für Schritt 4 legt er das Verzeichnisobjekt
 * {@code MEDIADB_INV_TMP} an und löscht es am Ende wieder. Dafür und für die DBA_-Sichten
 * braucht er einen Benutzer mit DBA-Rolle (SYSTEM). Ohne DBA-Rolle läuft er weiter und
 * meldet, was er nicht sehen konnte.</p>
 *
 * <p>Liest die Datenbank einen Videoordner nicht, folgt Schritt 4b (Ursachenprobe): Konto des
 * Datenbankdienstes, Rechte an den Ordnern, Merkmale des Pfads und dieselbe Probe an
 * Vergleichsordnern. Dafür entstehen zwei kleine Probeordner (Temp-Ordner und {@code build/}),
 * die er wieder löscht.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Ein Dialog fragt Verbindung,
 * Benutzer und Passwort; Verbindung und Benutzer merkt er sich in
 * {@code ~/.mediadbstudio/pruefung.properties}, das Passwort nie. Vorgaben:
 * {@code -Dmediadb.url=…}, {@code -Dmediadb.benutzer=…}.
 * Protokoll: {@code docs/pruefung/0_check.txt}.</p>
 */
public final class InventarCheck {

    private static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";
    private static final String PROTOKOLL = "0_check.txt";
    private static final String VERZEICHNIS = "MEDIADB_INV_TMP";
    private static final String[] PROJEKTE = {"ORD_Studio", "CTX_Studio", "GeoTiffReader", "Oracle_Developer"};

    private final Pruefer p = new Pruefer("MediaDB_Studio · Stufe 0 – Inventar");
    private Connection c;
    private boolean dba;
    private boolean serverHier;
    /** Videoordner, die die Datenbank in Schritt 4 nicht lesen konnte – Anlass für die Ursachenprobe 4b. */
    private final List<File> ohneZugriff = new ArrayList<>();

    public static void main(String[] args) {
        System.exit(new InventarCheck().laufen());
    }

    int laufen() {
        try {
            c = verbinden();
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
        }
        if (c == null) {
            p.info("keine Verbindung – es läuft nur Schritt 8 (dieser Rechner)");
            schritt("8 Wiedergabe auf diesem Rechner", this::wiedergabe);
            return p.ende(PROTOKOLL);
        }
        try {
            c.setAutoCommit(false);
            schritt("1 Verbindung", this::verbindung);
            String vorher = schnappschuss();
            schritt("2 Schema und Speicher", this::schema);
            schritt("3 Verzeichnisobjekte", this::verzeichnisse);
            schritt("4 BFILE: Liest der Datenbankdienst die Videoordner?", this::bfile);
            if (!ohneZugriff.isEmpty()) {
                schritt("4b Ursachenprobe: Warum liest er sie nicht?", this::ursache);
            }
            schritt("5 ORDX und ORDSYS", this::ordx);
            schritt("6 Oracle Text", this::text);
            schritt("7 Hilfspakete", this::hilfspakete);
            schritt("8 Wiedergabe auf diesem Rechner", this::wiedergabe);
            p.abschnitt("9 Nichts verändert");
            p.gleich("Probe-Verzeichnis " + VERZEICHNIS + " ist wieder weg", "0",
                    eins("SELECT COUNT(*) FROM " + (dba ? "dba" : "all") + "_directories WHERE directory_name = ?", VERZEICHNIS));
            p.gleich("Zählung vorher = nachher (Verzeichnisse, Benutzer, Tablespaces)", vorher, schnappschuss());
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
        long t0 = System.nanoTime();
        try {
            s.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        if (ms >= 2000) {
            p.info("Dauer des Schritts: " + ms + " ms");
        }
    }

    /** Eine Auskunft, die fehlen darf: Scheitert sie, steht das als Hinweis im Protokoll. */
    private void versuche(String was, Schritt s) {
        try {
            s.laufen();
        } catch (Throwable t) {
            p.info(was + ": nicht lesbar – " + String.valueOf(t.getMessage()).trim());
        }
    }

    // ================================================================ 1 Verbindung

    private void verbindung() throws Exception {
        String[] z = zeilen("SELECT USER, SYS_CONTEXT('USERENV','CON_NAME'), SYS_CONTEXT('USERENV','DB_NAME'),"
                + " SYS_CONTEXT('USERENV','SERVER_HOST'), SYS_CONTEXT('USERENV','ISDBA') FROM dual").get(0);
        p.info("angemeldet als " + z[0] + " · Container " + z[1] + " · Datenbank " + z[2]);
        DatabaseMetaData md = c.getMetaData();
        p.info(md.getDatabaseProductVersion().replace('\n', ' '));
        p.info("JDBC " + md.getDriverName() + " " + md.getDriverVersion());

        dba = "TRUE".equals(z[4]) || !zeilen("SELECT role FROM session_roles WHERE role = 'DBA'").isEmpty();
        p.pruefe("mit DBA-Rolle angemeldet (DBA_-Sichten, Probe-Verzeichnis)", dba,
                dba ? z[0] : z[0] + " – bitte als SYSTEM anmelden; ohne DBA-Rolle bleibt das Inventar lückenhaft");

        p.gleich("Zeichensatz der Datenbank", "AL32UTF8",
                eins("SELECT value FROM nls_database_parameters WHERE parameter = 'NLS_CHARACTERSET'"));
        versuche("Parameter", () -> {
            StringBuilder s = new StringBuilder();
            for (String[] r : zeilen("SELECT name, value FROM v$parameter WHERE name IN ('db_block_size',"
                    + "'compatible','db_securefile','max_string_size','db_create_file_dest') ORDER BY name")) {
                s.append(s.length() == 0 ? "" : " · ").append(r[0]).append('=').append(r[1] == null ? "(leer)" : r[1]);
            }
            p.info("Parameter: " + s);
        });

        String hier = InetAddress.getLocalHost().getHostName();
        String url = String.valueOf(md.getURL()).toLowerCase(Locale.ROOT);
        serverHier = (z[3] != null && ohneDomaene(z[3]).equalsIgnoreCase(ohneDomaene(hier)))
                || url.contains("//localhost") || url.contains("//127.0.0.1");
        p.pruefe("Datenbank läuft auf diesem Rechner (ein Pfad gilt hier wie dort)", serverHier,
                "Server " + z[3] + " · hier " + hier);
    }

    private static String ohneDomaene(String host) {
        int punkt = host.indexOf('.');
        return punkt < 0 ? host : host.substring(0, punkt);
    }

    /** Zählung, die sich durch das Inventar nicht ändern darf. */
    private String schnappschuss() throws SQLException {
        String praefix = dba ? "dba" : "all";
        return eins("SELECT COUNT(*) FROM " + praefix + "_directories") + " Verzeichnisse · "
                + eins("SELECT COUNT(*) FROM " + praefix + "_users") + " Benutzer · "
                + (dba ? eins("SELECT COUNT(*) FROM dba_tablespaces") : eins("SELECT COUNT(*) FROM user_tablespaces"))
                + " Tablespaces";
    }

    // ================================================================ 2 Schema und Speicher

    private void schema() throws Exception {
        List<String[]> benutzer = zeilen("SELECT username, TO_CHAR(created, 'DD.MM.YYYY') FROM all_users"
                + " WHERE username IN ('MEDIADB','ORDX','ORD_DEMO','CTXSYS','ORDSYS') ORDER BY username");
        boolean mediadb = false;
        StringBuilder s = new StringBuilder();
        for (String[] r : benutzer) {
            mediadb |= "MEDIADB".equals(r[0]);
            s.append(s.length() == 0 ? "" : ", ").append(r[0]).append(" (").append(r[1]).append(')');
        }
        p.info("vorhandene Schemata: " + s);
        p.info(mediadb ? "Schema MEDIADB gibt es schon – Stufe A muss klären, ob es neu angelegt wird"
                : "Schema MEDIADB ist frei (Entscheidung 1 A)");
        versuche("Namen mit MEDIADB", () -> {
            String rollen = eins("SELECT COUNT(*) FROM dba_roles WHERE role LIKE 'MEDIADB%'");
            String ts = eins("SELECT COUNT(*) FROM dba_tablespaces WHERE tablespace_name LIKE 'MEDIADB%'");
            String dir = eins("SELECT COUNT(*) FROM dba_directories WHERE directory_name LIKE 'MEDIADB%'");
            p.info("Namen, die mit MEDIADB beginnen: " + rollen + " Rollen · " + ts + " Tablespaces · " + dir
                    + " Verzeichnisse");
        });
        versuche("Tablespaces", () -> {
            String ersteDatei = null;
            for (String[] r : zeilen("SELECT t.tablespace_name, ROUND(NVL(d.bytes, 0) / 1048576),"
                    + " ROUND(NVL(f.bytes, 0) / 1048576), NVL(d.dateien, 0), NVL(d.auto, '-'), d.datei"
                    + " FROM dba_tablespaces t"
                    + " LEFT JOIN (SELECT tablespace_name, SUM(bytes) bytes, COUNT(*) dateien,"
                    + "   MAX(autoextensible) auto, MIN(file_name) datei FROM dba_data_files"
                    + "   GROUP BY tablespace_name) d ON d.tablespace_name = t.tablespace_name"
                    + " LEFT JOIN (SELECT tablespace_name, SUM(bytes) bytes FROM dba_free_space"
                    + "   GROUP BY tablespace_name) f ON f.tablespace_name = t.tablespace_name"
                    + " WHERE t.contents = 'PERMANENT' ORDER BY t.tablespace_name")) {
                p.info("Tablespace " + r[0] + ": " + r[1] + " MB, frei " + r[2] + " MB, " + r[3]
                        + " Datei(en), wächst selbst: " + r[4] + " – " + r[5]);
                if (ersteDatei == null && r[5] != null && !"SYSTEM".equals(r[0]) && !"SYSAUX".equals(r[0])) {
                    ersteDatei = r[5];
                }
            }
            if (serverHier && ersteDatei != null) {
                File ordner = new File(ersteDatei).getParentFile();
                if (ordner != null && ordner.isDirectory()) {
                    p.info("Laufwerk der Datendateien (" + ordner + "): " + gb(ordner.getUsableSpace()) + " frei");
                } else {
                    p.info("Ordner der Datendateien von hier nicht lesbar: " + ordner);
                }
            }
        });
    }

    // ================================================================ 3 Verzeichnisobjekte

    private void verzeichnisse() throws Exception {
        String sicht = dba ? "dba_directories" : "all_directories";
        List<String[]> alle = zeilen("SELECT directory_name, directory_path FROM " + sicht + " ORDER BY directory_name");
        int nah = 0;
        for (String[] r : alle) {
            String pfad = String.valueOf(r[1]);
            if (!pfad.toLowerCase(Locale.ROOT).contains("netbeansprojects")) {
                continue;
            }
            nah++;
            String ort = serverHier ? (new File(pfad).isDirectory() ? " (Ordner vorhanden)" : " (Ordner fehlt)") : "";
            p.info(r[0] + " → " + pfad + ort);
            if (dba) {
                versuche("Rechte auf " + r[0], () -> {
                    for (String[] g : zeilen("SELECT grantee, LISTAGG(privilege, ', ') WITHIN GROUP (ORDER BY privilege)"
                            + " FROM dba_tab_privs WHERE table_name = ? AND type = 'DIRECTORY' GROUP BY grantee"
                            + " ORDER BY grantee", r[0])) {
                        p.info("    " + g[0] + ": " + g[1]);
                    }
                });
            }
        }
        p.info(alle.size() + " Verzeichnisobjekte, davon " + nah + " in den NetBeans-Projekten");
    }

    // ================================================================ 4 BFILE

    private void bfile() throws Exception {
        if (!dba) {
            p.pruefe("Probe-Verzeichnis " + VERZEICHNIS + " anlegen", false, "übersprungen – ohne DBA-Rolle");
            return;
        }
        if (!serverHier) {
            p.pruefe("Videoordner von der Datenbank aus prüfen", false,
                    "übersprungen – die Datenbank läuft nicht auf diesem Rechner, die Pfade gelten dort nicht");
            return;
        }
        long bytes = 0;
        long msStrom = 0;
        long msBlob = 0;
        try {
            for (String projekt : PROJEKTE) {
                File ordner = new File("..", projekt + "/docs/videos").getCanonicalFile();
                File[] texte = ordner.listFiles((d, n) -> n.endsWith(".txt"));
                if (texte == null || texte.length == 0) {
                    p.pruefe(projekt + ": Videoordner mit Textdateien", false, ordner.getPath());
                    continue;
                }
                Arrays.sort(texte);
                File text = texte[0];
                File film = new File(ordner, text.getName().replaceAll("\\.txt$", ".mp4"));
                try (Statement st = c.createStatement()) {
                    st.execute("CREATE OR REPLACE DIRECTORY " + VERZEICHNIS + " AS '"
                            + ordner.getPath().replace("'", "''") + "'");
                }
                try {
                    long[] da = vorhanden(text.getName());
                    boolean sichtbar = p.pruefe(projekt + ": Textdatei über BFILE sichtbar, Länge wie hier",
                            da[0] == 1 && da[1] == text.length(),
                            text.getName() + " · Datenbank " + (da[0] == 1 ? da[1] + " Bytes" : "sieht sie nicht")
                                    + " · hier " + text.length() + " Bytes");
                    if (!sichtbar) {
                        ohneZugriff.add(ordner);
                        continue;
                    }
                    String hier = new String(Files.readAllBytes(text.toPath()), StandardCharsets.UTF_8);
                    String dort = textLaden(text.getName());
                    p.pruefe(projekt + ": Text als CLOB geladen (UTF-8), Zeichen für Zeichen wie die Datei",
                            hier.equals(dort), dort.length() + " Zeichen");
                    if (!film.isFile()) {
                        p.pruefe(projekt + ": Film zur Textdatei", false, film.getName() + " fehlt");
                        continue;
                    }
                    long t0 = System.nanoTime();
                    String shaDort = stromSha(film.getName());
                    long ms = (System.nanoTime() - t0) / 1_000_000L;
                    String shaHier;
                    try (InputStream in = new FileInputStream(film)) {
                        shaHier = sha(in);
                    }
                    p.pruefe(projekt + ": Film über BFILE ins Studio gestreamt, SHA-256 wie die Datei",
                            shaHier.equals(shaDort), film.getName() + " · " + mb(film.length()) + " in " + ms + " ms");
                    bytes += film.length();
                    msStrom += ms;
                    long[] blob = blobLaden(film.getName());
                    p.pruefe(projekt + ": Film in der Datenbank als BLOB geladen (temporär), Länge wie hier",
                            blob[0] == film.length(), mb(blob[0]) + " in " + blob[1] + " ms");
                    msBlob += blob[1];
                } catch (SQLException x) {
                    p.pruefe(projekt + ": Zugriff des Datenbankdienstes auf " + ordner, false, kurz(x));
                    ohneZugriff.add(ordner);
                    c.rollback();
                }
            }
            if (bytes > 0) {
                p.info("zusammen " + mb(bytes) + ": Strom ins Studio " + msStrom + " ms, Laden als BLOB " + msBlob
                        + " ms – hochgerechnet auf alle 80 Filme (1,35 GB) etwa "
                        + sekunden(msStrom, bytes) + " bzw. " + sekunden(msBlob, bytes));
            }
        } finally {
            try (Statement st = c.createStatement()) {
                st.execute("DROP DIRECTORY " + VERZEICHNIS);
            } catch (SQLException x) {
                if (!x.getMessage().contains("ORA-04043")) {
                    p.info("DROP DIRECTORY " + VERZEICHNIS + ": " + x.getMessage().trim());
                }
            }
        }
    }

    private static String sekunden(long ms, long bytes) {
        return Math.round(ms * (1_346_760_411.0 / bytes) / 1000.0) + " s";
    }

    /** {@code [0]} 1 = die Datenbank sieht die Datei; {@code [1]} Länge in Bytes. */
    private long[] vorhanden(String datei) throws SQLException {
        try (CallableStatement cs = c.prepareCall("DECLARE f BFILE := BFILENAME('" + VERZEICHNIS + "', ?);"
                + " da INTEGER; n NUMBER := -1;"
                + " BEGIN da := DBMS_LOB.FILEEXISTS(f);"
                + " IF da = 1 THEN n := DBMS_LOB.GETLENGTH(f); END IF;"
                + " ? := da; ? := n; END;")) {
            cs.setString(1, datei);
            cs.registerOutParameter(2, Types.INTEGER);
            cs.registerOutParameter(3, Types.NUMERIC);
            cs.execute();
            return new long[] {cs.getInt(2), cs.getLong(3)};
        }
    }

    /** Lädt eine UTF-8-Textdatei über BFILE in einen temporären CLOB – der Weg aus Entscheidung 7 A. */
    private String textLaden(String datei) throws SQLException {
        try (CallableStatement cs = c.prepareCall("DECLARE f BFILE := BFILENAME('" + VERZEICHNIS + "', ?);"
                + " t CLOB; zo INTEGER := 1; qo INTEGER := 1; lc INTEGER := 0; w INTEGER := 0;"
                + " BEGIN DBMS_LOB.CREATETEMPORARY(t, TRUE, DBMS_LOB.SESSION);"
                + " DBMS_LOB.FILEOPEN(f, DBMS_LOB.FILE_READONLY);"
                + " DBMS_LOB.LOADCLOBFROMFILE(t, f, DBMS_LOB.LOBMAXSIZE, zo, qo, NLS_CHARSET_ID('AL32UTF8'), lc, w);"
                + " DBMS_LOB.FILECLOSE(f);"
                + " ? := t; ? := w;"
                + " EXCEPTION WHEN OTHERS THEN"
                + " IF DBMS_LOB.FILEISOPEN(f) = 1 THEN DBMS_LOB.FILECLOSE(f); END IF; RAISE; END;")) {
            cs.setString(1, datei);
            cs.registerOutParameter(2, Types.CLOB);
            cs.registerOutParameter(3, Types.INTEGER);
            cs.execute();
            Clob k = cs.getClob(2);
            try {
                if (cs.getInt(3) != 0) {
                    p.info("LOADCLOBFROMFILE meldet Warnung " + cs.getInt(3) + " (nicht umsetzbare Zeichen)");
                }
                return k.getSubString(1, (int) k.length());
            } finally {
                k.free();
            }
        }
    }

    /** Liest eine Datei über BFILE durch JDBC – der Weg, auf dem das Studio einen Film zur Wiedergabe holt. */
    private String stromSha(String datei) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("SELECT BFILENAME(?, ?) FROM dual")) {
            ps.setString(1, VERZEICHNIS);
            ps.setString(2, datei);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                OracleBfile b = rs.unwrap(OracleResultSet.class).getBfile(1);
                b.openFile();
                try (InputStream in = b.getBinaryStream()) {
                    return sha(in);
                } finally {
                    b.closeFile();
                }
            }
        }
    }

    /** Lädt eine Datei über BFILE in einen temporären BLOB – der Weg „einlagern“. {@code [0]} Bytes, {@code [1]} ms. */
    private long[] blobLaden(String datei) throws SQLException {
        try (CallableStatement cs = c.prepareCall("DECLARE f BFILE := BFILENAME('" + VERZEICHNIS + "', ?);"
                + " b BLOB; zo INTEGER := 1; qo INTEGER := 1; t0 NUMBER;"
                + " BEGIN DBMS_LOB.CREATETEMPORARY(b, TRUE, DBMS_LOB.CALL);"
                + " t0 := DBMS_UTILITY.GET_TIME;"
                + " DBMS_LOB.FILEOPEN(f, DBMS_LOB.FILE_READONLY);"
                + " DBMS_LOB.LOADBLOBFROMFILE(b, f, DBMS_LOB.LOBMAXSIZE, zo, qo);"
                + " DBMS_LOB.FILECLOSE(f);"
                + " ? := DBMS_LOB.GETLENGTH(b); ? := (DBMS_UTILITY.GET_TIME - t0) * 10;"
                + " DBMS_LOB.FREETEMPORARY(b);"
                + " EXCEPTION WHEN OTHERS THEN"
                + " IF DBMS_LOB.FILEISOPEN(f) = 1 THEN DBMS_LOB.FILECLOSE(f); END IF; RAISE; END;")) {
            cs.setString(1, datei);
            cs.registerOutParameter(2, Types.NUMERIC);
            cs.registerOutParameter(3, Types.NUMERIC);
            cs.execute();
            return new long[] {cs.getLong(2), cs.getLong(3)};
        }
    }

    // ================================================================ 4b Ursachenprobe

    /**
     * Läuft nur, wenn Schritt 4 einen Ordner nicht lesen konnte. Sammelt, was die Ursache eingrenzt:
     * das Konto des Datenbankdienstes, die Rechte an den Ordnern, Merkmale des Pfads – und dieselbe
     * Probe an Ordnern, die sich nur in einem Punkt unterscheiden.
     *
     * <p>Legt dafür zwei kleine Probeordner an (im Temp-Ordner und unter {@code build/}) und löscht
     * sie wieder; das Verzeichnisobjekt ist dasselbe wie in Schritt 4.</p>
     */
    private void ursache() throws Exception {
        File ordner = ohneZugriff.get(0);
        File[] texte = ordner.listFiles((d, n) -> n.endsWith(".txt"));
        Arrays.sort(texte);
        File datei = texte[0];
        String pfadMedien = eins("SELECT directory_path FROM dba_directories WHERE directory_name = 'ORD_DEMO_MEDIEN'");
        File referenz = pfadMedien == null ? null : new File(pfadMedien);
        if (referenz != null && !new File(referenz, "manifest.json").isFile()) {
            referenz = null;
        }

        p.info("Windows-Dienst der Datenbank (Name | Konto | Zustand):");
        for (String z : befehl(30, "powershell", "-NoProfile", "-Command",
                "Get-CimInstance Win32_Service | Where-Object { $_.Name -like 'OracleService*' -or $_.Name -like"
                        + " 'Oracle*TNSListener*' } | ForEach-Object { $_.Name + ' | ' + $_.StartName + ' | ' + $_.State }")) {
            p.info("    " + z);
        }

        List<File> orte = new ArrayList<>();
        if (referenz != null) {
            orte.add(referenz);
        }
        orte.add(ordner);
        orte.add(ordner.getParentFile());
        orte.add(ordner.getParentFile().getParentFile());
        orte.add(ordner.getParentFile().getParentFile().getParentFile());
        for (File f : orte) {
            p.info("Rechte (icacls) an " + f + (f.equals(referenz) ? "  ← hier liest die Datenbank" : "") + ":");
            int n = 0;
            for (String z : befehl(15, "icacls", f.getPath())) {
                String t = z.startsWith(f.getPath()) ? z.substring(f.getPath().length()).trim() : z;
                if (!t.isEmpty() && n++ < 12) {
                    p.info("    " + t);
                }
            }
        }

        StringBuilder merkmale = new StringBuilder();
        boolean verknuepfung = false;
        List<File> kette = new ArrayList<>();
        for (File f = datei; f != null; f = f.getParentFile()) {
            kette.add(0, f);
        }
        for (File f : kette) {
            String wert;
            try {
                int a = (Integer) Files.getAttribute(f.toPath(), "dos:attributes", LinkOption.NOFOLLOW_LINKS);
                verknuepfung |= (a & 0x400) != 0;
                wert = "0x" + Integer.toHexString(a) + ((a & 0x400) != 0 ? " (Verknüpfung!)" : "");
            } catch (Exception x) {
                wert = "?";
            }
            merkmale.append(merkmale.length() == 0 ? "" : " · ")
                    .append(f.getName().isEmpty() ? f.getPath() : f.getName()).append('=').append(wert);
        }
        p.info("Dateimerkmale entlang des Pfads: " + merkmale);
        p.info(verknuepfung ? "im Pfad liegt eine Verknüpfung (Reparse Point) – BFILE lehnt solche Pfade ab"
                : "keine Verknüpfung (Reparse Point) im Pfad");
        for (File f : referenz == null ? new File[] {ordner} : new File[] {ordner, referenz}) {
            List<String> aus = befehl(15, "fsutil", "file", "queryCaseSensitiveInfo", f.getPath());
            p.info("Groß-/Kleinschreibung beachtet (fsutil) in " + f.getName() + ": " + (aus.isEmpty() ? "?" : aus.get(0)));
        }

        File temp = null;
        File imBuild = new File("build/inventar_probe").getCanonicalFile();
        try {
            if (referenz != null) {
                sonde("Vergleich: ORD_DEMO\\media (liest die Datenbank sonst über ORD_DEMO_MEDIEN)", referenz,
                        "manifest.json");
            }
            temp = Files.createTempDirectory("mediadb_inv").toFile().getCanonicalFile();
            Files.write(new File(temp, "probe.txt").toPath(), "MediaDB_Studio Inventar\n".getBytes(StandardCharsets.UTF_8));
            sonde("neuer Ordner im Temp-Ordner, von Java angelegt", temp, "probe.txt");
            if (imBuild.isDirectory() || imBuild.mkdirs()) {
                Files.copy(datei.toPath(), new File(imBuild, datei.getName()).toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
                sonde("neuer Ordner im Projekt (build), von Java angelegt, mit Kopie der Textdatei", imBuild,
                        datei.getName());
            }
            sonde("Videoordner " + ordner.getParentFile().getParentFile().getName(), ordner, datei.getName());
            File berichte = new File("docs/pruefung").getCanonicalFile();
            if (new File(berichte, "0.md").isFile()) {
                sonde("docs\\pruefung in diesem Projekt (heute über Claude geschrieben)", berichte, "0.md");
            }
        } finally {
            if (temp != null) {
                new File(temp, "probe.txt").delete();
                temp.delete();
            }
            new File(imBuild, datei.getName()).delete();
            imBuild.delete();
            try (Statement st = c.createStatement()) {
                st.execute("DROP DIRECTORY " + VERZEICHNIS);
            } catch (SQLException x) {
                if (!x.getMessage().contains("ORA-04043")) {
                    p.info("DROP DIRECTORY " + VERZEICHNIS + ": " + kurz(x));
                }
            }
        }
    }

    /** Richtet das Probe-Verzeichnis auf einen Ordner und versucht vier Zugriffe einzeln. */
    private void sonde(String name, File ordner, String datei) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("CREATE OR REPLACE DIRECTORY " + VERZEICHNIS + " AS '" + ordner.getPath().replace("'", "''") + "'");
        }
        StringBuilder s = new StringBuilder();
        s.append("FILEEXISTS ").append(versuch(() -> eins("SELECT DBMS_LOB.FILEEXISTS(BFILENAME(?, ?)) FROM dual",
                VERZEICHNIS, datei)));
        s.append(" · GETLENGTH ").append(versuch(() -> eins("SELECT DBMS_LOB.GETLENGTH(BFILENAME(?, ?)) FROM dual",
                VERZEICHNIS, datei)));
        s.append(" · FILEOPEN ").append(versuch(() -> {
            try (CallableStatement cs = c.prepareCall("DECLARE f BFILE := BFILENAME('" + VERZEICHNIS + "', ?);"
                    + " BEGIN DBMS_LOB.FILEOPEN(f, DBMS_LOB.FILE_READONLY); DBMS_LOB.FILECLOSE(f); END;")) {
                cs.setString(1, datei);
                cs.execute();
                return "ok";
            }
        }));
        s.append(" · UTL_FILE.FGETATTR ").append(versuch(() -> {
            try (CallableStatement cs = c.prepareCall("DECLARE da BOOLEAN; n NUMBER; bg BINARY_INTEGER;"
                    + " BEGIN UTL_FILE.FGETATTR('" + VERZEICHNIS + "', ?, da, n, bg);"
                    + " ? := CASE WHEN da THEN 1 ELSE 0 END; ? := NVL(n, -1); END;")) {
                cs.setString(1, datei);
                cs.registerOutParameter(2, Types.INTEGER);
                cs.registerOutParameter(3, Types.NUMERIC);
                cs.execute();
                return cs.getInt(2) == 1 ? "da, " + cs.getLong(3) + " Bytes" : "nicht da";
            }
        }));
        p.info(name + " – " + ordner);
        p.info("    " + s + " · hier " + new File(ordner, datei).length() + " Bytes");
    }

    private interface Frage {
        String stellen() throws Exception;
    }

    private String versuch(Frage f) {
        try {
            return String.valueOf(f.stellen());
        } catch (SQLException x) {
            try {
                c.rollback();
            } catch (SQLException ignoriert) {
                // die nächste Frage zeigt es
            }
            String[] teile = kurz(x).split(" – ");
            String code = teile[0].contains(":") ? teile[0].substring(0, teile[0].indexOf(':')) : teile[0];
            return "[" + (teile.length > 1 ? code + ": " + teile[teile.length - 1] : teile[0]) + "]";
        } catch (Exception x) {
            return "[" + x + "]";
        }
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

    /** Führt ein Windows-Kommando aus und gibt seine Ausgabe zeilenweise zurück; scheitert es, steht das in der Zeile. */
    private static List<String> befehl(int sekunden, String... kommando) {
        List<String> zeilen = new ArrayList<>();
        try {
            Process pr = new ProcessBuilder(kommando).redirectErrorStream(true).start();
            pr.getOutputStream().close();
            Charset zeichen;
            try {
                zeichen = Charset.forName(System.getProperty("os.name", "").startsWith("Windows") ? "cp850"
                        : Charset.defaultCharset().name());
            } catch (RuntimeException x) {
                zeichen = Charset.defaultCharset();
            }
            try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream(), zeichen))) {
                String z;
                while ((z = r.readLine()) != null) {
                    if (!z.trim().isEmpty()) {
                        zeilen.add(z.trim());
                    }
                }
            }
            if (!pr.waitFor(sekunden, TimeUnit.SECONDS)) {
                pr.destroyForcibly();
                zeilen.add("(nach " + sekunden + " s abgebrochen)");
            }
        } catch (IOException | InterruptedException x) {
            zeilen.add("(nicht ausführbar: " + x.getMessage() + ")");
        }
        return zeilen;
    }

    // ================================================================ 5 ORDX und ORDSYS

    private void ordx() throws Exception {
        versuche("Komponenten", () -> {
            StringBuilder s = new StringBuilder();
            for (String[] r : zeilen("SELECT comp_id, version, status FROM dba_registry"
                    + " WHERE comp_id IN ('JAVAVM','CONTEXT','ORDIM','SDO','XDB') ORDER BY comp_id")) {
                s.append(s.length() == 0 ? "" : " · ").append(r[0]).append(' ').append(r[1]).append(' ').append(r[2]);
            }
            p.info("Komponenten laut DBA_REGISTRY: " + s);
        });
        p.info("ORDSYS-Medientypen vorhanden: " + eins("SELECT COUNT(*) FROM all_types WHERE owner = 'ORDSYS'"
                + " AND type_name IN ('ORDIMAGE','ORDAUDIO','ORDVIDEO','ORDDOC','ORDSOURCE')") + " von 5");
        boolean da = p.pruefe("Schema ORDX vorhanden (Entscheidung 10 A)",
                !"0".equals(eins("SELECT COUNT(*) FROM all_users WHERE username = 'ORDX'")), null);
        if (!da) {
            return;
        }
        versuche("ORDX_INFO", () -> {
            String[] r = zeilen("SELECT ordx.ordx_info.version, ordx.ordx_info.stufe, ordx.ordx_info.teilstufe,"
                    + " ordx.ordx_info.engine_version, ordx.ordx_info.jdk_version,"
                    + " ordx.ordx_info.ordsys_methoden_aktiv FROM dual").get(0);
            p.info("ORDX " + r[0] + " · Stufe " + r[1] + " (" + r[2] + ") · Engine " + r[3] + " · OJVM Java " + r[4]
                    + " · Original-Methoden von ORDSYS aktiv: " + r[5]);
        });
        versuche("Objekte von ORDX", () -> {
            StringBuilder s = new StringBuilder();
            int ungueltig = 0;
            for (String[] r : zeilen("SELECT object_type, COUNT(*), SUM(CASE WHEN status = 'VALID' THEN 0 ELSE 1 END)"
                    + " FROM all_objects WHERE owner = 'ORDX' GROUP BY object_type ORDER BY object_type")) {
                s.append(s.length() == 0 ? "" : " · ").append(r[1]).append(' ').append(r[0]);
                ungueltig += Integer.parseInt(r[2]);
            }
            p.info("Objekte von ORDX: " + s);
            p.gleich("alle Objekte von ORDX gültig", 0, ungueltig);
            p.info("Pakete: " + eins("SELECT LISTAGG(object_name, ', ') WITHIN GROUP (ORDER BY object_name)"
                    + " FROM all_objects WHERE owner = 'ORDX' AND object_type = 'PACKAGE'"));
        });
        versuche("Rechte auf ORDX", () -> {
            for (String[] r : zeilen("SELECT grantee, privilege, COUNT(*) FROM dba_tab_privs WHERE owner = 'ORDX'"
                    + " GROUP BY grantee, privilege ORDER BY grantee, privilege")) {
                p.info("Rechte auf ORDX: " + r[0] + " hat " + r[1] + " auf " + r[2] + " Objekten");
            }
            p.info("Rollen zu ORDX: " + leer(eins("SELECT LISTAGG(role, ', ') WITHIN GROUP (ORDER BY role)"
                    + " FROM dba_roles WHERE role LIKE 'ORD%'")));
        });
    }

    // ================================================================ 6 Oracle Text

    private void text() throws Exception {
        p.pruefe("Benutzer CTXSYS vorhanden",
                !"0".equals(eins("SELECT COUNT(*) FROM all_users WHERE username = 'CTXSYS'")), null);
        versuche("Oracle Text", () -> {
            List<String[]> r = zeilen("SELECT version, status FROM dba_registry WHERE comp_id = 'CONTEXT'");
            p.pruefe("Oracle Text eingerichtet und gültig", !r.isEmpty() && "VALID".equals(r.get(0)[1]),
                    r.isEmpty() ? "steht nicht in DBA_REGISTRY" : r.get(0)[0] + " " + r.get(0)[1]);
            p.gleich("Rolle CTXAPP vorhanden", "1", eins("SELECT COUNT(*) FROM dba_roles WHERE role = 'CTXAPP'"));
            p.info("CTXAPP haben: " + leer(eins("SELECT LISTAGG(grantee, ', ') WITHIN GROUP (ORDER BY grantee)"
                    + " FROM dba_role_privs WHERE granted_role = 'CTXAPP'")));
            p.info("EXECUTE auf CTX_DDL haben: " + leer(eins("SELECT LISTAGG(grantee, ', ')"
                    + " WITHIN GROUP (ORDER BY grantee) FROM dba_tab_privs WHERE owner = 'CTXSYS'"
                    + " AND table_name = 'CTX_DDL' AND privilege = 'EXECUTE'")));
        });
        versuche("Text-Indizes", () -> {
            StringBuilder s = new StringBuilder();
            for (String[] r : zeilen("SELECT idx_owner, COUNT(*) FROM ctxsys.ctx_indexes GROUP BY idx_owner"
                    + " ORDER BY idx_owner")) {
                s.append(s.length() == 0 ? "" : ", ").append(r[0]).append(' ').append(r[1]);
            }
            p.info("Text-Indizes je Schema: " + (s.length() == 0 ? "keine" : s));
        });
    }

    // ================================================================ 7 Hilfspakete

    private void hilfspakete() throws Exception {
        versuche("Hilfspakete", () -> {
            List<String[]> r = zeilen("SELECT table_name, LISTAGG(grantee, ', ' ON OVERFLOW TRUNCATE)"
                    + " WITHIN GROUP (ORDER BY grantee) FROM dba_tab_privs WHERE owner = 'SYS'"
                    + " AND table_name IN ('UTL_FILE','DBMS_CRYPTO','DBMS_LOB','UTL_HTTP') AND privilege = 'EXECUTE'"
                    + " GROUP BY table_name ORDER BY table_name");
            for (String[] z : r) {
                p.info("EXECUTE auf " + z[0] + ": " + z[1]);
            }
            for (String paket : new String[] {"UTL_FILE", "DBMS_CRYPTO", "DBMS_LOB", "UTL_HTTP"}) {
                if (r.stream().noneMatch(z -> paket.equals(z[0]))) {
                    p.info("EXECUTE auf " + paket + ": niemandem eigens erteilt");
                }
            }
        });
    }

    // ================================================================ 8 Wiedergabe

    private void wiedergabe() throws Exception {
        p.info("Java " + System.getProperty("java.version") + " (" + System.getProperty("os.arch") + ") · "
                + System.getProperty("os.name"));
        boolean windows = System.getProperty("os.name", "").startsWith("Windows");
        File vlc = null;
        for (String env : new String[] {"ProgramW6432", "ProgramFiles", "ProgramFiles(x86)"}) {
            String basis = System.getenv(env);
            if (basis != null && new File(basis, "VideoLAN/VLC/libvlc.dll").isFile()) {
                vlc = new File(basis, "VideoLAN/VLC");
                break;
            }
        }
        if (vlc == null && windows) {
            String ausRegistry = registry("HKLM\\SOFTWARE\\VideoLAN\\VLC", "InstallDir");
            if (ausRegistry != null && new File(ausRegistry, "libvlc.dll").isFile()) {
                vlc = new File(ausRegistry);
            }
        }
        String x86 = System.getenv("ProgramFiles(x86)");
        boolean nur32 = vlc != null && x86 != null && vlc.getPath().startsWith(x86);
        p.pruefe("VLC auf diesem Rechner gefunden (Entscheidung 9 A)", vlc != null,
                vlc == null ? "libvlc.dll weder unter Programme noch in der Registry" : vlc.getPath());
        if (nur32) {
            p.pruefe("VLC ist die 64-Bit-Fassung (Java läuft mit 64 Bit)", false, vlc.getPath());
        }

        File player = new File("..", "FMediaPlayer").getCanonicalFile();
        if (player.isDirectory()) {
            List<String> jars = new ArrayList<>();
            suche(player, 3, jars);
            p.info("FMediaPlayer: " + player + " · Bibliotheken: " + (jars.isEmpty() ? "keine vlcj/jna gefunden" : jars));
        } else {
            p.info("FMediaPlayer liegt nicht neben dem Projekt (" + player + ")");
        }
        p.info("JavaFX Media in dieser Laufzeit: "
                + (ModuleLayer.boot().findModule("javafx.media").isPresent() ? "ja" : "nein (wäre Entscheidung 9 B)"));
        p.info("Systemplayer aufrufbar: " + (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.OPEN) ? "ja" : "nein"));
    }

    private static void suche(File ordner, int tiefe, List<String> funde) {
        File[] kinder = ordner.listFiles();
        if (kinder == null) {
            return;
        }
        Arrays.sort(kinder);
        for (File k : kinder) {
            String n = k.getName().toLowerCase(Locale.ROOT);
            if (k.isDirectory()) {
                if (tiefe > 0 && !n.equals("build") && !n.startsWith(".")) {
                    suche(k, tiefe - 1, funde);
                }
            } else if (n.endsWith(".jar") && (n.startsWith("vlcj") || n.startsWith("jna"))
                    && !funde.contains(k.getName())) {
                funde.add(k.getName());
            }
        }
    }

    private static String registry(String schluessel, String wert) {
        try {
            Process pr = new ProcessBuilder("reg", "query", schluessel, "/v", wert).redirectErrorStream(true).start();
            StringBuilder aus = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
                String z;
                while ((z = r.readLine()) != null) {
                    aus.append(z).append('\n');
                }
            }
            if (!pr.waitFor(5, TimeUnit.SECONDS)) {
                pr.destroyForcibly();
                return null;
            }
            for (String z : aus.toString().split("\n")) {
                int i = z.indexOf("REG_SZ");
                if (z.contains(wert) && i >= 0) {
                    return z.substring(i + 6).trim();
                }
            }
        } catch (IOException | InterruptedException x) {
            // ohne Registry bleibt es bei den Standardordnern
        }
        return null;
    }

    // ================================================================ Hilfen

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

    private static String leer(String s) {
        return s == null || s.isEmpty() ? "niemand" : s;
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

    private static String mb(long bytes) {
        return String.format(Locale.GERMANY, "%.1f MB", bytes / 1048576.0);
    }

    private static String gb(long bytes) {
        return String.format(Locale.GERMANY, "%.1f GB", bytes / 1073741824.0);
    }

    // ================================================================ Verbindung

    private Connection verbinden() throws SQLException, IOException {
        File ablage = new File(System.getProperty("user.home"), ".mediadbstudio");
        File datei = new File(ablage, "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("mediadb.url", gemerkt.getProperty("inventar.url", URL_VORGABE));
        String benutzer = System.getProperty("mediadb.benutzer", gemerkt.getProperty("inventar.benutzer", "SYSTEM"));
        char[] passwort;

        if (!GraphicsEnvironment.isHeadless()) {
            JTextField feldUrl = new JTextField(url, 34);
            JTextField feldBenutzer = new JTextField(benutzer, 34);
            JPasswordField feldPasswort = new JPasswordField(34);
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(4, 4, 4, 4);
            g.anchor = GridBagConstraints.WEST;
            String[] namen = {"Verbindung", "Benutzer", "Passwort"};
            JComponent[] felder = {feldUrl, feldBenutzer, feldPasswort};
            for (int i = 0; i < 3; i++) {
                g.gridx = 0;
                g.gridy = i;
                panel.add(new JLabel(namen[i]), g);
                g.gridx = 1;
                panel.add(felder[i], g);
            }
            g.gridx = 0;
            g.gridy = 3;
            g.gridwidth = 2;
            panel.add(new JLabel("<html>Das Inventar liest nur. Für die BFILE-Probe legt es das Verzeichnisobjekt<br>"
                    + VERZEICHNIS + " an und löscht es am Ende wieder – dafür braucht es die DBA-Rolle (SYSTEM).</html>"), g);
            feldPasswort.addAncestorListener(new javax.swing.event.AncestorListener() {
                @Override
                public void ancestorAdded(javax.swing.event.AncestorEvent e) {
                    feldPasswort.requestFocusInWindow();
                }

                @Override
                public void ancestorRemoved(javax.swing.event.AncestorEvent e) {
                }

                @Override
                public void ancestorMoved(javax.swing.event.AncestorEvent e) {
                }
            });
            int wahl = JOptionPane.showConfirmDialog(null, panel, "MediaDB_Studio · Inventar (Stufe 0)",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (wahl != JOptionPane.OK_OPTION) {
                return null;
            }
            url = feldUrl.getText().trim();
            benutzer = feldBenutzer.getText().trim();
            passwort = feldPasswort.getPassword();
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                p.info("keine Oberfläche und keine Konsole – das Passwort lässt sich nicht erfragen");
                return null;
            }
            passwort = konsole.readPassword("Passwort für %s @ %s: ", benutzer, url);
            if (passwort == null) {
                return null;
            }
        }

        Properties props = new Properties();
        String name = benutzer;
        if (name.toUpperCase(Locale.ROOT).endsWith(" AS SYSDBA")) {
            name = name.substring(0, name.length() - " AS SYSDBA".length()).trim();
            props.setProperty("internal_logon", "sysdba");
        }
        props.setProperty("user", name);
        props.setProperty("password", new String(passwort));
        Arrays.fill(passwort, '\0');
        Connection verbindung;
        try {
            verbindung = DriverManager.getConnection(url, props);
        } finally {
            props.remove("password");
        }
        p.info("verbunden: " + benutzer + " @ " + url);

        gemerkt.setProperty("inventar.url", url);
        gemerkt.setProperty("inventar.benutzer", benutzer);
        if (ablage.isDirectory() || ablage.mkdirs()) {
            try (OutputStream aus = new FileOutputStream(datei)) {
                gemerkt.store(aus, "MediaDB_Studio - Vorgaben der Pruefklassen (kein Passwort)");
            }
        }
        return verbindung;
    }
}
