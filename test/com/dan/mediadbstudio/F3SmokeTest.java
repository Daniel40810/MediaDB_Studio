package com.dan.mediadbstudio;

import com.dan.mediadbstudio.abgleich.F3Abgleich;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.F3Bibliothek;
import com.dan.mediadbstudio.dashboard.DashboardDienst;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Laufzeilen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.dashboard.DashboardModul;
import com.dan.mediadbstudio.dashboard.F3Zugang;
import com.dan.mediadbstudio.dashboard.F3Zugang.Spuren;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.suche.E2Zugang;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Stufe F3 ohne Datenbank: das Dashboard.
 *
 * <ol>
 *   <li>Der Dienst gegen den Stellvertreter: was er fragt, wie er zusammenzählt; eine Funktion, die scheitert; ein
 *       Schema, das nicht passt; die Zeilen eines Laufs.</li>
 *   <li>Das Modul: fünf Reiter mit ihren Zahlen, jeder Klick mit seinem Ziel, Neulesen, der Bericht – und ob in vier
 *       Fenstergrößen alles frei steht.</li>
 *   <li>Im Hauptfenster: Befehle, F5, und dass Bibliothek, Suche und Abgleich nach einem Sprung zeigen, was sie
 *       sollen.</li>
 *   <li>Versionen und Skripte.</li>
 * </ol>
 *
 * <p>Die Zahlen kommen aus {@link F3Fake}. Was das Paket {@code MDB_DASHBOARD} wirklich rechnet, prüft {@code F3Check}
 * an der Datenbank. Bilder: {@code docs/pruefung/f3_uebersicht.png}, {@code f3_bestand.png}, {@code f3_speicher.png},
 * {@code f3_laeufe.png}, {@code f3_zustand.png} (1426 × 640), {@code f3_hauptfenster.png}. Protokoll:
 * {@code docs/pruefung/f3_smoketest.txt}.</p>
 */
public final class F3SmokeTest {

    private static final String EV = F3Fake.EV;
    private static final String KL = F3Fake.KL;

