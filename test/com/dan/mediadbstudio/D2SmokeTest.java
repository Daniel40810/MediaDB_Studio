package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.D2Zugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Probeabspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.D1Bibliothek;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Ampelliste;
import com.dan.mediadbstudio.start.Umgebungscheck;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * Stufe D2 – Wiedergabe von Film und Ton, ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <ol>
 *   <li>Lesen aus der Datenbank in Stücken: der Strom, aus dem der Abspieler liest – BLOB und BFILE, zweite
 *       Verbindung, Fenster von 1 MB, Sprünge.</li>
 *   <li>Bedienleiste und Ansicht, mit einem Abspieler, der nur so tut: Zustände, Tasten, Maus, Vollbild.</li>
 *   <li>Modul Betrachter: Film und Ton im Reiter, Fassungswechsel, ohne VLC, Freigeben.</li>
 *   <li>VLC selbst, wenn es auf diesem Rechner da ist: Ein Film und ein Ton, hier erzeugt, werden wirklich
 *       abgespielt – stumm, aus dem Stellvertreter der Datenbank. Fehlt VLC, steht das als Hinweis da.</li>
 *   <li>Hauptfenster: „Ansehen“ öffnet die Wiedergabe; Trennen und Beenden geben sie frei.</li>
 * </ol>
 *
 * <p>Während des Laufs gehen Fenster auf, eines davon kurz über den ganzen Bildschirm (das Vollbild). Bilder:
 * {@code docs/pruefung/d2_*.png}.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/d2_smoketest.txt}.</p>
 */
public final class D2SmokeTest {

