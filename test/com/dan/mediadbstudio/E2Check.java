package com.dan.mediadbstudio;

import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.E2Betrachter;
import com.dan.mediadbstudio.betrachter.E2Betrachter.Sprung;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.D1Bibliothek;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.suche.E2Zugang;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe E2 – das Modul „Suche“ gegen PDBORCL, als MEDIADB. Gespielt wird mit VLC, stumm.
 *
 * <ol>
 *   <li>Schema: Version und Stand wie erwartet – E2 braucht keinen Nachtrag. VLC steht bereit.</li>
 *   <li>Eigene Mediatabelle {@code E2CHECK}: ein Film von zehn Sekunden als BLOB mit Plakat und Textdatei (drei
 *       Kapitel, zwei Zeilen gesprochener Text), ein Bild; eine eigene Spalte „Ort“.</li>
 *   <li>Das Modul an der Datenbank: Stand der Indizes, Pillen, Suchen über alle Mediatabellen und in einer, Bereiche
 *       (auch die eigene Spalte), Wortteile, der rohe Ausdruck, die Meldung bei einem kaputten Ausdruck,
 *       Vorschaubilder, die Pflege – nur an {@code E2CHECK}.</li>
 *   <li>Der Sprung: Klick auf eine Marke öffnet den Film im Betrachter an dieser Stelle; ein zweiter Klick springt im
 *       selben Reiter. „In der Bibliothek zeigen“ wählt das Medium im Modul Bibliothek.</li>
 *   <li>Die Probedaten: „Thesaurus“ in ERKLAERVIDEO, Klick auf die erste Marke – der Film spielt ab dort. Dort wird
 *       nur gelesen.</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Der Lauf legt die Mediatabelle {@code E2CHECK} an und entfernt sie wieder; er schreibt eine Datei
 * {@code e2check_*} (die Textdatei) in den Ordner der Quelle MEDIEN und löscht sie am Ende. Während des Laufs gehen
 * Fenster auf – die Suche, der Betrachter, kurz die Bibliothek –, etwa eine Minute lang.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/e2_check.txt}, Bild: {@code docs/pruefung/e2_check_suche.png}.</p>
 */
public final class E2Check {

    private static final String PROTOKOLL = "e2_check.txt";
    private static final String T = "E2CHECK";
    private String kFilm = "e2check_film";
    private String kBild = "e2check_bild";
    private static final String TEXT = "\n== KAPITEL ==\n0:00  Ablegen\n0:04  Durch den Hafen\n0:08  Anlegen\n\n=="
            + " GESPROCHENER TEXT ==\n0:01  Wir legen ab und fahren hinaus auf die Trave.\n0:06  Links sehen Sie die"
            + " Speicher und Kräne am Hafen.\n";

    private final Pruefer p = new Pruefer("MediaDB_Studio · E2 Check – Modul Suche gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private File ordner;
    private File arbeit;
    private Mediatabelle tab;
    private long filmId;
    private long bildId;
    private boolean vlc;
    private Modul suche;
    private Modul betrachter;
    private final JFrame[] suchfenster = new JFrame[1];
    private final JFrame[] filmfenster = new JFrame[1];

    public static void main(String[] args) {
        // gespielt wird ohne Tonausgabe
        System.setProperty(Vlc.PROP_TON, "aus");
        int ergebnis = new E2Check().laufen();
        Vlc.beenden();
        System.exit(ergebnis);
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "E2 Check");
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
            p.abschnitt("1 Schema, Indizes, VLC");
            if (GraphicsEnvironment.isHeadless()) {
                p.pruefe("ein Bildschirm ist da", false, "ohne Bildschirm lässt sich das Modul nicht prüfen");
                return p.ende(PROTOKOLL);
            }
            p.gleich("mdb_info.version (E2 braucht keinen Nachtrag)", Version.SCHEMA_ERWARTET,
                    eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als SYSTEM"
                        + " @db/nachtrag_0.5.0_system.sql und danach als MEDIADB @db/nachtrag_0.5.0.sql ausführen und"
                        + " den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("die vier gemeinsamen Einstellungen der Suche", "4", eins("SELECT mdb_suche.eingerichtet FROM"
                    + " dual"));
            p.info("Indizes vor dem Lauf: " + eins("SELECT LISTAGG(tabelle || ' ' || teil || ' ' || zustand, ' · ')"
                    + " WITHIN GROUP (ORDER BY tabelle, teil DESC) FROM mdb_suche_v"));
            Vlc.Stand stand = Vlc.stand();
            vlc = stand.bereit();
            p.pruefe("VLC steht bereit", vlc, vlc ? "VLC " + stand.version() + (stand.ort() == null ? "" : " aus "
                    + stand.ort()) : stand.hinweis());
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = 'MEDIEN'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-e2check-").toFile();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            String indexVorher = probedaten ? index("ERKLAERVIDEO") : null;

