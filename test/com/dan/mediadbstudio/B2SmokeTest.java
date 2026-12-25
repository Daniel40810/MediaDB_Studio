package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.tabellen.B2Zugang;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.file.Files;
import javax.swing.SwingUtilities;

/**
 * Stufe B2 – Mediatabellen und Assistent ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <p>Die Prüfungen selbst stehen in {@link B2Zugang} im Paket des Moduls: Datenschicht mit den Aufrufen von
 * {@code MDB_TABELLEN}, Spaltenmaske, Modul mit Sperre bei falscher Schema-Version, Assistent durch alle vier
 * Schritte mit Fehlerfällen. Dazu hier das Hauptfenster mit dem neuen Modul. Bilder:
 * {@code docs/pruefung/b2_mediatabellen.png} und {@code b2_assistent.png}.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt. Protokoll: {@code docs/pruefung/b2_smoketest.txt}.</p>
 */
public final class B2SmokeTest {

    private B2SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-b2-").toFile();
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · B2 SmokeTest – Mediatabellen und Assistent ohne Datenbank");
        p.info("Ablage für diesen Lauf: " + heim.getAbsolutePath());
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            FakeJdbc fake = new FakeJdbc();
            Verbindungen v = new Verbindungen(fake.fabrik());
            Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            B2Zugang.Melder m = new B2Zugang.Melder() {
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
            B2Zugang.pruefen(m, s, new B2Zugang.Stellvertreter() {
                @Override
                public void vergessen() {
                    fake.vergessen();
                }

                @Override
                public java.util.List<String> aufrufe() {
                    java.util.List<String> l = new java.util.ArrayList<>();
                    for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
                        if (a.sql().startsWith("BEGIN")) {
                            l.add(a.sql() + " " + a.binde());
                        }
                    }
                    return l;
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

            p.abschnitt("5 Hauptfenster");
            if (GraphicsEnvironment.isHeadless()) {
                p.info("kein Bildschirm – Hauptfenster nicht geprüft");
            } else {
                Hauptfenster[] h = new Hauptfenster[1];
                SwingUtilities.invokeAndWait(() -> h[0] = new Hauptfenster(new Einstellungen(new File(heim,
                        "fenster.properties")), new ProfilAblage(), new SpeicherTresor(), new Verbindungen(
                                new FakeJdbc().fabrik())));
                p.pruefe("Modul Mediatabellen ist gebaut, nicht mehr geplant", !h[0].modul("tabellen").geplant(),
                        h[0].modul("tabellen").getClass().getSimpleName());
                SwingUtilities.invokeAndWait(() -> h[0].befehle().finde("modul.tabellen").ausfuehren());
                p.pruefe("Befehl „Mediatabellen“ öffnet das Modul, Statuszeile ohne „geplant“",
                        "tabellen".equals(h[0].modulleiste().gewaehlt())
                                && !h[0].statuszeile().meldung().contains("geplant"), h[0].statuszeile().meldung());
                long geplant = h[0].module().stream().filter(com.dan.mediadbstudio.modul.Modul::geplant).count();
                p.gleich("geplant ist nur noch " + Pruefstand.GEPLANT, (long) Pruefstand.GEPLANT.size(), geplant);
                SwingUtilities.invokeAndWait(() -> h[0].frame().dispose());
            }
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        }
        System.exit(p.ende("b2_smoketest.txt"));
    }
}
