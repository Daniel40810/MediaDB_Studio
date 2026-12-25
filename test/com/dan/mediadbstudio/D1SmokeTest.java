package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.betrachter.BetrachterModul;
import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.bibliothek.D1Bibliothek;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Stufe D1 – Betrachter für Bild und Dokument, ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <ol>
 *   <li>Inhalt holen: eingelagert (BLOB), verwiesen (BFILE), Adresse – in den Speicher und in eine Datei, mit
 *       Prüfsumme, Obergrenze, Abbruch.</li>
 *   <li>Bild und Dokument lesen: die Leser aus ORD_Studio mit der ORDX-Engine aus {@code ORDX_Engine.jar}.</li>
 *   <li>Modul Betrachter: Reiter, Bild, Text, CSV, XML, HTML, PDF, die Karten für alles andere, „Speichern
 *       unter …“ und „Extern öffnen“.</li>
 *   <li>Bibliothek: „Ansehen“ und das Vorschaubild.</li>
 *   <li>Hauptfenster: „Ansehen“ holt den Betrachter nach vorn.</li>
 * </ol>
 *
 * <p>Die Adressen der Prüfung liegen auf einem kleinen Server, den der Lauf auf diesem Rechner startet
 * ({@code 127.0.0.1}); ins Netz geht nichts. Bilder: {@code docs/pruefung/d1_*.png}.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/d1_smoketest.txt}.</p>
 */
public final class D1SmokeTest {

