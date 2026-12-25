package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.betrachter.BetrachterModul;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Markenliste;
import com.dan.mediadbstudio.betrachter.wiedergabe.Transportleiste;
import com.dan.mediadbstudio.bibliothek.BibliothekModul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Suchfeld;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.io.File;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;

/** E02 „Filme ansehen“: aus der Bibliothek in den Betrachter, springen, Fassung, Vollbild und Tempo wechseln, Standbild. */
final class FilmE02 extends Regie {

    private FilmE02(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE02(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        // ---- öffnen
        verbinden();
        oeffne("bibliothek");
        BibliothekModul b = modul("bibliothek");
        Suchfeld wonach = teil(b, "suchfeld");
        edt(() -> {
            wonach.setText("GEOTIFF");
            wonach.postActionEvent();
        });
        ruhe(900);
        ruhig();
        parken();
        bild("start");
        JTable liste = teil(b, "liste");
        druecke("medium", tabellenzeile(liste, zeile(liste, "VIDEOS_GEOTIFF/E02")));
        druecke("ansehen", flaeche(teil(b, "ansehen"), null));
        BetrachterModul m = modul("betrachter");
        bis(() -> !spieler.isEmpty() && spieler.get(0).zustand() == Zustand.BEREIT);
        parken();
        ruhe(600);
        bild("bereit");
        FilmAnsicht v = holen(() -> m.vorn().film());
        ort("bild", v.flaeche());
        ort("transport", v.leiste());
        ort("meldung", (JComponent) teil(m.vorn(), "meldung"));
        fokus(v);
        taste(KeyEvent.VK_SPACE);
        spielt("film_start", 1.7);
        taste(KeyEvent.VK_SPACE);
        bild("pause");
        taste(KeyEvent.VK_SPACE);
        spielt("film_weiter", 6.0);

        // ---- springen
        Markenliste marken = v.markenliste();
        ort("markenliste", marken);
        druecke("kapitel", marke(marken, 3));
        spielt("film_kapitel", 3.4);
        druecke("gesprochen", pille(teil(marken, "wahl"), "Gesprochen"));
        spielt("film_gesprochen", 2.3);
        druecke("satz", marke(marken, holen(() -> stelle(marken, "0:40"))));
        spielt("film_satz", 3.1);
        fokus(v);
        taste(KeyEvent.VK_RIGHT);
        spielt("film_vor", 1.2);
        taste(KeyEvent.VK_LEFT);
        spielt("film_zurueck", 2.5);
        JComponent stelle = teil(v.leiste(), "stelle");
        ort("stelle", stelle);
        Rectangle s = flaeche(stelle, null);
        ziehe("ziehen", aufLeiste(s, v, v.abspieler().zeitMs()), aufLeiste(s, v, 19_000), .9);
        parken();
        spielt("film_gezogen", 1.9);

        // ---- einstellen
        Auswahlpille fassung = teil(m.vorn(), "fassungswahl");
        aufgeklappt("fassung", fassung, "Ohne Stimme", "film_fassung_auf", .7);
        bis(() -> spieler.size() == 2 && spieler.get(1).zustand() == Zustand.SPIELT);
        parken();
        bild("fassung");
        FilmAnsicht w = holen(() -> m.vorn().film());
        spielt("film_ohne_stimme", 2.1);
        ort("vollbildknopf", (JComponent) teil(w.leiste(), "vollbild"));
        edt(() -> w.setzeVollbild(true));
        ruhe(700);
        bild("vollbild");
        Bildabspieler p = spieler.get(1);
        p.bereit(2.8);
        // solange sich die Maus bewegt, bleibt die Leiste stehen, danach verschwindet sie
        lauf("film_vollbild", 2.6, (von, bis) -> {
            if (von < .3) {
                zucken((int) Math.round(von * TAKT));
            }
            p.vor(bis - von);
            ruhe(1);
        });
        edt(() -> w.setzeVollbild(false));
        ruhe(700);
        parken();
        bild("fenster");
        spielt("film_fenster", 1.4);
        aufgeklappt("tempo", teil(w.leiste(), "tempo"), "2×", "film_tempo_auf", .7);
        parken();
        bild("tempo");
        spielt("film_doppelt", 2.2);

        // ---- Standbild
        druecke("standbild", flaeche(teil(w.leiste(), "standbild"), null));
        JPopupMenu menue = holen(() -> (JPopupMenu) teil(m, "standbildMenue"));
        ort("standbildmenue", menue);
        List<JMenuItem> l = alle(menue, JMenuItem.class);
        ort("als_png", l.get(0));
        ort("als_fassung", l.get(1));
    }

    /** Die Tasten des Betrachters gelten, solange sein Bild den Fokus hat. */
    private void fokus(FilmAnsicht v) throws Exception {
        edt(() -> v.flaeche().requestFocusInWindow());
        ruhe(200);
    }

    /** Eine Zeile der Sprungmarken, in Sicht. */
    private static Rectangle marke(Markenliste liste, int nr) throws Exception {
        JComponent zeilen = teil(liste, "zeilen");
        List<Rectangle> lagen = teil(zeilen, "lagen");
        return holen(() -> flaeche(zeilen, lagen.get(nr).intersection(zeilen.getVisibleRect())));
    }

    private static int stelle(Markenliste liste, String zeit) {
        List<String> z = liste.zeilen();
        for (int i = 0; i < z.size(); i++) {
            if (z.get(i).startsWith(zeit + " ")) {
                return i;
            }
        }
        throw new IllegalArgumentException("Kein Satz bei " + zeit + ": " + z);
    }

    /** Wo auf der Leiste diese Stelle liegt. */
    private static Point aufLeiste(Rectangle leiste, FilmAnsicht v, long ms) throws Exception {
        int rand = (Integer) ruf(teil(v.leiste(), "stelle"), "rand");
        return new Point(leiste.x + rand + (int) Math.round((leiste.width - 2. * rand) * ms / v.abspieler().dauerMs()), leiste.y + leiste.height / 2);
    }

    /** Wie {@link #waehle}, aber der Film läuft weiter, während die Liste offen ist. */
    private void aufgeklappt(String name, Auswahlpille pille, String text, String film, double sekunden) throws Exception {
        anklicken(name + "_auf", pille);
        spielt(film, sekunden);
        Component p = holen(() -> alle(pille.liste(), JMenuItem.class).stream().filter(i -> i.getText().startsWith(text)).findFirst().orElseThrow());
        Rectangle r = ort(name + "_eintrag", p);
        zeigen(r);
        bild(name + "_zeig");
        druecke();
    }
}
