package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.bibliothek.C1Zugang;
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
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Stufe C1 – die Bibliothek zum Lesen, ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <p>Die Prüfungen selbst stehen in {@link C1Zugang} im Paket des Moduls: Datenschicht mit Seiten, Suche und dem
 * Lesen eines Mediums, dann das Modul mit Wählen, Suchen, Blättern und den Störfällen. Dazu hier das Hauptfenster
 * mit dem neuen Modul. Bilder: {@code docs/pruefung/c1_bibliothek.png}, {@code c1_fassungen.png},
 * {@code c1_marken.png}, {@code c1_text.png} und {@code c1_hauptfenster.png}.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/c1_smoketest.txt}.</p>
 */
public final class C1SmokeTest {

    private C1SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-c1-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · C1 SmokeTest – Bibliothek zum Lesen, ohne Datenbank");
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            FakeJdbc fake = new FakeJdbc();
            Verbindungen v = new Verbindungen(fake.fabrik());
            Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            C1Zugang.pruefen(melder(p), s, new C1Zugang.Stellvertreter() {
                @Override
                public void vergessen() {
                    fake.vergessen();
                }

                @Override
                public List<String> anweisungen() {
                    return C1SmokeTest.anweisungen(fake);
                }

                @Override
                public void medien(int anzahl) {
                    fake.medien(anzahl);
                }

                @Override
                public void antwort(String teil, List<Object[]> zeilen) {
                    fake.antwort(teil, (q, b) -> new ArrayList<>(zeilen));
                }

                @Override
                public void scheitert(String teil, String meldung) {
                    fake.scheitert(teil, meldung);
                }

                @Override
                public void alteVersion() {
                    fake.antwort("mdb_info.version", (q, b) -> FakeJdbc.zeilen(new Object[] {"0.2.0", "A", "A2", "A2-2"}));
                }

                @Override
                public void zuruecksetzen() {
                    fake.mediadb();
                }
            });
            v.schliessen();
            hauptfenster(p, heim);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        System.exit(p.ende("c1_smoketest.txt"));
    }

    static C1Zugang.Melder melder(Pruefer p) {
        return new C1Zugang.Melder() {
            @Override
            public void abschnitt(String titel) {
                p.abschnitt(titel);
            }

            @Override
            public void pruefe(String name, boolean ok, String detail) {
                p.pruefe(name, ok, detail);
            }

            @Override
            public void gleich(String name, Object soll, Object ist) {
                p.gleich(name, soll, ist);
            }

            @Override
            public void info(String text) {
                p.info(text);
            }
        };
    }

    private static List<String> anweisungen(FakeJdbc fake) {
        List<String> l = new ArrayList<>();
        for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
            l.add(a.sql() + " " + a.binde());
        }
        return l;
    }

    // ================================================================ 3 Hauptfenster

    private static void hauptfenster(Pruefer p, File heim) throws Exception {
        p.abschnitt("3 Hauptfenster");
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
        p.pruefe("Modul Bibliothek ist gebaut, nicht mehr geplant", !h.modul("bibliothek").geplant(),
                h.modul("bibliothek").getClass().getSimpleName());
        p.gleich("geplant ist nur noch " + Pruefstand.GEPLANT, (long) Pruefstand.GEPLANT.size(), h.module().stream().filter(
                Modul::geplant).count());
        p.pruefe("Version des Studios: mindestens 0.3.0", Version.mindestens("0.3.0"), Version.STUDIO + " · "
                + Version.STUFE);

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
        Thread.sleep(300);
        p.pruefe("verbunden", h.sitzung() != null && fehler[0] == null, String.valueOf(fehler[0]));
        p.gleich("verbunden, Bibliothek nicht offen: sie hat noch nichts gelesen", 0L, gelesen(fake));

        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.bibliothek").ausfuehren());
        warte(() -> gelesen(fake) >= 4, 5000);
        Thread.sleep(300);
        p.pruefe("Befehl „Bibliothek“ öffnet das Modul, Statuszeile ohne „geplant“",
                "bibliothek".equals(h.modulleiste().gewaehlt()) && !h.statuszeile().meldung().contains("geplant"),
                h.statuszeile().meldung());
        p.gleich("geöffnet liest sie einmal: Zahl der Treffer, Seite und das erste Medium mit vier Anweisungen",
                "1 · 1 · 4", zahl(fake, "SELECT COUNT(*) FROM erklaervideo m") + " · " + zahl(fake, "FROM (SELECT m.medium_id")
                        + " · " + gelesen(fake));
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
            ImageIO.write(bild, "png", new File(docs, "c1_hauptfenster.png"));
            p.info("Bild: docs/pruefung/c1_hauptfenster.png");
        }

        long vorher = zahl(fake, "FROM (SELECT m.medium_id");
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.tabellen").ausfuehren());
        SwingUtilities.invokeAndWait(() -> h.befehle().finde("modul.bibliothek").ausfuehren());
        warte(() -> zahl(fake, "FROM (SELECT m.medium_id") > vorher, 5000);
        p.pruefe("zurück aus dem Modul Mediatabellen: die Bibliothek liest neu", zahl(fake, "FROM (SELECT m.medium_id")
                == vorher + 1, zahl(fake, "FROM (SELECT m.medium_id") + " Seiten gelesen");
        p.pruefe("alle Anweisungen auf dem Faden der Sitzung", fake.faeden().keySet().stream()
                .allMatch(f -> f.startsWith("mediadbstudio-db-")), String.valueOf(fake.faeden()));
        Thread.sleep(300);
        SwingUtilities.invokeAndWait(() -> {
            h.beenden();
            h.frame().dispose();
        });
    }

    /** Wie viele Anweisungen der Bibliothek zu einem Medium liefen. */
    private static long gelesen(FakeJdbc fake) {
        return zahl(fake, "FROM erklaervideo_v WHERE medium_id") + zahl(fake, "FROM erklaervideo_fassung_v WHERE medium_id")
                + zahl(fake, "FROM erklaervideo_marke WHERE medium_id") + zahl(fake, "SELECT text FROM erklaervideo WHERE");
    }

    private static long zahl(FakeJdbc fake, String teil) {
        return fake.ausgefuehrt().stream().filter(a -> a.sql().contains(teil)).count();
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
