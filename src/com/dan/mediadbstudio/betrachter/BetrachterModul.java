package com.dan.mediadbstudio.betrachter;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftabpane.FTabPane;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Darstellung;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Fortschritt;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Inhalt;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Pruefung;
import com.dan.mediadbstudio.betrachter.bild.BildAnsicht;
import com.dan.mediadbstudio.betrachter.bild.Bildleser;
import com.dan.mediadbstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.mediadbstudio.betrachter.dokument.Dokumentdaten;
import com.dan.mediadbstudio.betrachter.dokument.Dokumentleser;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Datenstrom;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Medienquelle;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.dock.ReiterUI;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.CardLayout;
import java.awt.Desktop;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Das Modul Betrachter, Teilstufen D1 und D2 (Entscheidungen 1, 2, 4 bis 9 zu Stufe D): je geöffnetem Medium ein
 * Reiter, der eine seiner Fassungen zeigt – aus allen drei Speicherarten. Bilder und Dokumente stellt der Betrachter
 * selbst dar; Film und Ton spielt er über VLC ab (seit D2); für alles andere zeigt er eine Karte mit „Extern öffnen“
 * und „Speichern unter …“ – ebenso für Film und Ton, wenn VLC fehlt.
 *
 * <p>Der Betrachter liest nur. Eingelagerte und verwiesene Bilder und Dokumente kommen über die Sitzung (auf ihrem
 * Faden), Adressen ruft das Studio selbst ab; gelesen und dekodiert wird auf eigenen Fäden, gezeigt auf dem EDT. Film
 * und Ton liest der Abspieler stückweise über eine zweite Verbindung je Reiter (den {@link Stromzugang} hängt das
 * Hauptfenster an); eine Adresse ruft VLC selbst ab. Trennt die Sitzung, schließen alle Reiter.</p>
 */
