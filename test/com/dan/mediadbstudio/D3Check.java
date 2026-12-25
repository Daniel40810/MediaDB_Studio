package com.dan.mediadbstudio;

import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.D3Zugang;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Pruefung;
import com.dan.mediadbstudio.betrachter.bild.Bildleser;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.betrachter.wiedergabe.D3Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.io.File;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;

/**
 * Stufe D3 – Sprungmarken, Fassungswechsel, Plakat und Standbild gegen PDBORCL, mit der Datenschicht des Studios, als
 * MEDIADB. Gespielt wird mit VLC, stumm.
 *
 * <ol>
 *   <li>Schema: Version und Stand wie erwartet – D3 braucht keinen Nachtrag. VLC steht bereit.</li>
 *   <li>Eigene Mediatabelle: ein Film als BLOB und als BFILE, ein Bild als Plakat, eine Textdatei mit Kapiteln und
 *       gesprochenem Text – daraus macht der Lader die Sprungmarken.</li>
 *   <li>Die Wiedergabe im Modul Betrachter: Plakat, Listen, laufendes Kapitel, Untertitel; Wechsel der Fassung beim
 *       Spielen und in der Pause; Standbild als PNG und als neue Fassung – und was danach in der Datenbank steht.</li>
 *   <li>Die Probedaten: die Folge E01 mit ihren Marken, dem Standbild als Plakat und dem Wechsel zur Fassung ohne
 *       Stimme. Eingelagert wird dort nichts.</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Der Lauf legt die Mediatabelle {@code D3CHECK} an und entfernt sie wieder. Er schreibt Dateien
 * {@code d3check_*} in den Ordner der Quelle MEDIEN und löscht sie am Ende. Den Film der Prüfung erzeugt er selbst
 * (640 × 360, 4 Sekunden). Die Ordner der Erklärvideos werden nur gelesen; an ERKLAERVIDEO ändert er nichts. Während
 * des Laufs gehen Fenster des Betrachters auf, in denen gespielt wird – etwa eine halbe Minute.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/d3_check.txt}.</p>
 */
public final class D3Check {

    private static final String PROTOKOLL = "d3_check.txt";
    private static final String T = "D3CHECK";
    private static final String TEXT = "\n== KAPITEL ==\n0:00  Anfang\n0:01  Mitte\n0:03  Schluss\n\n== GESPROCHENER TEXT"
            + " ==\n0:00  Erster Satz der Prüfung.\n0:03  Zweiter Satz, mit Umlauten: äöü ß.\n";

    private final Pruefer p = new Pruefer("MediaDB_Studio · D3 Check – Sprungmarken, Fassungswechsel, Standbild gegen"
            + " PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private Stromzugang zugang;
    private Mediatabelle tab;
    private File ordner;
    private File arbeit;
    private long filmId;
    private final byte[] film = D2Medien.avi(640, 360, 100, 25, "MediaDB_Studio · D3 Check");

    public static void main(String[] args) {
        // gespielt wird ohne Tonausgabe
        System.setProperty(Vlc.PROP_TON, "aus");
        int ergebnis = new D3Check().laufen();
        Vlc.beenden();
        System.exit(ergebnis);
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "D3 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        s = v.s;
        zugang = (tabelle, fassung) -> Datenbankstrom.oeffnen(v.verbindungen.nebenverbindung(
                Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung);
        try {
            p.abschnitt("1 Schema und VLC");
            p.gleich("mdb_info.version (D3 braucht keinen Nachtrag)", Version.SCHEMA_ERWARTET,
                    eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.4.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            Vlc.Stand stand = Vlc.stand();
            if (!p.pruefe("VLC steht bereit", stand.bereit(), stand.bereit() ? "VLC " + stand.version() + (stand.ort()
                    == null ? "" : " aus " + stand.ort()) : stand.hinweis())) {
                return p.ende(PROTOKOLL);
            }
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = 'MEDIEN'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-d3check-").toFile();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;

            schritt("2 Eigene Mediatabelle: Film, Plakat, Textdatei mit Marken", this::anlegen);
            schritt("3 Wiedergabe im Modul Betrachter", this::wiedergabe);
            if (probedaten) {
                schritt("4 Die Probedaten: Folge E01", this::probedaten);
            } else {
                p.abschnitt("4 Die Probedaten: Folge E01");
                p.info("Die Mediatabelle ERKLAERVIDEO gibt es nicht – Abschnitt übersprungen (erst @db/laden.sql).");
            }

            p.abschnitt("5 Nichts geblieben");
            long bis = System.currentTimeMillis() + 5_000;
            while (Vlc.offen() > 0 && System.currentTimeMillis() < bis) {
                Thread.sleep(50);
            }
            p.gleich("kein Abspieler ist mehr offen", 0, Vlc.offen());
            aufraeumen(false);
            p.gleich("Mediatabellen und Objekte vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
            }
            File[] reste = ordner.listFiles((d, n) -> n.startsWith("d3check_"));
            p.gleich("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht", 0, reste == null ? -1
                    : reste.length);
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
            v.close();
        }
        return p.ende(PROTOKOLL);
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

    // ================================================================ 2 Anlegen

    private void anlegen() throws Exception {
        File filmDatei = new File(arbeit, "d3check_film.avi");
        Files.write(filmDatei.toPath(), film);
        File plakatDatei = new File(arbeit, "d3check_plakat.png");
        Files.write(plakatDatei.toPath(), D1Zugang.png(640, 360, "D3 Check"));
        Files.write(new File(ordner, "d3check_film.avi").toPath(), film);
        s.jetzt("anlegen", a -> {
            TabellenDienst.entwerfen(a, T, "D3 Check", "Wird vom D3Check angelegt und wieder entfernt.");
            TabellenDienst.anlegen(a, T);
            return null;
        });
        tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        filmId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d3check_film", "D3 Check – Film", null, null,
                null, null), null, Inhalt.einlagern("Original", filmDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, filmId, Inhalt.verweis("Verweis", "MEDIEN", "d3check_film.avi"),
                null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, filmId, Inhalt.einlagern("Plakat", plakatDatei), null));
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, filmId));
        String name = s.jetzt("text", a -> MedienDienst.textAnlegen(a, T, filmId, vorschlag + TEXT));
        Medium m = lies(tab, filmId);
        long kapitel = m.marken().stream().filter(x -> "KAPITEL".equals(x.art())).count();
        p.pruefe("angelegt: ein Film mit drei Fassungen (BLOB, BFILE, das Plakat als BLOB) und der Textdatei " + name
                + " – der Lader macht daraus drei Kapitel und zwei Zeilen gesprochenen Text", m.fassungen().size() == 3
                && kapitel == 3 && m.marken().size() == 5 && m.marken().stream().anyMatch(x -> "TEXT".equals(x.art())
                && x.abMs() == 3_000 && x.text().contains("äöü ß")), m.fassungen().size() + " Fassungen · " + kapitel
                + " Kapitel · " + (m.marken().size() - kapitel) + " Zeilen Text");
    }

