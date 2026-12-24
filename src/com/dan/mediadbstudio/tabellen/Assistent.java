package com.dan.mediadbstudio.tabellen;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcodeeditor.FCodeEditor;
import com.dan.fcodeeditor.FCodeLanguage;
import com.dan.ficons.FIconType;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.ftable.FTable;
import com.dan.fwizard.DefaultFWizardModel;
import com.dan.fwizard.FWizard;
import com.dan.fwizard.FWizardStep;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Langfeld;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Der Assistent für eine Mediatabelle (Entscheidungen 10 und 11 zu Stufe B) in
 * vier Schritten: Name und Titel, eigene Spalten, DDL-Vorschau, Anlegen.
 *
 * <p>Schrittanzeige und Seitenwechsel kommen von {@link FWizard}. Seine eigenen
 * Schalter „Zurück“ und „Weiter“ sind ausgeblendet: Ein Schritt geht erst
 * weiter, wenn die Datenbank geantwortet hat, und das läuft auf dem Faden der
 * Sitzung, nicht auf dem der Oberfläche.</p>
 *
 * <p>Der Entwurf steht ab Schritt 1 im Katalog. Wer den Assistenten schließt,
 * findet ihn in der Liste der Mediatabellen und setzt ihn dort fort.</p>
 */
public final class Assistent extends JPanel {

    static final String[] SCHRITTE = {"Name und Titel", "Eigene Spalten", "DDL-Vorschau", "Anlegen"};

    private final transient Sitzung sitzung;
    private final transient Runnable geaendert;
    private transient Runnable schliessen = () -> {
    };

    final DefaultFWizardModel modell = new DefaultFWizardModel();
    private final FWizard wizard = new FWizard();

    // Schritt 1
    final Kurzfeld name = new Kurzfeld("NAME, z. B. FOTO", 220, true);
    final Kurzfeld titel = new Kurzfeld("Titel, z. B. Fotos", 420, false);
    final Langfeld beschreibung = new Langfeld("Wozu die Mediatabelle dient (freiwillig)", 3);
    // Schritt 2
    final FTable spaltenTabelle = new FTable();
    final Spaltenmaske maske = new Spaltenmaske();
    final FButton neueSpalte = new FButton("Neue Spalte");
    final FButton uebernehmen = new FButton("Übernehmen");
    final FButton spalteWeg = new FButton("Entfernen");
    final FButton hoch = new FButton("Nach oben");
    final FButton runter = new FButton("Nach unten");
    // Schritt 3 und 4
    final FCodeEditor ddl = new FCodeEditor();
    final JLabel zusammenfassung = new JLabel(" ");
    final JLabel ergebnis = new JLabel(" ");
    // Fuß
    final JLabel meldung = new JLabel(" ");
    final FButton zurueck = new FButton("Zurück");
    final FButton weiter = new FButton("Weiter");
    final FButton abbrechen = new FButton("Schließen");

    private String tabelle;
    private boolean gespeichert;
    private boolean angelegt;
    private boolean beschaeftigt;
    private transient List<Spalte> spalten = new ArrayList<>();

    /**
     * @param entwurf   ein Entwurf, der fortgesetzt wird, oder {@code null} für eine neue Mediatabelle
     * @param geaendert läuft, wenn sich der Katalog geändert hat
     */
    public Assistent(Sitzung sitzung, Mediatabelle entwurf, Runnable geaendert) {
        super(new BorderLayout());
        this.sitzung = sitzung;
        this.geaendert = geaendert == null ? () -> {
        } : geaendert;
        bauen();
        if (entwurf != null) {
            tabelle = entwurf.name();
            gespeichert = true;
            name.setze(entwurf.name());
            name.setEnabled(false);
            titel.setze(entwurf.titel());
            beschreibung.setze(entwurf.beschreibung() == null ? "" : entwurf.beschreibung());
            zeigeSpalten(entwurf);
            modell.next();
        }
        nachSchritt();
    }

