package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.betrachter.D2Zugang;
import com.dan.mediadbstudio.betrachter.E2Betrachter;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.Probeabspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.D1Bibliothek;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.suche.E2Zugang;
import com.dan.mediadbstudio.suche.Suchausdruck;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe E2 – das Modul „Suche“, ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <ol>
 *   <li>Das Modul für sich: nichts beim Verbinden, Katalog und Stand beim Zeigen, Suchen, Pillen, Bereiche, der
 *       rohe Ausdruck, Fehler, Öffnen am Anfang und an einer Stelle, „In der Bibliothek zeigen“, Pflege,
 *       Vorschaubilder.</li>
 *   <li>Im Hauptfenster: Die Suche ist gebaut, stellt beim Verbinden keine Anweisung; ein Klick auf eine Marke
 *       öffnet den Film im Betrachter an der Stelle; „In der Bibliothek zeigen“ wählt das Medium dort.</li>
 *   <li>Der Sprung mit VLC, wenn es da ist: ein Film von zehn Sekunden, geöffnet bei 0:08, dann gesprungen zu
 *       0:02.</li>
 * </ol>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; im Hauptfenster spielt ein
 * Stellvertreter, im dritten Abschnitt VLC (stumm, etwa fünf Sekunden). Bilder: {@code docs/pruefung/e2_suche.png}, {@code e2_hauptfenster.png}.
 * Protokoll: {@code docs/pruefung/e2_smoketest.txt}.</p>
 */
public final class E2SmokeTest {

    private E2SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-e2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        System.setProperty(Vlc.PROP_TON, "aus");
        Pruefer p = new Pruefer("MediaDB_Studio · E2 SmokeTest – Modul Suche, ohne Datenbank");
        try {
            if (GraphicsEnvironment.isHeadless()) {
                p.info("kein Bildschirm – das Modul wird nicht geprüft");
            } else {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
                modul(p, C1SmokeTest.melder(p));
                hauptfenster(p, heim);
                mitVlc(p);
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        }
        Vlc.beenden();
        System.exit(p.ende("e2_smoketest.txt"));
    }

    /** Die Antworten der Datenbank auf die Suche: zwei Medien, drei Marken; dazu der Stand der Indizes. */
    private static void antworten(FakeJdbc fake) {
        fake.antwort("from mdb_suche_v", (q, b) -> FakeJdbc.zeilen(
                new Object[] {"ERKLAERVIDEO", "MEDIEN", "ERKLAERVIDEO_SX", "INDEXED", new BigDecimal(0),
                    new BigDecimal(0), null},
                new Object[] {"ERKLAERVIDEO", "MARKEN", "ERKLAERVIDEO_MARKE_SX", "INDEXED", new BigDecimal(0),
                    new BigDecimal(0), null}));
        fake.antwort("ctx_doc.snippet(index_name", (q, b) -> FakeJdbc.zeilen(
                new Object[] {new BigDecimal(15), "VIDEOS_GEOTIFF/E05", "Thesaurus", "FILM", new BigDecimal(34),
                    "Ein [[Thesaurus]] kennt Oberbegriffe und Unterbegriffe. … im Query-Labor erweitert der"
                    + " [[Thesaurus]] die Suche um verwandte Wörter, ohne dass jemand sie eintippen muss."},
                new Object[] {new BigDecimal(5), "VIDEOS_CTX/E05", "Thesaurus", "FILM", new BigDecimal(89),
                    "Der [[Thesaurus]] zeigt verwandte Wörter &amp; Begriffe als Netz."}));
        fake.antwort("_marke where contains(text", (q, b) -> FakeJdbc.zeilen(
                new Object[] {new BigDecimal(5), "KAPITEL", new BigDecimal(8000), "Thesaurus laden", new BigDecimal(40)},
                new Object[] {new BigDecimal(5), "TEXT", new BigDecimal(39000),
                    "Der Thesaurus kennt verwandte Wörter, hier als Netz.", new BigDecimal(30)},
                new Object[] {new BigDecimal(15), "TEXT", new BigDecimal(12000), "Im Thesaurus stehen die Begriffe.",
                    new BigDecimal(30)}));
    }

