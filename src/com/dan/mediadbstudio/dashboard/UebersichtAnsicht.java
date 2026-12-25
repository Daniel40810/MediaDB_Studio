package com.dan.mediadbstudio.dashboard;

import com.dan.ficons.FIcon;
import com.dan.fscrollpane.FScrollPane;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Bereich;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Lauf;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Offen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Quelle;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.dashboard.Themenkachel.Anteil;
import com.dan.mediadbstudio.oberflaeche.Breitenhoehe;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Stapel;
import com.dan.mediadbstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/**
 * Reiter „Übersicht“: je Thema eine Kachel mit seiner wichtigsten Zahl – ein Klick öffnet den Reiter – und darunter,
 * was gerade offen ist. Von hier geht auch der Bericht „Stand des Bestands“ aus. Nach der Übersicht von ORD_Studio.
 */
final class UebersichtAnsicht extends Flaeche {

    private static final long serialVersionUID = 1L;
    /** So viele offene Zeilen nennt die Übersicht; alle stehen im Reiter „Zustand“. */
    static final int OFFENE = 6;

    private final Textzeile kopf = new Textzeile(" ");
    private final Verweis neu = new Verweis("Neu lesen (F5)");
    private final Verweis bericht = new Verweis("Bericht speichern …");
    private final Map<String, Themenkachel> kacheln = new LinkedHashMap<>();
    private final Raster raster = new Raster();
    private final Textzeile offenTitel = new Textzeile("WAS OFFEN IST");
    private final Textzeile offenSatz = new Textzeile(" ");
    private final Verweis alles = new Verweis("Alles im Reiter „Zustand“");
    private final Tafel<Offen> tafel;
    private final FScrollPane rollen;
    private transient Stand stand;

    UebersichtAnsicht(DashboardModul.Ziele ziele, Consumer<String> reiter, Runnable neuLesen, Runnable berichtSpeichern) {
        super(new BorderLayout());
        Umbruchleiste leiste = new Umbruchleiste(14, 4, new Insets(12, 14, 6, 12));
        leiste.add(kopf);
        leiste.add(neu);
        leiste.add(bericht);
        neu.beiKlick(neuLesen);
        bericht.beiKlick(berichtSpeichern);
        bericht.setToolTipText("„Stand des Bestands“ als Markdown: alles, was das Dashboard zeigt");
        kachel(DashboardModul.BESTAND, Glyphe.ARCHIV, reiter);
        kachel(DashboardModul.SPEICHER, Glyphe.DASHBOARD, reiter);
        kachel(DashboardModul.LAEUFE, Glyphe.PROTOKOLL, reiter);
        kachel(DashboardModul.ZUSTAND, Glyphe.DETAIL, reiter);
        tafel = ZustandAnsicht.tafel(ziele);
        alles.beiKlick(() -> reiter.accept(DashboardModul.ZUSTAND));
        Umbruchleiste unten = new Umbruchleiste(14, 4, new Insets(0, 2, 0, 2));
        unten.add(offenSatz);
        unten.add(alles);
        Stapel spalte = new Stapel(6, new Insets(4, 12, 16, 12));
        spalte.add(raster);
        offenTitel.setBorder(BorderFactory.createEmptyBorder(12, 2, 0, 0));
        spalte.add(offenTitel);
        spalte.add(unten);
        spalte.add(tafel);
        rollen = new FScrollPane(spalte);
        rollen.setBorder(BorderFactory.createEmptyBorder());
        rollen.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        add(leiste, BorderLayout.NORTH);
        add(rollen, BorderLayout.CENTER);
        leeren();
    }

    private void kachel(String titel, FIcon g, Consumer<String> reiter) {
        Themenkachel k = new Themenkachel(g, titel);
        k.beiKlick(() -> reiter.accept(titel));
        k.hinweis("Klick: Reiter „" + titel + "“ öffnen");
        kacheln.put(titel, k);
        raster.add(k);
    }

    @Override
    void faerben() {
        kopf.zeichnen(13f, false, Look.text());
        neu.faerben();
        bericht.faerben();
        alles.faerben();
        offenTitel.setFont(Look.schrift(com.dan.fstyle.FFontRole.CAPTION).deriveFont(Font.BOLD, 12f));
        offenTitel.setForeground(Look.gold());
        offenSatz.zeichnen(12.5f, false, Look.leise());
        rollen.getViewport().setBackground(Look.grund());
        rollen.setBodyColor(Look.grund());
        if (stand != null) {
            zeigen();    // die Farben der Streifen kommen zum Teil aus dem Thema
        }
    }