    private D1SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-d1-").toFile();
        File ordner = new File(heim, "ausgabe");
        Files.createDirectories(ordner.toPath());
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        // Film und Ton prüft D2SmokeTest; hier bleibt die Wiedergabe aus, ob VLC da ist oder nicht
        System.setProperty("mediadbstudio.wiedergabe", "aus");
        Pruefer p = new Pruefer("MediaDB_Studio · D1 SmokeTest – Betrachter für Bild und Dokument, ohne Datenbank");
        p.info("Ablage und Ausgaben dieses Laufs: " + heim.getAbsolutePath());
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            FakeJdbc fake = new FakeJdbc();
            Verbindungen v = new Verbindungen(fake.fabrik());
            Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            D1Zugang.Stellvertreter st = stellvertreter(fake);
            D1Zugang.pruefen(C1SmokeTest.melder(p), s, st, ordner);
            D1Bibliothek.pruefen(C1SmokeTest.melder(p), s, st);
            v.schliessen();
            hauptfenster(p, heim);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        }
        System.exit(p.ende("d1_smoketest.txt"));
    }

    static D1Zugang.Stellvertreter stellvertreter(FakeJdbc fake) {
        return new D1Zugang.Stellvertreter() {
            @Override
            public void vergessen() {
                fake.vergessen();
            }

            @Override
            public List<String> anweisungen() {
                List<String> l = new ArrayList<>();
                for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
                    l.add(a.sql() + " " + a.binde());
                }
                return l;
            }

            @Override
            public Map<String, Integer> faeden() {
                return fake.faeden();
            }

            @Override
            public long fassung(long medium, String bezeichnung, String art, String quelle, String datei, String url,
                    String dateiname, String mime, byte[] daten) {
                return fake.fassungMitInhalt(medium, bezeichnung, art, quelle, datei, url, dateiname, mime, daten);
            }

            @Override
            public long fassungOhneInhalt(long medium, String bezeichnung, String art, String quelle, String datei,
                    String dateiname, String mime, long bytes) {
                return fake.fassungOhneInhalt(medium, bezeichnung, art, quelle, datei, dateiname, mime, bytes);
            }

            @Override
            public void inhalt(long fassungId, byte[] daten) {
                fake.inhalt(fassungId, daten);
            }

            @Override
            public byte[] standbild(long medium) {
                return FakeJdbc.standbild(medium);
            }

            @Override
            public void lesenLangsam(int ms) {
                fake.lesenLangsam = ms;
            }

            @Override
            public int bfileGeschlossen() {
                return fake.bfileGeschlossen.get();
            }

            @Override
            public void zuruecksetzen() {
                fake.medien(40);
                fake.mediadb();
            }
        };
    }

    // ================================================================ 5 Hauptfenster

    private static void hauptfenster(Pruefer p, File heim) throws Exception {
        p.abschnitt("5 Hauptfenster");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Hauptfenster nicht geprüft");
            return;
        }
        FakeJdbc fake = new FakeJdbc();
        Verbindungen v = new Verbindungen(fake.fabrik());
        Hauptfenster[] hf = new Hauptfenster[1];
        SwingUtilities.invokeAndWait(() -> {
            hf[0] = new Hauptfenster(new Einstellungen(new File(heim, "fenster.properties")), new ProfilAblage(),
                    new SpeicherTresor(), v);
            hf[0].zeigen();
        });
        Hauptfenster h = hf[0];
        p.pruefe("Modul Betrachter ist gebaut, nicht mehr geplant", !h.modul("betrachter").geplant()
                && h.modul("betrachter") instanceof BetrachterModul, h.modul("betrachter").getClass().getSimpleName());
        p.gleich("noch zwei Module geplant: Abgleich, Dashboard (seit E2 ist die Suche gebaut)", "[abgleich, dashboard]", h.module().stream()
                .filter(Modul::geplant).map(Modul::kennung).toList().toString());
        p.pruefe("Version des Studios: mindestens 0.6.0, Stufe D1 oder später", Version.mindestens("0.6.0"),
                Version.STUDIO + " · " + Version.STUFE);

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
        warte(() -> h.sitzung() != null && h.start().ladungen() > 0 && !h.start().laedt(), 5000);
        p.pruefe("verbunden", h.sitzung() != null && fehler[0] == null, String.valueOf(fehler[0]));

        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.betrachter").ausfuehren());
        BetrachterModul b = (BetrachterModul) h.modul("betrachter");
        p.pruefe("Alt+4 öffnet den Betrachter: noch leer, mit dem Hinweis auf die Bibliothek", "betrachter".equals(
                h.modulleiste().gewaehlt()) && b.reiter().isEmpty() && !h.statuszeile().meldung().contains("geplant"),
                h.statuszeile().meldung());
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.bibliothek").ausfuehren());
        warte(() -> D1Bibliothek.fertig(h.modul("bibliothek")), 8000);
        SwingUtilities.invokeAndWait(() -> D1Bibliothek.ansehen(h.modul("bibliothek")));
        warte(() -> b.reiter().size() == 1 && b.vorn() != null && b.vorn().karte() != null, 8000);
        p.pruefe("„Ansehen“ in der Bibliothek holt den Betrachter nach vorn und öffnet dort das Medium",
                "betrachter".equals(h.modulleiste().gewaehlt()) && b.reiter().size() == 1
                        && "VIDEOS_CTX/E01".equals(b.vorn().medium().kennung()), h.modulleiste().gewaehlt() + " · "
                        + b.reiter().size() + " Reiter");
        Thread.sleep(400);
        BufferedImage bild = new BufferedImage(Math.max(1, h.frame().getWidth()), Math.max(1, h.frame().getHeight()),
                BufferedImage.TYPE_INT_ARGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = bild.createGraphics();
            h.frame().getRootPane().paint(g);
            g.dispose();
        });
        File docs = new File("docs/pruefung");
        if (docs.isDirectory()) {
            ImageIO.write(bild, "png", new File(docs, "d1_hauptfenster.png"));
            p.info("Bild: docs/pruefung/d1_hauptfenster.png");
        }
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("verbindung.trennen").ausfuehren());
        warte(() -> h.sitzung() == null, 5000);
        p.pruefe("getrennt: der Betrachter schließt seine Reiter", b.reiter().isEmpty(), b.reiter().size() + " Reiter");
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", fake.faeden().keySet().stream()
                .allMatch(f -> f.startsWith("mediadbstudio-db-")), String.valueOf(fake.faeden()));
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
    }

    private static void warte(java.util.function.BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
