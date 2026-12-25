package com.dan.mediadbstudio.betrachter;

import com.dan.mediadbstudio.Version;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.verbindung.Abfrage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Holt den Inhalt einer Fassung für den Betrachter (Stufe D1) – aus allen drei Speicherarten:
 *
 * <ul>
 *   <li><b>BLOB</b>: die Spalte {@code inhalt} der Fassungstabelle, als Strom,</li>
 *   <li><b>BFILE</b>: der Zeiger aus der Sicht {@code X_FASSUNG_V}; die Datei liest der Datenbankdienst,</li>
 *   <li><b>URL</b>: die Adresse ruft das Studio selbst ab ({@code http} und {@code https}, mit Zeitgrenze).</li>
 * </ul>
 *
 * <p>Der Inhalt geht in den Speicher (zum Ansehen, bis zu einer Obergrenze) oder in eine Datei („Speichern unter …“,
 * „Extern öffnen“). Unterwegs entsteht die SHA-256; sie wird mit der aus dem Katalog verglichen. Geändert wird in der
 * Datenbank nichts. BLOB und BFILE laufen auf dem Faden der Sitzung, Adressen auf einem eigenen Faden.</p>
 */
public final class Inhaltsdienst {

    /** Bis zu dieser Größe holt der Betrachter Bild und Dokument in den Speicher. */
    public static final long ANSEHEN_BIS = 64L * 1024 * 1024;

    /** Zeitgrenzen für Adressen in Millisekunden: Verbinden und Lesen. */
    public static final int VERBINDEN_MS = 10_000;
    public static final int LESEN_MS = 20_000;

    /** Wie der Betrachter eine Fassung zeigt. */
    public enum Darstellung {
        BILD("Bild"), DOKUMENT("Dokument"), FILM("Film"), TON("Ton"), SONSTIGES("Sonstiges");

        private final String text;