    // ================================================================ 3 Wiedergabe

    private void wiedergabe() throws Exception {
        if (tab == null || filmId == 0) {
            p.info("Die Mediatabelle des Laufs steht nicht – Abschnitt übersprungen.");
            return;
        }
        Medium m = lies(tab, filmId);
        File png = new File(arbeit, "standbild.png");
        D3Zugang.Lauf l = D3Zugang.lauf(s, zugang, tab, m, m.fassungen().get(0), m.fassungen().get(1), png,
                "d3_check_film.png", C1SmokeTest.melder(p), true);
        if (l == null) {
            return;
        }
        p.pruefe("das Plakat ist die Bild-Fassung, die Listen kommen aus den Marken, die Leiste trägt drei Striche",
                "640 × 360".equals(l.plakat()) && l.schalter().equals(List.of("Kapitel 3", "Gesprochener Text 2"))
                        && l.striche() == 3, l.plakat() + " · " + l.schalter() + " · " + l.striche() + " Striche");
        p.pruefe("nach gut einer Sekunde läuft das Kapitel „Mitte“, und die Untertitelzeile zeigt den ersten Satz",
                "0:01 Mitte".equals(l.laufendesKapitel()) && "Erster Satz der Prüfung.".equals(l.untertitel()),
                l.laufendesKapitel() + " · " + l.untertitel());
        D3Zugang.pruefeLauf(C1SmokeTest.melder(p), l, 4_000);

        // was danach in der Datenbank steht
        Medium nach = lies(tab, filmId);
        Fassung neu = nach.fassungen().stream().filter(x -> x.bezeichnung().equals(l.eingelagert())).findFirst()
                .orElse(null);
        if (!p.pruefe("in der Datenbank steht die neue Fassung: eingelagert, ein PNG, mit Größe und Prüfsumme",
                neu != null && "BLOB".equals(neu.speicherart()) && "image/png".equals(neu.mime()) && neu.bytes() != null
                        && neu.bytes() > 1_000 && neu.sha256() != null && nach.fassungen().size() == 4 && !neu.haupt(),
                neu == null ? "keine Fassung „" + l.eingelagert() + "“" : neu.bezeichnung() + " · " + neu.dateiname() + " · "
                        + neu.mime() + " · " + neu.bytes() + " Byte")) {
            return;
        }
        Inhaltsdienst.Inhalt i = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, neu, Inhaltsdienst.ANSEHEN_BIS, null));
        Bildleser.Ergebnis b = Bildleser.lesen(i.daten(), Inhaltsdienst.name(neu));
        double stelle = b.daten() == null ? -1 : D3Ansicht.stelleImStandbild(b.daten().erstes().anzeige());
        p.pruefe("zurückgelesen: dasselbe Bild – 640 × 360, SHA-256 wie im Katalog, und es zeigt eine Stelle des Films",
                i.pruefung() == Pruefung.STIMMT && b.daten() != null && b.daten().breite() == 640 && b.daten().hoehe()
                        == 360 && stelle >= 0, i.bytes() + " Byte · " + i.pruefung() + " · " + String.format(
                        Locale.GERMANY, "im Bild %.2f", stelle));
        p.pruefe("Hauptfassung, Marken und die anderen Fassungen sind geblieben", nach.fassungen().get(0).haupt()
                && nach.fassungen().get(0).id() == m.fassungen().get(0).id() && nach.marken().equals(m.marken())
                && nach.fassungen().subList(0, 3).equals(m.fassungen()), nach.fassungen().size() + " Fassungen · "
                + nach.marken().size() + " Marken");
    }

    // ================================================================ 4 Probedaten

    private void probedaten() throws Exception {
        Mediatabelle e = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle("ERKLAERVIDEO");
        String id = eins("SELECT medium_id FROM erklaervideo WHERE kennung = 'VIDEOS_CTX/E01'");
        if (id == null) {
            p.info("Die Folge VIDEOS_CTX/E01 steht nicht in ERKLAERVIDEO – Abschnitt übersprungen.");
            return;
        }
        Medium folge = lies(e, Long.parseLong(id));
        Fassung erste = null;
        Fassung zweite = null;
        for (Fassung x : folge.fassungen()) {
            if ("BFILE".equals(x.speicherart()) && "1".equals(eins("SELECT mdb_datei.vorhanden(?, ?) FROM dual",
                    x.quelle(), x.datei()))) {
                if (erste == null) {
                    erste = x;
                } else if (zweite == null) {
                    zweite = x;
                }
            }
        }
        if (erste == null) {
            p.info("Der Film der Folge E01 liegt nicht in seiner Quelle – nicht gespielt.");
            return;
        }
        long kapitel = folge.kapitel();
        long texte = folge.marken().size() - kapitel;
        D3Zugang.Lauf l = D3Zugang.lauf(s, zugang, e, folge, erste, zweite, new File(arbeit, "e01.png"), "d3_check_e01.png",
                C1SmokeTest.melder(p), false);
        if (l == null) {
            return;
        }
        p.pruefe("die Folge E01: ihr Standbild als Plakat, " + kapitel + " Kapitel und " + texte + " Zeilen gesprochener"
                + " Text in den Listen, ein Strich je Kapitel", "640 × 360".equals(l.plakat()) && l.schalter().equals(
                List.of("Kapitel " + kapitel, "Gesprochener Text " + texte)) && l.striche() == kapitel, l.plakat() + " · "
                + l.schalter() + " · " + l.striche() + " Striche");
        p.info("nach gut einer Sekunde: Kapitel „" + l.laufendesKapitel() + "“, Untertitel „" + l.untertitel() + "“");
        if (zweite != null) {
            p.pruefe("Wechsel zur Fassung „" + zweite.bezeichnung() + "“ beim Spielen: an derselben Stelle weiter",
                    "SPIELT".equals(l.nachWechsel()) && l.zeitNachWechsel() >= l.zeitVorWechsel() - 200
                            && l.zeitNachWechsel() <= l.zeitVorWechsel() + 2_500, "vorher " + l.zeitVorWechsel()
                            + " ms · danach " + l.zeitNachWechsel() + " ms · " + l.nachWechsel());
            p.pruefe("und zurück aus der Pause: wieder in der Pause, an der Stelle", "PAUSE".equals(l.nachWechselPause())
                    && Math.abs(l.zeitInPause() - l.zeitNachWechsel()) <= 1_500, l.nachWechselPause() + " · Zeit "
                    + l.zeitInPause() + " ms");
        } else {
            p.info("Die Folge hat keine zweite Film-Fassung in ihrer Quelle – der Wechsel ist hier nicht geprüft.");
        }
        p.pruefe("Standbild als PNG in der Größe des Films", "1920 × 1080".equals(l.standbild())
                && l.meldungStandbild().contains(" gespeichert: "), l.standbild() + " · " + l.meldungStandbild());
    }

    // ================================================================ Hilfen

    /** Entfernt die Mediatabelle des Laufs und seine Dateien im Ordner der Quelle MEDIEN. */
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
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("d3check_"));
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
                + " FROM mdb_spalte) || ' Spalten, ' || (SELECT COUNT(*) FROM user_objects) || ' Objekte' FROM dual");
    }

    private String erklaervideo() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM erklaervideo_fassung)"
                + " || '/' || (SELECT COUNT(*) FROM erklaervideo_marke) || '/' || (SELECT TO_CHAR(MAX(NVL(geaendert_am,"
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) FROM dual");
    }

    private Medium lies(Mediatabelle t, long id) throws Exception {
        return s.jetzt("lesen", a -> BibliothekDienst.medium(a, t, id));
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
}
