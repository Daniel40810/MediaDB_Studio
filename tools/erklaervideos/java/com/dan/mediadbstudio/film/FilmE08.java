package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auswahlpille;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JTable;

/** E08 „Abgleich“: vier Quellen ohne Unterschied, dann die Fotos: eine Datei fehlt, eine ist geändert, zwei sind neu. */
final class FilmE08 extends Regie {

    private static final String FEHLT = "ORA-22288: file or LOB operation FILEOPEN failed. The system cannot find the file specified.";

    private FilmE08(File ziel, File heim) {
        super(ziel, heim);
    }

    public static void main(String[] args) throws Exception {
        start(() -> new FilmE08(ordner("film.ziel"), ordner("film.heim")));
    }

    @Override
    void drehen() throws Exception {
        File bilder = new File(System.getProperty("film.werkzeug", "tools/erklaervideos"), "bilder");
        Abgleichspiel abgleich = new Abgleichspiel(datenbank, new File(heim, "Quellen"), "2026-12-25 16:10:04.0");
        abgleich.aufgezeichnet("ERKLAERVIDEO");
        File medienordner = abgleich.ordner("MEDIEN");
        loesche(medienordner);
        // die Fotos nach E07, dazu zwei, die bisher nicht zu sehen waren
        Katalogspiel katalog = new Katalogspiel(datenbank, "ERKLAERVIDEO");
        katalog.vorhanden("FOTO", "Fotos", "Bilder von der Küste", List.of(Katalogspiel.liste("ORT", "Ort", "TEXT", new BigDecimal(100), "N", null),
                Katalogspiel.liste("STIMMUNG", "Stimmung", "AUSWAHL", null, "N", "ruhig|stürmisch|neblig")));
        Medienspiel medien = new Medienspiel(datenbank, inhalte, (quelle, datei) -> {
            File f = quelle.startsWith("http") ? new File(bilder, datei) : new File(medienordner, datei);
            if (!f.isFile()) {
                throw new IOException(FEHLT);
            }
            return Files.readAllBytes(f.toPath());
        }, "FOTO", List.of("ORT", "STIMMUNG"), "25.12.2026 14:30");
        medien.beiAnzahl(katalog::anzahl);
        long turm = medien.vorhanden("leuchtturm", "Leuchtturm am Abend", "BILD", Map.of("ORT", "An der Nordsee", "STIMMUNG", "ruhig"));
        medien.eingelagert(turm, "Original", "leuchtturm.jpg", Files.readAllBytes(new File(bilder, "leuchtturm.jpg").toPath()));
        medien.adresse(turm, "Im Netz", "https://example.org/kueste/leuchtturm.jpg");
        String text = "MEDIUM: leuchtturm\nTITEL: Leuchtturm am Abend\nART: BILD\nORT: An der Nordsee\nSTIMMUNG: ruhig\nSCHLAGWORTE: Leuchtturm, Abend, Nordsee, Licht\n\n"
                + "== KURZBESCHREIBUNG ==\nDie Sonne geht im Meer unter. Der Leuchtturm schickt sein Licht über die Dünen.\n";
        Files.writeString(new File(medienordner, medien.textdatei(turm, text)).toPath(), text, StandardCharsets.UTF_8);
        Files.copy(new File(bilder, "seebruecke.jpg").toPath(), new File(medienordner, "seebruecke.jpg").toPath(), StandardCopyOption.REPLACE_EXISTING);
        schreibe(new File(medienordner, "moewen.jpg"), gespiegelt(new File(bilder, "seebruecke.jpg"), .8f), "a");
        schreibe(new File(medienordner, "strandkorb.jpg"), gespiegelt(new File(bilder, "duenen.jpg"), .8f), "a");
        medien.verwiesen(medien.vorhanden("moewen", "Möwen am Hafen", "BILD", Map.of("ORT", "Am Hafen")), "Original", "MEDIEN", "moewen.jpg");
        medien.verwiesen(medien.vorhanden("seebruecke", "Seebrücke im Nebel", "BILD", Map.of()), "Original", "MEDIEN", "seebruecke.jpg");
        medien.verwiesen(medien.vorhanden("strandkorb", "Strandkorb am Morgen", "BILD", Map.of()), "Original", "MEDIEN", "strandkorb.jpg");
        // was seitdem im Ordner geschehen ist
        Files.delete(new File(medienordner, "moewen.jpg").toPath());
        schreibe(new File(medienordner, "seebruecke.jpg"), bild(new File(bilder, "seebruecke.jpg"), .93f), "a");
        schreibe(new File(medienordner, "strandkorb.jpg"), gespiegelt(new File(bilder, "duenen.jpg"), .8f), "b");
        Files.copy(new File(bilder, "duenen.jpg").toPath(), new File(medienordner, "duenen.jpg").toPath());
        Files.copy(new File(bilder.getParentFile(), "dokumente/strandfunde.csv").toPath(), new File(medienordner, "strandfunde.csv").toPath());
        Files.copy(new File("medien/LIESMICH.txt").toPath(), new File(medienordner, "LIESMICH.txt").toPath());
        new File(medienordner, "standbilder").mkdirs();
        abgleich.ausDemFilm("FOTO", medien, "MEDIEN", "Eigene Medien von MediaDB_Studio", "SCHREIBEN");

        verbinden();
        parken();
        bild("start");
        druecke("modul", leiste("abgleich"));
        Modul m = modul("abgleich");
        JTable tabelle = teil(m, "tabelle");
        ort("quellen", (JComponent) teil(m, "quellenwahl"));
        ort("meldung", (JComponent) teil(m, "meldung"));
        ort("unterzeile", (JComponent) teil(m, "unterzeile"));
        ort("liste", tabelle.getParent().getParent());
        druecke("abgleichen", flaeche(teil(m, "abgleichen"), null));

        waehlbar("zuordnen", (Auswahlpille) teil(m, "zuordnenwahl"));

        // ---- die Fotos
        waehle("foto", (Auswahlpille) teil(m, "tabellenwahl"), "FOTO · Fotos");
        abgleich.jetzt("2026-12-25 16:11:20.0");
        druecke("abgleichen2", flaeche(teil(m, "abgleichen"), null));
        Schalterleiste befunde = teil(m, "befunde");
        ort("befunde", befunde);
        for (String b : new String[] {"Fehlt", "Geändert", "Neu"}) {
            ort("pille_" + b.charAt(0), pille(befunde, b));
        }
        ort("zeile_fehlt", tabellenzeile(tabelle, datei(tabelle, "moewen.jpg")));
        ort("zeile_geaendert", tabellenzeile(tabelle, datei(tabelle, "seebruecke.jpg")));
        ort("zeile_neu", tabellenzeile(tabelle, datei(tabelle, "duenen.jpg")).union(tabellenzeile(tabelle, datei(tabelle, "strandfunde.csv"))));
        druecke("abgewaehlt", wahl(tabelle, "strandfunde.csv"));
        ort("wahl", wahl(tabelle, "duenen.jpg").union(wahl(tabelle, "strandfunde.csv")));
        ort("zeile_duenen", tabellenzeile(tabelle, datei(tabelle, "duenen.jpg")));
        druecke("laden", flaeche(teil(m, "laden"), null));
        ort("zeile_geladen", tabellenzeile(tabelle, datei(tabelle, "duenen.jpg")));
        druecke("auffrischen", flaeche(teil(m, "auffrischen"), null));
        ort("zeile_aufgefrischt", tabellenzeile(tabelle, datei(tabelle, "seebruecke.jpg")));

        // ---- was fehlt
        druecke("moewen", tabellenzeile(tabelle, datei(tabelle, "moewen.jpg")));
        druecke("zeigen", flaeche(teil(m, "inBibliothek"), null));
        Modul b = modul("bibliothek");
        ruhe(1200);
        ruhig();
        bild("bibliothek");
        JTable liste = teil(b, "liste");
        ort("medium", tabellenzeile(liste, zeile(liste, "moewen")));

        // ---- gründlich
        druecke("zurueck", leiste("abgleich"));
        ort("gruendlich_text", (JComponent) teil(m, "gruendlichText"));
        druecke("gruendlich", flaeche(teil(m, "gruendlich"), null));
        abgleich.jetzt("2026-12-25 16:12:41.0");
        druecke("abgleichen3", flaeche(teil(m, "abgleichen"), null));
        ort("zeile_strandkorb", tabellenzeile(tabelle, datei(tabelle, "strandkorb.jpg")));
    }