        Darstellung(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /** Das Ergebnis des Vergleichs mit der SHA-256 aus dem Katalog. */
    public enum Pruefung {
        /** Die Prüfsumme des geholten Inhalts ist die aus dem Katalog. */
        STIMMT,
        /** Der Inhalt ist ein anderer als beim Anlegen der Fassung. */
        WEICHT_AB,
        /** Im Katalog steht keine Prüfsumme (Adressen). */
        OHNE
    }

    /**
     * Ein geholter Inhalt.
     *
     * @param daten    der Inhalt; {@code null}, wenn er in eine Datei ging oder zu groß war
     * @param bytes    gelesene Bytes; bei {@code zuGross} die Länge, soweit bekannt
     * @param sha256   Prüfsumme des Gelesenen, klein geschrieben; {@code null} bei {@code zuGross}
     * @param zuGross  der Inhalt ist größer als die Obergrenze und wurde nicht geholt
     * @param ms       Dauer des Holens
     */
    public record Inhalt(byte[] daten, long bytes, String sha256, Pruefung pruefung, boolean zuGross, long ms) {
    }

    /** Meldet, wie viel schon geholt ist; {@code gesamt} ist -1, wenn die Länge nicht bekannt ist. */
    public interface Fortschritt {
        void bei(long geholt, long gesamt);
    }

    private Inhaltsdienst() {
    }

    // ------------------------------------------------------------------ Darstellung

    /**
     * Wie eine Fassung gezeigt wird: nach dem MIME-Typ aus dem Katalog, sonst nach der Endung von Dateiname, Datei
     * oder Adresse.
     */
    public static Darstellung darstellung(Fassung f) {
        if (f == null) {
            return Darstellung.SONSTIGES;
        }
        String mime = f.mime() == null ? "" : f.mime().trim().toLowerCase(Locale.ROOT);
        if (mime.equals("image/svg+xml")) {
            // eine Zeichnung in XML: kein Bildleser des Studios liest sie
            return Darstellung.DOKUMENT;
        }
        if (mime.startsWith("image/")) {
            return Darstellung.BILD;
        }
        if (mime.startsWith("video/")) {
            return Darstellung.FILM;
        }
        if (mime.startsWith("audio/")) {
            return Darstellung.TON;
        }
        if (mime.startsWith("text/") || mime.equals("application/pdf") || mime.equals("application/json")
                || mime.equals("application/rtf") || mime.endsWith("/xml") || mime.endsWith("+xml")) {
            return Darstellung.DOKUMENT;
        }
        switch (endung(name(f))) {
            case "jpg", "jpeg", "png", "gif", "bmp", "tif", "tiff", "webp", "pnm", "ppm", "pgm", "pbm", "tga", "ras":
                return Darstellung.BILD;
            case "mp4", "m4v", "mov", "avi", "mkv", "webm", "mpg", "mpeg", "wmv":
                return Darstellung.FILM;
            case "mp3", "wav", "flac", "ogg", "m4a", "aac", "wma", "aif", "aiff":
                return Darstellung.TON;
            case "txt", "md", "csv", "tsv", "log", "json", "xml", "gpx", "svg", "htm", "html", "rtf", "pdf", "sql",
                    "ini", "properties", "yaml", "yml":
                return Darstellung.DOKUMENT;
            default:
                return Darstellung.SONSTIGES;
        }
    }

    /** Der Name, unter dem eine Fassung gelesen und gespeichert wird: Dateiname, Datei oder das Ende der Adresse. */
    public static String name(Fassung f) {
        if (f.dateiname() != null && !f.dateiname().isBlank()) {
            return f.dateiname().trim();
        }
        if (f.datei() != null && !f.datei().isBlank()) {
            return f.datei().trim();
        }
        if (f.url() != null) {
            String u = f.url();
            int frage = u.indexOf('?');
            if (frage >= 0) {
                u = u.substring(0, frage);
            }
            int raute = u.indexOf('#');
            if (raute >= 0) {
                u = u.substring(0, raute);
            }
            String ende = u.substring(u.lastIndexOf('/') + 1);
            if (!ende.isBlank()) {
                return ende;
            }
        }
        return "fassung_" + f.id();
    }

    /** Die Endung eines Namens, klein, ohne Punkt; leer ohne Endung. */
    public static String endung(String name) {
        if (name == null) {
            return "";
        }
        int punkt = name.lastIndexOf('.');
        int schraeg = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return punkt > schraeg + 1 && punkt < name.length() - 1 ? name.substring(punkt + 1).toLowerCase(Locale.ROOT) : "";
    }

    /**
     * Ein Dateiname, den Windows annimmt: ohne Ordneranteil, ohne {@code \ / : * ? " < > |} und Steuerzeichen, nicht
     * leer, höchstens 150 Zeichen.
     */
    public static String dateiname(String name) {
        String n = name == null ? "" : name.trim();
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1);
        n = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        while (n.endsWith(".") || n.endsWith(" ")) {
            n = n.substring(0, n.length() - 1);
        }
        if (n.isEmpty()) {
            n = "inhalt";
        }
        if (n.length() > 150) {
            String e = endung(n);
            n = n.substring(0, 150 - (e.isEmpty() ? 0 : e.length() + 1)) + (e.isEmpty() ? "" : "." + e);
        }
        return n;
    }

    // ------------------------------------------------------------------ BLOB und BFILE (Faden der Sitzung)

    /**
     * Holt eine eingelagerte oder verwiesene Fassung in den Speicher.
     *
     * @param hoechstens Obergrenze in Bytes; ist der Inhalt größer, wird er nicht gelesen ({@link Inhalt#zuGross})
     * @return der Inhalt; {@code null}, wenn es die Fassung nicht mehr gibt oder sie keinen Inhalt hat
     */
    public static Inhalt lesen(Abfrage a, String tabelle, Fassung f, long hoechstens, Fortschritt melder)
            throws SQLException {
        long t0 = System.nanoTime();
        return ausDatenbank(a, tabelle, f, (in, laenge) -> {
            if (laenge > hoechstens) {
                return new Inhalt(null, laenge, null, Pruefung.OHNE, true, ms(t0));
            }
            ByteArrayOutputStream aus = new ByteArrayOutputStream((int) Math.max(32, Math.min(laenge, hoechstens)));
            Object[] k = kopieren(in, aus, laenge, hoechstens, melder, null);
            return new Inhalt(aus.toByteArray(), (Long) k[0], (String) k[1], pruefung(f, (String) k[1]), false, ms(t0));
        });
    }

