package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.app.Programmsymbol;
import com.dan.mediadbstudio.app.UeberDialog;
import com.dan.mediadbstudio.dock.Ansicht;
import com.dan.mediadbstudio.dock.Zone;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Ampel;
import com.dan.mediadbstudio.oberflaeche.Ampelliste.Punkt;
import com.dan.mediadbstudio.oberflaeche.Kachel;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.start.StartModul;
import com.dan.mediadbstudio.start.Uebersicht;
import com.dan.mediadbstudio.start.UebersichtLader;
import com.dan.mediadbstudio.start.Umgebungscheck;
import com.dan.mediadbstudio.verbindung.DpapiTresor;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.ProfilDialog;
import com.dan.mediadbstudio.verbindung.ProfilWahl;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.Befehl;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

/**
 * Stufe B1 – Hülle, Verbindung und Startübersicht ohne Datenbank.
 *
 * <ol>
 *   <li>Ablage und Einstellungen in einem Wegwerf-Ordner.</li>
 *   <li>Verbindungsprofile: erster Start mit und ohne {@code pruefung.properties},
 *       Lesen, Schreiben, Prüfen.</li>
 *   <li>Passwort-Tresor: nur auf Wunsch, DPAPI nur unter Windows.</li>
 *   <li>Protokoll: Stufen, Bindewerte, SQL-Skript, Tagesdatei, Ringpuffer.</li>
 *   <li>Sitzung und Verbindungen gegen einen Stellvertreter ({@link FakeJdbc}):
 *       ein Faden, Beobachter, Fehler, Abbrechen, Schließen mit ROLLBACK.</li>
 *   <li>Startübersicht und Umgebungscheck gegen den Stellvertreter, mit Störfällen.</li>
 *   <li>Hauptfenster: Befehle, Tasten, Modulleiste, Dock, Verbinden, Thema,
 *       Wiederherstellen nach Neustart; Bild {@code docs/pruefung/b1_hauptfenster.png}.</li>
 *   <li>Programmsymbol und Paketierung.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Der Lauf legt alles
 * unter einem Wegwerf-Ordner ab ({@code mediadbstudio.home}), die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/b1_smoketest.txt}.</p>
 */
public final class B1SmokeTest {

    private final Pruefer p = new Pruefer("MediaDB_Studio · B1 SmokeTest – Hülle, Verbindung, Startübersicht ohne Datenbank");
    private final File heim;

    private B1SmokeTest(File heim) {
        this.heim = heim;
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-b1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        B1SmokeTest t = new B1SmokeTest(heim);
        System.exit(t.laufen());
    }

