package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.abgleich.F2Zugang;
import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.app.Hauptfenster;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.dashboard.DashboardDienst;
import com.dan.mediadbstudio.dashboard.F3Zugang;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.start.Umgebungscheck;
import com.dan.mediadbstudio.suche.E2Zugang;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.DpapiTresor;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Tresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicProgressBarUI;

/**
 * Startet MediaDB_Studio unverändert, verbindet sich als MEDIADB und geht von selbst durch alle Module; dabei zeichnet er
 * auf, was die Datenbank antwortet. Daraus entstehen die Erklärvideos. Er liest nur ({@link Aufnahme} weist alles
 * andere ab), zeichnet kein Passwort auf und lässt die Einstellungen des Studios in Ruhe: Es läuft mit einem eigenen,
 * leeren Datenordner, der am Ende verschwindet. Der Windows-Benutzer und der Rechnername stehen nicht in der Datei.
 * Aufruf: tools\erklaervideos\mitschnitt.cmd
 */
public final class Mitschnitt {

    static final String TABELLE = "ERKLAERVIDEO";
    /** Der Bereich „Alles“ im Modul Suche. */
    private static final String UEBERALL = "*";
    /** So stehen der Windows-Benutzer und der Rechner in der Datei. */
    static final String NUTZER = "Daniel";
    static final String RECHNER = "RECHNER";
    /** Suchworte für die Folge „Suchen“ und den Rundgang. */
    static final String[] WORTE = {"Hafen", "Leuchtturm", "Leuchtturm Insel", "\"Oracle Text\"", "Thesaurus", "Gelände", "Karte", "Karte -Oracle", "Farben",
        "Satellitenbild", "Protokoll", "Diagramm", "ähnliche Bilder", "Index", "Sturmflut", "Überhöhung", "Verbinden", "Dashboard", "messen", "Palette",
        "PowerShell", "Everest"};
    /** Worte, die in den Folgen in einem Bereich oder mit einem Filter gesucht werden. */
    private static final String[] GEFILTERT = {"Hafen", "Karte", "Leuchtturm", "Index"};
    /** So sucht die Bibliothek in ihrer Liste. */
    private static final String[] LISTE = {"Rundgang", "Karte", "Suchen", "Leuchtturm", "Index", "Thesaurus", "GEOTIFF", "ORADEV"};

    /** Öffnet die Verbindung; im Probelauf ein Stellvertreter. */
    static Verbindungen.Fabrik treiber = Verbindungen.TREIBER;
    /** Im Probelauf: ohne Tresor, und am Ende von selbst schließen. */
    static Tresor probe;

    private final Aufnahme aufnahme;
    private final Hauptfenster studio;
    private final JLabel zeile = new JLabel(" ");
    private final JLabel zaehler = new JLabel(" ");
    private final JProgressBar balken = new JProgressBar();
    private final JFrame anzeige = new JFrame("Mitschnitt für die Erklärvideos");
    private boolean gelaufen;
    private Sitzung sitzung;

    private Mitschnitt(Aufnahme aufnahme, Hauptfenster studio, Verbindungen verbindungen) {
        this.aufnahme = aufnahme;
        this.studio = studio;
        anzeigen();
        verbindungen.beobachten(new Verbindungen.Beobachter() {
            @Override
            public void geoeffnet(Sitzung s) {
                verbunden(s);
            }
        });
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        File ziel = new File(args.length > 0 ? args[0] : "tools/erklaervideos/daten/mitschnitt.jsonl").getAbsoluteFile();
        File echt = Ablage.ordner(); // hier liegen Verbindungen und Tresor; ab jetzt schreibt das Studio in einen eigenen, leeren Ordner
        Path eigen = Files.createTempDirectory("mediadb-mitschnitt");
        System.setProperty(Ablage.PROP_ORDNER, eigen.toString());
        for (String n : new String[] {"verbindungen.properties", "pruefung.properties"}) {
            if (new File(echt, n).isFile()) {
                Files.copy(new File(echt, n).toPath(), eigen.resolve(n));
            }
        }
        Tresor tresor = probe != null ? probe : nurLesend(DpapiTresor.moeglich() ? new DpapiTresor(new File(echt, "tresor.properties")) : null);
        Aufnahme a = schonend(new Aufnahme(ziel));
        Verbindungen v = new Verbindungen((url, p) -> {
            Connection c = treiber.oeffnen(url, p);
            return c == null || !Umgebungscheck.BENUTZER.equalsIgnoreCase(p.getProperty("user", "").trim()) ? c : a.verbindung(c);
        });
        SwingUtilities.invokeLater(() -> {
            ProfilAblage ablage = new ProfilAblage();
            try {
                ablage.ersterStart();
            } catch (IOException x) {
                System.err.println("Profil nicht angelegt: " + x.getMessage());
            }
            Hauptfenster h = new Hauptfenster(new Einstellungen(), ablage, tresor, v);
            aufraeumen(eigen);
            h.zeigen();
            new Mitschnitt(a, h, v).los(ablage);
        });
    }