    /** Zeigt den Assistenten als Dialog; kehrt zurück, wenn er geschlossen ist. */
    public static void zeigen(Frame besitzer, Sitzung sitzung, Mediatabelle entwurf, Runnable geaendert) {
        FDialog dialog = new FDialog(besitzer, entwurf == null ? "Neue Mediatabelle" : "Entwurf " + entwurf.name()
                + " fortsetzen", true);
        dialog.setLogoType(FIconType.DATABASE);
        Assistent a = new Assistent(sitzung, entwurf, geaendert);
        a.schliessen = dialog::dispose;
        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout());
        inhalt.add(a, BorderLayout.CENTER);
        dialog.setComponentPaneColor(Look.grund());
        dialog.setPreferredDialogSize(new Dimension(980, 680));
        Faerber.faerbe(dialog.getRootPane());
        a.faerben();
        dialog.pack();
        dialog.setLocationRelativeTo(besitzer);
        dialog.setVisible(true);
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    int schritt() {
        return modell.getCurrentIndex();
    }

    boolean beschaeftigt() {
        return beschaeftigt;
    }

    boolean gespeichert() {
        return gespeichert;
    }

    boolean angelegt() {
        return angelegt;
    }

    String tabelle() {
        return tabelle;
    }

    List<Spalte> spalten() {
        return spalten;
    }

    // ------------------------------------------------------------------ Schritte

    /** „Weiter“: prüft den Schritt, fragt die Datenbank und geht erst danach weiter. */
    void weiter() {
        if (beschaeftigt) {
            return;
        }
        int i = modell.getCurrentIndex();
        if (i == 0) {
            String n = name.getText().trim().toUpperCase(Locale.ROOT);
            String t = titel.getText().trim();
            String b = beschreibung.getText().trim().isEmpty() ? null : beschreibung.getText().trim();
            String f = TabellenDienst.nameFehler(n, 20, "der Mediatabelle");
            if (f == null && n.startsWith("MDB_")) {
                f = "Namen, die mit MDB_ beginnen, gehören dem Katalog.";
            }
            name.setzeUngueltig(f != null);
            if (f == null && (t.isEmpty() || t.length() > 200)) {
                f = "Die Mediatabelle braucht einen Titel von höchstens 200 Zeichen.";
                titel.setzeUngueltig(true);
            } else {
                titel.setzeUngueltig(false);
            }
            if (f != null) {
                melde(f, true);
                return;
            }
            boolean neu = !gespeichert;
            tue(neu ? "Entwurf " + n + " anlegen" : "Titel von " + n + " ändern", a -> {
                if (neu) {
                    TabellenDienst.entwerfen(a, n, t, b);
                } else {
                    TabellenDienst.titelAendern(a, n, t, b);
                }
                return TabellenDienst.lesen(a);
            }, stand -> {
                gespeichert = true;
                tabelle = n;
                name.setEnabled(false);
                zeigeSpalten(stand.tabelle(n));
                geaendert.run();
                modell.next();
                melde(neu ? "Der Entwurf " + n + " steht im Katalog." : " ", false);
            });
        } else if (i == 1) {
            tue("DDL von " + tabelle + " lesen", a -> TabellenDienst.ddl(a, tabelle), text -> {
                ddl.setText(text == null ? "" : text);
                modell.next();
            });
        } else if (i == 2) {
            modell.next();
            nachSchritt();
        } else if (!angelegt) {
            tue("Mediatabelle " + tabelle + " anlegen", a -> {
                TabellenDienst.anlegen(a, tabelle);
                return TabellenDienst.lesen(a);
            }, stand -> {
                angelegt = true;
                Mediatabelle m = stand.tabelle(tabelle);
                ergebnis.setText("Angelegt: " + tabelle + ", " + tabelle + "_FASSUNG und " + tabelle + "_MARKE mit "
                        + (m == null ? 0 : m.spalten().size()) + " eigenen Spalten.");
                ergebnis.setForeground(Look.ok());
                geaendert.run();
                melde(" ", false);
            });
        } else {
            schliessen.run();
        }
    }

