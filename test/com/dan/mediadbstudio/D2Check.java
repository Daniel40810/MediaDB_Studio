package com.dan.mediadbstudio;

import com.dan.mediadbstudio.betrachter.D2Zugang;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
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
import java.awt.Dimension;
import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Stufe D2 – die Wiedergabe gegen PDBORCL, mit der Datenschicht des Studios, als MEDIADB. Hier wird wirklich
 * gespielt: mit VLC, stumm.
 *
 * <ol>
 *   <li>Schema: Version und Stand wie erwartet – D2 braucht keinen Nachtrag. VLC steht bereit.</li>
 *   <li>Lesen in Stücken an der Datenbank: ein Film als BLOB und als BFILE aus der Quelle MEDIEN – zweite
 *       Verbindung, Stücke von 1 MB, Sprünge, Prüfsumme; eine Datei, die fehlt.</li>
 *   <li>Wiedergabe im Modul Betrachter: der Probefilm aus dem BLOB und über BFILE, der Probeton, die fehlende
 *       Datei.</li>
 *   <li>Die Probedaten: die Folge E01 in 1920 × 1080 über BFILE – die Probe zu Entscheidung 4: Kommen die Bilder
 *       schnell genug an, wenn VLC sie liefert und das Studio sie malt?</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Der Lauf legt die Mediatabelle {@code D2CHECK} an und entfernt sie wieder. Er schreibt Dateien
 * {@code d2check_*} in den Ordner der Quelle MEDIEN und löscht sie am Ende. Film und Ton der Prüfung erzeugt er
 * selbst (640 × 360, 4 Sekunden; 3 Sekunden Ton). Die Ordner der Erklärvideos werden nur gelesen; an ERKLAERVIDEO
 * ändert er nichts. Während des Laufs gehen Fenster des Betrachters auf, in denen gespielt wird – etwa eine Minute.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/d2_check.txt}.</p>
 */
public final class D2Check {

    private static final String PROTOKOLL = "d2_check.txt";
    private static final String T = "D2CHECK";