    /**
     * Schreibt eine eingelagerte oder verwiesene Fassung in eine Datei – erst in eine Nachbardatei mit der Endung
     * {@code .teil}, die am Ende den Namen des Ziels bekommt. Scheitert es oder wird abgebrochen, bleibt am Ziel,
     * was dort war.
     *
     * @return der Inhalt ohne Daten; {@code null}, wenn es die Fassung nicht mehr gibt oder sie keinen Inhalt hat
     */
    public static Inhalt inDatei(Abfrage a, String tabelle, Fassung f, File ziel, Fortschritt melder)
            throws SQLException {
        long t0 = System.nanoTime();
        File teil = teil(ziel);
        try {
            Inhalt i;
            try (OutputStream aus = Files.newOutputStream(teil.toPath())) {
                i = ausDatenbank(a, tabelle, f, (in, laenge) -> {
                    Object[] k = kopieren(in, aus, laenge, Long.MAX_VALUE, melder, null);
                    return new Inhalt(null, (Long) k[0], (String) k[1], pruefung(f, (String) k[1]), false, ms(t0));
                });
            }
            if (i != null) {
                umbenennen(teil, ziel);
            }
            return i;
        } catch (IOException x) {
            throw new SQLException("Die Datei " + ziel.getName() + " lässt sich nicht schreiben: " + x.getMessage(), x);
        } finally {
            teil.delete();
        }
    }

    private static Inhalt ausDatenbank(Abfrage a, String tabelle, Fassung f, Abfrage.Stromleser<Inhalt> leser)
            throws SQLException {
        String t = BibliothekDienst.sicher(tabelle).toLowerCase(Locale.ROOT);
        switch (f.speicherart() == null ? "" : f.speicherart()) {
            case "BLOB":
                return a.blob("SELECT inhalt FROM " + t + "_fassung WHERE fassung_id = ?", leser, f.id());
            case "BFILE":
                return a.bfile("SELECT zeiger FROM " + t + "_fassung_v WHERE fassung_id = ?", leser, f.id());
            default:
                throw new IllegalArgumentException("Eine Adresse holt das Studio selbst, nicht die Datenbank.");
        }
    }

    // ------------------------------------------------------------------ URL (eigener Faden)

    /**
     * Prüft eine Adresse: nur {@code http} und {@code https}, mit Rechnernamen.
     *
     * @throws IOException mit einer lesbaren Meldung, wenn das Studio die Adresse nicht abruft
     */
    public static URL adresse(String url) throws IOException {
        String u = url == null ? "" : url.trim();
        try {
            URI uri = new URI(u);
            String schema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!schema.equals("http") && !schema.equals("https")) {
                throw new IOException("Das Studio ruft nur Adressen mit http oder https ab, nicht „" + kurz(u) + "“.");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new IOException("In der Adresse „" + kurz(u) + "“ fehlt der Rechnername.");
            }
            return uri.toURL();
        } catch (URISyntaxException | IllegalArgumentException x) {
            throw new IOException("„" + kurz(u) + "“ ist keine Adresse: " + x.getMessage());
        }
    }

    /**
     * Ruft eine Adresse ab und holt den Inhalt in den Speicher.
     *
     * @param abbruch wird zwischen zwei Stücken gefragt; {@code true} beendet mit einer {@link CancellationException}
     */
    public static Inhalt vonAdresse(Fassung f, long hoechstens, Fortschritt melder, BooleanSupplier abbruch)
            throws IOException {
        long t0 = System.nanoTime();
        HttpURLConnection c = oeffnen(f.url());
        try (InputStream in = c.getInputStream()) {
            long laenge = c.getContentLengthLong();
            if (laenge > hoechstens) {
                return new Inhalt(null, laenge, null, Pruefung.OHNE, true, ms(t0));
            }
            ByteArrayOutputStream aus = new ByteArrayOutputStream((int) Math.max(32, Math.min(laenge, hoechstens)));
            Object[] k = kopieren(in, aus, laenge, hoechstens, melder, abbruch);
            if (k[1] == null) {
                return new Inhalt(null, (Long) k[0], null, Pruefung.OHNE, true, ms(t0));
            }
            return new Inhalt(aus.toByteArray(), (Long) k[0], (String) k[1], pruefung(f, (String) k[1]), false, ms(t0));
        } finally {
            c.disconnect();
        }
    }

