package com.dan.mediadbstudio.suche;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.suche.SucheDienst.Filter;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.eigenschaften.EigenschaftenDienst;
import com.dan.mediadbstudio.eigenschaften.Eigenschaften;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekModul;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Kippschalter;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.oberflaeche.Suchfeld;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.suche.SucheDienst.Index;
import com.dan.mediadbstudio.suche.SucheDienst.Markentreffer;
import com.dan.mediadbstudio.suche.SucheDienst.Treffer;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/**
 * Das Modul „Suche“ (Stufe E2): Volltext über alle Mediatabellen.
 *
 * <p>Oben die Suchzeile mit dem Schalter „Oracle-Text-Ausdruck“, darunter eine Pille je Mediatabelle und die Pillen
 * für den Bereich. Die Treffer stehen in einer Liste, die besten zuerst: Vorschaubild, Titel, Bewertung,
 * Textausschnitt mit den gefundenen Worten, darunter die Marken, die die Suche getroffen hat – ein Klick auf eine
 * Marke öffnet das Medium im Betrachter an dieser Stelle. Rechts der Stand der Indizes mit der Pflege.</p>
 *
 * <p>Das Modul liest nur; die Pflege ruft das Paket {@code MDB_SUCHE}. Es fragt erst, wenn es gezeigt wird – beim
 * Verbinden stellt es keine Anweisung.</p>
 */
public final class SucheModul implements Modul {

    /** Öffnet ein Medium im Betrachter. */
    public interface Oeffner {

        /** @param abMs die Stelle, an der die Wiedergabe beginnen soll, oder {@code null} */
        void oeffnen(Mediatabelle tabelle, Medium medium, Long abMs);
    }

    /** Zeigt ein Medium in der Bibliothek. */
    public interface Zeiger {
        void zeige(String tabelle, long mediumId);
    }

    /** Ein Treffer mit den Marken, die dieselbe Suche in seinem Medium gefunden hat. */
    record Zeile(Treffer treffer, List<Markentreffer> marken, String merkmale) {

        Zeile(Treffer treffer, List<Markentreffer> marken) {
            this(treffer, marken, "");
        }

        String schluessel() {
            return treffer.tabelle() + "/" + treffer.mediumId();
        }
    }

    static final String ALLE = "*";
    static final int MEDIEN_HOECHSTENS = 100;
    static final int MARKEN_HOECHSTENS = 500;
    static final int MARKEN_JE_TREFFER = 4;
    static final int BILDER_HOECHSTENS = 20;
    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("suche");
    /** Die Bereiche, die jede Textdatei haben kann; dazu kommen die eigenen Spalten der gewählten Mediatabelle. */
    private static final String[][] BEREICHE = {{ALLE, "Alles"}, {"TITEL", "Titel"}, {"SCHLAGWORTE", "Schlagworte"},
        {"KURZBESCHREIBUNG", "Kurzbeschreibung"}, {"KAPITEL", "Kapitel"}, {"GESPROCHENER_TEXT", "Gesprochener Text"},
        {"SCHRITTE", "Schritte"}, {"KOPF", "Kopfzeilen"}};

    private final Blatt blatt = new Blatt();
    private final JLabel titel = new JLabel("Suche");
    private final JLabel unterzeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    final Suchfeld suchfeld = new Suchfeld("Suchen in Titeln, Schlagworten, Beschreibungen und gesprochenem Text");
    final FButton suchen = new FButton("Suchen");
    final Kippschalter roh = new Kippschalter();
    private final JLabel rohText = new JLabel("Oracle-Text-Ausdruck");
    final Schalterleiste tabellen = new Schalterleiste(true);
    final Schalterleiste bereiche = new Schalterleiste(true);
    final Auswahlpille artwahl = new Auswahlpille("Art");
    final Auswahlpille dauerwahl = new Auswahlpille("Dauer");
    final Auswahlpille groessewahl = new Auswahlpille("Bildgröße");
    final Auswahlpille formatwahl = new Auswahlpille("Format");
    final FButton filterWeg = new FButton("Filter aufheben");
    private final JLabel filterText = new JLabel("Filter");
    final FButton ansehen = new FButton("Ansehen");
    final FButton inBibliothek = new FButton("In der Bibliothek zeigen");
    final Liste liste = new Liste();
    private final JLabel standTitel = new JLabel("Index");
    final Standfeld standfeld = new Standfeld();
    final FButton abgleichen = new FButton("Abgleichen");
    final FButton optimieren = new FButton("Optimieren");
    final FButton neuAufbauen = new FButton("Neu aufbauen");
    final FButton aktualisieren = new FButton("Aktualisieren");

    private transient Sitzung sitzung;
    private transient Stand katalog;
    private transient List<Index> indizes = List.of();
    private transient List<Zeile> alle = List.of();
    private transient List<Zeile> gezeigt = List.of();
    private final transient Map<String, BufferedImage> bilder = new ConcurrentHashMap<>();
    private transient Oeffner oeffner;
    private transient Zeiger zeiger;
    private transient Suchausdruck letzte;
    private transient Filter letzterFilter = Filter.KEINER;
    private transient List<String> formate = List.of();
    private String letzterBereich;
    private boolean gesucht;
    private boolean stelltFilter;
    private int gewaehlt = -1;
    private boolean laedtStand;
    private boolean sucht;
    private boolean beschaeftigt;
    private boolean oeffnet;
    private boolean gelesen;
    private int suchLauf;
    private int suchen0;
    private int bilderOffen;
    private long letzteMs;
    /** Was das Dashboard gefiltert sehen möchte; gilt, sobald Katalog und Formate gelesen sind. */
    private transient Wunsch wunsch;

    /** Ein Filter von außen: Mediatabelle, Art und Format; {@code null} filtert nicht. */
    private record Wunsch(String tabelle, String art, String format) {
    }

    public SucheModul() {
        bauen();
        zeigen();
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
        return blatt;
    }

    @Override
    public void sitzungGeaendert(Sitzung s) {
        sitzung = s;
        katalog = null;
        indizes = List.of();
        alle = List.of();
        gezeigt = List.of();
        bilder.clear();
        letzte = null;
        letzterFilter = Filter.KEINER;
        gesucht = false;
        formate = List.of();
        gewaehlt = -1;
        gelesen = false;
        suchLauf++;
        sucht = false;
        oeffnet = false;
        wunsch = null;
        melde(null, false);
        zeigen();
        if (s != null && blatt.isShowing()) {
            aktualisieren();
        }
    }

    @Override
    public void gezeigt() {
        if (sitzung != null && !gelesen && !laedtStand) {
            aktualisieren();
        }
        SwingUtilities.invokeLater(suchfeld::requestFocusInWindow);
    }

    /** Setzt, wer ein Medium im Betrachter öffnet; ohne bleibt „Ansehen“ aus. */
    public void beiOeffnen(Oeffner o) {
        oeffner = o;
        schalter();
    }

