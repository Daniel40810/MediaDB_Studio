package com.dan.mediadbstudio.betrachter;

import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Darstellung;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Medienquelle;
import com.dan.mediadbstudio.betrachter.wiedergabe.Probeabspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code D2SmokeTest} und der Teil von {@code D2Check}, der das Modul Betrachter mit Film und Ton
 * bedient – im Paket des Moduls, weil sie dieselben Methoden rufen wie die Schalter.
 */
public final class D2Zugang {

    /** Was die Prüfungen vom Stellvertreter der Datenbank brauchen – über das von D1 hinaus. */
    public interface Stellvertreter extends D1Zugang.Stellvertreter {

        /** Wie viele Stücke bisher aus einem BLOB oder BFILE geholt wurden. */
        int lobStuecke();

        /** Die Programmnamen der Verbindungen, die gerade offen sind. */
        List<String> offeneProgramme();
    }

    /** Was {@code D2Check} von einer Wiedergabe an der echten Datenbank wissen will. */
    public record Lauf(String ansicht, String meldung, long dauerMs, Dimension bild, long bilder, double bilderJeSekunde,
            long gemalt, long zeitNachSpielen, long zeitNachSprung, double stelleImBild, double stelleNachSprung,
            boolean pauseSteht, String amEnde, long holungen, long bytes, long spruenge, String faden) {
    }

    private static final String T = "ERKLAERVIDEO";
    private static final String PROGRAMM = "MediaDB_Studio-Wiedergabe";
    /** Die Anweisung, mit der das Plakat der Folge E01 kommt: ihr Standbild, über die Sitzung (seit D3). */
    static final String PLAKAT = "SELECT inhalt FROM erklaervideo_fassung WHERE fassung_id = ? [13]";

    private D2Zugang() {
    }

    public static void pruefen(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang, File ordner) throws Exception {
        strom(p, s, f, zugang);
        D2Ansicht.pruefen(p);
        modul(p, s, f, zugang, ordner);
        vlc(p, s, f, zugang);
    }

    // ================================================================ 1 Strom aus der Datenbank

