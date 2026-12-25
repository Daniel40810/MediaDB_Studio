package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.bibliothek.BibliothekModul;
import com.dan.mediadbstudio.dashboard.DashboardModul;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Kennzahl;
import com.dan.mediadbstudio.suche.E2Zugang;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/** E01 „Rundgang“: verbinden, Startseite, die Module der Reihe nach, von einem Treffer der Suche in den Film, Protokoll. */
final class FilmE01 extends Regie {

    private FilmE01(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE01(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        // ---- verbinden
        parken();
        bild("start");
        anklicken("verbinden", schaltflaeche("Verbinden …"));
        Window w = naechstes(null);
        ort("profile", w);
        parken();
        bild("profilwahl");
        druecke("anmelden", flaeche(knopf("Verbinden"), null));
        verbunden();
        bild("verbunden");
        List<Kennzahl> zahlen = holen(() -> alle((Container) studio.start().ansicht(), Kennzahl.class));
        Rectangle alle = flaeche(zahlen.get(0), null);
        for (Kennzahl k : zahlen) {
            alle = alle.union(flaeche(k, null));
        }
        ort("kennzahlen", alle);
        ort("umgebung", (JComponent) studio.start().ampeln());
        ort("leiste", leiste("start").union(leiste("dashboard")));

        // ---- Medien
        modulKlick("tabellen");
        modulKlick("bibliothek");
        BibliothekModul b = modul("bibliothek");
        JTable liste = teil(b, "liste");
        ort("liste", liste.getParent());
        druecke("medium", tabellenzeile(liste, zeile(liste, "VIDEOS_CTX/E01")));
        druecke("fassungen", flaeche(schalter((Container) b.ansicht(), "Fassungen", AbstractButton.class), null));
        // im schmalen Blatt nach unten rollen, bis alle vier Fassungen zu sehen sind
        JTable fassungen = teil(b, "fassungenTabelle");
        JScrollPane blatt = holen(() -> {
            for (Container c = fassungen.getParent(); c != null; c = c.getParent()) {
                if (c instanceof JScrollPane p && p.getVerticalScrollBar().getMaximum() > p.getVerticalScrollBar().getVisibleAmount()) {
                    return p;
                }
            }
            throw new IllegalStateException("Das Blatt lässt sich nicht rollen");
        });
        Rectangle unten = holen(() -> SwingUtilities.convertRectangle(fassungen, new Rectangle(0, 0, fassungen.getWidth(), fassungen.getHeight()), blatt.getViewport().getView()));
        int weg = holen(() -> Math.max(0, unten.y + unten.height + 12 - blatt.getViewport().getHeight() - blatt.getVerticalScrollBar().getValue()));
        System.out.println("Rollweg " + weg);
        rollbalken("rollen", blatt, blatt.getVerticalScrollBar(), weg, .8);
        parken();
        bild("fassungen_unten");
        ort("fassungsliste", holen(() -> flaeche(fassungen, fassungen.getVisibleRect())));

        // ---- Finden
        modulKlick("suche");
        Modul s = modul("suche");
        JTextComponent feld = teil(s, "suchfeld");
        ort("suchfeld", feld);
        tippe("suchwort", feld, "Überhöhung");
        robotEnter(feld);
        bis(() -> E2Zugang.fertig(s) && E2Zugang.kennungen(s).size() > 0);
        ruhe(1500);
        ruhig();
        parken();
        bild("treffer");
        int treffer = E2Zugang.zeile(s, "ERKLAERVIDEO", "VIDEOS_GEOTIFF/E03");
        System.out.println("Treffer: " + E2Zugang.kennungen(s) + " " + E2Zugang.beschreibe(s, treffer));
        JComponent trefferliste = teil(s, "liste");
        ort("trefferliste", trefferliste.getParent());
        int stelle = E2Zugang.marke(s, treffer, 40_000) + 1; // bei 0:40 steht erst das Kapitel, dann der gesprochene Satz
        anklicken("stelle", flaeche(trefferliste, (Rectangle) ruf(trefferliste, "markenflaeche", treffer, stelle)));
        bis(() -> !spieler.isEmpty());
        parken();
        spielt("film", 5.0);
        ort("kapitel", (JComponent) teil(alle((Container) modul("betrachter").ansicht(), com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht.class).get(0), "markenliste"));

        // ---- Überblick
        modulKlick("abgleich");
        modulKlick("dashboard");
        DashboardModul d = modul("dashboard");
        for (String r : new String[] {"Bestand", "Speicher", "Zustand"}) {
            druecke(r.toLowerCase(java.util.Locale.ROOT), reiter(teil(d, "reiter"), r));
        }
        druecke("protokoll", flaeche(schaltflaeche("Protokoll"), null));
        ort("mitschrift", studio.protokollAnsicht());
    }
}