    void leeren() {
        stand = null;
        kopf.setText(" ");
        neu.setVisible(false);
        bericht.setVisible(false);
        for (Themenkachel k : kacheln.values()) {
            k.setzen("–", "", List.of(), List.of());
        }
        tafel.setzen(List.of());
        tafel.setVisible(false);
        offenSatz.setText(" ");
        alles.setVisible(false);
    }

    void liest(String wer) {
        kopf.setText(wer + " · wird gelesen …");
    }

    void setzen(Stand s, String wer) {
        stand = s;
        kopf.setText(wer + " · gelesen um " + s.gelesenUm().format(Zahlen.UHR) + " in " + s.dauerMs() + " ms" + (s
                .probleme().isEmpty() ? "" : " · " + Zahlen.mit(s.probleme().size(), "Teil", "Teile")
                        + " nicht lesbar, siehe Protokoll"));
        kopf.setToolTipText(s.probleme().isEmpty() ? null : String.join(" · ", s.probleme().values()));
        neu.setVisible(true);
        bericht.setVisible(true);
        zeigen();
    }

    private void zeigen() {
        bestand();
        speicher();
        laeufe();
        zustand();
        List<Offen> l = stand.offen().subList(0, Math.min(OFFENE, stand.offen().size()));
        tafel.setzen(l);
        tafel.setVisible(!l.isEmpty());
        Blatt.hoehe(tafel, l.size(), OFFENE);
        offenSatz.setText(stand.problem("offen") != null ? "Nicht gelesen: " + stand.problem("offen") : l.isEmpty()
                ? "Nichts: Schema, Quellen, Indizes und Fassungen sind beieinander." : stand.offenAlle() > l.size()
                        ? "Die ersten " + l.size() + " von " + Zahlen.zahl(stand.offenAlle()) + "." : Zahlen.mit(l.size(),
                                "Zeile", "Zeilen") + ".");
        alles.setVisible(!l.isEmpty());
        revalidate();
        repaint();
    }

    private void bestand() {
        Stand s = stand;
        List<Anteil> a = new ArrayList<>();
        for (String art : DashboardDienst.ARTEN) {
            a.add(new Anteil(Farben.art(art), s.medien(null, art)));
        }
        kacheln.get(DashboardModul.BESTAND).setzen(Zahlen.zahl(s.medien()), s.medien() == 1 ? "Medium" : "Medien",
                List.of(BestandAnsicht.artenText(s), Zahlen.mit(s.angelegte().size(), "Tabelle", "Tabellen")
                        + " · " + Zahlen.mit(s.fassungen(), "Fassung", "Fassungen") + " · " + Zahlen.mit(s.marken(),
                                "Marke", "Marken"), s.laufzeitMs() == 0 ? "ohne Laufzeit" : "Laufzeit " + Zahlen.laufzeit(
                                        s.laufzeitMs())), a);
    }

    private void speicher() {
        Stand s = stand;
        List<Anteil> a = new ArrayList<>();
        for (String t : SpeicherAnsicht.TEILE) {
            a.add(new Anteil(Farben.teil(t), s.platz(null, t)));
        }
        String[] g = Zahlen.groesse(s.belegt()).split(" ");
        long dateien = s.quellen().stream().mapToLong(Quelle::dateien).sum();
        kacheln.get(DashboardModul.SPEICHER).setzen(s.problem("tablespaces") == null ? g[0] : "–", s.problem(
                "tablespaces") == null ? g[1] + " belegt" : "", List.of("Eingelagert: " + Zahlen.groesse(s.bytes(
                        DashboardDienst.BLOB)) + " in " + Zahlen.mit(s.fassungen(DashboardDienst.BLOB), "Fassung",
                                "Fassungen"), "In Ordnern: " + Zahlen.groesse(s.quellen().stream().mapToLong(
                                        Quelle::bytes).sum()) + " in " + Zahlen.mit(dateien, "Datei", "Dateien"),
                        "Volltext-Indizes: " + Zahlen.groesse(s.platz(null, "SUCHE"))), a);
    }

    private void laeufe() {
        Stand s = stand;
        List<Anteil> a = new ArrayList<>();
        List<String> je = new ArrayList<>();
        for (String was : LaeufeAnsicht.REIHEN) {
            long n = s.laeufe(l -> l.was().equals(was) || was.equals(DashboardDienst.UMLAGERN) && l.was().equals(
                    DashboardDienst.EINZELN));
            a.add(new Anteil(Farben.lauf(was), n));
            je.add(DashboardDienst.laufText(was) + " " + n);
        }
        Lauf l = s.letzter();
        long mit = s.laeufe(Lauf::mitFehler);
        kacheln.get(DashboardModul.LAEUFE).setzen(Zahlen.zahl(s.laeufeAlle()), (s.laeufeAlle() == 1 ? "Lauf" : "Läufe")
                + (mit == 0 ? "" : ", " + mit + " mit Fehlern"), l == null ? List.of("noch kein Lauf") : List.of(
                        "Zuletzt: " + DashboardDienst.laufText(l.was()) + " · " + Zahlen.zeit(l.beginn()), LaeufeAnsicht
                                .ergebnis(l), String.join(" · ", je)), a);
    }

