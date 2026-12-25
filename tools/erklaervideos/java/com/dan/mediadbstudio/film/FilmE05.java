package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;

/** E05 „Medien anlegen“: einlagern, verweisen, Adresse. Was dabei entsteht, spielt {@link Medienspiel} nach. */
final class FilmE05 extends Regie {

    private JPanel maske;

    private FilmE05(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE05(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        // die Mediatabelle aus E04 und ein Ordner mit drei Bildern
        File bilder = new File(System.getProperty("film.werkzeug", "tools/erklaervideos"), "bilder");
        Katalogspiel katalog = new Katalogspiel(datenbank, "ERKLAERVIDEO");
        katalog.vorhanden("FOTO", "Fotos", "Bilder von der Küste", List.of(Katalogspiel.liste("ORT", "Ort", "TEXT", new java.math.BigDecimal(100), "N", null),
                Katalogspiel.liste("STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch|neblig")));
        new Medienspiel(datenbank, inhalte, (quelle, datei) -> Files.readAllBytes(new File(bilder, datei).toPath()), "FOTO", List.of("ORT", "STIMMUNG"),
                "25.12.2026 14:30").beiAnzahl(katalog::anzahl);
        File kueste = new File(heim, "Bilder/Küste");
        kueste.mkdirs();
        for (File f : bilder.listFiles((d, n) -> n.endsWith(".jpg"))) {
            File k = new File(kueste, f.getName());
            Files.copy(f.toPath(), k.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            k.setLastModified(java.time.LocalDateTime.of(2026, 8, 14, 20, 12).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
        }
        com.dan.mediadbstudio.ablage.Einstellungen wahl = new com.dan.mediadbstudio.ablage.Einstellungen(com.dan.mediadbstudio.ablage.Ablage.datei(Dateiwahl.DATEI));
        wahl.setze("ffilechooser.preview", "true");
        wahl.speichern();
        Dateiwahl.vorbelegen("medien.einlagern", kueste);
        verbinden();
        parken();
        bild("start");
        modulKlick("bibliothek");
        Modul b = modul("bibliothek");
        waehle("tabelle", (Auswahlpille) teil(b, "tabellenwahl"), "FOTO · Fotos");

        // ---- einlagern
        neu(b, "neu");
        ort("maske", maske);
        Window w = holen(Regie::dialog);
        ort("wege", knopf("Datei einlagern").getParent());
        anklicken("waehlen", (Component) teil(maske, "dateiWaehlen"));
        Window d = naechstes(w);
        parken();
        ruhe(500);
        bild("dateiwahl");
        JTable dateien = holen(() -> alle(d, JTable.class).get(0));
        ort("dateien", dateien.getParent());
        druecke("leuchtturm", tabellenzeile(dateien, zeile(dateien, "leuchtturm.jpg")));
        druecke("oeffnen", flaeche(knopf("Öffnen"), null));
        for (String f : new String[] {"datei", "bezeichnung", "kennung", "titel"}) {
            ort("feld_" + f, feld(f));
        }
        schreibe("titel", feld("titel"), "Leuchtturm am Abend", 1);
        java.util.Map<String, JComponent> eigene = teil(maske, "felder");
        ort("feld_ort", eigene.get("ORT"));
        tippe("ort", (JTextComponent) eigene.get("ORT"), "An der Nordsee");
        waehle("stimmung", (JComboBox<?>) eigene.get("STIMMUNG"), "ruhig");
        fertig("anlegen");
        JTable liste = teil(b, "liste");
        ort("zeile_1", tabellenzeile(liste, 0));
        ort("vorschau", (JComponent) teil(b, "vorschau"));

        // ---- verweisen
        neu(b, "neu2");
        druecke("verweisen", flaeche(knopf("Datei verweisen"), null));
        ort("quelle", (JComponent) teil(maske, "quelle"));
        ort("feld_name", feld("dateiname"));
        tippe("dateiname", feld("dateiname"), "seebruecke.jpg");
        taste(java.awt.event.KeyEvent.VK_ENTER);
        bild("vorschlag");
        schreibe("titel2", feld("titel"), "Seebrücke im Nebel", 1);
        fertig("anlegen2");
        ort("zeile_2", tabellenzeile(liste, 1));

        // ---- Adresse, als zweite Fassung
        druecke("medium", tabellenzeile(liste, zeile(liste, "leuchtturm")));
        druecke("fassungen", flaeche(knopf("Fassungen"), null));
        anklicken("dazu", (Component) teil(b, "fassungDazu"));
        maske("dazu_maske");
        ort("maske_dazu", maske);
        druecke("adresse", flaeche(knopf("Adresse"), null));
        ort("feld_url", feld("url"));
        tippe("url", feld("url"), "https://example.org/kueste/leuchtturm.jpg");
        ort("feld_bezeichnung", feld("bezeichnung"));
        tippe("bezeichnung", feld("bezeichnung"), "Im Netz");
        fertig("hinzufuegen");
        JTable fassungen = teil(b, "fassungenTabelle");
        ort("fassungsliste", holen(() -> flaeche(fassungen, fassungen.getVisibleRect())));

        // ---- ändern und löschen
        anklicken("aendern", (Component) teil(b, "aendern"));
        maske("aendern_maske");
        ort("maske_aendern", maske);
        druecke("zu", flaeche(teil(maske, "abbrechen"), null));
        anklicken("loeschen", (Component) teil(b, "loeschen"));
        Window frage = naechstes(null);
        parken();
        bild("frage");
        ort("frage_text", holen(() -> alle(frage, javax.swing.JTextArea.class).get(0)));
        ort("frage_ganz", new Rectangle(frage.getBounds()));
        druecke("nein", flaeche(knopf("Nein"), null));
        System.out.println("Eigenschaften: " + ((javax.swing.JLabel) teil(b, "kopfZeile")).getText());
    }

    private JTextComponent feld(String name) throws Exception {
        return teil(maske, name);
    }

    /** Der Schalter unten rechts; danach ist die Maske zu und das Medium gelesen. */
    private void fertig(String name) throws Exception {
        Rectangle r = flaeche(teil(maske, "ok"), null);
        druecke(name, r);
        bis(() -> dialog() == null);
        ruhe(700);
        ruhig();
        bild(name);
    }

    private void maske(String name) throws Exception {
        Window w = naechstes(null);
        maske = holen(() -> alle(w, JPanel.class).stream().filter(p -> p.getClass().getSimpleName().equals("Medienmaske")).findFirst().orElseThrow());
        parken();
        ruhe(400);
        bild(name);
    }

    /** „Neu …“ drücken und die Maske finden, die danach offen ist. */
    private void neu(Modul b, String name) throws Exception {
        anklicken(name, (Component) teil(b, "neu"));
        maske(name + "_maske");
    }
}
