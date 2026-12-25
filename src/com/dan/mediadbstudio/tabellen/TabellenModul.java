package com.dan.mediadbstudio.tabellen;

import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcodeeditor.FCodeEditor;
import com.dan.ficons.FIcon;
import com.dan.foptionpane.FOptionPane;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.fstyle.FTheme;
import com.dan.ftable.FTable;
import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.modul.Modulkatalog;
import com.dan.mediadbstudio.oberflaeche.Codeblatt;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Langfeld;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.oberflaeche.Spaltenbreite;
import com.dan.mediadbstudio.oberflaeche.Wahlknopf;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Zeile;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Das Modul Mediatabellen (Entscheidungen 9 und 12 zu Stufe B): links die Liste
 * der Mediatabellen mit Zustand und Zahl der Medien, rechts die gewählte mit
 * ihren Spalten, ihrer DDL und ihrem DDL-Protokoll. Von hier startet der
 * {@link Assistent}; angelegte Mediatabellen bekommen Spalten dazu, verlieren
 * leere Spalten oder werden entfernt.
 *
 * <p>Geändert wird nur über {@link TabellenDienst}, also über das Paket
 * {@code MDB_TABELLEN}. Passt die Version des Schemas nicht zu diesem Studio,
 * zeigt das Modul nur an.</p>
 */
public final class TabellenModul implements Modul {

    private static final Modulkatalog.Eintrag EINTRAG = Modulkatalog.eintrag("tabellen");
    private static final String[] BLAETTER = {"Spalten", "DDL", "Protokoll"};

    private final Blatt blatt = new Blatt();
    private final JLabel titel = new JLabel("Mediatabellen");
    private final JLabel unterzeile = new JLabel(" ");
    private final JLabel meldung = new JLabel(" ");
    final FButton neu = new FButton("Neu …");
    final FButton aktualisieren = new FButton("Aktualisieren");
    final FTable liste = new FTable();
    private final JLabel kopfName = new JLabel(" ");
    private final JLabel kopfZeile = new JLabel(" ");
    final FButton fortsetzen = new FButton("Fortsetzen …");
    final FButton titelAendern = new FButton("Titel ändern …");
    final FButton spalteDazu = new FButton("Spalte hinzufügen …");
    final FButton spalteWeg = new FButton("Spalte entfernen");
    final FButton entfernen = new FButton("Entfernen …");
    private final Wahlknopf[] reiter = new Wahlknopf[BLAETTER.length];
    private final CardLayout karten = new CardLayout();
    private final JPanel stapel = new JPanel(karten);
    final FTable spaltenTabelle = new FTable();
    final FCodeEditor ddl = Codeblatt.sql();
    final FTable protokollTabelle = new FTable();

    private transient Sitzung sitzung;
    private transient Stand stand;
    private String gewaehlt;
    private boolean laedt;
    private boolean beschaeftigt;
    private int ladungen;
    private String blattVorn = BLAETTER[0];

    public TabellenModul() {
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
        stand = null;
        aktualisieren();
    }

    // ------------------------------------------------------------------ Zustand (auch für die Prüfklassen)

    Stand stand() {
        return stand;
    }

    boolean laedt() {
        return laedt || beschaeftigt;
    }

    int ladungen() {
        return ladungen;
    }

    String meldung() {
        return meldung.getText();
    }

    String unterzeile() {
        return unterzeile.getText();
    }

    /** Darf das Modul ändern? Nur mit Sitzung und passender Schema-Version. */
    boolean gesperrt() {
        return sitzung == null || stand == null || !stand.passt();
    }

    Mediatabelle gewaehlt() {
        return stand == null || gewaehlt == null ? null : stand.tabelle(gewaehlt);
    }

    // ------------------------------------------------------------------ lesen

    /** Liest den Katalog neu; die Auswahl bleibt, wenn es die Mediatabelle noch gibt. */
    public void aktualisieren() {
        Sitzung s = sitzung;
        if (s == null || s.geschlossen()) {
            stand = null;
            zeigen();
            ladungen++;
            return;
        }
        laedt = true;
        unterzeile.setText(s.beschreibung() + " · wird gelesen …");
        s.auftrag("Mediatabellen lesen", TabellenDienst::lesen, st -> {
            laedt = false;
            if (s == sitzung) {
                stand = st;
                zeigen();
            }
            ladungen++;
        }, x -> {
            laedt = false;
            stand = null;
            Protokoll.fehler("Mediatabellen nicht gelesen", x);
            zeigen();
            melde(Protokoll.kurz(x), true);
            ladungen++;
        });
    }

