package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.dashboard.DashboardDienst.Bereich;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Laufzeilen;
import com.dan.mediadbstudio.dashboard.DashboardDienst.Stand;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;

/**
 * Das Dashboard für die Prüfungen von F3. Die Prüfklassen stehen in einem anderen Paket und kommen hierüber an das,
 * was das Modul nur seinem Paket zeigt.
 */
public final class F3Zugang {

    /** Wohin das Dashboard führen wollte, der Reihe nach; dazu die Meldungen. */
    public static final class Spuren {
        public final List<String> spruenge = Collections.synchronizedList(new ArrayList<>());
        public final List<String> meldungen = Collections.synchronizedList(new ArrayList<>());

        /** Der letzte Sprung; danach ist die Liste leer. */
        public String letzter() {
            String s = spruenge.isEmpty() ? "–" : String.join(" + ", spruenge);
            spruenge.clear();
            return s;
        }
    }

    private F3Zugang() {
    }

    private static DashboardModul d(Modul m) {
        return (DashboardModul) m;
    }

    /** Ein Dashboard, das seine Sprünge nur aufschreibt. */
    public static Modul merkend(Spuren spuren) {
        return new DashboardModul(new DashboardModul.Ziele() {
            @Override
            public void bibliothek(String tabelle, Long mediumId) {
                spuren.spruenge.add("Bibliothek " + tabelle + (mediumId == null ? "" : " " + mediumId));
            }

            @Override
            public void suche(String tabelle, String art, String format) {
                spuren.spruenge.add("Suche " + tabelle + " " + art + " " + format);
            }

            @Override
            public void abgleich(String tabelle, String quelle) {
                spuren.spruenge.add("Abgleich " + tabelle + " " + quelle);
            }

            @Override
            public void umlagern(String tabelle, String speicherart) {
                spuren.spruenge.add("Umlagern " + tabelle + " " + speicherart);
            }

            @Override
            public void umlagerprotokoll(String tabelle) {
                spuren.spruenge.add("Umlagerprotokoll " + tabelle);
            }

            @Override
            public void modul(String kennung) {
                spuren.spruenge.add("Modul " + kennung);
            }
        }, spuren.meldungen::add);
    }

