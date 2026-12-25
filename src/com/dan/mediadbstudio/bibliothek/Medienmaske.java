package com.dan.mediadbstudio.bibliothek;

import com.dan.fDialog.FDialog;
import com.dan.fbutton.FButton;
import com.dan.fbutton.FButtonVariant;
import com.dan.fcombobox.FComboBox;
import com.dan.ficons.FIconType;
import com.dan.fscrollpane.FScrollPane;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Wert;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Quelle;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Weg;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.oberflaeche.Rueckfrage;
import com.dan.mediadbstudio.oberflaeche.Wahlknopf;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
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
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * Die Maske für ein Medium (Entscheidungen 5 bis 8 und 10 zu Stufe C), in drei
 * Gestalten: ein neues Medium mit seinem ersten Inhalt, ein Medium ändern, eine
 * weitere Fassung hinzufügen.
 *
 * <p>Die Felder der eigenen Spalten entstehen aus dem Katalog – je Art das
 * passende Feld – und werden geprüft, bevor die Datenbank gefragt wird. Lehnt
 * die Datenbank ab, bleibt die Maske offen und zeigt ihre Meldung.</p>
 */
final class Medienmaske extends JPanel {

    private static final long serialVersionUID = 1L;

    /** Was die Maske tut. */
    enum Modus {
        NEU, AENDERN, FASSUNG
    }

    private static final String[] ARTNAMEN_NEU = {"nach der Datei", "Bild", "Ton", "Film", "Dokument", "Sonstiges"};
    private static final String[] ARTNAMEN = {"Bild", "Ton", "Film", "Dokument", "Sonstiges"};
    private static final String LEER = "–";

    private final transient Sitzung sitzung;
    private final transient Mediatabelle tabelle;
    private final Modus modus;
    private final transient Medium medium;
    private final transient List<Quelle> quellen;
    private final transient Consumer<Long> fertig;
    transient Runnable schliessen = () -> { };
    /** Fragt vor dem Einlagern einer großen Datei nach; in Prüfklassen ersetzbar. */
    transient Predicate<File> nachfrage = f -> Rueckfrage.ja(this, f.getName() + " hat " + MedienDienst.groesse(f.length())
            + ". Einlagern kopiert die Datei in die Datenbank; das dauert und belegt dort denselben Platz.\n"
            + "Ein Verweis lässt sie im Ordner. Trotzdem einlagern?", "Einlagern");

    // Inhalt
    private final Wahlknopf[] wegKnopf;
    private final Weg[] wege;
    private Weg weg;
    private final CardLayout karten = new CardLayout();
    private final JPanel stapel = new JPanel(karten);
    final Kurzfeld bezeichnung = new Kurzfeld("z. B. Original", 260, false);
    final Kurzfeld datei = new Kurzfeld("Datei auf diesem Rechner", 420, true);
    final FButton dateiWaehlen = new FButton("Wählen …");
    final FComboBox quelle;
    final Kurzfeld dateiname = new Kurzfeld("Dateiname in der Quelle", 320, true);
    final FButton quelleWaehlen = new FButton("Wählen …");
    private final JLabel quellePfad = new JLabel(" ");
    final Kurzfeld url = new Kurzfeld("https://…", 520, true);
    // Kern
    final Kurzfeld kennung = new Kurzfeld("eindeutig in der Mediatabelle", 320, true);
    final Kurzfeld titel = new Kurzfeld("Titel", 520, false);
    final FComboBox art;
    final Kurzfeld dauer = new Kurzfeld("1:12", 110, false);
    final Kurzfeld sprache = new Kurzfeld("de", 80, false);
    final Kurzfeld schlagworte = new Kurzfeld("getrennt durch Komma", 520, false);
    // eigene Spalten
    private final List<Spalte> spalten = new ArrayList<>();
    final Map<String, JComponent> felder = new LinkedHashMap<>();
    private final Map<String, String> vorher = new LinkedHashMap<>();
    // unten
    private final JLabel meldung = new JLabel(" ");
    final FButton ok = new FButton("Anlegen");
    final FButton abbrechen = new FButton("Abbrechen");
    private final List<JLabel> marken = new ArrayList<>();
    private final List<JLabel> titelzeilen = new ArrayList<>();