    /** Klappt die Liste einer Pille auf und mit Esc wieder zu, ohne zu wählen. */
    private void waehlbar(String name, Auswahlpille pille) throws Exception {
        anklicken(name, flaeche(pille, null));
        parken();
        taste(java.awt.event.KeyEvent.VK_ESCAPE);
        ruhe(400);
        bild(name + "_zu");
    }

    private static int datei(JTable t, String name) throws Exception {
        return holen(() -> {
            for (int i = 0; i < t.getRowCount(); i++) {
                if (name.equals(t.getValueAt(i, 2))) {
                    return i;
                }
            }
            throw new IllegalArgumentException("Keine Zeile " + name);
        });
    }

    /** Die erste Spalte einer Zeile: gewählt oder nicht. */
    private static Rectangle wahl(JTable t, String name) throws Exception {
        int z = datei(t, name);
        return holen(() -> flaeche(t, t.getCellRect(z, 0, true)));
    }

    private static void loesche(File ordner) {
        for (File f : ordner.listFiles()) {
            f.delete();
        }
    }

    private static byte[] bild(File quelle, float guete) throws IOException {
        return jpeg(ImageIO.read(quelle), guete);
    }

    private static byte[] gespiegelt(File quelle, float guete) throws IOException {
        BufferedImage b = ImageIO.read(quelle);
        BufferedImage s = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = s.createGraphics();
        g.drawImage(b, b.getWidth(), 0, -b.getWidth(), b.getHeight(), null);
        g.dispose();
        return jpeg(s, guete);
    }

    private static byte[] jpeg(BufferedImage b, float guete) throws IOException {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        javax.imageio.ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        javax.imageio.ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(guete);
        try (javax.imageio.stream.ImageOutputStream o = ImageIO.createImageOutputStream(aus)) {
            w.setOutput(o);
            w.write(null, new javax.imageio.IIOImage(b, null, null), p);
        } finally {
            w.dispose();
        }
        return aus.toByteArray();
    }

    /** Schreibt ein JPEG mit einem Kommentar aus einem Zeichen: gleiche Größe, anderer Inhalt. */
    private static void schreibe(File ziel, byte[] jpeg, String zeichen) throws IOException {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        aus.write(jpeg, 0, 2);
        aus.write(new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 3, (byte) zeichen.charAt(0)});
        aus.write(jpeg, 2, jpeg.length - 2);
        Files.write(ziel.toPath(), aus.toByteArray());
    }
}
