package com.dan.mediadbstudio.dashboard;

import com.dan.fprogressring.FProgressRing;
import com.dan.fprogressring.FProgressRingVariant;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Bereich;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Offen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.oberflaeche.Breitenhoehe;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/**
 * Reiter „Zustand“: ob alles beieinander ist – je Bereich ein Ring mit dem Anteil dessen, was in Ordnung ist, und
 * darunter jede Zeile, die fehlt. Die Ansicht zeigt nur; zum Nachholen führt ein Verweis in das Modul, das es kann.
 */
final class ZustandAnsicht extends Blatt {

    private static final long serialVersionUID = 1L;

    private final Kennzahl inOrdnung = new Kennzahl(Glyphe.DASHBOARD, "In Ordnung");
    private final Kennzahl offen = new Kennzahl(Glyphe.DETAIL, "Offen");
    private final Kennzahl schema = new Kennzahl(Glyphe.TABELLEN, "Schema");
    private final Kennzahl ordx = new Kennzahl(Glyphe.BETRACHTER, "ORDX");
    private final Map<Bereich, Reihe> reihen = new EnumMap<>(Bereich.class);
    private final Textzeile offenSatz = satz(" ");
    private final Tafel<Offen> tafel;
    private transient Stand stand;

    ZustandAnsicht(DashboardModul.Ziele ziele) {
        karte(inOrdnung, null, null);
        karte(offen, null, null);
        karte(schema, "Die Startseite öffnen – dort steht der Umgebungscheck", () -> ziele.modul("start"));
        karte(ordx, null, null);
        JPanel liste = new Zweispaltig();
        for (Bereich b : Bereich.values()) {
            Reihe r = new Reihe(b, ziele);
            reihen.put(b, r);
            liste.add(r);
        }
        zeile(abteil("Bereiche", liste));
        tafel = tafel(ziele);
        JPanel unten = new JPanel(new BorderLayout(0, 6));
        unten.setOpaque(false);
        unten.add(offenSatz, BorderLayout.NORTH);
        unten.add(tafel, BorderLayout.CENTER);
        zeile(abteil("Was offen ist", unten));
        leeren();
    }

    /** Die Tabelle dessen, was offen ist – auch für die Übersicht. */
    static Tafel<Offen> tafel(DashboardModul.Ziele ziele) {
        Tafel<Offen> t = new Tafel<>(List.of(
                new Tafel.Spalte<Offen>("Bereich", 120, o -> o.bereich().titel()).punkt(ZustandAnsicht::farbe),
                new Tafel.Spalte<Offen>("Mediatabelle", 130, Offen::tabelle),
                new Tafel.Spalte<Offen>("Was", 280, Offen::gegenstand),
                new Tafel.Spalte<Offen>("Warum", 460, Offen::text)));
        t.setToolTipText("Doppelklick: dorthin, wo es sich nachholen lässt");
        t.beiDoppelklick(o -> oeffnen(ziele, o));
        return t;
    }

    /** Rot, was die Arbeit aufhält; sonst Orange. */
    private static java.awt.Color farbe(Offen o) {
        return o.bereich() == Bereich.SCHEMA || o.bereich() == Bereich.QUELLEN || o.fehlt() > 0 || "FEHLT".equals(
                o.grund()) || "INDEX_FEHLT".equals(o.grund()) ? Look.fehler() : Look.warnung();
    }

    /** Führt dorthin, wo sich nachholen lässt, was offen ist. */
    static void oeffnen(DashboardModul.Ziele ziele, Offen o) {
        if (o.mediumId() != null && o.tabelle() != null) {
            ziele.bibliothek(o.tabelle(), o.mediumId());
        } else if (o.bereich() == Bereich.ABGLEICH) {
            ziele.abgleich(o.tabelle(), o.kennung());
        } else {
            ziele.modul(modul(o.bereich()));
        }
    }

    /** Das Modul, in dem sich ein Bereich pflegen lässt. */
    static String modul(Bereich b) {
        switch (b) {
            case SUCHE:
                return "suche";
            case ABGLEICH:
            case ADRESSEN:
                return "abgleich";
            case EIGENSCHAFTEN:
            case PRUEFSUMMEN:
                return "bibliothek";
            default:
                return "start";
        }
    }

    private static String verweistext(Bereich b) {
        switch (modul(b)) {
            case "suche":
                return "Suche öffnen";
            case "abgleich":
                return "Abgleich öffnen";
            case "bibliothek":
                return "Bibliothek öffnen";
            default:
                return "Umgebungscheck auf der Startseite";
        }
    }