    private boolean beschaeftigt;
    private boolean geschlossen;
    private String vorschlagKennung = "";
    private String vorschlagTitel = "";
    private final String dauerVorher;
    private int prozent = -1;

    Medienmaske(Sitzung sitzung, Mediatabelle tabelle, Modus modus, Medium medium, List<Quelle> quellen,
            Consumer<Long> fertig) {
        super(new BorderLayout(0, 10));
        this.sitzung = sitzung;
        this.tabelle = tabelle;
        this.modus = modus;
        this.medium = medium;
        this.quellen = quellen == null ? List.of() : quellen;
        this.fertig = fertig == null ? id -> { } : fertig;
        boolean mitTextdatei = medium != null && medium.verweiseAusTextdatei();
        List<Weg> l = new ArrayList<>(List.of(Weg.EINLAGERN, Weg.VERWEIS, Weg.ADRESSE));
        if (mitTextdatei) {
            // nennt die Textdatei Dateien, stehen die Verweise des Mediums dort
            l.remove(Weg.VERWEIS);
        }
        if (modus == Modus.NEU) {
            l.add(Weg.OHNE);
        }
        wege = l.toArray(new Weg[0]);
        wegKnopf = new Wahlknopf[wege.length];
        String[] namen = new String[this.quellen.size()];
        for (int i = 0; i < namen.length; i++) {
            namen[i] = this.quellen.get(i).name();
        }
        quelle = new FComboBox(namen);
        art = new FComboBox(modus == Modus.NEU ? ARTNAMEN_NEU : ARTNAMEN);
        dauerVorher = medium == null ? "" : BibliothekDienst.dauer(medium.dauerMs());
        for (Spalte s : tabelle.spalten()) {
            if (s.angelegt()) {
                spalten.add(s);
            }
        }
        bauen();
        fuellen();
        waehleWeg(wege[0]);
        faerben();
    }