    /** Ein Dashboard in einem eigenen Fenster, verbunden und gelesen. */
    public static Modul neu(Sitzung s, JFrame[] fenster, Spuren spuren, int breite, int hoehe) throws Exception {
        Modul[] m = new Modul[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = merkend(spuren);
            m[0].sitzungGeaendert(s);
            fenster[0] = new JFrame("F3 · Dashboard");
            fenster[0].getContentPane().setLayout(new BorderLayout());
            fenster[0].getContentPane().setBackground(Look.grund());    // wie im Dock des Hauptfensters
            fenster[0].getContentPane().add(m[0].ansicht(), BorderLayout.CENTER);
            fenster[0].setSize(breite, hoehe);
            fenster[0].setVisible(true);
            m[0].gezeigt();
        });
        warte(m[0], 0);
        return m[0];
    }

    public static void schliessen(Modul m, JFrame fenster) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            m.sitzungGeaendert(null);
            fenster.dispose();
        });
    }

    public static int lesungen(Modul m) {
        return d(m).lesungen();
    }

    /** Wartet, bis das Dashboard öfter gelesen hat als {@code vorher} und auch die Zeilen des Laufs da sind. */
    public static void warte(Modul m, int vorher) throws Exception {
        long ende = System.currentTimeMillis() + 60_000;
        while ((d(m).lesungen() <= vorher || d(m).arbeitet()) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    /** Liest neu, wie F5, und wartet. */
    public static void neuLesen(Modul m) throws Exception {
        int vorher = lesungen(m);
        SwingUtilities.invokeAndWait(() -> d(m).neuLesen());
        warte(m, vorher);
    }

    /** Verlangt dreimal hintereinander ein Lesen; nennt, wie oft gelesen wurde. */
    public static int dreimal(Modul m) throws Exception {
        int vorher = lesungen(m);
        SwingUtilities.invokeAndWait(() -> {
            d(m).neuLesen();
            d(m).neuLesen();
            d(m).neuLesen();
        });
        warte(m, vorher + 1);
        Thread.sleep(150);
        warte(m, vorher);
        return lesungen(m) - vorher;
    }

    public static void gezeigt(Modul m) throws Exception {
        int vorher = lesungen(m);
        SwingUtilities.invokeAndWait(m::gezeigt);
        warte(m, vorher);
    }

    // ------------------------------------------------------------------ was zu sehen ist

    /** Der Text statt der Reiter; {@code null}, wenn die Reiter da sind. */
    public static String leertext(Modul m) {
        return d(m).leertext();
    }

    public static String vorderer(Modul m) {
        return d(m).vorderer();
    }

    public static void reiter(Modul m, String titel) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).reiterWaehlen(titel));
    }

    public static String kopf(Modul m) {
        return d(m).uebersicht().kopfText();
    }

    /** Eine Kachel der Übersicht: „40 | 40 Filme | …“. */
    public static String kachel(Modul m, String titel) {
        Themenkachel k = d(m).uebersicht().kachel(titel);
        return k.zahl() + " | " + String.join(" | ", k.zeilen());
    }

    public static void kachelKlick(Modul m, String titel) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).uebersicht().kachel(titel).klicken());
    }

    private static Blatt blatt(Modul m, String reiter) {
        switch (reiter) {
            case DashboardModul.BESTAND:
                return d(m).bestand();
            case DashboardModul.SPEICHER:
                return d(m).speicher();
            case DashboardModul.LAEUFE:
                return d(m).laeufe();
            default:
                return d(m).zustand();
        }
    }

    /** Die Kennzahlen eines Reiters: „Medien 43 (40 Filme, 3 Töne) · …“. */
    public static String kennzahlen(Modul m, String reiter) {
        List<String> l = new ArrayList<>();
        for (Kennzahl k : blatt(m, reiter).kennzahlen()) {
            l.add(k.ueberschrift() + " " + k.angezeigt() + " (" + k.untertitel() + ")");
        }
        return String.join(" · ", l);
    }

    /** Was in der Statuszeile unter einer Kennzahl steht, und ob sie in der Mini-Form gezeigt ist. */
    public static boolean mini(Modul m, String reiter) {
        return blatt(m, reiter).kennzahlen().get(0).mini();
    }

    public static void kennzahlKlick(Modul m, String reiter, String ueberschrift) throws Exception {
        SwingUtilities.invokeAndWait(() -> blatt(m, reiter).kennzahlen().stream().filter(k -> k.ueberschrift().equals(
                ueberschrift)).findFirst().orElseThrow().klicken());
    }

    /** Die Tabellen: OFFEN_KURZ (Übersicht), TABELLEN, FORMATE, GROESSTE, DOPPELTE, LAEUFE, ZEILEN, OFFEN. */
    private static Tafel<?> tafel(Modul m, String name) {
        switch (name) {
            case "OFFEN_KURZ":
                return d(m).uebersicht().tafel();
            case "TABELLEN":
                return d(m).bestand().tafel();
            case "FORMATE":
                return d(m).bestand().formate();
            case "GROESSTE":
                return d(m).speicher().groesste();
            case "DOPPELTE":
                return d(m).speicher().doppelte();
            case "LAEUFE":
                return d(m).laeufe().tafel();
            case "ZEILEN":
                return d(m).laeufe().zeilen();
            default:
                return d(m).zustand().tafel();
        }
    }

    /** Die Zeilen einer Tabelle, wie sie zu lesen sind. */
    public static List<String> zeilen(Modul m, String name) throws Exception {
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> texte(tafel(m, name), l));
        return l;
    }

    private static <T> void texte(Tafel<T> t, List<String> l) {
        for (T z : t.angezeigt()) {
            l.add(zeile(t, z));
        }
    }

    private static <T> String zeile(Tafel<T> t, T z) {
        List<String> s = new ArrayList<>();
        for (int i = 0; i < t.tabelle().getColumnCount(); i++) {
            String x = t.text(z, i);
            s.add(x == null ? "–" : x);
        }
        return String.join(" | ", s);
    }

    /** Doppelklick auf die erste Zeile, die {@code teil} enthält; {@code false}, wenn es keine gibt. */
    public static boolean doppelklick(Modul m, String name, String teil) throws Exception {
        boolean[] ja = new boolean[1];
        SwingUtilities.invokeAndWait(() -> ja[0] = doppelt(tafel(m, name), teil));
        return ja[0];
    }

    private static <T> boolean doppelt(Tafel<T> t, String teil) {
        return t.doppelklicke(z -> zeile(t, z).contains(teil));
    }

    /** Klick auf den ersten Lauf, dessen Zeile {@code teil} enthält; wartet auf seine Zeilen. */
    public static boolean lauf(Modul m, String teil) throws Exception {
        boolean[] ja = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            Tafel<DashboardDienst.Lauf> t = d(m).laeufe().tafel();
            ja[0] = t.klicke(z -> zeile(t, z).contains(teil));
        });
        warte(m, lesungen(m) - 1);
        return ja[0];
    }

    /** Der gewählte Lauf: Satz, Hinweis, Balken, Verweis, Satz über den Zeilen. */
    public static String gewaehlterLauf(Modul m) {
        LaeufeAnsicht l = d(m).laeufe();
        List<String> b = new ArrayList<>();
        for (Querbalken.Zeile z : l.ergebnisse().zeilen()) {
            b.add(z.name() + " " + z.text());
        }
        return l.laufText() + (l.laufHinweis() == null ? "" : " | " + l.laufHinweis()) + " | " + (b.isEmpty() ? l
                .ergebnisse().leertext() : String.join(", ", b)) + " | " + (l.oeffnen().isVisible() ? l.oeffnen()
                        .getText() : "ohne Verweis") + " | " + l.zeilenText();
    }

    public static void laufOeffnen(Modul m) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).laeufe().oeffnen().klicken());
    }

    /** Der Verlauf der Läufe: Tage und Reihen. */
    public static String tage(Modul m) {
        return d(m).laeufe().tageImBild() + " " + d(m).laeufe().reihenImBild();
    }

    public static void tagWaehlen(Modul m, int rubrik, int reihe) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).laeufe().balkenWaehlen(rubrik, reihe));
        warte(m, lesungen(m) - 1);
    }

    private static Querbalken querbalken(Modul m, String name) {
        switch (name) {
            case "SPEICHERARTEN":
                return d(m).bestand().speicher();
            case "TEILE":
                return d(m).speicher().teile();
            case "JE_TABELLE":
                return d(m).speicher().jeTabelle();
            default:
                return d(m).speicher().ordner();
        }
    }

    /** Waagerechte Balken: SPEICHERARTEN, TEILE, JE_TABELLE oder ORDNER – Name und Beschriftung. */
    public static String balken(Modul m, String name) {
        List<String> l = new ArrayList<>();
        for (Querbalken.Zeile z : querbalken(m, name).zeilen()) {
            l.add(z.name() + ": " + z.text());
        }
        return String.join(" · ", l);
    }

    public static boolean balkenKlick(Modul m, String name, String schluessel) throws Exception {
        boolean[] ja = new boolean[1];
        SwingUtilities.invokeAndWait(() -> ja[0] = querbalken(m, name).klicken(schluessel));
        return ja[0];
    }

    /** Das Diagramm der Arten: Titel, Rubriken, Mediatabellen und ob eine Legende da ist. */
    public static String arten(Modul m) {
        BestandAnsicht b = d(m).bestand();
        return b.artenTitel() + " " + b.rubriken() + " " + b.reihen().stream().map(DashboardDienst.Tabelle::name).toList()
                + (b.mitLegende() ? " mit Legende" : " ohne Legende");
    }

    public static void artKlick(Modul m, int rubrik, int reihe) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).bestand().balkenWaehlen(rubrik, reihe));
    }

    public static void segmentKlick(Modul m, int i) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).bestand().segmentWaehlen(i));
    }

    public static String verlauf(Modul m) {
        return d(m).bestand().verlaufText();
    }

    /** Ein Bereich des Zustands: „80 % | 4 von 5 … | was zu tun ist“. */
    public static String bereich(Modul m, String name) {
        Bereich b = Bereich.valueOf(name);
        ZustandAnsicht z = d(m).zustand();
        return Math.round(z.ring(b) * 100) + " % | " + z.zahlen(b) + " | " + z.inhalt(b);
    }

    public static void bereichKlick(Modul m, String name) throws Exception {
        SwingUtilities.invokeAndWait(() -> d(m).zustand().verweis(Bereich.valueOf(name)).klicken());
    }

    // ------------------------------------------------------------------ Stand und Bericht

    public static String bericht(Modul m) throws Exception {
        String[] t = new String[1];
        SwingUtilities.invokeAndWait(() -> t[0] = d(m).bericht());
        return t[0];
    }

    public static boolean berichtSichern(Modul m, File f) throws Exception {
        boolean[] ja = new boolean[1];
        SwingUtilities.invokeAndWait(() -> ja[0] = d(m).berichtSichern(f));
        return ja[0];
    }

    public static Stand stand(Modul m) {
        return d(m).stand();
    }

    /** Liest den Stand ohne Oberfläche. */
    public static Stand stand(Sitzung s) throws Exception {
        return s.jetzt("Dashboard lesen", DashboardDienst::lesen);
    }

    public static Laufzeilen laufzeilen(Sitzung s, String was, long id) throws Exception {
        return s.jetzt("Zeilen eines Laufs", a -> DashboardDienst.laufzeilen(a, was, id));
    }

    public static String berichtText(String wer, String studio, Stand s) {
        return Bericht.text(wer, studio, s);
    }

    // ------------------------------------------------------------------ Auslegung

    /**
     * Was bei dieser Fenstergröße nicht frei steht, in allen fünf Reitern: Teile, die über den Rand ihres Platzes
     * ragen oder übereinander liegen; Überschriften, Kennzahlen und Verweise ohne Höhe; Text, der gekürzt ist.
     */
    public static List<String> auslegung(Modul m, JFrame fenster, int breite, int hoehe) throws Exception {
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> fenster.setSize(breite, hoehe));
        String vorher = vorderer(m);
        for (String r : DashboardModul.REITER) {
            reiter(m, r);
            for (int i = 0; i < 5; i++) {
                Thread.sleep(50);
                SwingUtilities.invokeAndWait(() -> {
                });
            }
            SwingUtilities.invokeAndWait(() -> pruefe(r, r.equals(DashboardModul.UEBERSICHT) ? d(m).uebersicht()
                    : blatt(m, r), l));
        }
        reiter(m, vorher);
        return l;
    }

    private static String name(Component c) {
        return c instanceof Textzeile t ? "„" + t.getText() + "“" : c instanceof Kennzahl k ? k.ueberschrift() : c
                .getClass().getSimpleName();
    }

    private static void pruefe(String wo, Container c, List<String> l) {
        if (c instanceof JTable || c instanceof Tafel) {
            return;
        }
        List<Component> da = new ArrayList<>();
        for (Component k : c.getComponents()) {
            if (!k.isVisible()) {
                continue;
            }
            boolean leer = k instanceof Textzeile t && t.getText().isBlank();
            if (!(c instanceof JViewport) && !leer) {
                if (k.getX() < 0 || k.getY() < 0 || k.getX() + k.getWidth() > c.getWidth() + 1 || k.getY() + k.getHeight()
                        > c.getHeight() + 1) {
                    l.add(wo + ": " + name(k) + " ragt über " + name(c));
                }
                if (k instanceof Textzeile && (k.getHeight() < k.getPreferredSize().height - 1 || k.getWidth() < 8)) {
                    l.add(wo + ": " + name(k) + " ohne Platz");
                }
                if (k instanceof Textzeile && k.getWidth() < k.getPreferredSize().width - 3) {
                    l.add(wo + ": " + name(k) + " gekürzt");
                }
                for (Component v : da) {
                    Rectangle schnitt = v.getBounds().intersection(k.getBounds());
                    if (schnitt.width > 1 && schnitt.height > 1) {
                        l.add(wo + ": " + name(k) + " über " + name(v));
                    }
                }
                da.add(k);
            }
            if (k instanceof Container u) {
                pruefe(wo, u, l);
            }
        }
    }

    /**
     * Malt jedes Bauteil der fünf Reiter mit einem Ausschnitt in seiner Mitte und sieht nach, ob außerhalb etwas steht
     * (seit 0.14.2). Beim Rollen ist der Ausschnitt das, was vom Bauteil zu sehen ist – wer ihn verlässt, malt über
     * Kennzahlen und Reiter.
     */
    public static List<String> ausserhalb(Modul m) throws Exception {
        List<String> l = new ArrayList<>();
        String vorher = vorderer(m);
        for (String r : DashboardModul.REITER) {
            reiter(m, r);
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.RepaintManager rm = javax.swing.RepaintManager.currentManager(null);
                boolean puffer = rm.isDoubleBufferingEnabled();
                rm.setDoubleBufferingEnabled(false);
                try {
                    ausserhalb(r, r.equals(DashboardModul.UEBERSICHT) ? d(m).uebersicht() : blatt(m, r), l);
                } finally {
                    rm.setDoubleBufferingEnabled(puffer);
                }
            });
        }
        reiter(m, vorher);
        return l;
    }

    private static void ausserhalb(String wo, Component c, List<String> l) {
        int w = c.getWidth();
        int h = c.getHeight();
        if (!c.isVisible() || w < 8 || h < 8) {
            return;
        }
        java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = b.createGraphics();
        Rectangle mitte = new Rectangle(w / 4, h / 4, w / 2, h / 2);
        g.setClip(mitte);
        c.paint(g);
        g.dispose();
        int[] p = b.getRGB(0, 0, w, h, null, 0, w);
        int daneben = 0;
        for (int i = 0; i < p.length; i++) {
            if (p[i] != 0 && !mitte.contains(i % w, i / w)) {
                daneben++;
            }
        }
        List<String> innen = new ArrayList<>();
        if (c instanceof Container u) {
            for (Component k : u.getComponents()) {
                ausserhalb(wo, k, innen);
            }
        }
        // schuld ist das innerste Bauteil: Was darüber liegt, malt nur mit, was dieses malt
        if (daneben > 0 && innen.isEmpty()) {
            l.add(wo + ": " + name(c) + " malt " + daneben + " Punkte außerhalb");
        }
        l.addAll(innen);
    }

    /** Rollt den vorderen Reiter ganz nach unten ({@code true}) oder oben. */
    public static void rolle(Modul m, String reiter, boolean unten) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JViewport v = viewport(reiter.equals(DashboardModul.UEBERSICHT) ? d(m).uebersicht() : blatt(m, reiter));
            v.setViewPosition(new java.awt.Point(0, unten ? Math.max(0, v.getView().getHeight() - v.getHeight()) : 0));
        });
    }

    private static JViewport viewport(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof JViewport v) {
                return v;
            }
            if (k instanceof Container u) {
                JViewport v = viewport(u);
                if (v != null) {
                    return v;
                }
            }
        }
        return null;
    }
}
