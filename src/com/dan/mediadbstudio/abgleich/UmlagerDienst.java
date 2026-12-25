package com.dan.mediadbstudio.abgleich;

import com.dan.mediadbstudio.abgleich.AbgleichDienst.Ergebnis;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Abfrage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Blob;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Umlagern zwischen den Speicherarten (Stufe F2): Eine Fassung wird vom Verweis zur eingelagerten Fassung, von der
 * eingelagerten zum Verweis, oder eine Adresse wird hereingeholt. Was dabei gilt, entscheidet das Paket
 * {@code MDB_UMLAGERN}; das Studio ruft auf und holt für Adressen den Inhalt. Alle Methoden laufen auf dem Faden
 * der Sitzung.
 */
public final class UmlagerDienst {

    public static final String BLOB = "BLOB";
    public static final String BFILE = "BFILE";
    public static final String URL = "URL";

    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,19}");
    private static final Duration WARTEN = Duration.ofSeconds(20);

    private UmlagerDienst() {
    }

    /** Eine Fassung, wie das Umlagern sie sieht. */
    public record Kandidat(long fassungId, long mediumId, String kennung, String titel, String bezeichnung,
            boolean haupt, String speicherart, String quelle, String datei, String url, String dateiname,
            Long bytes) {

        /** Wo der Inhalt liegt, in Worten. */
        public String ort() {
            return BFILE.equals(speicherart) ? quelle + "/" + datei : URL.equals(speicherart) ? url
                    : "in der Datenbank" + (dateiname == null ? "" : " · " + dateiname);
        }

        /**
         * Warum sich die Fassung nicht in diese Richtung umlagern lässt; {@code null}, wenn es geht.
         *
         * @param einlagern {@code true}: in die Datenbank; {@code false}: als Datei in eine Quelle
         */
        public String hindernis(boolean einlagern) {
            if (einlagern && BLOB.equals(speicherart)) {
                return "ist schon eingelagert";
            }
            if (!einlagern && BFILE.equals(speicherart)) {
                return "ist schon ein Verweis";
            }
            return null;
        }
    }

    /** Eine Zeile des Protokolls. */
    public record Eintrag(String zeit, String kennung, String bezeichnung, String von, String nach, String herkunft,
            String ziel, Long bytes, boolean gut, String meldung) {
    }

    // ------------------------------------------------------------------ lesen

    /** Alle Fassungen einer Mediatabelle, nach Kennung und Reihenfolge. */
    public static List<Kandidat> kandidaten(Abfrage a, String tabelle) throws SQLException {
        String n = name(tabelle).toLowerCase(Locale.ROOT);
        return a.liste("SELECT f.fassung_id, f.medium_id, m.kennung, m.titel, f.bezeichnung, f.hauptfassung,"
                + " f.speicherart, q.name, f.datei, f.url, f.dateiname, f.bytes FROM " + n + "_fassung f JOIN " + n
                + " m ON m.medium_id = f.medium_id LEFT JOIN mdb_quelle q ON q.quelle_id = f.quelle_id ORDER BY"
                + " m.kennung, f.position, f.fassung_id", rs -> new Kandidat(rs.getLong(1), rs.getLong(2),
                rs.getString(3), rs.getString(4), rs.getString(5), "J".equals(rs.getString(6)), rs.getString(7),
                rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getObject(12) == null ? null
                : rs.getLong(12)));
    }

    /** Eine Fassung, frisch gelesen; {@code null}, wenn es sie nicht mehr gibt. */
    public static Kandidat kandidat(Abfrage a, String tabelle, long fassungId) throws SQLException {
        for (Kandidat k : kandidaten(a, tabelle)) {
            if (k.fassungId() == fassungId) {
                return k;
            }
        }
        return null;
    }

    /** Die Quellen, in die sich auslagern lässt: die zum Schreiben. */
    public static List<String> schreibquellen(Abfrage a) throws SQLException {
        return a.liste("SELECT name FROM mdb_quelle WHERE art = 'SCHREIBEN' ORDER BY name", rs -> rs.getString(1));
    }

    /** Die jüngsten Zeilen des Protokolls einer Mediatabelle. */
    public static List<Eintrag> protokoll(Abfrage a, String tabelle, int hoechstens) throws SQLException {
        return a.liste("SELECT * FROM (SELECT TO_CHAR(zeitpunkt, 'DD.MM.YYYY HH24:MI:SS'), kennung, bezeichnung, von,"
                + " nach, herkunft, ziel, bytes, ergebnis, meldung FROM mdb_umlagerung WHERE tabelle = ? ORDER BY"
                + " umlagerung_id DESC) WHERE ROWNUM <= ?", rs -> new Eintrag(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getObject(8)
                == null ? null : rs.getLong(8), "OK".equals(rs.getString(9)), rs.getString(10)), name(tabelle),
                hoechstens);
    }

    // ------------------------------------------------------------------ umlagern

    /**
     * Lagert eine Fassung um und schließt ab; scheitert es, ist die Fassung, wie sie war, und das Protokoll der
     * Datenbank nennt den Grund.
     *
     * @param einlagern {@code true}: in die Datenbank; {@code false}: als Datei in {@code quelle}
     * @param quelle    die Quelle zum Schreiben, wenn ausgelagert wird
     * @param lauf      die Laufnummer oder {@code null}
     */
    public static void lagere(Abfrage a, String tabelle, Kandidat k, boolean einlagern, String quelle, Long lauf)
            throws SQLException {
        lagere(a, tabelle, k, einlagern, quelle, null, lauf);
    }

    /**
     * Wie {@link #lagere(Abfrage, String, Kandidat, boolean, String, Long)}, beim Auslagern unter einem eigenen
     * Dateinamen – etwa, wenn in der Quelle schon eine andere Datei mit dem Dateinamen der Fassung liegt.
     *
     * @param datei der Dateiname am Ziel; {@code null}: der Dateiname der Fassung
     */
    public static void lagere(Abfrage a, String tabelle, Kandidat k, boolean einlagern, String quelle, String datei,
            Long lauf) throws SQLException {
        String t = name(tabelle);
        String name = einlagern || datei == null || datei.isBlank() ? null : datei.trim();
        String hindernis = k.hindernis(einlagern);
        if (hindernis != null) {
            throw new IllegalArgumentException("Die Fassung „" + k.bezeichnung() + "“ von " + k.kennung() + " "
                    + hindernis + ".");
        }
        if (!einlagern && (quelle == null || quelle.isBlank())) {
            throw new IllegalArgumentException("Zum Auslagern fehlt die Quelle.");
        }
        try {
            if (URL.equals(k.speicherart())) {
                ausAdresse(a, t, k, einlagern ? null : quelle, name, lauf);
            } else if (einlagern) {
                a.aufruf("BEGIN mdb_umlagern.einlagern(?, ?, ?); END;", cs -> {
                    cs.setString(1, t);
                    cs.setLong(2, k.fassungId());
                    zahl(cs, 3, lauf);
                    cs.execute();
                    return null;
                }, t, k.fassungId());
            } else {
                a.aufruf("BEGIN mdb_umlagern.auslagern(?, ?, ?, ?, ?); END;", cs -> {
                    cs.setString(1, t);
                    cs.setLong(2, k.fassungId());
                    cs.setString(3, quelle);
                    text(cs, 4, name);
                    zahl(cs, 5, lauf);
                    cs.execute();
                    return null;
                }, t, k.fassungId(), quelle, name);
            }
            a.ausfuehren("COMMIT");
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
    }

    /** Holt den Inhalt einer Adresse in eine Datei auf Zeit, lädt ihn hoch und reicht ihn dem Paket. */
    private static void ausAdresse(Abfrage a, String t, Kandidat k, String quelle, String datei, Long lauf)
            throws SQLException {
        Path zeit = null;
        Blob b = null;
        try {
            zeit = Files.createTempFile("mediadbstudio-umlagern-", ".bin");
            HttpClient http = HttpClient.newBuilder().connectTimeout(WARTEN).followRedirects(
                    HttpClient.Redirect.NORMAL).build();
            HttpResponse<Path> r = http.send(HttpRequest.newBuilder(URI.create(k.url().trim())).GET().build(),
                    HttpResponse.BodyHandlers.ofFile(zeit));
            if (r.statusCode() < 200 || r.statusCode() >= 300) {
                throw new IOException("Die Adresse antwortet mit " + r.statusCode() + ".");
            }
            long laenge = Files.size(zeit);
            if (laenge == 0) {
                throw new IOException("Von der Adresse kam kein Inhalt.");
            }
            try (InputStream in = Files.newInputStream(zeit)) {
                b = a.hochladen(in, laenge, null, "Umlagern: " + k.kennung() + " „" + k.bezeichnung() + "“");
            }
            Blob inhalt = b;
            a.aufruf("BEGIN mdb_umlagern.aus_adresse(?, ?, ?, ?, ?, ?); END;", cs -> {
                cs.setString(1, t);
                cs.setLong(2, k.fassungId());
                cs.setBlob(3, inhalt);
                text(cs, 4, quelle);
                text(cs, 5, datei);
                zahl(cs, 6, lauf);
                cs.execute();
                return null;
            }, t, k.fassungId(), quelle, datei);
        } catch (IOException | InterruptedException | IllegalArgumentException x) {
            if (x instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            String grund = x instanceof IOException && x.getMessage() != null && x.getMessage().startsWith("Die Adresse")
                    || x.getMessage() != null && x.getMessage().startsWith("Von der Adresse") ? x.getMessage()
                    : "Die Adresse antwortet nicht – " + Protokoll.kurz(x);
            // die Datenbank soll es wissen, auch wenn sie nie gefragt wurde
            try {
                a.aufruf("BEGIN mdb_umlagern.gescheitert(?, ?, ?, ?, ?); END;", cs -> {
                    cs.setString(1, t);
                    cs.setLong(2, k.fassungId());
                    cs.setString(3, quelle == null ? BLOB : BFILE);
                    cs.setString(4, grund);
                    zahl(cs, 5, lauf);
                    cs.execute();
                    return null;
                }, t, k.fassungId());
            } catch (SQLException zweiter) {
                x.addSuppressed(zweiter);
            }
            throw new SQLException(grund, x);
        } finally {
            Abfrage.freigeben(b);
            if (zeit != null) {
                try {
                    Files.deleteIfExists(zeit);
                } catch (IOException ignoriert) {
                    // liegt im Ordner für Dateien auf Zeit
                }
            }
        }
    }

    /**
     * Lagert mehrere Fassungen in einem Lauf um, jede in ihrer eigenen Transaktion. Ein Fehler hält die übrigen
     * nicht auf; {@code abbruch} wird vor jeder Fassung gefragt.
     */
    public static Ergebnis sammle(Abfrage a, String tabelle, List<Kandidat> wen, boolean einlagern, String quelle,
            Consumer<String> melder, BooleanSupplier abbruch) throws SQLException {
        long t0 = System.nanoTime();
        long lauf = a.aufruf("BEGIN ? := mdb_umlagern.lauf; END;", cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.execute();
            return cs.getLong(1);
        });
        List<String> fehler = new ArrayList<>();
        int gut = 0;
        int i = 0;
        for (Kandidat k : wen) {
            if (abbruch != null && abbruch.getAsBoolean()) {
                fehler.add("abgebrochen nach " + i + " von " + wen.size());
                break;
            }
            i++;
            if (melder != null) {
                melder.accept((einlagern ? "Einlagern: " : "Auslagern: ") + i + " von " + wen.size() + " – "
                        + k.kennung() + " „" + k.bezeichnung() + "“");
            }
            try {
                lagere(a, tabelle, k, einlagern, quelle, lauf);
                gut++;
            } catch (SQLException | RuntimeException x) {
                fehler.add(k.kennung() + " „" + k.bezeichnung() + "“: " + Protokoll.kurz(x));
            }
        }
        Protokoll.info("Umlagern, Lauf " + lauf + ": " + gut + " von " + wen.size() + (einlagern ? " eingelagert"
                : " ausgelagert nach " + quelle) + (fehler.isEmpty() ? "" : ", " + fehler.size() + " nicht"));
        return new Ergebnis(gut, fehler, (System.nanoTime() - t0) / 1_000_000L);
    }

    // ------------------------------------------------------------------ Helfer

    private static void text(java.sql.CallableStatement cs, int stelle, String wert) throws SQLException {
        if (wert == null) {
            cs.setNull(stelle, Types.VARCHAR);
        } else {
            cs.setString(stelle, wert);
        }
    }

    /**
     * Warum ein Dateiname nicht taugt; {@code null}, wenn er taugt. Dieselben Regeln prüft die Datenbank noch
     * einmal: ohne Ordneranteil, höchstens 255 Zeichen.
     */
    public static String dateinameFehler(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return "Der Dateiname fehlt.";
        }
        if (n.length() > 255) {
            return "Ein Dateiname hat höchstens 255 Zeichen.";
        }
        if (n.contains("/") || n.contains("\\") || n.contains("..")) {
            return "Ein Dateiname ohne Ordneranteil wird erwartet – ohne /, \\ und ohne zwei Punkte hintereinander.";
        }
        return null;
    }

    private static void zahl(java.sql.CallableStatement cs, int stelle, Long wert) throws SQLException {
        if (wert == null) {
            cs.setNull(stelle, Types.NUMERIC);
        } else {
            cs.setLong(stelle, wert);
        }
    }

    private static void zurueck(Abfrage a, Throwable x) {
        try {
            a.ausfuehren("ROLLBACK");
        } catch (SQLException | RuntimeException zweiter) {
            x.addSuppressed(zweiter);
        }
    }

    private static String name(String tabelle) {
        String t = tabelle == null ? "" : tabelle.trim();
        if (!NAME.matcher(t).matches()) {
            throw new IllegalArgumentException("Kein Name einer Mediatabelle: " + t);
        }
        return t.toUpperCase(Locale.ROOT);
    }
}
