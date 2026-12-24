package com.dan.mediadbstudio.tabellen;

import com.dan.fcombobox.FComboBox;
import com.dan.fstyle.FFontRole;
import com.dan.mediadbstudio.oberflaeche.Kippschalter;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Locale;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Die Eingabe einer eigenen Spalte: Name, Titel, Art, Länge, Pflicht, Auswahl.
 * Benutzt im Assistenten (Schritt 2) und beim Hinzufügen zu einer angelegten
 * Mediatabelle. Länge gibt es nur bei Text, Werte nur bei Auswahl.
 */
public final class Spaltenmaske extends JPanel {

    private static final String[] ARTNAMEN = {"Text", "Zahl", "Datum", "Ja/Nein", "Auswahl"};

    final Kurzfeld name = new Kurzfeld("NAME", 180, true);
    final Kurzfeld titel = new Kurzfeld("Titel, wie er im Studio steht", 260, false);
    final FComboBox art = new FComboBox(ARTNAMEN);
    final Kurzfeld laenge = new Kurzfeld("200", 70, true);
    final Kippschalter pflicht = new Kippschalter();
    final Kurzfeld auswahl = new Kurzfeld("Werte, getrennt durch |", 260, false);
    private final JLabel[] marken = new JLabel[6];
    private boolean nurTitel;

    public Spaltenmaske() {
        super(new GridBagLayout());
        setOpaque(false);
        String[] texte = {"Name", "Titel", "Art", "Länge", "Pflicht", "Auswahl"};
        javax.swing.JComponent[] felder = {name, titel, art, laenge, pflicht, auswahl};
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 0, 4, 10);
        c.anchor = GridBagConstraints.WEST;
        for (int i = 0; i < texte.length; i++) {
            marken[i] = new JLabel(texte[i]);
            marken[i].setFont(Look.schrift(FFontRole.CAPTION));
            marken[i].setForeground(Look.leise());
            c.gridx = i % 2 * 2;
            c.gridy = i / 2;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            add(marken[i], c);
            c.gridx++;
            c.weightx = 1;
            c.fill = felder[i] == pflicht ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
            add(felder[i], c);
        }
        art.addActionListener(e -> nachArt());
        nachArt();
    }

    private void nachArt() {
        String a = artGewaehlt();
        laenge.setEnabled(!nurTitel && "TEXT".equals(a));
        auswahl.setEnabled(!nurTitel && "AUSWAHL".equals(a));
    }

    String artGewaehlt() {
        int i = Math.max(0, art.getSelectedIndex());
        return TabellenDienst.ARTEN[i];
    }

    /** Nur der Titel lässt sich ändern (Spalte einer angelegten Mediatabelle). */
    public void setzeNurTitel(boolean ja) {
        nurTitel = ja;
        name.setEnabled(!ja);
        art.setEnabled(!ja);
        pflicht.setEnabled(!ja);
        nachArt();
    }

    /** Der Name liegt fest (Spalte ändern im Entwurf). */
    public void setzeNameFest(boolean ja) {
        name.setEnabled(!ja && !nurTitel);
    }

    /** Füllt die Maske; {@code null} leert sie. */
    public void setze(Spalte s) {
        name.setze(s == null ? "" : s.name());
        titel.setze(s == null ? "" : s.titel());
        int i = 0;
        for (int k = 0; s != null && k < TabellenDienst.ARTEN.length; k++) {
            if (TabellenDienst.ARTEN[k].equals(s.art())) {
                i = k;
            }
        }
        art.setSelectedIndex(i);
        laenge.setze(s == null || s.laenge() == null ? "" : String.valueOf(s.laenge()));
        pflicht.setze(s != null && s.pflicht());
        auswahl.setze(s == null || s.auswahl() == null ? "" : s.auswahl());
        nachArt();
    }

    /** Was an der Eingabe nicht stimmt, oder {@code null}. Markiert das Feld. */
    public String fehler() {
        name.setzeUngueltig(false);
        titel.setzeUngueltig(false);
        laenge.setzeUngueltig(false);
        auswahl.setzeUngueltig(false);
        String f = TabellenDienst.nameFehler(name.getText(), 30, "der Spalte");
        if (f != null) {
            name.setzeUngueltig(true);
            return f;
        }
        String t = titel.getText().trim();
        if (t.isEmpty() || t.length() > 200) {
            titel.setzeUngueltig(true);
            return "Die Spalte braucht einen Titel von höchstens 200 Zeichen.";
        }
        String a = artGewaehlt();
        if ("TEXT".equals(a) && !laenge.getText().trim().isEmpty()) {
            try {
                int n = Integer.parseInt(laenge.getText().trim());
                if (n < 1 || n > 4000) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException x) {
                laenge.setzeUngueltig(true);
                return "Die Länge einer Textspalte liegt zwischen 1 und 4000 Zeichen.";
            }
        }
        if ("AUSWAHL".equals(a) && auswahl.getText().replace("|", "").trim().isEmpty()) {
            auswahl.setzeUngueltig(true);
            return "Eine Auswahl braucht ihre Werte, getrennt durch |.";
        }
        return null;
    }

    /** Die Eingabe als Spalte; vorher {@link #fehler()} fragen. */
    public Spalte wert() {
        String a = artGewaehlt();
        Integer l = "TEXT".equals(a) && !laenge.getText().trim().isEmpty() ? Integer.valueOf(laenge.getText().trim()) : null;
        String w = "AUSWAHL".equals(a) ? auswahl.getText().trim() : null;
        return new Spalte(name.getText().trim().toUpperCase(Locale.ROOT), titel.getText().trim(), a, l, pflicht.an(), w, 0,
                false);
    }
}
