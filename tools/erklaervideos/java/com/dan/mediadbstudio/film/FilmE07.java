package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.betrachter.BetrachterModul;
import com.dan.mediadbstudio.betrachter.Reiter;
import com.dan.mediadbstudio.betrachter.bild.BildAnsicht;
import com.dan.mediadbstudio.betrachter.bild.Bildflaeche;
import com.dan.mediadbstudio.betrachter.dokument.CsvTabelle;
import com.dan.mediadbstudio.betrachter.dokument.DokumentAnsicht;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;

/** E07 „Bilder und Dokumente“: das Foto aus E05, ein Heft als PDF, eine Liste als CSV, ein Rundweg als XML. */
final class FilmE07 extends Regie {

    private FilmE07(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE07(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        File werkzeug = new File(System.getProperty("film.werkzeug", "tools/erklaervideos"));
        // der Stand nach E06, dazu eine zweite Mediatabelle mit drei Dokumenten
        Medienspiel.Dateien dateien = (quelle, datei) -> Files.readAllBytes(new File(werkzeug, (datei.endsWith(".jpg") ? "bilder/" : "dokumente/") + datei).toPath());
        Katalogspiel katalog = new Katalogspiel(datenbank, "ERKLAERVIDEO");
        katalog.vorhanden("FOTO", "Fotos", "Bilder von der Küste", List.of(Katalogspiel.liste("ORT", "Ort", "TEXT", new BigDecimal(100), "N", null),
                Katalogspiel.liste("STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch|neblig")));
        Medienspiel fotos = new Medienspiel(datenbank, inhalte, dateien, "FOTO", List.of("ORT", "STIMMUNG"), "25.12.2026 14:30");
        fotos.beiAnzahl(katalog::anzahl);
        long turm = fotos.vorhanden("leuchtturm", "Leuchtturm am Abend", "BILD", Map.of("ORT", "An der Nordsee", "STIMMUNG", "ruhig"));
        fotos.eingelagert(turm, "Original", "leuchtturm.jpg", dateien.von(null, "leuchtturm.jpg"));
        fotos.adresse(turm, "Im Netz", "https://example.org/kueste/leuchtturm.jpg");
        fotos.verwiesen(fotos.vorhanden("seebruecke", "Seebrücke im Nebel", "BILD", Map.of()), "Original", "MEDIEN", "seebruecke.jpg");
        Katalogspiel zweites = new Katalogspiel(datenbank, "ERKLAERVIDEO");
        zweites.vorhanden("KUESTE", "Rund um die Küste", "Hefte, Listen und Wege", List.of());
        Medienspiel blaetter = new Medienspiel(datenbank, inhalte, dateien, "KUESTE", List.of(), "25.12.2026 15:20");
        blaetter.beiAnzahl(zweites::anzahl);
        blaetter.eingelagert(blaetter.vorhanden("leuchtfeuer", "Kleines Heft der Leuchtfeuer", "DOKUMENT", Map.of()), "Original", "leuchtfeuer.pdf", dateien.von(null, "leuchtfeuer.pdf"));
        blaetter.eingelagert(blaetter.vorhanden("rundweg", "Dünenrunde", "DOKUMENT", Map.of()), "Original", "rundweg.xml", dateien.von(null, "rundweg.xml"));
        blaetter.verwiesen(blaetter.vorhanden("strandfunde", "Strandfunde im August", "DOKUMENT", Map.of()), "Original", "MEDIEN", "strandfunde.csv");
        File dokumente = new File(heim, "Dokumente");
        dokumente.mkdirs();
        new File(dokumente, "leuchtfeuer.pdf").delete();
        Dateiwahl.vorbelegen("betrachter.speichern", dokumente);

        verbinden();
        oeffne("bibliothek");
        Modul b = modul("bibliothek");
        waehle("tabelle", (Auswahlpille) teil(b, "tabellenwahl"), "FOTO · Fotos");
        parken();
        bild("start");
        JTable liste = teil(b, "liste");

        // ---- Bild
        doppelt("foto", tabellenzeile(liste, zeile(liste, "leuchtturm")));
        BetrachterModul m = modul("betrachter");
        bis(() -> m.vorn() != null && m.vorn().bild() != null);
        parken();
        ruhe(900);
        bild("foto");
        BildAnsicht v = holen(() -> m.vorn().bild());
        Bildflaeche f = v.flaeche();
        ort("bild", f);
        ort("bildleiste", ((JComponent) teil(v, "zoomText")).getParent());
        rolle("zoom", f, f.getWidth() * .69, f.getHeight() * .30, -7, 1.6);
        Rectangle r = flaeche(f, null);
        ziehe("schieben", new Point(r.x + r.width * 6 / 10, r.y + r.height * 4 / 10), new Point(r.x + r.width * 4 / 10, r.y + r.height * 7 / 10), 1.3);
        parken();
        druecke("einpassen", flaeche(schalter(v, "Einpassen"), null));

        // ---- PDF
        druecke("bib1", leiste("bibliothek"));
        waehle("kueste", (Auswahlpille) teil(b, "tabellenwahl"), "KUESTE · Rund um die Küste");
        doppelt("pdf", tabellenzeile(liste, zeile(liste, "leuchtfeuer")));
        DokumentAnsicht d = dokument(m, "pdf");
        ort("seite", (JComponent) teil(d, "mitte"));
        ort("meldung", (JComponent) teil(m.vorn(), "meldung"));
        Component weiter = teil(teil(d, "pdf"), "naechste");
        druecke("blatt2", flaeche(weiter, null));
        druecke("blatt3", flaeche(weiter, null));
        druecke("blatt4", flaeche(weiter, null));
        JTextComponent suche = teil(d, "suchfeld");
        ort("suchfeld", suche);
        tippe("wort", suche, "Blitz");
        ruhe(500);
        parken();
        bild("treffer");
        ort("trefferzahl", (JComponent) teil(d, "trefferText"));
        Component naechster = teil(d, "naechste");
        druecke("treffer2", flaeche(naechster, null));
        druecke("treffer3", flaeche(naechster, null));
        druecke("treffer4", flaeche(naechster, null));

        // ---- CSV und XML
        druecke("bib2", leiste("bibliothek"));
        doppelt("csv", tabellenzeile(liste, zeile(liste, "strandfunde")));
        DokumentAnsicht c = dokument(m, "csv");
        CsvTabelle t = teil(c, "tabelle");
        ort("csv_tabelle", t);
        JTable tab = holen(t::tabelle);
        druecke("sortiert", kopf(tab, 3));
        druecke("absteigend", kopf(tab, 3));
        ort("fuss", holen(() -> {
            Component u = null;
            for (Component x : t.getComponents()) {
                u = u == null || x.getY() > u.getY() ? x : u;
            }
            return flaeche(u, null);
        }));
        druecke("bib3", leiste("bibliothek"));
        doppelt("xml", tabellenzeile(liste, zeile(liste, "rundweg")));
        DokumentAnsicht x = dokument(m, "xml");
        ort("baum", (JComponent) teil(x, "mitte"));

        // ---- speichern
        Reiter erster = holen(() -> {
            javax.swing.JTabbedPane l = teil(m, "leiste");
            for (int i = 0; i < l.getTabCount(); i++) {
                if (l.getComponentAt(i) instanceof Reiter y && "leuchtfeuer".equals(y.medium().kennung())) {
                    ort("heft", flaeche(l, l.getBoundsAt(i)));
                    return y;
                }
            }
            throw new IllegalStateException("kein Reiter für das Heft");
        });
        druecke("heft", flaeche(((javax.swing.JTabbedPane) teil(m, "leiste")), holen(() -> ((javax.swing.JTabbedPane) teil(m, "leiste")).getBoundsAt(((javax.swing.JTabbedPane) teil(m, "leiste")).indexOfComponent(erster)))));
        anklicken("speichern", (Component) teil(erster, "speichern"));
        java.awt.Window w = naechstes(null);
        parken();
        ruhe(500);
        bild("dialog");
        ort("dialog", new Rectangle(w.getBounds()));
        druecke("sichern", flaeche(knopf("Speichern"), null));
        bis(() -> dialog() == null);
        ruhe(700);
        ruhig();
        bild("sichern");
        ort("gespeichert", (JComponent) teil(erster, "meldung"));
        System.out.println("Meldung: " + holen(erster::meldung));
    }

    private DokumentAnsicht dokument(BetrachterModul m, String name) throws Exception {
        bis(() -> m.vorn() != null && m.vorn().dokument() != null);
        parken();
        ruhe(900);
        bild(name);
        return holen(() -> m.vorn().dokument());
    }

    private static AbstractButton schalter(java.awt.Container c, String text) throws Exception {
        return holen(() -> alle(c, AbstractButton.class).stream().filter(k -> k.isShowing() && text.equals(k.getText())).findFirst().orElseThrow());
    }

    /** Der Kopf einer Spalte. */
    private static Rectangle kopf(JTable t, int spalte) throws Exception {
        return holen(() -> flaeche(t.getTableHeader(), t.getTableHeader().getHeaderRect(spalte)));
    }
}
