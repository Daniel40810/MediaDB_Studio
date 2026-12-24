package com.dan.mediadbstudio;

import com.dan.mediadbstudio.oberflaeche.Ampel;
import com.dan.mediadbstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.start.Uebersicht;
import com.dan.mediadbstudio.start.UebersichtLader;
import com.dan.mediadbstudio.start.Umgebungscheck;
import com.dan.mediadbstudio.verbindung.PasswortAbfrage;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;

/**
 * Stufe B1 – Verbindung und Startübersicht gegen PDBORCL, mit dem Code des Studios.
 *
 * <ol>
 *   <li>Verbindung über {@link Verbindungen}: Benutzer, Container, keine DBA-Rolle,
 *       Autocommit aus, Programmname, eigener Faden.</li>
 *   <li>Startübersicht: jede Kennzahl gegen eine eigene Abfrage über eine zweite,
 *       einfache JDBC-Verbindung; der letzte Ladelauf gegen den Bestand.</li>
 *   <li>Umgebungscheck: jeder Punkt OK.</li>
 *   <li>Protokoll: jede Anweisung der Übersicht steht darin, ohne Fehler.</li>
 *   <li>Abbrechen: ein zehn Sekunden rechnender PL/SQL-Block endet nach dem Abbruch
 *       sofort mit ORA-01013; bei {@code DBMS_SESSION.SLEEP(5)} kommt der Abbruch an
 *       (wann, ist ein Hinweis); die Sitzung bleibt nutzbar.</li>
 *   <li>Nichts verändert: Zählung vorher und nachher, keine offene Transaktion.</li>
 *   <li>Trennen: Sitzung und Verbindung zu.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Verbindung und
 * Benutzer kommen aus {@code ~/.mediadbstudio/pruefung.properties} (von den Prüfklassen
 * der Stufe A gemerkt) oder {@code -Dmediadb.url=…}/{@code -Dmediadb.benutzer=…}; das Passwort fragt
 * der Passwort-Dialog des Studios, gemerkt wird es nicht. Protokoll:
 * {@code docs/pruefung/b1_check.txt}.</p>
 */
public final class B1Check {

    private static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";

    private final Pruefer p = new Pruefer("MediaDB_Studio · B1 Check – Verbindung und Startübersicht gegen PDBORCL");
    private Connection ref;
    private Verbindungen verbindungen;
    private Sitzung s;
    private Uebersicht u;

    public static void main(String[] args) {
        B1Check k = new B1Check();
        System.exit(k.laufen());
    }