    private static FakeJdbc.Anweisung letzte(FakeJdbc fake, String teil) {
        FakeJdbc.Anweisung aus = null;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(java.util.Locale.ROOT).contains(teil)) {
                aus = a;
            }
        }
        return aus;
    }

    private static int zaehle(FakeJdbc fake, String teil) {
        int n = 0;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(java.util.Locale.ROOT).contains(teil)) {
                n++;
            }
        }
        return n;
    }

    // ================================================================ 1 Das Modul für sich

    private static void modul(Pruefer p, Melder melder) throws Exception {
        p.abschnitt("1 Das Modul für sich");
        FakeJdbc fake = new FakeJdbc();
        antworten(fake);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Modul m = E2Zugang.neu();
        p.pruefe("gebaut, Stufe E, ohne Sitzung: „Nicht verbunden“, kein Schalter frei", !m.geplant()
                && "E".equals(m.stufe()) && E2Zugang.unterzeile(m).startsWith("Nicht verbunden")
                && E2Zugang.schalter(m).isEmpty(), E2Zugang.unterzeile(m) + " · " + E2Zugang.schalter(m));
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        fake.vergessen();
        SwingUtilities.invokeAndWait(() -> m.sitzungGeaendert(s));
        Thread.sleep(150);
        p.gleich("beim Verbinden stellt das Modul keine Anweisung", 0, fake.ausgefuehrt().size());

        JFrame[] f = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            f[0] = new JFrame("E2");
            f[0].getContentPane().setLayout(new BorderLayout());
            f[0].getContentPane().add(m.ansicht(), BorderLayout.CENTER);
            f[0].setSize(1500, 900);
            f[0].setVisible(true);
            m.gezeigt();
        });
        D2Ansicht.warte(() -> E2Zugang.fertig(m) && E2Zugang.stand(m).size() > 1, 5000);
        p.gleich("beim Zeigen: Katalog und Stand der Indizes", "[ERKLAERVIDEO,   Medien: bereit,   Marken: bereit]",
                E2Zugang.stand(m).toString());
        p.gleich("eine Pille je angelegter Mediatabelle, „Alle“ gewählt", "Alle Mediatabellen, Erklärvideos · *",
                E2Zugang.pillen(m));
        p.gleich("die Pillen für den Bereich, „Alles“ gewählt", "Alles, Titel, Schlagworte, Kurzbeschreibung, Kapitel,"
                + " Gesprochener Text, Schritte, Kopfzeilen · *", E2Zugang.bereiche(m));
        p.pruefe("die Unterzeile nennt, was durchsuchbar ist", E2Zugang.unterzeile(m).endsWith("1 Mediatabelle"
                + " durchsuchbar"), E2Zugang.unterzeile(m));
        p.gleich("frei: Suchen und die Pflege; Ansehen erst mit einem Treffer", "Suchen Abgleichen Neu Aktualisieren",
                E2Zugang.schalter(m));

        fake.vergessen();
        E2Zugang.suche(m, "   ", false);
        p.gleich("leere Suchzeile: ein Hinweis, keine Anweisung", "Es fehlt ein Suchwort. · 0", E2Zugang.meldung(m)
                + " · " + fake.ausgefuehrt().size());

        int vorher = E2Zugang.suchen(m);
        E2Zugang.suche(m, "Thesaurus", false);
        D2Ansicht.warte(() -> E2Zugang.suchen(m) > vorher && E2Zugang.fertig(m), 8000);
        p.gleich("„Thesaurus“: zwei Medien, das besser bewertete zuerst, jedes mit seinen Marken",
                "VIDEOS_CTX/E05 89 K8000 T39000 | VIDEOS_GEOTIFF/E05 34 T12000", E2Zugang.treffer(m));
        FakeJdbc.Anweisung medien = letzte(fake, "contains(m.kennung");
        Suchausdruck q = Suchausdruck.aus("Thesaurus");
        p.pruefe("gefragt wurde mit der Stufenfolge, ohne Bereich", medien != null && medien.binde().contains(
                q.fuerMedien(null)) && medien.binde().contains(q.fuerAusschnitt()), medien == null ? "keine"
                : String.valueOf(medien.binde().get(5)));
        p.gleich("die Pillen zählen die Treffer", "Alle Mediatabellen 2, Erklärvideos 2 · *", E2Zugang.pillen(m));
        p.pruefe("die Unterzeile fasst zusammen", E2Zugang.unterzeile(m).contains("„Thesaurus“: 2 Medien, 3 Stellen"),
                E2Zugang.unterzeile(m));
        p.gleich("der erste Treffer ist gewählt, „Ansehen“ und „In der Bibliothek zeigen“ sind frei", "0 · Suchen"
                + " Ansehen Bibliothek Abgleichen Neu Aktualisieren", E2Zugang.gewaehlt(m) + " · "
                + E2Zugang.schalter(m));
        D2Ansicht.warte(() -> E2Zugang.bilder(m) == 2, 5000);
        p.gleich("beide Treffer haben ihr Vorschaubild", 2, E2Zugang.bilder(m));
        Thread.sleep(200);
        D2Ansicht.bild(f[0].getRootPane(), "e2_suche.png", melder);

        E2Zugang.RUFE.clear();
        E2Zugang.klick(m, 0, 1, 1);
        D2Ansicht.warte(() -> !E2Zugang.RUFE.isEmpty() && E2Zugang.fertig(m), 5000);
        p.gleich("Klick auf die zweite Marke des ersten Treffers: öffnet das Medium an dieser Stelle",
                "[öffnen ERKLAERVIDEO VIDEOS_CTX/E05 39000]", E2Zugang.RUFE.toString());
        E2Zugang.RUFE.clear();
        E2Zugang.klick(m, 1, -1, 2);
        D2Ansicht.warte(() -> !E2Zugang.RUFE.isEmpty() && E2Zugang.fertig(m), 5000);
        p.gleich("Doppelklick auf den zweiten Treffer: wählt ihn und öffnet ihn am Anfang",
                "1 · [öffnen ERKLAERVIDEO VIDEOS_GEOTIFF/E05 null]", E2Zugang.gewaehlt(m) + " · " + E2Zugang.RUFE);
        E2Zugang.RUFE.clear();
        E2Zugang.inBibliothek(m);
        p.gleich("„In der Bibliothek zeigen“ nennt Mediatabelle und Medium", "[zeigen ERKLAERVIDEO 15]",
                E2Zugang.RUFE.toString());

        fake.vergessen();
        int n1 = E2Zugang.suchen(m);
        E2Zugang.bereich(m, "TITEL");
        D2Ansicht.warte(() -> E2Zugang.suchen(m) > n1 && E2Zugang.fertig(m), 8000);
        FakeJdbc.Anweisung imTitel = letzte(fake, "contains(m.kennung");
        p.pruefe("Bereich „Titel“: sucht sofort neu, jede Stufe im Bereich, und fragt keine Marken", imTitel != null
                && imTitel.binde().contains(q.fuerMedien("TITEL")) && zaehle(fake, "_marke where contains") == 0
                && E2Zugang.treffer(m).equals("VIDEOS_CTX/E05 89 | VIDEOS_GEOTIFF/E05 34"), E2Zugang.treffer(m));
        int n2 = E2Zugang.suchen(m);
        E2Zugang.bereich(m, "GESPROCHENER_TEXT");
        D2Ansicht.warte(() -> E2Zugang.suchen(m) > n2 && E2Zugang.fertig(m), 8000);
        p.gleich("Bereich „Gesprochener Text“: nur die gesprochenen Marken, nicht das Kapitel",
                "VIDEOS_CTX/E05 89 T39000 | VIDEOS_GEOTIFF/E05 34 T12000", E2Zugang.treffer(m));
        int n3 = E2Zugang.suchen(m);
        E2Zugang.bereich(m, "*");
        D2Ansicht.warte(() -> E2Zugang.suchen(m) > n3 && E2Zugang.fertig(m), 8000);

        E2Zugang.tabelle(m, "ERKLAERVIDEO");
        p.gleich("Pille einer Mediatabelle: zeigt ihre Treffer, ohne neu zu fragen", "2 · Alle Mediatabellen 2,"
                + " Erklärvideos 2 · ERKLAERVIDEO", E2Zugang.kennungen(m).size() + " · " + E2Zugang.pillen(m));
        E2Zugang.tabelle(m, "*");

        fake.vergessen();
        int n4 = E2Zugang.suchen(m);
        E2Zugang.suche(m, "Hafen NEAR Lübeck", true);
        D2Ansicht.warte(() -> E2Zugang.suchen(m) > n4 && E2Zugang.fertig(m), 8000);
        FakeJdbc.Anweisung roh = letzte(fake, "contains(m.kennung");
        p.pruefe("Schalter „Oracle-Text-Ausdruck“: Die Eingabe geht unverändert an die Datenbank", roh != null
                && roh.binde().contains("Hafen NEAR Lübeck"), roh == null ? "keine" : String.valueOf(roh.binde()));

        fake.scheitert("contains(m.kennung", "ORA-29902: Fehler bei der Ausführung von Routine ODCIIndexStart()\n"
                + "ORA-20000: Oracle Text error:\nDRG-50901: Syntaxfehler bei Textabfrageparser in Zeile 1, Spalte 10");
        int n5 = E2Zugang.suchen(m);
        E2Zugang.suche(m, "Hafen AND", true);
        D2Ansicht.warte(() -> E2Zugang.suchen(m) > n5 && E2Zugang.fertig(m), 8000);
        p.gleich("ein kaputter Ausdruck: die Meldung von Oracle Text, die Treffer davor bleiben stehen", "DRG-50901:"
                + " Syntaxfehler bei Textabfrageparser in Zeile 1, Spalte 10 · 2", E2Zugang.meldung(m) + " · "
                + E2Zugang.kennungen(m).size());
        antworten(fake);

        fake.vergessen();
        E2Zugang.pflege(m, "Abgleichen");
        D2Ansicht.warte(() -> E2Zugang.fertig(m) && zaehle(fake, "from mdb_suche_v") > 0, 5000);
        E2Zugang.pflege(m, "Neu aufbauen");
        D2Ansicht.warte(() -> E2Zugang.fertig(m) && zaehle(fake, "from mdb_suche_v") > 1, 5000);
        List<String> rufe = new ArrayList<>();
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().startsWith("BEGIN mdb_suche")) {
                rufe.add(a.sql() + " " + a.binde());
            }
        }
        p.gleich("Pflege: ruft das Paket für jede Mediatabelle der Wahl und liest danach den Stand neu",
                "[BEGIN mdb_suche.abgleichen(?); END; [ERKLAERVIDEO], BEGIN mdb_suche.neu_aufbauen(?); END;"
                + " [ERKLAERVIDEO]] · 2", rufe + " · " + zaehle(fake, "from mdb_suche_v"));
        p.pruefe("die Meldung nennt, was fertig ist", E2Zugang.meldung(m).startsWith("Neu aufbauen fertig:"
                + " ERKLAERVIDEO"), E2Zugang.meldung(m));

        fake.antwort("from mdb_suche_v", (x, b) -> FakeJdbc.zeilen(new Object[] {"ERKLAERVIDEO", "MARKEN",
            "ERKLAERVIDEO_MARKE_SX", "FAILED", new BigDecimal(3), new BigDecimal(1), "DRG-12604: Fehler"}));
        SwingUtilities.invokeAndWait(() -> ((com.dan.mediadbstudio.suche.SucheModul) m).aktualisieren());
        D2Ansicht.warte(() -> E2Zugang.fertig(m) && E2Zugang.stand(m).toString().contains("nicht bereit"), 5000);
        p.gleich("ein Index fehlt, einer ist nicht bereit: Der Stand sagt es", "[ERKLAERVIDEO,   Marken: nicht bereit"
                + " (FAILED) · 3 ausstehend · 1 Fehler,     DRG-12604: Fehler]", E2Zugang.stand(m).toString());
        E2Zugang.suche(m, "Thesaurus", false);
        p.pruefe("ohne bereiten Index der Medien sucht das Modul nicht und sagt warum", E2Zugang.meldung(m)
                .startsWith("Keine Mediatabelle hat einen Index, der bereit ist"), E2Zugang.meldung(m));
        p.gleich("Zeit einer Marke", "0:39 · 1:02:03", E2Zugang.zeit(39_000) + " · " + E2Zugang.zeit(3_723_000));
        SwingUtilities.invokeAndWait(() -> f[0].dispose());
        v.schliessen();
    }

    // ================================================================ 3 Mit VLC

    /** Der Sprung im echten Abspieler: ein Film von zehn Sekunden aus dem Stellvertreter, gespielt von VLC. */
    private static void mitVlc(Pruefer p) throws Exception {
        p.abschnitt("3 Der Sprung mit VLC");
        Vlc.Stand stand = Vlc.stand();
        if (!stand.bereit()) {
            p.info("VLC steht nicht bereit – übersprungen: " + stand.hinweis());
            return;
        }
        FakeJdbc fake = new FakeJdbc();
        fake.inhalt(51, D2Medien.avi(640, 360, 250, 25, "MediaDB_Studio · E2"));
        antworten(fake);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        Stromzugang zugang = (tabelle, fassung) -> Datenbankstrom.oeffnen(v.nebenverbindung(
                Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung);
        JFrame[] filmfenster = new JFrame[1];
        JFrame[] suchfenster = new JFrame[1];
        Modul b = E2Betrachter.neu(s, zugang, filmfenster);
        Modul m = E2Zugang.neu((t, medium, ab) -> E2Betrachter.oeffnen(b, t, medium, ab));
        try {
            SwingUtilities.invokeAndWait(() -> {
                m.sitzungGeaendert(s);
                suchfenster[0] = new JFrame("E2");
                suchfenster[0].getContentPane().add(m.ansicht(), BorderLayout.CENTER);
                suchfenster[0].setSize(1200, 700);
                suchfenster[0].setVisible(true);
                m.gezeigt();
            });
            D2Ansicht.warte(() -> E2Zugang.fertig(m) && E2Zugang.stand(m).size() > 1, 5000);
            int n = E2Zugang.suchen(m);
            E2Zugang.suche(m, "Thesaurus", false);
            D2Ansicht.warte(() -> E2Zugang.suchen(m) > n && E2Zugang.fertig(m), 8000);
            // der erste Treffer hat die Marken 0:08 (Kapitel) und 0:39; der Film hier ist zehn Sekunden lang
            E2Zugang.klick(m, 0, 0, 1);
            E2Betrachter.Sprung hin = E2Betrachter.warteAuf(b, 7_500, 9_800, 30_000);
            p.pruefe("Klick auf die Marke bei 0:08: VLC öffnet den Film und spielt ab dort", hin.spielt()
                    && hin.meldung().startsWith("Geöffnet bei 0:08"), hin.toString());
            long weiter = E2Betrachter.laeuftWeiter(b, hin.zeitMs(), 400, 5_000);
            p.pruefe("und die Wiedergabe läuft von dort weiter", weiter >= hin.zeitMs() + 400, weiter + " ms");
            com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle tab = s.jetzt("Katalog",
                    com.dan.mediadbstudio.bibliothek.BibliothekDienst::katalog).tabelle("ERKLAERVIDEO");
            com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium medium = E2Betrachter.medium(b);
            SwingUtilities.invokeAndWait(() -> E2Betrachter.oeffnen(b, tab, medium, 2_000L));
            E2Betrachter.Sprung zurueck = E2Betrachter.warteAuf(b, 1_800, 4_500, 20_000);
            p.pruefe("ein zweiter Sprung, zu 0:02: derselbe Reiter, dieselbe Wiedergabe", zurueck.spielt()
                    && zurueck.ansicht() == hin.ansicht() && zurueck.meldung().startsWith("Gesprungen zu 0:02"),
                    zurueck.toString());
        } finally {
            E2Betrachter.schliessen(b, filmfenster[0]);
            SwingUtilities.invokeAndWait(() -> {
                m.sitzungGeaendert(null);
                suchfenster[0].dispose();
            });
            v.schliessen();
        }
        long bis = System.currentTimeMillis() + 5_000;
        while (Vlc.offen() > 0 && System.currentTimeMillis() < bis) {
            Thread.sleep(50);
        }
        p.gleich("kein Abspieler ist mehr offen", 0, Vlc.offen());
    }

    // ================================================================ 2 Hauptfenster

    private static void hauptfenster(Pruefer p, File heim) throws Exception {
        p.abschnitt("2 Im Hauptfenster");
        p.pruefe("Version des Studios: mindestens 0.10.0, Stufe E2 oder später", Version.mindestens("0.10.0"),
                Version.STUDIO + " · " + Version.STUFE);
        FakeJdbc fake = new FakeJdbc();
        fake.inhalt(51, com.dan.mediadbstudio.betrachter.D1Zugang.muster(2_600_000));
        antworten(fake);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Hauptfenster[] hf = new Hauptfenster[1];
        List<Probeabspieler> spieler = Collections.synchronizedList(new ArrayList<>());
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(new Einstellungen(new File(heim, "fenster.properties")), new ProfilAblage(),
                    new SpeicherTresor(), v);
            D2Zugang.probeEinsetzen(hf[0].modul("betrachter"), spieler);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        Modul suche = h.modul("suche");
        Modul b = h.modul("betrachter");
        p.gleich("die Suche ist gebaut; geplant sind noch Abgleich und Dashboard", "false · [abgleich, dashboard]",
                suche.geplant() + " · " + h.module().stream().filter(Modul::geplant).map(Modul::kennung).toList());
        SQLException[] fehler = new SQLException[1];
        Thread verbinder = new Thread(() -> {
            try {
                v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            } catch (SQLException x) {
                fehler[0] = x;
            }
        }, "probe-verbinden");
        verbinder.start();
        verbinder.join(5000);
        D2Ansicht.warte(() -> h.sitzung() != null && h.start().ladungen() > 0 && !h.start().laedt(), 5000);
        Thread.sleep(300);
        p.pruefe("verbunden, und die Suche hat dabei nichts gefragt", h.sitzung() != null && fehler[0] == null
                && zaehle(fake, "mdb_suche_v") == 0, fehler[0] + " · " + zaehle(fake, "mdb_suche_v"));
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.suche").ausfuehren());
        D2Ansicht.warte(() -> E2Zugang.fertig(suche) && E2Zugang.stand(suche).size() > 1, 5000);
        p.pruefe("Befehl „Suche“ (Alt+5) öffnet das Modul; es liest Katalog und Stand", "suche".equals(
                h.modulleiste().gewaehlt()) && zaehle(fake, "mdb_suche_v") == 1 && !h.statuszeile().meldung()
                .contains("geplant"), h.modulleiste().gewaehlt() + " · " + E2Zugang.stand(suche));
        int vorher = E2Zugang.suchen(suche);
        E2Zugang.suche(suche, "Thesaurus", false);
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > vorher && E2Zugang.fertig(suche), 8000);
        D2Ansicht.warte(() -> E2Zugang.bilder(suche) == 2, 5000);
        Thread.sleep(200);
        D2Ansicht.bild(h.frame().getRootPane(), "e2_hauptfenster.png", C1SmokeTest.melder(p));

        E2Zugang.klick(suche, 0, 1, 1);
        D2Ansicht.warte(() -> "betrachter".equals(h.modulleiste().gewaehlt()) && D2Zugang.film(b) != null
                && !D2Zugang.laedt(b) && !spieler.isEmpty() && spieler.get(0).zeitMs() > 0, 8000);
        p.gleich("Klick auf die Marke bei 0:39: Der Betrachter kommt nach vorn, der Film springt hin und spielt",
                "betrachter · 39000 · SPIELT", h.modulleiste().gewaehlt() + " · " + (spieler.isEmpty() ? "–"
                : spieler.get(0).zeitMs() + " · " + spieler.get(0).zustand()));
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.suche").ausfuehren());
        E2Zugang.klick(suche, 0, 0, 1);
        D2Ansicht.warte(() -> "betrachter".equals(h.modulleiste().gewaehlt()) && !spieler.isEmpty()
                && spieler.get(0).zeitMs() == 8000, 8000);
        p.gleich("ein zweiter Klick, auf das Kapitel bei 0:08: derselbe Reiter springt, kein zweiter Abspieler",
                "8000 · 1", (spieler.isEmpty() ? "–" : String.valueOf(spieler.get(0).zeitMs())) + " · "
                + spieler.size());

        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.suche").ausfuehren());
        E2Zugang.klick(suche, 1, -1, 1);
        E2Zugang.inBibliothek(suche);
        D2Ansicht.warte(() -> "bibliothek".equals(h.modulleiste().gewaehlt()) && D1Bibliothek.fertig(
                h.modul("bibliothek")), 8000);
        p.gleich("„In der Bibliothek zeigen“: Die Bibliothek kommt nach vorn und wählt das Medium",
                "bibliothek · VIDEOS_GEOTIFF/E05", h.modulleiste().gewaehlt() + " · " + D1Bibliothek.gewaehlt(
                h.modul("bibliothek")));
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        p.pruefe("beendet: Abspieler frei, keine Verbindung offen", spieler.stream().allMatch(Probeabspieler::geschlossen)
                && fake.offeneProgramme().isEmpty(), String.valueOf(fake.offeneProgramme()));
    }
}