            schritt("2 Eigene Mediatabelle: Film mit Marken, Bild, Spalte „Ort“", this::anlegen);
            schritt("3 Das Modul an der Datenbank", this::modul);
            schritt("4 Der Sprung in den Betrachter und in die Bibliothek", this::sprung);
            if (probedaten) {
                schritt("5 Die Probedaten: ERKLAERVIDEO", this::probedaten);
            } else {
                p.abschnitt("5 Die Probedaten: ERKLAERVIDEO");
                p.info("Die Mediatabelle ERKLAERVIDEO gibt es nicht – Abschnitt übersprungen (erst @db/laden.sql).");
            }

            p.abschnitt("6 Nichts geblieben");
            schliessen();
            long bis = System.currentTimeMillis() + 5_000;
            while (Vlc.offen() > 0 && System.currentTimeMillis() < bis) {
                Thread.sleep(50);
            }
            p.gleich("kein Abspieler ist mehr offen", 0, Vlc.offen());
            aufraeumen(false);
            p.gleich("von E2CHECK ist nichts übrig – auch kein Index und keine Tabelle von Oracle Text", "0",
                    eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE 'E2CHECK%' OR object_name LIKE"
                    + " 'DR$E2CHECK%'"));
            p.gleich("Mediatabellen, Spalten, Objekte und Text-Indizes vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
                p.gleich("die Indizes von ERKLAERVIDEO hat die Pflege des Laufs nicht angefasst", indexVorher,
                        index("ERKLAERVIDEO"));
            }
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status"
                    + " <> 'VALID'"));
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                schliessen();
                aufraeumen(false);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            v.close();
        }
        return p.ende(PROTOKOLL);
    }

    // ================================================================ 2 Anlegen

    private void anlegen() throws Exception {
        byte[] film = D2Medien.avi(640, 360, 250, 25, "MediaDB_Studio · E2 Check");
        File filmDatei = new File(arbeit, "e2check_film.avi");
        Files.write(filmDatei.toPath(), film);
        File plakatDatei = new File(arbeit, "e2check_plakat.png");
        Files.write(plakatDatei.toPath(), D1Zugang.png(640, 360, "E2 Check · Film"));
        File bildDatei = new File(arbeit, "e2check_bild.png");
        Files.write(bildDatei.toPath(), D1Zugang.png(640, 360, "E2 Check · Bild"));
        long t0 = System.nanoTime();
        s.jetzt("anlegen", a -> {
            TabellenDienst.entwerfen(a, T, "E2 Check", "Wird vom E2Check angelegt und wieder entfernt.");
            TabellenDienst.spalte(a, T, new Spalte("ORT", "Ort", "TEXT", 100, false, null, 0, false));
            TabellenDienst.anlegen(a, T);
            return null;
        });
        p.info("Mediatabelle mit ihren beiden Text-Indizes angelegt in " + ms(t0) + " ms");
        tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        filmId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern(kFilm, "Rundfahrt durch den Hafen von Lübeck",
                null, "Hafen, Schiff, Trave", null, null), Map.of("ORT", "Lübeck"), Inhalt.einlagern("Original",
                filmDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, filmId, Inhalt.einlagern("Plakat", plakatDatei), null));
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, filmId));
        String name = s.jetzt("text", a -> MedienDienst.textAnlegen(a, T, filmId, vorschlag + TEXT));
        bildId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern(kBild, "Möwen über dem Hafen", null,
                "Möwe, Ostsee", null, null), Map.of("ORT", "Kiel"), Inhalt.einlagern("Original", bildDatei), null));
        Medium m = lies(filmId);
        // die Kennungen, wie die Datenbank sie führt
        kFilm = m.kennung();
        kBild = lies(bildId).kennung();
        long kapitel = m.marken().stream().filter(x -> "KAPITEL".equals(x.art())).count();
        p.pruefe("angelegt: ein Film (" + film.length / 1024 + " KB, zehn Sekunden) mit Plakat und der Textdatei " + name
                + " – drei Kapitel, zwei Zeilen gesprochener Text – und ein Bild", m.fassungen().size() == 2
                && kapitel == 3 && m.marken().size() == 5 && bildId > 0, m.fassungen().size() + " Fassungen · "
                + kapitel + " Kapitel · " + (m.marken().size() - kapitel) + " Zeilen Text");
        p.gleich("beide Indizes sind bereit, nichts ausstehend, kein Fehler", "MARKEN INDEXED 0 0 · MEDIEN INDEXED 0 0",
                index(T));
    }

    // ================================================================ 3 Das Modul

    private void modul() throws Exception {
        if (tab == null || filmId == 0 || bildId == 0) {
            p.info("Die Mediatabelle des Laufs steht nicht – Abschnitt übersprungen.");
            return;
        }
        if (vlc) {
            Stromzugang zugang = (tabelle, fassung) -> Datenbankstrom.oeffnen(v.verbindungen.nebenverbindung(
                    Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung);
            betrachter = E2Betrachter.neu(s, zugang, filmfenster);
        }
        suche = E2Zugang.neu((t, medium, ab) -> {
            if (betrachter != null) {
                E2Betrachter.oeffnen(betrachter, t, medium, ab);
            }
        });
        Thread.sleep(200);
        long n0 = anweisungen();
        SwingUtilities.invokeAndWait(() -> suche.sitzungGeaendert(s));
        Thread.sleep(300);
        p.gleich("beim Verbinden stellt das Modul keine Anweisung", 0L, anweisungen() - n0);
        SwingUtilities.invokeAndWait(() -> {
            suchfenster[0] = new JFrame("E2 Check · Suche");
            suchfenster[0].getContentPane().setLayout(new BorderLayout());
            suchfenster[0].getContentPane().add(suche.ansicht(), BorderLayout.CENTER);
            suchfenster[0].setSize(1500, 900);
            suchfenster[0].setVisible(true);
            suche.gezeigt();
        });
        D2Ansicht.warte(() -> E2Zugang.fertig(suche) && E2Zugang.stand(suche).contains(T), 30_000);
        List<String> stand = E2Zugang.stand(suche);
        int i = stand.indexOf(T);
        p.pruefe("der Stand führt E2CHECK mit beiden Indizes als bereit", i >= 0 && i + 2 < stand.size()
                && stand.get(i + 1).trim().equals("Medien: bereit") && stand.get(i + 2).trim().equals("Marken: bereit"),
                String.join(" | ", stand));
        p.pruefe("eine Pille je angelegter Mediatabelle", E2Zugang.pillen(suche).contains("E2 Check"),
                E2Zugang.pillen(suche));
        p.info(E2Zugang.unterzeile(suche));

        finde("Hafen", false);
        p.gleich("„Hafen“ über alle Mediatabellen: in E2CHECK beide Medien, der Film mit dem Kapitel bei 0:04 und dem"
                + " Satz bei 0:06", "[" + kBild + ", " + kFilm + " K4000 T6000]", E2Zugang.zeilen(suche, T).toString());
        p.pruefe("die Pille von E2CHECK zählt zwei Treffer", E2Zugang.pillen(suche).contains("E2 Check 2"),
                E2Zugang.pillen(suche));
        p.info(E2Zugang.unterzeile(suche));
        for (int z = 0; z < Math.min(4, E2Zugang.kennungen(suche).size()); z++) {
            p.zeile("            | " + E2Zugang.beschreibe(suche, z));
        }
        D2Ansicht.warte(() -> E2Zugang.bilder(suche) >= 2, 20_000);
        p.pruefe("die Treffer bekommen ihr Vorschaubild: der Film sein Plakat, das Bild sich selbst",
                E2Zugang.bilder(suche) >= 2, E2Zugang.bilder(suche) + " Bilder");
        Thread.sleep(200);
        D2Ansicht.bild(suchfenster[0].getRootPane(), "e2_check_suche.png", C1SmokeTest.melder(p));

        E2Zugang.tabelle(suche, T);
        p.pruefe("Pille E2CHECK: nur ihre Treffer, und bei den Bereichen kommt die eigene Spalte „Ort“ dazu",
                E2Zugang.kennungen(suche).size() == 2 && E2Zugang.bereiche(suche).contains("Ort"),
                E2Zugang.kennungen(suche).size() + " Treffer · " + E2Zugang.bereiche(suche));
        int n1 = E2Zugang.suchen(suche);
        E2Zugang.bereich(suche, "ORT");
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > n1 && E2Zugang.fertig(suche), 30_000);
        p.gleich("Bereich „Ort“ sucht sofort neu: „Hafen“ steht in keinem Ort", "[]", E2Zugang.zeilen(suche, T)
                .toString());
        finde("Kiel", false);
        p.gleich("„Kiel“ im Bereich „Ort“: das Bild", "[" + kBild + "]", E2Zugang.zeilen(suche, T).toString());
        int n2 = E2Zugang.suchen(suche);
        E2Zugang.bereich(suche, "GESPROCHENER_TEXT");
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > n2 && E2Zugang.fertig(suche), 30_000);
        finde("Speicher", false);
        p.gleich("„Speicher“ im Bereich „Gesprochener Text“: der Film, mit dem Satz bei 0:06", "[" + kFilm + " T6000]",
                E2Zugang.zeilen(suche, T).toString());
        int n3 = E2Zugang.suchen(suche);
        E2Zugang.bereich(suche, "TITEL");
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > n3 && E2Zugang.fertig(suche), 30_000);
        p.pruefe("„Speicher“ im Bereich „Titel“: nichts – und die Liste sagt es", E2Zugang.zeilen(suche, T).isEmpty()
                && String.valueOf(E2Zugang.leer(suche)).startsWith("Nichts gefunden"), E2Zugang.zeilen(suche, T) + " · "
                + E2Zugang.leer(suche));
        int n4 = E2Zugang.suchen(suche);
        E2Zugang.bereich(suche, "*");
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > n4 && E2Zugang.fertig(suche), 30_000);

        finde("Moewe luebeck", false);
        p.info("„Moewe luebeck“ (ein Wort je Medium, ohne Umlaute getippt): " + E2Zugang.zeilen(suche, T) + " · "
                + E2Zugang.unterzeile(suche));
        finde("Moewe", false);
        p.gleich("„Moewe“ findet das Schlagwort „Möwe“", "[" + kBild + "]", E2Zugang.zeilen(suche, T).toString());
        finde("Rundfahr", false);
        p.gleich("der Wortteil „Rundfahr“ findet „Rundfahrt“", "[" + kFilm + "]", E2Zugang.zeilen(suche, T).toString());
        finde("Hafen -Möwen", false);
        p.gleich("„Hafen -Möwen“: der Hafen ohne die Möwen", "[" + kFilm + " K4000 T6000]", E2Zugang.zeilen(suche, T)
                .toString());
        finde("Hafen NEAR Lübeck", true);
        p.gleich("Schalter „Oracle-Text-Ausdruck“, „Hafen NEAR Lübeck“: der Film", "[" + kFilm + "]",
                E2Zugang.zeilen(suche, T).toString());
        finde("Hafen AND", true);
        p.pruefe("ein kaputter Ausdruck: die Meldung von Oracle Text, die Treffer davor bleiben stehen",
                E2Zugang.meldung(suche).startsWith("DRG-") && E2Zugang.zeilen(suche, T).size() == 1,
                E2Zugang.meldung(suche) + " · " + E2Zugang.zeilen(suche, T));

        // die Pflege, nur an der eigenen Mediatabelle: Die Pille E2CHECK ist gewählt
        for (String was : new String[] {"Abgleichen", "Optimieren", "Neu aufbauen"}) {
            Thread.sleep(150);
            D2Ansicht.warte(() -> E2Zugang.fertig(suche), 30_000);
            E2Zugang.pflege(suche, was);
            D2Ansicht.warte(() -> E2Zugang.fertig(suche) && (E2Zugang.meldung(suche).startsWith(was + " fertig")
                    || E2Zugang.meldung(suche).contains("ORA-") || E2Zugang.meldung(suche).contains("DRG-")), 120_000);
            p.pruefe("„" + was + "“ mit der Pille E2CHECK: nur diese Mediatabelle", E2Zugang.meldung(suche).startsWith(
                    was + " fertig: " + T + " ·"), E2Zugang.meldung(suche));
        }
        D2Ansicht.warte(() -> E2Zugang.fertig(suche), 30_000);
        p.gleich("danach sind beide Indizes bereit, nichts ausstehend, kein Fehler", "MARKEN INDEXED 0 0 · MEDIEN"
                + " INDEXED 0 0", index(T));
        finde("Hafen", false);
        p.gleich("und die Suche findet wie zuvor", "[" + kBild + ", " + kFilm + " K4000 T6000]", E2Zugang.zeilen(suche, T)
                .toString());
    }

    /** Tippt, sucht und wartet auf das Ergebnis. */
    private void finde(String text, boolean roh) throws Exception {
        int n = E2Zugang.suchen(suche);
        E2Zugang.suche(suche, text, roh);
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > n && E2Zugang.fertig(suche), 60_000);
    }

    // ================================================================ 4 Der Sprung

    private void sprung() throws Exception {
        if (suche == null) {
            p.info("Das Modul steht nicht – Abschnitt übersprungen.");
            return;
        }
        int bild = E2Zugang.zeile(suche, T, kBild);
        E2Zugang.klick(suche, bild, -1, 1);
        E2Zugang.RUFE.clear();
        E2Zugang.inBibliothek(suche);
        p.gleich("„In der Bibliothek zeigen“ nennt Mediatabelle und Medium", "[zeigen " + T + " " + bildId + "]",
                E2Zugang.RUFE.toString());
        p.gleich("das Modul Bibliothek wechselt dorthin und wählt das Medium", T + " · " + kBild,
                D1Bibliothek.zeigeAmSchema(s, T, bildId));

        int film = E2Zugang.zeile(suche, T, kFilm);
        int satz = E2Zugang.marke(suche, film, 6_000);
        int kapitel = E2Zugang.marke(suche, film, 4_000);
        if (!p.pruefe("der Film steht in der Liste, mit beiden Marken", film >= 0 && satz >= 0 && kapitel >= 0, film
                + " · " + satz + " · " + kapitel)) {
            return;
        }
        E2Zugang.RUFE.clear();
        E2Zugang.klick(suche, film, satz, 1);
        D2Ansicht.warte(() -> !E2Zugang.RUFE.isEmpty() && E2Zugang.fertig(suche), 30_000);
        p.gleich("Klick auf den Satz bei 0:06: Das Modul liest das Medium und öffnet es an dieser Stelle", "[öffnen "
                + T + " " + kFilm + " 6000]", E2Zugang.RUFE.toString());
        if (betrachter == null) {
            p.info("VLC steht nicht bereit – der Sprung im Abspieler wird nicht geprüft.");
            return;
        }
        Sprung erster = E2Betrachter.warteAuf(betrachter, 5_500, 9_500, 40_000);
        p.pruefe("der Betrachter öffnet den Film und spielt ab 0:06", erster.spielt() && erster.zeitMs() >= 5_500
                && erster.zeitMs() <= 9_500 && erster.meldung().startsWith("Geöffnet bei 0:06"), erster.toString());
        long weiter = E2Betrachter.laeuftWeiter(betrachter, erster.zeitMs(), 400, 5_000);
        p.pruefe("und die Wiedergabe läuft von dort weiter", weiter >= erster.zeitMs() + 400, weiter + " ms");
        E2Zugang.RUFE.clear();
        E2Zugang.klick(suche, film, kapitel, 1);
        D2Ansicht.warte(() -> !E2Zugang.RUFE.isEmpty() && E2Zugang.fertig(suche), 30_000);
        Sprung zweiter = E2Betrachter.warteAuf(betrachter, 3_500, 5_900, 20_000);
        p.pruefe("Klick auf das Kapitel bei 0:04: derselbe Reiter springt dorthin und spielt weiter", zweiter.spielt()
                && zweiter.zeitMs() >= 3_500 && zweiter.zeitMs() <= 5_900 && zweiter.ansicht() == erster.ansicht()
                && zweiter.meldung().startsWith("Gesprungen zu 0:04"), zweiter + (zweiter.ansicht() == erster.ansicht()
                ? "" : " · eine neue Ansicht"));
    }

    // ================================================================ 5 Probedaten

    private void probedaten() throws Exception {
        if (suche == null) {
            p.info("Das Modul steht nicht – Abschnitt übersprungen.");
            return;
        }
        String e = "ERKLAERVIDEO";
        E2Zugang.tabelle(suche, "*");
        long t0 = System.nanoTime();
        finde("Thesaurus", false);
        long dauer = ms(t0);
        List<String> zeilen = E2Zugang.zeilen(suche, e);
        p.pruefe("„Thesaurus“ über alle Mediatabellen findet Erklärvideos", !zeilen.isEmpty(), zeilen.size()
                + " Medien · " + dauer + " ms · " + E2Zugang.unterzeile(suche));
        p.info("Pillen: " + E2Zugang.pillen(suche));
        E2Zugang.tabelle(suche, e);
        for (int z = 0; z < Math.min(5, E2Zugang.kennungen(suche).size()); z++) {
            p.zeile("            | " + E2Zugang.beschreibe(suche, z));
        }
        D2Ansicht.warte(() -> E2Zugang.bilder(suche) >= Math.min(20, zeilen.size()), 30_000);
        p.info("Vorschaubilder: " + E2Zugang.bilder(suche) + " von " + zeilen.size() + " Treffern (geholt werden"
                + " höchstens 20)");
        long[] ziel = E2Zugang.ersteMitMarke(suche, e);
        if (ziel == null) {
            p.info("Kein Treffer in ERKLAERVIDEO hat eine Marke mit dem Wort – der Sprung wird hier nicht geprüft.");
            return;
        }
        E2Zugang.RUFE.clear();
        E2Zugang.klick(suche, (int) ziel[0], 0, 1);
        D2Ansicht.warte(() -> !E2Zugang.RUFE.isEmpty() && E2Zugang.fertig(suche), 30_000);
        p.pruefe("Klick auf die erste Marke des ersten Treffers mit Marke öffnet das Medium an ihrer Stelle",
                E2Zugang.RUFE.size() == 1 && E2Zugang.RUFE.get(0).endsWith(" " + ziel[1]), E2Zugang.RUFE.toString());
        if (betrachter == null) {
            p.info("VLC steht nicht bereit – der Sprung im Abspieler wird nicht geprüft.");
            return;
        }
        Sprung hin = E2Betrachter.warteAuf(betrachter, Math.max(0, ziel[1] - 1_000), ziel[1] + 20_000, 60_000);
        p.pruefe("der Film der Probedaten (BFILE) spielt ab " + E2Zugang.zeit(ziel[1]), hin.spielt() && hin.zeitMs()
                >= ziel[1] - 1_000 && hin.zeitMs() <= ziel[1] + 20_000, hin.toString());
        long weiter = E2Betrachter.laeuftWeiter(betrachter, hin.zeitMs(), 400, 5_000);
        p.pruefe("und die Wiedergabe läuft von dort weiter", weiter >= hin.zeitMs() + 400, weiter + " ms");
    }

    // ================================================================ Hilfen

    private void schliessen() throws Exception {
        Modul b = betrachter;
        betrachter = null;
        if (b != null || filmfenster[0] != null) {
            E2Betrachter.schliessen(b, filmfenster[0]);
            filmfenster[0] = null;
        }
        Modul m = suche;
        suche = null;
        if (m != null) {
            SwingUtilities.invokeAndWait(() -> {
                m.sitzungGeaendert(null);
                m.beenden();
                if (suchfenster[0] != null) {
                    suchfenster[0].dispose();
                }
            });
        }
    }

    private Medium lies(long id) throws Exception {
        return s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
    }

    /** Wie viele Anweisungen die Sitzung des Studios bisher gestellt hat. */
    private static long anweisungen() {
        return Protokoll.eintraege().size();
    }

    private String index(String tabelle) throws SQLException {
        return eins("SELECT LISTAGG(teil || ' ' || zustand || ' ' || ausstehend || ' ' || fehler, ' · ') WITHIN GROUP"
                + " (ORDER BY teil) FROM mdb_suche_v WHERE tabelle = ?", tabelle);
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
        }
    }

    private interface Lauf {
        void laufen() throws Exception;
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
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("e2check_"));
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

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }
}