    int laufen() {
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        schritt("1 Ablage und Einstellungen", this::ablage);
        schritt("2 Verbindungsprofile", this::profile);
        schritt("3 Passwort-Tresor", this::tresor);
        schritt("4 Protokoll", this::protokoll);
        schritt("5 Sitzung und Verbindungen (Stellvertreter)", this::sitzung);
        schritt("6 Startübersicht und Umgebungscheck (Stellvertreter)", this::uebersicht);
        schritt("7 Hauptfenster", this::hauptfenster);
        schritt("8 Programmsymbol und Paketierung", this::symbol);
        return p.ende("b1_smoketest.txt");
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
        }
    }

    // ================================================================ 1 Ablage

    private void ablage() throws Exception {
        p.gleich("Ablage folgt mediadbstudio.home", heim.getCanonicalPath(), Ablage.ordner().getCanonicalPath());
        Einstellungen e = new Einstellungen();
        p.gleich("Vorgabe für fehlenden Text", "x", e.text("gibt.es.nicht", "x"));
        p.gleich("Vorgabe für fehlende Zahl", 7, e.ganz("gibt.es.nicht", 7));
        e.setze("text", "Küste · Möwe");
        e.setzeGanz("ganz", 1440);
        e.setzeZahl("zahl", 0.74);
        e.setzeWahr("wahr", true);
        e.speichern();
        p.pruefe("einstellungen.properties geschrieben", e.datei().isFile()
                && e.datei().getParentFile().getCanonicalPath().equals(heim.getCanonicalPath()), e.datei().getName());
        Einstellungen z = new Einstellungen();
        p.gleich("Text mit Umlauten zurückgelesen", "Küste · Möwe", z.text("text", null));
        p.gleich("Ganzzahl zurückgelesen", 1440, z.ganz("ganz", 0));
        p.gleich("Zahl zurückgelesen", 0.74, z.zahl("zahl", 0));
        p.gleich("Wahrheitswert zurückgelesen", true, z.wahr("wahr", false));
        z.setze("text", null);
        p.gleich("null entfernt einen Wert", "weg", z.text("text", "weg"));
        File u = Ablage.unterordner("probe");
        p.pruefe("Unterordner angelegt", u.isDirectory(), u.getName());
    }

    // ================================================================ 2 Profile

    private void profile() throws Exception {
        ProfilAblage a = new ProfilAblage(new File(new File(heim, "p1"), "verbindungen.properties"));
        new File(heim, "p1").mkdirs();
        Profil erst = a.ersterStart();
        p.pruefe("erster Start ohne pruefung.properties: Vorschlag", erst != null
                && "MediaDB".equals(erst.name()) && "MEDIADB".equals(erst.benutzer()),
                erst == null ? "null" : erst.name() + " · " + erst.url());
        p.gleich("Vorschlag-URL", "jdbc:oracle:thin:@//localhost:1521/PDBORCL", erst == null ? null : erst.url());
        p.pruefe("zweiter Start legt nichts an", a.ersterStart() == null && a.liste().size() == 1,
                a.liste().size() + " Profil(e)");

        File p2 = new File(heim, "p2");
        p2.mkdirs();
        Properties pr = new Properties();
        pr.setProperty("url", "jdbc:oracle:thin:@//dbhost:1522/PDBX");
        pr.setProperty("benutzer", "ORD_TEST");
        try (OutputStream out = new FileOutputStream(new File(p2, "pruefung.properties"))) {
            pr.store(out, "Probe");
        }
        ProfilAblage b = new ProfilAblage(new File(p2, "verbindungen.properties"));
        Profil aus = b.ersterStart();
        p.pruefe("erster Start übernimmt pruefung.properties", aus != null && "dbhost".equals(aus.host())
                && aus.port() == 1522 && "PDBX".equals(aus.dienst()) && "ORD_TEST".equals(aus.benutzer()),
                aus == null ? "null" : aus.url() + " · " + aus.benutzer());

        ProfilAblage neu = new ProfilAblage(a.datei());
        Profil gelesen = neu.liste().isEmpty() ? null : neu.liste().get(0);
        p.pruefe("Profil aus der Datei gelesen", gelesen != null && gelesen.kennung().equals(erst.kennung())
                && gelesen.url().equals(erst.url()), gelesen == null ? "nichts" : gelesen.toString());

        Profil sid = new Profil().name("SID").benutzer("MEDIADB");
        p.pruefe("URL mit SID gelesen", sid.ausUrl("jdbc:oracle:thin:@dbhost:1521:ORCL") && sid.sid(), sid.url());
        p.gleich("URL mit SID geschrieben", "jdbc:oracle:thin:@dbhost:1521:ORCL", sid.url());
        p.pruefe("unbekannte URL abgelehnt", !sid.ausUrl("jdbc:mysql://x/y"), null);

        Profil sys = Profil.vorschlag().name("SYS").benutzer("sys as sysdba");
        p.pruefe("SYSDBA abgelehnt", sys.pruefen() != null, sys.pruefen());
        p.pruefe("Port außerhalb abgelehnt", Profil.vorschlag().port(70000).pruefen() != null, null);

        Profil zweit = Profil.vorschlag();
        boolean abgelehnt = false;
        try {
            a.speichern(zweit);
        } catch (IllegalArgumentException x) {
            abgelehnt = true;
        }
        p.pruefe("gleicher Name abgelehnt", abgelehnt && a.nameVergeben("mediadb", null), null);
        a.speichern(zweit.name("Zweites Archiv").farbe(Profil.FARBEN[2]));
        p.gleich("zweites Profil gespeichert", 2, a.liste().size());
        p.pruefe("gelöscht", a.loeschen(zweit.kennung()) && a.liste().size() == 1 && a.finde(zweit.kennung()) == null,
                null);
    }

    // ================================================================ 3 Tresor

    private void tresor() throws Exception {
        File ordner = new File(heim, "p3");
        ordner.mkdirs();
        ProfilAblage a = new ProfilAblage(new File(ordner, "verbindungen.properties"));
        SpeicherTresor t = new SpeicherTresor();
        p.pruefe("Speicher-Tresor ist nicht dauerhaft", !t.dauerhaft(), null);
        Profil pr = Profil.vorschlag().passwortMerken(true);
        char[] pw = "geheim123".toCharArray();
        ProfilWahl.ablegen(a, t, new ProfilDialog.Ergebnis(pr, pw));
        char[] zurueck = t.holen(pr.kennung());
        p.pruefe("mit „merken“ im Tresor", zurueck != null && "geheim123".equals(new String(zurueck)), null);
        p.pruefe("eingegebenes Passwort danach überschrieben", new String(pw).chars().allMatch(c -> c == 0), null);
        String datei = new String(Files.readAllBytes(a.datei().toPath()), StandardCharsets.ISO_8859_1);
        p.pruefe("Profildatei ohne Passwort", !datei.contains("geheim123") && datei.contains("passwortMerken"),
                a.datei().getName());
        ProfilWahl.ablegen(a, t, new ProfilDialog.Ergebnis(pr.kopie().passwortMerken(false), null));
        p.pruefe("ohne „merken“ aus dem Tresor entfernt", t.holen(pr.kennung()) == null, null);

        if (DpapiTresor.moeglich()) {
            File f = new File(ordner, "tresor.properties");
            DpapiTresor d = new DpapiTresor(f);
            d.ablegen("probe", "Küste-Passwort".toCharArray());
            char[] h = d.holen("probe");
            p.pruefe("DPAPI: abgelegt und zurückgeholt", h != null && "Küste-Passwort".equals(new String(h)), null);
            String inhalt = new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1);
            p.pruefe("DPAPI: Datei ohne Klartext", !inhalt.contains("ste-Passwort"), f.length() + " Byte");
            d.entfernen("probe");
            p.pruefe("DPAPI: entfernt", d.holen("probe") == null, null);
        } else {
            p.info("DPAPI nur unter Windows – hier nicht geprüft");
        }
    }

    // ================================================================ 4 Protokoll

    private void protokoll() throws Exception {
        Protokoll.leeren();
        Protokoll.info("Probe info");
        Protokoll.ok("Probe ok");
        Protokoll.warnung("Probe warnung");
        Protokoll.fehler("Probe fehler", new SQLException("ORA-00942: Tabelle oder View nicht vorhanden\nzweite Zeile"));
        List<Protokoll.Eintrag> l = Protokoll.eintraege();
        p.gleich("vier Einträge", 4, l.size());
        p.pruefe("Stufen INFO, OK, WARNUNG, FEHLER", l.size() == 4 && l.get(0).stufe == Protokoll.Stufe.INFO
                && l.get(1).stufe == Protokoll.Stufe.OK && l.get(2).stufe == Protokoll.Stufe.WARNUNG
                && l.get(3).stufe == Protokoll.Stufe.FEHLER, l.toString());
        p.pruefe("Fehler mit erster Zeile der Ursache", l.get(3).text.contains("ORA-00942")
                && !l.get(3).text.contains("zweite Zeile"), l.get(3).text);

        Protokoll.Eintrag s = Protokoll.sql("SELECT *\n  FROM erklaervideo\n WHERE art = ?", List.of("BILD"), 12, 51, null);
        p.pruefe("SQL einzeilig mit Bindewert, Dauer, Zeilen", s.text.startsWith("SELECT * FROM erklaervideo WHERE art = ?")
                && s.text.contains("‹'BILD'›") && s.text.contains("12 ms") && s.text.contains("51 Zeilen"), s.text);
        String lang = "x".repeat(80);
        p.gleich("langer Text gekürzt", "'" + "x".repeat(60) + "…'", Protokoll.bindewert(lang));
        p.gleich("NULL", "NULL", Protokoll.bindewert(null));
        p.gleich("Bytes", "<10 Byte>", Protokoll.bindewert(new byte[10]));
        p.gleich("Hochkomma verdoppelt", "'O''Brien'", Protokoll.bindewert("O'Brien"));
        Protokoll.sql("BEGIN mdb_tabellen.anlegen(:1); END;", List.of(7), 3, -1, null);
        Protokoll.sql("SELECT x FROM gibtsnicht", List.of(), 1, -1, new SQLException("ORA-00942: weg"));

        String skript = Protokoll.alsSkript();
        p.pruefe("Skript: Kopf", skript.startsWith("-- MediaDB_Studio · Protokoll als SQL-Skript"), null);
        p.pruefe("Skript: Bindewert als Kommentar", skript.contains("--   :1 = 'BILD'"), null);
        p.pruefe("Skript: Abfrage mit Semikolon", skript.contains("WHERE art = ?;"), null);
        p.pruefe("Skript: PL/SQL-Block mit Schrägstrich", skript.contains("END;\n/\n"), null);
        p.pruefe("Skript: Fehler vermerkt", skript.contains("FEHLER ORA-00942: weg"), null);
        p.pruefe("Skript: nur Anweisungen", !skript.contains("Probe info"), null);

        File d = Protokoll.datei();
        p.pruefe("Tagesdatei in der Ablage", d != null && d.isFile()
                && d.getParentFile().getParentFile().getCanonicalPath().equals(heim.getCanonicalPath()),
                d == null ? "keine" : d.getName());
        String inhalt = d == null ? "" : new String(Files.readAllBytes(d.toPath()), StandardCharsets.UTF_8);
        p.pruefe("Tagesdatei enthält Fehler samt Stapel", inhalt.contains("Probe fehler")
                && inhalt.contains("at com.dan.mediadbstudio.B1SmokeTest"), null);

        for (int i = 0; i < Protokoll.MAX + 5; i++) {
            Protokoll.sql("SELECT " + i + " FROM dual", List.of(), 0, 1, null);
        }
        List<Protokoll.Eintrag> voll = Protokoll.eintraege();
        p.pruefe("Ringpuffer hält " + Protokoll.MAX, voll.size() == Protokoll.MAX
                && voll.get(voll.size() - 1).text.startsWith("SELECT " + (Protokoll.MAX + 4)), voll.size() + "");
        Protokoll.leeren();
    }

    // ================================================================ 5 Sitzung

    private void sitzung() throws Exception {
        FakeJdbc fake = new FakeJdbc();
        Verbindungen v = new Verbindungen(fake.fabrik());
        AtomicInteger auf = new AtomicInteger();
        AtomicInteger zu = new AtomicInteger();
        AtomicBoolean edt = new AtomicBoolean(true);
        v.beobachten(new Verbindungen.Beobachter() {
            @Override
            public void geoeffnet(Sitzung s) {
                edt.compareAndSet(true, SwingUtilities.isEventDispatchThread());
                auf.incrementAndGet();
            }

            @Override
            public void geschlossen(Sitzung s) {
                edt.compareAndSet(true, SwingUtilities.isEventDispatchThread());
                zu.incrementAndGet();
            }
        });
        Profil pr = Profil.vorschlag();

        AtomicReference<Throwable> aufEdt = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                v.oeffnen(pr, "x".toCharArray());
            } catch (Throwable t) {
                aufEdt.set(t);
            }
        });
        p.pruefe("Öffnen auf dem EDT abgelehnt", aufEdt.get() instanceof IllegalStateException,
                String.valueOf(aufEdt.get()));

        Protokoll.leeren();
        Sitzung s = v.oeffnen(pr, "geheim".toCharArray());
        FakeJdbc.Verbindung c = fake.letzte();
        p.gleich("URL aus dem Profil", pr.url(), c.url);
        p.gleich("Benutzer", "MEDIADB", c.eigenschaften.getProperty("user"));
        p.gleich("Passwort übergeben", "geheim", c.passwortBeimOeffnen);
        p.gleich("Programmname in v$session", "MediaDB_Studio", c.eigenschaften.getProperty("v$session.program"));
        p.pruefe("Autocommit aus", !c.autoCommit, null);
        p.pruefe("Sitzung kennt Benutzer, Container, keine DBA-Rolle", "MEDIADB".equals(s.benutzer())
                && "PDBORCL".equals(s.container()) && !s.dba(), s.beschreibung());
        p.gleich("Datenbankversion aus den Metadaten", "21.3.0.0.0", s.dbVersion());
        p.gleich("Treiber", "23.26.2.0.0", s.treiber());
        p.pruefe("aktive Sitzung", v.aktiv() == s, null);
        p.pruefe("Protokoll: Verbunden", hat(Protokoll.Stufe.OK, "Verbunden: MEDIADB@PDBORCL"), null);
        warte(() -> auf.get() == 1, 2000);
        p.pruefe("Beobachter „geöffnet“ auf dem EDT", auf.get() == 1 && edt.get(), auf.get() + "×");

        p.pruefe("eigener Faden", s.fadenName().startsWith("mediadbstudio-db-"), s.fadenName());
        p.gleich("Auftrag läuft auf dem Faden der Sitzung", s.fadenName(),
                s.jetzt("Faden", a -> Thread.currentThread().getName()));
        AtomicReference<Throwable> jetztEdt = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                s.jetzt("blockiert", a -> 1);
            } catch (Throwable t) {
                jetztEdt.set(t);
            }
        });
        p.pruefe("jetzt() auf dem EDT abgelehnt", jetztEdt.get() instanceof IllegalStateException, null);

        List<String> meldungen = new ArrayList<>();
        Sitzung.Beobachter b = (ja, auftrag) -> {
            synchronized (meldungen) {
                meldungen.add(ja + ":" + auftrag);
            }
        };
        s.beobachten(b);
        s.auftrag("Warten", a -> {
            Thread.sleep(150);
            return null;
        }).get();
        warte(() -> meldungen.size() >= 2, 2000);
        s.nichtMehrBeobachten(b);
        p.gleich("beschäftigt an und aus", "[true:Warten, false:Warten]", meldungen.toString());

        AtomicReference<Throwable> fehler = new AtomicReference<>();
        AtomicBoolean fehlerEdt = new AtomicBoolean();
        s.auftrag("Kaputt", a -> a.zeilen("SELECT * FROM gibtsnicht"), r -> {
        }, x -> {
            fehlerEdt.set(SwingUtilities.isEventDispatchThread());
            fehler.set(x);
        });
        warte(() -> fehler.get() != null, 2000);
        p.pruefe("Fehler kommt auf dem EDT an", fehler.get() instanceof SQLException && fehlerEdt.get(),
                String.valueOf(fehler.get()));
        p.pruefe("gescheiterte Anweisung im Protokoll", Protokoll.eintraege().stream()
                .anyMatch(e -> e.istSql() && e.fehler != null && e.sql.contains("gibtsnicht")), null);

        long t0 = System.nanoTime();
        Future<Integer> schlaf = s.auftrag("Schlafen", a -> a.ausfuehren("BEGIN DBMS_SESSION.SLEEP(5); END;"));
        warte(() -> "Schlafen".equals(s.laufenderAuftrag()), 2000);
        Thread.sleep(200);
        p.pruefe("beschäftigt mit „Schlafen“", s.beschaeftigt() && "Schlafen".equals(s.laufenderAuftrag()), null);
        boolean abgebrochen = s.abbrechen();
        Throwable ursache = null;
        try {
            schlaf.get();
        } catch (ExecutionException x) {
            ursache = x.getCause();
        }
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        p.pruefe("Abbrechen beendet die Anweisung mit ORA-01013", abgebrochen && ursache instanceof SQLException
                && ((SQLException) ursache).getErrorCode() == 1013 && ms < 3000, ms + " ms · " + ursache);
        p.pruefe("Protokoll: Abbruch angefordert", hat(Protokoll.Stufe.WARNUNG, "Abbruch angefordert: Schlafen"), null);
        p.pruefe("nichts mehr zum Abbrechen", !s.abbrechen(), null);
        p.gleich("Sitzung danach weiter nutzbar", 1L, s.jetzt("Probe", a -> a.zahl("SELECT 1 FROM dual")));

        Map<String, Integer> faeden = fake.faeden();
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", faeden.keySet().stream()
                .allMatch(f -> f.startsWith("mediadbstudio-db-")), faeden.toString());

        Profil zweit = Profil.vorschlag().name("Zweite");
        Sitzung s2 = v.oeffnen(zweit, "x".toCharArray());
        p.pruefe("neue Sitzung schließt die alte", s.geschlossen() && c.zu && v.aktiv() == s2, null);
        p.pruefe("alte Verbindung mit ROLLBACK geschlossen, nie COMMIT", c.rollbacks.get() >= 1 && c.commits.get() == 0,
                c.rollbacks.get() + " Rollbacks, " + c.commits.get() + " Commits");
        v.schliessen();
        warte(() -> zu.get() >= 2, 2000);
        p.pruefe("Schließen: keine aktive Sitzung, Beobachter gemeldet", v.aktiv() == null && s2.geschlossen()
                && zu.get() == 2, zu.get() + "× geschlossen");
        boolean nachZu = false;
        try {
            s2.auftrag("zu spät", a -> 1);
        } catch (IllegalStateException x) {
            nachZu = true;
        }
        p.pruefe("geschlossene Sitzung nimmt keine Aufträge", nachZu, null);

        fake.verbindenScheitert(new SQLException("ORA-01017: ungültiger Benutzername/Passwort; Anmeldung abgelehnt"));
        Throwable x = null;
        try {
            v.oeffnen(pr, "falsch".toCharArray());
        } catch (SQLException e) {
            x = e;
        }
        p.pruefe("falsches Passwort: Ausnahme und Protokoll", x != null && v.aktiv() == null
                && hat(Protokoll.Stufe.FEHLER, "ORA-01017"), String.valueOf(x));
        fake.verbindenScheitert(null);
        String probe = v.testen(pr, "x".toCharArray());
        p.pruefe("Testen meldet Ziel und Version, schließt wieder", probe.equals("MEDIADB@PDBORCL · 21.3.0.0.0")
                && fake.letzte().zu && v.aktiv() == null, probe);

        char[] hintergrund = "geheim".toCharArray();
        AtomicReference<Sitzung> rueck = new AtomicReference<>();
        AtomicBoolean rueckEdt = new AtomicBoolean();
        v.oeffnenImHintergrund(pr, hintergrund, new Verbindungen.Rueckmeldung() {
            @Override
            public void geoeffnet(Sitzung neu) {
                rueckEdt.set(SwingUtilities.isEventDispatchThread());
                rueck.set(neu);
            }

            @Override
            public void gescheitert(Profil q, Exception e) {
                rueckEdt.set(SwingUtilities.isEventDispatchThread());
            }
        });
        warte(() -> rueck.get() != null, 3000);
        p.pruefe("im Hintergrund geöffnet, Rückmeldung auf dem EDT", rueck.get() != null && rueckEdt.get(), null);
        p.pruefe("Passwort danach überschrieben", new String(hintergrund).chars().allMatch(ch -> ch == 0), null);
        v.schliessen();
    }

    // ================================================================ 6 Übersicht

    private void uebersicht() throws Exception {
        FakeJdbc fake = new FakeJdbc();
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        fake.vergessen();
        Protokoll.leeren();
        AtomicReference<String> faden = new AtomicReference<>();
        Uebersicht u = s.jetzt("Übersicht", a -> {
            faden.set(Thread.currentThread().getName());
            return UebersichtLader.laden(a, s);
        });
        p.pruefe("gelesen ohne Probleme", u.probleme.isEmpty(), u.probleme.toString());
        p.pruefe("auf dem Faden der Sitzung", s.fadenName().equals(faden.get()), faden.get());
        p.pruefe("Schema: Version, Stufe, Stand", Version.SCHEMA_ERWARTET.equals(u.schemaVersion)
                && "A (A3)".equals(u.schemaStufe) && u.schemaPasst() && u.standPasst(),
                u.schemaVersion + " · " + u.schemaStufe + " · " + u.schemaStand);
        p.pruefe("sechs Quellen, alle OK", u.quellen.size() == 6 && u.quellen.stream().allMatch(Uebersicht.Quelle::ok),
                u.quellen.size() + " Quellen");
        p.pruefe("Mediatabellen: eine angelegt, ein Entwurf", u.angelegt() == 1 && u.entwuerfe() == 1,
                u.angelegt() + " / " + u.entwuerfe());
        p.gleich("Medien", 40L, u.medien);
        p.gleich("davon Filme", 40L, u.jeArt.get("FILM"));
        p.pruefe("Fassungen je Speicherart", u.fassungen("BFILE").anzahl() == 80 && u.fassungen("BLOB").anzahl() == 40
                && u.fassungen("URL").anzahl() == 1 && u.fassungen("BLOB").bytes() == 1_242_449L,
                u.jeSpeicherart.toString());
        p.pruefe("Ladelauf", u.lauf != null && u.lauf.id() == 1 && u.lauf.dateien() == 40 && u.lauf.fehler() == 0,
                String.valueOf(u.lauf));
        p.pruefe("Oracle Text und ORDX", u.ctxapp && "1.0.0".equals(u.ordxVersion), u.ctxapp + " · " + u.ordxVersion);
        p.pruefe("Platz", u.belegtBytes == 20_971_520L && u.kontingent.get("MEDIADB_DATA") == -1L,
                u.jeTablespace + " " + u.kontingent);
        List<FakeJdbc.Anweisung> anw = fake.ausgefuehrt();
        long imProtokoll = Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql).count();
        p.gleich("zehn Anweisungen", 10, anw.size());
        p.gleich("alle im Protokoll", (long) anw.size(), imProtokoll);

        Umgebungscheck.Lokal gut = new Umgebungscheck.Lokal(21, "21.0.8 (Oracle)", new File("C:/VLC"));
        List<Punkt> punkte = Umgebungscheck.pruefen(gut, u);
        p.gleich("vierzehn Prüfpunkte", 14, punkte.size());
        p.pruefe("alle OK", punkte.stream().allMatch(q -> q.ampel() == Ampel.OK), text(punkte));

        // Störfälle
        p.gleich("ohne Datenbank: Datenbank offen", Ampel.OFFEN, punkt(Umgebungscheck.pruefen(gut, null), "Datenbank"));
        p.gleich("ohne VLC: Warnung", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(new Umgebungscheck.Lokal(21, "21",
                null), null), "VLC"));
        p.gleich("Java 17: Fehler", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(new Umgebungscheck.Lokal(17, "17",
                null), null), "Java"));

        fake.scheitert("mdb_info.version", "ORA-00904: \"MDB_INFO\".\"VERSION\": ungültiger Bezeichner");
        Uebersicht ohne = s.jetzt("ohne Schema", a -> UebersichtLader.laden(a, s));
        p.pruefe("ohne MDB_INFO: Rest trotzdem gelesen", !ohne.schemaDa() && ohne.medien == 40
                && ohne.probleme.size() == 1 && ohne.probleme.get(0).startsWith("Schema: ORA-00904"),
                ohne.probleme.toString());
        p.gleich("ohne MDB_INFO: Fehler", Ampel.FEHLER, punkt(Umgebungscheck.pruefen(gut, ohne), "Schema MEDIADB"));
        p.gleich("ohne MDB_INFO: Statuszeile", "Schema MEDIADB fehlt", Hauptfenster.schemaText(ohne));

        fake.mediadb().antwort("mdb_info.version", (q, b) -> FakeJdbc.zeilen(new Object[] {"0.2.0", "A", "A2", "A2-2"}));
        Uebersicht alt = s.jetzt("altes Schema", a -> UebersichtLader.laden(a, s));
        List<Punkt> altP = Umgebungscheck.pruefen(gut, alt);
        p.pruefe("altes Schema: Fehler mit der erwarteten Version", punkt(altP, "Schema MEDIADB") == Ampel.FEHLER
                && hinweis(altP, "Schema MEDIADB").contains("erwartet " + Version.SCHEMA_ERWARTET),
                hinweis(altP, "Schema MEDIADB"));
        fake.mediadb().antwort("mdb_info.version", (q, b) -> FakeJdbc.zeilen(new Object[] {Version.SCHEMA_ERWARTET, "A",
            "A3", "A0-0"}));
        Uebersicht stand = s.jetzt("anderer Stand", a -> UebersichtLader.laden(a, s));
        p.gleich("gleiche Version, anderer Stand: Warnung", Ampel.WARNUNG,
                punkt(Umgebungscheck.pruefen(gut, stand), "Schema MEDIADB"));

        fake.mediadb().antwort("FROM mdb_v_quelle", (q, b) -> FakeJdbc.zeilen(
                FakeJdbc.quelle("VIDEOS_ORD", "LESEN", "x"), new Object[] {"MEDIEN", "Eigene Medien", "SCHREIBEN",
                    "MEDIADB_MEDIEN", "C:\\medien", "NICHT_BESCHREIBBAR|Zugriff verweigert"}));
        Uebersicht zu = s.jetzt("Quelle gestört", a -> UebersichtLader.laden(a, s));
        List<Punkt> zuP = Umgebungscheck.pruefen(gut, zu);
        p.pruefe("gestörte Quelle: Fehler mit Zustand und Hinweis", punkt(zuP, "Quelle MEDIEN") == Ampel.FEHLER
                && hinweis(zuP, "Quelle MEDIEN").contains("NICHT_BESCHREIBBAR: Zugriff verweigert")
                && punkt(zuP, "Quelle VIDEOS_ORD") == Ampel.OK, hinweis(zuP, "Quelle MEDIEN"));

        fake.mediadb().scheitert("ordx.ordx_info", "ORA-00904: \"ORDX\".\"ORDX_INFO\": ungültiger Bezeichner");
        Uebersicht ohneOrdx = s.jetzt("ohne ORDX", a -> UebersichtLader.laden(a, s));
        p.pruefe("ohne ORDX: kein Problem, nur ein Hinweis", ohneOrdx.probleme.isEmpty()
                && punkt(Umgebungscheck.pruefen(gut, ohneOrdx), "ORDX") == Ampel.INFO, ohneOrdx.probleme.toString());

        fake.mediadb();
        Uebersicht w = s.jetzt("frisch", a -> UebersichtLader.laden(a, s));
        w.ctxapp = false;
        p.gleich("ohne CTXAPP", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Oracle Text"));
        w.dba = true;
        p.gleich("mit DBA-Rolle", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Sitzung"));
        w.dba = false;
        w.benutzer = "SYSTEM";
        p.gleich("als anderer Benutzer", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Sitzung"));
        w.kontingent.put("MEDIADB_DATA", 22_000_000L);
        p.gleich("Kontingent fast voll", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Belegter Platz"));
        w.lauf = new Uebersicht.Ladelauf(2, "ERKLAERVIDEO", "LAEUFT", "24.12.2026 22:00", 3, 0, 0, 0, 0);
        p.gleich("Lauf nicht beendet", Ampel.WARNUNG, punkt(Umgebungscheck.pruefen(gut, w), "Letzter Ladelauf"));
        w.lauf = new Uebersicht.Ladelauf(3, "ERKLAERVIDEO", "FERTIG", "24.12.2026 22:00", 3, 38, 0, 0, 2);
        List<Punkt> mitFehler = Umgebungscheck.pruefen(gut, w);
        p.pruefe("Lauf mit Fehlern", punkt(mitFehler, "Letzter Ladelauf") == Ampel.WARNUNG
                && hinweis(mitFehler, "Letzter Ladelauf").contains("40 Dateien, 2 Fehler"),
                hinweis(mitFehler, "Letzter Ladelauf"));
        w.lauf = null;
        p.gleich("kein Ladelauf", Ampel.INFO, punkt(Umgebungscheck.pruefen(gut, w), "Letzter Ladelauf"));
        p.pruefe("Größen lesbar", Umgebungscheck.groesse(512).equals("512 Byte")
                && Umgebungscheck.groesse(139_198_464L).endsWith(" MB"), Umgebungscheck.groesse(139_198_464L));

        Umgebungscheck.Lokal hier = Umgebungscheck.lokal();
        List<Punkt> lokal = Umgebungscheck.pruefen(hier, null);
        p.gleich("hier: Java", Ampel.OK, punkt(lokal, "Java"));
        p.info("hier: VLC " + punkt(lokal, "VLC") + " – " + hinweis(lokal, "VLC"));
        v.schliessen();
    }

    // ================================================================ 7 Hauptfenster

    private void hauptfenster() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Hauptfenster nicht geprüft");
            return;
        }
        AtomicReference<Throwable> edtFehler = new AtomicReference<>();
        Thread.UncaughtExceptionHandler vorher = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> edtFehler.compareAndSet(null, e));

        FakeJdbc fake = new FakeJdbc();
        Verbindungen v = new Verbindungen(fake.fabrik());
        ProfilAblage ablage = new ProfilAblage();
        ablage.ersterStart();
        SpeicherTresor tresor = new SpeicherTresor();
        Einstellungen e = new Einstellungen(new File(heim, "fenster.properties"));
        Thema.NAUTIK.anwenden();
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(e, ablage, tresor, v);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        Thread.sleep(600);

        // Befehle
        List<String> tasten = h.tasten();
        p.pruefe("Tasten ohne Fehler", h.befehle().tastenFehler().isEmpty(), h.befehle().tastenFehler().toString());
        p.pruefe("Tasten eindeutig", new HashSet<>(tasten).size() == tasten.size(), tasten.toString());
        p.pruefe("Menüs Datei, Verbindung, Ansicht, Module, Hilfe", h.befehle().gruppen().containsAll(
                Arrays.asList("Datei", "Verbindung", "Ansicht", "Module", "Hilfe"))
                && h.menue().getMenuCount() >= 5, h.befehle().gruppen().toString());
        p.pruefe("Alt+1 … Alt+7 und Alt+0", tasten.containsAll(Arrays.asList("alt 1", "alt 7", "alt 0")), null);
        p.gleich("Befehlsleiste mit sieben Befehlen", 7, h.befehlsleiste().anzahl());
        p.pruefe("ohne Verbindung: Trennen und Abbrechen ruhen", !h.befehle().finde("verbindung.trennen").geht()
                && !h.befehle().finde("verbindung.abbrechen").geht() && h.befehle().finde("verbindung.verbinden").geht(),
                null);

        // Module
        List<String> katalog = new ArrayList<>();
        for (Modulkatalog.Eintrag k : Modulkatalog.ALLE) {
            katalog.add(k.kennung());
        }
        p.gleich("sieben Module in der Reihenfolge des Katalogs", katalog, h.modulleiste().kennungen());
        p.gleich("Abschnitte der Modulleiste", Arrays.asList(Hauptfenster.ABSCHNITT_STUDIO),
                h.modulleiste().abschnitte());
        long geplant = h.module().stream().filter(Modul::geplant).count();
        p.pruefe("Start, Mediatabellen, Bibliothek, Betrachter und Suche gebaut; geplant ist nur noch " + Pruefstand.GEPLANT,
                geplant == Pruefstand.GEPLANT.size()
                && !h.modul("tabellen").geplant() && !h.modul("bibliothek").geplant() && !h.modul("betrachter").geplant()
                && !h.modul("start").geplant(), geplant + " geplant");

        // Dock
        p.gleich("Mitte: Start", "[start]", kennungen(h.dock().ansichten(Zone.MITTE)));
        p.gleich("unten: Protokoll", "[protokoll]", kennungen(h.dock().ansichten(Zone.UNTEN)));
        p.pruefe("links und rechts leer", h.dock().ansichten(Zone.LINKS).isEmpty()
                && h.dock().ansichten(Zone.RECHTS).isEmpty(), null);

        // Start ohne Datenbank
        StartModul start = h.start();
        p.gleich("Karte Medien ohne Verbindung", "–", start.karte("Medien").angezeigt());
        p.gleich("Umgebungscheck: Datenbank offen", Ampel.OFFEN, punkt(start.ampeln().punkte(), "Datenbank"));
        p.pruefe("Unterzeile: nicht verbunden", start.unterzeile().startsWith("Nicht verbunden"), start.unterzeile());
        p.pruefe("sechs Kacheln, geplant nur noch " + Pruefstand.GEPLANT, start.kacheln().size() == 6
                && start.kacheln().stream().filter(Kachel::geplant).count() == Pruefstand.GEPLANT.size(), null);
        p.pruefe("Statuszeile: erwartetes Schema, nicht verbunden", h.statuszeile().schema().contains(Version.SCHEMA_ERWARTET + " erwartet")
                && h.statuszeile().sitzung().isEmpty(), h.statuszeile().schema());

        // Module wechseln
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.betrachter").ausfuehren());
        p.pruefe("Befehl „Betrachter“ öffnet das Modul, Statuszeile ohne „geplant“", vorn(h).equals("betrachter")
                && "betrachter".equals(h.modulleiste().gewaehlt()) && !h.statuszeile().meldung().contains("geplant"),
                vorn(h) + " · " + h.statuszeile().meldung());
        SwingUtilities.invokeAndWait(() -> start.kacheln().stream().filter(k -> k.titel().equals("Bibliothek"))
                .findFirst().get().klicken());
        p.gleich("Kachel öffnet die Bibliothek", "bibliothek", vorn(h));
        SwingUtilities.invokeAndWait(() -> h.modulleiste().waehlen("suche"));
        p.gleich("Modulleiste öffnet die Suche", "suche", vorn(h));
        SwingUtilities.invokeAndWait(() -> h.dock().zeigen("start"));
        p.gleich("Reiter im Dock führt die Modulleiste nach", "start", h.modulleiste().gewaehlt());
        SwingUtilities.invokeAndWait(() -> {
            h.frame().toFront();
            h.frame().requestFocus();
        });
        Thread.sleep(300);
        boolean[] verbraucht = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            KeyEvent ke = new KeyEvent(h.frame().getRootPane(), KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                    InputEvent.ALT_DOWN_MASK, KeyEvent.VK_4, KeyEvent.CHAR_UNDEFINED);
            verbraucht[0] = h.tastenVerteiler().dispatchKeyEvent(ke);
        });
        if (verbraucht[0]) {
            p.gleich("Alt+4 holt den Betrachter", "betrachter", vorn(h));
        } else {
            p.info("Alt+4 nicht übernommen (das Fenster hatte keinen Fokus) – Taste nicht gewertet");
        }
        p.gleich("vier Module offen", "[start, betrachter, bibliothek, suche]", kennungen(h.dock().ansichten(Zone.MITTE)));

        // Verbinden (ohne Dialog: das Profil direkt, wie nach der Profilwahl)
        SwingUtilities.invokeAndWait(() -> h.modulOeffnen("start"));
        int ladungen = start.ladungen();
        Profil profil = ablage.liste().get(0);
        Thread verbinder = new Thread(() -> {
            try {
                v.oeffnen(profil, "x".toCharArray());
            } catch (SQLException x) {
                edtFehler.compareAndSet(null, x);
            }
        }, "probe-verbinden");
        verbinder.start();
        verbinder.join(5000);
        warte(() -> h.sitzung() != null && start.ladungen() > ladungen && !start.laedt(), 5000);
        Thread.sleep(400);
        p.pruefe("verbunden, Statuszeile zeigt die Sitzung", h.sitzung() != null
                && h.statuszeile().sitzung().startsWith("MEDIADB@PDBORCL"), h.statuszeile().sitzung());
        p.gleich("Mediatabellen", "1", start.karte("Mediatabellen").angezeigt());
        p.gleich("dazu der Entwurf", "dazu 1 Entwurf", start.karte("Mediatabellen").untertitel());
        p.gleich("Medien", "40", start.karte("Medien").angezeigt());
        p.gleich("Medien je Art", "40 Film · 0 Ton · 0 Bild · 0 Dok.", start.karte("Medien").untertitel());
        p.gleich("Verweise", "80", start.karte("Verweise").angezeigt());
        p.pruefe("Verweise: Größe", start.karte("Verweise").untertitel().startsWith("BFILE · 1,25 GB"),
                start.karte("Verweise").untertitel());
        p.gleich("Eingelagert", "40", start.karte("Eingelagert").angezeigt());
        p.gleich("Adressen", "1", start.karte("Adressen").angezeigt());
        p.pruefe("Belegt", start.karte("Belegt").angezeigt().endsWith(" MB"), start.karte("Belegt").angezeigt());
        p.pruefe("Ladelauf", start.laufText().contains("Lauf 1") && start.laufText().contains("FERTIG")
                && start.laufText().contains("40 geladen"), start.laufText());
        List<Punkt> db = start.ampeln().punkte().subList(2, start.ampeln().punkte().size());
        p.pruefe("Umgebungscheck: Datenbankteil OK", db.size() == 12 && db.stream().allMatch(q -> q.ampel() == Ampel.OK),
                text(db));
        p.info("Umgebungscheck lokal: " + text(start.ampeln().punkte().subList(0, 2)));
        p.gleich("Statuszeile: Schema und Stand", "MEDIADB " + Version.SCHEMA_ERWARTET + " (" + Version.SCHEMA_STAND + ")",
                h.statuszeile().schema());
        p.pruefe("verbunden: Trennen möglich", h.befehle().finde("verbindung.trennen").geht(), null);
        Map<String, Integer> faeden = fake.faeden();
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", faeden.keySet().stream()
                .allMatch(f -> f.startsWith("mediadbstudio-db-")), faeden.toString());
        p.pruefe("Protokollansicht zeigt Verbinden und Anweisungen", h.protokollAnsicht().inhalt().contains("Verbunden")
                && h.protokollAnsicht().inhalt().contains("FROM mdb_mediatabelle"), null);

        int vorF5 = start.ladungen();
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        warte(() -> start.ladungen() > vorF5 && !start.laedt(), 5000);
        p.pruefe("F5 liest neu", start.ladungen() > vorF5, null);

        // Bild
        SwingUtilities.invokeAndWait(() -> ((JScrollPane) start.ansicht()).getVerticalScrollBar().setValue(0));
        Thread.sleep(700);
        BufferedImage bild = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        p.pruefe("Hauptfenster gezeichnet", nichtLeer(bild), bild.getWidth() + "×" + bild.getHeight());
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "b1_hauptfenster.png"));
        }

        // Thema
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.thema").ausfuehren());
        p.pruefe("Strg+T wechselt zu Labor, Statuszeile folgt", Thema.aktuell() == Thema.LABOR
                && Thema.LABOR.name.equals(h.statuszeile().thema()), h.statuszeile().thema());
        p.pruefe("Schalter „Labor“ an", h.befehle().finde("thema.labor").an() && !h.befehle().finde("thema.nautik").an(),
                null);

        // Trennen
        FakeJdbc.Verbindung c = fake.letzte();
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        Thread.sleep(200);
        p.pruefe("getrennt: Verbindung zu, ROLLBACK, kein COMMIT", h.sitzung() == null && c.zu
                && c.rollbacks.get() >= 1 && c.commits.get() == 0, c.rollbacks.get() + " Rollbacks");
        p.pruefe("getrennt: Karten leer, Statuszeile ohne Sitzung", "–".equals(start.karte("Medien").angezeigt())
                && h.statuszeile().sitzung().isEmpty(), null);

        // Über
        UeberDialog[] ueber = new UeberDialog[1];
        SwingUtilities.invokeAndWait(() -> ueber[0] = new UeberDialog(h.frame()));
        p.gleich("Über: Version und Stufe", Version.STUDIO + " · Stufe " + Version.STUFE,
                ueber[0].angaben().get("Version"));
        SwingUtilities.invokeAndWait(() -> ueber[0].dialog().dispose());

        // Beenden und wiederherstellen
        SwingUtilities.invokeAndWait(() -> h.modulOeffnen("suche"));
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        Einstellungen gelesen = new Einstellungen(new File(heim, "fenster.properties"));
        p.gleich("gemerkte Module", "bibliothek,betrachter,suche", gelesen.text("module.offen", null));
        p.gleich("gemerktes Thema", Thema.LABOR.schluessel(), gelesen.text("thema", null));
        Thema.NAUTIK.anwenden();
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(gelesen, ablage, tresor, v);
            hf[0].zeigen();
        });
        Hauptfenster h2 = hf[0];
        Thread.sleep(500);
        p.gleich("nach Neustart: Module wieder offen", "[start, bibliothek, betrachter, suche]",
                kennungen(h2.dock().ansichten(Zone.MITTE)));
        p.gleich("nach Neustart: Suche vorn", "suche", vorn(h2));
        p.gleich("nach Neustart: Thema Labor", Thema.LABOR, Thema.aktuell());
        SwingUtilities.invokeAndWait(() -> {
            h2.beenden();
            h2.frame().dispose();
        });
        Thema.NAUTIK.anwenden();
        Thread.sleep(200);
        Thread.setDefaultUncaughtExceptionHandler(vorher);
        Throwable t = edtFehler.get();
        p.pruefe("keine Ausnahme auf dem EDT", t == null, t == null ? null : t.toString());
    }

    // ================================================================ 8 Symbol

    private void symbol() throws Exception {
        List<BufferedImage> bilder = Programmsymbol.bilder();
        p.gleich("Symbol in neun Größen", Programmsymbol.GROESSEN.length, bilder.size());
        BufferedImage gross = Programmsymbol.malen(256);
        int ecke = gross.getRGB(0, 0) >>> 24;
        int mitte = gross.getRGB(128, 128) >>> 24;
        p.pruefe("Ecken durchsichtig, Mitte deckend", ecke == 0 && mitte == 255, "Alpha " + ecke + " / " + mitte);
        p.pruefe("16 Pixel gemalt", nichtLeer(Programmsymbol.malen(16)), null);
        File ico = new File(heim, "probe.ico");
        SymbolExport.ico(ico, SymbolExport.GROESSEN);
        byte[] b = Files.readAllBytes(ico.toPath());
        p.pruefe("ICO-Kopf mit sieben Bildern", b.length > 100 && b[0] == 0 && b[1] == 0 && b[2] == 1 && b[4] == 7,
                b.length + " Byte");
        File paket = new File("packaging/MediaDB_Studio.ico");
        if (new File("build.xml").isFile()) {
            p.pruefe("packaging/MediaDB_Studio.ico liegt bereit", paket.isFile(), paket.length() + " Byte");
            String build = new String(Files.readAllBytes(new File("build.xml").toPath()), StandardCharsets.UTF_8);
            p.pruefe("build.xml hat das Ziel exe", build.contains("<target name=\"exe\"")
                    && build.contains("MediaDB_Studio.ico"), null);
        } else {
            p.info("nicht im Projektordner gestartet – Paketierung nicht geprüft");
        }
    }

    // ================================================================ Hilfen

    private static boolean hat(Protokoll.Stufe stufe, String teil) {
        return Protokoll.eintraege().stream().anyMatch(e -> e.stufe == stufe && e.text.contains(teil));
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws InterruptedException {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        // Ereignisse auf dem EDT abarbeiten lassen
        try {
            SwingUtilities.invokeAndWait(() -> {
            });
        } catch (java.lang.reflect.InvocationTargetException x) {
            throw new IllegalStateException(x);
        }
    }

    private static Ampel punkt(List<Punkt> l, String name) {
        for (Punkt q : l) {
            if (q.name().equals(name)) {
                return q.ampel();
            }
        }
        return null;
    }

    private static String hinweis(List<Punkt> l, String name) {
        for (Punkt q : l) {
            if (q.name().equals(name)) {
                return q.hinweis();
            }
        }
        return "";
    }

    private static String text(List<Punkt> l) {
        StringBuilder s = new StringBuilder();
        for (Punkt q : l) {
            if (s.length() > 0) {
                s.append("; ");
            }
            s.append(q.name()).append(' ').append(q.ampel());
            if (q.ampel() != Ampel.OK) {
                s.append(" (").append(q.hinweis()).append(')');
            }
        }
        return s.toString();
    }

    private static String kennungen(List<Ansicht> l) {
        List<String> k = new ArrayList<>();
        for (Ansicht a : l) {
            k.add(a.kennung());
        }
        return k.toString();
    }

    private static String vorn(Hauptfenster h) {
        Ansicht a = h.dock().vorne(Zone.MITTE);
        return a == null ? "" : a.kennung();
    }

    private static boolean nichtLeer(BufferedImage b) {
        int erste = b.getRGB(0, 0);
        for (int y = 0; y < b.getHeight(); y += 7) {
            for (int x = 0; x < b.getWidth(); x += 7) {
                if (b.getRGB(x, y) != erste) {
                    return true;
                }
            }
        }
        return false;
    }
}