    /** Wählt eine Mediatabelle und lädt ihre DDL und ihr Protokoll. */
    void waehle(String name) {
        gewaehlt = stand == null || stand.tabelle(name) == null ? null : stand.tabelle(name).name();
        zeigeDetail();
        Sitzung s = sitzung;
        Mediatabelle m = gewaehlt();
        if (m == null || s == null || s.geschlossen()) {
            return;
        }
        String n = m.name();
        s.auftrag("DDL und Protokoll von " + n, a -> new Object[] {TabellenDienst.ddl(a, n), TabellenDienst.protokoll(a, n)},
                e -> {
                    if (n.equals(gewaehlt)) {
                        Codeblatt.setze(ddl, (String) e[0]);
                        @SuppressWarnings("unchecked")
                        List<Zeile> zeilen = (List<Zeile>) e[1];
                        Object[][] z = new Object[zeilen.size()][];
                        for (int i = 0; i < z.length; i++) {
                            Zeile p = zeilen.get(i);
                            z[i] = new Object[] {p.zeit(), p.vorgang(), p.ergebnis(),
                                p.meldung() == null ? p.anweisung() : p.meldung()};
                        }
                        protokollTabelle.setData(new Object[] {"Zeit", "Vorgang", "Ergebnis", "Anweisung oder Meldung"}, z);
                    }
                }, x -> melde(Protokoll.kurz(x), true));
    }

    // ------------------------------------------------------------------ ändern

    /** Fügt der gewählten, angelegten Mediatabelle eine Spalte hinzu. */
    void spalteHinzufuegen(Spalte s) {
        Mediatabelle m = gewaehlt();
        if (m != null) {
            tue("Spalte " + s.name() + " zu " + m.name(), a -> {
                TabellenDienst.spalte(a, m.name(), s);
                return null;
            }, "Spalte " + s.name() + " hinzugefügt.");
        }
    }

    void spalteEntfernen(String spalte) {
        Mediatabelle m = gewaehlt();
        if (m != null && spalte != null) {
            tue("Spalte " + spalte + " aus " + m.name() + " entfernen", a -> {
                TabellenDienst.spalteEntfernen(a, m.name(), spalte);
                return null;
            }, "Spalte " + spalte + " entfernt.");
        }
    }

    void titelSetzen(String neuerTitel, String beschreibung) {
        Mediatabelle m = gewaehlt();
        if (m != null) {
            tue("Titel von " + m.name() + " ändern", a -> {
                TabellenDienst.titelAendern(a, m.name(), neuerTitel, beschreibung);
                return null;
            }, "Titel geändert.");
        }
    }

    /** Entfernt die gewählte Mediatabelle; mit Medien nur mit {@code mitDaten}. */
    void entferne(boolean mitDaten) {
        Mediatabelle m = gewaehlt();
        if (m != null) {
            tue("Mediatabelle " + m.name() + " entfernen", a -> {
                TabellenDienst.entfernen(a, m.name(), mitDaten);
                return null;
            }, m.name() + " entfernt.");
        }
    }

    private void tue(String auftrag, Sitzung.Arbeit<Object> arbeit, String danach) {
        Sitzung s = sitzung;
        if (beschaeftigt || s == null || s.geschlossen()) {
            return;
        }
        if (gesperrt()) {
            melde("Das Schema passt nicht zu diesem Studio – das Modul zeigt nur an.", true);
            return;
        }
        beschaeftigt = true;
        melde(auftrag + " …", false);
        schalter();
        s.auftrag(auftrag, arbeit, o -> {
            beschaeftigt = false;
            melde(danach, false);
            aktualisieren();
        }, x -> {
            beschaeftigt = false;
            melde(Protokoll.kurz(x), true);
            aktualisieren();
        });
    }

    // ------------------------------------------------------------------ Dialoge

    private Frame fenster() {
        java.awt.Window w = SwingUtilities.getWindowAncestor(blatt);
        return w instanceof Frame ? (Frame) w : null;
    }

    private void assistent(Mediatabelle entwurf) {
        if (!gesperrt()) {
            Assistent.zeigen(fenster(), sitzung, entwurf, this::aktualisieren);
            aktualisieren();
        }
    }