public final class BetrachterModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("betrachter");
    /** Höchstens so viele Reiter; der älteste schließt. */
    public static final int REITER = 12;
    private static final String LEER = "leer";
    private static final String REITERKARTE = "reiter";
    private static final AtomicInteger FADEN = new AtomicInteger();

    private final CardLayout karten = new CardLayout();
    private final JPanel mitte = new JPanel(karten);
    private final Leer leer = new Leer();
    private final Leiste leiste = new Leiste();
    private final List<Reiter> offen = new ArrayList<>();
    private final transient ExecutorService rechner = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "mediadbstudio-betrachter-" + FADEN.incrementAndGet());
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });
    private transient Sitzung sitzung;
    private transient Consumer<File> oeffner = BetrachterModul::mitDesktop;
    /** Woher die Abspieler kommen; {@code null} als Ergebnis heißt: keine Wiedergabe im Studio. */
    private transient Supplier<Abspieler> abspielerquelle = Vlc::neu;
    private transient Supplier<String> ohneAbspieler = () -> Vlc.stand().hinweis();
    private transient Stromzugang stromzugang;
    /** Was gerade geholt, gelesen oder geschrieben wird; geändert auf dem EDT, lesbar von jedem Faden. */
    private final AtomicInteger unterwegs = new AtomicInteger();
    private volatile String rechenfaden;

    public BetrachterModul() {
        leiste.setCloseable(true);
        leiste.setScrollableTabs(true);
        mitte.setOpaque(true);
        mitte.add(leer, LEER);
        mitte.add(leiste, REITERKARTE);
        karten.show(mitte, LEER);
        FTheme.getInstance().addThemeListener(t -> mitte.setBackground(Look.grund()));
        mitte.setBackground(Look.grund());
        tasten();
        try {
            Zwischenablage.leeren();
        } catch (RuntimeException x) {
            Protokoll.warnung("Zwischenablage des Betrachters nicht geleert: " + Protokoll.kurz(x));
        }
    }

    // ------------------------------------------------------------------ Modul

    @Override
    public String kennung() {
        return EINTRAG.kennung();
    }

    @Override
    public String titel() {
        return EINTRAG.titel();
    }

    @Override
    public FIcon glyphe() {
        return EINTRAG.glyphe();
    }

    @Override
    public String stufe() {
        return EINTRAG.stufe();
    }

    @Override
    public boolean geplant() {
        return false;
    }

    @Override
    public JComponent ansicht() {
        return mitte;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        if (s != sitzung) {
            // was offen ist, gehört zur alten Sitzung
            schliessenAlle();
            sitzung = s;
        }
        leer.repaint();
    }

    /** Beim Beenden des Studios: Reiter schließen, Abspieler und VLC freigeben. */
    @Override
    public void beenden() {
        schliessenAlle();
        rechner.shutdown();
        Vlc.beenden();
    }

    /** Hängt an, womit Film und Ton aus der Datenbank gelesen werden; ohne geht nur die Wiedergabe von Adressen. */
    public void stromzugangSetzen(Stromzugang z) {
        stromzugang = z;
    }

    /**
     * Setzt, woher die Abspieler kommen – Prüfklassen setzen einen Stellvertreter oder {@code () -> null} für
     * „ohne VLC“.
     *
     * @param hinweisOhne was auf der Karte steht, wenn die Quelle keinen Abspieler liefert
     */
    void abspielerSetzen(Supplier<Abspieler> quelle, String hinweisOhne) {
        abspielerquelle = quelle == null ? Vlc::neu : quelle;
        ohneAbspieler = quelle == null ? () -> Vlc.stand().hinweis() : () -> hinweisOhne;
    }

    // ------------------------------------------------------------------ Reiter

    /**
     * Öffnet ein Medium oder holt seinen Reiter nach vorn.
     *
     * @param fassung die Fassung, die zu sehen sein soll; {@code null}: die Hauptfassung, bei einem offenen Reiter
     *                die, die er gerade zeigt
     */
    public void oeffnen(Mediatabelle tabelle, Medium m, Fassung fassung) {
        if (tabelle == null || m == null) {
            return;
        }
        for (Reiter r : offen) {
            if (r.zeigt(tabelle.name(), m.id())) {
                leiste.setSelectedComponent(r);
                boolean anders = r.setzeMedium(m);
                if (fassung != null && (r.fassung() == null || r.fassung().id() != fassung.id())) {
                    r.waehle(fassung);
                    anders = true;
                }
                if (anders) {
                    laden(r);
                }
                return;
            }
        }
        if (offen.size() >= REITER) {
            schliessen(offen.get(0));
        }
        Fassung f = null;
        if (fassung != null) {
            for (Fassung x : m.fassungen()) {
                if (x.id() == fassung.id()) {
                    f = x;
                }
            }
        }
        Reiter r = new Reiter(tabelle, m, f != null ? f : Reiter.haupt(m));
        r.beiFassung(() -> laden(r));
        r.neu.addActionListener(e -> neuLesen(r));
        r.extern.addActionListener(e -> extern(r));
        r.speichern.addActionListener(e -> speichernFragen(r));
        offen.add(r);
        leiste.addTab(r.reitertitel(), null, r);
        int i = leiste.indexOfComponent(r);
        leiste.setToolTipTextAt(i, tabelle.name() + " · " + m.kennung() + " · " + (m.titel() == null ? "" : m.titel()));
        leiste.setSelectedIndex(i);
        karten.show(mitte, REITERKARTE);
        laden(r);
    }

    /** Schließt den vorderen Reiter (Strg+W). */
    public void schliessen() {
        Reiter r = vorn();
        if (r != null) {
            schliessen(r);
        }
    }

    private void schliessen(Reiter r) {
        int i = leiste.indexOfComponent(r);
        if (i >= 0) {
            leiste.removeTabAt(i);
        } else {
            entfernt(r);
        }
    }

    public void schliessenAlle() {
        while (!offen.isEmpty()) {
            schliessen(offen.get(offen.size() - 1));
        }
    }

    private void entfernt(Reiter r) {
        r.zu();
        offen.remove(r);
        if (offen.isEmpty()) {
            karten.show(mitte, LEER);
        }
    }

    /** Der vordere Reiter oder {@code null}. */
    public Reiter vorn() {
        java.awt.Component c = leiste.getTabCount() == 0 ? null : leiste.getSelectedComponent();
        return c instanceof Reiter r ? r : null;
    }

    public List<Reiter> reiter() {
        return Collections.unmodifiableList(offen);
    }

    /** Ist noch etwas unterwegs (holen, lesen, schreiben)? */
    boolean laedt() {
        return unterwegs.get() > 0;
    }

    /** Der Faden, auf dem zuletzt gelesen oder dekodiert wurde (für die Prüfung). */
    String rechenfaden() {
        return rechenfaden;
    }

    /** Wer „Extern öffnen“ ausführt – Prüfklassen setzen einen Stellvertreter. */
    void oeffnerSetzen(Consumer<File> o) {
        oeffner = o == null ? BetrachterModul::mitDesktop : o;
    }

    String leertext() {
        return sitzung == null ? "Nicht verbunden – Verbinden … (Strg+Umschalt+C)"
                : "Noch nichts geöffnet – in der Bibliothek (Alt+3) ein Medium wählen und „Ansehen“ drücken";
    }

    // ------------------------------------------------------------------ holen und zeigen

    /** Liest das Medium neu aus der Datenbank und holt die Fassung neu. */
    private void neuLesen(Reiter r) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen() || r.beschaeftigt()) {
            return;
        }
        long id = r.medium().id();
        r.setzeBeschaeftigt(true);
        unterwegs.incrementAndGet();
        s.auftrag("Betrachter: Medium " + r.medium().kennung() + " neu lesen",
                a -> BibliothekDienst.medium(a, r.tabelle(), id), m -> {
                    r.setzeBeschaeftigt(false);
                    if (offen.contains(r) && m == null) {
                        r.neuerLauf();
                        r.zeige(new Kennkarte(Kennkarte.Zustand.FEHLER, "Medium", "Das Medium gibt es nicht mehr",
                                List.of(r.medium().kennung() + " steht nicht mehr in " + r.tabelle().name() + "."),
                                List.of()));
                        r.melde("Das Medium gibt es nicht mehr.", true);
                    } else if (offen.contains(r)) {
                        r.setzeMedium(m);
                        laden(r);
                    }
                    // erst jetzt: Das Holen der Fassung ist schon unterwegs
                    unterwegs.decrementAndGet();
                }, x -> {
                    unterwegs.decrementAndGet();
                    r.setzeBeschaeftigt(false);
                    Protokoll.fehler("Betrachter: Medium " + id + " nicht gelesen", x);
                    r.melde(Protokoll.kurz(x), true);
                });
    }

    /** Holt die Fassung des Reiters und zeigt sie – oder die Karte, die sagt, warum nicht. */
    private void laden(Reiter r) {
        int lauf = r.neuerLauf();
        Fassung f = r.fassung();
        r.melde(null);
        if (f == null) {
            r.setzeDarstellung(Darstellung.SONSTIGES);
            r.zeige(new Kennkarte(Kennkarte.Zustand.HINWEIS, "Medium", "Dieses Medium hat keine Fassung", List.of(
                    "Eine Fassung bekommt es in der Bibliothek: Blatt „Fassungen“, „Fassung hinzufügen …“."),
                    List.of()));
            return;
        }
        Darstellung d = Inhaltsdienst.darstellung(f);
        r.setzeDarstellung(d);
        if (d == Darstellung.FILM || d == Darstellung.TON) {
            spielen(r, lauf, f, d);
            return;
        }
        if (d == Darstellung.SONSTIGES) {
            r.zeige(new Kennkarte(Kennkarte.Zustand.HINWEIS, d.text(), Inhaltsdienst.name(f), List.of(
                    "Für diesen Typ" + (f.mime() == null ? "" : " (" + f.mime() + ")") + " hat das Studio keine Ansicht.",
                    groesseText(f)), aktionen(r)));
            return;
        }
        if (f.bytes() != null && f.bytes() > Inhaltsdienst.ANSEHEN_BIS) {
            r.zeige(zuGross(r, d, f, f.bytes()));
            return;
        }
        Kennkarte k = new Kennkarte(Kennkarte.Zustand.HOLT, d.text(), "Wird geholt …", List.of(
                BibliothekDienst.speicherText(f.speicherart()) + ": " + f.ort()), List.of());
        r.zeige(k);
        Fortschritt melder = (geholt, gesamt) -> SwingUtilities.invokeLater(() -> {
            if (r.lauf() == lauf) {
                k.fortschritt(gesamt > 0 ? geholt / (double) gesamt : -1, gesamt > 0 ? MedienDienst.groesse(geholt)
                        + " von " + MedienDienst.groesse(gesamt) : MedienDienst.groesse(geholt));
            }
        });
        unterwegs.incrementAndGet();
        if ("URL".equals(f.speicherart())) {
            rechner.submit(() -> {
                rechenfaden = Thread.currentThread().getName();
                try {
                    Inhalt i = Inhaltsdienst.vonAdresse(f, Inhaltsdienst.ANSEHEN_BIS, melder, () -> r.lauf() != lauf);
                    SwingUtilities.invokeLater(() -> nachHolen(r, lauf, f, d, i));
                } catch (CancellationException x) {
                    SwingUtilities.invokeLater(unterwegs::decrementAndGet);
                } catch (IOException | RuntimeException x) {
                    SwingUtilities.invokeLater(() -> holenGescheitert(r, lauf, f, d, x));
                }
            });
            return;
        }
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            unterwegs.decrementAndGet();
            r.zeige(new Kennkarte(Kennkarte.Zustand.FEHLER, d.text(), "Nicht verbunden", List.of(
                    "Ohne Sitzung lässt sich der Inhalt nicht aus der Datenbank holen."), List.of()));
            return;
        }
        s.auftrag("Betrachter: " + r.medium().kennung() + " · „" + f.bezeichnung() + "“ holen",
                a -> Inhaltsdienst.lesen(a, r.tabelle().name(), f, Inhaltsdienst.ANSEHEN_BIS, melder),
                i -> nachHolen(r, lauf, f, d, i), x -> holenGescheitert(r, lauf, f, d, x));
    }

    // ------------------------------------------------------------------ Film und Ton (D2)

    /**
     * Bereitet die Wiedergabe vor: einen Abspieler holen und, für eingelagert und verwiesen, den Strom aus der
     * Datenbank öffnen – auf einem Rechenfaden, denn beides kann dauern. Gespielt wird erst auf Wunsch.
     */
    private void spielen(Reiter r, int lauf, Fassung f, Darstellung d) {
        boolean adresse = "URL".equals(f.speicherart());
        Sitzung s = sitzung;
        Stromzugang zugang = stromzugang;
        Supplier<Abspieler> quelle = abspielerquelle;
        Supplier<String> ohne = ohneAbspieler;
        String tabelle = r.tabelle().name();
        r.zeige(new Kennkarte(Kennkarte.Zustand.HOLT, d.text(), "Die Wiedergabe wird vorbereitet …", List.of(
                BibliothekDienst.speicherText(f.speicherart()) + ": " + f.ort()), List.of()));
        unterwegs.incrementAndGet();
        rechner.submit(() -> {
            rechenfaden = Thread.currentThread().getName();
            Abspieler a = null;
            Datenstrom strom = null;
            try {
                a = quelle.get();
                if (a == null) {
                    String warum = ohne.get();
                    SwingUtilities.invokeLater(() -> ohneWiedergabe(r, lauf, f, d, warum));
                    return;
                }
                Medienquelle q;
                if (adresse) {
                    q = new Medienquelle.Adresse(Inhaltsdienst.adresse(f.url()).toString());
                } else if (s == null || s.geschlossen() || zugang == null) {
                    throw new IllegalStateException(zugang == null ? "Für die Wiedergabe aus der Datenbank ist kein"
                            + " Zugang eingerichtet." : "Nicht verbunden.");
                } else {
                    strom = zugang.oeffnen(tabelle, f);
                    q = new Medienquelle.Strom(strom, Inhaltsdienst.name(f));
                }
                Abspieler fertig = a;
                SwingUtilities.invokeLater(() -> zeigeFilm(r, lauf, f, d, fertig, q));
            } catch (Exception | LinkageError x) {
                if (a != null) {
                    a.schliessen();
                }
                if (strom != null) {
                    strom.close();
                }
                SwingUtilities.invokeLater(() -> holenGescheitert(r, lauf, f, d, x));
            }
        });
    }

    /** Abspieler und Quelle stehen (auf dem EDT): die Ansicht zeigen und laden – noch ohne zu spielen. */
    private void zeigeFilm(Reiter r, int lauf, Fassung f, Darstellung d, Abspieler a, Medienquelle q) {
        unterwegs.decrementAndGet();
        if (r.lauf() != lauf || !offen.contains(r)) {
            // inzwischen überholt: freigeben, nicht auf dem EDT
            rechner.submit(() -> {
                a.schliessen();
                if (q instanceof Medienquelle.Strom s) {
                    s.strom().close();
                }
            });
            return;
        }
        FilmAnsicht v = new FilmAnsicht(a, d == Darstellung.TON, r.titel(), Inhaltsdienst.name(f)
                + (f.bytes() == null ? "" : " · " + MedienDienst.groesse(f.bytes())));
        v.beiMeldung(r::melde);
        r.zeige(v);
        v.lade(q);
        r.melde(q instanceof Medienquelle.Adresse ? "Wiedergabe über VLC – die Adresse ruft VLC selbst ab."
                : "Wiedergabe über VLC – gelesen wird stückweise " + herkunft(f) + ", ohne Zwischendatei.");
        SwingUtilities.invokeLater(() -> v.flaeche().requestFocusInWindow());
    }

    /** Kein Abspieler: die Karte mit dem Grund – „Extern öffnen“ und „Speichern unter …“ gehen trotzdem. */
    private void ohneWiedergabe(Reiter r, int lauf, Fassung f, Darstellung d, String warum) {
        unterwegs.decrementAndGet();
        if (r.lauf() != lauf || !offen.contains(r)) {
            return;
        }
        r.zeige(new Kennkarte(Kennkarte.Zustand.HINWEIS, d.text(), Inhaltsdienst.name(f), List.of(
                "Das Studio spielt " + d.text() + " über VLC ab – hier nicht: " + (warum == null || warum.isBlank()
                        ? "VLC steht nicht bereit" : warum) + ".",
                "„Extern öffnen“ spielt die Fassung mit dem Programm ab, das Windows dafür vorsieht.",
                groesseText(f)), aktionen(r)));
    }

    private void holenGescheitert(Reiter r, int lauf, Fassung f, Darstellung d, Throwable x) {
        unterwegs.decrementAndGet();
        if (r.lauf() != lauf || !offen.contains(r)) {
            return;
        }
        if (x instanceof CancellationException) {
            r.zeige(new Kennkarte(Kennkarte.Zustand.HINWEIS, d.text(), "Abgebrochen", List.of(
                    "Das Holen wurde abgebrochen. „Neu holen“ beginnt von vorn."), List.of()));
            r.melde("Abgebrochen.");
            return;
        }
        Protokoll.fehler("Betrachter: „" + f.bezeichnung() + "“ von " + r.medium().kennung() + " nicht geholt", x);
        List<String> zeilen = new ArrayList<>();
        zeilen.add(Protokoll.kurz(x));
        zeilen.add(BibliothekDienst.speicherText(f.speicherart()) + ": " + f.ort());
        if ("BFILE".equals(f.speicherart())) {
            zeilen.add("Bei einem Verweis liest der Datenbankdienst die Datei: Sie muss im Ordner der Quelle liegen und"
                    + " für ihn lesbar sein.");
        }
        r.zeige(new Kennkarte(Kennkarte.Zustand.FEHLER, d.text(), "Der Inhalt lässt sich nicht holen", zeilen,
                List.of()));
        r.melde(Protokoll.kurz(x), true);
    }

    /** Der Inhalt ist da (auf dem EDT): dekodieren auf einem Rechenfaden, dann zeigen. */
    private void nachHolen(Reiter r, int lauf, Fassung f, Darstellung d, Inhalt i) {
        if (r.lauf() != lauf || !offen.contains(r)) {
            unterwegs.decrementAndGet();
            return;
        }
        if (i == null) {
            unterwegs.decrementAndGet();
            r.zeige(new Kennkarte(Kennkarte.Zustand.FEHLER, d.text(), "Kein Inhalt", List.of(
                    "Die Fassung gibt es nicht mehr, oder sie hat keinen Inhalt. „Neu holen“ liest das Medium neu."),
                    List.of()));
            r.melde("Kein Inhalt.", true);
            return;
        }
        if (i.zuGross()) {
            unterwegs.decrementAndGet();
            r.zeige(zuGross(r, d, f, i.bytes()));
            return;
        }
        String name = Inhaltsdienst.name(f);
        rechner.submit(() -> {
            rechenfaden = Thread.currentThread().getName();
            try {
                if (d == Darstellung.BILD) {
                    Bildleser.Ergebnis e = Bildleser.lesen(i.daten(), name);
                    SwingUtilities.invokeLater(() -> zeigeBild(r, lauf, f, i, e));
                } else {
                    Dokumentdaten dok = Dokumentleser.lesen(name, i.daten());
                    SwingUtilities.invokeLater(() -> zeigeDokument(r, lauf, f, i, dok));
                }
            } catch (RuntimeException | OutOfMemoryError x) {
                SwingUtilities.invokeLater(() -> lesenGescheitert(r, lauf, f, d, i, List.of(Protokoll.kurz(x))));
            }
        });
    }

    private void zeigeBild(Reiter r, int lauf, Fassung f, Inhalt i, Bildleser.Ergebnis e) {
        if (e.daten() == null) {
            lesenGescheitert(r, lauf, f, Darstellung.BILD, i, e.meldungen());
            return;
        }
        unterwegs.decrementAndGet();
        if (r.lauf() != lauf || !offen.contains(r)) {
            return;
        }
        r.setzeInhalt(i);
        r.zeige(new BildAnsicht(e.daten(), i.bytes()));
        geholtMelden(r, f, i);
    }

    private void zeigeDokument(Reiter r, int lauf, Fassung f, Inhalt i, Dokumentdaten dok) {
        if (r.lauf() != lauf || !offen.contains(r)) {
            unterwegs.decrementAndGet();
            return;
        }
        try {
            DokumentAnsicht a = new DokumentAnsicht(dok, r::melde);
            unterwegs.decrementAndGet();
            r.setzeInhalt(i);
            r.zeige(a);
            geholtMelden(r, f, i);
        } catch (RuntimeException x) {
            Protokoll.fehler("Betrachter: Dokument „" + Inhaltsdienst.name(f) + "“ nicht darstellbar", x);
            lesenGescheitert(r, lauf, f, Darstellung.DOKUMENT, i, List.of(Protokoll.kurz(x)));
        }
    }

    /** Geholt, aber nicht lesbar: Der Inhalt bleibt im Reiter, damit er sich speichern und extern öffnen lässt. */
    private void lesenGescheitert(Reiter r, int lauf, Fassung f, Darstellung d, Inhalt i, List<String> gruende) {
        unterwegs.decrementAndGet();
        if (r.lauf() != lauf || !offen.contains(r)) {
            return;
        }
        r.setzeInhalt(i);
        List<String> zeilen = new ArrayList<>();
        zeilen.add("Der Inhalt ist geholt (" + MedienDienst.groesse(i.bytes()) + "), aber das Studio kann ihn nicht als "
                + d.text() + " lesen:");
        zeilen.addAll(gruende);
        r.zeige(new Kennkarte(Kennkarte.Zustand.FEHLER, d.text(), Inhaltsdienst.name(f), zeilen, aktionen(r)));
        geholtMelden(r, f, i);
    }

    private Kennkarte zuGross(Reiter r, Darstellung d, Fassung f, long bytes) {
        return new Kennkarte(Kennkarte.Zustand.HINWEIS, d.text(), Inhaltsdienst.name(f), List.of(
                "Mit " + MedienDienst.groesse(bytes) + " ist die Fassung zu groß zum Ansehen im Studio (bis "
                        + MedienDienst.groesse(Inhaltsdienst.ANSEHEN_BIS) + ").",
                "„Extern öffnen“ und „Speichern unter …“ gehen trotzdem."), aktionen(r));
    }

    private static String groesseText(Fassung f) {
        return BibliothekDienst.speicherText(f.speicherart()) + ": " + f.ort() + (f.bytes() == null ? ""
                : " · " + MedienDienst.groesse(f.bytes()));
    }

    /** Die Schalter auf einer Karte: dieselben Vorgänge wie oben rechts im Reiter. */
    private List<FButton> aktionen(Reiter r) {
        FButton e = new FButton("Extern öffnen");
        e.setVariant(FButtonVariant.PRIMARY);
        e.addActionListener(x -> extern(r));
        FButton s = new FButton("Speichern unter …");
        s.setVariant(FButtonVariant.GHOST);
        s.addActionListener(x -> speichernFragen(r));
        return List.of(e, s);
    }

    private void geholtMelden(Reiter r, Fassung f, Inhalt i) {
        Pruefung p = i.pruefung();
        r.melde(MedienDienst.groesse(i.bytes()) + " in " + i.ms() + " ms geholt (" + herkunft(f) + ") · "
                + pruefText(p), p == Pruefung.WEICHT_AB);
    }

    private static String herkunft(Fassung f) {
        switch (f.speicherart() == null ? "" : f.speicherart()) {
            case "BLOB":
                return "aus der Datenbank";
            case "BFILE":
                return "über die Datenbank aus " + f.quelle();
            default:
                return "von der Adresse";
        }
    }

    static String pruefText(Pruefung p) {
        switch (p) {
            case STIMMT:
                return "SHA-256 wie im Katalog";
            case WEICHT_AB:
                return "SHA-256 weicht vom Katalog ab – der Inhalt ist nicht mehr der, mit dem die Fassung angelegt wurde";
            default:
                return "ohne Prüfsumme im Katalog";
        }
    }

    // ------------------------------------------------------------------ herausgeben

    /** „Speichern unter …“ im vorderen Reiter (Strg+S). */
    public void speichern() {
        Reiter r = vorn();
        if (r != null) {
            speichernFragen(r);
        }
    }

    private void speichernFragen(Reiter r) {
        Fassung f = r.fassung();
        if (f == null || r.beschaeftigt()) {
            return;
        }
        File ziel = Dateiwahl.speichern(mitte, "Fassung speichern unter", "betrachter.speichern",
                Inhaltsdienst.dateiname(Inhaltsdienst.name(f)));
        if (ziel != null) {
            schreiben(r, f, ziel, "Gespeichert", null);
        }
    }

    /** Legt den Inhalt in die Zwischenablage des Studios und öffnet ihn mit dem Programm des Systems. */
    private void extern(Reiter r) {
        Fassung f = r.fassung();
        if (f == null || r.beschaeftigt()) {
            return;
        }
        File ziel = Zwischenablage.datei(r.tabelle().name(), f);
        schreiben(r, f, ziel, "Zum Öffnen bereitgelegt", () -> {
            try {
                oeffner.accept(ziel);
            } catch (RuntimeException x) {
                r.melde("Windows hat kein Programm für " + ziel.getName() + " geöffnet: " + Protokoll.kurz(x), true);
            }
        });
    }

    /** Schreibt die Fassung in eine Datei: aus dem Speicher, wenn sie dort liegt, sonst neu geholt. */
    private void schreiben(Reiter r, Fassung f, File ziel, String wie, Runnable danach) {
        Inhalt da = r.inhalt();
        r.setzeBeschaeftigt(true);
        r.melde(Inhaltsdienst.name(f) + " wird geschrieben …");
        unterwegs.incrementAndGet();
        Fortschritt melder = (geholt, gesamt) -> SwingUtilities.invokeLater(() -> {
            if (r.beschaeftigt()) {
                r.melde(Inhaltsdienst.name(f) + ": " + MedienDienst.groesse(geholt) + (gesamt > 0 ? " von "
                        + MedienDienst.groesse(gesamt) + String.format(Locale.GERMANY, " · %.0f %%", 100.0 * geholt
                        / gesamt) : ""));
            }
        });
        Consumer<Inhalt> fertig = i -> {
            unterwegs.decrementAndGet();
            r.setzeBeschaeftigt(false);
            if (i == null) {
                r.melde("Die Fassung gibt es nicht mehr, oder sie hat keinen Inhalt – nichts geschrieben.", true);
                return;
            }
            Protokoll.ok("Betrachter: " + ziel.getAbsolutePath() + " geschrieben (" + MedienDienst.groesse(i.bytes())
                    + ")");
            r.melde(wie + ": " + ziel.getAbsolutePath() + " · " + MedienDienst.groesse(i.bytes()) + " · "
                    + pruefText(i.pruefung()), i.pruefung() == Pruefung.WEICHT_AB);
            if (danach != null) {
                danach.run();
            }
        };
        Consumer<Throwable> fehler = x -> {
            unterwegs.decrementAndGet();
            r.setzeBeschaeftigt(false);
            if (x instanceof CancellationException) {
                r.melde("Abgebrochen – nichts geschrieben.");
                return;
            }
            Protokoll.fehler("Betrachter: " + ziel.getName() + " nicht geschrieben", x);
            r.melde(Protokoll.kurz(x), true);
        };
        if (da != null) {
            rechner.submit(() -> {
                try {
                    File teil = new File(ziel.getAbsoluteFile().getParentFile(), ziel.getName() + ".teil");
                    try {
                        Files.write(teil.toPath(), da.daten());
                        Files.move(teil.toPath(), ziel.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } finally {
                        teil.delete();
                    }
                    SwingUtilities.invokeLater(() -> fertig.accept(da));
                } catch (IOException | RuntimeException x) {
                    SwingUtilities.invokeLater(() -> fehler.accept(new IOException("Die Datei " + ziel.getName()
                            + " lässt sich nicht schreiben: " + x.getMessage(), x)));
                }
            });
        } else if ("URL".equals(f.speicherart())) {
            int lauf = r.lauf();
            rechner.submit(() -> {
                try {
                    Inhalt i = Inhaltsdienst.adresseInDatei(f, ziel, melder, () -> r.lauf() != lauf);
                    SwingUtilities.invokeLater(() -> fertig.accept(i));
                } catch (IOException | RuntimeException x) {
                    SwingUtilities.invokeLater(() -> fehler.accept(x));
                }
            });
        } else {
            Sitzung s = sitzung;
            if (s == null || s.geschlossen()) {
                fehler.accept(new IllegalStateException("Nicht verbunden."));
                return;
            }
            s.auftrag("Betrachter: " + r.medium().kennung() + " · „" + f.bezeichnung() + "“ nach " + ziel.getName(),
                    a -> Inhaltsdienst.inDatei(a, r.tabelle().name(), f, ziel, melder), fertig, fehler);
        }
    }

    private static void mitDesktop(File f) {
        try {
            Desktop.getDesktop().open(f);
        } catch (IOException | UnsupportedOperationException x) {
            throw new IllegalStateException(x.getMessage(), x);
        }
    }

    // ------------------------------------------------------------------ Tasten

    private void tasten() {
        int strg = InputEvent.CTRL_DOWN_MASK;
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_W, strg), "betrachter.schliessen", this::schliessen);
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_S, strg), "betrachter.speichern", this::speichern);
        for (int k : new int[] {KeyEvent.VK_0, KeyEvent.VK_NUMPAD0}) {
            taste(KeyStroke.getKeyStroke(k, strg), "betrachter.einpassen", () -> zoom(Zoombar::einpassen));
        }
        for (int k : new int[] {KeyEvent.VK_1, KeyEvent.VK_NUMPAD1}) {
            taste(KeyStroke.getKeyStroke(k, strg), "betrachter.hundert", () -> zoom(z -> z.setzeZoom(1)));
        }
        for (int k : new int[] {KeyEvent.VK_PLUS, KeyEvent.VK_ADD, KeyEvent.VK_EQUALS}) {
            taste(KeyStroke.getKeyStroke(k, strg), "betrachter.groesser", () -> zoom(Zoombar::groesser));
        }
        for (int k : new int[] {KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT}) {
            taste(KeyStroke.getKeyStroke(k, strg), "betrachter.kleiner", () -> zoom(Zoombar::kleiner));
        }
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_F, strg), "betrachter.suchen", () -> dokument(DokumentAnsicht::suchen));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), "betrachter.weiter", () -> dokument(DokumentAnsicht::weiter));
        taste(KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), "betrachter.zurueck",
                () -> dokument(DokumentAnsicht::zurueck));
    }

    private void taste(KeyStroke k, String name, Runnable r) {
        mitte.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, name);
        mitte.getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    /** Wendet einen Zoom-Befehl auf die Ansicht des vorderen Reiters an, wenn sie zoomen kann. */
    void zoom(Consumer<Zoombar> befehl) {
        Reiter r = vorn();
        Zoombar z = r == null ? null : r.zoombar();
        if (z != null) {
            befehl.accept(z);
        }
    }

    private void dokument(Consumer<DokumentAnsicht> befehl) {
        Reiter r = vorn();
        if (r != null && r.dokument() != null) {
            befehl.accept(r.dokument());
        }
    }

    // ------------------------------------------------------------------ Teile

    private final class Leiste extends FTabPane {
        private static final long serialVersionUID = 1L;

        @Override
        public void updateUI() {
            super.updateUI();
            setUI(new ReiterUI());
        }

        @Override
        public void removeTabAt(int index) {
            java.awt.Component c = index >= 0 && index < getTabCount() ? getComponentAt(index) : null;
            super.removeTabAt(index);
            if (c instanceof Reiter r) {
                entfernt(r);
            }
        }
    }

    private final class Leer extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                Look.glatt(g2);
                g2.setColor(Look.grund());
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setFont(Look.schrift(FFontRole.BODY).deriveFont(14f));
                g2.setColor(Look.leise());
                String t = leertext();
                g2.drawString(t, (getWidth() - g2.getFontMetrics().stringWidth(t)) / 2, getHeight() / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
