package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.suche.E2Zugang;
import java.awt.Rectangle;
import java.io.File;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/** E03 „Suchen“: ein Wort, die Treffer, von einer Stelle in den Film, Bereich, Filter, Minus, Wortfolge, Stand des Index. */
final class FilmE03 extends Regie {

    private Modul s;

    private FilmE03(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE03(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        // ---- suchen
        verbinden();
        oeffne("suche");
        s = modul("suche");
        bis(() -> E2Zugang.fertig(s));
        parken();
        bild("start");
        JTextComponent feld = teil(s, "suchfeld");
        JComponent liste = teil(s, "liste");
        ort("suchfeld", feld);
        ort("trefferliste", liste.getParent());
        tippe("karte", feld, "Karte");
        eingabe(feld, "treffer");
        Schalterleiste bereiche = teil(s, "bereiche");
        ort("bereiche", bereiche);

        // ---- Treffer
        ort("erster", flaeche(liste, block(liste, 0)));
        int treffer = E2Zugang.zeile(s, "ERKLAERVIDEO", "VIDEOS_ORADEV/E06");
        System.out.println("Treffer " + treffer + ": " + E2Zugang.beschreibe(s, treffer));
        // der zweite Treffer steht erst halb da: so weit rollen, bis er oben beginnt
        JScrollPane blatt = (JScrollPane) holen(() -> SwingUtilities.getAncestorOfClass(JScrollPane.class, liste));
        rollbalken("rollen", blatt, blatt.getVerticalScrollBar(), ((Rectangle) ruf(liste, "block", treffer)).y - 6, .9);
        parken();
        bild("gerollt");
        ort("treffer_film", flaeche(liste, block(liste, treffer)));
        int stelle = E2Zugang.marke(s, treffer, 41_000);
        Rectangle erste = (Rectangle) ruf(liste, "markenflaeche", treffer, 0);
        ort("stellen", flaeche(liste, erste.union((Rectangle) ruf(liste, "markenflaeche", treffer, stelle))));
        anklicken("stelle", flaeche(liste, (Rectangle) ruf(liste, "markenflaeche", treffer, stelle)));
        bis(() -> !spieler.isEmpty());
        parken();
        bild("im_film");
        spielt("film", 4.0);

        // ---- eingrenzen
        modulKlick("suche");
        druecke("titel", pille(bereiche, "Titel"));
        gesucht();
        bild("titel");
        druecke("alles", pille(bereiche, "Alles"));
        gesucht();
        bild("alles");
        Auswahlpille dauer = teil(s, "dauerwahl");
        ort("filter", flaeche(teil(s, "artwahl"), null).union(flaeche(teil(s, "formatwahl"), null)));
        waehle("dauer", dauer, "unter 1 Minute");
        gesucht();
        bild("dauer");
        druecke("ohne_filter", flaeche(teil(s, "filterWeg"), null));
        gesucht();
        bild("ohne_filter");
        edt(() -> feld.setCaretPosition(feld.getDocument().getLength()));
        tippe("minus", feld, " -Oracle");
        eingabe(feld, "ohne_oracle");
        edt(() -> feld.selectAll());
        tippe("folge", feld, "\"Oracle Text\"");
        eingabe(feld, "wortfolge");

        ort("ausdruck", flaeche(teil(s, "roh"), null).union(flaeche(teil(s, "rohText"), null)));

        // ---- Index
        ort("index", (JComponent) teil(s, "standfeld"));
        ort("abgleichen", (JComponent) teil(s, "abgleichen"));
        ort("neu_aufbauen", (JComponent) teil(s, "neuAufbauen"));
    }

    private void eingabe(JTextComponent feld, String name) throws Exception {
        robotEnter(feld);
        gesucht();
        parken();
        bild(name);
        System.out.println(name + ": " + E2Zugang.unterzeile(s));
    }

    private void gesucht() throws Exception {
        bis(() -> E2Zugang.fertig(s));
        ruhe(700);
        ruhig();
    }

    private static Rectangle block(JComponent liste, int nr) throws Exception {
        return ((Rectangle) ruf(liste, "block", nr)).intersection(holen(liste::getVisibleRect));
    }
}