    private void frageSpalte() {
        Spaltenmaske maske = new Spaltenmaske();
        maske.setPreferredSize(new Dimension(620, 130));
        while (FOptionPane.showConfirmDialog(fenster(), maske, "Spalte hinzufügen", FOptionPane.OK_CANCEL_OPTION)
                == FOptionPane.YES_OPTION) {
            String f = maske.fehler();
            if (f == null) {
                spalteHinzufuegen(maske.wert());
                return;
            }
            melde(f, true);
        }
    }

    private void frageTitel() {
        Mediatabelle m = gewaehlt();
        if (m == null) {
            return;
        }
        Kurzfeld t = new Kurzfeld("Titel", 420, false);
        t.setze(m.titel());
        Langfeld b = new Langfeld("Beschreibung (freiwillig)", 3);
        b.setze(m.beschreibung() == null ? "" : m.beschreibung());
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setOpaque(false);
        p.add(t, BorderLayout.NORTH);
        p.add(new FScrollPane(b), BorderLayout.CENTER);
        p.setPreferredSize(new Dimension(460, 130));
        if (FOptionPane.showConfirmDialog(fenster(), p, "Titel von " + m.name(), FOptionPane.OK_CANCEL_OPTION)
                == FOptionPane.YES_OPTION) {
            titelSetzen(t.getText().trim(), b.getText().trim().isEmpty() ? null : b.getText().trim());
        }
    }

    private void frageEntfernen() {
        Mediatabelle m = gewaehlt();
        if (m == null) {
            return;
        }
        if (m.medien() == 0) {
            if (Rueckfrage.ja(fenster(), (m.angelegt() ? "Die Mediatabelle " : "Den Entwurf ") + m.name()
                    + " entfernen?" + (m.angelegt() ? "\nSie ist leer. Ihre Tabellen, Sichten, Sequenzen und Trigger"
                    + " werden gelöscht." : ""), "Entfernen")) {
                entferne(false);
            }
            return;
        }
        Kurzfeld n = new Kurzfeld("Name der Mediatabelle", 260, true);
        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.setOpaque(false);
        p.add(Rueckfrage.feld(m.name() + " enthält " + m.medien() + " Medien. Mit der Mediatabelle gehen ihre Medien,"
                + " Fassungen und Marken verloren, auch eingelagerte Inhalte. Dateien in den Ordnern bleiben.\n"
                + "Zum Entfernen den Namen eintippen:"), BorderLayout.CENTER);
        p.add(n, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(480, 150));
        if (FOptionPane.showConfirmDialog(fenster(), p, "Entfernen mit Medien", FOptionPane.OK_CANCEL_OPTION)
                == FOptionPane.YES_OPTION) {
            if (m.name().equalsIgnoreCase(n.getText().trim())) {
                entferne(true);
            } else {
                melde("Der Name stimmt nicht – " + m.name() + " bleibt.", true);
            }
        }
    }

    String gewaehlteSpalte() {
        Mediatabelle m = gewaehlt();
        int i = spaltenTabelle.getSelectedRow();
        return m != null && i >= 0 && i < m.spalten().size() ? m.spalten().get(i).name() : null;
    }

    // ------------------------------------------------------------------ Anzeige

