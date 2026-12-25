package com.dan.mediadbstudio.dashboard;

import com.dan.fbarchart.DefaultFBarChartModel;
import com.dan.fbarchart.FBarChart;
import com.dan.fbarchart.FBarChartDataset;
import com.dan.fbarchart.FBarChartLegend;
import com.dan.flinechart.DefaultFLineChartModel;
import com.dan.flinechart.FLineChart;
import com.dan.flinechart.FLineChartSeries;
import com.dan.fpiechart.DefaultFPieChartModel;
import com.dan.fpiechart.FPieChart;
import com.dan.fpiechart.FPieChartSlice;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Artzahl;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Formatzahl;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Tabelle;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Zuwachs;
import com.dan.mediadbstudio.eigenschaften.Eigenschaften;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Reiter „Bestand“: was in den Mediatabellen liegt – nach Art und Mediatabelle, Speicherart und Format, und wie es
 * gewachsen ist. Ein Klick auf einen Balken oder ein Format öffnet die Suche mit diesem Filter, eine Speicherart das
 * Umlagern, eine Mediatabelle die Bibliothek.
 */
final class BestandAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    /** So viele Punkte zeigt der Verlauf höchstens. */
    static final int VERLAUF = 31;

    private final transient DashboardModul.Ziele ziele;
    private final Kennzahl tabellen = new Kennzahl(Glyphe.TABELLEN, "Mediatabellen");
    private final Kennzahl medien = new Kennzahl(Glyphe.ARCHIV, "Medien");
    private final Kennzahl fassungen = new Kennzahl(Glyphe.BAUM, "Fassungen");
    private final Kennzahl marken = new Kennzahl(Glyphe.DETAIL, "Marken");
    private final Kennzahl laufzeit = new Kennzahl(Glyphe.BETRACHTER, "Laufzeit");
    private final Kennzahl inhalte = new Kennzahl(Glyphe.DASHBOARD, "Größe");
    private final FBarChart arten = new FBarChart();
    private final FBarChartLegend legende = new FBarChartLegend();
    private final Abteil artenAbteil;
    private final FPieChart ring = new FPieChart();
    private final Querbalken speicher = new Querbalken();
    private final Tafel<Tabelle> tafel;
    private final Tafel<Formatzahl> formate;
    private final FLineChart linie = new FLineChart();
    private final Textzeile verlaufSatz = satz(" ");
    private transient Stand stand;
    private transient List<String> rubriken = List.of();
    private transient List<Tabelle> reihen = List.of();
    private transient List<String> segmente = List.of();
    private transient List<Punkt> verlauf = List.of();
    /** Die Auswahl im Diagramm wird nach dem Sprung zurückgenommen; das soll nicht noch einmal springen. */
    private boolean still;

    BestandAnsicht(DashboardModul.Ziele ziele, Runnable zumSpeicher) {
        this.ziele = ziele;
        tabellen.setzeKurztitel("Tabellen");
        karte(tabellen, "Modul „Mediatabellen“ öffnen", () -> ziele.modul("tabellen"));
        karte(medien, "Die Bibliothek öffnen", () -> ziele.bibliothek(erste(), null));
        karte(fassungen, "Abgleich › Umlagern: alle Fassungen", () -> ziele.umlagern(erste(), null));
        karte(marken, null, null);
        karte(laufzeit, null, null);
        karte(inhalte, "Reiter „Speicher“ öffnen", zumSpeicher);

        arten.setPreferredSize(new Dimension(300, 236));
        arten.setToolTipText("Klick auf einen Balken: die Suche mit dieser Art in dieser Mediatabelle; daneben: in allen");
        arten.addFBarChartListener((c, reihe, rubrik) -> balkenGewaehlt(rubrik, reihe));
        legende.setPreferredSize(new Dimension(300, 36));
        JPanel links = new JPanel(new BorderLayout());
        links.setOpaque(false);
        links.add(arten, BorderLayout.CENTER);
        links.add(legende, BorderLayout.SOUTH);
        artenAbteil = abteil("Medien je Art", links);

        ring.setPreferredSize(new Dimension(200, 236));
        ring.setShowSliceLabels(false);
        ring.setToolTipText("Klick auf ein Segment: Abgleich › Umlagern mit dieser Speicherart");
        ring.addFPieChartListener((c, i) -> segmentGewaehlt(i));
        speicher.mitPunkt(true);
        speicher.leertext("Keine Fassungen");
        speicher.beiKlick(z -> ziele.umlagern(tabelleMit(z.schluessel()), z.schluessel()));
        JPanel rechts = new JPanel(new BorderLayout(8, 0));
        rechts.setOpaque(false);
        rechts.add(ring, BorderLayout.WEST);
        rechts.add(speicher, BorderLayout.CENTER);
        zeile(new Paar(artenAbteil, abteil("Fassungen je Speicherart", rechts), 0.5));

        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Tabelle>("Mediatabelle", 170, Tabelle::name).punkt(t -> t.angelegt() ? Farben.tabelle(
                        stelle(t)) : Look.leise()),
                new Tafel.Spalte<Tabelle>("Titel", 220, Tabelle::titel),
                new Tafel.Spalte<Tabelle>("Medien", 80, t -> t.angelegt() ? Zahlen.zahl(t.medien()) : "Entwurf").zahl(
                        Tabelle::medien),
                new Tafel.Spalte<Tabelle>("mit Textdatei", 110, t -> t.angelegt() ? Zahlen.zahl(t.mitText()) : null)
                        .zahl(Tabelle::mitText),
                new Tafel.Spalte<Tabelle>("Fassungen", 90, t -> t.angelegt() ? Zahlen.zahl(t.fassungen()) : null).zahl(
                        Tabelle::fassungen),
                new Tafel.Spalte<Tabelle>("Marken", 80, t -> t.angelegt() ? Zahlen.zahl(t.marken()) : null).zahl(
                        Tabelle::marken),
                new Tafel.Spalte<Tabelle>("Größe", 90, t -> t.bytes() == 0 ? null : Zahlen.groesse(t.bytes())).zahl(
                        Tabelle::bytes),
                new Tafel.Spalte<Tabelle>("zuletzt angelegt", 130, t -> t.zuletzt() == null ? null : Zahlen.zeit(
                        t.zuletzt())).folge(t -> t.zuletzt() == null ? 0L : t.zuletzt().toLocalDate().toEpochDay()
                                * 86_400L + t.zuletzt().toLocalTime().toSecondOfDay())));
        tafel.setToolTipText("Doppelklick: die Mediatabelle in der Bibliothek zeigen; ein Entwurf öffnet"
                + " „Mediatabellen“");
        tafel.beiDoppelklick(t -> {
            if (t.angelegt()) {
                ziele.bibliothek(t.name(), null);
            } else {
                ziele.modul("tabellen");
            }
        });
        zeile(abteil("Mediatabellen", tafel));

        formate = new Tafel<>(List.of(
                new Tafel.Spalte<Formatzahl>("Format", 100, f -> f.format() == null ? "nicht gelesen" : f.format()),
                new Tafel.Spalte<Formatzahl>("Art", 90, f -> f.art() == null ? null : Eigenschaften.artText(f.art())),
                new Tafel.Spalte<Formatzahl>("Mediatabelle", 130, Formatzahl::tabelle),
                new Tafel.Spalte<Formatzahl>("Fassungen", 84, f -> Zahlen.zahl(f.fassungen())).zahl(
                        Formatzahl::fassungen),
                new Tafel.Spalte<Formatzahl>("Größe", 84, f -> f.bytes() == 0 ? null : Zahlen.groesse(f.bytes())).zahl(
                        Formatzahl::bytes),
                new Tafel.Spalte<Formatzahl>("Anteil", 70, f -> Zahlen.anteil(f.bytes(), stand == null ? 0
                        : stand.bytes())).zahl(Formatzahl::bytes)));
        formate.setToolTipText("Was ORDX als Format nennt; Anteil an der Größe aller Fassungen. Doppelklick: die Suche"
                + " mit diesem Format");
        formate.beiDoppelklick(f -> {
            if (f.format() == null) {
                ziele.bibliothek(f.tabelle(), null);
            } else {
                ziele.suche(f.tabelle(), null, f.format());
            }
        });
        linie.setPreferredSize(new Dimension(300, 200));
        JPanel verlaufTeil = new JPanel(new BorderLayout(0, 4));
        verlaufTeil.setOpaque(false);
        verlaufTeil.add(verlaufSatz, BorderLayout.NORTH);
        verlaufTeil.add(linie, BorderLayout.CENTER);
        zeile(new Paar(abteil("Formate", formate), abteil("Wie der Bestand wuchs", verlaufTeil), 0.5));
        leeren();
    }

    /** Die erste angelegte Mediatabelle, für Sprünge, die keine nennen; {@code null} ohne. */
    private String erste() {
        return stand == null || stand.angelegte().isEmpty() ? null : stand.angelegte().get(0).name();
    }

    private int stelle(Tabelle t) {
        return stand == null ? 0 : stand.stelle(t.name());
    }

    /** Die Mediatabelle mit den meisten Fassungen dieser Speicherart. */
    private String tabelleMit(String speicherart) {
        String beste = null;
        long meiste = 0;
        for (Tabelle t : stand == null ? List.<Tabelle>of() : stand.angelegte()) {
            long n = stand.speicherarten().stream().filter(s -> s.tabelle().equals(t.name()) && s.speicherart().equals(
                    speicherart)).mapToLong(DashboardDienst.Speicherzahl::fassungen).sum();
            if (n > meiste) {
                meiste = n;
                beste = t.name();
            }
        }
        return beste;
    }

    private void balkenGewaehlt(int rubrik, int reihe) {
        if (still || rubrik < 0 || rubrik >= rubriken.size()) {
            return;
        }
        ziele.suche(reihe >= 0 && reihe < reihen.size() ? reihen.get(reihe).name() : null, rubriken.get(rubrik), null);
        SwingUtilities.invokeLater(() -> zuruecknehmen(() -> arten.setSelectedCategory(-1)));
    }

    private void segmentGewaehlt(int i) {
        if (still || i < 0 || i >= segmente.size()) {
            return;
        }
        ziele.umlagern(tabelleMit(segmente.get(i)), segmente.get(i));
        SwingUtilities.invokeLater(() -> zuruecknehmen(() -> ring.setSelectedIndex(-1)));
    }

    private void zuruecknehmen(Runnable r) {
        still = true;
        try {
            r.run();
        } finally {
            still = false;
        }
    }

    @Override
    void faerben() {
        super.faerben();
        Diagramme.faerben(arten);
        Diagramme.faerben(legende);
        Diagramme.faerben(ring);
        Diagramme.faerben(linie);
        tabellen.setzeAkzent(Look.gold());
        inhalte.setzeAkzent(Look.gold());
        if (stand != null) {
            diagramme();    // die Farben der Reihen kommen zum Teil aus dem Thema
            verlaufZeigen();
        }
    }

    void leeren() {
        stand = null;
        rubriken = List.of();
        reihen = List.of();
        segmente = List.of();
        verlauf = List.of();
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        arten.setModel(new DefaultFBarChartModel("", new String[0]));
        legende.setModel(new DefaultFBarChartModel("", new String[0]));
        legende.setVisible(false);
        ring.setModel(new DefaultFPieChartModel(""));
        speicher.setzen(List.of());
        tafel.setzen(List.of());
        hoehe(tafel, 1, 8);
        formate.setzen(List.of());
        hoehe(formate, 1, 8);
        verlaufSatz.setText(" ");
        linie.setVisible(false);
    }

    void setzen(Stand s) {
        stand = s;
        List<Tabelle> da = s.angelegte();
        long entwuerfe = s.tabellen().size() - da.size();
        tabellen.setzeWert(da.size());
        tabellen.setzeUntertitel(entwuerfe == 0 ? "kein Entwurf" : "dazu " + Zahlen.mit(entwuerfe, "Entwurf", "Entwürfe"));
        medien.setzeWert(s.medien());
        medien.setzeUntertitel(artenText(s));
        fassungen.setzeWert(s.fassungen());
        fassungen.setzeUntertitel(s.medien() == 0 ? "keine" : String.format(java.util.Locale.GERMANY, "%.1f je Medium",
                (double) s.fassungen() / s.medien()));
        marken.setzeWert(s.marken());
        marken.setzeUntertitel("Kapitel und gesprochener Text");
        laufzeit.setzeText(s.laufzeitMs() == 0 ? "–" : Zahlen.laufzeit(s.laufzeitMs()));
        laufzeit.setzeUntertitel("Filme und Töne zusammen");
        inhalte.setzeText(Zahlen.groesse(s.bytes()));
        long ohne = DashboardDienst.SPEICHERARTEN.stream().mapToLong(s::ohneGroesse).sum();
        inhalte.setzeUntertitel(ohne == 0 ? "alle Fassungen" : Zahlen.mit(ohne, "Fassung", "Fassungen")
                + " ohne Größe");
        diagramme();
        tafel.setzen(s.tabellen());
        hoehe(tafel, s.tabellen().size(), 8);
        formate.setzen(s.formate());
        hoehe(formate, s.formate().size(), 8);
        verlaufZeigen();
        neuOrdnen();
    }

    /** „40 Filme“, „12 Bilder, 3 Töne“ – die Arten, die es gibt. */
    static String artenText(Stand s) {
        List<String> l = new ArrayList<>();
        for (String a : DashboardDienst.ARTEN) {
            long n = s.medien(null, a);
            if (n > 0) {
                l.add(Zahlen.zahl(n) + " " + (n == 1 ? DashboardDienst.artText(a) : DashboardDienst.artMehrzahl(a)));
            }
        }
        return l.isEmpty() ? "noch keine Medien" : String.join(", ", l);
    }

    private void diagramme() {
        Stand s = stand;
        rubriken = DashboardDienst.ARTEN.stream().filter(a -> s.medien(null, a) > 0).toList();
        reihen = s.angelegte().stream().filter(t -> t.medien() > 0).toList();
        String[] namen = rubriken.stream().map(DashboardDienst::artMehrzahl).toArray(String[]::new);
        DefaultFBarChartModel m = new DefaultFBarChartModel("Medien je Art", namen);
        for (Tabelle t : reihen) {
            double[] w = new double[namen.length];
            for (int i = 0; i < w.length; i++) {
                w[i] = s.medien(t.name(), rubriken.get(i));
            }
            m.addDataset(new FBarChartDataset(t.name(), Farben.tabelle(s.stelle(t.name())), w));
        }
        arten.setModel(m);
        arten.finishAnimation();
        legende.setModel(m);
        // eine Reihe braucht keine Legende: Dann nennt die Überschrift die Mediatabelle
        legende.setVisible(reihen.size() > 1);
        artenAbteil.ueberschrift(reihen.size() == 1 ? "Medien je Art · " + reihen.get(0).name()
                : "Medien je Art und Mediatabelle");

        List<String> seg = new ArrayList<>();
        List<Querbalken.Zeile> z = new ArrayList<>();
        DefaultFPieChartModel p = new DefaultFPieChartModel("Fassungen je Speicherart");
        for (String a : DashboardDienst.SPEICHERARTEN) {
            long n = s.fassungen(a);
            if (n > 0) {
                seg.add(a);
                p.addSlice(new FPieChartSlice(DashboardDienst.speicherText(a), n, Farben.speicherart(a)));
                long b = s.bytes(a);
                z.add(new Querbalken.Zeile(a, DashboardDienst.speicherText(a), null, n, 0, Zahlen.zahl(n) + (b == 0 ? ""
                        : " · " + Zahlen.groesse(b)), Farben.speicherart(a), Zahlen.prozent(n, s.fassungen())
                                + " der Fassungen · Klick: Abgleich › Umlagern"));
            }
        }
        segmente = seg;
        ring.setModel(p);
        ring.finishAnimation();
        speicher.setzen(z);
    }

    // ------------------------------------------------------------------ Verlauf

    /** Ein Punkt des Verlaufs: am Ende dieses Zeitraums lagen so viele der heutigen Medien da. */
    record Punkt(LocalDate ende, String name, long medien) {
    }

    /**
     * Der Verlauf vom Zeitraum vor dem ersten Medium bis heute, je nach Spanne in Tagen, Wochen, Monaten oder Jahren,
     * höchstens die letzten {@value #VERLAUF} Punkte.
     */
    static List<Punkt> verlauf(List<Zuwachs> zuwachs, LocalDate heute) {
        List<Zuwachs> z = zuwachs.stream().filter(x -> x.medien() > 0).toList();
        if (z.isEmpty()) {
            return List.of();
        }
        LocalDate erster = z.stream().map(Zuwachs::tag).min(LocalDate::compareTo).orElse(heute);
        LocalDate letzter = z.stream().map(Zuwachs::tag).max(LocalDate::compareTo).orElse(heute);
        LocalDate bis = letzter.isAfter(heute) ? letzter : heute;
        long tage = ChronoUnit.DAYS.between(erster, bis);
        ChronoUnit schritt = tage <= 28 ? ChronoUnit.DAYS : tage <= 200 ? ChronoUnit.WEEKS : tage <= 900
                ? ChronoUnit.MONTHS : ChronoUnit.YEARS;
        List<Punkt> l = new ArrayList<>();
        LocalDate ende = ende(erster.minus(1, schritt), schritt);
        while (true) {
            LocalDate e = ende;
            l.add(new Punkt(e, name(e, schritt), z.stream().filter(x -> !x.tag().isAfter(e)).mapToLong(Zuwachs::medien)
                    .sum()));
            if (!e.isBefore(bis)) {
                break;
            }
            ende = ende(e.plusDays(1), schritt);
        }
        return List.copyOf(l.size() > VERLAUF ? l.subList(l.size() - VERLAUF, l.size()) : l);
    }

    /** Der letzte Tag des Zeitraums, in dem {@code t} liegt. */
    private static LocalDate ende(LocalDate t, ChronoUnit schritt) {
        switch (schritt) {
            case WEEKS:
                return t.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            case MONTHS:
                return t.with(TemporalAdjusters.lastDayOfMonth());
            case YEARS:
                return t.with(TemporalAdjusters.lastDayOfYear());
            default:
                return t;
        }
    }

    private static String name(LocalDate ende, ChronoUnit schritt) {
        switch (schritt) {
            case WEEKS:
                return "KW " + ende.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
            case MONTHS:
                return ende.format(DateTimeFormatter.ofPattern("MM.yy"));
            case YEARS:
                return Integer.toString(ende.getYear());
            default:
                return ende.format(DateTimeFormatter.ofPattern("dd.MM."));
        }
    }

    private void verlaufZeigen() {
        verlauf = verlauf(stand.zuwachs(), stand.gelesenUm().toLocalDate());
        if (verlauf.isEmpty()) {
            verlaufSatz.setText("Noch keine Medien.");
            linie.setVisible(false);
            return;
        }
        Zuwachs l = null;
        long amTag = 0;
        for (Zuwachs z : stand.zuwachs()) {
            if (z.medien() > 0) {
                amTag = l != null && l.tag().equals(z.tag()) ? amTag + z.medien() : z.medien();
                l = z;
            }
        }
        verlaufSatz.setText("Zuletzt am " + l.tag().format(Zahlen.TAG) + ": " + Zahlen.mit(amTag, "Medium", "Medien")
                + ". Gezählt ist, was es heute noch gibt.");
        String[] namen = verlauf.stream().map(Punkt::name).toArray(String[]::new);
        double[] werte = verlauf.stream().mapToDouble(Punkt::medien).toArray();
        double max = verlauf.get(verlauf.size() - 1).medien();
        DefaultFLineChartModel m = Diagramme.linie("Medien", namen, max);
        m.addSeries(new FLineChartSeries("Medien", Look.primaer(), werte));
        linie.setModel(m);
        linie.setToolTipText("Wie viele der heutigen Medien an diesem Tag schon da waren, nach „angelegt am“");
        linie.setVisible(true);
    }

    // ------------------------------------------------------------------ Prüfklassen

    Kennzahl kennzahl(String ueberschrift) {
        return kennzahlen().stream().filter(k -> k.ueberschrift().equals(ueberschrift)).findFirst().orElse(null);
    }

    List<String> rubriken() {
        return rubriken;
    }

    List<Tabelle> reihen() {
        return reihen;
    }

    String artenTitel() {
        return artenAbteil.ueberschrift();
    }

    boolean mitLegende() {
        return legende.isVisible();
    }

    /** Wie ein Klick auf einen Balken ({@code reihe} ab 0) oder neben die Balken einer Rubrik (-1). */
    void balkenWaehlen(int rubrik, int reihe) {
        balkenGewaehlt(rubrik, reihe);
    }

    void segmentWaehlen(int i) {
        segmentGewaehlt(i);
    }

    Querbalken speicher() {
        return speicher;
    }

    Tafel<Tabelle> tafel() {
        return tafel;
    }

    Tafel<Formatzahl> formate() {
        return formate;
    }

    String verlaufText() {
        return verlaufSatz.getText();
    }

    List<Punkt> verlauf() {
        return verlauf;
    }

    List<Artzahl> arten() {
        return stand == null ? List.of() : stand.arten();
    }
}