    int laufen() {
        try {
            if (!verbinden()) {
                p.info("abgebrochen – keine Verbindung");
                return p.ende("b1_check.txt");
            }
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende("b1_check.txt");
        }
        try {
            String vorher = schnappschuss();
            schritt("1 Verbindung über das Studio", this::verbindung);
            schritt("2 Startübersicht gegen eigene Abfragen", this::uebersicht);
            schritt("3 Umgebungscheck", this::umgebung);
            schritt("4 Protokoll", this::protokoll);
            schritt("5 Abbrechen", this::abbrechen);
            p.abschnitt("6 Nichts verändert");
            String nachher = schnappschuss();
            p.gleich("Zählung vorher = nachher (Mediatabellen, Ladeläufe, DDL-Protokoll, Objekte)", vorher, nachher);
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
            schritt("7 Trennen", this::trennen);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            if (verbindungen != null) {
                verbindungen.schliessen();
            }
            try {
                ref.rollback();
                ref.close();
            } catch (SQLException ignoriert) {
                // zu Ende
            }
        }
        return p.ende("b1_check.txt");
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    // ================================================================ 1 Verbindung

    private void verbindung() throws Exception {
        p.info("Sitzung: " + s.beschreibung() + " · Treiber " + s.treiber());
        p.pruefe("Benutzer wie im Profil", s.benutzer().equalsIgnoreCase(s.profil().benutzer()), s.benutzer());
        p.pruefe("Container wie im Profil", s.container().equalsIgnoreCase(s.profil().dienst()), s.container());
        p.pruefe("keine DBA-Rolle", !s.dba(), null);
        p.pruefe("Datenbankversion gelesen", !s.dbVersion().isEmpty(), s.dbVersion());
        p.pruefe("Autocommit aus", !s.verbindung().getAutoCommit(), null);
        String programm = s.jetzt("Programmname",
                a -> a.text("SELECT SYS_CONTEXT('USERENV','CLIENT_PROGRAM_NAME') FROM dual"));
        p.gleich("Programmname in der Sitzung", "MediaDB_Studio", programm);
        String faden = s.jetzt("Faden", a -> Thread.currentThread().getName());
        p.pruefe("Aufträge auf dem Faden der Sitzung", faden.startsWith("mediadbstudio-db-"), faden);
    }

    // ================================================================ 2 Übersicht

    private void uebersicht() throws Exception {
        Protokoll.leeren();
        AtomicReference<String> faden = new AtomicReference<>();
        u = s.jetzt("Startübersicht", a -> {
            faden.set(Thread.currentThread().getName());
            return UebersichtLader.laden(a, s);
        });
        p.pruefe("gelesen ohne Probleme", u.probleme.isEmpty(), u.probleme.toString());
        p.pruefe("auf dem Faden der Sitzung", s.fadenName().equals(faden.get()), faden.get() + " · " + u.dauerMs + " ms");
        Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql)
                .max(java.util.Comparator.comparingLong(e -> e.dauerMs))
                .ifPresent(e -> {
                    String einzeilig = e.sql.replaceAll("\\s+", " ");
                    p.info("langsamste Anweisung beim ersten Lesen: " + e.dauerMs + " ms · "
                            + einzeilig.substring(0, Math.min(90, einzeilig.length())));
                });

        p.gleich("Schema-Version wie mdb_info.version", text("SELECT mdb_info.version FROM dual"), u.schemaVersion);
        p.gleich("Schema-Stand wie mdb_info.stand", text("SELECT mdb_info.stand FROM dual"), u.schemaStand);
        p.pruefe("Schema passt zu diesem Studio", u.schemaPasst() && u.standPasst(), "erwartet "
                + Version.SCHEMA_ERWARTET + " (" + Version.SCHEMA_STAND + ")");
        p.gleich("Quellen", zahl("SELECT COUNT(*) FROM mdb_quelle"), (long) u.quellen.size());
        for (Uebersicht.Quelle q : u.quellen) {
            p.gleich("Quelle " + q.name() + ": Zustand wie mdb_quellen.zustand",
                    text("SELECT mdb_quellen.zustand('" + q.name() + "') FROM dual"), q.zustand());
        }
        p.gleich("Mediatabellen angelegt", zahl("SELECT COUNT(*) FROM mdb_mediatabelle WHERE zustand = 'ANGELEGT'"),
                u.angelegt());
        p.gleich("Entwürfe", zahl("SELECT COUNT(*) FROM mdb_mediatabelle WHERE zustand = 'ENTWURF'"), u.entwuerfe());
        long medien = 0;
        Map<String, Long> jeArt = new LinkedHashMap<>();
        for (String art : UebersichtLader.ARTEN) {
            jeArt.put(art, 0L);
        }
        Map<String, long[]> jeSpeicherart = new LinkedHashMap<>();
        for (String art : UebersichtLader.SPEICHERARTEN) {
            jeSpeicherart.put(art, new long[2]);
        }
        for (Uebersicht.Tabelle t : u.tabellen) {
            if (!t.angelegt()) {
                continue;
            }
            long n = zahl("SELECT COUNT(*) FROM " + t.name());
            p.gleich("Medien in " + t.name(), n, t.medien());
            medien += n;
            for (String art : UebersichtLader.ARTEN) {
                jeArt.merge(art, zahl("SELECT COUNT(*) FROM " + t.name() + " WHERE art = '" + art + "'"), Long::sum);
            }
            for (String art : UebersichtLader.SPEICHERARTEN) {
                jeSpeicherart.get(art)[0] += zahl("SELECT COUNT(*) FROM " + t.name() + "_FASSUNG WHERE speicherart = '"
                        + art + "'");
                jeSpeicherart.get(art)[1] += zahl("SELECT NVL(SUM(bytes), 0) FROM " + t.name()
                        + "_FASSUNG WHERE speicherart = '" + art + "'");
            }
        }
        p.gleich("Medien zusammen", medien, u.medien);
        p.gleich("je Art", jeArt, u.jeArt);
        for (String art : UebersichtLader.SPEICHERARTEN) {
            p.gleich("Fassungen " + art + ": Zahl und Bytes", jeSpeicherart.get(art)[0] + " · " + jeSpeicherart.get(art)[1],
                    u.fassungen(art).anzahl() + " · " + u.fassungen(art).bytes());
        }
        p.gleich("belegter Platz", zahl("SELECT NVL(SUM(bytes), 0) FROM user_segments"), u.belegtBytes);
        long letzter = zahl("SELECT NVL(MAX(lauf_id), 0) FROM mdb_ladelauf");
        p.pruefe("letzter Ladelauf", letzter == 0 ? u.lauf == null : u.lauf != null && u.lauf.id() == letzter,
                String.valueOf(u.lauf));
        if (u.lauf != null) {
            p.gleich("Ladelauf: Zeilen im Protokoll = Dateien", zahl("SELECT COUNT(*) FROM mdb_ladezeile WHERE lauf_id = "
                    + letzter), u.lauf.dateien());
        }
        p.gleich("Rolle CTXAPP", zahl("SELECT COUNT(*) FROM session_roles WHERE role = 'CTXAPP'") > 0, u.ctxapp);
        p.info("ORDX: " + (u.ordxVersion == null ? "nicht erreichbar" : u.ordxVersion) + " · Platz: "
                + Umgebungscheck.groesse(u.belegtBytes) + " " + u.jeTablespace.keySet() + ", Kontingent " + u.kontingent);
    }

