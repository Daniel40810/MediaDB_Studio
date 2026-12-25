package com.dan.mediadbstudio.betrachter.dokument;

import com.dan.fbutton.FButton;
import com.dan.fcombobox.FComboBox;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.mediadbstudio.betrachter.Zoombar;
import com.dan.mediadbstudio.betrachter.dokument.pdf.PdfAnsicht;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Pfeil;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.oberflaeche.Suchfeld;
import com.dan.mediadbstudio.oberflaeche.Umbruchleiste;
import java.awt.BorderLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;

/**
 * Ein Dokument im Betrachter (Entscheidung 7 zu Stufe D), mit den Ansichten aus ORD_Studio: Text mit
 * Zeilennummern, CSV als Tabelle, HTML und RTF gerendert, XML als Baum, PDF in Seiten. Jede Art hat ihre
 * Darstellungen zum Umschalten; die Suche (Strg+F, F3, Umschalt+F3) wirkt in der, die vorn ist. Bei Text lässt sich
 * der Zeichensatz von Hand wählen.
 *
 * <p>Gegenüber {@code DokumentAnsicht} aus ORD_Studio fehlen die Seitenleiste mit den Befunden der Engine, die
 * GPX-Spur, die Objekte eines PDF und der Sprung zu Fundstellen der Volltextsuche (der kommt mit Stufe E).</p>
 */