    /** Setzt, wer ein Medium in der Bibliothek zeigt; ohne bleibt der Schalter aus. */
    public void beiZeigen(Zeiger z) {
        zeiger = z;
        schalter();
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    boolean laedt() {
        return laedtStand || sucht || beschaeftigt || oeffnet || bilderOffen > 0;
    }

    List<Zeile> treffer() {
        return gezeigt;
    }

    List<Zeile> alleTreffer() {
        return alle;
    }

    List<Index> indizes() {
        return indizes;
    }

    Stand katalog() {
        return katalog;
    }

    int gewaehlt() {
        return gewaehlt;
    }

    int suchen() {
        return suchen0;
    }

    String meldung() {
        return meldung.getText();
    }

    String unterzeile() {
        return unterzeile.getText();
    }

    BufferedImage bild(Zeile z) {
        return bilder.get(z.schluessel());
    }

    boolean gesperrt() {
        return sitzung == null || katalog == null || !katalog.passt();
    }

    // ------------------------------------------------------------------ lesen

    /** Liest den Katalog und den Stand der Indizes. */
    public void aktualisieren() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            katalog = null;
            indizes = List.of();
            zeigen();
            return;
        }
        laedtStand = true;
        unterzeile.setForeground(Look.leise());
        unterzeile.setText(s.beschreibung() + " · wird gelesen …");
        schalter();
        s.auftrag("Suche: Katalog und Stand der Indizes lesen", a -> {
            Stand st = BibliothekDienst.katalog(a);
            List<Index> ix = st.passt() ? SucheDienst.stand(a) : List.<Index>of();
            // die Formate, die es in den Fassungen gibt – für den Filter (seit E3)
            java.util.TreeSet<String> f = new java.util.TreeSet<>();
            if (st.passt()) {
                for (Mediatabelle t : st.tabellen()) {
                    if (t.angelegt()) {
                        try {
                            f.addAll(EigenschaftenDienst.formate(a, t.name()));
                        } catch (SQLException x) {
                            Protokoll.info("Suche: Formate von " + t.name() + " nicht gelesen – " + Protokoll.kurz(x));
                        }
                    }
                }
            }
            return new Object[] {st, ix, new ArrayList<>(f)};
        }, e -> {
            laedtStand = false;
            if (s != sitzung) {
                return;
            }
            katalog = (Stand) e[0];
            @SuppressWarnings("unchecked")
            List<Index> ix = (List<Index>) e[1];
            indizes = ix;
            @SuppressWarnings("unchecked")
            List<String> fo = (List<String>) e[2];
            formate = fo;
            gelesen = true;
            filterpillen();
            pillen();
            zeigen();
            wunschErfuellen();
        }, x -> {
            laedtStand = false;
            if (s != sitzung) {
                return;
            }
            wunsch = null;
            katalog = null;
            indizes = List.of();
            gelesen = true;
            Protokoll.fehler("Suche: Katalog oder Stand der Indizes nicht gelesen", x);
            zeigen();
            melde(Protokoll.kurz(x), true);
        });
    }

    /** Sucht nach dem, was in der Suchzeile steht. */
    public void suche() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            melde("Nicht verbunden.", true);
            return;
        }
        if (gesperrt()) {
            melde(katalog == null ? "Der Katalog ist nicht gelesen." : "Das Schema passt nicht zu diesem Studio.", true);
            return;
        }
        Filter filter = filter();
        // ohne Suchwort, aber mit Filter: die Medien, die der Filter durchlässt (seit E3)
        boolean ohneWort = suchfeld.getText().trim().isEmpty() && !filter.leer();
        Suchausdruck q = ohneWort ? null : roh.an() ? Suchausdruck.roh(suchfeld.getText())
                : Suchausdruck.aus(suchfeld.getText());
        String problem = q == null ? null : q.problem();
        if (problem != null) {
            melde(problem, true);
            return;
        }
        List<String> wo = ohneWort ? angelegte() : durchsuchbar();
        if (wo.isEmpty()) {
            melde(ohneWort ? "Es gibt keine angelegte Mediatabelle." : "Keine Mediatabelle hat einen Index, der bereit"
                    + " ist – siehe rechts.", true);
            return;
        }
        String b = ohneWort || ALLE.equals(bereiche.gewaehlt()) ? null : bereiche.gewaehlt();
        // Marken gibt es nur zu gesprochenem Text und Kapiteln; ein anderer Bereich hat keine
        String art = ohneWort ? null : b == null ? "" : "GESPROCHENER_TEXT".equals(b) ? "TEXT" : "KAPITEL".equals(b)
                ? "KAPITEL" : null;
        int lauf = ++suchLauf;
        sucht = true;
        melde("Suche läuft …", false);
        schalter();
        long t0 = System.nanoTime();
        s.auftrag("Suche: " + (q == null ? "Filter " + filterText(filter) : q + (filter.leer() ? "" : " · Filter "
                + filterText(filter))), a -> {
            List<Zeile> l = new ArrayList<>();
            for (String t : wo) {
                List<Treffer> medien = q == null ? SucheDienst.gefiltert(a, t, filter, MEDIEN_HOECHSTENS)
                        : SucheDienst.medien(a, t, q, b, filter, MEDIEN_HOECHSTENS);
                Map<Long, String> merkmale = Map.of();
                if (!medien.isEmpty()) {
                    try {
                        List<Long> ids = new ArrayList<>();
                        for (Treffer m : medien) {
                            ids.add(m.mediumId());
                        }
                        merkmale = SucheDienst.merkmale(a, t, ids);
                    } catch (SQLException x) {
                        // ein Treffer ohne Eigenschaften bleibt ein Treffer
                        Protokoll.info("Suche: Eigenschaften zu " + t + " nicht gelesen – " + Protokoll.kurz(x));
                    }
                }
                List<Markentreffer> marken = List.of();
                if (art != null && !medien.isEmpty()) {
                    try {
                        marken = SucheDienst.marken(a, t, q, MARKEN_HOECHSTENS);
                    } catch (SQLException x) {
                        // ein roher Ausdruck mit Bereich passt nicht auf die Marken: dann ohne sie
                        Protokoll.info("Suche: Marken zu " + t + " nicht gefragt – " + SucheDienst.meldung(x));
                    }
                }
                for (Treffer m : medien) {
                    List<Markentreffer> eigene = new ArrayList<>();
                    for (Markentreffer k : marken) {
                        if (k.mediumId() == m.mediumId() && art != null && (art.isEmpty() || art.equals(k.art()))) {
                            eigene.add(k);
                        }
                    }
                    l.add(new Zeile(m, List.copyOf(eigene), Eigenschaften.aus(merkmale.get(m.mediumId())).kurz()));
                }
            }
            l.sort((x, y) -> x.treffer().bewertung() != y.treffer().bewertung()
                    ? Integer.compare(y.treffer().bewertung(), x.treffer().bewertung())
                    : String.valueOf(x.treffer().titel()).compareToIgnoreCase(String.valueOf(y.treffer().titel())));
            return l;
        }, l -> {
            if (lauf != suchLauf || s != sitzung) {
                return;
            }
            sucht = false;
            letzte = q;
            letzterFilter = filter;
            gesucht = true;
            letzterBereich = b;
            letzteMs = (System.nanoTime() - t0) / 1_000_000L;
            alle = List.copyOf(l);
            gewaehlt = -1;
            suchen0++;
            melde(null, false);
            pillen();
            filtern();
            ladeBilder(lauf);
        }, x -> {
            if (lauf != suchLauf || s != sitzung) {
                return;
            }
            sucht = false;
            suchen0++;
            melde(x instanceof SQLException q2 ? SucheDienst.meldung(q2) : Protokoll.kurz(x), true);
            schalter();
        });
    }

    /**
     * Zeigt ohne Suchwort die Medien, die ein Filter durchlässt – vom Dashboard aus (seit F3). Suchwort, Bereich und
     * der Filter von vorher weichen. Katalog und Formate liest das Modul dafür neu.
     *
     * @param tabelle die Mediatabelle, deren Treffer zu sehen sind; {@code null}: alle
     * @param art     FILM, BILD, TON …; {@code null}: alle
     * @param format  das Format, wie es in den Eigenschaften steht; {@code null}: alle
     */
    public void zeigeGefiltert(String tabelle, String art, String format) {
        if (sitzung == null) {
            return;
        }
        wunsch = new Wunsch(tabelle, art, format);
        if (!laedtStand) {
            aktualisieren();
        }
    }

    private void wunschErfuellen() {
        Wunsch w = wunsch;
        wunsch = null;
        if (w == null || gesperrt()) {
            return;
        }
        stelltFilter = true;
        try {
            suchfeld.setText("");
            artwahl.waehle(w.art() == null ? ALLE : w.art());
            dauerwahl.waehle(ALLE);
            groessewahl.waehle(ALLE);
            formatwahl.waehle(w.format() == null ? ALLE : w.format());
        } finally {
            stelltFilter = false;
        }
        // der Schalter der Mediatabelle bleibt beim Suchen an; die Zahlen der übrigen stehen daneben
        tabellen.setzeAn(Set.of(w.tabelle() != null && angelegte().contains(w.tabelle()) ? w.tabelle() : ALLE));
        bereiche.setzeAn(Set.of(ALLE));
        filterGeaendert();
    }

    /** Der Filter, wie die vier Pillen ihn gerade zeigen. */
    Filter filter() {
        String art = ALLE.equals(artwahl.gewaehlt()) ? null : artwahl.gewaehlt();
        Long ab = null;
        Long unter = null;
        switch (String.valueOf(dauerwahl.gewaehlt())) {
            case "KURZ":
                unter = 60_000L;
                break;
            case "MITTEL":
                ab = 60_000L;
                unter = 300_000L;
                break;
            case "LANG":
                ab = 300_000L;
                break;
            default:
                break;
        }
        Integer lang = null;
        Integer kurz = null;
        Integer kurzUnter = null;
        switch (String.valueOf(groessewahl.gewaehlt())) {
            case "KLEIN":
                kurzUnter = 720;
                break;
            case "HD":
                lang = 1280;
                kurz = 720;
                break;
            case "FULLHD":
                lang = 1920;
                kurz = 1080;
                break;
            case "UHD":
                lang = 3840;
                kurz = 2160;
                break;
            default:
                break;
        }
        String format = ALLE.equals(formatwahl.gewaehlt()) ? null : formatwahl.gewaehlt();
        return new Filter(art, ab, unter, lang, kurz, kurzUnter, format);
    }

    /** Der Filter in Worten: „Film · über 5 Minuten · ab Full HD · MP4“. */
    private String filterText(Filter f) {
        List<String> t = new ArrayList<>();
        for (Auswahlpille p : new Auswahlpille[] {artwahl, dauerwahl, groessewahl, formatwahl}) {
            if (p.gewaehlt() != null && !ALLE.equals(p.gewaehlt())) {
                for (Schalterleiste.Schalter x : p.werte()) {
                    if (x.kennung().equals(p.gewaehlt())) {
                        t.add(x.text());
                    }
                }
            }
        }
        return f.leer() ? "" : String.join(" · ", t);
    }

    /** Füllt die vier Pillen des Filters; das Format mit dem, was in den Fassungen vorkommt. */
    private void filterpillen() {
        stelltFilter = true;
        try {
            artwahl.setzen(List.of(new Schalterleiste.Schalter(ALLE, "alle"), new Schalterleiste.Schalter("FILM", "Film"),
                    new Schalterleiste.Schalter("BILD", "Bild"), new Schalterleiste.Schalter("TON", "Ton"),
                    new Schalterleiste.Schalter("DOKUMENT", "Dokument"),
                    new Schalterleiste.Schalter("SONSTIGES", "Sonstiges")));
            dauerwahl.setzen(List.of(new Schalterleiste.Schalter(ALLE, "beliebig"),
                    new Schalterleiste.Schalter("KURZ", "unter 1 Minute"),
                    new Schalterleiste.Schalter("MITTEL", "1 bis 5 Minuten"),
                    new Schalterleiste.Schalter("LANG", "ab 5 Minuten")));
            groessewahl.setzen(List.of(new Schalterleiste.Schalter(ALLE, "beliebig"),
                    new Schalterleiste.Schalter("KLEIN", "kleiner als HD"),
                    new Schalterleiste.Schalter("HD", "ab HD (1280 × 720)"),
                    new Schalterleiste.Schalter("FULLHD", "ab Full HD (1920 × 1080)"),
                    new Schalterleiste.Schalter("UHD", "ab 4K (3840 × 2160)")));
            List<Schalterleiste.Schalter> f = new ArrayList<>();
            f.add(new Schalterleiste.Schalter(ALLE, "alle"));
            for (String x : formate) {
                f.add(new Schalterleiste.Schalter(x, x));
            }
            formatwahl.setzen(f);
        } finally {
            stelltFilter = false;
        }
        filterZeigen();
    }

    private void filterZeigen() {
        boolean an = !filter().leer();
        for (Auswahlpille p : new Auswahlpille[] {artwahl, dauerwahl, groessewahl, formatwahl}) {
            p.betonen(p.gewaehlt() != null && !ALLE.equals(p.gewaehlt()));
        }
        filterWeg.setVisible(an);
    }

    /** Setzt alle vier Pillen des Filters zurück und sucht neu, wenn schon gesucht war. */
    void filterAufheben() {
        stelltFilter = true;
        try {
            for (Auswahlpille p : new Auswahlpille[] {artwahl, dauerwahl, groessewahl, formatwahl}) {
                p.waehle(ALLE);
            }
        } finally {
            stelltFilter = false;
        }
        filterGeaendert();
    }

    private void filterGeaendert() {
        if (stelltFilter) {
            return;
        }
        filterZeigen();
        boolean mitWort = !suchfeld.getText().trim().isEmpty();
        if (!filter().leer() || mitWort && gesucht) {
            suche();
        } else if (gesucht) {
            // kein Wort, kein Filter mehr: Die Liste ist wieder leer
            suchLauf++;
            alle = List.of();
            letzte = null;
            letzterFilter = Filter.KEINER;
            gesucht = false;
            melde(null, false);
            pillen();
            filtern();
        }
    }

    /** Die angelegten Mediatabellen. */
    List<String> angelegte() {
        List<String> l = new ArrayList<>();
        if (katalog != null) {
            for (Mediatabelle t : katalog.tabellen()) {
                if (t.angelegt()) {
                    l.add(t.name());
                }
            }
        }
        return l;
    }

    /** Die Mediatabellen, deren Index der Medien bereit ist. */
    List<String> durchsuchbar() {
        List<String> l = new ArrayList<>();
        if (katalog != null) {
            for (Mediatabelle t : katalog.tabellen()) {
                for (Index i : indizes) {
                    if (t.angelegt() && i.tabelle().equals(t.name()) && "MEDIEN".equals(i.teil()) && i.bereit()) {
                        l.add(t.name());
                    }
                }
            }
        }
        return l;
    }

    /** Holt die Vorschaubilder der ersten Treffer, eines nach dem anderen, in einem Auftrag. */
    private void ladeBilder(int lauf) {
        Sitzung s = sitzung;
        Stand st = katalog;
        List<Zeile> ohne = new ArrayList<>();
        for (Zeile z : alle) {
            if (ohne.size() < BILDER_HOECHSTENS && !bilder.containsKey(z.schluessel())) {
                ohne.add(z);
            }
        }
        if (s == null || st == null || ohne.isEmpty()) {
            return;
        }
        bilderOffen++;
        s.auftrag("Suche: Vorschaubilder zu " + ohne.size() + " Treffern", a -> {
            for (Zeile z : ohne) {
                if (lauf != suchLauf) {
                    break;
                }
                Mediatabelle t = st.tabelle(z.treffer().tabelle());
                try {
                    Medium m = t == null ? null : BibliothekDienst.medium(a, t, z.treffer().mediumId());
                    BufferedImage b = m == null ? null : BibliothekModul.vorschauBild(a, t, m);
                    if (b != null) {
                        bilder.put(z.schluessel(), b);
                        SwingUtilities.invokeLater(liste::repaint);
                    }
                } catch (SQLException | java.io.IOException | RuntimeException x) {
                    // ein Treffer ohne Bild bleibt ohne Bild
                    Protokoll.info("Suche: kein Vorschaubild zu " + z.treffer().kennung() + " – "
                            + Protokoll.kurz(x));
                }
            }
            return null;
        }, o -> {
            bilderOffen--;
            liste.repaint();
        }, x -> {
            bilderOffen--;
            Protokoll.fehler("Suche: Vorschaubilder nicht geholt", x);
        });
    }

    // ------------------------------------------------------------------ öffnen

    /** Öffnet den gewählten Treffer im Betrachter, am Anfang. */
    void ansehen() {
        oeffne(gewaehlt, -1);
    }

    /**
     * Öffnet einen Treffer im Betrachter.
     *
     * @param marke Nummer der Marke des Treffers, an deren Stelle die Wiedergabe beginnt; {@code -1}: am Anfang
     */
    void oeffne(int zeile, int marke) {
        Sitzung s = sitzung;
        if (oeffner == null || s == null || s.geschlossen() || zeile < 0 || zeile >= gezeigt.size() || oeffnet) {
            return;
        }
        Zeile z = gezeigt.get(zeile);
        Mediatabelle t = katalog == null ? null : katalog.tabelle(z.treffer().tabelle());
        if (t == null) {
            return;
        }
        Long ab = marke >= 0 && marke < z.marken().size() ? Long.valueOf(z.marken().get(marke).abMs()) : null;
        waehle(zeile);
        oeffnet = true;
        schalter();
        s.auftrag("Suche: " + z.treffer().kennung() + " öffnen", a -> BibliothekDienst.medium(a, t,
                z.treffer().mediumId()), m -> {
                    oeffnet = false;
                    schalter();
                    if (m == null) {
                        melde("Das Medium gibt es nicht mehr.", true);
                    } else if (s == sitzung && oeffner != null) {
                        oeffner.oeffnen(t, m, ab);
                    }
                }, x -> {
                    oeffnet = false;
                    schalter();
                    melde(Protokoll.kurz(x), true);
                });
    }

    /** Zeigt den gewählten Treffer in der Bibliothek. */
    void zeigeInBibliothek() {
        if (zeiger != null && gewaehlt >= 0 && gewaehlt < gezeigt.size()) {
            Treffer t = gezeigt.get(gewaehlt).treffer();
            zeiger.zeige(t.tabelle(), t.mediumId());
        }
    }

    void waehle(int zeile) {
        gewaehlt = zeile >= 0 && zeile < gezeigt.size() ? zeile : -1;
        liste.zeigeGewaehlte();
        liste.repaint();
        schalter();
    }

    // ------------------------------------------------------------------ Pflege

    void pflege(String was) {
        Sitzung s = sitzung;
        if (beschaeftigt || s == null || s.geschlossen() || gesperrt()) {
            return;
        }
        List<String> wen = new ArrayList<>();
        String wahl = tabellen.gewaehlt();
        for (Mediatabelle t : katalog.tabellen()) {
            if (t.angelegt() && (ALLE.equals(wahl) || wahl == null || t.name().equals(wahl))) {
                wen.add(t.name());
            }
        }
        if (wen.isEmpty()) {
            return;
        }
        beschaeftigt = true;
        melde(was + ": " + String.join(", ", wen) + " …", false);
        schalter();
        long t0 = System.nanoTime();
        s.auftrag("Suche: " + was + " – " + String.join(", ", wen), a -> {
            for (String t : wen) {
                switch (was) {
                    case "Abgleichen":
                        SucheDienst.abgleichen(a, t);
                        break;
                    case "Optimieren":
                        SucheDienst.optimieren(a, t);
                        break;
                    default:
                        SucheDienst.neuAufbauen(a, t);
                        break;
                }
            }
            return null;
        }, o -> {
            beschaeftigt = false;
            melde(was + " fertig: " + String.join(", ", wen) + " · " + (System.nanoTime() - t0) / 1_000_000L + " ms",
                    false);
            aktualisieren();
        }, x -> {
            beschaeftigt = false;
            melde(Protokoll.kurz(x), true);
            aktualisieren();
        });
    }

    // ------------------------------------------------------------------ Anzeige

    private void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(fehler ? text : null);
    }

    /** Füllt die Pillen: eine je Mediatabelle mit der Zahl ihrer Treffer, und die Bereiche. */
    private void pillen() {
        Map<String, Integer> zahl = new LinkedHashMap<>();
        for (Zeile z : alle) {
            zahl.merge(z.treffer().tabelle(), 1, Integer::sum);
        }
        String vorher = tabellen.gewaehlt();
        List<Schalterleiste.Schalter> t = new ArrayList<>();
        t.add(new Schalterleiste.Schalter(ALLE, "Alle Mediatabellen", null, !gesucht ? -1 : alle.size()));
        if (katalog != null) {
            for (Mediatabelle m : katalog.tabellen()) {
                if (m.angelegt()) {
                    t.add(new Schalterleiste.Schalter(m.name(), m.titel() == null ? m.name() : m.titel(), null,
                            !gesucht ? -1 : zahl.getOrDefault(m.name(), 0)));
                }
            }
        }
        tabellen.setzen(t);
        boolean da = vorher != null && t.stream().anyMatch(x -> x.kennung().equals(vorher));
        tabellen.setzeAn(Set.of(da ? vorher : ALLE));

        String bereich = bereiche.gewaehlt();
        List<Schalterleiste.Schalter> b = new ArrayList<>();
        for (String[] x : BEREICHE) {
            b.add(new Schalterleiste.Schalter(x[0], x[1]));
        }
        Mediatabelle eine = katalog == null || ALLE.equals(tabellen.gewaehlt()) ? null
                : katalog.tabelle(tabellen.gewaehlt());
        if (eine != null) {
            for (Spalte sp : eine.spalten()) {
                if ("TEXT".equals(sp.art()) || "AUSWAHL".equals(sp.art())) {
                    String k = Suchausdruck.bereich(sp.name());
                    if (b.stream().noneMatch(x -> x.kennung().equals(k))) {
                        b.add(new Schalterleiste.Schalter(k, sp.titel() == null ? sp.name() : sp.titel()));
                    }
                }
            }
        }
        bereiche.setzen(b);
        boolean auch = bereich != null && b.stream().anyMatch(x -> x.kennung().equals(bereich));
        bereiche.setzeAn(Set.of(auch ? bereich : ALLE));
    }

    /** Zeigt die Treffer der gewählten Mediatabelle. */
    private void filtern() {
        String wahl = tabellen.gewaehlt();
        List<Zeile> l = new ArrayList<>();
        for (Zeile z : alle) {
            if (wahl == null || ALLE.equals(wahl) || wahl.equals(z.treffer().tabelle())) {
                l.add(z);
            }
        }
        gezeigt = List.copyOf(l);
        gewaehlt = gezeigt.isEmpty() ? -1 : Math.min(Math.max(gewaehlt, 0), gezeigt.size() - 1);
        zeigen();
    }

    private void zeigen() {
        if (sitzung == null) {
            unterzeile.setText("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
        } else if (!gelesen) {
            unterzeile.setText(sitzung.beschreibung());
        } else if (katalog == null) {
            unterzeile.setText(sitzung.beschreibung() + " · Katalog nicht lesbar, siehe Protokoll");
        } else if (!katalog.passt()) {
            unterzeile.setText("Das Schema hat die Version " + katalog.schemaVersion() + ", dieses Studio erwartet "
                    + Version.SCHEMA_ERWARTET + " – die Suche bleibt aus.");
        } else if (gesucht) {
            int stellen = 0;
            for (Zeile z : gezeigt) {
                stellen += z.marken().size();
            }
            String filter = filterText(letzterFilter);
            String wonach = letzte == null ? "Filter " + filter : "„" + letzte.eingabe() + "“" + (letzterBereich == null
                    ? "" : " im Bereich " + bereichText(letzterBereich)) + (filter.isEmpty() ? "" : " · Filter "
                    + filter);
            unterzeile.setText(sitzung.beschreibung() + " · " + wonach + ": " + gezeigt.size() + (gezeigt.size() == 1
                    ? " Medium" : " Medien") + (letzte == null ? "" : ", " + stellen + (stellen == 1 ? " Stelle"
                    : " Stellen")) + " · " + letzteMs + " ms" + (alle.size() >= MEDIEN_HOECHSTENS ? " · mehr als "
                    + MEDIEN_HOECHSTENS + " Treffer, gezeigt sind die " + (letzte == null ? "ersten" : "besten") : ""));
        } else {
            int n = durchsuchbar().size();
            unterzeile.setText(sitzung.beschreibung() + " · " + n + (n == 1 ? " Mediatabelle" : " Mediatabellen")
                    + " durchsuchbar");
        }
        unterzeile.setForeground(katalog != null && !katalog.passt() ? Look.fehler() : Look.leise());
        standfeld.repaint();
        standfeld.revalidate();
        liste.neu();
        schalter();
    }

    private String bereichText(String kennung) {
        for (Schalterleiste.Schalter x : bereiche.schalter()) {
            if (x.kennung().equals(kennung)) {
                return "„" + x.text() + "“";
            }
        }
        return kennung;
    }

    private void schalter() {
        boolean frei = !gesperrt() && !beschaeftigt && !laedtStand;
        suchen.setEnabled(frei && !sucht);
        boolean wahl = gewaehlt >= 0 && gewaehlt < gezeigt.size();
        ansehen.setEnabled(wahl && oeffner != null && !oeffnet);
        inBibliothek.setEnabled(wahl && zeiger != null);
        abgleichen.setEnabled(frei);
        optimieren.setEnabled(frei);
        neuAufbauen.setEnabled(frei);
        aktualisieren.setEnabled(sitzung != null && !beschaeftigt && !laedtStand);
    }

    static String zeit(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format("%d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        blatt.setLayout(new BorderLayout(0, 12));
        blatt.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));

        JPanel kopf = new JPanel();
        kopf.setOpaque(false);
        kopf.setLayout(new BoxLayout(kopf, BoxLayout.Y_AXIS));
        JPanel zeile = new JPanel(new BorderLayout(10, 0));
        zeile.setOpaque(false);
        zeile.add(suchfeld, BorderLayout.CENTER);
        JPanel rechtsVomFeld = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        rechtsVomFeld.setOpaque(false);
        suchen.setVariant(FButtonVariant.PRIMARY);
        rechtsVomFeld.add(suchen);
        rechtsVomFeld.add(Box.createHorizontalStrut(10));
        rechtsVomFeld.add(roh);
        rechtsVomFeld.add(rohText);
        zeile.add(rechtsVomFeld, BorderLayout.EAST);
        JPanel aktionen = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        aktionen.setOpaque(false);
        ansehen.setVariant(FButtonVariant.GHOST);
        inBibliothek.setVariant(FButtonVariant.GHOST);
        aktionen.add(ansehen);
        aktionen.add(inBibliothek);
        JPanel filterzeile = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        filterzeile.setOpaque(false);
        filterWeg.setVariant(FButtonVariant.GHOST);
        filterWeg.setVisible(false);
        filterzeile.add(filterText);
        for (Auswahlpille p : new Auswahlpille[] {artwahl, dauerwahl, groessewahl, formatwahl}) {
            filterzeile.add(p);
            p.beobachten(this::filterGeaendert);
        }
        filterzeile.add(filterWeg);
        filterWeg.addActionListener(e -> filterAufheben());
        artwahl.setToolTipText("Die Art des Mediums");
        dauerwahl.setToolTipText("Dauer einer Fassung, wie ORDX sie gelesen hat");
        groessewahl.setToolTipText("Bildgröße einer Fassung – auch hochkant");
        formatwahl.setToolTipText("Format einer Fassung, wie ORDX es nennt");
        filterText.setToolTipText("Filtert die Treffer; ohne Suchwort zeigt die Liste alle Medien, die passen."
                + " Dauer, Bildgröße und Format müssen an einer Fassung zusammen stimmen.");
        for (JComponent c : new JComponent[] {titel, unterzeile, zeile, tabellen, bereiche, filterzeile, aktionen}) {
            c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        }
        zeile.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        kopf.add(titel);
        kopf.add(Box.createVerticalStrut(4));
        kopf.add(unterzeile);
        kopf.add(Box.createVerticalStrut(14));
        kopf.add(zeile);
        kopf.add(Box.createVerticalStrut(10));
        kopf.add(tabellen);
        kopf.add(Box.createVerticalStrut(6));
        kopf.add(bereiche);
        kopf.add(Box.createVerticalStrut(6));
        kopf.add(filterzeile);
        kopf.add(Box.createVerticalStrut(10));
        kopf.add(aktionen);
        blatt.add(kopf, BorderLayout.NORTH);

        FScrollPane rollen = new FScrollPane(liste);
        rollen.getVerticalScrollBar().setUnitIncrement(24);
        blatt.add(rollen, BorderLayout.CENTER);

        JPanel rechts = new JPanel(new BorderLayout(0, 10));
        rechts.setOpaque(false);
        rechts.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 0));
        rechts.setPreferredSize(new Dimension(330, 200));
        rechts.add(standTitel, BorderLayout.NORTH);
        rechts.add(standfeld, BorderLayout.CENTER);
        JPanel pflege = new JPanel();
        pflege.setOpaque(false);
        pflege.setLayout(new BoxLayout(pflege, BoxLayout.Y_AXIS));
        JPanel p1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        p1.setOpaque(false);
        JPanel p2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        p2.setOpaque(false);
        for (FButton b : new FButton[] {abgleichen, optimieren, neuAufbauen, aktualisieren}) {
            b.setVariant(FButtonVariant.GHOST);
        }
        p1.add(abgleichen);
        p1.add(optimieren);
        p2.add(neuAufbauen);
        p2.add(aktualisieren);
        p1.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        p2.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        pflege.add(p1);
        pflege.add(Box.createVerticalStrut(8));
        pflege.add(p2);
        rechts.add(pflege, BorderLayout.SOUTH);
        blatt.add(rechts, BorderLayout.EAST);
        blatt.add(meldung, BorderLayout.SOUTH);

        suchfeld.addActionListener(e -> suche());
        suchen.addActionListener(e -> suche());
        roh.beiWechsel(() -> {
            rohText.setForeground(roh.an() ? Look.text() : Look.leise());
            bereiche.setEnabled(true);
        });
        tabellen.beobachten(() -> {
            String b = bereiche.gewaehlt();
            pillen();
            filtern();
            // eine eigene Spalte als Bereich gilt nur für ihre Mediatabelle: Wechselt sie, sucht die Zeile neu
            if (letzte != null && b != null && !b.equals(bereiche.gewaehlt())) {
                suche();
            }
        });
        bereiche.beobachten(() -> {
            if (letzte != null && !suchfeld.getText().trim().isEmpty()) {
                suche();
            }
        });
        filterpillen();
        ansehen.addActionListener(e -> ansehen());
        inBibliothek.addActionListener(e -> zeigeInBibliothek());
        abgleichen.addActionListener(e -> pflege("Abgleichen"));
        optimieren.addActionListener(e -> pflege("Optimieren"));
        neuAufbauen.addActionListener(e -> pflege("Neu aufbauen"));
        aktualisieren.addActionListener(e -> aktualisieren());
        abgleichen.setToolTipText("Führt nach, was noch aussteht – sonst geschieht das beim Commit");
        optimieren.setToolTipText("Räumt die Indizes auf");
        neuAufbauen.setToolTipText("Entfernt die Indizes und legt sie neu an");
        rohText.setToolTipText("Die Eingabe geht unverändert an Oracle Text, z. B. Hafen NEAR Lübeck");
        List<Schalterleiste.Schalter> b = new ArrayList<>();
        for (String[] x : BEREICHE) {
            b.add(new Schalterleiste.Schalter(x[0], x[1]));
        }
        bereiche.setzen(b);
        bereiche.setzeAn(Set.of(ALLE));
        tabellen.setzen(List.of(new Schalterleiste.Schalter(ALLE, "Alle Mediatabellen")));
        tabellen.setzeAn(Set.of(ALLE));
        faerben();
    }

    private void faerben() {
        blatt.setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(30f));
        titel.setForeground(Look.text());
        unterzeile.setFont(Look.schrift(FFontRole.BODY));
        meldung.setFont(Look.schrift(FFontRole.BODY));
        rohText.setFont(Look.schrift(FFontRole.BODY));
        rohText.setForeground(roh.an() ? Look.text() : Look.leise());
        filterText.setFont(Look.schrift(FFontRole.BODY));
        filterText.setForeground(Look.leise());
        standTitel.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 17f));
        standTitel.setForeground(Look.text());
        liste.repaint();
        standfeld.repaint();
    }

    /** Das Blatt des Moduls; folgt dem Thema. */
    private final class Blatt extends JPanel {

        private static final long serialVersionUID = 1L;
        private final transient FTheme.ThemeListener themaBeobachter = t -> {
            faerben();
            repaint();
        };

        Blatt() {
            setOpaque(true);
        }

        @Override
        public void addNotify() {
            super.addNotify();
            FTheme.getInstance().addThemeListener(themaBeobachter);
        }

        @Override
        public void removeNotify() {
            FTheme.getInstance().removeThemeListener(themaBeobachter);
            super.removeNotify();
        }
    }

    // ------------------------------------------------------------------ Stand der Indizes

    /** Der Stand der Indizes: je Mediatabelle zwei Zeilen. */
    final class Standfeld extends JComponent {

        private static final long serialVersionUID = 1L;

        /** Die Zeilen, wie sie gemalt werden (auch für die Prüfklassen). */
        List<String> zeilen() {
            List<String> l = new ArrayList<>();
            if (sitzung == null) {
                l.add("Nicht verbunden.");
                return l;
            }
            if (katalog == null || !katalog.passt()) {
                l.add(gelesen ? "Kein Stand lesbar." : "Noch nicht gelesen.");
                return l;
            }
            for (Mediatabelle t : katalog.tabellen()) {
                if (!t.angelegt()) {
                    continue;
                }
                l.add(t.name());
                int n = 0;
                for (Index i : indizes) {
                    if (i.tabelle().equals(t.name())) {
                        n++;
                        l.add("  " + ("MEDIEN".equals(i.teil()) ? "Medien" : "Marken") + ": " + (i.bereit() ? "bereit"
                                : "nicht bereit (" + i.zustand() + ")") + (i.ausstehend() > 0 ? " · " + i.ausstehend()
                                + " ausstehend" : "") + (i.fehler() > 0 ? " · " + i.fehler() + " Fehler" : ""));
                        if (i.fehler() > 0 && i.letzterFehler() != null) {
                            l.add("    " + i.letzterFehler().replaceAll("\\s+", " "));
                        }
                    }
                }
                if (n == 0) {
                    l.add("  kein Index – „Neu aufbauen“ legt ihn an");
                }
            }
            if (l.isEmpty()) {
                l.add("Keine Mediatabelle angelegt.");
            }
            return l;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Look.glatt(g2);
            Font f = Look.schrift(FFontRole.BODY);
            FontMetrics fm = g2.getFontMetrics(f);
            int y = fm.getAscent() + 2;
            for (String z : zeilen()) {
                boolean kopf = !z.startsWith(" ");
                boolean schlecht = z.contains("Fehler") || z.contains("nicht bereit") || z.contains("kein Index");
                g2.setFont(kopf ? f.deriveFont(Font.BOLD) : f);
                g2.setColor(schlecht ? Look.fehler() : kopf ? Look.text() : Look.leise());
                String s = z;
                FontMetrics m = g2.getFontMetrics();
                while (s.length() > 4 && m.stringWidth(s) > getWidth() - 4) {
                    s = s.substring(0, s.length() - 2);
                }
                g2.drawString(s.equals(z) ? z : s + "…", 0, y);
                y += fm.getHeight() + (kopf ? 2 : 1);
            }
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ Trefferliste

    /** Die Trefferliste: je Treffer ein Block, selbst gemalt, weil Ausschnitt und Marken umbrechen. */
    final class Liste extends JComponent implements Scrollable {

        private static final long serialVersionUID = 1L;
        private static final int RAND = 12;
        private static final int BILD_B = 112;
        private static final int BILD_H = 63;
        private static final int BALKEN = 70;

        /** Was von einem Treffer wo gemalt ist. */
        private final List<Rectangle> bloecke = new ArrayList<>();
        private final List<List<Rectangle>> markenflaechen = new ArrayList<>();
        private int ueberZeile = -1;
        private int ueberMarke = -1;
        private int gerechnetFuer = -1;

        Liste() {
            setOpaque(false);
            setFocusable(true);
            MouseAdapter maus = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    requestFocusInWindow();
                    int[] wo = wo(e.getX(), e.getY());
                    if (wo[0] < 0) {
                        return;
                    }
                    if (wo[1] >= 0) {
                        oeffne(wo[0], wo[1]);
                    } else {
                        waehle(wo[0]);
                        if (e.getClickCount() == 2) {
                            ansehen();
                        }
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    int[] wo = wo(e.getX(), e.getY());
                    if (wo[0] != ueberZeile || wo[1] != ueberMarke) {
                        ueberZeile = wo[0];
                        ueberMarke = wo[1];
                        setCursor(Cursor.getPredefinedCursor(wo[1] >= 0 ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                        setToolTipText(wo[1] >= 0 ? "Im Betrachter an dieser Stelle öffnen" : null);
                        repaint();
                    }
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    ueberZeile = -1;
                    ueberMarke = -1;
                    repaint();
                }
            };
            addMouseListener(maus);
            addMouseMotionListener(maus);
            taste(KeyEvent.VK_DOWN, "runter", () -> waehle(Math.min(gezeigt.size() - 1, gewaehlt + 1)));
            taste(KeyEvent.VK_UP, "hoch", () -> waehle(Math.max(0, gewaehlt - 1)));
            taste(KeyEvent.VK_ENTER, "ansehen", SucheModul.this::ansehen);
        }

        private void taste(int code, String name, Runnable r) {
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(code, 0), name);
            getActionMap().put(name, new AbstractAction() {
                private static final long serialVersionUID = 1L;

                @Override
                public void actionPerformed(ActionEvent e) {
                    r.run();
                }
            });
        }

        /** Neue Treffer: neu rechnen und nach oben. */
        void neu() {
            gerechnetFuer = -1;
            revalidate();
            repaint();
            if (getParent() instanceof javax.swing.JViewport v) {
                v.setViewPosition(new java.awt.Point(0, 0));
            }
        }

        void zeigeGewaehlte() {
            rechne(getWidth());
            if (gewaehlt >= 0 && gewaehlt < bloecke.size()) {
                scrollRectToVisible(bloecke.get(gewaehlt));
            }
        }

        /** Treffer und Marke unter einem Punkt; {@code -1}, wo keiner ist. */
        int[] wo(int x, int y) {
            rechne(getWidth());
            for (int i = 0; i < bloecke.size(); i++) {
                if (bloecke.get(i).contains(x, y)) {
                    List<Rectangle> m = markenflaechen.get(i);
                    for (int k = 0; k < m.size(); k++) {
                        if (m.get(k).contains(x, y)) {
                            return new int[] {i, k};
                        }
                    }
                    return new int[] {i, -1};
                }
            }
            return new int[] {-1, -1};
        }

        /** Die Fläche einer Marke (für die Prüfklassen). */
        Rectangle markenflaeche(int zeile, int marke) {
            rechne(getWidth());
            return markenflaechen.get(zeile).get(marke);
        }

        Rectangle block(int zeile) {
            rechne(getWidth());
            return bloecke.get(zeile);
        }

        private Font schrift() {
            return Look.schrift(FFontRole.BODY);
        }

        private int textbreite(int breite) {
            return Math.max(120, breite - 2 * RAND - BILD_B - 14 - BALKEN - 24);
        }

        /** Legt die Blöcke fest: Höhe je Treffer nach Ausschnitt und Marken. */
        private void rechne(int breite) {
            if (gerechnetFuer == breite && bloecke.size() == gezeigt.size()) {
                return;
            }
            gerechnetFuer = breite;
            bloecke.clear();
            markenflaechen.clear();
            FontMetrics fm = getFontMetrics(schrift());
            FontMetrics fett = getFontMetrics(schrift().deriveFont(Font.BOLD, 16f));
            int zh = fm.getHeight() + 2;
            int y = 0;
            int tx = RAND + BILD_B + 14;
            int tb = textbreite(breite);
            for (Zeile z : gezeigt) {
                int h = RAND + fett.getHeight() + 2 + zh;
                int zeilen = umbrich(z.treffer().ausschnitt(), fm, tb, 3).size();
                h += zeilen * zh + (zeilen > 0 ? 4 : 0);
                List<Rectangle> m = new ArrayList<>();
                int sichtbar = Math.min(MARKEN_JE_TREFFER, z.marken().size());
                for (int k = 0; k < sichtbar; k++) {
                    m.add(new Rectangle(tx, y + h, tb + BALKEN + 24, zh + 2));
                    h += zh + 2;
                }
                if (z.marken().size() > sichtbar) {
                    h += zh;
                }
                h = Math.max(h, RAND + BILD_H) + RAND;
                bloecke.add(new Rectangle(0, y, breite, h));
                markenflaechen.add(m);
                y += h;
            }
        }

        /** Ein Stück Text mit der Angabe, ob es ein gefundenes Wort ist. */
        private record Wort(String text, boolean gefunden) {
        }

        /** Bricht einen Ausschnitt in Zeilen um; die letzte endet mit „…“, wenn Text übrig bleibt. */
        private List<List<Wort>> umbrich(String ausschnitt, FontMetrics fm, int breite, int hoechstens) {
            List<List<Wort>> zeilen = new ArrayList<>();
            if (ausschnitt == null || ausschnitt.isEmpty()) {
                return zeilen;
            }
            List<Wort> worte = new ArrayList<>();
            List<String> stuecke = SucheDienst.stuecke(ausschnitt);
            for (int i = 0; i < stuecke.size(); i++) {
                for (String w : stuecke.get(i).split("(?<= )")) {
                    if (!w.isEmpty()) {
                        worte.add(new Wort(w, i % 2 == 1));
                    }
                }
            }
            List<Wort> zeile = new ArrayList<>();
            int x = 0;
            for (int i = 0; i < worte.size(); i++) {
                Wort w = worte.get(i);
                int b = fm.stringWidth(w.text());
                if (x + b > breite && !zeile.isEmpty()) {
                    if (zeilen.size() == hoechstens - 1) {
                        zeile.add(new Wort("…", false));
                        zeilen.add(zeile);
                        return zeilen;
                    }
                    zeilen.add(zeile);
                    zeile = new ArrayList<>();
                    x = 0;
                }
                zeile.add(w);
                x += b;
            }
            if (!zeile.isEmpty()) {
                zeilen.add(zeile);
            }
            return zeilen;
        }

        private String gekuerzt(String s, FontMetrics fm, int breite) {
            if (s == null) {
                return "";
            }
            if (fm.stringWidth(s) <= breite) {
                return s;
            }
            String t = s;
            while (t.length() > 2 && fm.stringWidth(t + "…") > breite) {
                t = t.substring(0, t.length() - 1);
            }
            return t + "…";
        }

        @Override
        public Dimension getPreferredSize() {
            int b = getParent() == null ? 800 : Math.max(300, getParent().getWidth());
            rechne(b);
            int h = bloecke.isEmpty() ? 200 : bloecke.get(bloecke.size() - 1).y + bloecke.get(bloecke.size() - 1).height;
            return new Dimension(b, h);
        }

        /** Was die Liste sagt, solange sie nichts zu zeigen hat. */
        String leer() {
            return sitzung == null ? "Nicht verbunden."
                    : sucht ? "Suche läuft …"
                    : !gesucht ? "Ein Wort oder mehrere eingeben und Enter drücken. Anführungszeichen halten"
                    + " eine Wortfolge zusammen, ein Minus vor einem Wort schließt es aus. Ein Filter allein zeigt"
                    + " alle Medien, die passen."
                    : "Nichts gefunden" + (alle.isEmpty() ? "." : " in dieser Mediatabelle.");
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            Look.glatt(g2);
            Font f = schrift();
            FontMetrics fm = g2.getFontMetrics(f);
            if (gezeigt.isEmpty()) {
                g2.setFont(f);
                g2.setColor(Look.leise());
                g2.drawString(gekuerzt(leer(), fm, getWidth() - 2 * RAND), RAND, RAND + fm.getAscent());
                g2.dispose();
                return;
            }
            rechne(getWidth());
            Font fett = f.deriveFont(Font.BOLD, 16f);
            FontMetrics fmFett = g2.getFontMetrics(fett);
            int zh = fm.getHeight() + 2;
            int tx = RAND + BILD_B + 14;
            int tb = textbreite(getWidth());
            Rectangle sicht = g.getClipBounds();
            for (int i = 0; i < gezeigt.size() && i < bloecke.size(); i++) {
                Rectangle r = bloecke.get(i);
                if (sicht != null && !r.intersects(sicht)) {
                    continue;
                }
                Zeile z = gezeigt.get(i);
                Treffer t = z.treffer();
                if (i == gewaehlt) {
                    g2.setColor(Look.alpha(Look.primaer(), 38));
                    g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 12, 12);
                    g2.setColor(Look.primaer());
                    g2.fillRoundRect(r.x + 2, r.y + 8, 3, r.height - 16, 3, 3);
                } else if (i == ueberZeile) {
                    g2.setColor(Look.alpha(Look.text(), 12));
                    g2.fillRoundRect(r.x + 2, r.y + 2, r.width - 4, r.height - 4, 12, 12);
                }
                g2.setColor(Look.haarlinie());
                g2.drawLine(r.x + RAND, r.y + r.height - 1, r.x + r.width - RAND, r.y + r.height - 1);

                // Vorschaubild
                int bx = r.x + RAND;
                int by = r.y + RAND;
                BufferedImage b = bilder.get(z.schluessel());
                g2.setColor(Look.flaeche());
                g2.fillRoundRect(bx, by, BILD_B, BILD_H, 8, 8);
                if (b != null) {
                    double k = Math.min((double) BILD_B / b.getWidth(), (double) BILD_H / b.getHeight());
                    int w = (int) Math.round(b.getWidth() * k);
                    int h = (int) Math.round(b.getHeight() * k);
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                            java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g2.drawImage(b, bx + (BILD_B - w) / 2, by + (BILD_H - h) / 2, w, h, null);
                } else {
                    g2.setFont(f);
                    g2.setColor(Look.leise());
                    String art = t.art() == null ? "" : t.art().charAt(0) + t.art().substring(1).toLowerCase();
                    g2.drawString(art, bx + (BILD_B - fm.stringWidth(art)) / 2, by + (BILD_H + fm.getAscent()) / 2 - 2);
                }
                g2.setColor(Look.rand());
                g2.drawRoundRect(bx, by, BILD_B, BILD_H, 8, 8);

                // Titel und Zeile darunter
                int y = r.y + RAND + fmFett.getAscent();
                g2.setFont(fett);
                g2.setColor(Look.text());
                g2.drawString(gekuerzt(t.titel() == null ? t.kennung() : t.titel(), fmFett, tb), tx, y);
                y += fmFett.getDescent() + 2 + fm.getAscent();
                g2.setFont(f);
                g2.setColor(Look.leise());
                // Kennung, Mediatabelle, Art – und was ORDX über die Hauptfassung weiß (seit E3)
                g2.drawString(gekuerzt(t.kennung() + " · " + t.tabelle() + (t.art() == null ? "" : " · " + t.art())
                        + (z.merkmale() == null || z.merkmale().isEmpty() ? "" : " · " + z.merkmale()), fm, tb), tx, y);

                // Bewertung – ein Treffer nur des Filters hat keine
                if (t.bewertung() > 0) {
                    int px = r.x + r.width - RAND - BALKEN;
                    int py = r.y + RAND + 6;
                    g2.setColor(Look.alpha(Look.text(), 28));
                    g2.fillRoundRect(px, py, BALKEN, 6, 6, 6);
                    g2.setColor(t.bewertung() >= 50 ? Look.ok() : t.bewertung() >= 25 ? Look.gold() : Look.leise());
                    g2.fillRoundRect(px, py, Math.max(4, BALKEN * Math.min(100, t.bewertung()) / 100), 6, 6, 6);
                    g2.setColor(Look.leise());
                    String zahl = String.valueOf(t.bewertung());
                    g2.drawString(zahl, px + BALKEN - fm.stringWidth(zahl), py + 8 + fm.getAscent());
                }

                // Ausschnitt
                y += fm.getDescent() + 4;
                for (List<Wort> zeile : umbrich(t.ausschnitt(), fm, tb, 3)) {
                    int x = tx;
                    y += fm.getAscent();
                    for (Wort w : zeile) {
                        int breite = fm.stringWidth(w.text());
                        if (w.gefunden()) {
                            g2.setColor(Look.alpha(Look.gold(), 70));
                            g2.fillRoundRect(x - 1, y - fm.getAscent() + 1, fm.stringWidth(w.text().trim()) + 2,
                                    fm.getAscent() + fm.getDescent() - 1, 5, 5);
                            g2.setColor(Look.text());
                        } else {
                            g2.setColor(Look.text());
                        }
                        g2.drawString(w.text(), x, y);
                        x += breite;
                    }
                    y += zh - fm.getAscent();
                }

                // Marken
                List<Rectangle> flaechen = markenflaechen.get(i);
                for (int k = 0; k < flaechen.size(); k++) {
                    Rectangle m = flaechen.get(k);
                    Markentreffer marke = z.marken().get(k);
                    boolean ueber = i == ueberZeile && k == ueberMarke;
                    if (ueber) {
                        g2.setColor(Look.alpha(Look.akzent(), 46));
                        g2.fillRoundRect(m.x - 6, m.y, m.width + 6, m.height, 8, 8);
                    }
                    int my = m.y + (m.height + fm.getAscent() - fm.getDescent()) / 2;
                    String stelle = zeit(marke.abMs());
                    g2.setFont(Look.mono(f.getSize2D()));
                    g2.setColor(Look.gold());
                    g2.drawString(stelle, m.x, my);
                    int nach = m.x + 58;
                    g2.setFont(f);
                    g2.setColor(Look.leise());
                    String art = "KAPITEL".equals(marke.art()) ? "Kapitel" : "gesprochen";
                    g2.drawString(art, nach, my);
                    nach += fm.stringWidth("gesprochen") + 12;
                    g2.setColor(ueber ? Look.text() : Look.alpha(Look.text(), 210));
                    g2.drawString(gekuerzt(marke.text(), fm, m.x + m.width - nach), nach, my);
                }
                if (z.marken().size() > flaechen.size()) {
                    int my = (flaechen.isEmpty() ? y : flaechen.get(flaechen.size() - 1).y
                            + flaechen.get(flaechen.size() - 1).height) + fm.getAscent() + 1;
                    g2.setFont(f);
                    g2.setColor(Look.leise());
                    g2.drawString("und " + (z.marken().size() - flaechen.size()) + " weitere Stellen – „Ansehen“ zeigt"
                            + " alle Marken im Betrachter", tx, my);
                }
            }
            g2.dispose();
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle sicht, int richtung, int wohin) {
            return 28;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle sicht, int richtung, int wohin) {
            return Math.max(28, sicht.height - 56);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /** Für die Prüfklassen: die Kennungen der gezeigten Treffer. */
    List<String> kennungen() {
        List<String> l = new ArrayList<>();
        for (Zeile z : gezeigt) {
            l.add(z.treffer().kennung());
        }
        return Collections.unmodifiableList(l);
    }
}