    // ================================================================ 3 Umgebung

    private void umgebung() {
        if (u == null) {
            p.pruefe("Übersicht gelesen", false, "Schritt 2 gescheitert");
            return;
        }
        List<Punkt> punkte = Umgebungscheck.pruefen(Umgebungscheck.lokal(), u);
        p.gleich("Prüfpunkte: acht und je Quelle einer", 8 + u.quellen.size(), punkte.size());
        for (Punkt q : punkte) {
            p.pruefe(q.name() + ": " + q.ampel().text(), q.ampel() == Ampel.OK, q.hinweis());
        }
    }

    // ================================================================ 4 Protokoll

    private void protokoll() throws Exception {
        Protokoll.leeren();
        Uebersicht zweit = s.jetzt("Startübersicht", a -> UebersichtLader.laden(a, s));
        List<Protokoll.Eintrag> l = Protokoll.eintraege();
        long sql = l.stream().filter(Protokoll.Eintrag::istSql).count();
        p.gleich("Anweisungen protokolliert: acht und zwei je angelegter Mediatabelle", 8 + 2 * zweit.angelegt(), sql);
        p.pruefe("alle ohne Fehler, mit Dauer und Zeilen", l.stream().filter(Protokoll.Eintrag::istSql)
                .allMatch(e -> e.fehler == null && e.dauerMs >= 0 && e.zeilen >= 0), null);
        long ms = l.stream().filter(Protokoll.Eintrag::istSql).mapToLong(e -> e.dauerMs).sum();
        p.info("Summe der Anweisungen " + ms + " ms, Übersicht " + zweit.dauerMs + " ms");
        String skript = Protokoll.alsSkript();
        p.pruefe("SQL-Skript enthält die Anweisungen", skript.contains("FROM mdb_mediatabelle ORDER BY name;")
                && skript.contains("FROM mdb_v_quelle ORDER BY quelle_id;"), null);
        File d = Protokoll.datei();
        p.pruefe("Tagesdatei geschrieben", d != null && d.isFile(), d == null ? "keine" : d.getAbsolutePath());
    }

    // ================================================================ 5 Abbrechen

    /** Rechnet zehn Sekunden lang, ohne zu schlafen – die Datenbank bemerkt einen Abbruch dabei. */
    static final String RECHNEN = "DECLARE t0 PLS_INTEGER := DBMS_UTILITY.GET_TIME; n PLS_INTEGER := 0;"
            + " BEGIN WHILE DBMS_UTILITY.GET_TIME - t0 < 1000 LOOP n := MOD(n + 1, 7); END LOOP; END;";

    /** Ergebnis eines Abbruchs: Dauer ab Start des Auftrags und die Ursache. */
    private record Abbruch(long ms, boolean angefordert, Throwable ursache) {
        boolean ora1013() {
            return ursache instanceof SQLException && ((SQLException) ursache).getErrorCode() == 1013;
        }

        String text() {
            String u = ursache == null ? "ohne Fehler zu Ende" : ursache.toString().split("\\R")[0];
            return ms + " ms · " + u;
        }
    }