    private void zustand() {
        Stand s = stand;
        long gut = s.gut(null);
        long offen = s.gesamt(null) - gut;
        List<String> zeilen = new ArrayList<>();
        if (s.problem("zustand", "offen") != null) {
            zeilen.add("nicht gelesen, siehe Protokoll");
        } else {
            List<String> da = new ArrayList<>();
            List<String> fehlt = new ArrayList<>();
            for (Bereich b : Bereich.values()) {
                if (s.gesamt(b) > 0) {
                    (s.gut(b) == s.gesamt(b) ? da : fehlt).add(b.titel());
                }
            }
            if (fehlt.isEmpty()) {
                zeilen.add("alles in Ordnung");
                zeilen.add(Zahlen.mit(da.size(), "Bereich", "Bereiche") + ", nichts nachzuholen");
            } else if (fehlt.size() <= 3) {
                zeilen.add("Offen: " + String.join(", ", fehlt));
                zeilen.add(da.isEmpty() ? " " : da.size() == 1 ? "in Ordnung: " + da.get(0) : "in Ordnung: die "
                        + da.size() + " anderen Bereiche");
            } else {
                // mehr Namen, als in eine Zeile passen
                zeilen.add("Offen: " + String.join(", ", fehlt.subList(0, 3)) + ",");
                zeilen.add(String.join(", ", fehlt.subList(3, fehlt.size())));
            }
        }
        zeilen.add("Schema " + s.schemaVersion() + " · " + (s.ordx() == null ? "ohne ORDX" : "ORDX " + s.ordx()));
        kacheln.get(DashboardModul.ZUSTAND).setzen(s.problem("offen") != null ? "–" : Zahlen.zahl(s.offenAlle()),
                "offen", zeilen, List.of(new Anteil(Look.ok(), gut), new Anteil(Look.warnung(), offen)));
    }

    // ------------------------------------------------------------------ Prüfklassen

    Themenkachel kachel(String titel) {
        return kacheln.get(titel);
    }

    List<Themenkachel> kacheln() {
        return List.copyOf(kacheln.values());
    }

    String kopfText() {
        return kopf.getText();
    }

    Verweis neuLesen() {
        return neu;
    }

    Verweis berichtSpeichern() {
        return bericht;
    }

    Tafel<Offen> tafel() {
        return tafel;
    }

    String offenText() {
        return offenSatz.getText();
    }

    /** Die Kacheln in vier, zwei oder einer Spalte – nie drei und eine. */
    private static final class Raster extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private static final int MIN = 290;
        private static final int LUECKE = 14;

        Raster() {
            setOpaque(false);
            setLayout(new LayoutManager() {
                @Override
                public void addLayoutComponent(String name, Component comp) {
                    // nichts zu merken
                }

                @Override
                public void removeLayoutComponent(Component comp) {
                    // nichts zu merken
                }

                @Override
                public Dimension preferredLayoutSize(Container parent) {
                    return getPreferredSize();
                }

                @Override
                public Dimension minimumLayoutSize(Container parent) {
                    return new Dimension(MIN, 100);
                }

                @Override
                public void layoutContainer(Container parent) {
                    int w = parent.getWidth();
                    int sp = spalten(w);
                    int b = (w - (sp - 1) * LUECKE) / sp;
                    int h = hoehe();
                    for (int i = 0; i < getComponentCount(); i++) {
                        getComponent(i).setBounds((i % sp) * (b + LUECKE), (i / sp) * (h + LUECKE), b, h);
                    }
                }
            });
        }

        private static int spalten(int breite) {
            int passen = (breite + LUECKE) / (MIN + LUECKE);
            return passen >= 4 ? 4 : passen >= 2 ? 2 : 1;
        }

        private int hoehe() {
            return getComponentCount() == 0 ? 0 : getComponent(0).getPreferredSize().height;
        }

        @Override
        public int hoeheBei(int breite) {
            int zeilen = (getComponentCount() + spalten(breite) - 1) / spalten(breite);
            return zeilen * hoehe() + Math.max(0, zeilen - 1) * LUECKE;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(2 * MIN + LUECKE, hoeheBei(getWidth() > 0 ? getWidth() : 2 * MIN + LUECKE));
        }
    }
}
