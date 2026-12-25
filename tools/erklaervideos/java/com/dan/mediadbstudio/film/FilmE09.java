package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.JTable;

/** E09 „Umlagern“: vier Fotos aus dem Ordner in die Datenbank, eines davon scheitert; der Leuchtturm geht den Weg zurück. */
final class FilmE09 extends Regie {

    private FilmE09(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE09(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        File bilder = new File(System.getProperty("film.werkzeug", "tools/erklaervideos"), "bilder");
        Abgleichspiel abgleich = new Abgleichspiel(datenbank, new File(heim, "Quellen"), "2026-12-25 16:12:41.0");
        File ordner = abgleich.ordner("MEDIEN");
        FilmE08.loesche(ordner);
        // die Fotos nach E08: die Dünen sind geladen, Seebrücke und Strandkorb aufgefrischt, moewen.jpg fehlt weiter
        Katalogspiel katalog = new Katalogspiel(datenbank, "ERKLAERVIDEO");
        katalog.vorhanden("FOTO", "Fotos", "Bilder von der Küste", List.of(Katalogspiel.liste("ORT", "Ort", "TEXT", new BigDecimal(100), "N", null),
                Katalogspiel.liste("STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch|neblig")));
        Medienspiel medien = new Medienspiel(datenbank, inhalte, (quelle, datei) -> {
            File f = quelle.startsWith("http") ? new File(bilder, datei) : new File(ordner, datei);
            if (!f.isFile()) {
                throw new IOException(FilmE08.FEHLT);
            }
            return Files.readAllBytes(f.toPath());
        }, "FOTO", List.of("ORT", "STIMMUNG"), "25.12.2026 14:30");
        medien.beiAnzahl(katalog::anzahl);
        long turm = medien.vorhanden("leuchtturm", "Leuchtturm am Abend", "BILD", Map.of("ORT", "An der Nordsee", "STIMMUNG", "ruhig"));
        medien.eingelagert(turm, "Original", "leuchtturm.jpg", Files.readAllBytes(new File(bilder, "leuchtturm.jpg").toPath()));
        medien.adresse(turm, "Im Netz", "https://example.org/kueste/leuchtturm.jpg");
        String text = "MEDIUM: leuchtturm\nTITEL: Leuchtturm am Abend\nART: BILD\nORT: An der Nordsee\nSTIMMUNG: ruhig\nSCHLAGWORTE: Leuchtturm, Abend, Nordsee, Licht\n";
        Files.writeString(new File(ordner, medien.textdatei(turm, text)).toPath(), text, StandardCharsets.UTF_8);
        Files.copy(new File(bilder, "duenen.jpg").toPath(), new File(ordner, "duenen.jpg").toPath());
        FilmE08.schreibe(new File(ordner, "seebruecke.jpg"), FilmE08.bild(new File(bilder, "seebruecke.jpg"), .93f), "a");
        FilmE08.schreibe(new File(ordner, "moewen.jpg"), FilmE08.gespiegelt(new File(bilder, "seebruecke.jpg"), .8f), "a");
        FilmE08.schreibe(new File(ordner, "strandkorb.jpg"), FilmE08.gespiegelt(new File(bilder, "duenen.jpg"), .8f), "b");
        medien.verwiesen(medien.vorhanden("moewen", "Möwen am Hafen", "BILD", Map.of("ORT", "Am Hafen")), "Original", "MEDIEN", "moewen.jpg");
        medien.verwiesen(medien.vorhanden("seebruecke", "Seebrücke im Nebel", "BILD", Map.of()), "Original", "MEDIEN", "seebruecke.jpg");
        medien.verwiesen(medien.vorhanden("strandkorb", "Strandkorb am Morgen", "BILD", Map.of()), "Original", "MEDIEN", "strandkorb.jpg");
        medien.ausDatei("MEDIEN", "duenen.jpg");
        Files.delete(new File(ordner, "moewen.jpg").toPath());
        abgleich.ausDemFilm("FOTO", medien, "MEDIEN", "Eigene Medien von MediaDB_Studio", "SCHREIBEN");
        abgleich.gelaufen("FOTO", "MEDIEN");
        Umlagerspiel umlagern = new Umlagerspiel(datenbank, "FOTO", medien, "MEDIEN", ordner, "25.12.2026 16:20:12");

        verbinden();
        parken();
        bild("start");
        druecke("modul", leiste("abgleich"));
        Modul m = modul("abgleich");
        Component[] blaetter = teil(m, "blaetter");
        druecke("umlagern", flaeche(blaetter[1], null));
        JComponent blatt = teil(m, "umlagern");
        JTable tabelle = teil(blatt, "tabelle");
        Schalterleiste arten = teil(blatt, "arten");
        for (String s : new String[] {"Verweise", "Eingelagert", "Adressen"}) {
            ort("art_" + s.charAt(0), pille(arten, s));
        }
        ort("meldung", (JComponent) teil(m, "meldung"));
        ort("liste", tabelle.getParent().getParent());
        ort("spalte_ort", spalte(tabelle, 4));

        // ---- in die Datenbank
        waehle("foto", (Auswahlpille) teil(m, "tabellenwahl"), "FOTO · Fotos");
        druecke("verweise", pille(arten, "Verweise"));
        druecke("alle", flaeche(teil(blatt, "alleWaehlen"), null));
        ort("wahl", spalte(tabelle, 0));
        frage("los", blatt);
        ort("zeile_moewen", tabellenzeile(tabelle, medium(tabelle, "moewen")));
        druecke("eingelagert", pille(arten, "Eingelagert"));

        // ---- zurück in den Ordner
        umlagern.jetzt("25.12.2026 16:21:40");
        waehle("ziel", (Auswahlpille) teil(blatt, "zielwahl"), "als Datei nach MEDIEN auslagern");
        int z = medium(tabelle, "leuchtturm");
        druecke("gewaehlt", holen(() -> flaeche(tabelle, tabelle.getCellRect(z, 0, true))));
        frage("los2", blatt);
        druecke("ganz", pille(arten, "Alle"));
        ort("zeile_turm", tabellenzeile(tabelle, medium(tabelle, "leuchtturm")));

        // ---- Protokoll
        druecke("protokoll", flaeche(teil(blatt, "protokoll"), null));
        ort("eintrag_fehler", tabellenzeile(tabelle, holen(() -> {
            for (int i = 0; i < tabelle.getRowCount(); i++) {
                if ("gescheitert".equals(tabelle.getValueAt(i, 7))) {
                    return i;
                }
            }
            throw new IllegalStateException("nichts gescheitert");
        })));
        ort("eintraege", tabellenzeile(tabelle, 0).union(tabellenzeile(tabelle, tabelle.getRowCount() - 1)));
    }

    /** Drückt den Schalter zum Umlagern (NAME), nimmt die Rückfrage auf (NAME_frage) und bestätigt sie (NAME_ja). */
    private void frage(String name, JComponent blatt) throws Exception {
        anklicken(name, (Component) teil(blatt, "los"));
        Window w = naechstes(null);
        parken();
        ruhe(400);
        bild(name + "_frage");
        ort(name + "_frage", new Rectangle(w.getBounds()));
        druecke(name + "_ja", flaeche(knopf("Ja"), null));
    }

    private static int medium(JTable t, String kennung) throws Exception {
        return holen(() -> {
            for (int i = 0; i < t.getRowCount(); i++) {
                if (String.valueOf(t.getValueAt(i, 1)).startsWith(kennung)) {
                    return i;
                }
            }
            throw new IllegalArgumentException("Keine Zeile " + kennung);
        });
    }

    /** Eine Spalte, so weit sie zu sehen ist. */
    private static Rectangle spalte(JTable t, int spalte) throws Exception {
        return holen(() -> {
            Rectangle r = t.getCellRect(0, spalte, true).union(t.getCellRect(t.getRowCount() - 1, spalte, true));
            return flaeche(t, r.intersection(t.getVisibleRect()));
        });
    }
}
