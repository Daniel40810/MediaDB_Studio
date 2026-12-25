package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.D2Zugang;
import com.dan.mediadbstudio.betrachter.D3Zugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenbankstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.Probeabspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.D1Bibliothek;
import com.dan.mediadbstudio.modul.Modul;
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
 * Stufe D3 – Sprungmarken, Fassungswechsel, Plakat und Standbild, ohne Datenbank, gegen den Stellvertreter
 * {@link FakeJdbc}.
 *
 * <ol>
 *   <li>Die Ansicht, mit einem Abspieler, der nur so tut: Listen „Kapitel“ und „Gesprochener Text“, Striche auf der
 *       Leiste, Untertitelzeile, Plakat, Standbild, Übernahme von Stelle, Zustand und Tempo.</li>
 *   <li>Modul Betrachter: Marken und Plakat aus dem Medium, Wechsel der Fassung beim Spielen und in der Pause,
 *       Standbild als PNG und als neue Fassung.</li>
 *   <li>VLC selbst, wenn es auf diesem Rechner da ist: Wechsel der Fassung und Standbild am Probefilm – stumm.</li>
 *   <li>Hauptfenster: „Ansehen“ öffnet den Film mit Marken und Plakat.</li>
 * </ol>
 *
 * <p>Bilder: {@code docs/pruefung/d3_*.png}.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/d3_smoketest.txt}.</p>
 */
public final class D3SmokeTest {

    private D3SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-d3-").toFile();
        File ordner = new File(heim, "ausgabe");
        Files.createDirectories(ordner.toPath());
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        // gespielt wird ohne Tonausgabe
        System.setProperty(Vlc.PROP_TON, "aus");
        Pruefer p = new Pruefer("MediaDB_Studio · D3 SmokeTest – Sprungmarken, Fassungswechsel, Plakat, Standbild");
        p.info("Ablage und Ausgaben dieses Laufs: " + heim.getAbsolutePath());
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            FakeJdbc fake = new FakeJdbc();
            Verbindungen v = new Verbindungen(fake.fabrik());
            Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            Stromzugang zugang = (tabelle, fassung) -> Datenbankstrom.oeffnen(v.nebenverbindung(
                    Verbindungen.PROGRAMM_WIEDERGABE, "die Wiedergabe"), tabelle, fassung);
            D3Zugang.pruefen(C1SmokeTest.melder(p), s, stellvertreter(fake), zugang, ordner);
            v.schliessen();
            hauptfenster(p, heim);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        }
        Vlc.beenden();
        System.exit(p.ende("d3_smoketest.txt"));
    }

    /** Der Stellvertreter von D1, erweitert um das, was D2 und D3 wissen wollen. */
    private static D3Zugang.Stellvertreter stellvertreter(FakeJdbc fake) {
        D1Zugang.Stellvertreter d1 = D1SmokeTest.stellvertreter(fake);
        return (D3Zugang.Stellvertreter) Proxy.newProxyInstance(D3SmokeTest.class.getClassLoader(), new Class<?>[] {
            D3Zugang.Stellvertreter.class}, (q, m, a) -> {
                switch (m.getName()) {
                    case "lobStuecke":
                        return fake.lobStuecke.get();
                    case "offeneProgramme":
                        return fake.offeneProgramme();
                    case "antwort": {
                        @SuppressWarnings("unchecked")
                        List<Object[]> zeilen = (List<Object[]>) a[1];
                        fake.antwort((String) a[0], (sql, b) -> new ArrayList<>(zeilen));
                        return null;
                    }
                    default:
                        try {
                            return m.invoke(d1, a);
                        } catch (java.lang.reflect.InvocationTargetException x) {
                            throw x.getCause();
                        }
                }
            });
    }

    // ================================================================ 4 Hauptfenster

    private static void hauptfenster(Pruefer p, File heim) throws Exception {
        p.abschnitt("4 Hauptfenster");
        p.pruefe("Version des Studios: mindestens 0.8.0, Stufe D3 oder später", Version.mindestens("0.8.0"),
                Version.STUDIO + " · " + Version.STUFE);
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
        p.gleich("„Ansehen“ in der Bibliothek öffnet den Film mit seinen Sprungmarken und dem Standbild als Plakat",
                "[Kapitel 7, Gesprochener Text 2] · Plakat 640 × 360", D3Zugang.markenUndPlakat(b));
        if (D2Zugang.film(b) != null) {
            SwingUtilities.invokeAndWait(() -> D2Zugang.film(b).umschalten());
            spieler.get(0).vor(33_000);
            Thread.sleep(400);
            D2Ansicht.bild(h.frame().getRootPane(), "d3_hauptfenster.png", C1SmokeTest.melder(p));
        }
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
        p.pruefe("beendet: Abspieler frei, keine Verbindung offen", spieler.stream().allMatch(Probeabspieler::geschlossen)
                && fake.offeneProgramme().isEmpty(), String.valueOf(fake.offeneProgramme()));
    }
}
