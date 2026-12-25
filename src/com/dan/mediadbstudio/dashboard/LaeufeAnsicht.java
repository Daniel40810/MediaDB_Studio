package com.dan.mediadbstudio.dashboard;

import com.dan.fbarchart.DefaultFBarChartModel;
import com.dan.fbarchart.FBarChart;
import com.dan.fbarchart.FBarChartDataset;
import com.dan.fbarchart.FBarChartLegend;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Lauf;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Laufzeile;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Laufzeilen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.function.Consumer;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Reiter „Läufe“: was geladen, abgeglichen und umgelagert wurde, aus den drei Protokollen der Datenbank. Oben, wie
 * viele Läufe es je Tag gab, darunter alle Läufe und zum gewählten, was er getan hat. Die Befunde eines Abgleichs
 * hält die Datenbank nur vom letzten je Quelle; bei einem älteren stehen die Zahlen da, nicht die Zeilen.
 */
final class LaeufeAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;
    /** So viele Tage mit Läufen zeigt der Verlauf höchstens, die jüngsten. */
    static final int TAGE = 14;
    /** Sechs Spalten brauchen Platz: Erst ab dieser Breite steht der gewählte Lauf neben der Tabelle. */
    private static final int NEBENEINANDER = 1160;
    /** Die Reihen des Verlaufs; einzeln Umgelagertes zählt zum Umlagern. */
    static final List<String> REIHEN = List.of(DashboardDienst.LADEN, DashboardDienst.ABGLEICH, DashboardDienst.UMLAGERN);

    private final transient DashboardModul.Ziele ziele;
    private final Kennzahl letzter = new Kennzahl(Glyphe.PROTOKOLL, "Letzter Lauf");
    private final Kennzahl laden = new Kennzahl(Glyphe.LADEN, "Ladeläufe");
    private final Kennzahl abgleich = new Kennzahl(Glyphe.AKTUALISIEREN, "Abgleiche");
    private final Kennzahl umlagern = new Kennzahl(Glyphe.BAUM, "Umgelagert");
    private final Kennzahl fehler = new Kennzahl(Glyphe.DETAIL, "Mit Fehlern");
    private final FBarChart tage = new FBarChart();
    private final FBarChartLegend legende = new FBarChartLegend();
    private final Textzeile tageSatz = satz(" ");
    private final Tafel<Lauf> tafel;
    private final Abteil laeufeAbteil;
    private final Textzeile laufSatz = satz(" ");
    private final Textzeile laufHinweis = satz(" ");
    private final Querbalken ergebnisse = new Querbalken();
    private final Verweis oeffnen = new Verweis(" ");
    private final Tafel<Laufzeile> zeilen;
    private final Textzeile zeilenSatz = satz(" ");
    private transient Stand stand;
    private transient Lauf gewaehlt;
    private transient Consumer<Lauf> beiLauf = l -> { };
    private transient List<LocalDate> rubriken = List.of();
    private transient List<String> reihen = List.of();
    private boolean still;

    LaeufeAnsicht(DashboardModul.Ziele ziele) {
        this.ziele = ziele;
        letzter.setzeKurztitel("Letzter");
        fehler.setzeKurztitel("Fehler");
        karte(letzter, null, null);
        karte(laden, null, null);
        karte(abgleich, "Modul „Abgleich“ öffnen", () -> ziele.modul("abgleich"));
        karte(umlagern, null, null);
        karte(fehler, null, null);

        tage.setPreferredSize(new Dimension(300, 190));
        tage.setToolTipText("Läufe je Tag, an dem es welche gab. Klick auf einen Balken: der jüngste davon in der Liste");
        tage.addFBarChartListener((c, reihe, rubrik) -> balkenGewaehlt(rubrik, reihe));
        legende.setPreferredSize(new Dimension(300, 36));
        JPanel verlauf = new JPanel(new BorderLayout());
        verlauf.setOpaque(false);
        verlauf.add(tageSatz, BorderLayout.NORTH);
        verlauf.add(tage, BorderLayout.CENTER);
        verlauf.add(legende, BorderLayout.SOUTH);
        zeile(abteil("Läufe je Tag", verlauf));

        tafel = new Tafel<>(List.of(
                new Tafel.Spalte<Lauf>("wann", 112, l -> Zahlen.zeit(l.beginn())).folge(l -> l.beginn() == null ? 0L
                        : l.beginn().toEpochSecond(ZoneOffset.UTC)),
                new Tafel.Spalte<Lauf>("Lauf", 104, l -> DashboardDienst.laufText(l.was())).punkt(l -> Farben.lauf(
                        l.was())),
                new Tafel.Spalte<Lauf>("Mediatabelle", 120, Lauf::tabelle),
                new Tafel.Spalte<Lauf>("Was", 130, LaeufeAnsicht::gegenstand),
                new Tafel.Spalte<Lauf>("Dauer", 74, l -> l.dauerMs() == null ? null : Zahlen.dauer(l.dauerMs())).zahl(
                        l -> l.dauerMs() == null ? -1L : l.dauerMs()),
                new Tafel.Spalte<Lauf>("Ergebnis", 220, LaeufeAnsicht::ergebnis).punkt(LaeufeAnsicht::farbe)));
        tafel.beiWahl(this::laufZeigen);
        tafel.beiDoppelklick(this::laufOeffnen);
        tafel.setToolTipText("Klick: was dieser Lauf getan hat · Doppelklick: in das Modul, das ihn ausführt");
        laeufeAbteil = abteil("Alle Läufe", tafel);

        ergebnisse.leertext(" ");
        ergebnisse.mitPunkt(true);
        oeffnen.beiKlick(() -> laufOeffnen(gewaehlt));
        Saeule rechts = new Saeule(4, laufSatz, laufHinweis, ergebnisse, oeffnen);
        zeile(new Paar(laeufeAbteil, abteil("Der gewählte Lauf", rechts), 0.6, NEBENEINANDER));

        zeilen = new Tafel<>(List.of(
                new Tafel.Spalte<Laufzeile>("Ergebnis", 130, z -> ergebnisText(z.ergebnis())).punkt(z -> zeilenfarbe(
                        z.ergebnis())),
                new Tafel.Spalte<Laufzeile>("Datei", 260, Laufzeile::datei),
                new Tafel.Spalte<Laufzeile>("Medium", 170, Laufzeile::kennung),
                new Tafel.Spalte<Laufzeile>("Größe", 80, z -> z.bytes() == null ? null : Zahlen.groesse(z.bytes()))
                        .zahl(z -> z.bytes() == null ? -1L : z.bytes()),
                new Tafel.Spalte<Laufzeile>("Dauer", 74, z -> z.dauerMs() == null ? null : Zahlen.dauer(z.dauerMs()))
                        .zahl(z -> z.dauerMs() == null ? -1L : z.dauerMs()),
                new Tafel.Spalte<Laufzeile>("Hinweis", 420, Laufzeile::hinweis)));
        zeilen.setToolTipText("Was scheiterte, steht oben. Doppelklick: das Medium in der Bibliothek zeigen");
        zeilen.beiDoppelklick(z -> {
            if (z.mediumId() != null && gewaehlt != null && stand != null && stand.angelegt(gewaehlt.tabelle())) {
                ziele.bibliothek(gewaehlt.tabelle(), z.mediumId());
            }
        });
        JPanel unten = new JPanel(new BorderLayout(0, 4));
        unten.setOpaque(false);
        unten.add(zeilenSatz, BorderLayout.NORTH);
        unten.add(zeilen, BorderLayout.CENTER);
        zeile(abteil("Was der Lauf getan hat", unten));
        leeren();
    }

    void beiLauf(Consumer<Lauf> c) {
        beiLauf = c;
    }

    // ------------------------------------------------------------------ Worte

    /** Worum es ging: Bemerkung des Ladens, Quelle des Abgleichs, Ziel des Umlagerns. */
    static String gegenstand(Lauf l) {
        switch (l.was()) {
            case DashboardDienst.ABGLEICH:
                return l.gegenstand() == null ? "Adressen" : l.gegenstand();
            case DashboardDienst.UMLAGERN:
            case DashboardDienst.EINZELN:
                return DashboardDienst.BLOB.equals(l.gegenstand()) ? "eingelagert" : "ausgelagert";
            default:
                return l.gegenstand();
        }
    }

    static String ergebnis(Lauf l) {
        if (l.laeuft()) {
            return "nicht beendet";
        }
        if (!l.fertig()) {
            return "abgebrochen";
        }
        List<String> t = new ArrayList<>();
        for (String[] x : werte(l)) {
            t.add(x[1] + " " + x[0]);
        }
        return t.isEmpty() ? "nichts zu tun" : String.join(", ", t);
    }

    /** Die Zahlen eines Laufs, die nicht null sind: Wort, Zahl, Ergebnis der Zeilen. */
    private static List<String[]> werte(Lauf l) {
        List<String[]> t = new ArrayList<>();
        boolean abgleich = DashboardDienst.ABGLEICH.equals(l.was());
        boolean laden = DashboardDienst.LADEN.equals(l.was());
        wert(t, l.neu(), laden ? "geladen" : abgleich ? "neu" : "umgelagert", laden ? "GELADEN" : abgleich ? "NEU" : "OK");
        wert(t, l.geaendert(), laden ? "aktualisiert" : "geändert", laden ? "AKTUALISIERT" : "GEAENDERT");
        wert(t, l.unveraendert(), "unverändert", "UNVERAENDERT");
        wert(t, l.fehler(), abgleich ? l.fehler() == 1 ? "fehlt" : "fehlen" : "gescheitert", abgleich ? "FEHLT"
                : "FEHLER");
        wert(t, l.hinweise(), l.hinweise() == 1 ? "Hinweis" : "Hinweise", "HINWEIS");
        return t;
    }

    private static void wert(List<String[]> t, long n, String wort, String ergebnis) {
        if (n > 0) {
            t.add(new String[] {wort, Zahlen.zahl(n), ergebnis});
        }
    }

    static Color farbe(Lauf l) {
        if (!l.fertig()) {
            return Look.warnung();
        }
        return l.mitFehler() ? Look.fehler() : DashboardDienst.ABGLEICH.equals(l.was()) && l.neu() + l.geaendert()
                + l.fehler() > 0 ? Look.warnung() : Look.ok();
    }

    static String ergebnisText(String e) {
        switch (e == null ? "" : e) {
            case "GELADEN":
                return "Geladen";
            case "AKTUALISIERT":
                return "Aktualisiert";
            case "UNVERAENDERT":
                return "Unverändert";
            case "FEHLER":
                return "Gescheitert";
            case "OK":
                return "Umgelagert";
            case "NEU":
                return "Neu";
            case "GEAENDERT":
                return "Geändert";
            case "FEHLT":
                return "Fehlt";
            case "ZU_TEXT":
                return "Zur Textdatei";
            case "EINGELAGERT":
                return "Eingelagert";
            case "HINWEIS":
                return "Hinweis";
            default:
                return e;
        }
    }

    static Color zeilenfarbe(String e) {
        switch (e == null ? "" : e) {
            case "FEHLER":
            case "FEHLT":
                return Look.fehler();
            case "GEAENDERT":
            case "NEU":
            case "ZU_TEXT":
                return Look.warnung();
            case "HINWEIS":
            case "EINGELAGERT":
                return Look.leise();
            default:
                return Look.ok();
        }
    }

    // ------------------------------------------------------------------ zeigen

    @Override
    void faerben() {
        super.faerben();
        Diagramme.faerben(tage);
        Diagramme.faerben(legende);
        oeffnen.faerben();
        laden.setzeAkzent(Farben.lauf(DashboardDienst.LADEN));
        abgleich.setzeAkzent(Farben.lauf(DashboardDienst.ABGLEICH));
        umlagern.setzeAkzent(Farben.lauf(DashboardDienst.UMLAGERN));
        if (stand != null) {
            kennzahlenFaerben();
            tageZeigen();
            ergebnisseZeigen();
        }
    }

    private void kennzahlenFaerben() {
        Lauf l = stand.letzter();
        letzter.setzeAkzent(l == null ? Look.leise() : farbe(l));
        fehler.setzeAkzent(stand.laeufe(Lauf::mitFehler) > 0 ? Look.fehler() : Look.ok());
    }

    void leeren() {
        stand = null;
        gewaehlt = null;
        rubriken = List.of();
        reihen = List.of();
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        tage.setModel(new DefaultFBarChartModel("", new String[0]));
        tage.setVisible(false);
        legende.setVisible(false);
        tageSatz.setText(" ");
        tafel.setzen(List.of());
        hoehe(tafel, 1, 10);
        ohneWahl(" ");
    }

    private void ohneWahl(String satz) {
        gewaehlt = null;
        laufSatz.setText(satz);
        laufHinweis.setVisible(false);
        ergebnisse.setzen(List.of());
        oeffnen.setVisible(false);
        zeilen.setzen(List.of());
        hoehe(zeilen, 1, 10);
        zeilenSatz.setText(" ");
    }

    void setzen(Stand s) {
        stand = s;
        Lauf l = s.letzter();
        letzter.setzeText(l == null ? "–" : DashboardDienst.laufText(l.was()));
        letzter.setzeUntertitel(l == null ? "noch kein Lauf" : Zahlen.zeit(l.beginn()) + " · " + l.tabelle());
        laden.setzeWert(s.laeufe(x -> x.was().equals(DashboardDienst.LADEN)));
        long dateien = s.laeufe().stream().filter(x -> x.was().equals(DashboardDienst.LADEN)).mapToLong(x -> x.neu()
                + x.geaendert()).sum();
        laden.setzeUntertitel(Zahlen.mit(dateien, "Textdatei geladen", "Textdateien geladen"));
        abgleich.setzeWert(s.laeufe(x -> x.was().equals(DashboardDienst.ABGLEICH)));
        Lauf a = s.letzter(DashboardDienst.ABGLEICH);
        abgleich.setzeUntertitel(a == null ? "noch keiner" : "zuletzt " + Zahlen.zeit(a.beginn()));
        long fassungen = s.laeufe().stream().filter(LaeufeAnsicht::umlagern).mapToLong(Lauf::neu).sum();
        umlagern.setzeWert(fassungen);
        umlagern.setzeUntertitel((fassungen == 1 ? "Fassung in " : "Fassungen in ") + Zahlen.mit(s.laeufe(
                LaeufeAnsicht::umlagern), "Lauf", "Läufen"));
        long mit = s.laeufe(Lauf::mitFehler);
        fehler.setzeWert(mit);
        fehler.setzeUntertitel(s.laeufeAlle() > s.laeufe().size() ? "in den letzten " + s.laeufe().size() + " Läufen"
                : "von " + Zahlen.mit(s.laeufeAlle(), "Lauf", "Läufen"));
        kennzahlenFaerben();
        tageZeigen();
        laeufeAbteil.ueberschrift(s.laeufeAlle() > s.laeufe().size() ? "Die letzten " + s.laeufe().size() + " von "
                + Zahlen.zahl(s.laeufeAlle()) + " Läufen" : "Alle Läufe");
        tafel.setzen(s.laeufe());
        hoehe(tafel, s.laeufe().size(), 10);
        // der gewählte Lauf bleibt, wenn es ihn noch gibt; sonst der jüngste
        Lauf vorher = gewaehlt;
        Lauf neu = vorher == null ? null : s.laeufe().stream().filter(x -> gleich(x, vorher)).findFirst().orElse(null);
        Lauf w = neu == null ? l : neu;
        if (w == null) {
            ohneWahl("Noch kein Lauf. Der Lader, der Abgleich und das Umlagern halten jeden Lauf fest.");
        } else {
            tafel.waehle(x -> gleich(x, w));
            laufZeigen(w);
        }
        neuOrdnen();
    }

    private static boolean gleich(Lauf a, Lauf b) {
        return a.was().equals(b.was()) && a.id() == b.id();
    }

    private static boolean umlagern(Lauf l) {
        return l.was().equals(DashboardDienst.UMLAGERN) || l.was().equals(DashboardDienst.EINZELN);
    }

    private static boolean inReihe(Lauf l, String reihe) {
        return reihe.equals(DashboardDienst.UMLAGERN) ? umlagern(l) : l.was().equals(reihe);
    }

    private void tageZeigen() {
        TreeSet<LocalDate> t = new TreeSet<>();
        for (Lauf l : stand.laeufe()) {
            if (l.beginn() != null) {
                t.add(l.beginn().toLocalDate());
            }
        }
        List<LocalDate> alle = new ArrayList<>(t);
        rubriken = List.copyOf(alle.subList(Math.max(0, alle.size() - TAGE), alle.size()));
        reihen = REIHEN.stream().filter(r -> stand.laeufe(l -> inReihe(l, r)) > 0).toList();
        if (rubriken.isEmpty()) {
            tageSatz.setText("Noch kein Lauf.");
            tageSatz.setVisible(true);
            tage.setVisible(false);
            legende.setVisible(false);
            return;
        }
        tageSatz.setVisible(false);
        String[] namen = rubriken.stream().map(d -> d.format(DateTimeFormatter.ofPattern("dd.MM."))).toArray(
                String[]::new);
        DefaultFBarChartModel m = new DefaultFBarChartModel("Läufe je Tag", namen);
        for (String r : reihen) {
            double[] w = new double[namen.length];
            for (int i = 0; i < w.length; i++) {
                LocalDate d = rubriken.get(i);
                w[i] = stand.laeufe(l -> inReihe(l, r) && l.beginn() != null && l.beginn().toLocalDate().equals(d));
            }
            m.addDataset(new FBarChartDataset(DashboardDienst.laufText(r), Farben.lauf(r), w));
        }
        tage.setModel(m);
        tage.finishAnimation();
        legende.setModel(m);
        tage.setVisible(true);
        legende.setVisible(true);
    }

    private void balkenGewaehlt(int rubrik, int reihe) {
        if (still || stand == null || rubrik < 0 || rubrik >= rubriken.size()) {
            return;
        }
        LocalDate d = rubriken.get(rubrik);
        String r = reihe >= 0 && reihe < reihen.size() ? reihen.get(reihe) : null;
        for (Lauf l : stand.laeufe()) {
            if (l.beginn() != null && l.beginn().toLocalDate().equals(d) && (r == null || inReihe(l, r))) {
                tafel.klicke(x -> gleich(x, l));
                break;
            }
        }
        SwingUtilities.invokeLater(() -> {
            still = true;
            try {
                tage.setSelectedCategory(-1);
            } finally {
                still = false;
            }
        });
    }

    private void laufZeigen(Lauf l) {
        gewaehlt = l;
        laufSatz.setText(DashboardDienst.laufText(l.was()) + (DashboardDienst.EINZELN.equals(l.was()) ? " einer Fassung"
                : " " + l.id()) + " · " + l.tabelle() + (gegenstand(l) == null ? "" : " · " + gegenstand(l)) + " · "
                + Zahlen.zeit(l.beginn()) + (l.dauerMs() == null ? "" : " · " + Zahlen.dauer(l.dauerMs())));
        ergebnisseZeigen();
        boolean da = stand != null && stand.angelegt(l.tabelle());
        oeffnen.setText(DashboardDienst.LADEN.equals(l.was()) ? "In der Bibliothek zeigen" : DashboardDienst.ABGLEICH
                .equals(l.was()) ? "Im Abgleich öffnen" : "Protokoll des Umlagerns öffnen");
        oeffnen.setVisible(da);
        laufHinweis.setText(da ? " " : "Die Mediatabelle " + l.tabelle() + " gibt es nicht mehr; ihr Ladeprotokoll"
                + " bleibt.");
        laufHinweis.setVisible(!da);
        zeilen.setzen(List.of());
        zeilenSatz.setText("Wird gelesen …");
        neuOrdnen();
        beiLauf.accept(l);
    }

    private void ergebnisseZeigen() {
        if (gewaehlt == null) {
            return;
        }
        List<Querbalken.Zeile> z = new ArrayList<>();
        for (String[] w : werte(gewaehlt)) {
            long n = "GELADEN".equals(w[2]) || "NEU".equals(w[2]) || "OK".equals(w[2]) ? gewaehlt.neu() : "AKTUALISIERT"
                    .equals(w[2]) || "GEAENDERT".equals(w[2]) ? gewaehlt.geaendert() : "UNVERAENDERT".equals(w[2])
                            ? gewaehlt.unveraendert() : "HINWEIS".equals(w[2]) ? gewaehlt.hinweise() : gewaehlt.fehler();
            z.add(new Querbalken.Zeile(w[2], w[0], null, n, 0, w[1], zeilenfarbe(w[2]), null));
        }
        ergebnisse.leertext(gewaehlt.fertig() ? "Es gab nichts zu tun." : gewaehlt.laeuft()
                ? "Der Lauf ist nicht beendet – vielleicht brach das Studio ab." : "Ein neuer Lauf hat ihn abgelöst.");
        ergebnisse.setzen(z);
    }

    /** Die Zeilen des gewählten Laufs; kommen nach, sobald sie gelesen sind. */
    void zeilenSetzen(Lauf l, Laufzeilen z) {
        if (gewaehlt == null || !gleich(l, gewaehlt)) {
            return;
        }
        zeilen.setzen(z.zeilen());
        hoehe(zeilen, z.zeilen().size(), 10);
        zeilenSatz.setText(!z.zeilen().isEmpty() ? z.alle() > z.zeilen().size() ? "Die ersten " + z.zeilen().size()
                + " von " + Zahlen.zahl(z.alle()) + " Zeilen, was scheiterte zuerst." : Zahlen.mit(z.alle(), "Zeile",
                        "Zeilen") + ", was scheiterte zuerst."
                : DashboardDienst.ABGLEICH.equals(l.was()) && l.fertig() && l.gesamt() > 0
                        ? "Die Befunde dieses Abgleichs hat ein neuerer ersetzt; geblieben sind seine Zahlen."
                        : "Keine Zeilen.");
        neuOrdnen();
    }

    void zeilenFehler(Lauf l, String grund) {
        if (gewaehlt != null && gleich(l, gewaehlt)) {
            zeilenSatz.setText("Nicht gelesen: " + grund);
        }
    }

    private void laufOeffnen(Lauf l) {
        if (l == null || stand == null || !stand.angelegt(l.tabelle())) {
            return;
        }
        if (DashboardDienst.LADEN.equals(l.was())) {
            ziele.bibliothek(l.tabelle(), null);
        } else if (DashboardDienst.ABGLEICH.equals(l.was())) {
            ziele.abgleich(l.tabelle(), l.gegenstand());
        } else {
            ziele.umlagerprotokoll(l.tabelle());
        }
    }

    // ------------------------------------------------------------------ Prüfklassen

    Kennzahl kennzahl(String ueberschrift) {
        return kennzahlen().stream().filter(k -> k.ueberschrift().equals(ueberschrift)).findFirst().orElse(null);
    }

    Tafel<Lauf> tafel() {
        return tafel;
    }

    Tafel<Laufzeile> zeilen() {
        return zeilen;
    }

    Querbalken ergebnisse() {
        return ergebnisse;
    }

    Lauf gewaehlt() {
        return gewaehlt;
    }

    String laufText() {
        return laufSatz.getText();
    }

    String laufHinweis() {
        return laufHinweis.isVisible() ? laufHinweis.getText() : null;
    }

    String zeilenText() {
        return zeilenSatz.getText();
    }

    Verweis oeffnen() {
        return oeffnen;
    }

    List<LocalDate> tageImBild() {
        return rubriken;
    }

    List<String> reihenImBild() {
        return reihen;
    }

    void balkenWaehlen(int rubrik, int reihe) {
        balkenGewaehlt(rubrik, reihe);
    }
}