    /** Zeigt die Maske als Dialog und kehrt zurück, wenn er zu ist. */
    static void zeigen(Frame besitzer, Sitzung sitzung, Mediatabelle tabelle, Modus modus, Medium medium,
            List<Quelle> quellen, Consumer<Long> fertig) {
        String kopf = modus == Modus.NEU ? "Neues Medium in " + tabelle.name() : modus == Modus.AENDERN
                ? "Medium " + medium.kennung() + " ändern" : "Fassung zu " + medium.kennung() + " hinzufügen";
        FDialog dialog = new FDialog(besitzer, kopf, true);
        dialog.setLogoType(FIconType.DATABASE);
        Medienmaske m = new Medienmaske(sitzung, tabelle, modus, medium, quellen, fertig);
        m.schliessen = dialog::dispose;
        JPanel inhalt = dialog.getComponentPane();
        inhalt.setLayout(new BorderLayout());
        inhalt.add(m, BorderLayout.CENTER);
        dialog.setComponentPaneColor(Look.grund());
        int zeilen = (modus == Modus.AENDERN ? 0 : 5) + (modus == Modus.FASSUNG ? 0 : 7 + m.spalten.size()
                + (m.spalten.isEmpty() ? 0 : 1));
        dialog.setPreferredDialogSize(new Dimension(860, Math.min(760, 170 + zeilen * 40)));
        Faerber.faerbe(dialog.getRootPane());
        m.faerben();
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

    Weg weg() {
        return weg;
    }

    List<Weg> wege() {
        return List.of(wege);
    }

    // ------------------------------------------------------------------ Eingabe lesen und prüfen

    /** Der gewählte Inhalt; vorher {@link #fehler()} fragen. */
    Inhalt inhalt() {
        String bez = bezeichnung.getText().trim();
        switch (weg) {
            case EINLAGERN:
                return Inhalt.einlagern(bez, new File(datei.getText().trim()));
            case VERWEIS:
                return Inhalt.verweis(bez, (String) quelle.getSelectedItem(), dateiname.getText().trim());
            case ADRESSE:
                return Inhalt.adresse(bez, url.getText().trim());
            default:
                return Inhalt.ohne();
        }
    }

    /** Der Kern; vorher {@link #fehler()} fragen. */
    Kern kern() {
        int a = Math.max(0, art.getSelectedIndex());
        String gewaehlt = modus == Modus.NEU ? (a == 0 ? null : MedienDienst.ARTEN[a - 1]) : MedienDienst.ARTEN[a];
        String d = dauer.getText().trim();
        Long ms = medium != null && d.equals(dauerVorher) ? medium.dauerMs() : MedienDienst.dauerMs(d);
        return new Kern(kennung.getText().trim(), titel.getText().trim(), gewaehlt, leerZuNull(schlagworte.getText()),
                leerZuNull(sprache.getText()), ms);
    }

    /**
     * Die Werte der eigenen Spalten als Text: beim Anlegen alle mit Wert, beim Ändern nur die geänderten – ein
     * geleertes Feld steht mit {@code null} darin.
     */
    Map<String, String> werte() {
        Map<String, String> w = new LinkedHashMap<>();
        for (Spalte s : spalten) {
            String jetzt = wert(s);
            if (modus == Modus.NEU ? jetzt != null : !java.util.Objects.equals(jetzt, vorher.get(s.name()))) {
                w.put(s.name(), jetzt);
            }
        }
        return w;
    }

    private String wert(Spalte s) {
        JComponent f = felder.get(s.name());
        if (f instanceof FComboBox c) {
            String g = (String) c.getSelectedItem();
            if (g == null || LEER.equals(g)) {
                return null;
            }
            return "JANEIN".equals(s.art()) ? ("Ja".equals(g) ? "J" : "N") : g;
        }
        return leerZuNull(((Kurzfeld) f).getText());
    }

    private static String leerZuNull(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }

    /** Was an der Eingabe nicht stimmt, oder {@code null}. Markiert das Feld. */
    String fehler() {
        for (Kurzfeld k : new Kurzfeld[] {bezeichnung, datei, dateiname, url, kennung, titel, dauer, sprache}) {
            k.setzeUngueltig(false);
        }
        for (JComponent f : felder.values()) {
            if (f instanceof Kurzfeld k) {
                k.setzeUngueltig(false);
            }
        }
        if (modus != Modus.AENDERN && weg != Weg.OHNE) {
            String bez = bezeichnung.getText().trim();
            if (bez.isEmpty() || bez.length() > 100) {
                return falsch(bezeichnung, "Die Fassung braucht eine Bezeichnung von höchstens 100 Zeichen.");
            }
            if (medium != null && medium.fassungen().stream().anyMatch(x -> x.bezeichnung().equals(bez))) {
                return falsch(bezeichnung, "Das Medium hat schon eine Fassung „" + bez + "“.");
            }
            if (weg == Weg.EINLAGERN) {
                File f = new File(datei.getText().trim());
                if (datei.getText().trim().isEmpty() || !f.isFile()) {
                    return falsch(datei, "Zum Einlagern eine Datei wählen.");
                }
                if (f.length() == 0) {
                    return falsch(datei, "Die Datei " + f.getName() + " ist leer – es gibt nichts einzulagern.");
                }
            } else if (weg == Weg.VERWEIS) {
                if (quelle.getSelectedItem() == null) {
                    return "Es ist keine Quelle eingetragen.";
                }
                String n = dateiname.getText().trim();
                if (n.isEmpty() || n.length() > 255 || n.contains("/") || n.contains("\\")) {
                    return falsch(dateiname, "Der Dateiname in der Quelle fehlt oder hat einen Ordneranteil.");
                }
            } else {
                String u = url.getText().trim();
                String klein = u.toLowerCase(java.util.Locale.ROOT);
                if (!(klein.startsWith("http://") || klein.startsWith("https://")) || u.contains(" ") || u.length() > 2000
                        || u.length() < 10) {
                    return falsch(url, "Eine Adresse beginnt mit http:// oder https:// und hat keine Leerzeichen.");
                }
            }
        }
        if (modus == Modus.FASSUNG) {
            return null;
        }
        String k = kennung.getText().trim();
        if (k.isEmpty() || k.length() > 60) {
            return falsch(kennung, "Die Kennung hat 1 bis 60 Zeichen.");
        }
        String t = titel.getText().trim();
        if (t.isEmpty() || t.length() > 400) {
            return falsch(titel, "Der Titel hat 1 bis 400 Zeichen.");
        }
        try {
            MedienDienst.dauerMs(dauer.getText());
        } catch (IllegalArgumentException x) {
            return falsch(dauer, x.getMessage());
        }
        if (sprache.getText().trim().length() > 10) {
            return falsch(sprache, "Die Sprache hat höchstens 10 Zeichen, z. B. de.");
        }
        for (Spalte s : spalten) {
            String w = wert(s);
            Kurzfeld feld = felder.get(s.name()) instanceof Kurzfeld kf ? kf : null;
            if (w == null) {
                if (s.pflicht()) {
                    return falsch(feld, "„" + s.titel() + "“ ist Pflicht.");
                }
                continue;
            }
            if ("TEXT".equals(s.art()) && w.length() > (s.laenge() == null ? 200 : s.laenge())) {
                return falsch(feld, "„" + s.titel() + "“ fasst höchstens " + (s.laenge() == null ? 200 : s.laenge())
                        + " Zeichen.");
            }
            if ("ZAHL".equals(s.art()) && !w.matches("-?\\d{1,18}([.,]\\d{1,10})?")) {
                return falsch(feld, "„" + s.titel() + "“ ist eine Zahl, z. B. 12 oder 12,5.");
            }
            if ("DATUM".equals(s.art()) && !istDatum(w)) {
                return falsch(feld, "„" + s.titel() + "“ ist ein Datum, z. B. 24.12.2026.");
            }
        }
        return null;
    }

    private static String falsch(Kurzfeld feld, String text) {
        if (feld != null) {
            feld.setzeUngueltig(true);
        }
        return text;
    }

    /** Ein Datum als TT.MM.JJJJ oder JJJJ-MM-TT, das es gibt. */
    static boolean istDatum(String w) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})").matcher(w);
            if (m.matches()) {
                LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
                return true;
            }
            if (w.matches("\\d{4}-\\d{2}-\\d{2}")) {
                LocalDate.parse(w);
                return true;
            }
            return false;
        } catch (RuntimeException x) {
            return false;
        }
    }

    // ------------------------------------------------------------------ Tun

    void waehleWeg(Weg w) {
        weg = w;
        karten.show(stapel, w.name());
        for (int i = 0; i < wege.length; i++) {
            if (wegKnopf[i] != null) {
                wegKnopf[i].setzeAktiv(wege[i] == w);
            }
        }
        bezeichnung.setEnabled(w != Weg.OHNE);
    }

    /** Eine Datei wurde genannt: Kennung und Titel vorschlagen, solange dort nichts Eigenes steht. */
    private void vorschlagen(String name) {
        if (modus != Modus.NEU || name == null || name.isBlank()) {
            return;
        }
        String k = MedienDienst.kennungAus(name);
        if (kennung.getText().trim().isEmpty() || kennung.getText().trim().equals(vorschlagKennung)) {
            kennung.setze(k);
            vorschlagKennung = k;
        }
        String t = k.replace('_', ' ').trim();
        if (titel.getText().trim().isEmpty() || titel.getText().trim().equals(vorschlagTitel)) {
            titel.setze(t);
            vorschlagTitel = t;
        }
    }

    private void dateiFragen() {
        File f = Dateiwahl.oeffnen(this, "Datei einlagern", "medien.einlagern", null);
        if (f != null) {
            datei.setze(f.getAbsolutePath());
            vorschlagen(f.getName());
        }
    }

    private Quelle quelleGewaehlt() {
        int i = quelle.getSelectedIndex();
        return i < 0 || i >= quellen.size() ? null : quellen.get(i);
    }

    private void quelleGewechselt() {
        Quelle q = quelleGewaehlt();
        quellePfad.setText(q == null ? " " : (q.pfad() == null ? "Ordner unbekannt" : q.pfad()));
    }

    private void dateiInQuelleFragen() {
        Quelle q = quelleGewaehlt();
        if (q == null) {
            return;
        }
        File ordner = q.pfad() == null ? null : new File(q.pfad());
        if (ordner == null || !ordner.isDirectory()) {
            melde("Der Ordner der Quelle " + q.name() + " ist von hier nicht erreichbar – den Dateinamen eintippen.", true);
            return;
        }
        String zweck = "quelle." + q.name();
        Dateiwahl.vorbelegen(zweck, ordner);
        File f = Dateiwahl.oeffnen(this, "Datei in der Quelle " + q.name(), zweck, null);
        if (f == null) {
            return;
        }
        if (!gleicherOrdner(ordner, f.getParentFile())) {
            melde(f.getName() + " liegt nicht im Ordner der Quelle " + q.name() + " (" + ordner.getPath() + ").", true);
            return;
        }
        melde(null, false);
        dateiname.setze(f.getName());
        vorschlagen(f.getName());
    }

    private static boolean gleicherOrdner(File a, File b) {
        try {
            return b != null && a.getCanonicalFile().equals(b.getCanonicalFile());
        } catch (IOException x) {
            return false;
        }
    }

    /** Der Schalter unten rechts: prüfen, die Datenbank fragen, schließen – oder die Meldung zeigen. */
    void ok() {
        if (beschaeftigt || geschlossen) {
            return;
        }
        String f = fehler();
        if (f != null) {
            melde(f, true);
            return;
        }
        Inhalt i = modus == Modus.AENDERN ? null : inhalt();
        if (i != null && i.weg() == Weg.EINLAGERN && i.datei().length() >= MedienDienst.RUECKFRAGE_AB
                && !nachfrage.test(i.datei())) {
            return;
        }
        Kern k = modus == Modus.FASSUNG ? null : kern();
        Map<String, String> w = modus == Modus.FASSUNG ? null : werte();
        String t = tabelle.name();
        beschaeftigt = true;
        prozent = -1;
        schalter();
        melde(modus == Modus.NEU ? "Wird angelegt …" : modus == Modus.AENDERN ? "Wird gespeichert …"
                : "Wird hinzugefügt …", false);
        String auftrag = modus == Modus.NEU ? "Medium " + k.kennung() + " in " + t + " anlegen" : modus == Modus.AENDERN
                ? "Medium " + medium.kennung() + " in " + t + " ändern" : "Fassung zu " + medium.kennung() + " in " + t;
        sitzung.auftrag(auftrag, a -> {
            switch (modus) {
                case NEU:
                    return MedienDienst.anlegen(a, t, k, w, i, this::fortschritt);
                case AENDERN:
                    MedienDienst.aendern(a, t, medium.id(), k, w);
                    return medium.id();
                default:
                    MedienDienst.fassung(a, t, medium.id(), i, this::fortschritt);
                    return medium.id();
            }
        }, id -> {
            beschaeftigt = false;
            geschlossen = true;
            schliessen.run();
            fertig.accept(id);
        }, x -> {
            beschaeftigt = false;
            schalter();
            melde(abgebrochen(x) ? "Abgebrochen – nichts gespeichert." : Protokoll.kurz(x), true);
        });
    }

    private static boolean abgebrochen(Throwable x) {
        for (Throwable t = x; t != null; t = t.getCause()) {
            if (t instanceof CancellationException) {
                return true;
            }
        }
        return false;
    }

    /** Vom Faden der Sitzung: zeigt den Stand des Einlagerns, je Prozent einmal. */
    private void fortschritt(long geschrieben, long gesamt) {
        int p = gesamt <= 0 ? 0 : (int) (geschrieben * 100 / gesamt);
        if (p != prozent) {
            prozent = p;
            SwingUtilities.invokeLater(() -> {
                if (beschaeftigt) {
                    melde("Einlagern … " + MedienDienst.groesse(geschrieben) + " von " + MedienDienst.groesse(gesamt)
                            + " (" + p + " %)", false);
                }
            });
        }
    }

    /** „Abbrechen“: schließt – oder bricht das laufende Einlagern ab. */
    void abbruch() {
        if (beschaeftigt) {
            sitzung.abbrechen();
        } else {
            geschlossen = true;
            schliessen.run();
        }
    }

    // ------------------------------------------------------------------ Anzeige

    private void melde(String text, boolean fehler) {
        meldung.setText(text == null || text.isEmpty() ? " " : text);
        meldung.setForeground(fehler ? Look.fehler() : Look.leise());
        meldung.setToolTipText(fehler ? text : null);
    }

    private void schalter() {
        ok.setEnabled(!beschaeftigt);
        abbrechen.setText(beschaeftigt ? "Abbrechen" : "Schließen");
    }

    private void fuellen() {
        if (modus == Modus.NEU) {
            bezeichnung.setze("Original");
        }
        if (medium != null && modus == Modus.AENDERN) {
            kennung.setze(medium.kennung());
            titel.setze(medium.titel());
            for (int i = 0; i < MedienDienst.ARTEN.length; i++) {
                if (MedienDienst.ARTEN[i].equals(medium.art())) {
                    art.setSelectedIndex(i);
                }
            }
            dauer.setze(dauerVorher);
            sprache.setze(medium.sprache() == null ? "" : medium.sprache());
            schlagworte.setze(medium.schlagworte() == null ? "" : medium.schlagworte());
            for (Spalte s : spalten) {
                Wert w = medium.wert(s.name());
                String text = w == null ? null : w.text();
                JComponent f = felder.get(s.name());
                if (f instanceof FComboBox c) {
                    c.setSelectedItem(text == null ? LEER : text);
                } else {
                    ((Kurzfeld) f).setze(text == null ? "" : text);
                }
                vorher.put(s.name(), wert(s));
            }
        }
        quelleGewechselt();
    }

    // ------------------------------------------------------------------ Aufbau

    private void bauen() {
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(16, 22, 14, 22));
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 14));
        int y = 0;
        if (modus != Modus.AENDERN) {
            y = titelzeile(form, y, modus == Modus.NEU ? "Erster Inhalt – er wird die Hauptfassung" : "Inhalt");
            JPanel wahl = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            wahl.setOpaque(false);
            for (int i = 0; i < wege.length; i++) {
                Weg w = wege[i];
                wegKnopf[i] = new Wahlknopf(w.titel, w.speicherart == null ? null : "Speicherart " + w.speicherart);
                wegKnopf[i].addActionListener(e -> waehleWeg(w));
                wahl.add(wegKnopf[i]);
            }
            y = zeile(form, y, "Weg", wahl, true);
            stapel.setOpaque(false);
            stapel.add(reihe(datei, dateiWaehlen), Weg.EINLAGERN.name());
            JPanel verweis = new JPanel(new BorderLayout(0, 4));
            verweis.setOpaque(false);
            verweis.add(reihe(quelle, dateiname, quelleWaehlen), BorderLayout.NORTH);
            verweis.add(quellePfad, BorderLayout.SOUTH);
            stapel.add(verweis, Weg.VERWEIS.name());
            stapel.add(reihe(url), Weg.ADRESSE.name());
            JLabel ohne = new JLabel("Das Medium bekommt seine Fassungen später.");
            marken.add(ohne);
            stapel.add(reihe(ohne), Weg.OHNE.name());
            y = zeile(form, y, "Inhalt", stapel, true);
            y = zeile(form, y, "Bezeichnung", bezeichnung, false);
            marken.add(quellePfad);
        }
        if (modus != Modus.FASSUNG) {
            y = titelzeile(form, y, "Kern");
            y = zeile(form, y, "Kennung", kennung, false);
            y = zeile(form, y, "Titel", titel, true);
            y = zeile(form, y, "Art", art, false);
            y = zeile(form, y, "Dauer", dauer, false);
            y = zeile(form, y, "Sprache", sprache, false);
            y = zeile(form, y, "Schlagworte", schlagworte, true);
            if (!spalten.isEmpty()) {
                y = titelzeile(form, y, "Eigene Spalten");
            }
            for (Spalte s : spalten) {
                JComponent f;
                if ("JANEIN".equals(s.art())) {
                    f = new FComboBox(new String[] {LEER, "Ja", "Nein"});
                } else if ("AUSWAHL".equals(s.art())) {
                    List<String> w = new ArrayList<>(List.of(LEER));
                    for (String x : (s.auswahl() == null ? "" : s.auswahl()).split("\\|")) {
                        if (!x.isBlank()) {
                            w.add(x.trim());
                        }
                    }
                    f = new FComboBox(w.toArray(new String[0]));
                } else {
                    f = new Kurzfeld("DATUM".equals(s.art()) ? "TT.MM.JJJJ" : "ZAHL".equals(s.art()) ? "Zahl"
                            : "höchstens " + (s.laenge() == null ? 200 : s.laenge()) + " Zeichen",
                            "TEXT".equals(s.art()) ? 520 : 160, false);
                }
                felder.put(s.name(), f);
                y = zeile(form, y, s.titel() + (s.pflicht() ? " *" : ""), f, "TEXT".equals(s.art()));
            }
        }
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = y;
        c.weighty = 1;
        form.add(new JLabel(), c);
        FScrollPane rollen = new FScrollPane(form);
        add(rollen, BorderLayout.CENTER);

        JPanel unten = new JPanel(new BorderLayout(12, 0));
        unten.setOpaque(false);
        unten.add(meldung, BorderLayout.CENTER);
        JPanel knoepfe = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        knoepfe.setOpaque(false);
        ok.setText(modus == Modus.NEU ? "Anlegen" : modus == Modus.AENDERN ? "Speichern" : "Hinzufügen");
        ok.setVariant(FButtonVariant.PRIMARY);
        abbrechen.setVariant(FButtonVariant.GHOST);
        for (FButton b : new FButton[] {dateiWaehlen, quelleWaehlen}) {
            b.setVariant(FButtonVariant.GHOST);
        }
        knoepfe.add(abbrechen);
        knoepfe.add(ok);
        unten.add(knoepfe, BorderLayout.EAST);
        add(unten, BorderLayout.SOUTH);

        ok.addActionListener(e -> ok());
        abbrechen.addActionListener(e -> abbruch());
        dateiWaehlen.addActionListener(e -> dateiFragen());
        quelleWaehlen.addActionListener(e -> dateiInQuelleFragen());
        quelle.addActionListener(e -> quelleGewechselt());
        datei.addActionListener(e -> vorschlagen(new File(datei.getText().trim()).getName()));
        dateiname.addActionListener(e -> vorschlagen(dateiname.getText()));
        schalter();
    }

    private static JPanel reihe(JComponent... teile) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        p.setOpaque(false);
        for (int i = 0; i < teile.length; i++) {
            if (i > 0) {
                p.add(javax.swing.Box.createHorizontalStrut(8));
            }
            p.add(teile[i]);
        }
        return p;
    }

    private int titelzeile(JPanel form, int y, String text) {
        JLabel l = new JLabel(text);
        titelzeilen.add(l);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = y;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(y == 0 ? 0 : 14, 0, 4, 0);
        form.add(l, c);
        return y + 1;
    }

    private int zeile(JPanel form, int y, String marke, JComponent feld, boolean breit) {
        JLabel l = new JLabel(marke);
        marken.add(l);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = y;
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(4, 0, 4, 14);
        form.add(l, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = breit ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
        c.insets = new Insets(4, 0, 4, 0);
        form.add(feld, c);
        return y + 1;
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
        meldung.setFont(Look.schrift(FFontRole.BODY));
    }
}
