package com.dan.mediadbstudio.betrachter;

import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Darstellung;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Inhalt;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Pruefung;
import com.dan.mediadbstudio.betrachter.bild.Bildleser;
import com.dan.mediadbstudio.betrachter.dokument.Dokumentart;
import com.dan.mediadbstudio.betrachter.dokument.Dokumentdaten;
import com.dan.mediadbstudio.betrachter.dokument.Dokumentleser;
import com.dan.mediadbstudio.betrachter.dokument.pdf.PdfDokument;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.oberflaeche.Look;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code D1SmokeTest} und der Teil von {@code D1Check}, der das Modul Betrachter bedient – im Paket
 * des Moduls, weil sie dieselben Methoden rufen wie die Schalter. Dazu die Probeinhalte beider Prüfklassen: Bild,
 * Text, CSV, XML, HTML und ein PDF, alle hier erzeugt.
 */
public final class D1Zugang {

    /** Was die Prüfungen vom Stellvertreter der Datenbank brauchen. */
    public interface Stellvertreter {
        void vergessen();

        /** Alle ausgeführten Anweisungen mit ihren Bindewerten, in der Reihenfolge des Laufs. */
        List<String> anweisungen();

        /** Fäden, auf denen Anweisungen liefen, mit Anzahl. */
        Map<String, Integer> faeden();

        /** Gibt einem Medium eine Fassung, deren Größe und SHA-256 im Katalog zum Inhalt passen. */
        long fassung(long medium, String bezeichnung, String art, String quelle, String datei, String url,
                String dateiname, String mime, byte[] daten);

        /** Eine Fassung, zu der nur der Katalog etwas sagt. */
        long fassungOhneInhalt(long medium, String bezeichnung, String art, String quelle, String datei,
                String dateiname, String mime, long bytes);

        /** Tauscht den Inhalt einer Fassung, ohne den Katalog zu ändern; {@code null}: die Datei fehlt. */
        void inhalt(long fassungId, byte[] daten);

        /** Der Inhalt des Standbilds einer Folge der Probedaten. */
        byte[] standbild(long medium);

        /** Millisekunden Pause je gelesenem Stück. */
        void lesenLangsam(int ms);

        int bfileGeschlossen();

        void zuruecksetzen();
    }

    /** Was {@code D1Check} vom Modul an der echten Datenbank wissen will. */
    public record Befund(String ansicht, String text, String meldung, String zeile, int reiter, String faden) {
    }

    private static final String T = "ERKLAERVIDEO";
    /** Der Grund auf der Karte, wenn eine Prüfung die Wiedergabe abschaltet. */
    static final String OHNE_VLC = "in dieser Prüfung ist die Wiedergabe abgeschaltet";

    /** Eine TrueType-Schrift mit einem Glyphen, für die Prüfung gebaut (Deflate, Base64). */
    private static final String PROBESCHRIFT = "eNpjYGRgYOBiaGBgZlDwD9Y3cvjmrMPAwKgBFE1Izk0sYJjEqAvkTwBirfScyjS1bjOgHNMRoLxERmpiiuFytelA9hogNssA"
            + "CrBzMSsB2U+AWCUjt6SC+QWQxcDYASTYcvKTExl4QHymPSB+bmJFAQMLAxtQngPIV8hLzE1lShXaDJS/A+T7FOQXlwDdBQTM"
            + "IPcoMIDcCsTh/lqh8fw2XxmYIaY/DykMgtIrwapfgM1nZmBigACgHmaF/xYgGYg82CRkwAgWYQK6BiLDxIAOgHYBQ4EVqIJE"
            + "YA8EBJQowFyG5BYGYEixMcqB+V0Y7h0FsBDhgbHBsQ5MLYaCioIg9l8XoCALgxlQjJGFE6iGA5wmQGwmBj4gD8JmQRJnA7PD"
            + "GPIZcoAwiCGVIZ2hFMhKZCiCpEPcAABlUTqa";

    private D1Zugang() {
    }

    public static void pruefen(Melder p, Sitzung s, Stellvertreter f, File ordner) throws Exception {
        HttpServer netz = netz();
        try {
            String basis = "http://127.0.0.1:" + netz.getAddress().getPort();
            dienst(p, s, f, ordner, basis);
            leser(p);
            modul(p, s, f, ordner, basis);
        } finally {
            netz.stop(0);
            Dateiwahl.waehlerSetzen(null);
            f.lesenLangsam(0);
        }
    }

    // ================================================================ 1 Inhalt holen