    private void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(fehler ? text : null);
    }

    private void zeigen() {
        List<Mediatabelle> tabellen = stand == null ? new ArrayList<>() : stand.tabellen();
        Object[][] zeilen = new Object[tabellen.size()][];
        for (int i = 0; i < zeilen.length; i++) {
            Mediatabelle m = tabellen.get(i);
            zeilen[i] = new Object[] {m.name(), m.titel(), m.angelegt() ? "angelegt" : "Entwurf",
                m.angelegt() ? m.medien() : "–"};
        }
        liste.setData(new Object[] {"Name", "Titel", "Zustand", "Medien"}, zeilen);
        breiten(liste, 170, 140);
        Spaltenbreite.festhalten(liste, 2, 3); // „Zustand“ und „Medien“ ganz, Name und Titel teilen sich den Rest (seit 0.14.4)
        if (sitzung == null) {
            unterzeile.setText("Nicht verbunden – Verbinden … (Strg+Umschalt+C)");
        } else if (stand == null) {
            unterzeile.setText(sitzung.beschreibung() + " · Katalog nicht lesbar, siehe Protokoll");
        } else if (!stand.passt()) {
            unterzeile.setText("Das Schema hat die Version " + stand.schemaVersion() + ", dieses Studio erwartet "
                    + Version.SCHEMA_ERWARTET + " – das Modul zeigt nur an.");
        } else {
            long angelegt = tabellen.stream().filter(Mediatabelle::angelegt).count();
            unterzeile.setText(sitzung.beschreibung() + " · " + angelegt + " angelegt, " + (tabellen.size() - angelegt)
                    + " im Entwurf");
        }
        unterzeile.setForeground(stand != null && !stand.passt() ? Look.fehler() : Look.leise());
        if (gewaehlt() == null) {
            gewaehlt = tabellen.isEmpty() ? null : tabellen.get(0).name();
        }
        int i = gewaehlt() == null ? -1 : tabellen.indexOf(gewaehlt());
        if (i >= 0) {
            liste.getSelectionModel().setSelectionInterval(i, i);
        }
        waehle(gewaehlt);
    }

    private void zeigeDetail() {
        Mediatabelle m = gewaehlt();
        kopfName.setText(m == null ? "Keine Mediatabelle gewählt" : m.name() + " · " + m.titel());
        kopfZeile.setText(m == null ? " " : (m.angelegt() ? "angelegt · " + m.medien() + " Medien" : "Entwurf")
                + " · " + m.spalten().size() + " eigene Spalten" + (m.beschreibung() == null ? "" : " · "
                + m.beschreibung()));
        Object[][] zeilen = new Object[m == null ? 0 : m.spalten().size()][];
        for (int i = 0; i < zeilen.length; i++) {
            Spalte s = m.spalten().get(i);
            zeilen[i] = new Object[] {i + 1, s.name(), s.titel(), s.artText(), s.pflicht() ? "Pflicht" : ""};
        }
        spaltenTabelle.setData(new Object[] {"#", "Name", "Titel", "Art", "Pflicht"}, zeilen);
        breiten(spaltenTabelle, 40, 200, 260, 320, 80);
        if (m == null) {
            Codeblatt.setze(ddl, "");
            protokollTabelle.setData(new Object[] {"Zeit", "Vorgang", "Ergebnis", "Anweisung oder Meldung"}, new Object[0][]);
        }
        schalter();
    }

    private void schalter() {
        Mediatabelle m = gewaehlt();
        boolean frei = !gesperrt() && !beschaeftigt;
        neu.setEnabled(frei);
        aktualisieren.setEnabled(sitzung != null && !beschaeftigt);
        fortsetzen.setVisible(m != null && !m.angelegt());
        fortsetzen.setEnabled(frei);
        titelAendern.setEnabled(frei && m != null);
        spalteDazu.setVisible(m == null || m.angelegt());
        spalteDazu.setEnabled(frei && m != null && m.angelegt());
        spalteWeg.setVisible(m == null || m.angelegt());
        spalteWeg.setEnabled(frei && m != null && m.angelegt());
        entfernen.setEnabled(frei && m != null);
    }

    /** Setzt die Wunschbreiten der Spalten einer Tabelle. */
    static void breiten(FTable t, int... breite) {
        for (int i = 0; i < breite.length && i < t.getColumnModel().getColumnCount(); i++) {
            t.getColumnModel().getColumn(i).setPreferredWidth(breite[i]);
        }
    }

    private void blattZeigen(String name) {
        blattVorn = name;
        karten.show(stapel, name);
        for (int i = 0; i < reiter.length; i++) {
            reiter[i].setzeAktiv(BLAETTER[i].equals(name));
        }
    }

    /** Holt ein Blatt nach vorn, wie der Schalter es tut: Spalten, DDL oder Protokoll. */
    void reiter(String name) {
        blattZeigen(name);
    }

    String blattVorn() {
        return blattVorn;
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        blatt.setLayout(new BorderLayout(0, 14));
        blatt.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));

        JPanel kopf = new JPanel(new BorderLayout());
        kopf.setOpaque(false);
        JPanel texte = new JPanel();
        texte.setOpaque(false);
        texte.setLayout(new BoxLayout(texte, BoxLayout.Y_AXIS));
        texte.add(titel);
        texte.add(Box.createVerticalStrut(4));
        texte.add(unterzeile);
        kopf.add(texte, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        knoepfe.setOpaque(false);
        neu.setVariant(FButtonVariant.PRIMARY);
        aktualisieren.setVariant(FButtonVariant.GHOST);
        knoepfe.add(neu);
        knoepfe.add(aktualisieren);
        kopf.add(knoepfe, BorderLayout.EAST);
        blatt.add(kopf, BorderLayout.NORTH);

        FScrollPane links = new FScrollPane(liste);
        links.setPreferredSize(new Dimension(430, 200));
        blatt.add(links, BorderLayout.WEST);

        JPanel rechts = new JPanel(new BorderLayout(0, 10));
        rechts.setOpaque(false);
        rechts.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 0));
        JPanel oben = new JPanel();
        oben.setOpaque(false);
        oben.setLayout(new BoxLayout(oben, BoxLayout.Y_AXIS));
        JPanel aktionen = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        aktionen.setOpaque(false);
        fortsetzen.setVariant(FButtonVariant.PRIMARY);
        entfernen.setVariant(FButtonVariant.DANGER);
        for (FButton b : new FButton[] {titelAendern, spalteDazu, spalteWeg}) {
            b.setVariant(FButtonVariant.GHOST);
        }
        for (FButton b : new FButton[] {fortsetzen, titelAendern, spalteDazu, spalteWeg, entfernen}) {
            aktionen.add(b);
        }
        JPanel reiterZeile = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        reiterZeile.setOpaque(false);
        for (int i = 0; i < BLAETTER.length; i++) {
            String name = BLAETTER[i];
            reiter[i] = new Wahlknopf(name, null);
            reiter[i].addActionListener(e -> blattZeigen(name));
            reiterZeile.add(reiter[i]);
        }
        for (JComponent c : new JComponent[] {kopfName, kopfZeile, aktionen, reiterZeile}) {
            c.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        }
        oben.add(kopfName);
        oben.add(Box.createVerticalStrut(3));
        oben.add(kopfZeile);
        oben.add(Box.createVerticalStrut(10));
        oben.add(aktionen);
        oben.add(Box.createVerticalStrut(12));
        oben.add(reiterZeile);
        rechts.add(oben, BorderLayout.NORTH);
        stapel.setOpaque(false);
        stapel.add(new FScrollPane(spaltenTabelle), BLAETTER[0]);
        stapel.add(ddl, BLAETTER[1]);
        stapel.add(new FScrollPane(protokollTabelle), BLAETTER[2]);
        rechts.add(stapel, BorderLayout.CENTER);
        blatt.add(rechts, BorderLayout.CENTER);
        blatt.add(meldung, BorderLayout.SOUTH);

        neu.addActionListener(e -> assistent(null));
        aktualisieren.addActionListener(e -> aktualisieren());
        fortsetzen.addActionListener(e -> assistent(gewaehlt()));
        titelAendern.addActionListener(e -> frageTitel());
        spalteDazu.addActionListener(e -> frageSpalte());
        spalteWeg.addActionListener(e -> {
            String s = gewaehlteSpalte();
            if (s == null) {
                melde("Erst eine Spalte in der Liste wählen.", true);
            } else if (Rueckfrage.ja(fenster(), "Die Spalte " + s + " entfernen?\nDas geht nur, solange sie in keinem"
                    + " Medium einen Wert hat.", "Spalte entfernen")) {
                spalteEntfernen(s);
            }
        });
        entfernen.addActionListener(e -> frageEntfernen());
        liste.getSelectionModel().addListSelectionListener(e -> {
            int i = liste.getSelectedRow();
            if (!e.getValueIsAdjusting() && stand != null && i >= 0 && i < stand.tabellen().size()
                    && !stand.tabellen().get(i).name().equals(gewaehlt)) {
                waehle(stand.tabellen().get(i).name());
            }
        });
        blattZeigen(BLAETTER[0]);
        faerben();
    }

    private void faerben() {
        blatt.setBackground(Look.grund());
        titel.setFont(Look.schrift(FFontRole.DISPLAY).deriveFont(30f));
        titel.setForeground(Look.text());
        unterzeile.setFont(Look.schrift(FFontRole.BODY));
        kopfName.setFont(Look.schrift(FFontRole.BODY).deriveFont(Font.BOLD, 17f));
        kopfName.setForeground(Look.text());
        kopfZeile.setFont(Look.schrift(FFontRole.BODY));
        kopfZeile.setForeground(Look.leise());
        meldung.setFont(Look.schrift(FFontRole.BODY));
        Codeblatt.faerben(ddl);
    }

    /** Das Blatt des Moduls; folgt dem Thema. */
    private final class Blatt extends JPanel {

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
}