    void zurueck() {
        if (!beschaeftigt && !angelegt && modell.getCurrentIndex() > 0) {
            modell.previous();
            melde(" ", false);
            nachSchritt();
        }
    }

    /** Übernimmt die Maske: eine Spalte dieses Namens wird geändert, sonst kommt sie dazu. */
    void spalteUebernehmen() {
        String f = maske.fehler();
        if (f != null) {
            melde(f, true);
            return;
        }
        Spalte s = maske.wert();
        boolean da = finde(s.name()) != null;
        tue((da ? "Spalte ändern: " : "Spalte vormerken: ") + s.name(), a -> {
            if (da) {
                TabellenDienst.spalteAendern(a, tabelle, s);
            } else {
                TabellenDienst.spalte(a, tabelle, s);
            }
            return TabellenDienst.lesen(a);
        }, stand -> {
            zeigeSpalten(stand.tabelle(tabelle));
            maskeLeeren();
            geaendert.run();
        });
    }

    void spalteEntfernen(String spaltenname) {
        if (finde(spaltenname) == null) {
            melde("Erst eine Spalte in der Liste wählen.", true);
            return;
        }
        tue("Spalte entfernen: " + spaltenname, a -> {
            TabellenDienst.spalteEntfernen(a, tabelle, spaltenname);
            return TabellenDienst.lesen(a);
        }, stand -> {
            zeigeSpalten(stand.tabelle(tabelle));
            maskeLeeren();
            geaendert.run();
        });
    }

    /** Rückt eine Spalte um {@code um} Stellen (−1 nach oben, +1 nach unten). */
    void spalteVerschieben(String spaltenname, int um) {
        Spalte s = finde(spaltenname);
        if (s == null) {
            melde("Erst eine Spalte in der Liste wählen.", true);
            return;
        }
        int ziel = spalten.indexOf(s) + 1 + um;
        if (ziel < 1 || ziel > spalten.size()) {
            return;
        }
        tue("Spalte verschieben: " + spaltenname, a -> {
            TabellenDienst.spalteVerschieben(a, tabelle, spaltenname, ziel);
            return TabellenDienst.lesen(a);
        }, stand -> {
            zeigeSpalten(stand.tabelle(tabelle));
            waehle(spaltenname);
            geaendert.run();
        });
    }

    /** Wählt eine Spalte in der Liste und füllt die Maske mit ihr. */
    void waehle(String spaltenname) {
        Spalte s = finde(spaltenname);
        if (s == null) {
            return;
        }
        int i = spalten.indexOf(s);
        spaltenTabelle.getSelectionModel().setSelectionInterval(i, i);
        maske.setze(s);
        maske.setzeNameFest(true);
    }

    String gewaehlteSpalte() {
        int i = spaltenTabelle.getSelectedRow();
        return i >= 0 && i < spalten.size() ? spalten.get(i).name() : null;
    }

    private void maskeLeeren() {
        spaltenTabelle.clearSelection();
        maske.setze(null);
        maske.setzeNameFest(false);
    }

    private Spalte finde(String spaltenname) {
        for (Spalte s : spalten) {
            if (s.name().equalsIgnoreCase(spaltenname)) {
                return s;
            }
        }
        return null;
    }

    private void zeigeSpalten(Mediatabelle m) {
        spalten = m == null ? new ArrayList<>() : new ArrayList<>(m.spalten());
        Object[][] zeilen = new Object[spalten.size()][];
        for (int i = 0; i < zeilen.length; i++) {
            Spalte s = spalten.get(i);
            zeilen[i] = new Object[] {i + 1, s.name(), s.titel(), s.artText(), s.pflicht() ? "Pflicht" : ""};
        }
        spaltenTabelle.setData(new Object[] {"#", "Name", "Titel", "Art", "Pflicht"}, zeilen);
        TabellenModul.breiten(spaltenTabelle, 40, 200, 260, 320, 80);
        zusammenfassung.setText(m == null ? " " : "<html>Mediatabelle <b>" + m.name() + "</b> – " + m.titel()
                + "<br>" + spalten.size() + " eigene Spalten, dazu der feste Kern (Kennung, Titel, Art, Schlagworte,"
                + " Sprache, Dauer, Beschreibung).<br>Es entstehen drei Tabellen, zwei Sichten, drei Sequenzen und drei"
                + " Trigger.</html>");
    }

