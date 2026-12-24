package com.dan.mediadbstudio;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.bibliothek.C2Zugang;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * Stufe C2 – Medien und Fassungen anlegen, ändern, löschen, ohne Datenbank, gegen den Stellvertreter {@link FakeJdbc}.
 *
 * <p>Die Prüfungen stehen in {@link C2Zugang} im Paket des Moduls: die schreibende Datenschicht mit ihren Aufrufen
 * von {@code MDB_MEDIEN} samt COMMIT und ROLLBACK, das Einlagern mit Fortschritt und Abbruch, die Maske als „Neu“,
 * „Ändern“ und „Fassung hinzufügen“ und das Modul mit Löschen und den Fassungen. Bilder:
 * {@code docs/pruefung/c2_maske_neu.png} und {@code c2_bibliothek.png}.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6). Braucht keine Datenbank; die eigene Ablage in
 * {@code ~/.mediadbstudio} bleibt unberührt, die Probedateien liegen in einem Wegwerf-Ordner. Protokoll:
 * {@code docs/pruefung/c2_smoketest.txt}.</p>
 */
public final class C2SmokeTest {

    private C2SmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        File heim = Files.createTempDirectory("mediadbstudio-c2-").toFile();
        File ordner = new File(heim, "medien");
        Files.createDirectories(ordner.toPath());
        System.setProperty(Ablage.PROP_ORDNER, heim.getAbsolutePath());
        Pruefer p = new Pruefer("MediaDB_Studio · C2 SmokeTest – Medien anlegen, ändern, löschen, ohne Datenbank");
        p.info("Ablage und Probedateien für diesen Lauf: " + heim.getAbsolutePath());
        try {
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeAndWait(() -> Thema.NAUTIK.anwenden());
            }
            FakeJdbc fake = new FakeJdbc();
            Verbindungen v = new Verbindungen(fake.fabrik());
            Sitzung s = v.oeffnen(Profil.vorschlag(), "x".toCharArray());
            C2Zugang.pruefen(C1SmokeTest.melder(p), s, new C2Zugang.Stellvertreter() {
                @Override
                public void vergessen() {
                    fake.vergessen();
                }

                @Override
                public List<String> aufrufe() {
                    List<String> l = new ArrayList<>();
                    for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
                        if (a.sql().startsWith("BEGIN") || a.sql().equals("COMMIT") || a.sql().equals("ROLLBACK")
                                || a.sql().startsWith("SELECT mdb_laden")) {
                            l.add(a.sql() + " " + a.binde());
                        }
                    }
                    return l;
                }

                @Override
                public List<String> alle() {
                    List<String> l = new ArrayList<>();
                    for (FakeJdbc.Anweisung a : fake.ausgefuehrt()) {
                        l.add(a.sql() + " " + a.binde());
                    }
                    return l;
                }

                @Override
                public void medien(int anzahl) {
                    fake.medien(anzahl);
                }

                @Override
                public void scheitert(String teil, String meldung) {
                    fake.scheitert(teil, meldung);
                }

                @Override
                public void alteVersion() {
                    fake.antwort("mdb_info.version", (q, b) -> FakeJdbc.zeilen(new Object[] {"0.3.1", "A", "B2", "B2-1"}));
                }

                @Override
                public void zuruecksetzen() {
                    fake.mediadb();
                }

                @Override
                public long hochgeladen() {
                    return fake.hochgeladen.get();
                }

                @Override
                public int freigegeben() {
                    return fake.freigegeben.get();
                }

                @Override
                public void langsam(int ms) {
                    fake.langsam = ms;
                }

                @Override
                public void quellordner(String pfad) {
                    fake.quellordner = pfad;
                }
            }, ordner);
            v.schliessen();
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null
                    ? t.getCause() : t);
        }
        System.exit(p.ende("c2_smoketest.txt"));
    }
}
