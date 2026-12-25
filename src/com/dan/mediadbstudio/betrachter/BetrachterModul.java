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
import com.dan.mediadbstudio.betrachter.wiedergabe.Sprungmarke;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Transportleiste;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekModul;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.dock.ReiterUI;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.CardLayout;
import java.awt.Desktop;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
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
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Das Modul Betrachter, Teilstufen D1 bis D3 (Entscheidungen 1, 2, 4 bis 12 zu Stufe D): je geöffnetem Medium ein
 * Reiter, der eine seiner Fassungen zeigt – aus allen drei Speicherarten. Bilder und Dokumente stellt der Betrachter
 * selbst dar; Film und Ton spielt er über VLC ab (seit D2); für alles andere zeigt er eine Karte mit „Extern öffnen“
 * und „Speichern unter …“ – ebenso für Film und Ton, wenn VLC fehlt. Seit D3 bekommt die Wiedergabe die
 * Sprungmarken des Mediums und ein Plakat, behält beim Wechsel der Fassung Zeit und Zustand und gibt das laufende
 * Bild als Standbild her.
 *
 * <p>Der Betrachter liest nur – mit einer Ausnahme: Ein Standbild lagert er auf Wunsch als neue Fassung ein, über
 * die Sitzung und {@code MDB_MEDIEN} wie die Bibliothek. Eingelagerte und verwiesene Bilder und Dokumente kommen über die Sitzung (auf ihrem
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
    private transient JPopupMenu standbildMenue;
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
                r.merkeStelle(null);
                boolean anders = r.setzeMedium(m);
                if (r.film() != null) {
                    // die Marken können sich geändert haben, auch wenn die Fassung dieselbe ist
                    r.film().setzeSprungmarken(sprungmarken(m));
                }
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

    /**
     * Öffnet ein Medium an einer Stelle (seit E2, für die Treffer der Suche): Film und Ton beginnen dort zu spielen.
     * Ist das Medium schon offen und geladen, springt die Wiedergabe hin; sonst merkt sich der Reiter die Stelle, bis
     * die Wiedergabe steht. Bei Bild und Dokument bleibt die Stelle ohne Wirkung.
     *
     * @param abMs die Stelle in Millisekunden
     */
    public void oeffnen(Mediatabelle tabelle, Medium m, Fassung fassung, long abMs) {
        oeffnen(tabelle, m, fassung);
        if (tabelle == null || m == null) {
            return;
        }
        for (Reiter r : offen) {
            if (r.zeigt(tabelle.name(), m.id())) {
                FilmAnsicht v = r.film();
                if (v != null && !v.geschlossen()) {
                    v.zurStelle(Math.max(0, abMs));
                    r.melde("Gesprungen zu " + Transportleiste.zeittext(Math.max(0, abMs)) + ".", false);
                } else {
                    r.merkeStelle(Math.max(0, abMs));
                }
                return;
            }
        }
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
        // läuft gerade eine Wiedergabe, gehen Stelle, Zustand und Tempo auf die nächste über (Entscheidung 11)
        FilmAnsicht.Uebernahme u = uebernahme(r.film());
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
            spielen(r, lauf, f, d, u);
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
    private void spielen(Reiter r, int lauf, Fassung f, Darstellung d, FilmAnsicht.Uebernahme u) {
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
                SwingUtilities.invokeLater(() -> zeigeFilm(r, lauf, f, d, fertig, q, u));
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
    private void zeigeFilm(Reiter r, int lauf, Fassung f, Darstellung d, Abspieler a, Medienquelle q,
            FilmAnsicht.Uebernahme wechsel) {
        if (r.lauf() != lauf || !offen.contains(r)) {
            unterwegs.decrementAndGet();
            // inzwischen überholt: freigeben, nicht auf dem EDT
            rechner.submit(() -> {
                a.schliessen();
                if (q instanceof Medienquelle.Strom s) {
                    s.strom().close();
                }
            });
            return;
        }
        // eine gemerkte Stelle (Treffer der Suche) geht vor: dort beginnt die Wiedergabe
        Long hin = r.nimmStelle();
        FilmAnsicht.Uebernahme u = hin == null ? wechsel : new FilmAnsicht.Uebernahme(hin, true, 1f);
        FilmAnsicht v = new FilmAnsicht(a, d == Darstellung.TON, r.titel(), Inhaltsdienst.name(f)
                + (f.bytes() == null ? "" : " · " + MedienDienst.groesse(f.bytes()))
                + (f.eig().kurz().isEmpty() ? "" : " · " + f.eig().kurz()));
        v.beiMeldung(r::melde);
        v.setzeSprungmarken(sprungmarken(r.medium()));
        v.beiStandbild(() -> standbildFragen(r));
        r.zeige(v);
        plakat(r, v);
        v.lade(q, u);
        r.melde((u == null ? "Wiedergabe über VLC" : (hin != null ? "Geöffnet bei " : "Fassung gewechselt bei ")
                + Transportleiste.zeittext(u.zeitMs()))
                + (q instanceof Medienquelle.Adresse ? " – die Adresse ruft VLC selbst ab." : " – gelesen wird stückweise "
                + herkunft(f) + ", ohne Zwischendatei."));
        // erst jetzt: Das Holen des Plakats ist schon unterwegs
        unterwegs.decrementAndGet();
        SwingUtilities.invokeLater(() -> v.flaeche().requestFocusInWindow());
    }

    /** Was von einer laufenden Wiedergabe auf die nächste übergeht; {@code null}, wenn nichts läuft oder steht. */
    private static FilmAnsicht.Uebernahme uebernahme(FilmAnsicht alt) {
        if (alt == null || alt.geschlossen()) {
            return null;
        }
        Abspieler.Zustand z = alt.abspieler().zustand();
        boolean spielt = z == Abspieler.Zustand.SPIELT || z == Abspieler.Zustand.LAEDT;
        return spielt || z == Abspieler.Zustand.PAUSE ? new FilmAnsicht.Uebernahme(alt.abspieler().zeitMs(), spielt,
                alt.abspieler().tempo()) : null;
    }

    /** Die Marken eines Mediums, wie die Wiedergabe sie braucht. */
    static List<Sprungmarke> sprungmarken(Medium m) {
        List<Sprungmarke> l = new ArrayList<>();
        for (BibliothekDienst.Marke x : m.marken()) {
            l.add(new Sprungmarke("KAPITEL".equals(x.art()), x.abMs(), x.text() == null ? "" : x.text()));
        }
        return l;
    }

    /**
     * Gibt der Wiedergabe ihr Plakat (Entscheidung 11): die Fassung, die auch die Bibliothek als Vorschaubild
     * nimmt – die erste, die ein Bild ist, eingelagert oder verwiesen. Geholt wird sie über die Sitzung, einmal je
     * Reiter; ohne solche Fassung bleibt die Fläche schwarz.
     */
    private void plakat(Reiter r, FilmAnsicht v) {
        Fassung pf = BibliothekModul.vorschauFassung(r.medium());
        Sitzung s = sitzung;
        if (pf == null) {
            return;
        }
        BufferedImage da = r.plakat(pf.id());
        if (da != null) {
            v.setzePlakat(da);
            return;
        }
        if (s == null || s.geschlossen()) {
            return;
        }
        String tabelle = r.tabelle().name();
        unterwegs.incrementAndGet();
        s.auftrag("Betrachter: Plakat zu " + r.medium().kennung() + " holen", a -> Inhaltsdienst.lesen(a, tabelle, pf,
                BibliothekModul.VORSCHAU_BIS, null), i -> {
                    if (i == null || i.daten() == null || !offen.contains(r)) {
                        unterwegs.decrementAndGet();
                        return;
                    }
                    rechner.submit(() -> {
                        BufferedImage bild = null;
                        try {
                            Bildleser.Ergebnis e = Bildleser.lesen(i.daten(), Inhaltsdienst.name(pf));
                            bild = e.daten() == null ? null : e.daten().erstes().anzeige();
                        } catch (RuntimeException | OutOfMemoryError x) {
                            Protokoll.warnung("Betrachter: Plakat „" + pf.bezeichnung() + "“ nicht lesbar: "
                                    + Protokoll.kurz(x));
                        }
                        BufferedImage fertig = bild;
                        SwingUtilities.invokeLater(() -> {
                            unterwegs.decrementAndGet();
                            if (fertig != null && offen.contains(r)) {
                                r.setzePlakat(pf.id(), fertig);
                                // die Ansicht kann inzwischen eine andere sein: Das Plakat gehört dem Medium
                                if (r.film() != null) {
                                    r.film().setzePlakat(fertig);
                                }
                            }
                        });
                    });
                }, x -> {
                    unterwegs.decrementAndGet();
                    Protokoll.warnung("Betrachter: Plakat „" + pf.bezeichnung() + "“ nicht geholt: " + Protokoll.kurz(x));
                });
    }

    // ------------------------------------------------------------------ Standbild (D3)

    /** Ein Bild aus der Wiedergabe mit der Stelle, an der es stand. */
    private record Aufnahme(BufferedImage bild, long zeitMs) {
    }

    private Aufnahme aufnahme(Reiter r) {
        FilmAnsicht v = r.film();
        BufferedImage b = v == null ? null : v.standbild();
        if (b == null) {
            r.melde("Für ein Standbild muss ein Bild zu sehen sein – erst die Wiedergabe starten.", true);
            return null;
        }
        return new Aufnahme(b, v.abspieler().zeitMs());
    }

    /** Der Knopf „Standbild“: fragt am Knopf, wohin mit dem Bild. Aufgenommen wird beim Druck, nicht bei der Wahl. */
    private void standbildFragen(Reiter r) {
        FilmAnsicht v = r.film();
        if (v == null || r.beschaeftigt()) {
            return;
        }
        Aufnahme a = aufnahme(r);
        if (a == null) {
            return;
        }
        v.setzeVollbild(false);
        JPopupMenu m = new JPopupMenu();
        JMenuItem png = new JMenuItem("Als PNG speichern …");
        png.addActionListener(e -> standbildSpeichern(r, a));
        JMenuItem fassung = new JMenuItem("Als neue Fassung einlagern");
        fassung.addActionListener(e -> standbildEinlagern(r, a));
        m.add(png);
        m.add(fassung);
        Faerber.faerbe(m);
        standbildMenue = m;
        JComponent anker = v.leiste();
        m.show(anker, Math.max(0, anker.getWidth() - m.getPreferredSize().width - 60), -m.getPreferredSize().height - 4);
    }

    /** Das Menü des Standbilds, solange es offen ist (für Prüfklassen). */
    JPopupMenu standbildMenue() {
        return standbildMenue != null && standbildMenue.isVisible() ? standbildMenue : null;
    }

    /** Speichert das laufende Bild des Reiters als PNG; fragt nach dem Ziel. */
    void standbildSpeichern(Reiter r) {
        Aufnahme a = aufnahme(r);
        if (a != null) {
            standbildSpeichern(r, a);
        }
    }

    /** Lagert das laufende Bild des Reiters als neue Fassung ein. */
    void standbildEinlagern(Reiter r) {
        Aufnahme a = aufnahme(r);
        if (a != null) {
            standbildEinlagern(r, a);
        }
    }

    /** Der Dateiname eines Standbilds: Kennung und Stelle, z. B. {@code VIDEOS_CTX_E01_0-43.png}. */
    static String standbildName(Medium m, long zeitMs) {
        return Inhaltsdienst.dateiname(m.kennung().replace('/', '_').replace('\\', '_') + "_"
                + Transportleiste.zeittext(zeitMs).replace(':', '-') + ".png");
    }

    /** Eine Bezeichnung, die das Medium noch nicht hat: „Standbild 0:43“, sonst mit „(2)“, „(3)“ … */
    static String standbildBezeichnung(Medium m, long zeitMs) {
        String basis = "Standbild " + Transportleiste.zeittext(zeitMs);
        String name = basis;
        for (int n = 2; n < 1000; n++) {
            String probe = name;
            if (m.fassungen().stream().noneMatch(f -> probe.equalsIgnoreCase(f.bezeichnung()))) {
                break;
            }
            name = basis + " (" + n + ")";
        }
        return name;
    }

    private void standbildSpeichern(Reiter r, Aufnahme a) {
        File ziel = Dateiwahl.speichern(mitte, "Standbild speichern unter", "betrachter.standbild", standbildName(
                r.medium(), a.zeitMs()), Dateiwahl.PNG);
        if (ziel == null) {
            return;
        }
        unterwegs.incrementAndGet();
        rechner.submit(() -> {
            String fehler = null;
            try {
                schreibePng(a.bild(), ziel);
            } catch (IOException | RuntimeException x) {
                fehler = "Das Standbild lässt sich nicht nach " + ziel.getName() + " schreiben: " + x.getMessage();
                Protokoll.fehler("Betrachter: Standbild nicht geschrieben", x);
            }
            String f = fehler;
            SwingUtilities.invokeLater(() -> {
                unterwegs.decrementAndGet();
                if (f != null) {
                    r.melde(f, true);
                } else {
                    Protokoll.ok("Betrachter: Standbild " + ziel.getAbsolutePath() + " geschrieben");
                    r.melde("Standbild bei " + Transportleiste.zeittext(a.zeitMs()) + " gespeichert: "
                            + ziel.getAbsolutePath() + " · " + a.bild().getWidth() + " × " + a.bild().getHeight() + " · "
                            + MedienDienst.groesse(ziel.length()));
                }
            });
        });
    }

    /** Schreibt ein PNG erst als {@code name.teil} und gibt ihm am Ende seinen Namen. */
    private static void schreibePng(BufferedImage bild, File ziel) throws IOException {
        File ordner = ziel.getAbsoluteFile().getParentFile();
        File teil = new File(ordner, ziel.getName() + ".teil");
        try {
            if (!ImageIO.write(bild, "png", teil)) {
                throw new IOException("kein PNG-Schreiber");
            }
            Files.move(teil.toPath(), ziel.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            teil.delete();
        }
    }

    /**
     * Die eine Stelle, an der der Betrachter schreibt (Festlegung zu Stufe D): Das Bild wird als PNG in einen
     * Temp-Ordner geschrieben und über die Sitzung als neue Fassung eingelagert – mit {@code MDB_MEDIEN}, wie in der
     * Bibliothek, und nur, wenn das Schema zu diesem Studio passt. Die Wiedergabe läuft dabei weiter.
     */
    private void standbildEinlagern(Reiter r, Aufnahme a) {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen() || r.beschaeftigt()) {
            return;
        }
        Medium vorher = r.medium();
        String tabelle = r.tabelle().name();
        String bezeichnung = standbildBezeichnung(vorher, a.zeitMs());
        r.setzeBeschaeftigt(true);
        r.melde("Standbild bei " + Transportleiste.zeittext(a.zeitMs()) + " wird eingelagert …");
        unterwegs.incrementAndGet();
        File[] datei = new File[1];
        Runnable aufraeumen = () -> {
            if (datei[0] != null) {
                datei[0].delete();
                datei[0].getParentFile().delete();
            }
        };
        Consumer<Throwable> scheitert = x -> {
            unterwegs.decrementAndGet();
            r.setzeBeschaeftigt(false);
            rechner.submit(aufraeumen);
            Protokoll.fehler("Betrachter: Standbild zu " + vorher.kennung() + " nicht eingelagert", x);
            r.melde("Nicht eingelagert: " + Protokoll.kurz(x), true);
        };
        rechner.submit(() -> {
            try {
                File ordner = Files.createTempDirectory("mediadbstudio-standbild-").toFile();
                datei[0] = new File(ordner, standbildName(vorher, a.zeitMs()));
                schreibePng(a.bild(), datei[0]);
            } catch (IOException | RuntimeException x) {
                SwingUtilities.invokeLater(() -> scheitert.accept(x));
                return;
            }
            SwingUtilities.invokeLater(() -> s.auftrag("Betrachter: Standbild zu " + vorher.kennung() + " einlagern",
                    q -> {
                        TabellenDienst.Stand stand = BibliothekDienst.katalog(q);
                        Mediatabelle t = stand.tabelle(tabelle);
                        if (!stand.passt()) {
                            throw new IllegalStateException("Das Schema passt nicht zu diesem Studio – der Betrachter"
                                    + " zeigt nur an.");
                        }
                        if (t == null) {
                            throw new IllegalStateException("Die Mediatabelle " + tabelle + " gibt es nicht mehr.");
                        }
                        MedienDienst.fassung(q, tabelle, vorher.id(), MedienDienst.Inhalt.einlagern(bezeichnung, datei[0]),
                                null);
                        return BibliothekDienst.medium(q, t, vorher.id());
                    }, m -> {
                        unterwegs.decrementAndGet();
                        r.setzeBeschaeftigt(false);
                        long bytes = datei[0].length();
                        rechner.submit(aufraeumen);
                        if (m != null && offen.contains(r)) {
                            // die gezeigte Fassung bleibt dieselbe: Die Wiedergabe läuft weiter
                            r.setzeMedium(m);
                        }
                        r.melde("Eingelagert als Fassung „" + bezeichnung + "“ · " + a.bild().getWidth() + " × "
                                + a.bild().getHeight() + " · " + MedienDienst.groesse(bytes));
                    }, scheitert));
        });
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