    /** Was in einem Bereich zu tun ist, wenn etwas offen ist. */
    static String weg(Bereich b) {
        switch (b) {
            case SCHEMA:
                return "den Nachtrag unter db/ noch einmal ausführen, er übersetzt neu";
            case QUELLEN:
                return "der Umgebungscheck nennt, welches Recht fehlt";
            case SUCHE:
                return "in der Suche: „Abgleichen“ oder „Neu aufbauen“";
            case ABGLEICH:
                return "im Abgleich: „Abgleichen“, dann laden oder auffrischen";
            case ADRESSEN:
                return "im Abgleich: „Adressen prüfen“";
            case EIGENSCHAFTEN:
                return "in der Bibliothek: „Eigenschaften nachlesen …“";
            default:
                return "in der Bibliothek: die Fassung noch einmal anlegen";
        }
    }

    @Override
    void faerben() {
        super.faerben();
        for (Reihe r : reihen.values()) {
            r.faerben();
        }
        if (stand != null) {
            kennzahlenFaerben();
        }
    }

    private void kennzahlenFaerben() {
        boolean gut = stand.offenAlle() == 0 && stand.problem("zustand", "offen") == null;
        inOrdnung.setzeAkzent(gut ? Look.ok() : Look.warnung());
        offen.setzeAkzent(gut ? Look.ok() : Look.warnung());
        schema.setzeAkzent(com.dan.mediadbstudio.Version.SCHEMA_STAND.equals(stand.schemaStand()) ? Look.ok()
                : Look.warnung());
        ordx.setzeAkzent(stand.ordx() == null ? Look.leise() : Look.ok());
    }

    void leeren() {
        stand = null;
        for (Kennzahl k : kennzahlen()) {
            k.setzeText("–");
            k.setzeUntertitel(" ");
        }
        for (Reihe r : reihen.values()) {
            r.leeren();
        }
        tafel.setzen(List.of());
        tafel.setVisible(false);
        offenSatz.setText(" ");
    }

    void setzen(Stand s) {
        stand = s;
        String problem = s.problem("zustand");
        int gut = 0;
        int alle = 0;
        for (Bereich b : Bereich.values()) {
            if (s.gesamt(b) > 0) {
                alle++;
                gut += s.gut(b) == s.gesamt(b) ? 1 : 0;
            }
        }
        inOrdnung.setzeText(problem != null ? "–" : gut + " von " + alle);
        inOrdnung.setzeUntertitel(problem != null ? "nicht gelesen" : "Bereichen ohne offene Zeile");
        offen.setzeText(s.problem("offen") != null ? "–" : Zahlen.zahl(s.offenAlle()));
        offen.setzeUntertitel(s.problem("offen") != null ? "nicht gelesen" : s.offenAlle() == 0 ? "nichts nachzuholen"
                : "in " + Zahlen.mit(alle - gut, "Bereich", "Bereichen"));
        schema.setzeText(s.schemaVersion() == null ? "–" : s.schemaVersion());
        schema.setzeUntertitel("Stand " + s.schemaStand() + (com.dan.mediadbstudio.Version.SCHEMA_STAND.equals(
                s.schemaStand()) ? "" : ", die Skripte haben " + com.dan.mediadbstudio.Version.SCHEMA_STAND));
        ordx.setzeText(s.ordx() == null ? "–" : s.ordx());
        ordx.setzeUntertitel(s.ordx() == null ? "nicht erreichbar; das Studio liest selbst" : "liest in der Datenbank");
        kennzahlenFaerben();
        for (Bereich b : Bereich.values()) {
            reihen.get(b).setzen(s, problem);
        }
        tafel.setzen(s.offen());
        tafel.setVisible(!s.offen().isEmpty());
        hoehe(tafel, s.offen().size(), 10);
        offenSatz.setText(s.problem("offen") != null ? "Nicht gelesen: " + s.problem("offen") : s.offen().isEmpty()
                ? "Nichts: Schema, Quellen, Indizes und Fassungen sind beieinander." : s.offenAlle() > s.offen().size()
                        ? "Die ersten " + s.offen().size() + " von " + Zahlen.zahl(s.offenAlle()) + "." : Zahlen.mit(
                                s.offenAlle(), "Zeile", "Zeilen") + ".");
        neuOrdnen();
    }

    /** Die Bereiche in zwei Spalten, wenn die Breite reicht, sonst in einer. */
    private static final class Zweispaltig extends JPanel implements Breitenhoehe {
        private static final long serialVersionUID = 1L;
        private static final int LUECKE = 18;

        Zweispaltig() {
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
                    return new Dimension(240, 60);
                }

