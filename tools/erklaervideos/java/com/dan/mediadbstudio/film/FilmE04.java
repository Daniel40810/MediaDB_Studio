package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.tabellen.Assistent;
import com.dan.mediadbstudio.tabellen.Spaltenmaske;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;

/** E04 „Mediatabelle anlegen“: der Assistent mit seinen vier Schritten. Was er schreibt, spielt {@link Katalogspiel} nach. */
final class FilmE04 extends Regie {

    private Assistent a;

    private FilmE04(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE04(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        new Katalogspiel(datenbank, "ERKLAERVIDEO");
        verbinden();
        parken();
        bild("start");
        modulKlick("tabellen");
        Modul m = modul("tabellen");

        // ---- Name und Titel
        anklicken("neu", (Component) teil(m, "neu"));
        Window w = naechstes(null);
        a = holen(() -> alle(w, Assistent.class).get(0));
        ort("dialog", a);
        parken();
        ruhe(500);
        bild("assistent");
        tippe("name", feld("name"), "FOTO");
        tippe("titel", feld("titel"), "Fotos");
        tippe("beschreibung", feld("beschreibung"), "Bilder von der Küste");
        ort("feld_name", feld("name"));
        ort("feld_titel", feld("titel"));
        ort("feld_beschreibung", feld("beschreibung"));
        weiter("weiter_1");

        // ---- eigene Spalten
        Spaltenmaske maske = teil(a, "maske");
        ort("maske", maske);
        ort("meldung", (JComponent) teil(a, "meldung"));
        JTable spalten = teil(a, "spaltenTabelle");
        ort("spalten", spalten.getParent());
        tippe("ort_name", teil(maske, "name"), "ORT");
        tippe("ort_titel", teil(maske, "titel"), "Ort");
        tippe("ort_laenge", teil(maske, "laenge"), "100");
        druecke("ort", flaeche(teil(a, "uebernehmen"), null));
        tippe("stimmung_name", teil(maske, "name"), "STIMMUNG");
        tippe("stimmung_titel", teil(maske, "titel"), "Stimmung");
        waehle("art", (JComboBox<?>) teil(maske, "art"), "Auswahl");
        tippe("werte", teil(maske, "auswahl"), "ruhig|stürmisch|neblig");
        for (String f : new String[] {"name", "titel", "laenge", "auswahl"}) {
            ort("maske_" + f, (JComponent) teil(maske, f));
        }
        druecke("stimmung", flaeche(teil(a, "uebernehmen"), null));
        ort("ordnen", flaeche(teil(a, "hoch"), null).union(flaeche(teil(a, "runter"), null)));

        // ---- Vorschau
        weiter("weiter_2");
        JComponent ddl = teil(a, "ddl");
        ort("ddl", ddl);
        JScrollPane rolle = holen(() -> alle((Container) ddl, JScrollPane.class).get(0));
        rollbalken("rollen", ddl, rolle.getVerticalScrollBar(), 330, 2.0);
        parken();
        bild("vorschau_unten");
        JTextComponent sql = holen(() -> alle((Container) ddl, JTextComponent.class).get(0));
        ort("eigene_zeilen", holen(() -> {
            Rectangle ab = sql.modelToView2D(sql.getText().indexOf("  ort ")).getBounds();
            Rectangle bis = sql.modelToView2D(sql.getText().indexOf("  stimmung ")).getBounds();
            return flaeche(sql, new Rectangle(ab.x, ab.y, sql.getVisibleRect().width - ab.x - 12, bis.y + bis.height - ab.y));
        }));

        // ---- anlegen
        weiter("weiter_3");
        ort("zusammenfassung", (JComponent) teil(a, "zusammenfassung"));
        ort("schliessen", (JComponent) teil(a, "abbrechen"));
        weiter("anlegen");
        ort("ergebnis", (JComponent) teil(a, "ergebnis"));
        weiter("fertig");
        JTable liste = teil(m, "liste");
        druecke("foto", tabellenzeile(liste, zeile(liste, "FOTO")));
        ort("kopf", ((JComponent) teil(m, "kopfName")).getParent());
        ort("spalten_foto", ((JComponent) teil(m, "spaltenTabelle")).getParent());
        ort("spalte_dazu", (AbstractButton) teil(m, "spalteDazu"));
    }

    private JTextComponent feld(String name) throws Exception {
        return teil(a, name);
    }

    private void weiter(String name) throws Exception {
        druecke(name, flaeche(teil(a, "weiter"), null));
    }
}