    private static void strom(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang) throws Exception {
        p.abschnitt("1 Lesen aus der Datenbank in Stücken");
        f.zuruecksetzen();
        byte[] film = D1Zugang.muster(2_600_000);
        long blob = f.fassung(2, "Film im BLOB", "BLOB", null, null, null, "probe.avi", "video/x-msvideo", film);
        f.inhalt(11, film);
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));
        Medium zwei = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 2));
        Fassung fb = D1Zugang.fassung(zwei, blob);
        Fassung fv = eins.fassungen().get(0);
        String faden = Thread.currentThread().getName();

        // BLOB
        f.vergessen();
        int stuecke = f.lobStuecke();
        Datenbankstrom d = (Datenbankstrom) zugang.oeffnen(T, fb);
        p.pruefe("eingelagert: eine Anweisung holt den Zeiger auf den BLOB – auf einer zweiten Verbindung mit eigenem"
                + " Programmnamen und auf dem Faden, der öffnet; gelesen ist noch nichts", d.laenge() == film.length
                && f.anweisungen().equals(List.of("SELECT inhalt FROM erklaervideo_fassung WHERE fassung_id = ? [" + blob
                        + "]")) && f.faeden().keySet().equals(java.util.Set.of(faden)) && f.offeneProgramme().contains(
                        PROGRAMM) && f.lobStuecke() == stuecke && d.holungen() == 0, f.anweisungen() + " · "
                + f.faeden().keySet() + " · " + f.offeneProgramme());
        byte[] puffer = new byte[16_384];
        int n = d.lies(0, puffer, puffer.length);
        p.pruefe("das erste Stück: 16 KB gewünscht, 16 KB bekommen, der Inhalt stimmt – geholt hat der Strom dafür ein"
                + " Fenster von 1 MB", n == 16_384 && Arrays.equals(puffer, Arrays.copyOfRange(film, 0, 16_384))
                && d.holungen() == 1 && d.bytes() == Datenbankstrom.FENSTER && f.lobStuecke() == stuecke + 1, n + " Byte · "
                + d.holungen() + " Holung · " + d.bytes() + " Byte");
        long ab = n;
        int aufrufe = 1;
        boolean gleich = true;
        while (ab < Datenbankstrom.FENSTER) {
            int k = d.lies(ab, puffer, puffer.length);
            gleich &= k > 0 && Arrays.equals(Arrays.copyOf(puffer, k), Arrays.copyOfRange(film, (int) ab, (int) ab + k));
            ab += k;
            aufrufe++;
        }
        p.pruefe("der Reihe nach weiter bis 1 MB: " + aufrufe + " Fragen des Abspielers, eine an die Datenbank", gleich
                && aufrufe == 64 && d.holungen() == 1 && f.lobStuecke() == stuecke + 1 && d.spruenge() == 0, aufrufe
                + " Fragen · " + d.holungen() + " Holung · " + d.spruenge() + " Sprünge");
        n = d.lies(ab, puffer, puffer.length);
        p.pruefe("über das Fenster hinaus: das nächste Stück, kein Sprung", n == 16_384 && d.holungen() == 2
                && d.spruenge() == 0 && puffer[0] == film[(int) ab], d.holungen() + " Holungen · " + d.spruenge()
                + " Sprünge");
        n = d.lies(200_000, puffer, puffer.length);
        p.pruefe("zurück an eine frühere Stelle: ein Sprung, ein neues Stück, der Inhalt von dort", n == 16_384
                && Arrays.equals(puffer, Arrays.copyOfRange(film, 200_000, 216_384)) && d.holungen() == 3
                && d.spruenge() == 1, d.holungen() + " Holungen · " + d.spruenge() + " Sprung");
        n = d.lies(film.length - 100, puffer, puffer.length);
        int hinten = d.lies(film.length, puffer, puffer.length);
        p.pruefe("kurz vor dem Ende gibt es nur den Rest, am Ende und davor nichts", n == 100 && hinten == 0
                && d.lies(-5, puffer, puffer.length) == 0 && d.lies(0, puffer, 0) == 0, n + " · " + hinten);
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        long vorher = d.holungen();
        ab = 0;
        while ((n = d.lies(ab, puffer, puffer.length)) > 0) {
            md.update(puffer, 0, n);
            ab += n;
        }
        p.pruefe("von vorn bis hinten gelesen: 2,5 MB in drei Stücken, SHA-256 wie der Inhalt", ab == film.length
                && hex(md.digest()).equalsIgnoreCase(Inhaltsdienst.sha256(film)) && d.holungen() - vorher == 3, ab
                + " Byte · " + (d.holungen() - vorher) + " Holungen");
        p.pruefe("die Sitzung des Studios blieb dabei frei: keine Anweisung auf ihrem Faden", f.faeden().keySet()
                .stream().noneMatch(x -> x.startsWith("mediadbstudio-db-")) && f.anweisungen().size() == 1,
                String.valueOf(f.faeden()));
        d.close();
        d.close();
        String danach = null;
        try {
            d.lies(0, puffer, puffer.length);
        } catch (IOException x) {
            danach = x.getMessage();
        }
        p.pruefe("schließen gibt die zweite Verbindung frei; danach liest der Strom nicht mehr", d.geschlossen()
                && !f.offeneProgramme().contains(PROGRAMM) && "Der Strom ist geschlossen.".equals(danach),
                f.offeneProgramme() + " · " + danach);

        // BFILE
        f.vergessen();
        int zu = f.bfileGeschlossen();
        Datenbankstrom v = (Datenbankstrom) zugang.oeffnen(T, fv);
        n = v.lies(1_500_000, puffer, puffer.length);
        p.pruefe("verwiesen: der Zeiger kommt aus der View, die Datei öffnet der Datenbankdienst; gelesen wird mitten"
                + " aus der Datei", v.laenge() == film.length && f.anweisungen().equals(List.of("SELECT zeiger FROM"
                + " erklaervideo_fassung_v WHERE fassung_id = ? [11]")) && n == 16_384 && Arrays.equals(puffer,
                Arrays.copyOfRange(film, 1_500_000, 1_516_384)) && v.holungen() == 1, f.anweisungen() + " · " + n);
        v.close();
        p.pruefe("schließen schließt auch die Datei auf dem Server", f.bfileGeschlossen() == zu + 1
                && !f.offeneProgramme().contains(PROGRAMM), (f.bfileGeschlossen() - zu) + " geschlossen · "
                + f.offeneProgramme());

        // was nicht geht
        String fehlt = wirft(() -> zugang.oeffnen(T, eins.fassungen().get(1)));
        p.pruefe("die Datei fehlt: ORA-22288 schon beim Öffnen, und die zweite Verbindung ist wieder zu",
                fehlt.contains("ORA-22288") && !f.offeneProgramme().contains(PROGRAMM), fehlt);
        String weg = wirft(() -> zugang.oeffnen(T, D1Zugang.fassung(999, "Weg", "BLOB", null, null, null, "weg.mp4",
                "video/mp4", 5L, null)));
        p.pruefe("die Fassung gibt es nicht mehr: eine klare Meldung, keine offene Verbindung", weg.contains(
                "gibt es nicht mehr") && !f.offeneProgramme().contains(PROGRAMM), weg);
        String adresse = wirft(() -> zugang.oeffnen(T, eins.fassungen().get(3)));
        p.pruefe("eine Adresse ist kein Fall für den Strom: Die ruft der Abspieler selbst ab", adresse.contains(
                "ruft der Abspieler selbst ab") && !f.offeneProgramme().contains(PROGRAMM), adresse);
        f.inhalt(11, null);
    }

    // ================================================================ 3 Modul

    private static void modul(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang, File ordner) throws Exception {
        p.abschnitt("3 Modul Betrachter: Film und Ton");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        f.zuruecksetzen();
        byte[] film = D1Zugang.muster(2_600_000);
        f.inhalt(11, film);
        long ton = f.fassung(1, "Hörfassung", "BLOB", null, null, null, "ton.wav", "audio/wav", D1Zugang.muster(300_000));
        long netz = f.fassung(1, "Film im Netz", "URL", null, null, "https://medien.example/e01.mp4", "e01.mp4",
                "video/mp4", null);
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));
        Medium zwei = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 2));

        BetrachterModul[] m = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        List<Probeabspieler> spieler = Collections.synchronizedList(new ArrayList<>());
        List<File> geoeffnet = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BetrachterModul();
            m[0].oeffnerSetzen(geoeffnet::add);
            m[0].stromzugangSetzen(zugang);
            probeEinsetzen(m[0], spieler);
            fenster[0] = D1Zugang.rahmen(m[0].ansicht(), 1500, 900);
            m[0].sitzungGeaendert(s);
        });

        // Film über BFILE
        f.vergessen();
        D1Zugang.oeffne(m[0], tab, eins, null);
        Reiter r = m[0].vorn();
        FilmAnsicht v = r.film();
        Probeabspieler a = spieler.isEmpty() ? null : spieler.get(0);
        p.pruefe("eine Folge geöffnet: die Hauptfassung ist ein Film – der Reiter zeigt die Wiedergabe, bereit und"
                + " noch nicht gestartet", v != null && !v.ton() && r.darstellung() == Darstellung.FILM && a != null
                && a.zustand() == Zustand.BEREIT && "Film · bereit · 0:00 / –:––".equals(v.infoText()), v == null
                ? String.valueOf(r.ansicht()) : v.infoText());
        if (v == null || a == null) {
            SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
            return;
        }
        p.pruefe("der Abspieler bekommt einen Strom, keine Datei: geöffnet mit einer Anweisung auf einem Faden des"
                + " Betrachters, über eine zweite Verbindung – über die Sitzung kommt nur das Plakat (seit D3)", a.quelle()
                instanceof Medienquelle.Strom q && q.strom() instanceof Datenbankstrom && q.strom().laenge()
                == film.length && nurStromUndPlakat(f, 11) && f.offeneProgramme().contains(PROGRAMM), f.anweisungen()
                + " · " + f.faeden() + " · " + f.offeneProgramme());
        p.pruefe("Meldezeile: woher gelesen wird, ohne Zwischendatei", r.meldung().equals("Wiedergabe über VLC –"
                + " gelesen wird stückweise über die Datenbank aus VIDEOS_CTX, ohne Zwischendatei."), r.meldung());
        Datenbankstrom strom = (Datenbankstrom) ((Medienquelle.Strom) a.quelle()).strom();
        p.gleich("vor dem Start ist nichts gelesen", "0 Holungen", strom.holungen() + " Holungen");
        SwingUtilities.invokeAndWait(v::umschalten);
        a.vor(12_000);
        D2Ansicht.warte(() -> "0:12".equals(v.leiste().zeit()), 2000);
        p.pruefe("Wiedergabe: Der Abspieler liest der Reihe nach – nach 12 von 72 Sekunden ein Stück aus der Datenbank,"
                + " kein Sprung", a.zustand() == Zustand.SPIELT && "Film · spielt · 0:12 / 1:12".equals(v.infoText())
                && strom.holungen() == 1 && strom.spruenge() == 0 && a.gelesen() > 400_000, v.infoText() + " · "
                + strom.holungen() + " Holung · " + a.gelesen() + " Byte gelesen");
        D2Ansicht.stelle(v, 0.75);
        a.vor(1_000);
        p.pruefe("Sprung auf drei Viertel: ein neues Stück von dort, ein Sprung", strom.holungen() == 2
                && strom.spruenge() == 1 && a.zeitMs() == 55_000, strom.holungen() + " Holungen · " + strom.spruenge()
                + " Sprung · " + a.zeitMs());
        Thread.sleep(150);
        D1Zugang.bild(fenster[0], "d2_film.png", p);

        // herausgeben geht weiter – über die Sitzung
        File aus = new File(ordner, "gespeichert_film.mp4");
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> List.of(aus));
        f.vergessen();
        D1Zugang.klick(m[0], r.speichern);
        p.pruefe("„Speichern unter …“ schreibt den Film wie in D1 – über die Sitzung, die Wiedergabe läuft weiter",
                aus.length() == film.length && Arrays.equals(Files.readAllBytes(aus.toPath()), film) && f.faeden()
                        .keySet().stream().allMatch(x -> x.startsWith("mediadbstudio-db-")) && a.zustand()
                        == Zustand.SPIELT && r.film() == v, r.meldung());
        Dateiwahl.waehlerSetzen(null);

        // Fassungswechsel: Bild, Ton, Adresse, zurück
        D1Zugang.waehle(m[0], r, eins.fassungen().get(2));
        p.pruefe("Fassung „Standbild“ gewählt: Die Wiedergabe schließt – Abspieler frei, Strom zu, zweite Verbindung"
                + " zu – und das Bild steht da", r.bild() != null && r.film() == null && a.geschlossen()
                && strom.geschlossen() && v.geschlossen() && !f.offeneProgramme().contains(PROGRAMM), r.ansicht()
                .getClass().getSimpleName() + " · " + f.offeneProgramme());
        f.vergessen();
        D1Zugang.waehle(m[0], r, D1Zugang.fassung(eins, ton));
        FilmAnsicht tv = r.film();
        Probeabspieler ta = spieler.get(spieler.size() - 1);
        p.pruefe("Fassung „Hörfassung“: Ton mit derselben Leiste, gelesen aus dem BLOB", tv != null && tv.ton()
                && r.darstellung() == Darstellung.TON && ta != a && f.anweisungen().equals(List.of("SELECT inhalt FROM"
                + " erklaervideo_fassung WHERE fassung_id = ? [" + ton + "]")) && r.meldung().contains("stückweise aus der"
                + " Datenbank"), (tv == null ? "keine Wiedergabe" : tv.infoText()) + " · " + r.meldung());
        f.vergessen();
        D1Zugang.waehle(m[0], r, D1Zugang.fassung(eins, netz));
        Probeabspieler na = spieler.get(spieler.size() - 1);
        p.pruefe("Fassung „Film im Netz“: Die Adresse bekommt der Abspieler, die Datenbank wird nicht gefragt; der Ton"
                + " davor ist freigegeben", r.film() != null && !r.film().ton() && na.quelle()
                instanceof Medienquelle.Adresse q && q.url().equals("https://medien.example/e01.mp4")
                && f.anweisungen().isEmpty() && ta.geschlossen() && !f.offeneProgramme().contains(PROGRAMM)
                && r.meldung().equals("Wiedergabe über VLC – die Adresse ruft VLC selbst ab."), na.quelle() + " · " + r.meldung());

        // was nicht geht
        D1Zugang.waehle(m[0], r, eins.fassungen().get(1));
        p.pruefe("Fassung „Ohne Stimme“, ihre Datei fehlt: eine Karte mit der Meldung der Datenbank, kein Abspieler"
                + " bleibt offen", r.karte() != null && r.karte().zustand() == Kennkarte.Zustand.FEHLER
                && r.karte().text().contains("ORA-22288") && r.karte().text().contains("Datenbankdienst")
                && spieler.stream().allMatch(Probeabspieler::geschlossen) && !f.offeneProgramme().contains(PROGRAMM),
                r.karte() == null ? "keine Karte" : r.karte().text());
        SwingUtilities.invokeAndWait(() -> m[0].abspielerSetzen(() -> null, "VLC nicht gefunden oder nicht zu laden:"
                + " Probe"));
        f.vergessen();
        D1Zugang.waehle(m[0], r, eins.fassungen().get(0));
        p.pruefe("ohne VLC: eine Karte mit dem Grund, „Extern öffnen“ und „Speichern unter …“ – und keine Verbindung",
                r.karte() != null && r.karte().zustand() == Kennkarte.Zustand.HINWEIS && r.karte().text().contains(
                        "über VLC ab – hier nicht: VLC nicht gefunden oder nicht zu laden: Probe.") && r.karte().schalter()
                        .equals(List.of("Extern öffnen", "Speichern unter …")) && f.anweisungen().isEmpty()
                        && !f.offeneProgramme().contains(PROGRAMM), r.karte() == null ? "keine Karte" : r.karte().text());
        Thread.sleep(150);
        D1Zugang.bild(fenster[0], "d2_ohne_vlc.png", p);
        SwingUtilities.invokeAndWait(() -> {
            probeEinsetzen(m[0], spieler);
            m[0].stromzugangSetzen(null);
        });
        D1Zugang.waehle(m[0], r, eins.fassungen().get(2));
        D1Zugang.waehle(m[0], r, eins.fassungen().get(0));
        p.pruefe("ohne Zugang zur Datenbank für die Wiedergabe: eine Karte sagt es, der Abspieler ist wieder frei",
                r.karte() != null && r.karte().zustand() == Kennkarte.Zustand.FEHLER && r.karte().text().contains(
                        "kein Zugang eingerichtet") && spieler.get(spieler.size() - 1).geschlossen(), r.karte() == null
                        ? "keine Karte" : r.karte().text());
        SwingUtilities.invokeAndWait(() -> m[0].stromzugangSetzen(zugang));

        // Reiter schließen, Sitzung endet, Studio endet
        D1Zugang.waehle(m[0], r, eins.fassungen().get(2));
        D1Zugang.waehle(m[0], r, eins.fassungen().get(0));
        Probeabspieler b = spieler.get(spieler.size() - 1);
        f.inhalt(21, film);
        D1Zugang.oeffne(m[0], tab, zwei, null);
        Probeabspieler c = spieler.get(spieler.size() - 1);
        long offen = f.offeneProgramme().stream().filter(PROGRAMM::equals).count();
        SwingUtilities.invokeAndWait(() -> {
            m[0].vorn().film().umschalten();
        });
        p.pruefe("zwei Filme in zwei Reitern: zwei Abspieler, zwei zweite Verbindungen; der vordere spielt", offen == 2
                && b != c && !b.geschlossen() && c.zustand() == Zustand.SPIELT && m[0].reiter().size() == 2, offen
                + " Verbindungen · " + m[0].reiter().size() + " Reiter");
        SwingUtilities.invokeAndWait(() -> m[0].oeffnen(tab, eins, null));
        p.pruefe("der andere Reiter kommt nach vorn: Der Film dahinter hält an", c.zustand() == Zustand.PAUSE
                && m[0].vorn() == r, c.zustand() + " · vorn " + m[0].vorn().medium().kennung());
        SwingUtilities.invokeAndWait(m[0]::schliessen);
        p.pruefe("Strg+W schließt den Reiter und gibt seine Wiedergabe frei", b.geschlossen() && !c.geschlossen()
                && f.offeneProgramme().stream().filter(PROGRAMM::equals).count() == 1 && m[0].reiter().size() == 1,
                f.offeneProgramme() + " · " + m[0].reiter().size() + " Reiter");
        SwingUtilities.invokeAndWait(() -> m[0].sitzungGeaendert(null));
        p.pruefe("die Sitzung endet: alle Reiter zu, alle Abspieler frei, keine zweite Verbindung mehr",
                m[0].reiter().isEmpty() && spieler.stream().allMatch(Probeabspieler::geschlossen)
                        && !f.offeneProgramme().contains(PROGRAMM), f.offeneProgramme() + " · " + spieler.size()
                        + " Abspieler");
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(s);
            m[0].oeffnen(tab, eins, null);
        });
        D2Ansicht.warte(() -> !m[0].laedt(), 8000);
        Probeabspieler e = spieler.get(spieler.size() - 1);
        SwingUtilities.invokeAndWait(() -> {
            m[0].beenden();
            fenster[0].dispose();
        });
        p.pruefe("das Studio endet: Das Modul gibt frei, was es hält", e.geschlossen() && m[0].reiter().isEmpty()
                && !f.offeneProgramme().contains(PROGRAMM), f.offeneProgramme() + " · " + e.befehle());
        f.inhalt(11, null);
        f.inhalt(21, null);
    }

    // ================================================================ 4 VLC

    private static void vlc(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang) throws Exception {
        p.abschnitt("4 VLC selbst – wenn es auf diesem Rechner da ist");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – nicht geprüft");
            return;
        }
        Vlc.Stand stand = Vlc.stand();
        if (!stand.bereit()) {
            p.info("VLC steht hier nicht bereit (" + stand.hinweis() + ") – Abschnitt übersprungen. Geprüft ist die"
                    + " Wiedergabe dann nur mit dem Stellvertreter; D2Check spielt an der Datenbank.");
            return;
        }
        p.info("VLC " + stand.version() + (stand.ort() == null ? "" : " aus " + stand.ort()) + "; Ton aus: "
                + "aus".equalsIgnoreCase(System.getProperty(Vlc.PROP_TON)));
        f.zuruecksetzen();
        byte[] film = D2Medien.avi(640, 360, 100, 25, "MediaDB_Studio · D2");
        byte[] ton = D2Medien.wav(3_000, 440);
        f.inhalt(11, film);
        long tonId = f.fassung(1, "Hörfassung", "BLOB", null, null, null, "ton.wav", "audio/wav", ton);
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));
        p.info("Probefilm: AVI mit 100 JPEG-Bildern, 640 × 360, 25 Bilder je Sekunde, " + film.length + " Byte –"
                + " als Verweis; Probeton: WAV, 3 Sekunden, " + ton.length + " Byte – eingelagert. Beides hier erzeugt.");
        f.vergessen();
        int zu = f.bfileGeschlossen();
        Lauf l = spielen(s, zugang, tab, eins, null, "d2_vlc_film.png", p, true);
        if (l == null) {
            return;
        }
        p.pruefe("VLC spielt den Film aus dem Strom: Dauer 4 Sekunden, Bild 640 × 360, Punkt für Punkt",
                "FILM".equals(l.ansicht()) && Math.abs(l.dauerMs() - 4_000) <= 80 && new Dimension(640, 360).equals(
                        l.bild()), l.ansicht() + " · " + l.dauerMs() + " ms · " + l.bild());
        p.pruefe("VLC liefert die Bilder, das Studio malt sie: in der Messzeit kamen Bilder an und wurden gemalt",
                l.bilder() >= 20 && l.gemalt() >= 10 && l.zeitNachSpielen() >= 800, l.bilder() + " Bilder, "
                        + String.format(Locale.GERMANY, "%.1f", l.bilderJeSekunde()) + " je Sekunde · " + l.gemalt()
                        + "-mal gemalt · Zeit " + l.zeitNachSpielen() + " ms");
        p.pruefe("was zu sehen ist, ist das Bild der Stelle: Das Feld im Probefilm zeigt dieselbe Stelle wie die Uhr",
                l.stelleImBild() >= 0 && Math.abs(l.stelleImBild() - l.zeitNachSpielen() / 4000.0) <= 0.2,
                String.format(Locale.GERMANY, "im Bild %.2f · nach der Uhr %.2f", l.stelleImBild(), l.zeitNachSpielen()
                        / 4000.0));
        p.pruefe("in der Pause steht die Zeit; ein Sprung in der Pause holt das Bild der neuen Stelle", l.pauseSteht()
                && Math.abs(l.zeitNachSprung() - 3_000) <= 150 && Math.abs(l.stelleNachSprung() - 0.75) <= 0.12,
                "Zeit " + l.zeitNachSprung() + " ms · " + String.format(Locale.GERMANY, "im Bild %.2f",
                        l.stelleNachSprung()));
        p.pruefe("und bis zum Ende gespielt", "ENDE".equals(l.amEnde()), l.amEnde());
        p.pruefe("gelesen wurde stückweise über die zweite Verbindung: eine Anweisung auf einem Faden des Betrachters,"
                + " Stücke aus dem BFILE; über die Sitzung kam nur das Plakat", nurStromUndPlakat(f, 11)
                && l.holungen() >= 2 && l.bytes() >= film.length && String.valueOf(l.faden()).startsWith(
                "mediadbstudio-betrachter-"), l.holungen() + " Stücke · " + l.bytes() + " Byte · " + l.spruenge()
                + " Sprünge · " + f.faeden());
        D2Ansicht.warte(() -> Vlc.offen() == 0 && !f.offeneProgramme().contains(PROGRAMM), 5000);
        p.pruefe("nach dem Schließen: kein Abspieler mehr offen, die Datei auf dem Server zu, die zweite Verbindung zu",
                Vlc.offen() == 0 && f.bfileGeschlossen() == zu + 1 && !f.offeneProgramme().contains(PROGRAMM), Vlc.offen()
                        + " Abspieler · " + f.offeneProgramme());

        f.vergessen();
        Lauf t = spielen(s, zugang, tab, eins, D1Zugang.fassung(eins, tonId), null, p, false);
        p.pruefe("VLC spielt den Ton aus dem BLOB: Dauer 3 Sekunden, die Zeit läuft, kein Bild", t != null
                && "TON".equals(t.ansicht()) && Math.abs(t.dauerMs() - 3_000) <= 80 && t.zeitNachSpielen() >= 800
                && t.bild() == null && t.pauseSteht(), t == null ? "kein Lauf" : t.ansicht() + " · " + t.dauerMs()
                + " ms · Zeit " + t.zeitNachSpielen() + " ms");
        p.pruefe("und bis zum Ende gespielt – eine Anweisung für den Strom, eingelagert (und eine für das Plakat)",
                t != null && "ENDE".equals(t.amEnde()) && new java.util.TreeSet<>(f.anweisungen()).equals(
                        new java.util.TreeSet<>(List.of("SELECT inhalt FROM erklaervideo_fassung WHERE fassung_id = ? ["
                                + tonId + "]", PLAKAT))), t == null ? "" : t.amEnde() + " · " + f.anweisungen());
        D2Ansicht.warte(() -> Vlc.offen() == 0, 5000);
        f.inhalt(11, null);
    }

    // ================================================================ D2Check: eine Wiedergabe mit VLC

    /**
     * Öffnet ein Medium im Modul Betrachter und spielt es mit VLC: starten, messen, anhalten, springen, zu Ende
     * spielen (bei langen Medien: kurz vor das Ende springen). Der Lauf dauert etwa zehn Sekunden.
     *
     * @param probefilm ist es der Probefilm aus {@link D2Medien}? Dann liest der Lauf die Stelle auch am Bild ab
     * @return {@code null}, wenn der Reiter keine Wiedergabe zeigt – der Grund steht dann als Prüfung im Protokoll
     */
    public static Lauf spielen(Sitzung s, Stromzugang zugang, Mediatabelle tab, Medium m, Fassung f, String bildDatei,
            Melder p, boolean probefilm) throws Exception {
        BetrachterModul[] b = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            b[0] = new BetrachterModul();
            b[0].oeffnerSetzen(x -> { });
            b[0].stromzugangSetzen(zugang);
            fenster[0] = D1Zugang.rahmen(b[0].ansicht(), 1500, 900);
            b[0].sitzungGeaendert(s);
            b[0].oeffnen(tab, m, f);
        });
        try {
            D2Ansicht.warte(() -> !b[0].laedt(), 30_000);
            Reiter r = b[0].vorn();
            FilmAnsicht v = r == null ? null : r.film();
            if (v == null) {
                p.pruefe("der Reiter zeigt die Wiedergabe von " + m.kennung(), false, r == null ? "kein Reiter"
                        : r.karte() != null ? r.karte().text() : String.valueOf(r.ansicht()));
                return null;
            }
            Abspieler a = v.abspieler();
            D2Ansicht.warte(() -> a.zustand() == Zustand.BEREIT || a.zustand() == Zustand.FEHLER, 10_000);
            String meldung = r.meldung();
            // gemessen wird ab dem Start
            SwingUtilities.invokeAndWait(v::umschalten);
            D2Ansicht.warte(() -> a.zustand() == Zustand.SPIELT || a.zustand() == Zustand.FEHLER, 15_000);
            if (a.zustand() != Zustand.SPIELT) {
                p.pruefe("die Wiedergabe von " + m.kennung() + " startet", false, a.zustand() + " · " + r.meldung());
                return null;
            }
            D2Ansicht.warte(() -> a.dauerMs() > 0 && (v.ton() || a.bilder() > 0), 10_000);
            long b0 = a.bilder();
            long g0 = v.flaeche().gemalt();
            long t0 = System.nanoTime();
            Thread.sleep(1_500);
            double sekunden = (System.nanoTime() - t0) / 1e9;
            long bilder = a.bilder() - b0;
            long gemalt = v.flaeche().gemalt() - g0;
            long zeit = a.zeitMs();
            double imBild = probefilm ? D2Ansicht.stelleImBild(v) : -1;
            Dimension bild = a.bildgroesse();
            if (bildDatei != null) {
                D1Zugang.bild(fenster[0], bildDatei, p);
            }
            long dauer = a.dauerMs();
            // Pause: die Zeit steht
            SwingUtilities.invokeAndWait(v::umschalten);
            D2Ansicht.warte(() -> a.zustand() == Zustand.PAUSE, 5_000);
            long z1 = a.zeitMs();
            Thread.sleep(400);
            boolean steht = a.zustand() == Zustand.PAUSE && a.zeitMs() == z1;
            // Sprung in der Pause auf drei Viertel
            long vorSprung = a.bilder();
            D2Ansicht.stelle(v, 0.75);
            if (!v.ton()) {
                D2Ansicht.warte(() -> a.bilder() > vorSprung, 5_000);
                Thread.sleep(300);
            }
            long nachSprung = a.zeitMs();
            double imBildNachSprung = probefilm ? D2Ansicht.stelleImBild(v) : -1;
            // zu Ende spielen: bei langen Medien kurz vor das Ende
            if (dauer > 6_000) {
                D2Ansicht.stelle(v, (dauer - 1_500.0) / dauer);
            }
            SwingUtilities.invokeAndWait(v::umschalten);
            D2Ansicht.warte(() -> a.zustand() == Zustand.ENDE || a.zustand() == Zustand.FEHLER, 12_000);
            String amEnde = a.zustand().name();
            long holungen = 0;
            long bytes = 0;
            long spruenge = 0;
            if (v.quelle() instanceof Medienquelle.Strom q && q.strom() instanceof Datenbankstrom d) {
                holungen = d.holungen();
                bytes = d.bytes();
                spruenge = d.spruenge();
            }
            return new Lauf(v.ton() ? "TON" : "FILM", meldung, dauer, bild, bilder, bilder / sekunden, gemalt, zeit,
                    nachSprung, imBild, imBildNachSprung, steht, amEnde, holungen, bytes, spruenge, b[0].rechenfaden());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                b[0].sitzungGeaendert(null);
                fenster[0].dispose();
            });
        }
    }

    /**
     * Öffnet ein Medium im Modul Betrachter – mit VLC, wenn es da ist – und sagt, was der Reiter zeigt: bei einer
     * Karte ihren Zustand und Text, sonst die Art der Ansicht.
     */
    public static String zeigt(Sitzung s, Stromzugang zugang, Mediatabelle tab, Medium m, Fassung f) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return "kein Bildschirm";
        }
        BetrachterModul[] b = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            b[0] = new BetrachterModul();
            b[0].oeffnerSetzen(x -> { });
            b[0].stromzugangSetzen(zugang);
            fenster[0] = D1Zugang.rahmen(b[0].ansicht(), 1500, 900);
            b[0].sitzungGeaendert(s);
            b[0].oeffnen(tab, m, f);
        });
        try {
            D2Ansicht.warte(() -> !b[0].laedt(), 30_000);
            Reiter r = b[0].vorn();
            return r == null ? "kein Reiter" : r.karte() != null ? "KARTE " + r.karte().zustand() + " · "
                    + r.karte().text() : r.film() != null ? "WIEDERGABE " + r.film().infoText() : String.valueOf(
                    r.ansicht());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                b[0].sitzungGeaendert(null);
                fenster[0].dispose();
            });
        }
    }

    /**
     * Genau zwei Anweisungen: der Zeiger für den Strom auf einem Faden des Betrachters, das Plakat auf dem Faden der
     * Sitzung.
     */
    static boolean nurStromUndPlakat(D1Zugang.Stellvertreter f, long fassung) {
        java.util.Map<String, Integer> faeden = f.faeden();
        return new java.util.TreeSet<>(f.anweisungen()).equals(new java.util.TreeSet<>(List.of("SELECT zeiger FROM"
                + " erklaervideo_fassung_v WHERE fassung_id = ? [" + fassung + "]", PLAKAT))) && faeden.size() == 2
                && faeden.entrySet().stream().allMatch(e -> e.getValue() == 1 && (e.getKey().startsWith(
                "mediadbstudio-betrachter-") || e.getKey().startsWith("mediadbstudio-db-")));
    }

    // ================================================================ Hilfen

    /** Lässt das Modul statt VLC den Stellvertreter nehmen; jeder neue Abspieler kommt in die Liste. */
    public static void probeEinsetzen(Modul m, List<Probeabspieler> liste) {
        ((BetrachterModul) m).abspielerSetzen(() -> {
            Probeabspieler a = new Probeabspieler(72_000, new Dimension(1920, 1080));
            liste.add(a);
            return a;
        }, null);
    }

    /** Die Wiedergabe im vorderen Reiter des Moduls, oder {@code null}. */
    public static FilmAnsicht film(Modul m) {
        Reiter r = ((BetrachterModul) m).vorn();
        return r == null ? null : r.film();
    }

    public static boolean laedt(Modul m) {
        return ((BetrachterModul) m).laedt();
    }

    private interface Wurf {
        Object tun() throws Exception;
    }

    private static String wirft(Wurf w) {
        try {
            Object o = w.tun();
            if (o instanceof Datenstrom d) {
                d.close();
            }
            return "kein Fehler";
        } catch (SQLException | RuntimeException x) {
            return String.valueOf(x.getMessage());
        } catch (Exception x) {
            return x.getClass().getSimpleName() + ": " + x.getMessage();
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) {
            s.append(String.format("%02x", x));
        }
        return s.toString();
    }
}