    private F3SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-f3-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · F3 SmokeTest – Dashboard, ohne Datenbank");
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            dienst(p);
            if (GraphicsEnvironment.isHeadless()) {
                p.info("kein Bildschirm – das Modul und das Hauptfenster werden nicht geprüft");
            } else {
                modul(p, heim);
                hauptfenster(p, heim);
            }
            skripte(p);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        }
        System.exit(p.ende("f3_smoketest.txt"));
    }

    private static final String PRUEFEN = "BEGIN mdb_dashboard.quellen_pruefen; END;";
    private static final String VERGESSEN = "BEGIN mdb_dashboard.quellen_vergessen; END;";

    private static int zaehle(FakeJdbc fake, String teil) {
        int n = 0;
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            if (a.sql().toLowerCase(Locale.ROOT).contains(teil.toLowerCase(Locale.ROOT))) {
                n++;
            }
        }
        return n;
    }

    // ================================================================ 1 Der Dienst

    private static void dienst(Pruefer p) throws Exception {
        p.abschnitt("1 Der Dienst gegen den Stellvertreter");
        FakeJdbc fake = new FakeJdbc();
        new F3Fake(fake);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        try {
            fake.vergessen();
            Stand d = F3Zugang.stand(s);
            List<String> fehlt = new ArrayList<>();
            for (String f : F3Fake.FUNKTIONEN) {
                if (zaehle(fake, "BEGIN ? := mdb_dashboard." + f) != 1) {
                    fehlt.add(f);
                }
            }
            p.pruefe("ein Lesen fragt jede der vierzehn Funktionen des Pakets genau einmal, dazu Version und ORDX – sonst"
                    + " nichts, und es ändert nichts", fehlt.isEmpty() && fake.ausgefuehrt().size() == 18 && zaehle(fake,
                    "COMMIT") == 0, fehlt + " · " + fake.ausgefuehrt().size() + " Anweisungen");
            List<String> folge = fake.ausgefuehrt().stream().map(FakeJdbc.Anweisung::sql).toList();
            p.pruefe("die Quellen prüft es dabei einmal: vor der ersten Funktion; als Letztes vergisst die Datenbank den"
                    + " Befund", zaehle(fake, PRUEFEN) == 1 && zaehle(fake, VERGESSEN) == 1 && folge.indexOf(PRUEFEN) == 1
                    && folge.indexOf(VERGESSEN) == folge.size() - 1, (folge.indexOf(PRUEFEN) + 1) + ". und "
                    + (folge.indexOf(VERGESSEN) + 1) + ". von " + folge.size());
            p.gleich("Bestand: Mediatabellen (ohne den Entwurf), Medien, Fassungen, Marken, Byte, Laufzeit",
                    "2 · 46 · 128 · 917 · 1372413713 · 3361000", d.angelegte().size() + " · " + d.medien() + " · "
                    + d.fassungen() + " · " + d.marken() + " · " + d.bytes() + " · " + d.laufzeitMs());
            p.gleich("nach Art, über alle Mediatabellen und je Mediatabelle", "FILM 40, TON 5, BILD 1 · 0", "FILM "
                    + d.medien(null, "FILM") + ", TON " + d.medien(null, "TON") + ", BILD " + d.medien(null, "BILD")
                    + " · " + d.medien(EV, "TON"));
            p.gleich("nach Speicherart: Fassungen und Byte; eine Adresse hat keine Größe", "85 1370571264 · 42 1842449"
                    + " · 1 0 (1 ohne)", d.fassungen("BFILE") + " " + d.bytes("BFILE") + " · " + d.fassungen("BLOB")
                    + " " + d.bytes("BLOB") + " · " + d.fassungen("URL") + " " + d.bytes("URL") + " (" + d.ohneGroesse(
                    "URL") + " ohne)");
            p.gleich("Speicher: Die Teile ergeben zusammen, was der Tablespace belegt", d.belegt(), d.platz(null, null));
            p.gleich("doppelte Inhalte: eine Stelle über die erste hinaus, mit ihren Byte", "1 · 6000000",
                    d.doppelteStellen() + " · " + d.doppelteBytes());
            p.gleich("Läufe: neun, zwei mit Fehlern – ein Abgleich, dem Dateien fehlen, ist kein Fehler des Laufs",
                    "9 · 2 · LADEN 9", d.laeufeAlle() + " · " + d.laeufe(DashboardDienst.Lauf::mitFehler) + " · "
                    + d.letzter().was() + " " + d.letzter().id());
            p.gleich("Zustand: Was offen ist, sind so viele Zeilen, wie in den Bereichen fehlen", d.gesamt(null) - d.gut(
                    null), d.offenAlle());
            List<String> offen = new ArrayList<>();
            for (DashboardDienst.Offen o : d.offen()) {
                offen.add(o.bereich().titel() + ": " + o.gegenstand() + " – " + o.text());
            }
            p.gleich("jede offene Zeile in Worten", "[Schema: MDB_ALT (PACKAGE BODY) – ungültig – der Nachtrag übersetzt"
                    + " neu, Quellen: VIDEOS_ORADEV – kein Verzeichnisobjekt, Volltextsuche: Index der Medien – 2"
                    + " Dokumente stehen noch aus, Abgleich: VIDEOS_ORD – 3 neu, 1 geändert, 2 fehlen, Abgleich: MEDIEN –"
                    + " noch nie abgeglichen, Adressen: VIDEOS_CTX/E01 · Standbild im Netz – Die Adresse antwortet mit"
                    + " 404., Eigenschaften: VIDEOS_CTX/E01 · Standbild im Netz – Eigenschaften noch nicht gelesen,"
                    + " Prüfsummen: KLANG/BRANDUNG · Original – ohne Prüfsumme]", offen.toString());

            fake.vergessen();
            Laufzeilen z = F3Zugang.laufzeilen(s, "LADEN", 7);
            p.pruefe("die Zeilen eines Laufs: Art und Nummer als Bindewerte, was scheiterte zuerst", z.alle() == 6
                    && z.zeilen().size() == 6 && "FEHLER".equals(z.zeilen().get(0).ergebnis()) && "GELADEN".equals(z
                    .zeilen().get(2).ergebnis()) && Long.valueOf(102).equals(z.zeilen().get(2).mediumId()) && fake
                    .ausgefuehrt().get(0).binde().toString().equals("[LADEN, 7, 200]"), fake.ausgefuehrt().get(0)
                    .binde() + " · " + z.zeilen().get(0));

            String b = F3Zugang.berichtText("MEDIADB@PDBORCL", "0.0.0", d);
            p.pruefe("der Bericht nennt alles, was das Dashboard zeigt: vier Abschnitte, die Mediatabellen mit dem"
                    + " Entwurf, die Quellen, zehn Fassungen, neun Läufe, acht offene Zeilen", vor(b, "# Stand des Bestands",
                    "## Bestand") && vor(b, "## Bestand", "## Speicher") && vor(b, "## Speicher", "## Läufe") && vor(b,
                    "## Läufe", "## Zustand") && b.contains("| FOTO | Fotos | Entwurf |") && b.contains("| VIDEOS_ORADEV"
                    + " | lesen | 20 | 20 | 321,0 MB | 10 | – | nein |") && b.contains("Offen (8):") && !b.contains(
                    "Nicht gelesen") && zaehle(b, "| VIDEOS_ORD/E") == 10, b.lines().count() + " Zeilen");
            List<String> schief = new ArrayList<>();
            int spalten = 0;
            for (String l : b.split("\n")) {
                int n = l.startsWith("|") ? zaehle(l.replace("\\|", ""), "|") : 0;
                if (n > 0 && spalten > 0 && n != spalten) {
                    schief.add(l);
                }
                spalten = n;
            }
            p.pruefe("jede Tabelle des Berichts hat in jeder Zeile gleich viele Spalten", schief.isEmpty(), schief
                    .toString());

            // eine Funktion scheitert: die übrigen gelten trotzdem
            fake.scheitert("mdb_dashboard.platz", "ORA-04063: package body \"MEDIADB.MDB_DASHBOARD\" enthält Fehler");
            Stand e = F3Zugang.stand(s);
            p.pruefe("scheitert eine Funktion, steht sie mit ihrem Grund da, und alles andere ist trotzdem gelesen",
                    e.probleme().keySet().toString().equals("[platz]") && e.probleme().get("platz").contains("ORA-04063")
                    && e.medien() == 46 && e.offenAlle() == 8 && e.passt(), e.probleme().toString());
            p.pruefe("der Bericht nennt, was nicht gelesen ist", F3Zugang.berichtText("x", "x", e).contains("## Nicht"
                    + " gelesen\n\n- `mdb_dashboard.platz`: "), null);

            // die Prüfung der Quellen vorweg scheitert, oder die Datenbank kennt sie noch nicht: Gelesen wird trotzdem alles
            FakeJdbc fake3 = new FakeJdbc();
            new F3Fake(fake3);
            Verbindungen v3 = new Verbindungen(fake3.fabrik());
            Sitzung s3 = v3.oeffnen(Profil.vorschlag(), "x".toCharArray());
            try {
                fake3.scheitert("mdb_dashboard.quellen_pruefen", "ORA-04068: existing state of packages has been discarded");
                fake3.vergessen();
                Stand ohne = F3Zugang.stand(s3);
                String scheitert = ohne.probleme() + " " + ohne.medien() + " " + ohne.offenAlle() + " " + zaehle(fake3,
                        VERGESSEN);
                fake3.antwort("mdb_info.version", (q, w) -> FakeJdbc.zeilen(new Object[] {Version.SCHEMA_ERWARTET, "A",
                    "F3", "F3-1"}));
                fake3.vergessen();
                Stand aelter = F3Zugang.stand(s3);
                p.gleich("scheitert die Prüfung vorweg, oder ist die Datenbank älter als die Skripte, prüft jede Funktion"
                        + " für sich – alles ist gelesen", "{} 46 8 0 · {} 46 8 0", scheitert + " · " + aelter.probleme()
                        + " " + aelter.medien() + " " + aelter.offenAlle() + " " + zaehle(fake3, "quellen_"));
            } finally {
                v3.schliessen();
            }

            fake.antwort("mdb_info.version", (q, w) -> FakeJdbc.zeilen(new Object[] {"0.6.1", "F", "F2", "F2-2"}));
            fake.vergessen();
            Stand alt = F3Zugang.stand(s);
            p.pruefe("passt die Version des Schemas nicht, fragt der Dienst nur diese: Das Paket gibt es dort nicht",
                    !alt.passt() && fake.ausgefuehrt().size() == 1, alt.schemaVersion() + " · " + fake.ausgefuehrt()
                    .size());
        } finally {
            v.schliessen();
        }

        FakeJdbc leer = new FakeJdbc();
        Verbindungen v2 = new Verbindungen(leer.fabrik());
        Sitzung s2 = v2.oeffnen(Profil.vorschlag(), "x".toCharArray());
        try {
            Stand d = F3Zugang.stand(s2);
            p.pruefe("ein leeres Schema: alles null, nichts scheitert, und auch der Bericht kommt damit zurecht",
                    d.probleme().isEmpty() && d.medien() == 0 && d.letzter() == null && F3Zugang.berichtText("x", "x", d)
                    .contains("Noch kein Lauf."), d.probleme().toString());
        } finally {
            v2.schliessen();
        }
    }

    // ================================================================ 2 Das Modul

    private static void modul(Pruefer p, File heim) throws Exception {
        p.abschnitt("2 Das Modul für sich");
        Melder melder = C1SmokeTest.melder(p);
        FakeJdbc fake = new FakeJdbc();
        F3Fake f = new F3Fake(fake);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
        Spuren spuren = new Spuren();
        JFrame[] fenster = new JFrame[1];
        Modul m = F3Zugang.neu(s, fenster, spuren, 1600, 900);
        try {
            p.gleich("gezeigt und verbunden: einmal gelesen, die fünf Reiter sind da, die Übersicht vorn", "1 · null ·"
                    + " Übersicht · [Übersicht, Bestand, Speicher, Läufe, Zustand]", F3Zugang.lesungen(m) + " · "
                    + F3Zugang.leertext(m) + " · " + F3Zugang.vorderer(m) + " · " + DashboardModul.REITER);

            // Übersicht
            p.pruefe("der Kopf nennt Verbindung, Uhrzeit und Dauer", F3Zugang.kopf(m).matches("MEDIADB@PDBORCL · .* ·"
                    + " gelesen um \\d\\d:\\d\\d:\\d\\d in \\d+ ms"), F3Zugang.kopf(m));
            p.gleich("Kachel „Bestand“", "46 Medien | 40 Filme, 5 Töne, 1 Bild | 2 Tabellen · 128 Fassungen · 917 Marken"
                    + " | Laufzeit 56:01", F3Zugang.kachel(m, "Bestand"));
            p.gleich("Kachel „Speicher“", "15,3 MB belegt | Eingelagert: 1,8 MB in 42 Fassungen | In Ordnern: 1,28 GB in"
                    + " 85 Dateien | Volltext-Indizes: 5,8 MB", F3Zugang.kachel(m, "Speicher"));
            p.gleich("Kachel „Läufe“", "9 Läufe, 2 mit Fehlern | Zuletzt: Laden · 28.12.26 18:30 | 2 geladen, 4"
                    + " unverändert | Laden 5 · Abgleich 2 · Umlagern 2", F3Zugang.kachel(m, "Läufe"));
            p.gleich("Kachel „Zustand“", "8 offen | Offen: Schema, Quellen, Volltextsuche, | Abgleich, Adressen,"
                    + " Eigenschaften, Prüfsummen | Schema " + Version.SCHEMA_ERWARTET + " · ORDX 1.0.0", F3Zugang.kachel(
                    m, "Zustand"));
            p.gleich("„Was offen ist“: die ersten sechs von acht", "6 · Schema | – | MDB_ALT (PACKAGE BODY) | ungültig –"
                    + " der Nachtrag übersetzt neu", F3Zugang.zeilen(m, "OFFEN_KURZ").size() + " · " + F3Zugang.zeilen(m,
                    "OFFEN_KURZ").get(0));
            List<String> wohin = new ArrayList<>();
            for (String r : List.of("Bestand", "Speicher", "Läufe", "Zustand")) {
                F3Zugang.reiter(m, "Übersicht");
                F3Zugang.kachelKlick(m, r);
                wohin.add(F3Zugang.vorderer(m));
            }
            p.gleich("ein Klick auf eine Kachel öffnet ihren Reiter", "[Bestand, Speicher, Läufe, Zustand]", wohin
                    .toString());

            // Bestand
            p.gleich("Bestand: die Kennzahlen", "Mediatabellen 2 (dazu 1 Entwurf) · Medien 46 (40 Filme, 5 Töne, 1 Bild) ·"
                    + " Fassungen 128 (2,8 je Medium) · Marken 917 (Kapitel und gesprochener Text) · Laufzeit 56:01"
                    + " (Filme und Töne zusammen) · Größe 1,28 GB (1 Fassung ohne Größe)", F3Zugang.kennzahlen(m,
                    "Bestand"));
            p.gleich("das Diagramm: je Art ein Balken je Mediatabelle, mit Legende, sobald es zwei sind",
                    "MEDIEN JE ART UND MEDIATABELLE [FILM, TON, BILD] [ERKLAERVIDEO, KLANG] mit Legende", F3Zugang.arten(
                    m));
            p.gleich("die Speicherarten neben dem Ring", "Verweise: 85 · 1,28 GB · Eingelagert: 42 · 1,8 MB · Adressen: 1",
                    F3Zugang.balken(m, "SPEICHERARTEN"));
            p.gleich("die Mediatabellen, der Entwurf als solcher", "[ERKLAERVIDEO | Erklärvideos | 40 | 40 | 121 | 905 |"
                    + " 1,26 GB | 24.12.26 21:43, FOTO | Fotos | Entwurf | – | – | – | – | –, KLANG | Klänge | 6 | 4 | 7 |"
                    + " 12 | 23,5 MB | 28.12.26 18:30]", F3Zugang.zeilen(m, "TABELLEN").toString());
            p.gleich("die Formate, auch was noch nicht gelesen ist", "[MP4 | Film | ERKLAERVIDEO | 80 | 1,25 GB | 98,1 %,"
                    + " JFIF | Bild | ERKLAERVIDEO | 40 | 1,2 MB | 0,1 %, nicht gelesen | – | ERKLAERVIDEO | 1 | – | –,"
                    + " WAVE | Ton | KLANG | 5 | 22,9 MB | 1,7 %, PNG | Bild | KLANG | 2 | 585,9 KB | 0,0 %]", F3Zugang
                    .zeilen(m, "FORMATE").toString());
            p.gleich("der Verlauf nennt den jüngsten Zuwachs und sagt, was er zählt", "Zuletzt am 28.12.2026: 2 Medien."
                    + " Gezählt ist, was es heute noch gibt.", F3Zugang.verlauf(m));
            List<String> ziele = new ArrayList<>();
            F3Zugang.artKlick(m, 1, 1);
            ziele.add(spuren.letzter());
            F3Zugang.artKlick(m, 0, -1);
            ziele.add(spuren.letzter());
            F3Zugang.segmentKlick(m, 1);
            ziele.add(spuren.letzter());
            F3Zugang.balkenKlick(m, "SPEICHERARTEN", "URL");
            ziele.add(spuren.letzter());
            F3Zugang.doppelklick(m, "TABELLEN", "KLANG");
            ziele.add(spuren.letzter());
            F3Zugang.doppelklick(m, "TABELLEN", "FOTO");
            ziele.add(spuren.letzter());
            F3Zugang.doppelklick(m, "FORMATE", "WAVE");
            ziele.add(spuren.letzter());
            F3Zugang.doppelklick(m, "FORMATE", "nicht gelesen");
            ziele.add(spuren.letzter());
            F3Zugang.kennzahlKlick(m, "Bestand", "Mediatabellen");
            ziele.add(spuren.letzter());
            F3Zugang.kennzahlKlick(m, "Bestand", "Medien");
            ziele.add(spuren.letzter());
            p.gleich("Bestand, jeder Klick führt an sein Ziel: Balken, neben den Balken, Ringsegment, Speicherart,"
                    + " Mediatabelle, Entwurf, Format, Ungelesenes, zwei Kennzahlen", "[Suche KLANG TON null, Suche null"
                    + " FILM null, Umlagern ERKLAERVIDEO BLOB, Umlagern ERKLAERVIDEO URL, Bibliothek KLANG, Modul"
                    + " tabellen, Suche KLANG null WAVE, Bibliothek ERKLAERVIDEO, Modul tabellen, Bibliothek"
                    + " ERKLAERVIDEO]", ziele.toString());

            // Speicher
            p.gleich("Speicher: die Kennzahlen", "Belegt 15,3 MB (MEDIADB_DATA · Kontingent unbegrenzt) · Eingelagert 1,8"
                    + " MB (42 Fassungen in der Datenbank) · In Ordnern 1,28 GB (85 Dateien, auf die verwiesen wird) ·"
                    + " Volltext 5,8 MB (Text-Indizes, 38 % des Belegten) · Doppelt 1 (5,7 MB mehrfach)", F3Zugang
                    .kennzahlen(m, "Speicher"));
            p.gleich("der Platz in der Datenbank, nach Teilen", "Eingelagerte Inhalte: 1,8 MB von 4,0 MB · Beschreibungen:"
                    + " 1,0 MB · Volltext-Indizes: 5,8 MB · Zeilen und Schlüssel: 1,8 MB · Katalog, Protokolle: 2,5 MB ·"
                    + " Übriges: 192,0 KB", F3Zugang.balken(m, "TEILE"));
            p.gleich("und je Mediatabelle", "ERKLAERVIDEO: 9,3 MB · KLANG: 3,3 MB", F3Zugang.balken(m, "JE_TABELLE"));
            p.pruefe("die Ordner der Quellen: was verwiesen ist, und wo abgeglichen wurde, von wie viel", F3Zugang.balken(
                    m, "ORDNER").startsWith("MEDIEN: 22,9 MB · 5 Dateien · STANDBILDER: nichts verwiesen · VIDEOS_CTX:"
                    + " 321,0 MB · 20 Dateien von 321,4 MB"), F3Zugang.balken(m, "ORDNER"));
            ziele.clear();
            F3Zugang.balkenKlick(m, "ORDNER", "VIDEOS_ORD");
            ziele.add(spuren.letzter());
            F3Zugang.balkenKlick(m, "JE_TABELLE", KL);
            ziele.add(spuren.letzter());
            F3Zugang.doppelklick(m, "GROESSTE", "VIDEOS_ORD/E09");
            ziele.add(spuren.letzter());
            F3Zugang.doppelklick(m, "DOPPELTE", "BRANDUNG_2");
            ziele.add(spuren.letzter());
            List<String> gross = new ArrayList<>(F3Zugang.zeilen(m, "GROESSTE"));
            gross.addAll(F3Zugang.bericht(m).lines().filter(z -> z.startsWith("| ") && z.contains(" | Original | ")).toList());
            p.pruefe("eine einzelne Fassung ist ein „Verweis“, keine „Verweise“ – in der Tabelle und im Bericht (seit"
                    + " 0.14.9)", gross.stream().anyMatch(z -> z.contains(" | Verweis | ")) && gross.stream().noneMatch(
                    z -> z.contains(" | Verweise | ") || z.contains(" | Adressen | ")), gross.get(0));

            F3Zugang.kennzahlKlick(m, "Speicher", "Eingelagert");
            ziele.add(spuren.letzter());
            p.gleich("Speicher: Ordner, Mediatabelle, große und doppelte Fassung, Kennzahl", "[Abgleich ERKLAERVIDEO"
                    + " VIDEOS_ORD, Bibliothek KLANG, Bibliothek ERKLAERVIDEO 39, Bibliothek KLANG 103, Umlagern"
                    + " ERKLAERVIDEO BLOB]", ziele.toString());

            // Läufe
            p.gleich("Läufe: die Kennzahlen", "Letzter Lauf Laden (28.12.26 18:30 · KLANG) · Ladeläufe 5 (49 Textdateien"
                    + " geladen) · Abgleiche 2 (zuletzt 26.12.26 09:04) · Umgelagert 5 (Fassungen in 2 Läufen) · Mit"
                    + " Fehlern 2 (von 9 Läufen)", F3Zugang.kennzahlen(m, "Läufe"));
            p.gleich("der Verlauf: fünf Tage, drei Reihen; einzeln Umgelagertes zählt zum Umlagern", "[2026-12-24,"
                    + " 2026-12-25, 2026-12-26, 2026-12-27, 2026-12-28] [LADEN, ABGLEICH, UMLAGERN]", F3Zugang.tage(m));
            p.gleich("alle Läufe in einem Satz je Zeile", "[28.12.26 18:30 | Laden | KLANG | nach dem Abgleich | 4,2 s | 2"
                    + " geladen, 4 unverändert, 27.12.26 10:06 | Laden | KLANG | – | – | nicht beendet, 27.12.26 10:01 |"
                    + " Laden | KLANG | – | 3,1 s | 4 geladen, 2 gescheitert, 26.12.26 11:20 | Umlagern | ERKLAERVIDEO |"
                    + " eingelagert | 420 ms | 1 umgelagert, 26.12.26 11:00 | Umlagern | ERKLAERVIDEO | ausgelagert | 2,3"
                    + " s | 4 umgelagert, 1 gescheitert, 26.12.26 09:04 | Abgleich | ERKLAERVIDEO | VIDEOS_ORD | 8,1 s |"
                    + " 3 neu, 1 geändert, 27 unverändert, 2 fehlen, 25.12.26 21:00 | Abgleich | ERKLAERVIDEO |"
                    + " VIDEOS_ORD | 61 ms | 30 unverändert, 25.12.26 20:00 | Laden | F2CHECK | – | 900 ms | 3 geladen,"
                    + " 24.12.26 21:42 | Laden | ERKLAERVIDEO | Probedaten | 31,4 s | 40 geladen]", F3Zugang.zeilen(m,
                    "LAEUFE").toString());
            p.gleich("gewählt ist von selbst der jüngste, mit seinen Zeilen", "Laden 9 · KLANG · nach dem Abgleich ·"
                    + " 28.12.26 18:30 · 4,2 s | geladen 2, unverändert 4 | In der Bibliothek zeigen | 1 Zeile, was"
                    + " scheiterte zuerst.", F3Zugang.gewaehlterLauf(m));
            F3Zugang.lauf(m, "2 gescheitert");
            p.gleich("ein Lauf mit Fehlern: Zahlen und Zeilen, was scheiterte zuerst – mit dem Grund", "Laden 7 · KLANG ·"
                    + " 27.12.26 10:01 · 3,1 s | geladen 4, gescheitert 2 | In der Bibliothek zeigen | 6 Zeilen, was"
                    + " scheiterte zuerst. | Gescheitert | regen.txt | – | – | 12 ms | ORA-20911: Die Kopfzeile MEDIUM"
                    + " fehlt.", F3Zugang.gewaehlterLauf(m) + " | " + F3Zugang.zeilen(m, "ZEILEN").get(0));
            F3Zugang.doppelklick(m, "ZEILEN", "KLANG/BRANDUNG ");
            String medium = spuren.letzter();
            F3Zugang.lauf(m, "61 ms");
            p.gleich("ein Abgleich, dessen Befunde ein neuerer ersetzt hat: Die Zahlen bleiben, die Zeilen nicht",
                    "Abgleich 10 · ERKLAERVIDEO · VIDEOS_ORD · 25.12.26 21:00 · 61 ms | unverändert 30 | Im Abgleich"
                    + " öffnen | Die Befunde dieses Abgleichs hat ein neuerer ersetzt; geblieben sind seine Zahlen.",
                    F3Zugang.gewaehlterLauf(m));
            F3Zugang.laufOeffnen(m);
            String abgleich = spuren.letzter();
            F3Zugang.lauf(m, "ausgelagert");
            F3Zugang.laufOeffnen(m);
            p.gleich("Medium einer Zeile, Abgleich und Umlagern führen in ihr Modul", "Bibliothek KLANG 102 | Abgleich"
                    + " ERKLAERVIDEO VIDEOS_ORD | Umlagerprotokoll ERKLAERVIDEO", medium + " | " + abgleich + " | "
                    + spuren.letzter());
            F3Zugang.lauf(m, "F2CHECK");
            String fort = F3Zugang.gewaehlterLauf(m);
            F3Zugang.doppelklick(m, "ZEILEN", "f2check_a");
            F3Zugang.doppelklick(m, "LAEUFE", "F2CHECK");
            p.gleich("ein Lauf einer Mediatabelle, die es nicht mehr gibt: Er steht da, führt aber nirgendwohin", "Laden 2"
                    + " · F2CHECK · 25.12.26 20:00 · 900 ms | Die Mediatabelle F2CHECK gibt es nicht mehr; ihr"
                    + " Ladeprotokoll bleibt. | geladen 3 | ohne Verweis | 1 Zeile, was scheiterte zuerst. | –", fort
                    + " | " + spuren.letzter());
            F3Zugang.lauf(m, "nicht beendet");
            p.pruefe("ein Lauf, der nicht zu Ende kam, sagt es", F3Zugang.gewaehlterLauf(m).contains("Der Lauf ist nicht"
                    + " beendet"), F3Zugang.gewaehlterLauf(m));
            F3Zugang.tagWaehlen(m, 2, 1);
            p.pruefe("Klick auf den Balken „Abgleich“ am 26.12. wählt diesen Lauf", F3Zugang.gewaehlterLauf(m).startsWith(
                    "Abgleich 14 · "), F3Zugang.gewaehlterLauf(m));

            // Zustand
            p.gleich("Zustand: die Kennzahlen", "In Ordnung 0 von 7 (Bereichen ohne offene Zeile) · Offen 8 (in 7"
                    + " Bereichen) · Schema " + Version.SCHEMA_ERWARTET + " (Stand " + Version.SCHEMA_STAND + ") · ORDX"
                    + " 1.0.0 (liest in der Datenbank)", F3Zugang.kennzahlen(m, "Zustand"));
            List<String> bereiche = new ArrayList<>();
            ziele.clear();
            for (DashboardDienst.Bereich b : DashboardDienst.Bereich.values()) {
                bereiche.add(b.titel() + " " + F3Zugang.bereich(m, b.name()).split(" \\| ")[1]);
                F3Zugang.bereichKlick(m, b.name());
                ziele.add(spuren.letzter().replace("Modul ", ""));
            }
            p.gleich("die sieben Bereiche mit ihren Zahlen", "[Schema 117 von 118 gültig, Quellen 5 von 6 erreichbar,"
                    + " Volltextsuche 3 von 4 bereit · zuletzt 28.12.26 18:31, Abgleich 3 von 5 ohne offenen Befund ·"
                    + " zuletzt 26.12.26 09:04, Adressen 0 von 1 in Ordnung · zuletzt 26.12.26 09:05, Eigenschaften 127"
                    + " von 128 gelesen · zuletzt 28.12.26 18:30, Prüfsummen 126 von 127 vorhanden]", bereiche.toString());
            p.gleich("ihre Verweise", "[start, start, suche, abgleich, abgleich, bibliothek, bibliothek]", ziele
                    .toString());
            p.gleich("ein Ring zeigt den Anteil, und daneben steht, was zu tun ist", "60 % | 3 von 5 ohne offenen Befund ·"
                    + " zuletzt 26.12.26 09:04 | im Abgleich: „Abgleichen“, dann laden oder auffrischen", F3Zugang.bereich(
                    m, "ABGLEICH"));
            ziele.clear();
            for (String teil : List.of("MDB_ALT", "VIDEOS_ORADEV", "Index der Medien", "VIDEOS_ORD |", "| MEDIEN |",
                    "404", "Eigenschaften noch", "ohne Prüfsumme")) {
                F3Zugang.doppelklick(m, "OFFEN", teil);
                ziele.add(spuren.letzter());
            }
            p.gleich("Doppelklick auf eine offene Zeile führt dorthin, wo sie sich nachholen lässt", "[Modul start, Modul"
                    + " start, Modul suche, Abgleich ERKLAERVIDEO VIDEOS_ORD, Abgleich KLANG MEDIEN, Bibliothek"
                    + " ERKLAERVIDEO 1, Bibliothek ERKLAERVIDEO 1, Bibliothek KLANG 102]", ziele.toString());

            // Auslegung
            for (int[] g : new int[][] {{1600, 900}, {1426, 640}, {1180, 640}, {1010, 560}}) {
                p.gleich("Fenster " + g[0] + " × " + g[1] + ": In allen fünf Reitern steht alles frei, nichts ist gekürzt",
                        "[]", F3Zugang.auslegung(m, fenster[0], g[0], g[1]).toString());
            }
            SwingUtilities.invokeAndWait(() -> fenster[0].setSize(1426, 640));
            F3Zugang.lauf(m, "2 gescheitert");
            int i = 0;
            for (String datei : List.of("f3_uebersicht.png", "f3_bestand.png", "f3_speicher.png", "f3_laeufe.png",
                    "f3_zustand.png")) {
                F3Zugang.reiter(m, DashboardModul.REITER.get(i++));
                Thread.sleep(250);
                D2Ansicht.bild(fenster[0].getRootPane(), datei, melder);
            }

            // Lesen
            F3Zugang.lauf(m, "61 ms");
            f.einesMehr = true;
            F3Zugang.neuLesen(m);
            p.pruefe("neu gelesen: die Zahl stimmt, der gewählte Lauf und der Reiter bleiben", F3Zugang.kachel(m, "Bestand")
                    .startsWith("47 Medien") && F3Zugang.gewaehlterLauf(m).startsWith("Abgleich 10") && F3Zugang.vorderer(m)
                    .equals("Zustand"), F3Zugang.kachel(m, "Bestand") + " · " + F3Zugang.vorderer(m));
            p.gleich("dreimal F5 hintereinander: gelesen wird zweimal – das laufende Lesen und eines danach", 2, F3Zugang
                    .dreimal(m));
            int vorher = F3Zugang.lesungen(m);
            F3Zugang.gezeigt(m);
            p.gleich("kommt das Modul wieder nach vorn, liest es einmal", 1, F3Zugang.lesungen(m) - vorher);

            // Bericht
            File bericht = new File(heim, "stand.md");
            boolean da = F3Zugang.berichtSichern(m, bericht);
            p.pruefe("„Bericht speichern …“ schreibt den Bericht in UTF-8 und meldet es", da && lies(bericht).equals(
                    F3Zugang.bericht(m)) && lies(bericht).startsWith("# Stand des Bestands\n") && lies(bericht).contains(
                    "Erklärvideos") && spuren.meldungen.contains("Bericht gespeichert: stand.md"), spuren.meldungen
                    .toString());

            p.gleich("beim Rollen bleibt jedes Bauteil in seinem Ausschnitt: Kein Diagramm malt über Kennzahlen und Reiter",
                    "[]", F3Zugang.ausserhalb(m).toString());

            // Fehler beim Lesen
            spuren.meldungen.clear();
            fake.scheitert("mdb_info.version", "ORA-03113: End-of-File auf Kommunikationskanal");
            F3Zugang.neuLesen(m);
            p.pruefe("scheitert das Neulesen ganz, bleiben die Zahlen von vorher stehen, und die Meldung nennt den Grund",
                    F3Zugang.leertext(m) == null && F3Zugang.kachel(m, "Bestand").startsWith("47 ") && spuren.meldungen
                    .toString().contains("ORA-03113"), spuren.meldungen.toString());
            spuren.meldungen.clear();
            fake.antwort("mdb_info.version", (q, w) -> FakeJdbc.zeilen(new Object[] {Version.SCHEMA_ERWARTET, "F", "F3",
                Version.SCHEMA_STAND}));
            F3Zugang.neuLesen(m);
            p.pruefe("gelingt es wieder, sagt es auch das", spuren.meldungen.toString().contains("Dashboard wieder"
                    + " gelesen"), spuren.meldungen.toString());
            Protokoll.leeren();
            fake.scheitert("mdb_dashboard.zustand", "ORA-01555: Snapshot zu alt");
            F3Zugang.neuLesen(m);
            p.pruefe("scheitert nur ein Teil, bleibt der Rest: Die Übersicht verweist auf das Protokoll, der Reiter nennt den"
                    + " Grund", F3Zugang.kopf(m).endsWith("1 Teil nicht lesbar, siehe Protokoll") && F3Zugang.kachel(m,
                    "Bestand").startsWith("47 ") && F3Zugang.bereich(m, "SUCHE").contains("Nicht gelesen: ORA-01555")
                    && Protokoll.eintraege().stream().anyMatch(x -> x.text.contains("mdb_dashboard.zustand nicht"
                    + " lesbar")), F3Zugang.kopf(m) + " · " + F3Zugang.bereich(m, "SUCHE"));
            fake.antwort("mdb_info.version", (q, w) -> FakeJdbc.zeilen(new Object[] {"0.6.1", "F", "F2", "F2-2"}));
            F3Zugang.neuLesen(m);
            p.pruefe("ein älteres Schema: statt der Reiter steht da, was zu tun ist", F3Zugang.leertext(m) != null
                    && F3Zugang.leertext(m).contains("Version 0.6.1, dieses Studio erwartet " + Version.SCHEMA_ERWARTET)
                    && F3Zugang.leertext(m).contains("Nachtrag"), F3Zugang.leertext(m));
            SwingUtilities.invokeAndWait(() -> m.sitzungGeaendert(null));
            p.pruefe("getrennt: keine Zahlen mehr, kein Bericht", F3Zugang.leertext(m).startsWith("Nicht verbunden")
                    && F3Zugang.bericht(m) == null, F3Zugang.leertext(m));
        } finally {
            F3Zugang.schliessen(m, fenster[0]);
            v.schliessen();
        }
    }

    // ================================================================ 3 Im Hauptfenster

    /** Was Bibliothek, Suche und Abgleich brauchen, damit ein Sprung etwas zu zeigen hat. */
    private static void module(FakeJdbc fake) {
        fake.antwort("mdb_tabellen.anzahl(name)", (s, b) -> FakeJdbc.zeilen(
                new Object[] {EV, "Erklärvideos", null, "ANGELEGT", new BigDecimal(40)},
                new Object[] {"FOTO", "Fotos", null, "ENTWURF", new BigDecimal(0)},
                new Object[] {KL, "Klänge", null, "ANGELEGT", new BigDecimal(6)}));
        fake.antwort("klang", (s, b) -> s.toLowerCase(Locale.ROOT).startsWith("select count(*)") ? FakeJdbc.zeilen(
                new Object[] {new BigDecimal(0)}) : List.of());
        fake.antwort("from mdb_suche_v", (s, b) -> FakeJdbc.zeilen(new Object[] {EV, "MEDIEN", "ERKLAERVIDEO_SX", "INDEXED",
            new BigDecimal(0), new BigDecimal(0), null}));
        fake.antwort("m.medium_id is not null", (s, b) -> s.toLowerCase(Locale.ROOT).contains("from klang") ? FakeJdbc
                .zeilen(new Object[] {new BigDecimal(102), "KLANG/BRANDUNG", "Brandung", "TON"}) : FakeJdbc.zeilen(
                        new Object[] {new BigDecimal(5), "VIDEOS_CTX/E05", "Thesaurus", "FILM"}));
        fake.antwort("mdb_abgleich.aus_bestand(", (s, b) -> FakeJdbc.zeilen(new Object[] {new BigDecimal(0)}));
        fake.antwort("from mdb_v_tabelle_quelle where tabelle", (s, b) -> KL.equals(b.get(0)) ? FakeJdbc.zeilen(
                new Object[] {"MEDIEN", "Quelle MEDIEN", "SCHREIBEN", "C:\\x\\medien", null}) : FakeJdbc.zeilen(
                        new Object[] {"VIDEOS_CTX", "Quelle VIDEOS_CTX", "LESEN", "C:\\x\\ctx", null},
                        new Object[] {"VIDEOS_ORD", "Quelle VIDEOS_ORD", "LESEN", "C:\\x\\ord", null}));
        fake.antwort("from mdb_v_abgleich where tabelle", (s, b) -> List.of());
        fake.antwort("from mdb_v_abgleich_zeile where tabelle", (s, b) -> List.of());
        fake.antwort("_fassung f join", (s, b) -> FakeJdbc.zeilen(
                F3Fake.z(11, 1, "VIDEOS_CTX/E01", "Rundgang", "Original", "J", "BFILE", "VIDEOS_CTX", "e01.mp4", null,
                        "e01.mp4", 5000),
                F3Fake.z(13, 1, "VIDEOS_CTX/E01", "Rundgang", "Standbild", "N", "BLOB", null, null, null, "e01.jpg", 900)));
        fake.antwort("from mdb_quelle where art = 'schreiben'", (s, b) -> FakeJdbc.zeilen(new Object[] {"MEDIEN"}));
        fake.antwort("from mdb_umlagerung where tabelle", (s, b) -> List.<Object[]>of(new Object[] {"26.12.2026 11:00:00",
            "VIDEOS_CTX/E01", "Standbild", "BLOB", "BFILE", "in der Datenbank", "MEDIEN/e01.jpg", new BigDecimal(900),
            "OK", null}));
    }

    private static void hauptfenster(Pruefer p, File heim) throws Exception {
        p.abschnitt("3 Im Hauptfenster");
        Protokoll.leeren();
        FakeJdbc fake = new FakeJdbc();
        module(fake);
        new F3Fake(fake);
        Verbindungen v = new Verbindungen(fake.fabrik());
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(new Einstellungen(new File(heim, "fenster.properties")), new ProfilAblage(),
                    new SpeicherTresor(), v);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        Modul d = h.modul("dashboard");
        Modul bibliothek = h.modul("bibliothek");
        Modul suche = h.modul("suche");
        Modul abgleich = h.modul("abgleich");
        p.gleich("das Dashboard ist gebaut, geplant ist kein Modul mehr", "false · " + Pruefstand.GEPLANT, d.geplant()
                + " · " + h.module().stream().filter(Modul::geplant).map(Modul::kennung).toList());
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
        p.pruefe("verbunden; das Dashboard hat dabei nichts gefragt", h.sitzung() != null && fehler[0] == null && zaehle(
                fake, "mdb_dashboard.") == 0, fehler[0] + " · " + zaehle(fake, "mdb_dashboard."));
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        F3Zugang.warte(d, 0);
        p.gleich("Befehl „Dashboard“ (Alt+7) öffnet es und liest genau einmal", "dashboard · 1", h.modulleiste()
                .gewaehlt() + " · " + F3Zugang.lesungen(d));
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("dashboard.laeufe").ausfuehren());
        F3Zugang.warte(d, 0);
        p.pruefe("im Menü „Dashboard“: die fünf Reiter, „Neu lesen“ und der Bericht; der Befehl „Läufe“ wählt den Reiter",
                F3Zugang.vorderer(d).equals("Läufe") && h.befehle().finde("dashboard.uebersicht") != null && h.befehle()
                .finde("dashboard.zustand") != null && h.befehle().finde("dashboard.neu").geht() && h.befehle().finde(
                "dashboard.bericht").geht() && h.befehle().finde("dashboard.bericht.kopieren").geht(), F3Zugang.vorderer(
                d));

        int start = h.start().ladungen();
        int vorher = F3Zugang.lesungen(d);
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        F3Zugang.warte(d, vorher);
        p.gleich("F5, wenn das Dashboard vorn ist: Es liest neu und bleibt vorn, die Startseite bleibt, wie sie ist",
                "dashboard · 1 · 0", h.modulleiste().gewaehlt() + " · " + (F3Zugang.lesungen(d) - vorher) + " · " + (h
                .start().ladungen() - start));
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("dashboard.bestand").ausfuehren());
        F3Zugang.warte(d, vorher);
        Thread.sleep(1200);    // die Kennzahlen zählen hoch
        D2Ansicht.bild(h.frame().getRootPane(), "f3_hauptfenster.png", C1SmokeTest.melder(p));

        // Bibliothek
        F3Zugang.doppelklick(d, "TABELLEN", KL);
        D2Ansicht.warte(() -> F3Bibliothek.fertig(bibliothek), 5000);
        p.gleich("eine Mediatabelle: Die Bibliothek kommt nach vorn und zeigt sie", "bibliothek · KLANG · kein Medium ·"
                + " Suche „“", h.modulleiste().gewaehlt() + " · " + F3Bibliothek.zustand(bibliothek));
        F3Bibliothek.suche(bibliothek, "irgendwas");
        dashboard(h, d);
        F3Zugang.doppelklick(d, "OFFEN", "404");
        D2Ansicht.warte(() -> F3Bibliothek.fertig(bibliothek) && F3Bibliothek.zustand(bibliothek).contains("/E01"), 5000);
        p.gleich("eine offene Zeile mit einem Medium: Die Bibliothek wechselt die Mediatabelle, leert die Suche und wählt"
                + " das Medium", "bibliothek · ERKLAERVIDEO · VIDEOS_CTX/E01 · Suche „“", h.modulleiste().gewaehlt() + " · "
                + F3Bibliothek.zustand(bibliothek));

        // Suche
        dashboard(h, d);
        F3Zugang.artKlick(d, 1, 1);
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > 0 && E2Zugang.fertig(suche), 8000);
        p.gleich("ein Balken im Bestand: Die Suche öffnet sich zum ersten Mal, liest ihren Katalog und zeigt dann die Töne"
                + " aus KLANG", "suche · Art: Ton | Dauer: beliebig | Bildgröße: beliebig | Format: alle · KLANG ·"
                + " [KLANG/BRANDUNG] · 1", h.modulleiste().gewaehlt() + " · " + E2Zugang.filter(suche) + " · "
                + letztes(E2Zugang.pillen(suche)) + " · " + E2Zugang.kennungen(suche) + " · " + E2Zugang.suchen(suche));
        E2Zugang.filtere(suche, "DAUER", "KURZ");
        E2Zugang.tippe(suche, "Thesaurus");
        D2Ansicht.warte(() -> E2Zugang.fertig(suche), 5000);
        dashboard(h, d);
        int gesucht = E2Zugang.suchen(suche);
        F3Zugang.doppelklick(d, "FORMATE", "MP4");
        D2Ansicht.warte(() -> E2Zugang.suchen(suche) > gesucht && E2Zugang.fertig(suche), 8000);
        p.gleich("ein Format: Suchwort und Filter von vorher weichen, es gilt nur das Format", "Art: alle | Dauer: beliebig"
                + " | Bildgröße: beliebig | Format: MP4 · ERKLAERVIDEO · [VIDEOS_CTX/E05] · 1", E2Zugang.filter(suche)
                + " · " + letztes(E2Zugang.pillen(suche)) + " · " + E2Zugang.kennungen(suche) + " · " + (E2Zugang.suchen(
                suche) - gesucht));

        // seit 0.14.3: Aufklappende Listen waren hell, weil niemand Look.menues() rief
        p.gleich("eine aufgeklappte Liste malt in den Farben des Themas, auch nach einem Themenwechsel", "ja · ja · ja",
                E2Zugang.listeImThema(suche) + " · " + mitThema(h, suche, "Labor") + " · " + mitThema(h, suche, "Nautik"));

        // Abgleich und Umlagern
        dashboard(h, d);
        F3Zugang.balkenKlick(d, "ORDNER", "VIDEOS_ORD");
        D2Ansicht.warte(() -> F3Abgleich.fertig(abgleich), 8000);
        p.gleich("ein Ordner: der Abgleich mit dieser Mediatabelle und dieser Quelle", "abgleich · ABGLEICH · ERKLAERVIDEO"
                + " · Quelle VIDEOS_ORD", h.modulleiste().gewaehlt() + " · " + F3Abgleich.zustand(abgleich));
        dashboard(h, d);
        F3Zugang.segmentKlick(d, 1);
        D2Ansicht.warte(() -> F3Abgleich.fertig(abgleich), 8000);
        String eingelagert = F3Abgleich.zustand(abgleich);
        dashboard(h, d);
        F3Zugang.lauf(d, "ausgelagert");
        F3Zugang.laufOeffnen(d);
        D2Ansicht.warte(() -> F3Abgleich.fertig(abgleich), 8000);
        String protokoll = F3Abgleich.zustand(abgleich);
        dashboard(h, d);
        F3Zugang.doppelklick(d, "OFFEN", "| MEDIEN |");
        D2Ansicht.warte(() -> F3Abgleich.fertig(abgleich), 8000);
        p.gleich("das Segment „Eingelagert“: das Blatt „Umlagern“ mit dieser Speicherart; ein Lauf des Umlagerns: sein"
                + " Protokoll; eine offene Quelle: wieder der Abgleich, jetzt mit KLANG", "UMLAGERN · ERKLAERVIDEO ·"
                + " Speicherart BLOB | UMLAGERN · ERKLAERVIDEO · Protokoll | ABGLEICH · KLANG · Quelle MEDIEN", eingelagert
                + " | " + protokoll + " | " + F3Abgleich.zustand(abgleich));

        SwingUtilities.invokeAndWait(() -> h.befehle().finde("ansicht.aktualisieren").ausfuehren());
        D2Ansicht.warte(() -> h.start().ladungen() > start && !h.start().laedt(), 5000);
        p.gleich("F5, wenn etwas anderes vorn ist: wie bisher die Startübersicht", "start · true", h.modulleiste()
                .gewaehlt() + " · " + (h.start().ladungen() > start));
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        p.pruefe("beendet, keine Verbindung offen", fake.offeneProgramme().isEmpty(), String.valueOf(fake
                .offeneProgramme()));
    }

    /** Holt das Dashboard wieder nach vorn und wartet, bis es gelesen hat. */
    private static String mitThema(Hauptfenster h, Modul suche, String thema) throws Exception {
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("thema." + thema.toLowerCase(java.util.Locale.ROOT)).ausfuehren());
        return E2Zugang.listeImThema(suche);
    }

    private static void dashboard(Hauptfenster h, Modul d) throws Exception {
        int vorher = F3Zugang.lesungen(d);
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.dashboard").ausfuehren());
        F3Zugang.warte(d, vorher);
    }

    private static String letztes(String pillen) {
        return pillen.substring(pillen.lastIndexOf(" · ") + 3);
    }

    // ================================================================ 4 Versionen und Skripte

    private static void skripte(Pruefer p) throws Exception {
        p.abschnitt("4 Versionen und Skripte");
        p.pruefe("Studio ab 0.14.0, Schema ab 0.6.2", Version.mindestens("0.14.0") && Version.SCHEMA_ERWARTET.compareTo(
                "0.6.2") >= 0, Version.STUDIO + " · " + Version.SCHEMA_ERWARTET + " · " + Version.SCHEMA_STAND);
        // Seit F3 sind die Werte in Version keine Festwerte mehr. Eine Klasse, die trotzdem noch eine Version des Schemas
        // in sich trägt, ist vor F3 übersetzt und nicht neu – sie hielte das neue Schema für falsch.
        List<String> alt = new ArrayList<>();
        java.security.CodeSource quelle = Version.class.getProtectionDomain().getCodeSource();
        File klassen = quelle == null ? null : new File(quelle.getLocation().toURI());
        if (klassen != null && klassen.isDirectory()) {
            try (java.util.stream.Stream<java.nio.file.Path> l = Files.walk(klassen.toPath())) {
                for (java.nio.file.Path x : l.filter(y -> y.toString().endsWith(".class")).toList()) {
                    String name = x.getFileName().toString();
                    if (!name.equals("Version.class") && !name.matches("[A-F]\\d(Smoke|Check).*") && Pattern.compile("0\\.6\\.\\d").matcher(
                            new String(Files.readAllBytes(x), StandardCharsets.ISO_8859_1)).find()) {
                        alt.add(name);
                    }
                }
            }
            p.pruefe("keine Klasse des Studios trägt die Version des Schemas noch als Festwert in sich", alt.isEmpty(),
                    alt.isEmpty() ? null : alt + " – in NetBeans „Clean and Build“ und noch einmal");
        }
        File db = new File("db");
        if (!db.isDirectory()) {
            p.info("Der Ordner db/ liegt nicht im Arbeitsverzeichnis – die Skripte werden nicht geprüft.");
            return;
        }
        String info = lies(new File(db, "20_katalog/20_mdb_info.sql"));
        p.pruefe("mdb_info nennt dieselbe Version und denselben Stand wie das Studio", info.contains("c_version   "
                + "CONSTANT VARCHAR2(20) := '" + Version.SCHEMA_ERWARTET + "'") && info.contains("c_stand     CONSTANT"
                + " VARCHAR2(20) := '" + Version.SCHEMA_STAND + "'"), null);
        List<String> tun = new ArrayList<>();
        List<String> zeigen = new ArrayList<>();
        for (File f : db.listFiles()) {
            if (f.getName().matches("nachtrag_\\d+\\.\\d+\\.\\d+\\.sql")) {
                if (Pattern.compile("(?m)^@db/").matcher(lies(f)).find()) {
                    tun.add(f.getName());
                } else if (!lies(f).contains("@db/" + Pruefstand.NACHTRAG)) {
                    zeigen.add(f.getName());
                }
            }
        }
        p.pruefe("es gibt genau einen Nachtrag, der etwas tut – " + Pruefstand.NACHTRAG + "; alle älteren verweisen auf"
                + " ihn", tun.equals(List.of(Pruefstand.NACHTRAG)) && zeigen.isEmpty(), tun + " · " + zeigen);
        String install = lies(new File(db, "install.sql"));
        String nachtrag = lies(new File(db, Pruefstand.NACHTRAG));
        for (String[] x : new String[][] {{"install.sql", install}, {Pruefstand.NACHTRAG, nachtrag}}) {
            List<String> fehlt = new ArrayList<>();
            Matcher m = Pattern.compile("(?m)^@(db/\\S+\\.sql)\\s*$").matcher(x[1]);
            while (m.find()) {
                if (!new File(m.group(1)).isFile()) {
                    fehlt.add(m.group(1));
                }
            }
            p.pruefe("db/" + x[0] + ": jede aufgerufene Datei ist da; das Dashboard kommt nach dem Umlagern, die Sicht vor"
                    + " dem Paket", fehlt.isEmpty() && vor(x[1], "83_mdb_umlagern.sql", "85_sichten.sql") && vor(x[1],
                    "85_sichten.sql", "86_mdb_dashboard.sql"), fehlt.toString());
        }
        String paket = lies(new File(db, "85_dashboard/86_mdb_dashboard.sql"));
        String kopf = paket.substring(0, paket.indexOf("CREATE OR REPLACE PACKAGE BODY"));
        String rumpf = paket.substring(paket.indexOf("CREATE OR REPLACE PACKAGE BODY"));
        List<String> ohne = new ArrayList<>();
        for (String f : F3Fake.FUNKTIONEN) {
            String name = f.replace("(", "");
            if (!Pattern.compile("FUNCTION " + name + "(\\([^)]*\\))? RETURN SYS_REFCURSOR;").matcher(kopf).find()
                    || !nachtrag.contains("l_ref := mdb_dashboard." + name + ";") || !nachtrag.contains("  probe('" + name
                    + "');")) {
                ohne.add(name);
            }
        }
        p.pruefe("jede Funktion, die das Studio fragt, steht im Paket, und der Nachtrag führt jede einmal zur Probe aus",
                ohne.isEmpty() && kopf.contains("FUNCTION laufzeilen(") && zaehle(nachtrag, "  probe('laufzeilen ") == 4,
                ohne.toString());
        p.pruefe("die Platte fragt das Paket an genau zwei Stellen: beim Prüfen vorweg und für eine Quelle ohne gemerkten"
                + " Befund; quellen, zustand und offen gehen über quelle_befund, und der Nachtrag prüft vor der ersten Probe",
                zaehle(rumpf.replaceAll("(?m)--.*$", ""), "mdb_quellen.befund(") == 2 && zaehle(rumpf,
                "mdb_dashboard.quelle_befund(q.name)") == 3 && vor(nachtrag, "  mdb_dashboard.quellen_pruefen;",
                "  probe('tabellen');") && vor(nachtrag, "  probe('offen');", "  mdb_dashboard.quellen_vergessen;"), null);
        p.pruefe("das Paket liest nur: kein INSERT, UPDATE, DELETE, MERGE, COMMIT und keine DDL", !Pattern.compile(
                "(?im)^\\s*(INSERT|UPDATE|DELETE|MERGE|COMMIT|ROLLBACK|EXECUTE IMMEDIATE '(CREATE|ALTER|DROP))\\b").matcher(
                rumpf).find(), null);
        List<String> nichtAscii = new ArrayList<>();
        List<File> alle = new ArrayList<>();
        sammle(db, alle);
        for (File f : alle) {
            String t = lies(f);
            if ((f.getParentFile().getName().equals("85_dashboard") || f.getName().startsWith("nachtrag_") || f.getName()
                    .equals("install.sql") || f.getName().equals("20_mdb_info.sql")) && (!t.chars().allMatch(c -> c < 128)
                    || t.contains("\r"))) {
                nichtAscii.add(f.getName());
            }
        }
        p.pruefe("die neuen und geänderten Skripte sind ASCII mit Unix-Zeilenenden", nichtAscii.isEmpty(), nichtAscii
                .toString());
        // Tabellen, Sichten, Sequenzen und Pakete teilen sich einen Namensraum (ORA-00955, Stand F1-1)
        Map<String, String> namen = new TreeMap<>();
        List<String> doppelt = new ArrayList<>();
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
        p.pruefe("kein Name ist in den Skripten zweimal vergeben – " + namen.size() + " Namen; das Paket heißt"
                + " MDB_DASHBOARD, die Sicht MDB_V_ABGLEICHSTAND", doppelt.isEmpty() && "PACKAGE".equals(namen.get(
                "MDB_DASHBOARD")) && "VIEW".equals(namen.get("MDB_V_ABGLEICHSTAND")), doppelt.toString());
        File bau = new File("build.xml");
        if (bau.isFile()) {
            p.pruefe("build.xml baut die exe unter derselben Version", lies(bau).contains("name=\"exe.version\" value=\""
                    + Version.STUDIO + "\""), null);
        }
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