    /** Startet {@code sql} als Auftrag, fordert nach 700 ms den Abbruch an und wartet auf das Ende. */
    private Abbruch abbruch(String titel, String sql) throws Exception {
        long t0 = System.nanoTime();
        Future<Integer> f = s.auftrag(titel, a -> a.ausfuehren(sql));
        long bis = System.currentTimeMillis() + 3000;
        while (!titel.equals(s.laufenderAuftrag()) && System.currentTimeMillis() < bis) {
            Thread.sleep(20);
        }
        Thread.sleep(700);
        boolean ab = s.abbrechen();
        Throwable ursache = null;
        try {
            f.get();
        } catch (ExecutionException x) {
            ursache = x.getCause();
        }
        return new Abbruch((System.nanoTime() - t0) / 1_000_000L, ab, ursache);
    }

    private void abbrechen() throws Exception {
        Abbruch r = abbruch("Rechnen", RECHNEN);
        p.pruefe("rechnender Block (10 s) nach 0,7 s mit ORA-01013 beendet", r.angefordert() && r.ora1013()
                && r.ms() < 4000, r.text());
        Abbruch z = abbruch("Schlafen", "BEGIN DBMS_SESSION.SLEEP(5); END;");
        p.pruefe("SLEEP(5): Abbruch kommt an (ORA-01013)", z.angefordert() && z.ora1013(), z.text());
        p.info("SLEEP(5) endet nach " + z.ms() + " ms – "
                + (z.ms() >= 4500 ? "die schlafende Sitzung bemerkt den Abbruch erst nach dem Aufwachen"
                        : "der Abbruch wirkt auch im Schlaf"));
        p.gleich("Sitzung danach nutzbar", 1L, s.jetzt("Probe", a -> a.zahl("SELECT 1 FROM dual")));
    }

    // ================================================================ 7 Trennen

    private void trennen() throws Exception {
        Connection c = s.verbindung();
        verbindungen.schliessen();
        p.pruefe("Sitzung und Verbindung zu", s.geschlossen() && c.isClosed() && verbindungen.aktiv() == null, null);
    }

    // ================================================================ Hilfen

    private long zahl(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private String schnappschuss() throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement("SELECT (SELECT COUNT(*) FROM mdb_mediatabelle),"
                + " (SELECT COUNT(*) FROM mdb_ladelauf), (SELECT COUNT(*) FROM mdb_protokoll),"
                + " (SELECT COUNT(*) FROM user_objects) FROM dual"); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1) + " Mediatabellen, " + rs.getLong(2) + " Ladeläufe, " + rs.getLong(3)
                    + " Zeilen DDL-Protokoll, " + rs.getLong(4) + " Objekte";
        }
    }

    private String text(String sql) throws SQLException {
        try (PreparedStatement ps = ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private boolean verbinden() throws Exception {
        File datei = new File(new File(System.getProperty("user.home"), ".mediadbstudio"), "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("mediadb.url", gemerkt.getProperty("mediadb.url", URL_VORGABE));
        String benutzer = System.getProperty("mediadb.benutzer", gemerkt.getProperty("mediadb.benutzer", "MEDIADB"));
        Profil profil = Profil.vorschlag().name("B1 Check").benutzer(benutzer);
        if (!profil.ausUrl(url)) {
            throw new IOException("URL nicht lesbar: " + url);
        }
        String problem = profil.pruefen();
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        char[] pw;
        if (!GraphicsEnvironment.isHeadless()) {
            char[][] aus = new char[1][];
            SwingUtilities.invokeAndWait(() -> {
                Thema.NAUTIK.anwenden();
                aus[0] = PasswortAbfrage.fragen(null, profil);
            });
            pw = aus[0];
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                throw new IllegalStateException("weder Bildschirm noch Konsole für die Passwortabfrage");
            }
            pw = konsole.readPassword("Passwort für %s an %s: ", benutzer, url);
        }
        if (pw == null) {
            return false;
        }
        try {
            Properties props = new Properties();
            props.setProperty("user", benutzer);
            props.setProperty("password", new String(pw));
            ref = DriverManager.getConnection(profil.url(), props);
            props.remove("password");
            ref.setAutoCommit(false);
            verbindungen = new Verbindungen();
            s = verbindungen.oeffnen(profil, pw);
        } finally {
            Arrays.fill(pw, '\0');
        }
        p.info("verbunden: " + profil.kurz() + " über " + profil.url() + " (Studio-Sitzung und Vergleichsverbindung)");
        return true;
    }
}
