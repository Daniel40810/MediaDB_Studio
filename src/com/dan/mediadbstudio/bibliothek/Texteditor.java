package com.dan.mediadbstudio.bibliothek;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.ficons.FIconType;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.Textdatei.Kapitel;
import com.dan.mediadbstudio.bibliothek.Textdatei.Kopf;
import com.dan.mediadbstudio.bibliothek.Textdatei.Teil;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Langfeld;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.oberflaeche.Textblatt;
import com.dan.mediadbstudio.oberflaeche.Wahlknopf;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.steuerhaus.thema.Faerber;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Der Editor für die Textdatei eines Mediums (Entscheidungen 11 und 12 zu Stufe C), in zwei Ansichten: das
 * Formular mit Kopfzeilen, Kapiteln und Abschnitten, und der Rohtext. Beide zeigen denselben Text; der Wechsel
 * setzt ihn um.
 *
 * <p>„Speichern“ schreibt die Datei über die Datenbank und lädt das Medium daraus neu. Liegt die Textdatei in
 * einer Quelle, die nur gelesen wird, zeigt der Editor sie nur an und bietet „Kopie nach MEDIEN“. Hat das Medium
 * noch keine Textdatei, beginnt er mit einem Vorschlag aus dem Datensatz und legt sie an.</p>
 */