public final class DokumentAnsicht extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Eine Darstellung. */
    private record Modus(String kennung, String text, Supplier<JComponent> ansicht, Durchsuchbar suche) {
    }

    private final Dokumentdaten daten;
    private final transient Consumer<String> melden;
    private final Map<String, Modus> modi = new LinkedHashMap<>();
    private final Schalterleiste modusWahl = new Schalterleiste(true);
    private final Schalterleiste anzeige = new Schalterleiste(false);
    private final Schalterleiste kopfWahl = new Schalterleiste(false);
    private final FComboBox zeichensatz;
    private final Suchfeld suchfeld = new Suchfeld("Im Dokument suchen (Strg+F)");
    private final JLabel trefferText = new JLabel(" ");
    private final FButton vorige = Pfeil.knopf(Pfeil.Richtung.LINKS, "voriger Treffer (Umschalt+F3)");
    private final FButton naechste = Pfeil.knopf(Pfeil.Richtung.RECHTS, "nächster Treffer (F3)");
    private final JLabel info = new JLabel(" ");
    private final JPanel mitte = new JPanel(new BorderLayout());
    private final Umbruchleiste werkzeuge = new Umbruchleiste(6, 4, new Insets(6, 6, 6, 6));
    private final List<Textflaeche> textflaechen = new ArrayList<>();
    private final List<JComponent> pdfWerkzeuge = new ArrayList<>();
    private final transient FTheme.ThemeListener themenBeobachter = t -> faerben();
    private boolean still;
    private String modus;
    private transient Suchmuster muster = Suchmuster.text("");
    private int treffer;
    private int vorn = -1;

    // je Art
    private Textflaeche text;
    private CsvTabelle tabelle;
    private HtmlAnsicht html;
    private XmlBaumflaeche baum;
    private PdfAnsicht pdf;

    /**
     * @param melden Text für die Meldezeile des Reiters ({@code null} leert)
     */
    public DokumentAnsicht(Dokumentdaten daten, Consumer<String> melden) {
        super(new BorderLayout());
        this.daten = daten;
        this.melden = melden == null ? t -> { } : melden;
        List<String> saetze = new ArrayList<>();
        if (daten.art().textbasiert()) {
            saetze.add(daten.erkannt());
            for (String z : Klartext.ZEICHENSAETZE) {
                if (!z.equalsIgnoreCase(daten.erkannt())) {
                    saetze.add(z);
                }
            }
        }
        zeichensatz = new FComboBox(saetze.toArray());
        zeichensatz.setPreferredSize(new java.awt.Dimension(190, 30));
        zeichensatz.setToolTipText("Zeichensatz – erkannt: " + daten.erkannt() + (daten.geraten ? " (vom Studio geraten)"
                : " (ORDX-Engine)"));
        zeichensatz.addActionListener(e -> {
            Object z = zeichensatz.getSelectedItem();
            if (!still && z != null && !z.toString().equals(daten.gewaehlt())) {
                setzeZeichensatz(z.toString());
            }
        });
        anzeige.setzen(List.of(new Schalterleiste.Schalter("steuer", "Steuerzeichen"),
                new Schalterleiste.Schalter("umbruch", "Umbruch")));
        anzeige.beobachten(this::anzeigeAnwenden);
        kopfWahl.setzen(List.of(new Schalterleiste.Schalter("kopf", "Kopfzeile")));
        kopfWahl.beobachten(() -> {
            if (!still && daten.art() == Dokumentart.CSV) {
                bauen(modus);
            }
        });
        modusWahl.beobachten(() -> {
            if (!still && modusWahl.gewaehlt() != null) {
                setzeModus(modusWahl.gewaehlt());
            }
        });
        suchfeld.beiAenderung(() -> {
            if (!still) {
                muster = Suchmuster.text(suchfeld.getText());
                suchen0();
            }
        });
        suchfeld.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "dok.weiter");
        suchfeld.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), "dok.zurueck");
        suchfeld.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "dok.leeren");
        suchfeld.getActionMap().put("dok.weiter", aktion(this::weiter));
        suchfeld.getActionMap().put("dok.zurueck", aktion(this::zurueck));
        suchfeld.getActionMap().put("dok.leeren", aktion(() -> suchfeld.setText("")));
        vorige.addActionListener(e -> zurueck());
        naechste.addActionListener(e -> weiter());

        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        kopf.add(werkzeuge, BorderLayout.CENTER);
        info.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 12));
        kopf.add(info, BorderLayout.EAST);
        mitte.setOpaque(false);
        add(kopf, BorderLayout.NORTH);
        add(mitte, BorderLayout.CENTER);
        bauen(null);
        faerben();
    }

    private static AbstractAction aktion(Runnable r) {
        return new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        };
    }

    @Override
    public void addNotify() {
        super.addNotify();
        FTheme.getInstance().addThemeListener(themenBeobachter);
        faerben();
    }

    @Override
    public void removeNotify() {
        FTheme.getInstance().removeThemeListener(themenBeobachter);
        super.removeNotify();
    }

    private void faerben() {
        setBackground(Look.grund());
        for (JLabel l : List.of(trefferText, info)) {
            l.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(12f));
            l.setForeground(Look.leise());
        }
        repaint();
    }

    // ------------------------------------------------------------------ Aufbau

    /** Baut die Darstellungen (neu, z. B. nach einem Wechsel des Zeichensatzes). */
    private void bauen(String modusVorher) {
        modi.clear();
        textflaechen.clear();
        text = null;
        tabelle = null;
        html = null;
        baum = null;
        Klartext k = daten.klartext();
        switch (daten.art()) {
            case TEXT -> {
                text = flaeche(k);
                Textflaeche t = text;
                modi.put("text", new Modus("text", "Text", t::mitRand, t));
            }
            case CSV -> {
                boolean kopfAn = kopfWahl.istAn("kopf") || modusVorher == null && daten.csv().kopfVermutet();
                tabelle = new CsvTabelle(daten.csv(), kopfAn);
                still = true;
                kopfWahl.setzeAn(tabelle.kopf() ? Set.of("kopf") : Set.of());
                still = false;
                text = flaeche(k);
                CsvTabelle tb = tabelle;
                Textflaeche t = text;
                modi.put("tabelle", new Modus("tabelle", "Tabelle", () -> tb, tb));
                modi.put("text", new Modus("text", "Text", t::mitRand, t));
            }
            case HTML, RTF -> {
                html = new HtmlAnsicht(daten, melden);
                text = flaeche(k);
                HtmlAnsicht h = html;
                Textflaeche t = text;
                JComponent quelle = t.mitRand();
                modi.put("gerendert", new Modus("gerendert", "Gerendert", () -> h, h));
                modi.put("quelltext", new Modus("quelltext", "Quelltext", () -> quelle, t));
            }
            case XML -> {
                text = flaeche(k);
                baum = new XmlBaumflaeche(daten.xml());
                Textflaeche t = text;
                XmlBaumflaeche b = baum;
                JComponent klar = t.mitRand();
                baum.beiSprung(x -> {
                    setzeModus("klartext");
                    t.zeigeZeile(x.zeile(), x.spalte());
                });
                modi.put("baum", new Modus("baum", "Baum", () -> b, b));
                modi.put("klartext", new Modus("klartext", "Klartext", () -> klar, t));
                if (!daten.xml().wohlgeformt()) {
                    t.markiereFehler(daten.xml().fehlerZeile(), daten.xml().fehlerSpalte());
                }
            }
            case PDF -> {
                if (pdf == null) {
                    pdf = new PdfAnsicht(daten.pdf());
                    taste(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), "pdf.weiter",
                            () -> pdf.zeigeSeite(pdf.seite() + 1));
                    taste(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), "pdf.zurueck",
                            () -> pdf.zeigeSeite(pdf.seite() - 1));
                }
                PdfAnsicht p = pdf;
                modi.put("seiten", new Modus("seiten", "Seiten", () -> p, p));
            }
            default -> {
            }
        }
        List<Schalterleiste.Schalter> s = new ArrayList<>();
        for (Modus m : modi.values()) {
            s.add(new Schalterleiste.Schalter(m.kennung(), m.text()));
        }
        still = true;
        try {
            modusWahl.setzen(s);
        } finally {
            still = false;
        }
        werkzeugeSetzen();
        String start = modusVorher != null && modi.containsKey(modusVorher) ? modusVorher : vorgabeModus();
        modus = null;
        setzeModus(start);
        anzeigeAnwenden();
    }

    private String vorgabeModus() {
        return switch (daten.art()) {
            case HTML, RTF -> "gerendert";
            case XML -> daten.xml().wohlgeformt() ? "baum" : "klartext";
            case CSV -> "tabelle";
            case PDF -> "seiten";
            default -> "text";
        };
    }

    private Textflaeche flaeche(Klartext k) {
        Textflaeche t = new Textflaeche(k);
        textflaechen.add(t);
        return t;
    }

    private void taste(KeyStroke k, String name, Runnable r) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(k, name);
        getActionMap().put(name, aktion(r));
    }

    private void werkzeugeSetzen() {
        werkzeuge.removeAll();
        if (modi.size() > 1) {
            werkzeuge.add(modusWahl);
        }
        if (daten.art() == Dokumentart.CSV) {
            werkzeuge.add(kopfWahl);
        }
        if (daten.art() == Dokumentart.PDF) {
            if (pdfWerkzeuge.isEmpty()) {
                pdfWerkzeuge.addAll(pdf.werkzeuge());
            }
            for (JComponent c : pdfWerkzeuge) {
                werkzeuge.add(c);
            }
        }
        if (daten.art().textbasiert()) {
            werkzeuge.add(anzeige);
            still = true;
            zeichensatz.setSelectedItem(daten.gewaehlt());
            still = false;
            werkzeuge.add(zeichensatz);
        }
        werkzeuge.add(suchfeld);
        werkzeuge.add(trefferText);
        werkzeuge.add(vorige);
        werkzeuge.add(naechste);
        info.setText(infoText());
        List<String> w = daten.warnungen();
        info.setToolTipText(w.isEmpty() ? null : String.join(" · ", w));
        werkzeuge.revalidate();
        werkzeuge.repaint();
    }

    /** Art, Zeichensatz und Zeilenende oder Seitenzahl, Größe – was rechts in der Leiste steht. */
    public String infoText() {
        StringBuilder sb = new StringBuilder(daten.art().text());
        if (daten.art().textbasiert()) {
            sb.append(" · ").append(daten.gewaehlt()).append(" · ").append(daten.klartext().zeilenende()).append(" · ")
                    .append(daten.klartext().zeilen()).append(daten.klartext().zeilen() == 1 ? " Zeile" : " Zeilen");
        } else if (daten.pdf() != null) {
            sb.append(' ').append(daten.pdf().version() == null ? "?" : daten.pdf().version()).append(" · ")
                    .append(daten.pdf().seitenzahl()).append(daten.pdf().seitenzahl() == 1 ? " Seite" : " Seiten");
        }
        sb.append(" · ").append(groesse(daten.roh().length));
        int w = daten.warnungen().size();
        return w == 0 ? sb.toString() : sb.append(" · ").append(w).append(w == 1 ? " Warnung" : " Warnungen").toString();
    }

    private static String groesse(long b) {
        if (b < 1024) {
            return b + " Byte";
        }
        double kb = b / 1024.0;
        return kb < 1024 ? String.format(Locale.GERMANY, "%.1f KB", kb) : String.format(Locale.GERMANY, "%.1f MB",
                kb / 1024.0);
    }

    // ------------------------------------------------------------------ Modus, Zeichensatz, Anzeige

    /** Zeigt eine Darstellung, z. B. {@code tabelle}, {@code klartext}, {@code seiten}. */
    public void setzeModus(String k) {
        Modus m = modi.get(k);
        if (m == null || k.equals(modus)) {
            return;
        }
        modus = k;
        still = true;
        try {
            modusWahl.setzeAn(Set.of(k));
        } finally {
            still = false;
        }
        mitte.removeAll();
        mitte.add(m.ansicht().get(), BorderLayout.CENTER);
        mitte.revalidate();
        mitte.repaint();
        if (isShowing()) {
            // erst auslegen, dann rollen: vorher hat die neue Darstellung noch keine Breite
            validate();
        }
        suchen0();
    }

    public String modus() {
        return modus;
    }

    /** Die Kennungen der Darstellungen in ihrer Reihenfolge. */
    public List<String> modi() {
        return new ArrayList<>(modi.keySet());
    }

    /** Dekodiert neu und baut die Darstellungen neu auf. */
    public void setzeZeichensatz(String z) {
        if (!daten.art().textbasiert() || z.equals(daten.gewaehlt())) {
            return;
        }
        Dokumentleser.dekodieren(daten, z);
        bauen(modus);
        melden.accept("Zeichensatz " + z + (z.equalsIgnoreCase(daten.erkannt()) ? " (erkannt)"
                : " von Hand (erkannt " + daten.erkannt() + ")"));
    }

    private void anzeigeAnwenden() {
        boolean st = anzeige.istAn("steuer");
        boolean um = anzeige.istAn("umbruch");
        for (Textflaeche t : textflaechen) {
            t.setzeSteuerzeichen(st);
            if (t.getLineWrap() != um) {
                t.setzeUmbruch(um);
            }
        }
    }

    /** Umbruch (wie der Schalter). */
    public void setzeUmbruch(boolean ja) {
        if (anzeige.istAn("umbruch") != ja) {
            anzeige.umschalten("umbruch");
        }
    }

    /** Kopfzeile der CSV-Tabelle (wie der Schalter). */
    public void setzeKopfzeile(boolean ja) {
        if (kopfWahl.istAn("kopf") != ja) {
            kopfWahl.umschalten("kopf");
        }
    }

    // ------------------------------------------------------------------ Suche

    /** Strg+F: ins Suchfeld. */
    public void suchen() {
        suchfeld.requestFocusInWindow();
        suchfeld.selectAll();
    }

    /** Sucht ein Muster (wie Tippen ins Suchfeld) und liefert die Zahl der Treffer. */
    public int suchen(String wonach) {
        suchfeld.setText(wonach);
        return treffer;
    }

    private void suchen0() {
        Modus m = modus == null ? null : modi.get(modus);
        treffer = m == null || m.suche() == null ? 0 : m.suche().suchen(muster);
        vorn = treffer > 0 ? 0 : -1;
        if (treffer > 0) {
            m.suche().zeigeTreffer(vorn);
        }
        trefferZeigen();
    }

    private void trefferZeigen() {
        trefferText.setText(muster.leer() ? " " : treffer == 0 ? "kein Treffer" : (vorn + 1) + " von " + treffer);
        trefferText.setForeground(!muster.leer() && treffer == 0 ? Look.fehler() : Look.leise());
        vorige.setEnabled(treffer > 1);
        naechste.setEnabled(treffer > 1);
    }

    /** F3: zum nächsten Treffer. */
    public void weiter() {
        springen(1);
    }

    /** Umschalt+F3: zum vorigen Treffer. */
    public void zurueck() {
        springen(-1);
    }

    private void springen(int richtung) {
        Modus m = modus == null ? null : modi.get(modus);
        if (m == null || m.suche() == null || treffer == 0) {
            return;
        }
        vorn = Math.floorMod(vorn + richtung, treffer);
        m.suche().zeigeTreffer(vorn);
        trefferZeigen();
    }

    public int treffer() {
        return treffer;
    }

    /** Der Treffer, der vorn ist (ab 0), oder -1. */
    public int trefferVorn() {
        return vorn;
    }

    public String trefferText() {
        return trefferText.getText();
    }

    // ------------------------------------------------------------------ für Reiter und Prüfklassen

    public Dokumentdaten daten() {
        return daten;
    }

    public Textflaeche textflaeche() {
        return text;
    }

    public CsvTabelle tabelle() {
        return tabelle;
    }

    public HtmlAnsicht html() {
        return html;
    }

    public XmlBaumflaeche baum() {
        return baum;
    }

    public PdfAnsicht pdf() {
        return pdf;
    }

    /** Worauf Strg+0, Strg+1, Strg+Plus und Strg+Minus wirken: die PDF-Seiten, sonst nichts. */
    public Zoombar zoombar() {
        return "seiten".equals(modus) ? pdf : null;
    }
}
