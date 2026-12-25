package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import javax.swing.JComponent;
import javax.swing.JTabbedPane;
import javax.swing.JTable;

/** E10 „Dashboard“: die fünf Reiter mit den echten Zahlen, ein Sprung zum Umlagern und der Bericht. */
final class FilmE10 extends Regie {

    private FilmE10(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE10(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        File dokumente = new File(heim, "Dokumente");
        dokumente.mkdirs();
        for (File f : dokumente.listFiles()) {
            f.delete();
        }
        Dateiwahl.vorbelegen("bericht", dokumente);

        verbinden();
        parken();
        bild("start");
        druecke("modul", leiste("dashboard"));
        ruhe(1500);
        bild("uebersicht");
        Modul d = modul("dashboard");
        JTabbedPane reiter = teil(d, "reiter");
        Component uebersicht = teil(d, "uebersicht");
        for (String k : new String[] {"Bestand", "Speicher", "Läufe", "Zustand"}) {
            ort("kachel_" + k.charAt(0), (Component) holen(() -> ruf(uebersicht, "kachel", k)));
        }

        // ---- Bestand
        druecke("bestand", (Rectangle) flaeche((Component) holen(() -> ruf(uebersicht, "kachel", "Bestand")), null));
        ruhe(1500);
        bild("bestand_ganz");
        Component bestand = teil(d, "bestand");
        ort("medien", (JComponent) teil(bestand, "medien"));
        ort("fassungen", (JComponent) teil(bestand, "fassungen"));
        ort("formate", (JComponent) teil(bestand, "formate"));
        JComponent arten = teil(bestand, "speicher");
        ort("arten", arten);
        druecke("eingelagert", balken(arten, 1));
        ruhe(1200);
        ruhig();
        bild("umlagern");
        Component blatt = teil(modul("abgleich"), "umlagern");
        ort("pille", pille(teil(blatt, "arten"), "Eingelagert"));

        // ---- Speicher, Läufe, Zustand
        druecke("zurueck", leiste("dashboard"));
        ruhe(1200);
        bild("zurueck_ganz");
        druecke("speicher", reiter(reiter, "Speicher"));
        ruhe(1200);
        bild("speicher_ganz");
        Component speicher = teil(d, "speicher");
        ort("in_db", (JComponent) teil(speicher, "teile"));
        ort("in_ordnern", (JComponent) teil(speicher, "ordner"));
        druecke("laeufe", reiter(reiter, "Läufe"));
        ruhe(1200);
        bild("laeufe_ganz");
        Component laeufe = teil(d, "laeufe");
        JTable alle = holen(() -> (JTable) ruf(teil(laeufe, "tafel"), "tabelle"));
        ort("liste", holen(() -> flaeche(alle, alle.getVisibleRect())));
        int umgelagert = holen(() -> {
            for (int i = 0; i < alle.getRowCount(); i++) {
                Rectangle r = alle.getCellRect(i, 0, true);
                if (String.valueOf(alle.getValueAt(i, 1)).contains("Umlagern") && alle.getVisibleRect().contains(r)) {
                    return i;
                }
            }
            return -1;
        });
        System.out.println("Umlagern steht in Zeile " + umgelagert + " von " + alle.getRowCount());
        druecke("zustand", reiter(reiter, "Zustand"));
        ruhe(1200);
        bild("zustand_ganz");

        // ---- Bericht
        druecke("uebersicht2", reiter(reiter, "Übersicht"));
        ruhe(1200);
        bild("uebersicht2_ganz");
        anklicken("bericht", (Component) teil(uebersicht, "bericht"));
        Window w = naechstes(null);
        parken();
        ruhe(500);
        bild("dialog");
        ort("dialog", new Rectangle(w.getBounds()));
        druecke("sichern", flaeche(knopf("Speichern"), null));
        bis(() -> dialog() == null);
        ruhe(600);
        bild("gespeichert");
        for (File f : dokumente.listFiles()) {
            System.out.println("Bericht: " + f.getName() + ", " + Files.readAllLines(f.toPath()).size() + " Zeilen");
        }
    }

    /** Eine Zeile in einer Liste von Querbalken, über die ganze Breite. */
    private static Rectangle balken(JComponent c, int zeile) throws Exception {
        return holen(() -> {
            int von = -1;
            int bis = 0;
            for (int y = 0; y < c.getHeight(); y++) {
                if ((Integer) ruf(c, "zeileBei", y) == zeile) {
                    von = von < 0 ? y : von;
                    bis = y;
                }
            }
            return flaeche(c, new Rectangle(0, von, c.getWidth(), bis - von + 1));
        });
    }
}