final class Texteditor extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Was der Editor mit dem Text tut. */
    enum Modus {
        BEARBEITEN, NUR_LESEN, ANLEGEN
    }

    static final String FORMULAR = "Formular";
    static final String ROHTEXT = "Rohtext";

    private final transient Sitzung sitzung;
    private final String tabelle;
    private final transient Medium medium;
    private final Modus modus;
    private final transient Consumer<String> fertig;
    transient Runnable schliessen = () -> { };
    /** Fragt, ob ungespeicherte Änderungen verworfen werden; in Prüfklassen ersetzbar. */
    transient BooleanSupplier verwerfen = () -> Rueckfrage.ja(this, "Die Änderungen am Text verwerfen?", "Schließen");

    private final Wahlknopf zumFormular = new Wahlknopf(FORMULAR, "Kopfzeilen, Kapitel und Abschnitte");
    private final Wahlknopf zumRohtext = new Wahlknopf(ROHTEXT, "der Text, wie er in der Datei steht");
    private final CardLayout karten = new CardLayout();
    private final JPanel stapel = new JPanel(karten);
    private final JPanel form = new JPanel(new GridBagLayout());
    final Textblatt rohtext = new Textblatt();
    private final JLabel kopfzeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    final FButton ok = new FButton("Speichern");
    final FButton schliesser = new FButton("Schließen");
    final FButton kopfDazu = new FButton("Kopfzeile hinzufügen");
    final FButton kapitelDazu = new FButton("Kapitel hinzufügen");

    /** Je Kopfzeile das Feld für den Namen und das für den Wert. */
    final List<Kurzfeld[]> kopfFelder = new ArrayList<>();
    /** Je Kapitel das Feld für die Zeit und das für den Titel. */
    final List<Kurzfeld[]> kapitelFelder = new ArrayList<>();
    /** Die übrigen Abschnitte nach ihrem Namen. */
    final Map<String, Langfeld> teilFelder = new LinkedHashMap<>();
    private final List<String> reihenfolge = new ArrayList<>();
    private final List<JLabel> marken = new ArrayList<>();
    private final List<JLabel> titelzeilen = new ArrayList<>();

    private String vorn = FORMULAR;
    private final String anfang;
    private boolean beschaeftigt;
    private boolean geschlossen;

    Texteditor(Sitzung sitzung, String tabelle, Medium medium, Modus modus, String text, Consumer<String> fertig) {
        super(new BorderLayout(0, 10));
        this.sitzung = sitzung;
        this.tabelle = tabelle;
        this.medium = medium;
        this.modus = modus;
        this.fertig = fertig == null ? x -> { } : fertig;
        bauen();
        formularFuellen(Textdatei.lesen(text));
        rohtext.setze(text == null ? "" : text);
        anfang = aktuell();
        zeige(FORMULAR);
        faerben();
    }

    /** Zeigt den Editor als Dialog und kehrt zurück, wenn er zu ist. */
    static void zeigen(Frame besitzer, Sitzung sitzung, String tabelle, Medium medium, Modus modus, String text,
            Consumer<String> fertig) {
        FDialog dialog = new FDialog(besitzer, (modus == Modus.ANLEGEN ? "Textdatei anlegen für " : "Textdatei von ")
                + medium.kennung(), true);
        dialog.setLogoType(FIconType.DATABASE);
        Texteditor e = new Texteditor(sitzung, tabelle, medium, modus, text, fertig);
        e.schliessen = dialog::dispose;
        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout());
        inhalt.add(e, BorderLayout.CENTER);
        dialog.setComponentPaneColor(Look.grund());
        dialog.setPreferredDialogSize(new Dimension(1000, 780));
        Faerber.faerbe(dialog.getRootPane());
        e.faerben();
        dialog.pack();
        dialog.setLocationRelativeTo(besitzer);
        dialog.setVisible(true);
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    boolean beschaeftigt() {
        return beschaeftigt;
    }

    boolean geschlossen() {
        return geschlossen;
    }

    String meldung() {
        return meldung.getText();
    }

    String vorn() {
        return vorn;
    }

    String kopfzeile() {
        return kopfzeile.getText();
    }

    /** Der Text, wie er jetzt gespeichert würde – aus der Ansicht, die vorn ist. */
    String aktuell() {
        return FORMULAR.equals(vorn) ? ausFormular().schreiben() : rohtext.getText();
    }

    boolean geaendert() {
        return !aktuell().equals(anfang);
    }

    /** Das Feld für den Wert einer Kopfzeile oder {@code null}. */
    Kurzfeld kopf(String name) {
        for (Kurzfeld[] k : kopfFelder) {
            if (k[0].getText().trim().equalsIgnoreCase(name)) {
                return k[1];
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ Formular und Rohtext

    /** Wechselt die Ansicht und setzt den Text um. */
    void zeige(String ansicht) {
        if (!ansicht.equals(vorn)) {
            if (ROHTEXT.equals(ansicht)) {
                rohtext.setze(ausFormular().schreiben());
            } else {
                formularFuellen(Textdatei.lesen(rohtext.getText()));
            }
        }
        vorn = ansicht;
        karten.show(stapel, ansicht);
        zumFormular.setzeAktiv(FORMULAR.equals(ansicht));
        zumRohtext.setzeAktiv(ROHTEXT.equals(ansicht));
    }

    /** Was im Formular steht, als Textdatei. */
    Textdatei ausFormular() {
        List<Kopf> koepfe = new ArrayList<>();
        for (Kurzfeld[] k : kopfFelder) {
            String name = k[0].getText().trim().toUpperCase(Locale.ROOT);
            if (!name.isEmpty()) {
                koepfe.add(new Kopf(name, k[1].getText().trim()));
            }
        }
        List<Kapitel> kapitel = new ArrayList<>();
        for (Kurzfeld[] k : kapitelFelder) {
            kapitel.add(new Kapitel(k[0].getText().trim(), k[1].getText().trim()));
        }
        String kapiteltext = Textdatei.kapiteltext(kapitel);
        List<Teil> teile = new ArrayList<>();
        boolean kapitelDa = false;
        for (String name : reihenfolge) {
            if (Textdatei.KAPITEL.equals(name)) {
                kapitelDa = true;
                teile.add(new Teil(name, kapiteltext));
            } else {
                teile.add(new Teil(name, teilFelder.get(name).getText()));
            }
        }
        if (!kapitelDa && !kapiteltext.isEmpty()) {
            teile.add(Math.min(1, teile.size()), new Teil(Textdatei.KAPITEL, kapiteltext));
        }
        return new Textdatei(koepfe, teile);
    }

    private void formularFuellen(Textdatei t) {
        formularFuellen(t, t.kapitel());
    }

    private void formularFuellen(Textdatei t, List<Kapitel> kapitel) {
        form.removeAll();
        kopfFelder.clear();
        kapitelFelder.clear();
        teilFelder.clear();
        reihenfolge.clear();
        marken.clear();
        titelzeilen.clear();
        boolean frei = modus != Modus.NUR_LESEN;
        int y = titelzeile(0, "Kopfzeilen", frei ? kopfDazu : null);
        for (Kopf k : t.koepfe()) {
            y = kopfReihe(y, k.name(), k.wert(), frei);
        }
        y = titelzeile(y, "Kapitel", frei ? kapitelDazu : null);
        for (Kapitel k : kapitel) {
            y = kapitelReihe(y, k.zeit(), k.titel(), frei);
        }
        for (Teil teil : t.teile()) {
            reihenfolge.add(teil.name());
            if (Textdatei.KAPITEL.equals(teil.name())) {
                continue;
            }
            y = titelzeile(y, abschnittstitel(teil.name()), null);
            Langfeld feld = new Langfeld("", Math.max(3, Math.min(14, teil.text().split("\n").length + 1)));
            feld.setze(teil.text());
            feld.setEditable(frei);
            teilFelder.put(teil.name(), feld);
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = y++;
            c.gridwidth = 3;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(2, 0, 4, 0);
            form.add(feld, c);
        }
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = y;
        c.weighty = 1;
        form.add(new JLabel(), c);
        faerben();
        form.revalidate();
        form.repaint();
    }

    /** „GESPROCHENER TEXT“ als „Gesprochener Text“. */
    private static String abschnittstitel(String name) {
        StringBuilder b = new StringBuilder();
        for (String wort : name.toLowerCase(Locale.ROOT).split(" ")) {
            if (!wort.isEmpty()) {
                b.append(b.length() == 0 ? "" : " ").append(Character.toUpperCase(wort.charAt(0))).append(wort.substring(1));
            }
        }
        return b.length() == 0 ? name : b.toString();
    }

    private int kopfReihe(int y, String name, String wert, boolean frei) {
        Kurzfeld n = new Kurzfeld("NAME", 190, true);
        Kurzfeld w = new Kurzfeld("", 520, false);
        n.setze(name);
        w.setze(wert);
        // der Name einer vorhandenen Kopfzeile liegt fest; wem der Text gehört, steht nicht zur Wahl
        n.setEnabled(frei && name.isEmpty());
        w.setEnabled(frei && !name.equals("MEDIUM") && !name.equals("KENNUNG"));
        kopfFelder.add(new Kurzfeld[] {n, w});
        return reihe(y, n, w);
    }

    private int kapitelReihe(int y, String zeit, String titel, boolean frei) {
        Kurzfeld z = new Kurzfeld("0:00", 190, true);
        Kurzfeld t = new Kurzfeld("Titel des Kapitels", 520, false);
        z.setze(zeit);
        t.setze(titel);
        z.setEnabled(frei);
        t.setEnabled(frei);
        kapitelFelder.add(new Kurzfeld[] {z, t});
        return reihe(y, z, t);
    }

    private int reihe(int y, JComponent links, JComponent rechts) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = y;
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(3, 0, 3, 10);
        form.add(links, c);
        c.gridx = 1;
        c.gridwidth = 2;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(3, 0, 3, 0);
        form.add(rechts, c);
        return y + 1;
    }

    private int titelzeile(int y, String text, FButton schalter) {
        JLabel l = new JLabel(text);
        titelzeilen.add(l);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = y;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(y == 0 ? 0 : 14, 0, 4, 0);
        form.add(l, c);
        if (schalter != null) {
            c.gridx = 2;
            c.gridwidth = 1;
            c.anchor = GridBagConstraints.EAST;
            form.add(schalter, c);
        }
        return y + 1;
    }

    /** Hängt im Formular eine leere Kopfzeile an. */
    void kopfHinzufuegen() {
        Textdatei t = ausFormular();
        List<Kopf> koepfe = new ArrayList<>(t.koepfe());
        koepfe.add(new Kopf("", ""));
        formularFuellen(new Textdatei(koepfe, t.teile()));
        kopfFelder.get(kopfFelder.size() - 1)[0].requestFocusInWindow();
    }

    /** Hängt im Formular ein leeres Kapitel an. */
    void kapitelHinzufuegen() {
        Textdatei t = ausFormular();
        List<Kapitel> kapitel = new ArrayList<>(t.kapitel());
        kapitel.add(new Kapitel("", ""));
        formularFuellen(t, kapitel);
        kapitelFelder.get(kapitelFelder.size() - 1)[0].requestFocusInWindow();
    }

    // ------------------------------------------------------------------ Tun

    /** Der Schalter unten rechts: prüfen, die Datenbank schreiben und laden lassen, schließen. */
    void ok() {
        if (beschaeftigt || geschlossen) {
            return;
        }
        String text = aktuell();
        if (modus != Modus.NUR_LESEN) {
            String f = Textdatei.lesen(text).fehler();
            if (f != null) {
                melde(f, true);
                return;
            }
        }
        beschaeftigt = true;
        schalter();
        melde(modus == Modus.NUR_LESEN ? "Kopie wird angelegt …" : "Wird gespeichert …", false);
        long id = medium.id();
        String auftrag = (modus == Modus.BEARBEITEN ? "Textdatei speichern: " : modus == Modus.ANLEGEN
                ? "Textdatei anlegen: " : "Textdatei nach MEDIEN kopieren: ") + medium.kennung();
        sitzung.auftrag(auftrag, a -> {
            switch (modus) {
                case BEARBEITEN:
                    return "UNVERAENDERT".equals(MedienDienst.textSpeichern(a, tabelle, id, text))
                            ? "Der Text ist derselbe wie in der Datei – nichts geändert."
                            : "Textdatei gespeichert, " + medium.kennung() + " neu geladen.";
                case ANLEGEN:
                    return "Textdatei " + MedienDienst.textAnlegen(a, tabelle, id, text) + " in MEDIEN angelegt.";
                default:
                    return "Kopie " + MedienDienst.textKopieren(a, tabelle, id, null, null) + " in MEDIEN angelegt – die"
                            + " Textdatei lässt sich jetzt bearbeiten.";
            }
        }, wie -> {
            beschaeftigt = false;
            geschlossen = true;
            schliessen.run();
            fertig.accept(wie);
        }, x -> {
            beschaeftigt = false;
            schalter();
            melde(Protokoll.kurz(x), true);
        });
    }

    /** „Schließen“: fragt, wenn der Text geändert ist. */
    void schliesse() {
        if (beschaeftigt) {
            return;
        }
        if (modus != Modus.NUR_LESEN && geaendert() && !verwerfen.getAsBoolean()) {
            return;
        }
        geschlossen = true;
        schliessen.run();
    }

    // ------------------------------------------------------------------ Anzeige und Aufbau

    private void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(fehler ? text : null);
    }

    private void schalter() {
        ok.setEnabled(!beschaeftigt);
        schliesser.setEnabled(!beschaeftigt);
    }

    private void bauen() {
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(16, 22, 14, 22));
        JPanel oben = new JPanel(new BorderLayout(0, 8));
        oben.setOpaque(false);
        kopfzeile.setText(modus == Modus.ANLEGEN ? "Vorschlag aus dem Datensatz – „Anlegen“ schreibt ihn als Textdatei in"
                + " die Quelle MEDIEN. Danach kommen Kern und eigene Spalten aus ihr." : medium.textQuelle() + " / "
                + medium.textDatei() + (modus == Modus.NUR_LESEN ? " · die Quelle wird nur gelesen – „Kopie nach MEDIEN“"
                + " legt eine bearbeitbare Kopie an und hängt das Medium um" : " · „Speichern“ schreibt die Datei und lädt"
                + " das Medium daraus neu"));
        oben.add(kopfzeile, BorderLayout.NORTH);
        JPanel wahl = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        wahl.setOpaque(false);
        wahl.add(zumFormular);
        wahl.add(zumRohtext);
        oben.add(wahl, BorderLayout.SOUTH);
        add(oben, BorderLayout.NORTH);

        form.setOpaque(false);
        form.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 14));
        stapel.setOpaque(false);
        stapel.add(new FScrollPane(form), FORMULAR);
        stapel.add(new FScrollPane(rohtext), ROHTEXT);
        add(stapel, BorderLayout.CENTER);
        rohtext.setEditable(modus != Modus.NUR_LESEN);

        JPanel unten = new JPanel(new BorderLayout(12, 0));
        unten.setOpaque(false);
        unten.add(meldung, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        knoepfe.setOpaque(false);
        ok.setText(modus == Modus.BEARBEITEN ? "Speichern" : modus == Modus.ANLEGEN ? "Anlegen" : "Kopie nach MEDIEN");
        ok.setVariant(FButtonVariant.PRIMARY);
        for (FButton b : new FButton[] {schliesser, kopfDazu, kapitelDazu}) {
            b.setVariant(FButtonVariant.GHOST);
        }
        knoepfe.add(schliesser);
        knoepfe.add(ok);
        unten.add(knoepfe, BorderLayout.EAST);
        add(unten, BorderLayout.SOUTH);

        zumFormular.addActionListener(e -> zeige(FORMULAR));
        zumRohtext.addActionListener(e -> zeige(ROHTEXT));
        ok.addActionListener(e -> ok());
        schliesser.addActionListener(e -> schliesse());
        kopfDazu.addActionListener(e -> kopfHinzufuegen());
        kapitelDazu.addActionListener(e -> kapitelHinzufuegen());
    }

    void faerben() {
        for (JLabel l : marken) {
            l.setFont(Look.schrift(FFontRole.CAPTION));
            l.setForeground(Look.leise());
        }
        for (JLabel l : titelzeilen) {
            l.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 14f));
            l.setForeground(Look.text());
        }
        kopfzeile.setFont(Look.schrift(FFontRole.BODY));
        kopfzeile.setForeground(Look.leise());
        meldung.setFont(Look.schrift(FFontRole.BODY));
    }
}