    /** Ruft eine Adresse ab und schreibt den Inhalt in eine Datei, wie {@link #inDatei}. */
    public static Inhalt adresseInDatei(Fassung f, File ziel, Fortschritt melder, BooleanSupplier abbruch)
            throws IOException {
        long t0 = System.nanoTime();
        File teil = teil(ziel);
        HttpURLConnection c = oeffnen(f.url());
        try (InputStream in = c.getInputStream()) {
            Inhalt i;
            try (OutputStream aus = Files.newOutputStream(teil.toPath())) {
                Object[] k = kopieren(in, aus, c.getContentLengthLong(), Long.MAX_VALUE, melder, abbruch);
                i = new Inhalt(null, (Long) k[0], (String) k[1], pruefung(f, (String) k[1]), false, ms(t0));
            }
            umbenennen(teil, ziel);
            return i;
        } finally {
            c.disconnect();
            teil.delete();
        }
    }

    private static HttpURLConnection oeffnen(String url) throws IOException {
        URL u = adresse(url);
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        c.setConnectTimeout(VERBINDEN_MS);
        c.setReadTimeout(LESEN_MS);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "MediaDB_Studio/" + Version.STUDIO);
        c.setRequestProperty("Accept", "*/*");
        int code;
        try {
            code = c.getResponseCode();
        } catch (java.net.SocketTimeoutException x) {
            c.disconnect();
            throw new IOException(u.getHost() + " antwortet nicht innerhalb von " + VERBINDEN_MS / 1000 + " Sekunden.");
        } catch (java.net.UnknownHostException x) {
            c.disconnect();
            throw new IOException("Der Rechner " + u.getHost() + " ist nicht zu finden.");
        }
        if (code != HttpURLConnection.HTTP_OK) {
            String grund = c.getResponseMessage();
            c.disconnect();
            throw new IOException("Die Adresse antwortet mit HTTP " + code + (grund == null || grund.isBlank() ? ""
                    : " " + grund) + ".");
        }
        return c;
    }

    // ------------------------------------------------------------------ Hilfen

    /**
     * Kopiert einen Strom und bildet dabei die SHA-256.
     *
     * @return {@code [0]} Bytes als {@link Long}; {@code [1]} die Prüfsumme – {@code null}, wenn der Strom länger
     *         war als {@code hoechstens} (dann wurde aufgehört)
     */
    private static Object[] kopieren(InputStream in, OutputStream aus, long laenge, long hoechstens, Fortschritt melder,
            BooleanSupplier abbruch) throws IOException {
        MessageDigest md = sha();
        byte[] puffer = new byte[1 << 16];
        long gesamt = 0;
        long gemeldet = 0;
        int n;
        while ((n = in.read(puffer)) > 0) {
            if (abbruch != null && abbruch.getAsBoolean()) {
                throw new CancellationException("Abruf abgebrochen");
            }
            gesamt += n;
            if (gesamt > hoechstens) {
                return new Object[] {gesamt, null};
            }
            aus.write(puffer, 0, n);
            md.update(puffer, 0, n);
            if (melder != null && gesamt - gemeldet >= (1 << 20)) {
                gemeldet = gesamt;
                melder.bei(gesamt, laenge);
            }
        }
        if (melder != null) {
            melder.bei(gesamt, laenge);
        }
        return new Object[] {gesamt, hex(md.digest())};
    }

    /** SHA-256 eines Inhalts, klein geschrieben. */
    public static String sha256(byte[] daten) {
        return hex(sha().digest(daten));
    }

    private static MessageDigest sha() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException x) {
            throw new IllegalStateException(x);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) {
            s.append(Character.forDigit(x >> 4 & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        }
        return s.toString();
    }

    static Pruefung pruefung(Fassung f, String sha) {
        if (f.sha256() == null || f.sha256().isBlank() || sha == null) {
            return Pruefung.OHNE;
        }
        return f.sha256().trim().equalsIgnoreCase(sha) ? Pruefung.STIMMT : Pruefung.WEICHT_AB;
    }

    private static File teil(File ziel) {
        return new File(ziel.getAbsoluteFile().getParentFile(), ziel.getName() + ".teil");
    }

    private static void umbenennen(File teil, File ziel) throws IOException {
        Files.move(teil.toPath(), ziel.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000L;
    }

    private static String kurz(String s) {
        return s.length() > 80 ? s.substring(0, 79) + "…" : s;
    }
}