    /** Mit dem Studio verschwindet auch sein eigener Datenordner. */
    private static void aufraeumen(Path eigen) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try (Stream<Path> alles = Files.walk(eigen)) {
                alles.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (IOException | UncheckedIOException x) {
                System.err.println("Der Ordner " + eigen + " blieb stehen: " + x.getMessage());
            }
        }, "mitschnitt-aufraeumen"));
    }

    private static Aufnahme schonend(Aufnahme a) {
        // erst der Benutzer: Heißt der Rechner ebenso, soll in den Pfaden trotzdem der Benutzer stehen
        a.schone(System.getProperty("user.name"), NUTZER).schone(new File(System.getProperty("user.home", "")).getName(), NUTZER);
        a.schone(System.getenv("COMPUTERNAME"), RECHNER).schone(System.getenv("USERDOMAIN"), RECHNER);
        try {
            String name = InetAddress.getLocalHost().getHostName();
            a.schone(name, RECHNER).schone(name.replaceFirst("\\..*", ""), RECHNER);
        } catch (UnknownHostException e) {
            System.err.println("Rechnername nicht zu ermitteln: " + e.getMessage());
        }
        return a;
    }

    /** Gemerkte Passwörter darf das Studio lesen wie sonst auch, aber der Mitschnitt speichert und löscht keine. */
    private static Tresor nurLesend(Tresor echt) {
        return new Tresor() {
            @Override
            public boolean dauerhaft() {
                return false;
            }

            @Override
            public void ablegen(String profil, char[] passwort) {
            }

            @Override
            public char[] holen(String profil) throws Exception {
                return echt == null ? null : echt.holen(profil);
            }

            @Override
            public void entfernen(String profil) {
            }
        };
    }

    private void anzeigen() {
        zeile.setFont(zeile.getFont().deriveFont(Font.BOLD, 15f));
        zeile.setForeground(new Color(0xF4EBD6));
        zaehler.setForeground(new Color(0xB7C4CE));
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(new Color(0x0B1A28));
        p.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        balken.setUI(new BasicProgressBarUI());
        balken.setBorderPainted(false);
        balken.setBackground(new Color(0x1D3346));
        balken.setForeground(new Color(0xE3B34C));
        balken.setPreferredSize(new Dimension(100, 10));
        JPanel mitte = new JPanel(new BorderLayout());
        mitte.setOpaque(false);
        mitte.add(balken, BorderLayout.NORTH);
        p.add(zeile, BorderLayout.NORTH);
        p.add(mitte, BorderLayout.CENTER);
        p.add(zaehler, BorderLayout.SOUTH);
        anzeige.setContentPane(p);
        anzeige.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        anzeige.setAlwaysOnTop(true);
        anzeige.setFocusableWindowState(false);
        anzeige.setSize(new Dimension(600, 140));
        Rectangle r = studio.frame().getGraphicsConfiguration().getBounds();
        anzeige.setLocation(r.x + r.width - 640, r.y + r.height - 240);
        anzeige.setVisible(true);
    }

    // ------------------------------------------------------------------ Ablauf

    /** Verbindet von selbst, wenn es ein Profil für MEDIADB gibt; sonst sagt die Anzeige, was fehlt. */
    private void los(ProfilAblage ablage) {
        for (Profil p : ablage.liste()) {
            if (Umgebungscheck.BENUTZER.equalsIgnoreCase(p.benutzer().trim())) {
                sage("Verbinde mit „" + p.name() + "“ …", "Ist kein Passwort gemerkt, fragt das Studio danach.");
                SwingUtilities.invokeLater(() -> studio.verbindenMit(p));
                return;
            }
        }
        sage("Bitte im Studio als " + Umgebungscheck.BENUTZER + " verbinden.", "Der Mitschnitt beginnt, sobald die Verbindung steht.");
    }

    private void sage(String oben, String unten) {
        SwingUtilities.invokeLater(() -> {
            zeile.setText(oben);
            if (unten != null) {
                zaehler.setText(unten);
            }
        });
    }

    private void verbunden(Sitzung s) {
        if (gelaufen) {
            return;
        }
        if (!Umgebungscheck.BENUTZER.equalsIgnoreCase(s.benutzer())) {
            sage("Das ist " + s.benutzer() + ". Bitte als " + Umgebungscheck.BENUTZER + " verbinden.", null);
            return;
        }
        gelaufen = true;
        sitzung = s;
        Thread t = new Thread(this::aufnehmen, "mitschnitt");
        t.setDaemon(true);
        t.start();
    }

    private interface Teil {
        void los() throws Exception;
    }

    private record Abschnitt(String name, Teil teil) {
    }

    private void aufnehmen() {
        long t0 = System.currentTimeMillis();
        Umgebungscheck.Lokal l = Umgebungscheck.lokal();
        aufnahme.notiz("studio", Version.STUDIO + " · Schema " + Version.SCHEMA_ERWARTET);
        aufnahme.notiz("java", l.javaText());
        aufnahme.notiz("vlc", l.vlc() == null ? "" : l.vlc().getAbsolutePath());
        List<Abschnitt> abschnitte = List.of(
                new Abschnitt("Module öffnen", () -> module("tabellen", "bibliothek", "betrachter", "suche", "abgleich", "dashboard", "start")),
                new Abschnitt("Bibliothek", this::bibliothek),
                new Abschnitt("Suche", this::suche),
                new Abschnitt("Umlagern", this::umlagern),
                new Abschnitt("Dashboard", this::dashboard));
        SwingUtilities.invokeLater(() -> balken.setMaximum(abschnitte.size()));
        for (int i = 0; i < abschnitte.size(); i++) {
            Abschnitt a = abschnitte.get(i);
            int fertig = i;
            aufnahme.notiz("abschnitt", a.name());
            SwingUtilities.invokeLater(() -> {
                zeile.setText("Mitschnitt läuft: " + a.name());
                balken.setValue(fertig);
            });
            versuch(a.name(), a.teil());
        }
        long sekunden = (System.currentTimeMillis() - t0) / 1000;
        aufnahme.notiz("ende", aufnahme.anzahl() + " Antworten in " + sekunden + " s");
        aufnahme.schluss();
        System.out.println("Fertig: " + aufnahme.anzahl() + " Antworten, " + aufnahme.fehler() + " davon Fehlermeldungen, " + aufnahme.abgewiesen()
                + " Anweisungen abgewiesen, " + sekunden + " s");
        SwingUtilities.invokeLater(() -> {
            balken.setValue(balken.getMaximum());
            zeile.setText("Fertig. Du kannst das Studio jetzt schließen.");
            zaehler.setText(String.format(Locale.GERMANY, "%,d Antworten, %d Fehlermeldungen, %d abgewiesen, %.1f MB in %s", aufnahme.anzahl(), aufnahme.fehler(), aufnahme.abgewiesen(),
                    aufnahme.datei().length() / 1048576.0, aufnahme.datei().getName()));
        });
        if (probe != null) {
            System.exit(0);
        }
    }

    /** Ein Fehler in einem Teil hält die übrigen nicht auf; eine Meldung der Datenbank steht ohnehin im Mitschnitt. */
    private void versuch(String was, Teil teil) {
        try {
            teil.los();
        } catch (Throwable t) {
            Throwable u = t instanceof java.util.concurrent.ExecutionException && t.getCause() != null ? t.getCause() : t;
            System.err.println(was + ": " + String.valueOf(u.getMessage()).lines().findFirst().orElse(u.toString()));
        }
        SwingUtilities.invokeLater(() -> zaehler.setText(String.format(Locale.GERMANY, "%,d Antworten, zuletzt: %s", aufnahme.anzahl(), was)));
    }

    /** Alle Fragen laufen auf dem Faden der Sitzung, wie sonst auch. */
    private <T> T db(String was, Sitzung.Arbeit<T> arbeit) throws Exception {
        return sitzung.auftrag("Mitschnitt: " + was, arbeit).get();
    }

    /** Wartet, bis das Studio nichts mehr nachlädt. */
    private void ruhe() throws Exception {
        for (int ruhig = 0, vorher = -1; ruhig < 4;) {
            Thread.sleep(120);
            db("warten", a -> null);
            SwingUtilities.invokeAndWait(() -> { });
            int jetzt = aufnahme.anzahl();
            ruhig = jetzt == vorher ? ruhig + 1 : 0;
            vorher = jetzt;
        }
    }

    // ------------------------------------------------------------------ Teile

    private void module(String... kennungen) throws Exception {
        ruhe();
        for (String k : kennungen) {
            versuch("Modul " + k, () -> {
                SwingUtilities.invokeAndWait(() -> studio.modulOeffnen(k));
                ruhe();
            });
        }
    }

    private void bibliothek() throws Exception {
        List<Mediatabelle> tabellen = db("Katalog", BibliothekDienst::katalog).tabellen();
        db("Quellen", MedienDienst::quellen);
        for (Mediatabelle t : tabellen) {
            if (!t.name().equals(TABELLE)) {
                continue;
            }
            List<Long> ids = new ArrayList<>();
            db("Liste", a -> BibliothekDienst.liste(a, TABELLE, "", 0)).eintraege().forEach(e -> ids.add(e.id()));
            for (String w : LISTE) {
                versuch("Liste: " + w, () -> db("Liste", a -> BibliothekDienst.liste(a, TABELLE, w, 0)));
            }
            for (long id : ids) {
                versuch("Medium " + id, () -> db("Medium", a -> BibliothekDienst.medium(a, t, id)));
            }
            versuch("Textvorschlag", () -> db("Textvorschlag", a -> MedienDienst.textVorschlag(a, TABELLE, ids.get(0))));
        }
    }

    private void suche() throws Exception {
        SwingUtilities.invokeAndWait(() -> studio.modulOeffnen("suche"));
        ruhe();
        Modul m = studio.modul("suche");
        for (String w : WORTE) {
            suche(m, w);
        }
        for (String w : GEFILTERT) {
            suche(m, w);
            for (String b : new String[] {"TITEL", "KURZBESCHREIBUNG", "GESPROCHENER_TEXT", "SCHLAGWORTE"}) {
                versuch(w + " in " + b, () -> {
                    E2Zugang.bereich(m, b);
                    ruhe();
                });
            }
            versuch(w + " überall", () -> {
                E2Zugang.bereich(m, UEBERALL);
                ruhe();
            });
            for (String[] f : new String[][] {{"DAUER", "KURZ"}, {"DAUER", "MITTEL"}, {"FORMAT", "MP4"}, {"ART", "FILM"}}) {
                versuch(w + " mit " + f[1], () -> {
                    E2Zugang.filtere(m, f[0], f[1]);
                    ruhe();
                });
                versuch(w + " ohne Filter", () -> {
                    E2Zugang.filterAufheben(m);
                    ruhe();
                });
            }
        }
    }

    private void suche(Modul m, String wort) {
        versuch("Suche: " + wort, () -> {
            E2Zugang.suche(m, wort, false);
            ruhe();
        });
    }

    private void umlagern() throws Exception {
        SwingUtilities.invokeAndWait(() -> studio.modulOeffnen("abgleich"));
        ruhe();
        Modul m = studio.modul("abgleich");
        F2Zugang.blatt(m, "UMLAGERN");
        ruhe();
        F2Zugang.protokoll(m);
        ruhe();
    }

    private void dashboard() throws Exception {
        DashboardDienst.Stand s = db("Dashboard", DashboardDienst::lesen);
        List<DashboardDienst.Lauf> laeufe = s.laeufe();
        for (DashboardDienst.Lauf l : laeufe.subList(0, Math.min(60, laeufe.size()))) {
            versuch("Lauf " + l.id(), () -> F3Zugang.laufzeilen(sitzung, l.was(), l.id()));
        }
    }
}
