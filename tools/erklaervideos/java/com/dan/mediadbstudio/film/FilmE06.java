package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Kurzfeld;
import com.dan.mediadbstudio.oberflaeche.Langfeld;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/** E06 „Die Textdatei“: anlegen aus dem Vorschlag, Rohtext, und die Textdatei eines Films. */
final class FilmE06 extends Regie {

    private JPanel editor;

    private FilmE06(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE06(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        // der Stand nach E05
        File bilder = new File(System.getProperty("film.werkzeug", "tools/erklaervideos"), "bilder");
        Katalogspiel katalog = new Katalogspiel(datenbank, "ERKLAERVIDEO");
        katalog.vorhanden("FOTO", "Fotos", "Bilder von der Küste", List.of(Katalogspiel.liste("ORT", "Ort", "TEXT", new BigDecimal(100), "N", null),
                Katalogspiel.liste("STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch|neblig")));
        Medienspiel medien = new Medienspiel(datenbank, inhalte, (quelle, datei) -> Files.readAllBytes(new File(bilder, datei).toPath()), "FOTO",
                List.of("ORT", "STIMMUNG"), "25.12.2026 14:30");
        medien.beiAnzahl(katalog::anzahl);
        long turm = medien.vorhanden("leuchtturm", "Leuchtturm am Abend", "BILD", Map.of("ORT", "An der Nordsee", "STIMMUNG", "ruhig"));
        medien.eingelagert(turm, "Original", "leuchtturm.jpg", Files.readAllBytes(new File(bilder, "leuchtturm.jpg").toPath()));
        medien.adresse(turm, "Im Netz", "https://example.org/kueste/leuchtturm.jpg");
        medien.verwiesen(medien.vorhanden("seebruecke", "Seebrücke im Nebel", "BILD", Map.of()), "Original", "MEDIEN", "seebruecke.jpg");
        medien.jetzt("25.12.2026 15:05");
        verbinden();
        parken();
        bild("start");
        modulKlick("bibliothek");
        Modul b = modul("bibliothek");
        waehle("tabelle", (Auswahlpille) teil(b, "tabellenwahl"), "FOTO · Fotos");

        // ---- der Vorschlag
        anklicken("anlegen_auf", (Component) teil(b, "textKnopf"));
        editor("editor");
        List<Kurzfeld[]> koepfe = teil(editor, "kopfFelder");
        ort("koepfe", holen(() -> flaeche(koepfe.get(0)[0], null).union(flaeche(koepfe.get(koepfe.size() - 1)[1], null))));
        ort("hinweis", (JComponent) teil(editor, "kopfzeile"));
        druecke("kopf_dazu", flaeche(teil(editor, "kopfDazu"), null));
        List<Kurzfeld[]> neue = teil(editor, "kopfFelder");
        Kurzfeld[] letzte = neue.get(neue.size() - 1);
        ort("feld_name", letzte[0]);
        ort("feld_wert", letzte[1]);
        tippe("name", letzte[0], "SCHLAGWORTE");
        tippe("wert", letzte[1], "Leuchtturm, Abend, Nordsee, Licht");
        Map<String, Langfeld> teile = teil(editor, "teilFelder");
        Langfeld kurz = teile.get("KURZBESCHREIBUNG");
        ort("feld_kurz", kurz);
        schreibe("kurz", kurz, "Die Sonne geht im Meer unter. Der Leuchtturm schickt sein Licht über die Dünen.", 2);

        // ---- Rohtext und anlegen
        druecke("rohtext", flaeche(knopf("Rohtext"), null));
        JTextComponent roh = teil(editor, "rohtext");
        ort("rohtext_blatt", roh);
        ort("rohtext_zeilen", holen(() -> flaeche(roh, new Rectangle(8, 6, 620, roh.modelToView2D(roh.getText().length()).getBounds().y + 6))));
        druecke("anlegen", flaeche(teil(editor, "ok"), null));
        bis(() -> dialog() == null);
        ruhe(700);
        ruhig();
        bild("anlegen");
        ort("meldung", (JComponent) teil(b, "meldung"));
        JComponent kern = teil(b, "kern");
        JComponent textdatei = teil(b, "textdatei");
        JScrollPane blatt = (JScrollPane) holen(() -> SwingUtilities.getAncestorOfClass(JScrollPane.class, kern));
        int weg = holen(() -> {
            Rectangle r = SwingUtilities.convertRectangle(textdatei, new Rectangle(0, 0, textdatei.getWidth(), textdatei.getHeight()), blatt.getViewport().getView());
            return r.y + r.height + 8 - blatt.getViewport().getHeight();
        });
        System.out.println("Rollweg " + weg);
        rollbalken("rollen", blatt, blatt.getVerticalScrollBar(), weg, 1.4);
        parken();
        bild("blatt_unten");
        ort("textdatei", holen(() -> flaeche(textdatei, textdatei.getVisibleRect())));
        ort("aendern", (JComponent) teil(b, "aendern"));

        // ---- ein Film: Marken und seine Textdatei
        waehle("filme", (Auswahlpille) teil(b, "tabellenwahl"), "ERKLAERVIDEO · Erklärvideos");
        druecke("marken", flaeche(knopf("Marken"), null));
        ort("markenliste", ((JTable) teil(b, "markenTabelle")).getParent());
        anklicken("film_text", (Component) teil(b, "textKnopf"));
        editor("film_editor");
        List<Kurzfeld[]> kapitel = teil(editor, "kapitelFelder");
        JScrollPane form = (JScrollPane) holen(() -> SwingUtilities.getAncestorOfClass(JScrollPane.class, kapitel.get(0)[0]));
        rollbalken("rollen_kapitel", form, form.getVerticalScrollBar(), holen(() -> unten(form, kapitel.get(0)[0], 60)), 1.4);
        parken();
        bild("kapitel");
        ort("kapitel", holen(() -> flaeche(kapitel.get(0)[0], null).union(flaeche(kapitel.get(kapitel.size() - 1)[1], null))));
        Map<String, Langfeld> film = teil(editor, "teilFelder");
        Langfeld gesprochen = film.get("GESPROCHENER TEXT");
        rollbalken("rollen_text", form, form.getVerticalScrollBar(), holen(() -> unten(form, gesprochen, 60)), 1.4);
        parken();
        bild("gesprochen");
        ort("gesprochen", holen(() -> flaeche(gesprochen, gesprochen.getVisibleRect())));
        ort("hinweis_film", (JComponent) teil(editor, "kopfzeile"));
        ort("kopie", (JComponent) teil(editor, "ok"));
        druecke("zu", flaeche(teil(editor, "schliesser"), null));
    }

    /** Wie weit die Rollfläche noch rollen muss, damit dieses Bauteil so viele Punkte unter ihrem oberen Rand beginnt. */
    private static int unten(JScrollPane p, JComponent c, int luft) {
        Rectangle r = SwingUtilities.convertRectangle(c, new Rectangle(0, 0, c.getWidth(), c.getHeight()), p.getViewport().getView());
        int hoechstens = p.getVerticalScrollBar().getMaximum() - p.getVerticalScrollBar().getVisibleAmount();
        return Math.min(hoechstens, Math.max(0, r.y - luft)) - p.getVerticalScrollBar().getValue();
    }

    private void editor(String name) throws Exception {
        Window w = naechstes(null);
        editor = holen(() -> alle((Container) w, JPanel.class).stream().filter(p -> p.getClass().getSimpleName().equals("Texteditor")).findFirst().orElseThrow());
        parken();
        ruhe(400);
        bild(name);
        ort(name, editor);
    }
}