                @Override
                public void layoutContainer(Container parent) {
                    int sp = getWidth() >= ZWEISPALTIG ? 2 : 1;
                    int w = (getWidth() - (sp - 1) * LUECKE) / sp;
                    int h = zeilenhoehe();
                    for (int i = 0; i < getComponentCount(); i++) {
                        getComponent(i).setBounds((i % sp) * (w + LUECKE), (i / sp) * h, w, h);
                    }
                }
            });
        }

        private int zeilenhoehe() {
            int h = 0;
            for (Component c : getComponents()) {
                h = Math.max(h, c.getPreferredSize().height);
            }
            return h;
        }

        @Override
        public int hoeheBei(int breite) {
            int sp = breite >= ZWEISPALTIG ? 2 : 1;
            return (getComponentCount() + sp - 1) / sp * zeilenhoehe();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(600, hoeheBei(getWidth() > 0 ? getWidth() : 600));
        }
    }

    /** Ein Bereich: Ring, Zahlen, was er ist, und was zu tun ist. */
    private static final class Reihe extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Bereich bereich;
        private final FProgressRing ring = new FProgressRing(FProgressRingVariant.DONUT);
        private final Textzeile titel;
        private final Textzeile zahlen = new Textzeile(" ");
        private final Textzeile inhalt;
        private final Verweis verweis;
        private boolean schlecht;
        private boolean offen;

        Reihe(Bereich b, DashboardModul.Ziele ziele) {
            super(new BorderLayout(14, 0));
            bereich = b;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, 4, 8, 4));
            ring.setAnimated(false);
            ring.setGlowEnabled(false);
            ring.setColorVariableByProgress(true);
            ring.setDiameter(58);
            ring.setValueNoAnimation(0);
            JPanel links = new JPanel(new BorderLayout());
            links.setOpaque(false);
            links.add(ring, BorderLayout.NORTH);
            titel = new Textzeile(b.titel());
            inhalt = new Textzeile(b.inhalt());
            verweis = new Verweis(verweistext(b));
            verweis.beiKlick(() -> ziele.modul(modul(b)));
            JPanel kopf = new JPanel(new BorderLayout(12, 0));
            kopf.setOpaque(false);
            kopf.add(titel, BorderLayout.WEST);
            JPanel v = new JPanel(new BorderLayout());
            v.setOpaque(false);
            v.add(verweis, BorderLayout.WEST);
            kopf.add(v, BorderLayout.CENTER);
            add(links, BorderLayout.WEST);
            add(new Saeule(1, kopf, zahlen, inhalt), BorderLayout.CENTER);
        }

        void faerben() {
            titel.zeichnen(13.5f, true, Look.text());
            zahlen.zeichnen(12.5f, false, schlecht ? Look.fehler() : offen ? Look.warnung() : Look.text());
            inhalt.zeichnen(12f, false, Look.leise());
            ring.setLabelColor(Look.text());
            ring.setTrackColor(Look.haarlinie());
            verweis.faerben();
        }

        void leeren() {
            schlecht = false;
            offen = false;
            ring.setValueNoAnimation(0);
            zahlen.setText(" ");
            inhalt.setText(bereich.inhalt());
            faerben();
        }

        void setzen(Stand s, String problem) {
            long gesamt = s.gesamt(bereich);
            long gut = s.gut(bereich);
            schlecht = problem != null;
            offen = problem == null && gut < gesamt;
            LocalDateTime z = s.zuletzt(bereich);
            if (problem != null) {
                ring.setValueNoAnimation(0);
                zahlen.setText("Nicht gelesen: " + problem);
            } else {
                ring.setValueNoAnimation(gesamt == 0 ? 100 : (int) (100 * gut / gesamt));
                zahlen.setText(gesamt == 0 ? "nichts da, also nichts offen" : Zahlen.zahl(gut) + " von " + Zahlen.zahl(
                        gesamt) + " " + bereich.gut() + (z == null ? "" : " · zuletzt " + Zahlen.zeit(z)));
            }
            inhalt.setText(offen ? weg(bereich) : bereich.inhalt());
            faerben();
        }
    }

    // ------------------------------------------------------------------ Prüfklassen

    Kennzahl kennzahl(String ueberschrift) {
        return kennzahlen().stream().filter(k -> k.ueberschrift().equals(ueberschrift)).findFirst().orElse(null);
    }

    String zahlen(Bereich b) {
        return reihen.get(b).zahlen.getText();
    }

    String inhalt(Bereich b) {
        return reihen.get(b).inhalt.getText();
    }

    /** Wie voll der Ring eines Bereichs ist, 0 bis 1. */
    double ring(Bereich b) {
        return reihen.get(b).ring.getDisplayFill();
    }

    Verweis verweis(Bereich b) {
        return reihen.get(b).verweis;
    }

    Tafel<Offen> tafel() {
        return tafel;
    }

    String offenText() {
        return offenSatz.getText();
    }
}