    // ------------------------------------------------------------------ Aufträge

    private <T> void tue(String auftrag, Sitzung.Arbeit<T> arbeit, Consumer<T> danach) {
        if (beschaeftigt) {
            return;
        }
        if (sitzung == null || sitzung.geschlossen()) {
            melde("Keine Verbindung zur Datenbank.", true);
            return;
        }
        beschaeftigt = true;
        melde(auftrag + " …", false);
        nachSchritt();
        sitzung.auftrag(auftrag, arbeit, t -> {
            beschaeftigt = false;
            melde(" ", false);
            danach.accept(t);
            nachSchritt();
        }, x -> {
            beschaeftigt = false;
            melde(Protokoll.kurz(x), true);
            nachSchritt();
        });
    }

    private void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(fehler ? text : null);
    }

    /** Stellt Schalter und Beschriftungen auf den aktuellen Schritt ein. */
    private void nachSchritt() {
        int i = modell.getCurrentIndex();
        zurueck.setEnabled(!beschaeftigt && !angelegt && i > 0);
        weiter.setEnabled(!beschaeftigt);
        weiter.setText(i < 3 ? "Weiter" : angelegt ? "Fertig" : "Anlegen");
        abbrechen.setVisible(!angelegt);
        boolean frei = !beschaeftigt && i == 1;
        for (FButton b : new FButton[] {neueSpalte, uebernehmen, spalteWeg, hoch, runter}) {
            b.setEnabled(frei);
        }
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        setOpaque(true);
        setBorder(BorderFactory.createEmptyBorder(14, 22, 14, 22));

        // Schritt 1
        JPanel eins = seite();
        eins.add(zeile("Name", name, "Höchstens 20 Zeichen aus A–Z, 0–9 und _. Daraus entstehen NAME, NAME_FASSUNG und"
                + " NAME_MARKE; nach dem ersten „Weiter“ liegt der Name fest."));
        eins.add(zeile("Titel", titel, "So heißt die Mediatabelle im Studio."));
        eins.add(zeile("Beschreibung", new FScrollPane(beschreibung), null));
        eins.add(Box.createVerticalGlue());

        // Schritt 2
        JPanel zwei = new JPanel(new BorderLayout(0, 10));
        zwei.setOpaque(false);
        zwei.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        zwei.add(new FScrollPane(spaltenTabelle), BorderLayout.CENTER);
        JPanel unten = new JPanel(new BorderLayout(0, 6));
        unten.setOpaque(false);
        unten.add(maske, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        knoepfe.setOpaque(false);
        uebernehmen.setVariant(FButtonVariant.PRIMARY);
        for (FButton b : new FButton[] {neueSpalte, spalteWeg, hoch, runter}) {
            b.setVariant(FButtonVariant.GHOST);
        }
        for (FButton b : new FButton[] {uebernehmen, neueSpalte, spalteWeg, hoch, runter}) {
            knoepfe.add(b);
        }
        unten.add(knoepfe, BorderLayout.SOUTH);
        zwei.add(unten, BorderLayout.SOUTH);
        neueSpalte.addActionListener(e -> maskeLeeren());
        uebernehmen.addActionListener(e -> spalteUebernehmen());
        spalteWeg.addActionListener(e -> spalteEntfernen(gewaehlteSpalte()));
        hoch.addActionListener(e -> spalteVerschieben(gewaehlteSpalte(), -1));
        runter.addActionListener(e -> spalteVerschieben(gewaehlteSpalte(), 1));
        spaltenTabelle.getSelectionModel().addListSelectionListener(e -> {
            String s = gewaehlteSpalte();
            if (!e.getValueIsAdjusting() && s != null) {
                maske.setze(finde(s));
                maske.setzeNameFest(true);
            }
        });

        // Schritt 3
        JPanel drei = new JPanel(new BorderLayout());
        drei.setOpaque(false);
        drei.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        ddl.setLanguage(FCodeLanguage.SQL);
        ddl.setEditable(false);
        ddl.setAnimated(false);
        drei.add(ddl, BorderLayout.CENTER);

        // Schritt 4
        JPanel vier = seite();
        vier.add(zusammenfassung);
        vier.add(Box.createVerticalStrut(16));
        vier.add(ergebnis);
        vier.add(Box.createVerticalGlue());

        JComponent[] seiten = {eins, zwei, drei, vier};
        for (int i = 0; i < SCHRITTE.length; i++) {
            modell.addStep(new FWizardStep(SCHRITTE[i], seiten[i]));
        }
        wizard.setModel(modell);
        wizard.setAnimated(false);
        eigeneSchalterAus(wizard);
        add(wizard, BorderLayout.CENTER);

        // Fuß
        JPanel fuss = new JPanel(new BorderLayout(12, 0));
        fuss.setOpaque(false);
        fuss.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        fuss.add(meldung, BorderLayout.CENTER);
        JPanel rechts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rechts.setOpaque(false);
        abbrechen.setVariant(FButtonVariant.GHOST);
        zurueck.setVariant(FButtonVariant.GHOST);
        weiter.setVariant(FButtonVariant.PRIMARY);
        rechts.add(abbrechen);
        rechts.add(zurueck);
        rechts.add(weiter);
        fuss.add(rechts, BorderLayout.EAST);
        add(fuss, BorderLayout.SOUTH);
        abbrechen.addActionListener(e -> schliessen.run());
        zurueck.addActionListener(e -> zurueck());
        weiter.addActionListener(e -> weiter());
        faerben();
    }

    /** Sind die Schalter aus, die {@link FWizard} selbst mitbringt? */
    boolean eigeneSchalterAus() {
        for (Component c : wizard.getComponents()) {
            if (c.isVisible() && c instanceof Container && hatSchalter((Container) c)) {
                return false;
            }
        }
        return true;
    }

    /** Blendet die Schalterzeile aus, die {@link FWizard} selbst mitbringt. */
    private static void eigeneSchalterAus(FWizard w) {
        for (Component c : w.getComponents()) {
            if (c instanceof Container && hatSchalter((Container) c)) {
                c.setVisible(false);
            }
        }
    }

    private static boolean hatSchalter(Container c) {
        for (Component k : c.getComponents()) {
            if (k instanceof FButton || k instanceof Container && hatSchalter((Container) k)) {
                return true;
            }
        }
        return false;
    }

    private static JPanel seite() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(14, 0, 0, 0));
        return p;
    }

    private JPanel zeile(String marke, JComponent feld, String hinweis) {
        JPanel z = new JPanel(new BorderLayout(0, 4));
        z.setOpaque(false);
        z.setAlignmentX(Component.LEFT_ALIGNMENT);
        z.setBorder(BorderFactory.createEmptyBorder(0, 0, 14, 0));
        JLabel m = new JLabel(marke);
        m.setFont(Look.schrift(FFontRole.CAPTION).deriveFont(Font.BOLD));
        m.setForeground(Look.gold());
        z.add(m, BorderLayout.NORTH);
        z.add(feld, BorderLayout.CENTER);
        if (hinweis != null) {
            JLabel h = new JLabel(hinweis);
            h.setFont(Look.schrift(FFontRole.CAPTION));
            h.setForeground(Look.leise());
            z.add(h, BorderLayout.SOUTH);
        }
        z.setMaximumSize(new Dimension(Integer.MAX_VALUE, z.getPreferredSize().height + 40));
        return z;
    }

    private void faerben() {
        setBackground(Look.grund());
        meldung.setFont(Look.schrift(FFontRole.BODY));
        zusammenfassung.setFont(Look.schrift(FFontRole.BODY));
        zusammenfassung.setForeground(Look.text());
        ergebnis.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD));
    }
}