    private final Pruefer p = new Pruefer("MediaDB_Studio · D2 Check – Wiedergabe gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private Stromzugang zugang;
    private Mediatabelle tab;
    private File ordner;
    private File arbeit;
    private long filmId;
    private long tonId;
    private long wegId;
    private final byte[] film = D2Medien.avi(640, 360, 100, 25, "MediaDB_Studio · D2 Check");
    private final byte[] ton = D2Medien.wav(3_000, 440);

    public static void main(String[] args) {
        // gespielt wird ohne Tonausgabe
        System.setProperty(Vlc.PROP_TON, "aus");
        int ergebnis = new D2Check().laufen();
        Vlc.beenden();
        System.exit(ergebnis);
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "D2 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        s = v.s;
        // derselbe Zugang, den das Hauptfenster an das Modul hängt
        zugang = (tabelle, fassung) -> Datenbankstrom.oeffnen(v.verbindungen.nebenverbindung(
                Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung);
        try {
            p.abschnitt("1 Schema und VLC");
            p.gleich("mdb_info.version (D2 braucht keinen Nachtrag)", Version.SCHEMA_ERWARTET,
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
                p.info("Ohne VLC gibt es hier nichts zu spielen: VLC 64 Bit installieren (videolan.org) oder seinen"
                        + " Ordner mit -Dmediadbstudio.vlc=… nennen; liegen die Jars von vlcj in lib/? (README)");
                return p.ende(PROTOKOLL);
            }
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = 'MEDIEN'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-d2check-").toFile();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;

            schritt("2 Lesen in Stücken: BLOB und BFILE", this::lesen);
            schritt("3 Wiedergabe im Modul Betrachter", this::wiedergabe);
            if (probedaten) {
                schritt("4 Die Probedaten: Folge E01 in 1920 × 1080", this::probedaten);
            } else {
                p.abschnitt("4 Die Probedaten: Folge E01 in 1920 × 1080");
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
            File[] reste = ordner.listFiles((d, n) -> n.startsWith("d2check_"));
            p.gleich("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht", 0, reste == null ? -1
                    : reste.length);
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung – der Betrachter liest nur", tx == null, tx);
            try {
                p.gleich("keine zweite Verbindung der Wiedergabe ist offen geblieben (V$SESSION)", "0", eins(
                        "SELECT COUNT(*) FROM v$session WHERE program = '" + Verbindungen.PROGRAMM_WIEDERGABE + "'"));
            } catch (SQLException x) {
                p.info("V$SESSION ist für MEDIADB nicht lesbar – ob eine zweite Verbindung offen blieb, ist hier nicht"
                        + " geprüft (" + Protokoll.kurz(x) + ").");
            }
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

    // ================================================================ 2 Lesen in Stücken

    private void lesen() throws Exception {
        File filmDatei = new File(arbeit, "d2check_film.avi");
        Files.write(filmDatei.toPath(), film);
        File tonDatei = new File(arbeit, "d2check_ton.wav");
        Files.write(tonDatei.toPath(), ton);
        Files.write(new File(ordner, "d2check_film.avi").toPath(), film);
        Files.write(new File(ordner, "d2check_weg.avi").toPath(), film);
        p.info("Probefilm: AVI mit 100 JPEG-Bildern, 640 × 360, 25 Bilder je Sekunde, " + MedienDienst.groesse(
                film.length) + "; Probeton: WAV, 3 Sekunden, " + MedienDienst.groesse(ton.length) + " – hier erzeugt.");

        s.jetzt("anlegen", a -> {
            TabellenDienst.entwerfen(a, T, "D2 Check", "Wird vom D2Check angelegt und wieder entfernt.");
            TabellenDienst.anlegen(a, T);
            return null;
        });
        tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        filmId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d2check_film", "D2 Check – Film", null, null,
                null, null), null, Inhalt.einlagern("Original", filmDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, filmId, Inhalt.verweis("Verweis", "MEDIEN", "d2check_film.avi"),
                null));
        tonId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d2check_ton", "D2 Check – Ton", null, null,
                null, null), null, Inhalt.einlagern("Original", tonDatei), null));
        wegId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d2check_weg", "D2 Check – Datei fehlt", null,
                null, null, null), null, Inhalt.verweis("Original", "MEDIEN", "d2check_weg.avi"), null));
        Medium m = lies(tab, filmId);
        Medium t = lies(tab, tonId);
        p.gleich("angelegt: ein Film mit zwei Fassungen (BLOB, BFILE), ein Ton (BLOB), ein Verweis",
                "BLOB/BFILE · FILM FILM · BLOB · TON", arten(m) + " · " + darstellungen(m) + " · " + arten(t) + " · "
                        + darstellungen(t));

        // BLOB
        Fassung fb = m.fassungen().get(0);
        long t0 = System.nanoTime();
        Datenbankstrom d = (Datenbankstrom) zugang.oeffnen(T, fb);
        long offenMs = (System.nanoTime() - t0) / 1_000_000;
        byte[] puffer = new byte[16_384];
        int n = d.lies(0, puffer, puffer.length);
        boolean anfang = n == 16_384 && Arrays.equals(puffer, Arrays.copyOfRange(film, 0, 16_384));
        int mitte = film.length / 2 + 4321;
        n = d.lies(mitte, puffer, puffer.length);
        boolean aus = n == 16_384 && Arrays.equals(puffer, Arrays.copyOfRange(film, mitte, mitte + 16_384));
        n = d.lies(film.length - 100, puffer, puffer.length);
        boolean ende = n == 100 && Arrays.equals(Arrays.copyOf(puffer, 100), Arrays.copyOfRange(film, film.length - 100,
                film.length)) && d.lies(film.length, puffer, puffer.length) == 0;
        p.pruefe("BLOB: der Strom öffnet auf einer zweiten Verbindung und liest an jeder Stelle – Anfang, Mitte, die"
                + " letzten 100 Byte, dahinter nichts", d.laenge() == film.length && anfang && aus && ende, "geöffnet in "
                + offenMs + " ms · " + d.holungen() + " Stücke · " + d.spruenge() + " Sprünge");
        long[] ganz = ganzLesen(d);
        p.pruefe("BLOB von vorn bis hinten in Stücken von 1 MB: SHA-256 wie im Katalog", ganz[0] == film.length
                && sha.equalsIgnoreCase(fb.sha256()) && ganz[2] == (film.length + Datenbankstrom.FENSTER - 1)
                / Datenbankstrom.FENSTER, MedienDienst.groesse(ganz[0]) + " in " + ganz[1] + " ms, " + ganz[2] + " Stücke");
        d.close();
        p.pruefe("geschlossen", d.geschlossen(), null);

        // BFILE
        Fassung fv = m.fassungen().get(1);
        Datenbankstrom z = (Datenbankstrom) zugang.oeffnen(T, fv);
        n = z.lies(mitte, puffer, puffer.length);
        boolean ausDatei = n == 16_384 && Arrays.equals(puffer, Arrays.copyOfRange(film, mitte, mitte + 16_384));
        long[] ganzDatei = ganzLesen(z);
        p.pruefe("BFILE: die Datei aus dem Ordner der Quelle kommt stückweise über die Datenbank, auch mitten heraus;"
                + " SHA-256 wie im Katalog", z.laenge() == film.length && ausDatei && ganzDatei[0] == film.length
                && sha.equalsIgnoreCase(fv.sha256()), MedienDienst.groesse(ganzDatei[0]) + " in " + ganzDatei[1] + " ms, "
                + ganzDatei[2] + " Stücke");
        z.close();
        String oft = null;
        int mal = 0;
        try {
            for (; mal < 24; mal++) {
                // jede Verbindung darf nur wenige Dateien zugleich offen haben (ORA-22290) – hier ist es je Strom eine
                // eigene Verbindung; geprüft wird, dass Öffnen und Schließen sauber paaren
                Datenbankstrom x = (Datenbankstrom) zugang.oeffnen(T, fv);
                x.lies(0, puffer, 1024);
                x.close();
            }
        } catch (Exception x) {
            oft = Protokoll.kurz(x);
        }
        p.pruefe("24-mal geöffnet, gelesen und geschlossen: Verbindung und Datei werden jedes Mal frei", mal == 24
                && oft == null, mal + " von 24" + (oft == null ? "" : " · " + oft));

        // fehlende Datei
        loesche("d2check_weg.avi");
        Fassung fw = lies(tab, wegId).fassungen().get(0);
        String fehlt = null;
        int code = 0;
        try {
            zugang.oeffnen(T, fw).close();
        } catch (SQLException x) {
            fehlt = Protokoll.kurz(x);
            code = x.getErrorCode();
        }
        p.pruefe("die Datei fehlt: Die Datenbank meldet ORA-22288 schon beim Öffnen des Stroms", code == 22288, fehlt);
    }

    private String sha = "";

    /** Liest den Strom von vorn bis hinten, wie ein Abspieler: in Stücken von 16 KB. @return Bytes, ms, Holungen */
    private long[] ganzLesen(Datenbankstrom d) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] puffer = new byte[16_384];
        long vorher = d.holungen();
        long t0 = System.nanoTime();
        long ab = 0;
        int n;
        while ((n = d.lies(ab, puffer, puffer.length)) > 0) {
            md.update(puffer, 0, n);
            ab += n;
        }
        StringBuilder h = new StringBuilder();
        for (byte b : md.digest()) {
            h.append(String.format("%02x", b));
        }
        sha = h.toString();
        return new long[] {ab, (System.nanoTime() - t0) / 1_000_000, d.holungen() - vorher};
    }

    // ================================================================ 3 Wiedergabe

    private void wiedergabe() throws Exception {
        if (tab == null) {
            p.info("Die Mediatabelle des Laufs steht nicht – Abschnitt übersprungen.");
            return;
        }
        Medium m = lies(tab, filmId);
        D2Zugang.Lauf l = D2Zugang.spielen(s, zugang, tab, m, null, "d2_check_film.png", C1SmokeTest.melder(p), true);
        if (l != null) {
            p.pruefe("der Probefilm aus dem BLOB: VLC spielt ihn – Dauer 4 Sekunden, Bild 640 × 360",
                    "FILM".equals(l.ansicht()) && Math.abs(l.dauerMs() - 4_000) <= 80 && new Dimension(640, 360).equals(
                            l.bild()) && l.meldung().contains("stückweise aus der Datenbank"), l.ansicht() + " · "
                            + l.dauerMs() + " ms · " + l.bild() + " · " + l.meldung());
            p.pruefe("VLC liefert die Bilder, das Studio malt sie", l.bilder() >= 20 && l.gemalt() >= 10
                    && l.zeitNachSpielen() >= 800, l.bilder() + " Bilder, " + String.format(Locale.GERMANY, "%.1f",
                    l.bilderJeSekunde()) + " je Sekunde · " + l.gemalt() + "-mal gemalt · Zeit " + l.zeitNachSpielen()
                    + " ms");
            p.pruefe("was zu sehen ist, ist das Bild der Stelle: Das Feld im Probefilm zeigt dieselbe Stelle wie die"
                    + " Uhr", l.stelleImBild() >= 0 && Math.abs(l.stelleImBild() - l.zeitNachSpielen() / 4000.0) <= 0.2,
                    String.format(Locale.GERMANY, "im Bild %.2f · nach der Uhr %.2f", l.stelleImBild(),
                            l.zeitNachSpielen() / 4000.0));
            p.pruefe("in der Pause steht die Zeit; ein Sprung in der Pause holt das Bild der neuen Stelle",
                    l.pauseSteht() && Math.abs(l.zeitNachSprung() - 3_000) <= 150 && Math.abs(l.stelleNachSprung() - 0.75)
                            <= 0.12, "Zeit " + l.zeitNachSprung() + " ms · " + String.format(Locale.GERMANY,
                            "im Bild %.2f", l.stelleNachSprung()));
            p.pruefe("bis zum Ende gespielt; gelesen wurde in Stücken über die zweite Verbindung, auf einem Faden des"
                    + " Betrachters", "ENDE".equals(l.amEnde()) && l.holungen() >= 2 && l.bytes() >= film.length
                    && String.valueOf(l.faden()).startsWith("mediadbstudio-betrachter-"), l.amEnde() + " · "
                    + l.holungen() + " Stücke · " + MedienDienst.groesse(l.bytes()) + " · " + l.spruenge() + " Sprünge");
        }
        D2Zugang.Lauf b = D2Zugang.spielen(s, zugang, tab, m, m.fassungen().get(1), null, C1SmokeTest.melder(p), true);
        if (b != null) {
            p.pruefe("derselbe Film als Verweis: über die Datenbank aus MEDIEN, mit Bild und bis zum Ende",
                    "FILM".equals(b.ansicht()) && b.meldung().contains("über die Datenbank aus MEDIEN") && b.bilder() >= 20
                            && Math.abs(b.stelleImBild() - b.zeitNachSpielen() / 4000.0) <= 0.2 && "ENDE".equals(
                            b.amEnde()), b.meldung() + " · " + b.bilder() + " Bilder · " + b.amEnde());
        }
        D2Zugang.Lauf t = D2Zugang.spielen(s, zugang, tab, lies(tab, tonId), null, "d2_check_ton.png",
                C1SmokeTest.melder(p), false);
        if (t != null) {
            p.pruefe("der Probeton aus dem BLOB: Dauer 3 Sekunden, die Zeit läuft, kein Bild, bis zum Ende",
                    "TON".equals(t.ansicht()) && Math.abs(t.dauerMs() - 3_000) <= 80 && t.zeitNachSpielen() >= 800
                            && t.bild() == null && t.pauseSteht() && "ENDE".equals(t.amEnde()), t.ansicht() + " · "
                            + t.dauerMs() + " ms · Zeit " + t.zeitNachSpielen() + " ms · " + t.amEnde());
        }
        String weg = D2Zugang.zeigt(s, zugang, tab, lies(tab, wegId), null);
        p.pruefe("die Datei fehlt: statt der Wiedergabe eine Karte mit der Meldung der Datenbank", weg.startsWith(
                "KARTE FEHLER") && weg.contains("ORA-22288"), weg);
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
        Fassung f = null;
        for (Fassung x : folge.fassungen()) {
            if (f == null && "BFILE".equals(x.speicherart())) {
                f = x;
            }
        }
        if (f == null || !"1".equals(eins("SELECT mdb_datei.vorhanden(?, ?) FROM dual", f.quelle(), f.datei()))) {
            p.info("Der Film der Folge E01 liegt nicht in seiner Quelle – nicht gespielt.");
            return;
        }
        D2Zugang.Lauf l = D2Zugang.spielen(s, zugang, e, folge, f, "d2_check_e01.png", C1SmokeTest.melder(p), false);
        if (l == null) {
            return;
        }
        Long katalog = folge.dauerMs();
        p.pruefe("die Folge E01 über BFILE: VLC spielt sie – Bild 1920 × 1080, die Dauer wie im Katalog (auf eine"
                + " Sekunde)", "FILM".equals(l.ansicht()) && new Dimension(1920, 1080).equals(l.bild()) && (katalog == null
                || Math.abs(l.dauerMs() - katalog) <= 1_000), l.bild() + " · " + l.dauerMs() + " ms · Katalog " + katalog
                + " ms");
        p.pruefe("die Probe zu Entscheidung 4: In 1920 × 1080 kommen die Bilder schnell genug an und werden gemalt"
                + " (mindestens 24 je Sekunde geliefert, 20 gemalt – der Film hat 30)", l.bilderJeSekunde() >= 24
                && l.gemalt() >= 30, String.format(Locale.GERMANY, "%.1f Bilder je Sekunde geliefert", l.bilderJeSekunde())
                + " · in 1,5 Sekunden " + l.gemalt() + "-mal gemalt");
        p.pruefe("Pause, Sprung auf drei Viertel, Sprung kurz vor das Ende, bis zum Ende gespielt", l.pauseSteht()
                && Math.abs(l.zeitNachSprung() - l.dauerMs() * 3 / 4) <= 500 && "ENDE".equals(l.amEnde()), "Zeit nach dem"
                + " Sprung " + l.zeitNachSprung() + " ms · " + l.amEnde());
        p.info("gelesen aus " + f.quelle() + " / " + f.datei() + " (" + MedienDienst.groesse(f.bytes() == null ? 0
                : f.bytes()) + "): " + MedienDienst.groesse(l.bytes()) + " in " + l.holungen() + " Stücken, " + l.spruenge()
                + " Sprünge – VLC liest voraus, auch über die gespielte Stelle hinaus.");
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
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("d2check_"));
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

    private static String arten(Medium m) {
        StringBuilder b = new StringBuilder();
        for (Fassung f : m.fassungen()) {
            b.append(b.length() == 0 ? "" : "/").append(f.speicherart());
        }
        return b.toString();
    }

    private static String darstellungen(Medium m) {
        StringBuilder b = new StringBuilder();
        for (Fassung f : m.fassungen()) {
            b.append(b.length() == 0 ? "" : " ").append(Inhaltsdienst.darstellung(f));
        }
        return b.toString();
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