    private D2SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-d2-").toFile();
        File ordner = new File(heim, "ausgabe");
        Files.createDirectories(ordner.toPath());
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        // gespielt wird ohne Tonausgabe
        System.setProperty(Vlc.PROP_TON, "aus");
        Pruefer p = new Pruefer("MediaDB_Studio · D2 SmokeTest – Wiedergabe von Film und Ton, ohne Datenbank");
        p.info("Ablage und Ausgaben dieses Laufs: " + heim.getAbsolutePath());
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            FakeJdbc fake = new FakeJdbc();
            Verbindungen v = new Verbindungen(fake.fabrik());
            Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            // derselbe Zugang, den das Hauptfenster an das Modul hängt
            Stromzugang zugang = (tabelle, fassung) -> Datenbankstrom.oeffnen(v.nebenverbindung(
                    Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung);
            D2Zugang.pruefen(C1SmokeTest.melder(p), s, stellvertreter(fake), zugang, ordner);
            v.schliessen();
            hauptfenster(p, heim);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        }
        Vlc.beenden();
        System.exit(p.ende("d2_smoketest.txt"));
    }

    /** Der Stellvertreter von D1, erweitert um das, was D2 wissen will. */
    private static D2Zugang.Stellvertreter stellvertreter(FakeJdbc fake) {
        D1Zugang.Stellvertreter d1 = D1SmokeTest.stellvertreter(fake);
        return (D2Zugang.Stellvertreter) Proxy.newProxyInstance(D2SmokeTest.class.getClassLoader(), new Class<?>[] {
            D2Zugang.Stellvertreter.class}, (q, m, a) -> {
                switch (m.getName()) {
                    case "lobStuecke":
                        return fake.lobStuecke.get();
                    case "offeneProgramme":
                        return fake.offeneProgramme();
                    default:
                        try {
                            return m.invoke(d1, a);
                        } catch (java.lang.reflect.InvocationTargetException x) {
                            throw x.getCause();
                        }
                }
            });
    }

    // ================================================================ 5 Hauptfenster

    private static void hauptfenster(Pruefer p, File heim) throws Exception {
        p.abschnitt("5 Hauptfenster");
        p.pruefe("Version des Studios: mindestens 0.7.0, Stufe D2 oder später", Version.mindestens("0.7.0"),
                Version.STUDIO + " · " + Version.STUFE);
        Ampelliste.Punkt vlc = Umgebungscheck.pruefen(new Umgebungscheck.Lokal(21, "21", null), null).stream()
                .filter(x -> x.name().equals("VLC")).findFirst().orElse(null);
        p.pruefe("Umgebungscheck ohne VLC: Warnung, die sagt, wofür es fehlt", vlc != null && vlc.hinweis().contains(
                "Film und Ton spielt der Betrachter über VLC"), vlc == null ? "kein Punkt" : vlc.ampel() + " · "
                + vlc.hinweis());
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Hauptfenster nicht geprüft");
            return;
        }
        FakeJdbc fake = new FakeJdbc();
        fake.inhalt(11, D1Zugang.muster(2_600_000));
        Verbindungen v = new Verbindungen(fake.fabrik());
        Hauptfenster[] hf = new Hauptfenster[1];
        List<Probeabspieler> spieler = Collections.synchronizedList(new ArrayList<>());
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(new Einstellungen(new File(heim, "fenster.properties")), new ProfilAblage(),
                    new SpeicherTresor(), v);
            // statt VLC der Stellvertreter; das Lesen aus der Datenbank hängt das Hauptfenster selbst an
            D2Zugang.probeEinsetzen(hf[0].modul("betrachter"), spieler);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        Modul b = h.modul("betrachter");
        p.gleich("weiter zwei Module geplant: Abgleich, Dashboard (seit E2 ist die Suche gebaut)", "[abgleich, dashboard]",
                h.module().stream().filter(Modul::geplant).map(Modul::kennung).toList().toString());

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
        p.pruefe("verbunden", h.sitzung() != null && fehler[0] == null, String.valueOf(fehler[0]));
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.bibliothek").ausfuehren());
        D2Ansicht.warte(() -> D1Bibliothek.fertig(h.modul("bibliothek")), 8000);
        SwingUtilities.invokeAndWait(() -> D1Bibliothek.ansehen(h.modul("bibliothek")));
        D2Ansicht.warte(() -> D2Zugang.film(b) != null && !D2Zugang.laedt(b), 8000);
        FilmAnsicht film = D2Zugang.film(b);
        p.pruefe("„Ansehen“ in der Bibliothek öffnet den Film im Betrachter: bereit zur Wiedergabe – gelesen wird über"
                + " eine zweite Verbindung mit dem Programmnamen MediaDB_Studio-Wiedergabe", film != null
                && "betrachter".equals(h.modulleiste().gewaehlt()) && spieler.size() == 1 && spieler.get(0).zustand()
                == Zustand.BEREIT && fake.offeneProgramme().contains("MediaDB_Studio-Wiedergabe"),
                h.modulleiste().gewaehlt() + " · " + fake.offeneProgramme());
        if (film != null) {
            SwingUtilities.invokeAndWait(film::umschalten);
            spieler.get(0).vor(20_000);
            Thread.sleep(400);
            D2Ansicht.bild(h.frame().getRootPane(), "d2_hauptfenster.png", C1SmokeTest.melder(p));
            SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.bibliothek").ausfuehren());
            p.pruefe("ein anderes Modul kommt nach vorn: Der Film hält an", spieler.get(0).zustand() == Zustand.PAUSE,
                    String.valueOf(spieler.get(0).zustand()));
        }
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        D2Ansicht.warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: Der Betrachter schließt seine Reiter, der Abspieler ist frei, keine Verbindung bleibt offen",
                D2Zugang.film(b) == null && spieler.stream().allMatch(Probeabspieler::geschlossen)
                        && fake.offeneProgramme().isEmpty(), String.valueOf(fake.offeneProgramme()));

        // noch einmal verbinden und mit offenem Film beenden
        Thread wieder = new Thread(() -> {
            try {
                v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            } catch (SQLException x) {
                fehler[0] = x;
            }
        }, "probe-verbinden");
        wieder.start();
        wieder.join(5000);
        D2Ansicht.warte(() -> h.sitzung() != null, 5000);
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.bibliothek").ausfuehren());
        D2Ansicht.warte(() -> D1Bibliothek.fertig(h.modul("bibliothek")), 8000);
        SwingUtilities.invokeAndWait(() -> D1Bibliothek.ansehen(h.modul("bibliothek")));
        D2Ansicht.warte(() -> D2Zugang.film(b) != null && !D2Zugang.laedt(b), 8000);
        boolean offen = D2Zugang.film(b) != null && fake.offeneProgramme().contains("MediaDB_Studio-Wiedergabe");
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        p.pruefe("mit offenem Film beendet: Das Studio gibt Abspieler und Verbindungen frei", offen
                && spieler.stream().allMatch(Probeabspieler::geschlossen) && fake.offeneProgramme().isEmpty(), "vorher"
                + " offen: " + offen + " · danach: " + fake.offeneProgramme());
    }
}