    private static void dienst(Melder p, Sitzung s, Stellvertreter f, File ordner, String basis) throws Exception {
        p.abschnitt("1 Inhalt holen: BLOB, BFILE, Adresse");
        p.gleich("Darstellung nach dem MIME-Typ", "BILD FILM TON DOKUMENT DOKUMENT DOKUMENT DOKUMENT SONSTIGES",
                art("image/jpeg", "x") + " " + art("video/mp4", "x") + " " + art("audio/mpeg", "x") + " "
                        + art("text/csv", "x") + " " + art("application/pdf", "x") + " " + art("application/json", "x")
                        + " " + art("image/svg+xml", "x.svg") + " "
                        + art("application/octet-stream", "x.bin"));
        p.gleich("ohne brauchbaren MIME-Typ entscheidet die Endung", "BILD FILM TON DOKUMENT DOKUMENT SONSTIGES SONSTIGES",
                art(null, "a.PNG") + " " + art("application/octet-stream", "b.mkv") + " " + art(null, "c.flac") + " "
                        + art("application/octet-stream", "d.rtf") + " " + art(null, "e.gpx") + " " + art(null, "f.zip")
                        + " " + art(null, "ohne_endung"));
        Fassung adr = fassung(1, "x", "URL", null, null, "https://example.org/pfad/bild%20eins.jpg?groesse=2#oben", null,
                null, null, null);
        p.gleich("Name einer Fassung: Dateiname, sonst Datei, sonst das Ende der Adresse, sonst die Nummer",
                "a.txt · b.mp4 · bild%20eins.jpg · fassung_7", Inhaltsdienst.name(fassung(1, "x", "BLOB", null, "b.mp4",
                        null, "a.txt", null, null, null)) + " · " + Inhaltsdienst.name(fassung(1, "x", "BFILE", "MEDIEN",
                        "b.mp4", null, null, null, null, null)) + " · " + Inhaltsdienst.name(adr) + " · "
                        + Inhaltsdienst.name(fassung(7, "x", "URL", null, null, "https://example.org/", null, null, null,
                                null)));
        p.gleich("Dateiname für Windows: ohne Ordner, ohne verbotene Zeichen, nie leer", "c_d.txt · a_b_c.pdf · inhalt · x",
                Inhaltsdienst.dateiname("C:\\ordner\\c:d.txt") + " · " + Inhaltsdienst.dateiname("a?b*c.pdf") + " · "
                        + Inhaltsdienst.dateiname("  ") + " · " + Inhaltsdienst.dateiname("x. "));
        p.gleich("Adressen: nur http und https mit Rechnername", "ok · ok · http oder https · http oder https ·"
                + " Rechnername · keine Adresse", adresse("http://127.0.0.1:8080/x") + " · " + adresse("HTTPS://example.org/a")
                + " · " + adresse("file:///C:/Windows/win.ini") + " · " + adresse("ftp://example.org/x") + " · "
                + adresse("http:///nur-pfad") + " · " + adresse("das ist keine"));

        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));
        Fassung standbild = eins.fassungen().get(2);

        // BLOB
        f.vergessen();
        Inhalt i = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, standbild, Inhaltsdienst.ANSEHEN_BIS, null));
        p.pruefe("BLOB: das Standbild der Folge E01, Inhalt wie im Stellvertreter, SHA-256 wie im Katalog",
                Arrays.equals(i.daten(), f.standbild(1)) && i.bytes() == 27_149 && i.pruefung() == Pruefung.STIMMT
                        && i.sha256().equals(standbild.sha256()) && !i.zuGross(), i.bytes() + " Byte · " + i.pruefung());
        p.gleich("eine Anweisung: die Spalte inhalt der Fassungstabelle, die Nummer gebunden",
                "[SELECT inhalt FROM erklaervideo_fassung WHERE fassung_id = ? [13]]", String.valueOf(f.anweisungen()));
        f.inhalt(13, png(200, 120, "anders"));
        Inhalt anders = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, standbild, Inhaltsdienst.ANSEHEN_BIS, null));
        p.gleich("ist der Inhalt ein anderer als beim Anlegen: die Prüfsumme weicht ab", Pruefung.WEICHT_AB,
                anders.pruefung());
        f.inhalt(13, null);
        Inhalt klein = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, standbild, 20_000, null));
        p.pruefe("über der Obergrenze: nicht gelesen, die Länge steht trotzdem da", klein.zuGross() && klein.daten() == null
                && klein.bytes() == 27_149 && klein.sha256() == null, klein.bytes() + " Byte · zuGross " + klein.zuGross());
        Fassung weg = fassung(424242, "weg", "BLOB", null, null, null, "weg.jpg", "image/jpeg", 10L, null);
        p.pruefe("eine Fassung, die es nicht mehr gibt: kein Inhalt", s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, weg,
                1000, null)) == null, null);
        String falsch = wirft(() -> s.jetzt("blob", a -> Inhaltsdienst.lesen(a, "erklaervideo; DROP", standbild, 1, null)));
        p.pruefe("der Name der Mediatabelle kommt nur geprüft in die Anweisung", falsch.contains("Kein gültiger Name"),
                falsch);

        // BFILE
        byte[] bild = png(320, 200, "BFILE");
        long verweis = f.fassung(2, "D1 Verweis", "BFILE", "MEDIEN", "d1_bild.png", null, "d1_bild.png", "image/png", bild);
        long fehlt = f.fassung(2, "D1 fehlt", "BFILE", "MEDIEN", "d1_fehlt.png", null, "d1_fehlt.png", "image/png", bild);
        f.inhalt(fehlt, null);
        Medium zwei = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 2));
        Fassung fv = fassung(zwei, verweis);
        f.vergessen();
        int zu = f.bfileGeschlossen();
        Inhalt b = s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, T, fv, Inhaltsdienst.ANSEHEN_BIS, null));
        p.pruefe("BFILE: die Datei kommt über die Datenbank, SHA-256 wie im Katalog, der Zeiger ist wieder zu",
                Arrays.equals(b.daten(), bild) && b.pruefung() == Pruefung.STIMMT && f.bfileGeschlossen() == zu + 1,
                b.bytes() + " Byte · " + b.pruefung() + " · geschlossen " + (f.bfileGeschlossen() - zu));
        p.gleich("eine Anweisung: der Zeiger aus der Sicht der Fassungen", "[SELECT zeiger FROM erklaervideo_fassung_v WHERE"
                + " fassung_id = ? [" + verweis + "]]", String.valueOf(f.anweisungen()));
        String ohne = wirft(() -> s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, T, fassung(zwei, fehlt), 1 << 20, null)));
        p.pruefe("fehlt die Datei, kommt die Meldung der Datenbank (ORA-22288)", ohne.contains("ORA-22288"), ohne);

        // in eine Datei
        File ziel = new File(ordner, "d1_aus_blob.jpg");
        f.vergessen();
        List<Long> stand = new ArrayList<>();
        byte[] gross = muster(3_500_000);
        long film = f.fassung(2, "D1 groß", "BLOB", null, null, null, "d1_gross.bin", "application/octet-stream", gross);
        Medium zwei2 = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 2));
        Inhalt d = s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, T, fassung(zwei2, film), ziel, (g, ges) -> stand.add(g)));
        p.pruefe("in eine Datei: Inhalt gleich, SHA-256 wie im Katalog, keine Daten im Speicher, keine Datei .teil",
                Arrays.equals(Files.readAllBytes(ziel.toPath()), gross) && d.pruefung() == Pruefung.STIMMT && d.daten() == null
                        && d.bytes() == gross.length && !new File(ordner, "d1_aus_blob.jpg.teil").exists(),
                d.bytes() + " Byte · " + d.pruefung());
        p.pruefe("der Fortschritt meldet je Megabyte und am Ende alles", stand.size() >= 3 && stand.get(stand.size() - 1)
                == gross.length, String.valueOf(stand));
        File keins = new File(ordner, "d1_keins.bin");
        Inhalt n = s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, T, weg, keins, null));
        p.pruefe("gibt es die Fassung nicht mehr, entsteht keine Datei", n == null && !keins.exists()
                && !new File(ordner, "d1_keins.bin.teil").exists(), null);
        Files.write(keins.toPath(), "vorher".getBytes(StandardCharsets.UTF_8));
        String ohne2 = wirft(() -> s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, T, fassung(zwei, fehlt), keins, null)));
        p.pruefe("scheitert das Holen, bleibt am Ziel, was dort war", ohne2.contains("ORA-22288") && "vorher".equals(
                Files.readString(keins.toPath())) && !new File(ordner, "d1_keins.bin.teil").exists(), ohne2);

        // abbrechen
        f.lesenLangsam(30);
        String[] aus = new String[1];
        File halb = new File(ordner, "d1_halb.bin");
        s.auftrag("datei", a -> Inhaltsdienst.inDatei(a, T, fassung(zwei2, film), halb, null), x -> aus[0] = "fertig",
                x -> aus[0] = x.getClass().getSimpleName() + ": " + x.getMessage());
        Thread.sleep(250);
        s.abbrechen();
        warte(() -> aus[0] != null, 8000);
        f.lesenLangsam(0);
        p.pruefe("Abbrechen beim Holen: zwischen zwei Stücken, am Ziel entsteht nichts", aus[0] != null
                && aus[0].startsWith(CancellationException.class.getSimpleName()) && !halb.exists()
                && !new File(ordner, "d1_halb.bin.teil").exists(), aus[0]);

        // Adresse
        f.vergessen();
        Fassung netzbild = fassung(1, "Netz", "URL", null, null, basis + "/bild.png", "bild.png", "image/png", null, null);
        Inhalt u = Inhaltsdienst.vonAdresse(netzbild, Inhaltsdienst.ANSEHEN_BIS, null, null);
        p.pruefe("Adresse: das Studio ruft sie selbst ab – keine Anweisung an die Datenbank, ohne Prüfsumme im Katalog",
                Arrays.equals(u.daten(), png(480, 270, "URL")) && u.pruefung() == Pruefung.OHNE && f.anweisungen().isEmpty(),
                u.bytes() + " Byte · " + u.pruefung());
        Fassung mitSha = fassung(1, "Netz", "URL", null, null, basis + "/bild.png", "bild.png", "image/png", null,
                Inhaltsdienst.sha256(png(480, 270, "URL")).toUpperCase());
        p.gleich("steht doch eine Prüfsumme im Katalog, wird verglichen – ohne Rücksicht auf große Buchstaben",
                Pruefung.STIMMT, Inhaltsdienst.vonAdresse(mitSha, 1 << 20, null, null).pruefung());
        String nichtDa = wirftIo(() -> Inhaltsdienst.vonAdresse(fassung(1, "x", "URL", null, null, basis + "/fehlt.png",
                null, null, null, null), 1 << 20, null, null));
        p.pruefe("HTTP 404 ist ein Fehler mit lesbarer Meldung", nichtDa.contains("HTTP 404"), nichtDa);
        Inhalt riesig = Inhaltsdienst.vonAdresse(netzbild, 100, null, null);
        p.pruefe("eine Adresse über der Obergrenze: nicht geholt", riesig.zuGross() && riesig.daten() == null, "zuGross "
                + riesig.zuGross() + " · " + riesig.bytes());
        Inhalt ohneLaenge = Inhaltsdienst.vonAdresse(fassung(1, "x", "URL", null, null, basis + "/strom.bin", null, null,
                null, null), 5_000, null, null);
        p.pruefe("nennt der Server keine Länge, hört das Studio an der Obergrenze auf", ohneLaenge.zuGross()
                && ohneLaenge.daten() == null, "zuGross " + ohneLaenge.zuGross() + " · " + ohneLaenge.bytes());
        String datei = wirftIo(() -> Inhaltsdienst.vonAdresse(fassung(1, "x", "URL", null, null,
                "file:///C:/Windows/win.ini", null, null, null, null), 1 << 20, null, null));
        p.pruefe("eine Adresse mit file: ruft das Studio nicht ab", datei.contains("http oder https"), datei);
        File ausNetz = new File(ordner, "d1_aus_netz.png");
        Inhalt ud = Inhaltsdienst.adresseInDatei(netzbild, ausNetz, null, null);
        p.pruefe("Adresse in eine Datei", Arrays.equals(Files.readAllBytes(ausNetz.toPath()), png(480, 270, "URL"))
                && ud.daten() == null && !new File(ordner, "d1_aus_netz.png.teil").exists(), ud.bytes() + " Byte");
        String abbruch = wirftIo(() -> Inhaltsdienst.vonAdresse(netzbild, 1 << 20, null, () -> true));
        p.pruefe("ein Abruf lässt sich abbrechen", abbruch.startsWith(CancellationException.class.getSimpleName()),
                abbruch);
    }

    private static String art(String mime, String name) {
        return Inhaltsdienst.darstellung(fassung(1, "x", "BLOB", null, null, null, name, mime, null, null)).name();
    }

    private static String adresse(String url) {
        try {
            Inhaltsdienst.adresse(url);
            return "ok";
        } catch (IOException x) {
            String m = x.getMessage();
            return m.contains("http oder https") ? "http oder https" : m.contains("Rechnername") ? "Rechnername"
                    : m.contains("ist keine Adresse") ? "keine Adresse" : m;
        }
    }

    // ================================================================ 2 Bild und Dokument lesen

    private static void leser(Melder p) throws Exception {
        p.abschnitt("2 Bild und Dokument lesen");
        Bildleser.Ergebnis png = Bildleser.lesen(png(320, 200, "Probe"), "probe.png");
        p.gleich("PNG mit Transparenz", "png · 320 × 200 · RGB mit Alpha, 8 Bit je Kanal · true · ImageIO",
                png.daten().format() + " · " + png.daten().breite() + " × " + png.daten().hoehe() + " · "
                        + png.daten().farbmodell() + " · " + png.daten().erstes().transparent() + " · "
                        + png.daten().dekoder());
        Bildleser.Ergebnis ppm = Bildleser.lesen("P3\n2 2\n255\n255 0 0  0 255 0\n0 0 255  255 255 255\n".getBytes(
                StandardCharsets.US_ASCII), "probe.ppm");
        p.pruefe("was ImageIO nicht liest, liest die ORDX-Engine aus ORDX_Engine.jar (PPM)", ppm.daten() != null
                && "ORDX".equals(ppm.daten().dekoder()) && ppm.daten().breite() == 2, ppm.daten() == null
                ? String.valueOf(ppm.meldungen()) : ppm.daten().dekoder() + " · " + ppm.daten().breite() + " × "
                + ppm.daten().hoehe());
        Bildleser.Ergebnis tiff = Bildleser.lesen(tiff(2), "seiten.tif");
        int[] vorn = new int[2];
        String[] beschriftung = new String[1];
        if (tiff.daten() != null && !GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeAndWait(() -> {
                com.dan.mediadbstudio.betrachter.bild.BildAnsicht a = new com.dan.mediadbstudio.betrachter.bild.BildAnsicht(
                        tiff.daten(), 1000);
                vorn[0] = a.einzelbild();
                a.zeigeEinzelbild(1);
                a.zeigeEinzelbild(2);
                vorn[1] = a.einzelbild();
                beschriftung[0] = a.infoText();
            });
        }
        p.pruefe("ein TIFF mit zwei Seiten: zwei Einzelbilder, die Ansicht blättert und bleibt am Ende stehen",
                tiff.daten() != null && tiff.daten().bilder().size() == 2 && (GraphicsEnvironment.isHeadless()
                        || vorn[0] == 0 && vorn[1] == 1 && beschriftung[0].contains("2 Einzelbilder")),
                tiff.daten() == null ? String.valueOf(tiff.meldungen()) : tiff.daten().bilder().size() + " · "
                        + beschriftung[0]);
        Bildleser.Ergebnis kein = Bildleser.lesen("kein Bild".getBytes(StandardCharsets.UTF_8), "kaputt.png");
        p.pruefe("kein Bild: keine Daten, aber ein Grund", kein.daten() == null && !kein.meldungen().isEmpty(),
                String.valueOf(kein.meldungen()));

        Dokumentdaten text = Dokumentleser.lesen("notiz.txt", TEXT.getBytes(StandardCharsets.UTF_8));
        p.gleich("Text: Art, Zeichensatz, Zeilen, Zeilenende", "TEXT · UTF-8 · 3 · LF", text.art() + " · " + text.erkannt()
                + " · " + text.klartext().zeilen() + " · " + text.klartext().zeilenende());
        Dokumentdaten latin = Dokumentleser.lesen("alt.txt", "Größe der Küste\r\n".getBytes(StandardCharsets.ISO_8859_1));
        p.pruefe("Text in ISO-8859-1 wird als solcher erkannt, die Umlaute stimmen", latin.text().startsWith(
                "Größe der Küste") && !"UTF-8".equals(latin.erkannt()), latin.erkannt() + " · " + latin.text().trim());
        Dokumentdaten csv = Dokumentleser.lesen("liste.csv", CSV.getBytes(StandardCharsets.UTF_8));
        p.gleich("CSV: Spalten, Zeilen, Kopfzeile vermutet", "CSV · 3 · 4 · true", csv.art() + " · " + csv.csv().spalten()
                + " · " + csv.csv().zeilen().size() + " · " + csv.csv().kopfVermutet());
        Dokumentdaten xml = Dokumentleser.lesen("daten.xml", XML.getBytes(StandardCharsets.UTF_8));
        Dokumentdaten kaputt = Dokumentleser.lesen("kaputt.xml", "<?xml version=\"1.0\"?>\n<medien>\n  <medium>\n</medien>\n"
                .getBytes(StandardCharsets.UTF_8));
        p.pruefe("XML: wohlgeformt erkannt; ein kaputtes nennt Zeile und Spalte", xml.art() == Dokumentart.XML
                && xml.xml().wohlgeformt() && !kaputt.xml().wohlgeformt() && kaputt.warnungen().get(0).contains("Zeile 4"),
                String.valueOf(kaputt.warnungen()));
        Dokumentdaten html = Dokumentleser.lesen("seite.html", HTML.getBytes(StandardCharsets.UTF_8));
        p.gleich("HTML: Titel und Sprache", "HTML · Hafenseite · de", html.art() + " · " + html.htmlTitel() + " · "
                + html.htmlSprache());
        Dokumentdaten pdf = Dokumentleser.lesen("probe.pdf", pdf("Hallo MediaDB"));
        p.gleich("PDF: Version und Seiten", "PDF · 1.4 · 1 · []", pdf.art() + " · " + pdf.pdf().version() + " · "
                + pdf.pdf().seitenzahl() + " · " + pdf.warnungen());
        Dokumentdaten gelogen = Dokumentleser.lesen("gelogen.pdf", "nur Text".getBytes(StandardCharsets.UTF_8));
        p.pruefe("der Inhalt entscheidet, nicht die Endung: Text mit der Endung .pdf bleibt Text", gelogen.art()
                == Dokumentart.TEXT && !gelogen.warnungen().isEmpty(), gelogen.art() + " · " + gelogen.warnungen());
        schriften(p);
        feineRaeder(p);
    }

    /**
     * Eine eingebettete Schrift, deren Codes nur ihre eigene Tafel kennt – so betten Satzprogramme Umlaute ein. Die
     * Probeschrift hat einen einzigen Glyphen, ein volles Rechteck, unter den Codes 1 und 138 (MacRoman „ä“).
     */
    private static void schriften(Melder p) throws Exception {
        String tt = "<< /Type /Font /Subtype /TrueType /BaseFont /AAAAAA+Voll /FirstChar 1 /LastChar 1 /Widths [1000]"
                + " /FontDescriptor 6 0 R /ToUnicode 8 0 R >>";
        String kod = "<< /Type /Font /Subtype /TrueType /BaseFont /AAAAAA+Voll /FirstChar 228 /LastChar 228 /Widths [1000]"
                + " /FontDescriptor 6 0 R /Encoding /WinAnsiEncoding >>";
        String cid = "<< /Type /Font /Subtype /Type0 /BaseFont /AAAAAA+Voll /Encoding /Identity-H /DescendantFonts ["
                + "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /AAAAAA+Voll /CIDSystemInfo << /Registry (Adobe)"
                + " /Ordering (Identity) /Supplement 0 >> /DW 1000 /CIDToGIDMap /Identity /FontDescriptor 6 0 R >>] >>";
        p.gleich("PDF: eingebettete Schriften malen aus ihrer eigenen Tafel – eigene Codes, MacRoman, Glyphennummern",
                "voll · voll · voll", gemalt(probeschrift(tt, 4, "01")) + " · " + gemalt(probeschrift(kod, 32, "E4"))
                        + " · " + gemalt(probeschrift(cid, 4, "0001")));
        p.gleich("PDF: neben einer randlosen Seite bleibt kein weißer Strich", "sauber", randlos());
        PdfDokument mitText = PdfDokument.lesen(probeschrift(tt, 4, "01"));
        mitText.alleSeitenLesen();
        p.gleich("PDF: der Text dazu kommt weiter aus /ToUnicode", "ä", mitText.text().strip());
    }

    /** Eine Seite, 100,3 Punkte breit, ganz in Dunkelblau: rechts daneben darf kein weißer Strich stehen. */
    private static String randlos() {
        String strom = "0.1 0.1 0.3 rg 0 0 101 50 re f\n";
        PdfDokument d = PdfDokument.lesen(pdfAus("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 100.3 50] /Contents 4 0 R /Resources << >> >>",
                "<< /Length " + strom.length() + " >>\nstream\n" + strom + "endstream"));
        BufferedImage b = new BufferedImage(210, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.scale(2, 2);
        d.malen(d.seiten().get(0), g, 1);
        g.dispose();
        return (b.getRGB(201, 50) & 0xFF00) >> 8 > 60 ? "weißer Strich" : "sauber";
    }

    /** Ein Zeichen in 100 Punkt aus der Probeschrift, mitten auf einem Blatt von 200 × 200. */
    private static byte[] probeschrift(String schrift, int flags, String code) {
        String strom = "BT /F1 100 Tf 50 60 Td <" + code + "> Tj ET\n";
        String tounicode = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap 1 begincodespacerange <00> <FF>"
                + " endcodespacerange 1 beginbfchar <01> <00E4> endbfchar endcmap end end\n";
        String ttf = new String(java.util.Base64.getDecoder().decode(PROBESCHRIFT), StandardCharsets.ISO_8859_1);
        return pdfAus("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
                "<< /Length " + strom.length() + " >>\nstream\n" + strom + "endstream", schrift,
                "<< /Type /FontDescriptor /FontName /AAAAAA+Voll /Flags " + flags + " /FontBBox [0 0 1000 700] /ItalicAngle 0"
                        + " /Ascent 800 /Descent -200 /CapHeight 700 /StemV 80 /FontFile2 7 0 R >>",
                "<< /Filter /FlateDecode /Length " + ttf.length() + " >>\nstream\n" + ttf + "\nendstream",
                "<< /Length " + tounicode.length() + " >>\nstream\n" + tounicode + "endstream");
    }

    /** Was in der Mitte des Zeichens steht: „voll“, wenn es gemalt ist. */
    private static String gemalt(byte[] pdf) {
        PdfDokument d = PdfDokument.lesen(pdf);
        BufferedImage b = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        d.malen(d.seiten().get(0), g, 1);
        g.dispose();
        return (b.getRGB(100, 105) & 0xFF) < 40 && (b.getRGB(60, 80) & 0xFF) < 40 ? "voll" : "leer";
    }

    /** Touchpads melden Bruchteile einer Rastung: zehn Zehntel sind eine Stufe, nicht zehn. */
    private static void feineRaeder(Melder p) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        Bildleser.Ergebnis bild = Bildleser.lesen(png(320, 200, "Rad"), "rad.png");
        double[] z = new double[3];
        SwingUtilities.invokeAndWait(() -> {
            com.dan.mediadbstudio.betrachter.bild.Bildflaeche f = new com.dan.mediadbstudio.betrachter.bild.BildAnsicht(
                    bild.daten(), 1000).flaeche();
            f.setSize(400, 300);
            f.setzeZoom(1);
            for (int i = 0; i < 10; i++) {
                rad(f, -0.1);
            }
            z[0] = f.zoom();
            rad(f, 1);
            z[1] = f.zoom();
            rad(f, -2);
            z[2] = f.zoom();
        });
        p.gleich("Mausrad im Bild: zehn Zehntel einer Rastung zoomen eine Stufe, zwei Rastungen zwei", "1,19 · 1,00 · 1,41",
                String.format(java.util.Locale.GERMANY, "%.2f · %.2f · %.2f", z[0], z[1], z[2]));
    }

    private static void rad(java.awt.Component c, double rastung) {
        c.dispatchEvent(new java.awt.event.MouseWheelEvent(c, java.awt.event.MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
                0, 200, 150, 200, 150, 0, false, java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, (int) rastung, rastung));
    }

    // ================================================================ 3 Modul

    private static void modul(Melder p, Sitzung s, Stellvertreter f, File ordner, String basis) throws Exception {
        p.abschnitt("3 Modul Betrachter");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        f.zuruecksetzen();
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Map<String, Long> id = new LinkedHashMap<>();
        byte[] bild = png(960, 540, "MEDIEN");
        id.put("text", f.fassung(2, "Notiz", "BLOB", null, null, null, "notiz.txt", "text/plain", TEXT.getBytes(
                StandardCharsets.UTF_8)));
        id.put("csv", f.fassung(2, "Liste", "BLOB", null, null, null, "liste.csv", "text/csv", CSV.getBytes(
                StandardCharsets.UTF_8)));
        id.put("xml", f.fassung(2, "Daten", "BLOB", null, null, null, "daten.xml", "application/xml", XML.getBytes(
                StandardCharsets.UTF_8)));
        id.put("html", f.fassung(2, "Seite", "BLOB", null, null, null, "seite.html", "text/html", HTML.getBytes(
                StandardCharsets.UTF_8)));
        id.put("rtf", f.fassung(2, "Brief", "BLOB", null, null, null, "brief.rtf", "application/rtf", RTF.getBytes(
                StandardCharsets.ISO_8859_1)));
        id.put("pdf", f.fassung(2, "Handzettel", "BLOB", null, null, null, "handzettel.pdf", "application/pdf",
                pdf("Hallo MediaDB")));
        id.put("verweis", f.fassung(2, "Foto", "BFILE", "MEDIEN", "foto.png", null, "foto.png", "image/png", bild));
        id.put("fehlt", f.fassung(2, "Foto fehlt", "BFILE", "MEDIEN", "weg.png", null, "weg.png", "image/png", bild));
        f.inhalt(id.get("fehlt"), null);
        id.put("netz", f.fassung(2, "Foto im Netz", "URL", null, null, basis + "/bild.png", "bild.png", "image/png", null));
        id.put("netz404", f.fassung(2, "Netz 404", "URL", null, null, basis + "/fehlt.png", "fehlt.png", "image/png",
                null));
        id.put("gross", f.fassungOhneInhalt(2, "Plakat", "BLOB", null, null, "plakat.tif", "image/tiff", 80L << 20));
        id.put("binaer", f.fassung(2, "Archiv", "BLOB", null, null, null, "archiv.zip", "application/octet-stream",
                muster(5000)));
        id.put("kaputt", f.fassung(2, "Kaputt", "BLOB", null, null, null, "kaputt.png", "image/png", "kein Bild".getBytes(
                StandardCharsets.UTF_8)));
        id.put("ton", f.fassung(2, "Hörfassung", "BLOB", null, null, null, "ton.mp3", "audio/mpeg", muster(40_000)));
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));
        Medium zwei = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 2));
        Medium drei = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 3));

        BetrachterModul[] m = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        List<File> geoeffnet = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BetrachterModul();
            m[0].oeffnerSetzen(geoeffnet::add);
            // Film und Ton prüft D2SmokeTest; hier gilt „ohne VLC“
            m[0].abspielerSetzen(() -> null, OHNE_VLC);
            fenster[0] = rahmen(m[0].ansicht(), 1500, 900);
        });
        p.pruefe("gebaut, Stufe D, ohne Sitzung: „Nicht verbunden“", !m[0].geplant() && "D".equals(m[0].stufe())
                && m[0].leertext().startsWith("Nicht verbunden") && m[0].reiter().isEmpty(), m[0].leertext());
        SwingUtilities.invokeAndWait(() -> m[0].sitzungGeaendert(s));
        p.pruefe("mit Sitzung: Hinweis auf die Bibliothek", m[0].leertext().contains("Bibliothek (Alt+3)"), m[0].leertext());

        // Film: Karte, nichts geholt
        f.vergessen();
        oeffne(m[0], tab, eins, null);
        Reiter r1 = m[0].vorn();
        p.pruefe("eine Folge geöffnet: ein Reiter mit der Hauptfassung „Original“", m[0].reiter().size() == 1
                && r1.fassung().haupt() && r1.titel().equals("Rundgang") && r1.zeile().startsWith("ERKLAERVIDEO ·"
                + " VIDEOS_CTX/E01 · Fassung „Original“ (Hauptfassung) · Verweis: VIDEOS_CTX / e01_ctx_rundgang.mp4"),
                r1.zeile());
        p.pruefe("Film ohne VLC: eine Karte statt der Wiedergabe, mit „Extern öffnen“ und „Speichern unter …“ –"
                + " geholt wird nichts", r1.karte() != null && r1.karte().zustand() == Kennkarte.Zustand.HINWEIS
                && r1.darstellung() == Darstellung.FILM && r1.karte().text().contains("über VLC ab – hier nicht")
                && r1.karte().schalter().equals(List.of("Extern öffnen", "Speichern unter …")) && f.anweisungen().isEmpty(),
                r1.karte() == null ? "keine Karte" : r1.karte().text());
        p.gleich("die Wahl der Fassung nennt alle vier", "[Original · Verweis, Ohne Stimme · Verweis, Standbild ·"
                + " eingelagert, Standbild im Netz · Adresse]", String.valueOf(texte(r1)));
        bild(fenster[0], "d1_film.png", p);

        // Bild aus BLOB
        f.vergessen();
        waehle(m[0], r1, eins.fassungen().get(2));
        p.pruefe("Fassung „Standbild“ gewählt: das Bild aus der Datenbank, 640 × 360, eingepasst", r1.bild() != null
                && r1.bild().daten().breite() == 640 && r1.bild().daten().hoehe() == 360 && r1.bild().flaeche().eingepasst()
                && r1.darstellung() == Darstellung.BILD, r1.bild() == null ? String.valueOf(r1.ansicht())
                : r1.bild().infoText());
        p.pruefe("Meldezeile: Größe, Dauer, Herkunft, Prüfsumme", r1.meldung().startsWith("26,5 KB in ")
                && r1.meldung().contains("geholt (aus der Datenbank) · SHA-256 wie im Katalog"), r1.meldung());
        p.gleich("eine Anweisung, auf dem Faden der Sitzung", "1 · true", f.anweisungen().size() + " · "
                + f.faeden().keySet().stream().allMatch(x -> x.startsWith("mediadbstudio-db-")));
        p.pruefe("gelesen und dekodiert wird auf einem Faden des Betrachters", String.valueOf(m[0].rechenfaden())
                .startsWith("mediadbstudio-betrachter-"), m[0].rechenfaden());
        // eingepasst wird, sobald die Fläche ihre Größe hat
        ausgelegt(r1.bild().flaeche());
        SwingUtilities.invokeAndWait(() -> m[0].zoom(Zoombar::einpassen));
        double eingepasst = r1.bild().flaeche().zoom();
        SwingUtilities.invokeAndWait(() -> m[0].zoom(z -> z.setzeZoom(1)));
        double hundert = r1.bild().flaeche().zoom();
        SwingUtilities.invokeAndWait(() -> m[0].zoom(Zoombar::groesser));
        double groesser = r1.bild().flaeche().zoom();
        SwingUtilities.invokeAndWait(() -> m[0].zoom(Zoombar::einpassen));
        p.pruefe("Strg+1, Strg+Plus, Strg+0 wirken auf das Bild", hundert == 1 && groesser > 1
                && r1.bild().flaeche().zoom() == eingepasst && r1.bild().zoomText().contains("eingepasst"),
                eingepasst + " · " + hundert + " · " + groesser + " · " + r1.bild().zoomText());
        bild(fenster[0], "d1_bild.png", p);

        // Prüfsumme weicht ab, neu holen
        f.inhalt(13, png(400, 300, "getauscht"));
        klick(m[0], r1.neu);
        p.pruefe("„Neu holen“ nach einem getauschten Inhalt: das neue Bild, die Prüfsumme weicht ab", r1.bild() != null
                && r1.bild().daten().breite() == 400 && r1.meldung().contains("weicht vom Katalog ab"), r1.meldung());
        f.inhalt(13, null);

        // dasselbe Medium noch einmal
        oeffne(m[0], tab, eins, eins.fassungen().get(0));
        p.pruefe("dasselbe Medium noch einmal geöffnet: derselbe Reiter, jetzt mit der genannten Fassung",
                m[0].reiter().size() == 1 && m[0].vorn() == r1 && r1.fassung().id() == 11 && r1.karte() != null,
                m[0].reiter().size() + " Reiter · Fassung " + r1.fassung().id());

        // Dokumente
        oeffne(m[0], tab, zwei, fassung(zwei, id.get("text")));
        Reiter r2 = m[0].vorn();
        p.pruefe("ein zweites Medium: zweiter Reiter; Text mit Zeilennummern", m[0].reiter().size() == 2 && r2 != r1
                && r2.dokument() != null && r2.dokument().modi().equals(List.of("text"))
                && r2.dokument().infoText().startsWith("Text · UTF-8 · LF · 3 Zeilen"), r2.dokument() == null
                ? String.valueOf(r2.ansicht()) : r2.dokument().infoText());
        int[] treffer = new int[1];
        SwingUtilities.invokeAndWait(() -> treffer[0] = r2.dokument().suchen("hafen"));
        String erster = r2.dokument().trefferText();
        SwingUtilities.invokeAndWait(() -> r2.dokument().weiter());
        p.gleich("Suche „hafen“ ohne Rücksicht auf große Buchstaben: zwei Treffer, F3 wandert", "2 · 1 von 2 · 2 von 2",
                treffer[0] + " · " + erster + " · " + r2.dokument().trefferText());
        SwingUtilities.invokeAndWait(() -> r2.dokument().suchen(""));
        bild(fenster[0], "d1_text.png", p);

        waehle(m[0], r2, fassung(zwei, id.get("csv")));
        p.pruefe("CSV: als Tabelle mit Kopfzeile, umschaltbar auf Text", r2.dokument() != null
                && r2.dokument().modi().equals(List.of("tabelle", "text")) && "tabelle".equals(r2.dokument().modus())
                && r2.dokument().tabelle().kopf() && r2.dokument().tabelle().zeilen() == 3, r2.dokument() == null
                ? String.valueOf(r2.ansicht()) : r2.dokument().modus() + " · " + r2.dokument().tabelle().zeilen()
                + " Zeilen");
        ausgelegt(r2.dokument().tabelle());
        String[] neben = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            java.awt.Container t = r2.dokument().tabelle();
            BufferedImage b = abbild(t);
            int spalten = r2.dokument().tabelle().tabelle().getColumnModel().getTotalColumnWidth();
            neben[0] = spalten + 40 >= b.getWidth() ? "keine Fläche neben den Spalten" : dunkel(b.getRGB(spalten + 40, 12));
        });
        com.dan.mediadbstudio.betrachter.dokument.CsvTabelle ct = r2.dokument().tabelle();
        int eng = 0;
        for (int i = 0; i < ct.tabelle().getColumnCount(); i++) {
            int breit = Look.masse(ct, Look.mono(11.5f)).stringWidth(ct.fusstext(i));
            eng += breit > ct.tabelle().getColumnModel().getColumn(i).getWidth() - 12 ? 1 : 0;
        }
        p.gleich("CSV: Summe und Mittel passen in jede Spalte", 0, eng);
        p.gleich("CSV: neben der letzten Spalte ist der Tabellenkopf so dunkel wie das Studio", "dunkel", neben[0]);
        waehle(m[0], r2, fassung(zwei, id.get("xml")));
        p.pruefe("XML: als Baum, umschaltbar auf Klartext", r2.dokument() != null && r2.dokument().modi().equals(List.of(
                "baum", "klartext")) && "baum".equals(r2.dokument().modus()) && r2.dokument().baum().zeilen() > 0,
                r2.dokument() == null ? String.valueOf(r2.ansicht()) : r2.dokument().modus());
        ausgelegt(r2.dokument().baum());
        double[] rot = new double[1];
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage b = abbild(r2.dokument().baum());
            for (int y = 0; y < b.getHeight(); y++) {
                for (int x = 0; x < b.getWidth(); x++) {
                    Color c = new Color(b.getRGB(x, y));
                    if (c.getRed() > 1.5 * c.getGreen() && c.getRed() > 1.3 * c.getBlue()) {
                        rot[0] = Math.max(rot[0], Look.kontrast(c, Look.grund()));
                    }
                }
            }
        });
        p.pruefe("XML: die Attribute heben sich mit mindestens 4,5 : 1 vom Grund ab", rot[0] >= 4.5, String.format(
                java.util.Locale.GERMANY, "%.1f : 1", rot[0]));
        waehle(m[0], r2, fassung(zwei, id.get("html")));
        String gerendert = r2.dokument() == null || r2.dokument().html() == null ? "" : r2.dokument().html().text();
        p.pruefe("HTML: gerendert, ohne Skript; geladen wird nichts von außen", r2.dokument() != null
                && "gerendert".equals(r2.dokument().modus()) && gerendert.contains("Der Hafen")
                && !gerendert.contains("alert") && r2.dokument().html().fehler() == null, gerendert.strip().replace('\n',
                ' '));
        bild(fenster[0], "d1_html.png", p);
        waehle(m[0], r2, fassung(zwei, id.get("rtf")));
        p.pruefe("RTF: gerendert wie HTML, der Quelltext zum Umschalten", r2.dokument() != null && r2.dokument().html() != null
                && r2.dokument().modi().equals(List.of("gerendert", "quelltext")) && r2.dokument().html().text().contains(
                "Hafen im Nebel") && r2.dokument().infoText().startsWith("RTF"), r2.dokument() == null ? String.valueOf(
                r2.ansicht()) : r2.dokument().infoText());
        waehle(m[0], r2, fassung(zwei, id.get("pdf")));
        p.pruefe("PDF: eine Seite, die Suche findet den Text der Seite", r2.dokument() != null && r2.dokument().pdf() != null
                && "seiten".equals(r2.dokument().modus()) && r2.dokument().infoText().startsWith("PDF 1.4 · 1 Seite"),
                r2.dokument() == null ? String.valueOf(r2.ansicht()) : r2.dokument().infoText());
        int[] imPdf = new int[1];
        SwingUtilities.invokeAndWait(() -> imPdf[0] = r2.dokument().suchen("MediaDB"));
        ausgelegt(r2.dokument().pdf());
        SwingUtilities.invokeAndWait(() -> m[0].zoom(Zoombar::einpassen));
        double pdfVorher = r2.dokument().pdf().zoom();
        SwingUtilities.invokeAndWait(() -> m[0].zoom(Zoombar::groesser));
        p.pruefe("im PDF: ein Treffer für „MediaDB“, Strg+Plus vergrößert die Seite", imPdf[0] == 1
                && r2.dokument().pdf().zoom() > pdfVorher, imPdf[0] + " Treffer · Zoom " + pdfVorher + " → "
                + r2.dokument().pdf().zoom());
        SwingUtilities.invokeAndWait(() -> {
            r2.dokument().suchen("");
            m[0].zoom(Zoombar::einpassen);
        });
        bild(fenster[0], "d1_pdf.png", p);

        // BFILE
        f.vergessen();
        waehle(m[0], r2, fassung(zwei, id.get("verweis")));
        p.pruefe("Verweis: das Bild kommt über die Datenbank aus der Quelle, die Prüfsumme stimmt", r2.bild() != null
                && r2.bild().daten().breite() == 960 && r2.meldung().contains("(über die Datenbank aus MEDIEN) · SHA-256"
                + " wie im Katalog") && f.anweisungen().size() == 1 && f.anweisungen().get(0).startsWith("SELECT zeiger"),
                r2.meldung());
        waehle(m[0], r2, fassung(zwei, id.get("fehlt")));
        p.pruefe("Verweis auf eine Datei, die fehlt: Karte mit der Meldung der Datenbank und dem Hinweis auf den"
                + " Datenbankdienst", r2.karte() != null && r2.karte().zustand() == Kennkarte.Zustand.FEHLER
                && r2.karte().text().contains("ORA-22288") && r2.karte().text().contains("Datenbankdienst")
                && r2.karte().text().contains("MEDIEN / weg.png"), r2.karte() == null ? "keine Karte" : r2.karte().text());
        bild(fenster[0], "d1_fehlt.png", p);

        // Adresse
        f.vergessen();
        waehle(m[0], r2, fassung(zwei, id.get("netz")));
        p.pruefe("Adresse: das Bild von der Adresse, ohne Prüfsumme im Katalog, keine Anweisung an die Datenbank",
                r2.bild() != null && r2.bild().daten().breite() == 480 && r2.meldung().contains("(von der Adresse) · ohne"
                + " Prüfsumme im Katalog") && f.anweisungen().isEmpty(), r2.meldung());
        waehle(m[0], r2, fassung(zwei, id.get("netz404")));
        p.pruefe("Adresse, die es nicht gibt: Karte mit HTTP 404", r2.karte() != null && r2.karte().zustand()
                == Kennkarte.Zustand.FEHLER && r2.karte().text().contains("HTTP 404"), r2.karte() == null ? "keine Karte"
                : r2.karte().text());

        // Karten
        f.vergessen();
        waehle(m[0], r2, fassung(zwei, id.get("gross")));
        p.pruefe("80 MB sind zu groß zum Ansehen: Karte, nichts geholt", r2.karte() != null && r2.karte().text().contains(
                "80,0 MB") && r2.karte().text().contains("zu groß zum Ansehen") && f.anweisungen().isEmpty(),
                r2.karte() == null ? "keine Karte" : r2.karte().text());
        waehle(m[0], r2, fassung(zwei, id.get("binaer")));
        p.pruefe("ein Typ ohne Ansicht: Karte „Sonstiges“, nichts geholt", r2.karte() != null && r2.darstellung()
                == Darstellung.SONSTIGES && r2.karte().text().contains("keine Ansicht") && f.anweisungen().isEmpty(),
                r2.karte() == null ? "keine Karte" : r2.karte().text());
        waehle(m[0], r2, fassung(zwei, id.get("ton")));
        p.pruefe("Ton ohne VLC: eine Karte", r2.karte() != null && r2.darstellung() == Darstellung.TON && r2.karte().art().equals(
                "Ton"), r2.karte() == null ? "keine Karte" : r2.karte().text());
        waehle(m[0], r2, fassung(zwei, id.get("kaputt")));
        p.pruefe("ein Bild, das keines ist: Karte mit dem Grund – der geholte Inhalt bleibt zum Speichern", r2.karte() != null
                && r2.karte().zustand() == Kennkarte.Zustand.FEHLER && r2.karte().text().contains("weder ImageIO noch")
                && r2.inhalt() != null && r2.karte().schalter().size() == 2, r2.karte() == null ? "keine Karte"
                : r2.karte().text());

        // Speichern unter
        List<Dateiwahl.Anfrage> gefragt = new ArrayList<>();
        File aus1 = new File(ordner, "gespeichert_kaputt.png");
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> {
            gefragt.add(anfrage);
            return List.of(aus1);
        });
        f.vergessen();
        klick(m[0], r2.speichern);
        p.pruefe("„Speichern unter …“ schlägt den Namen der Fassung vor und schreibt, was schon geholt ist – ohne neue"
                + " Anweisung", gefragt.size() == 1 && "kaputt.png".equals(gefragt.get(0).vorschlag())
                && "kein Bild".equals(Files.readString(aus1.toPath())) && f.anweisungen().isEmpty()
                && r2.meldung().startsWith("Gespeichert: " + aus1.getAbsolutePath()), r2.meldung());
        byte[] film = muster(2_600_000);
        f.inhalt(11, film);
        File aus2 = new File(ordner, "gespeichert_film.mp4");
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> {
            gefragt.add(anfrage);
            return List.of(aus2);
        });
        SwingUtilities.invokeAndWait(() -> m[0].oeffnen(tab, eins, null));
        f.vergessen();
        SwingUtilities.invokeAndWait(m[0]::speichern);
        warte(() -> !m[0].laedt(), 8000);
        p.pruefe("der Film wird für „Speichern unter …“ über BFILE geholt und in die Datei geschrieben (Strg+S); die"
                + " Prüfsumme weicht ab, weil der Stellvertreter einen anderen Inhalt liefert", Arrays.equals(
                Files.readAllBytes(aus2.toPath()), film) && f.anweisungen().size() == 1 && r1.meldung().startsWith(
                "Gespeichert: " + aus2.getAbsolutePath() + " · 2,5 MB") && r1.meldung().contains("weicht vom Katalog ab")
                && "e01_ctx_rundgang.mp4".equals(gefragt.get(1).vorschlag()), r1.meldung());
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> List.of());
        f.vergessen();
        klick(m[0], r1.speichern);
        p.pruefe("im Dialog abgebrochen: nichts geholt", f.anweisungen().isEmpty(), String.valueOf(f.anweisungen()));

        // Extern öffnen
        geoeffnet.clear();
        klick(m[0], r1.extern);
        File bereit = geoeffnet.isEmpty() ? null : geoeffnet.get(0);
        p.pruefe("„Extern öffnen“ legt die Fassung in die Zwischenablage des Studios und übergibt sie dem System",
                bereit != null && bereit.getName().equals("e01_ctx_rundgang.mp4") && bereit.getParentFile().getName()
                .equals("erklaervideo_11") && bereit.getParentFile().getParentFile().equals(Zwischenablage.ordner())
                && Arrays.equals(Files.readAllBytes(bereit.toPath()), film) && r1.meldung().startsWith(
                "Zum Öffnen bereitgelegt: "), bereit + " · " + r1.meldung());
        f.inhalt(11, null);
        klick(m[0], r1.extern);
        p.pruefe("lässt sich der Inhalt nicht holen, öffnet nichts: die Meldung steht in der Zeile", geoeffnet.size() == 1
                && r1.meldung().contains("ORA-22288"), r1.meldung());

        // Reiter
        oeffne(m[0], tab, drei, null);
        p.gleich("drei Medien, drei Reiter; der zuletzt geöffnete ist vorn", "3 · VIDEOS_CTX/E03", m[0].reiter().size()
                + " · " + m[0].vorn().medium().kennung());
        SwingUtilities.invokeAndWait(m[0]::schliessen);
        p.gleich("Strg+W schließt den vorderen Reiter", 2, m[0].reiter().size());
        for (long k = 4; k <= 15; k++) {
            long nr = k;
            Medium x = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, nr));
            SwingUtilities.invokeAndWait(() -> m[0].oeffnen(tab, x, null));
        }
        warte(() -> !m[0].laedt(), 8000);
        p.pruefe("höchstens zwölf Reiter: die ältesten schließen", m[0].reiter().size() == BetrachterModul.REITER
                && !m[0].reiter().contains(r1) && !m[0].reiter().contains(r2), m[0].reiter().size() + " Reiter");
        p.pruefe("alle Anweisungen des Betrachters liefen auf dem Faden der Sitzung", f.faeden().keySet().stream()
                .allMatch(x -> x.startsWith("mediadbstudio-db-")), String.valueOf(f.faeden()));
        SwingUtilities.invokeAndWait(() -> m[0].sitzungGeaendert(null));
        p.pruefe("getrennt: alle Reiter zu, wieder „Nicht verbunden“", m[0].reiter().isEmpty()
                && m[0].leertext().startsWith("Nicht verbunden"), m[0].reiter().size() + " · " + m[0].leertext());
        p.pruefe("die Zwischenablage liegt in der Ablage des Studios und wird beim nächsten Start geleert",
                Zwischenablage.ordner().getParentFile().equals(com.dan.mediadbstudio.ablage.Ablage.ordner())
                        && Zwischenablage.leeren() >= 1 && Zwischenablage.ordner().list().length == 0,
                Zwischenablage.ordner().getPath());
        SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
    }

    // ================================================================ D1Check: das Modul an der Datenbank

    /**
     * Öffnet ein Medium im Modul Betrachter und wartet, bis seine Ansicht steht.
     *
     * @param bildDatei schreibt ein Bild nach {@code docs/pruefung/}; {@code null}: keines
     */
    public static Befund amSchema(Sitzung s, Mediatabelle tab, Medium m, Fassung f, String bildDatei, Melder p)
            throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        BetrachterModul[] b = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            b[0] = new BetrachterModul();
            b[0].oeffnerSetzen(x -> { });
            // die Wiedergabe prüft D2Check; hier gilt „ohne VLC“
            b[0].abspielerSetzen(() -> null, OHNE_VLC);
            fenster[0] = rahmen(b[0].ansicht(), 1500, 900);
            b[0].sitzungGeaendert(s);
            b[0].oeffnen(tab, m, f);
        });
        warte(() -> !b[0].laedt(), 60000);
        Reiter r = b[0].vorn();
        if (bildDatei != null) {
            bild(fenster[0], bildDatei, p);
        }
        String ansicht = r == null ? "kein Reiter" : r.bild() != null ? "BILD " + r.bild().daten().breite() + " × "
                + r.bild().daten().hoehe() : r.dokument() != null ? "DOKUMENT " + r.dokument().modus() : r.karte() != null
                ? "KARTE " + r.karte().zustand() : "?";
        String text = r == null ? "" : r.bild() != null ? r.bild().infoText() : r.dokument() != null
                ? r.dokument().infoText() : r.karte() != null ? r.karte().text() : "";
        Befund e = new Befund(ansicht, text, r == null ? "" : r.meldung(), r == null ? "" : r.zeile(),
                b[0].reiter().size(), b[0].rechenfaden());
        SwingUtilities.invokeAndWait(() -> {
            b[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
        return e;
    }

    // ================================================================ Probeinhalte (auch für D1Check)

    public static final String TEXT = "Hafen am Morgen\nÄnderung: Möwen über dem Kai.\nDritte Zeile, wieder Hafen.\n";
    public static final String CSV = "Kennung;Titel;Dauer\nE01;Rundgang;61,3\nE02;Query-Labor;62,6\nE03;Hafen;63,9\n";
    public static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<medien>\n  <medium kennung=\"E01\">"
            + "<titel>Rundgang</titel></medium>\n  <medium kennung=\"E02\"><titel>Hafen</titel></medium>\n</medien>\n";
    public static final String HTML = "<!DOCTYPE html>\n<html lang=\"de\"><head><title>Hafenseite</title><link"
            + " rel=\"stylesheet\" href=\"http://127.0.0.1:9/x.css\"></head><body><h1>Der Hafen</h1><p>Ein <a"
            + " href=\"https://example.org/\">Verweis</a> und ein Bild: <img src=\"http://127.0.0.1:9/bild.png\""
            + " alt=\"Kai\"></p><script>alert(1)</script></body></html>\n";

    public static final String RTF = "{\\rtf1\\ansi\\ansicpg1252\\deff0{\\fonttbl{\\f0 Arial;}}\\f0\\fs24 Hafen im Nebel\\par}";

    /** Ein TIFF mit {@code seiten} Seiten 120 × 80. */
    public static byte[] tiff(int seiten) {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        javax.imageio.ImageWriter w = ImageIO.getImageWritersByFormatName("tiff").next();
        try (javax.imageio.stream.ImageOutputStream o = ImageIO.createImageOutputStream(aus)) {
            w.setOutput(o);
            w.prepareWriteSequence(null);
            for (int i = 0; i < seiten; i++) {
                BufferedImage b = new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = b.createGraphics();
                g.setColor(new Color(40 + i * 90, 90, 140));
                g.fillRect(0, 0, 120, 80);
                g.setColor(Color.WHITE);
                g.drawString("Seite " + (i + 1), 30, 44);
                g.dispose();
                w.writeToSequence(new javax.imageio.IIOImage(b, null, null), null);
            }
            w.endWriteSequence();
        } catch (IOException x) {
            throw new IllegalStateException(x);
        } finally {
            w.dispose();
        }
        return aus.toByteArray();
    }

    /** Ein PNG mit durchscheinendem Rand; gleiche Maße und Aufschrift ergeben dieselben Bytes. */
    public static byte[] png(int b, int h, String aufschrift) {
        BufferedImage bild = new BufferedImage(b, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = bild.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x12384D), b, h, new Color(0x2C8FA8)));
        g.fillRoundRect(b / 20, h / 20, b - b / 10, h - h / 10, h / 6, h / 6);
        g.setColor(new Color(0xE8C36A));
        g.fillOval(b - b / 4, h / 6, h / 5, h / 5);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, h / 8)));
        g.drawString(aufschrift, b / 8, h / 2);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(10, h / 16)));
        g.drawString(b + " × " + h + " · Probe der Stufe D1", b / 8, h / 2 + h / 8);
        g.dispose();
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        try {
            ImageIO.write(bild, "png", aus);
        } catch (IOException x) {
            throw new IllegalStateException(x);
        }
        return aus.toByteArray();
    }

    /** Ein PDF 1.4 mit einer Seite A4 und zwei Zeilen Text in Helvetica. */
    public static byte[] pdf(String ueberschrift) {
        String strom = "BT /F1 24 Tf 72 760 Td (" + ueberschrift + ") Tj ET\nBT /F1 12 Tf 72 730 Td (Zweite Zeile mit dem"
                + " Wort Hafen) Tj ET\n";
        return pdfAus("<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
            "<< /Length " + strom.length() + " >>\nstream\n" + strom + "endstream",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
    }

    /** Ein PDF 1.4 aus fertigen Objekten; das erste ist der Katalog. */
    private static byte[] pdfAus(String... objekte) {
        ByteArrayOutputStream aus = new ByteArrayOutputStream();
        int[] lage = new int[objekte.length];
        schreibe(aus, "%PDF-1.4\n");
        for (int i = 0; i < objekte.length; i++) {
            lage[i] = aus.size();
            schreibe(aus, (i + 1) + " 0 obj\n" + objekte[i] + "\nendobj\n");
        }
        int xref = aus.size();
        StringBuilder x = new StringBuilder("xref\n0 " + (objekte.length + 1) + "\n0000000000 65535 f \n");
        for (int l : lage) {
            x.append(String.format("%010d 00000 n \n", l));
        }
        x.append("trailer\n<< /Size ").append(objekte.length + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref)
                .append("\n%%EOF\n");
        schreibe(aus, x.toString());
        return aus.toByteArray();
    }

    private static void schreibe(ByteArrayOutputStream aus, String s) {
        byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
        aus.write(b, 0, b.length);
    }

    private static BufferedImage abbild(java.awt.Component c) {
        BufferedImage b = new BufferedImage(Math.max(1, c.getWidth()), Math.max(1, c.getHeight()), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        c.paint(g);
        g.dispose();
        return b;
    }

    private static String dunkel(int rgb) {
        Color c = new Color(rgb);
        return Look.kontrast(c, Color.WHITE) > 7 ? "dunkel" : "hell (" + c.getRed() + ", " + c.getGreen() + ", " + c.getBlue() + ")";
    }

    /** {@code n} Bytes nach festem Muster – ein „Film“ für die Prüfung. */
    public static byte[] muster(int n) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) {
            b[i] = (byte) (i * 31 + (i >>> 8) * 7);
        }
        return b;
    }

    /** Ein Server auf diesem Rechner mit den Adressen der Prüfung; der Aufrufer hält ihn an. */
    public static HttpServer netz() throws IOException {
        HttpServer h = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] bild = png(480, 270, "URL");
        h.createContext("/bild.png", x -> {
            x.getResponseHeaders().add("Content-Type", "image/png");
            x.sendResponseHeaders(200, bild.length);
            x.getResponseBody().write(bild);
            x.close();
        });
        h.createContext("/notiz.txt", x -> {
            byte[] t = TEXT.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", "text/plain; charset=UTF-8");
            x.sendResponseHeaders(200, t.length);
            x.getResponseBody().write(t);
            x.close();
        });
        h.createContext("/strom.bin", x -> {
            // ohne Content-Length: in Stücken
            x.sendResponseHeaders(200, 0);
            x.getResponseBody().write(muster(200_000));
            x.close();
        });
        h.createContext("/fehlt.png", x -> {
            x.sendResponseHeaders(404, -1);
            x.close();
        });
        h.start();
        return h;
    }

    // ================================================================ Hilfen

    static Fassung fassung(long id, String bezeichnung, String art, String quelle, String datei, String url,
            String dateiname, String mime, Long bytes, String sha) {
        return new Fassung(id, bezeichnung, false, art, quelle, datei, url, dateiname, mime, bytes, sha, 1, null, null);
    }

    public static Fassung fassung(Medium m, long id) {
        for (Fassung f : m.fassungen()) {
            if (f.id() == id) {
                return f;
            }
        }
        throw new IllegalStateException("keine Fassung " + id + " an " + m.kennung());
    }

    static List<String> texte(Reiter r) {
        List<String> l = new ArrayList<>();
        r.fassungswahl.werte().forEach(w -> l.add(w.text()));
        return l;
    }

    /** Wartet, bis eine Ansicht ihre Größe hat – vorher gibt es nichts einzupassen. */
    static void ausgelegt(JComponent c) throws Exception {
        warte(() -> c.getWidth() > 0 && c.getHeight() > 0, 3000);
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    static void oeffne(BetrachterModul m, Mediatabelle tab, Medium x, Fassung f) throws Exception {
        SwingUtilities.invokeAndWait(() -> m.oeffnen(tab, x, f));
        warte(() -> !m.laedt(), 8000);
    }

    /** Wählt eine Fassung, wie die Pille es tut, und wartet auf die Ansicht. */
    static void waehle(BetrachterModul m, Reiter r, Fassung f) throws Exception {
        SwingUtilities.invokeAndWait(() -> r.fassungswahl.waehle(String.valueOf(f.id())));
        warte(() -> !m.laedt(), 8000);
    }

    static void klick(BetrachterModul m, javax.swing.AbstractButton b) throws Exception {
        SwingUtilities.invokeAndWait(b::doClick);
        warte(() -> !m.laedt(), 8000);
    }

    private interface Wurf {
        void tun() throws Exception;
    }

    private static String wirft(Wurf w) {
        try {
            w.tun();
            return "keine Ausnahme";
        } catch (Exception x) {
            Throwable t = x;
            while (t.getCause() != null && (t instanceof java.util.concurrent.ExecutionException
                    || t instanceof java.lang.reflect.InvocationTargetException)) {
                t = t.getCause();
            }
            return String.valueOf(t.getMessage());
        }
    }

    private static String wirftIo(Wurf w) {
        try {
            w.tun();
            return "keine Ausnahme";
        } catch (Exception | Error x) {
            return x instanceof IOException ? String.valueOf(x.getMessage()) : x.getClass().getSimpleName() + ": "
                    + x.getMessage();
        }
    }

    static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("D1");
        f.setContentPane(inhalt);
        f.setPreferredSize(new Dimension(b, h));
        f.pack();
        f.setVisible(true);
        return f;
    }

    static void bild(JFrame f, String datei, Melder p) throws Exception {
        Thread.sleep(300);
        BufferedImage b = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(),
                BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = b.createGraphics();
            f.getContentPane().paint(g);
            g.dispose();
        });
        File ordner = new File("docs/pruefung");
        if (ordner.isDirectory()) {
            ImageIO.write(b, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        }
    }

    static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
