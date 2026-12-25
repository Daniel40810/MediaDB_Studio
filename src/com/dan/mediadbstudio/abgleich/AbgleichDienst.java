package com.dan.mediadbstudio.abgleich;

import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Abfrage;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Der Abgleich zwischen dem Ordner einer Quelle und einer Mediatabelle (Stufe F1). Das Studio sichtet den Ordner
 * und fragt die Adressen ab; was ein Befund ist und was daraus folgt, entscheidet das Paket {@code MDB_ABGLEICH}.
 * Alle Methoden laufen auf dem Faden der Sitzung.
 */
public final class AbgleichDienst {

    public static final String ORDNER = "ORDNER";
    public static final String VERWEISE = "VERWEISE";
    public static final String ADRESSEN = "ADRESSEN";

    public static final String NEU = "NEU";
    public static final String GEAENDERT = "GEAENDERT";
    public static final String FEHLT = "FEHLT";
    public static final String UNVERAENDERT = "UNVERAENDERT";
    public static final String EINGELAGERT = "EINGELAGERT";
    public static final String ZU_TEXT = "ZU_TEXT";
    public static final String HINWEIS = "HINWEIS";

    public static final String TEXT = "TEXT";
    public static final String MEDIEN = "MEDIEN";
    public static final String ADRESSE = "ADRESSE";

    /** So viele Dateien eines Ordners nennt das Studio der Datenbank höchstens. */
    public static final int HOECHSTENS = 20_000;
    /** Gründlich geprüft wird eine Adresse nur bis zu dieser Größe; darüber bleibt es bei der Größe. */
    public static final long ADRESSE_BIS = 256L * 1024 * 1024;

    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,19}");
    private static final Duration WARTEN = Duration.ofSeconds(15);

    private AbgleichDienst() {
    }

    /** Eine Quelle, die einer Mediatabelle zugeordnet ist oder zugeordnet werden kann. */
    public record Quelle(String name, String titel, String art, String pfad, Long letzterAbgleich) {
        public boolean schreibbar() {
            return "SCHREIBEN".equals(art);
        }
    }

    /** Was das Studio im Ordner sieht: eine Datei mit ihrer Größe oder ein Unterordner. */
    public record Datei(String name, long bytes, boolean ordner) {
    }

    /** Ein Lauf des Abgleichs mit seinen Zahlen. */
    public record Lauf(long id, String tabelle, String quelle, String art, boolean gruendlich, Timestamp ende,
            long ms, Integer dateien, int verweise, int unveraendert, int neu, int geaendert, int fehlt, int hinweise) {

        /** In einem Satz, was der Lauf fand. */
        public String text() {
            StringBuilder b = new StringBuilder(ADRESSEN.equals(art) ? "Adressen" : quelle).append(": ");
            if (ORDNER.equals(art)) {
                b.append(dateien == null ? 0 : dateien).append(dateien != null && dateien == 1 ? " Datei" : " Dateien")
                        .append(" im Ordner, ");
            } else if (VERWEISE.equals(art)) {
                b.append("Ordner nicht gesichtet, ");
            }
            b.append(verweise).append(" geprüft – ");
            List<String> t = new ArrayList<>();
            if (neu > 0) {
                t.add(neu + " neu");
            }
            if (geaendert > 0) {
                t.add(geaendert + " geändert");
            }
            if (fehlt > 0) {
                t.add(fehlt + (fehlt == 1 ? " fehlt" : " fehlen"));
            }
            if (hinweise > 0) {
                t.add(hinweise + (hinweise == 1 ? " Hinweis" : " Hinweise"));
            }
            b.append(t.isEmpty() ? "alles unverändert" : String.join(", ", t));
            return b.append(gruendlich ? " · gründlich" : "").append(" · ").append(ms).append(" ms").toString();
        }
    }

    /** Ein Befund des letzten Abgleichs. */
    public record Zeile(long id, long abgleichId, String quelle, String art, String datei, String adresse, String was,
            String befund, Long mediumId, Long fassungId, String kennung, String bezeichnung, Long bytesSoll,
            Long bytesIst, String hinweis) {

        /** Die Datei oder die Adresse. */
        public String name() {
            return datei != null ? datei : adresse;
        }

        public boolean neuerText() {
            return NEU.equals(befund) && TEXT.equals(was);
        }

        public boolean neueDatei() {
            return NEU.equals(befund) && MEDIEN.equals(was);
        }

        public boolean geaenderterText() {
            return GEAENDERT.equals(befund) && TEXT.equals(was);
        }

        public boolean geaenderteDatei() {
            return GEAENDERT.equals(befund) && MEDIEN.equals(was) && fassungId != null;
        }

        /** Ob aus dem Befund etwas folgen kann – nur solche Zeilen lassen sich wählen. */
        public boolean waehlbar() {
            return neuerText() || neueDatei() || geaenderterText() || geaenderteDatei();
        }
    }

    /** Was eine Sammelaktion getan hat. */
    public record Ergebnis(int gut, List<String> fehler, long ms) {
    }

    // ------------------------------------------------------------------ Zuordnung

    /**
     * Die Quellen einer Mediatabelle. Ordnet vorher zu, was ihre Medien schon benutzen, und schließt das ab.
     */
    public static List<Quelle> zugeordnet(Abfrage a, String tabelle) throws SQLException {
        String t = name(tabelle);
        try {
            int neu = a.aufruf("BEGIN ? := mdb_abgleich.aus_bestand(?); END;", cs -> {
                cs.registerOutParameter(1, Types.NUMERIC);
                cs.setString(2, t);
                cs.execute();
                return cs.getInt(1);
            }, t);
            a.ausfuehren("COMMIT");
            if (neu > 0) {
                Protokoll.info("Abgleich: " + t + " – " + neu + " Quellen aus dem Bestand zugeordnet");
            }
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
        return a.liste("SELECT quelle, titel, art, pfad, letzter_abgleich FROM mdb_v_tabelle_quelle WHERE tabelle = ?"
                + " ORDER BY quelle", rs -> new Quelle(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getObject(5) == null ? null : rs.getLong(5)), t);
    }

    /** Alle Quellen des Katalogs. */
    public static List<Quelle> quellen(Abfrage a) throws SQLException {
        return a.liste("SELECT name, titel, art, pfad FROM mdb_v_quelle ORDER BY name", rs -> new Quelle(
                rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), null));
    }

    public static void zuordnen(Abfrage a, String tabelle, String quelle) throws SQLException {
        paar(a, "BEGIN mdb_abgleich.zuordnen(?, ?); END;", tabelle, quelle);
    }

    /** Löst die Zuordnung; die Datenbank weigert sich, solange Medien der Tabelle die Quelle benutzen. */
    public static void loesen(Abfrage a, String tabelle, String quelle) throws SQLException {
        paar(a, "BEGIN mdb_abgleich.loesen(?, ?); END;", tabelle, quelle);
    }

    private static void paar(Abfrage a, String sql, String tabelle, String quelle) throws SQLException {
        try {
            a.aufruf(sql, cs -> {
                cs.setString(1, tabelle);
                cs.setString(2, quelle);
                cs.execute();
                return null;
            }, tabelle, quelle);
            a.ausfuehren("COMMIT");
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
    }

    // ------------------------------------------------------------------ Ordner sichten

    /**
     * Was in einem Ordner liegt: Dateien mit Größe und Unterordner, nach Namen; nur die oberste Ebene.
     *
     * @return {@code null}, wenn es den Ordner von hier aus nicht gibt
     */
    public static List<Datei> sichte(String pfad) throws IOException {
        if (pfad == null || pfad.isBlank()) {
            return null;
        }
        Path ordner;
        try {
            ordner = Path.of(pfad);
        } catch (InvalidPathException x) {
            return null;
        }
        if (!Files.isDirectory(ordner)) {
            return null;
        }
        List<Datei> aus = new ArrayList<>();
        try (DirectoryStream<Path> s = Files.newDirectoryStream(ordner)) {
            for (Path p : s) {
                String n = p.getFileName().toString();
                if (Files.isDirectory(p)) {
                    aus.add(new Datei(n, 0, true));
                } else if (Files.isRegularFile(p)) {
                    aus.add(new Datei(n, Files.size(p), false));
                }
            }
        }
        aus.sort(Comparator.comparing((Datei d) -> d.name().toLowerCase(Locale.ROOT)));
        return aus;
    }

    /**
     * Ob das Studio denselben Ordner sieht wie die Datenbank: Bis zu drei der gesehenen Dateien müssen für die
     * Datenbank da sein und dort dieselbe Größe haben. Ein leerer Ordner gilt als derselbe.
     */
    public static boolean derselbe(Abfrage a, String quelle, List<Datei> gesehen) throws SQLException {
        int geprueft = 0;
        for (Datei d : gesehen) {
            if (d.ordner() || d.name().length() > 255) {
                continue;
            }
            List<Object[]> ist = a.zeilen("SELECT mdb_datei.vorhanden(?, ?), CASE WHEN mdb_datei.vorhanden(?, ?) = 1 THEN"
                    + " mdb_datei.laenge(?, ?) END FROM dual", quelle, d.name(), quelle, d.name(), quelle, d.name());
            Object da = ist.isEmpty() ? null : ist.get(0)[0];
            Object lang = ist.isEmpty() ? null : ist.get(0)[1];
            if (!(da instanceof Number n) || n.intValue() != 1 || !(lang instanceof Number l)
                    || l.longValue() != d.bytes()) {
                return false;
            }
            if (++geprueft == 3) {
                break;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ Lauf

    /**
     * Gleicht eine Quelle mit einer Mediatabelle ab und schließt das ab. Sieht das Studio den Ordner der Quelle
     * und ist es derselbe wie der der Datenbank, nennt es ihr die Dateien (Art ORDNER); sonst prüft die Datenbank
     * nur ihre Verweise (Art VERWEISE).
     */
    public static Lauf abgleichen(Abfrage a, String tabelle, Quelle q, boolean gruendlich, Consumer<String> melder)
            throws SQLException {
        String t = name(tabelle);
        melde(melder, q.name() + ": Ordner sichten …");
        List<Datei> gesehen = null;
        String warum = null;
        try {
            gesehen = sichte(q.pfad());
            if (gesehen == null) {
                warum = "den Ordner " + q.pfad() + " gibt es von hier aus nicht";
            } else if (gesehen.size() > HOECHSTENS) {
                warum = "im Ordner liegen mehr als " + HOECHSTENS + " Dateien";
                gesehen = null;
            } else if (!derselbe(a, q.name(), gesehen)) {
                warum = "das Studio sieht unter " + q.pfad() + " andere Dateien als die Datenbank";
                gesehen = null;
            }
        } catch (IOException | RuntimeException x) {
            warum = "der Ordner " + q.pfad() + " lässt sich nicht lesen – " + Protokoll.kurz(x);
            gesehen = null;
        }
        if (warum != null) {
            Protokoll.warnung("Abgleich " + q.name() + ": " + warum + "; geprüft werden nur die Verweise");
        }
        String art = gesehen == null ? VERWEISE : ORDNER;
        List<Datei> dateien = gesehen;
        try {
            long id = a.aufruf("BEGIN ? := mdb_abgleich.beginnen(?, ?, ?, ?, ?); END;", cs -> {
                cs.registerOutParameter(1, Types.NUMERIC);
                cs.setString(2, t);
                cs.setString(3, q.name());
                cs.setString(4, art);
                cs.setString(5, gruendlich ? "J" : "N");
                cs.setString(6, "Studio");
                cs.execute();
                return cs.getLong(1);
            }, t, q.name(), art, gruendlich ? "J" : "N");
            if (dateien != null) {
                // je Datei ein Aufruf – ohne dass jeder im Protokoll steht
                a.leise(() -> {
                    for (Datei d : dateien) {
                        if (d.name().length() > 255) {
                            continue;
                        }
                        a.aufruf("BEGIN mdb_abgleich.datei(?, ?, ?, ?); END;", cs -> {
                            cs.setLong(1, id);
                            cs.setString(2, d.name());
                            cs.setLong(3, d.bytes());
                            cs.setString(4, d.ordner() ? "J" : "N");
                            cs.execute();
                            return null;
                        }, id, d.name());
                    }
                    return null;
                });
                Protokoll.info("Abgleich " + q.name() + ": " + dateien.size() + " Einträge des Ordners genannt");
            }
            melde(melder, q.name() + ": " + (gruendlich ? "gründlich prüfen (SHA-256 jeder Datei) …" : "prüfen …"));
            a.aufruf("BEGIN mdb_abgleich.auswerten(?); END;", cs -> {
                cs.setLong(1, id);
                cs.execute();
                return null;
            }, id);
            a.ausfuehren("COMMIT");
            return lauf(a, id);
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
    }

    /** Fragt die Adressen einer Mediatabelle ab, meldet die Befunde und schließt das ab. */
    public static Lauf adressen(Abfrage a, String tabelle, boolean gruendlich, Consumer<String> melder)
            throws SQLException {
        String t = name(tabelle);
        List<Object[]> urls = a.zeilen("SELECT fassung_id, url, bytes, sha256 FROM " + t.toLowerCase(Locale.ROOT)
                + "_fassung WHERE speicherart = 'URL' ORDER BY fassung_id");
        try {
            long id = a.aufruf("BEGIN ? := mdb_abgleich.beginnen(?, NULL, 'ADRESSEN', ?, ?); END;", cs -> {
                cs.registerOutParameter(1, Types.NUMERIC);
                cs.setString(2, t);
                cs.setString(3, gruendlich ? "J" : "N");
                cs.setString(4, "Studio");
                cs.execute();
                return cs.getLong(1);
            }, t, gruendlich ? "J" : "N");
            HttpClient http = HttpClient.newBuilder().connectTimeout(WARTEN).followRedirects(
                    HttpClient.Redirect.NORMAL).build();
            int i = 0;
            for (Object[] u : urls) {
                melde(melder, "Adressen: " + (++i) + " von " + urls.size() + " …");
                long fassung = ((Number) u[0]).longValue();
                Long soll = u[2] == null ? null : ((Number) u[2]).longValue();
                Antwort w = frage(http, String.valueOf(u[1]), soll, (String) u[3], gruendlich);
                a.aufruf("BEGIN mdb_abgleich.adresse(?, ?, ?, ?, ?); END;", cs -> {
                    cs.setLong(1, id);
                    cs.setLong(2, fassung);
                    cs.setString(3, w.befund());
                    if (w.bytes() == null) {
                        cs.setNull(4, Types.NUMERIC);
                    } else {
                        cs.setLong(4, w.bytes());
                    }
                    cs.setString(5, w.hinweis());
                    cs.execute();
                    return null;
                }, id, fassung, w.befund());
            }
            a.aufruf("BEGIN mdb_abgleich.beenden(?); END;", cs -> {
                cs.setLong(1, id);
                cs.execute();
                return null;
            }, id);
            a.ausfuehren("COMMIT");
            return lauf(a, id);
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
    }

    /** Was eine Adresse geantwortet hat. */
    record Antwort(String befund, Long bytes, String hinweis) {
    }

    /**
     * Fragt eine Adresse ab: erst nur den Kopf; gründlich – oder wenn der Kopf keine Größe nennt – den Inhalt.
     */
    static Antwort frage(HttpClient http, String url, Long bytesSoll, String shaSoll, boolean gruendlich) {
        try {
            URI u = URI.create(url.trim());
            Long laenge = null;
            HttpResponse<Void> kopf = http.send(HttpRequest.newBuilder(u).timeout(WARTEN).method("HEAD",
                    HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
            int status = kopf.statusCode();
            if (status >= 200 && status < 300) {
                long l = kopf.headers().firstValueAsLong("Content-Length").orElse(-1);
                laenge = l >= 0 ? l : null;
            }
            String sha = null;
            // manche Server kennen HEAD nicht oder nennen keine Größe: dann holt GET den Inhalt
            boolean holen = status == 405 || status == 501 || (status >= 200 && status < 300
                    && (gruendlich || laenge == null) && (laenge == null || laenge <= ADRESSE_BIS));
            if (holen) {
                HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(u).timeout(WARTEN).GET().build(),
                        HttpResponse.BodyHandlers.ofInputStream());
                status = r.statusCode();
                try (InputStream in = r.body()) {
                    if (status >= 200 && status < 300) {
                        MessageDigest md = MessageDigest.getInstance("SHA-256");
                        byte[] puffer = new byte[1 << 16];
                        long n = 0;
                        for (int k; (k = in.read(puffer)) > 0;) {
                            md.update(puffer, 0, k);
                            n += k;
                        }
                        laenge = n;
                        sha = HexFormat.of().formatHex(md.digest());
                    }
                }
            }
            if (status == 404 || status == 410) {
                return new Antwort(FEHLT, null, "Die Adresse antwortet mit " + status + " – dort liegt nichts mehr.");
            }
            if (status < 200 || status >= 300) {
                return new Antwort(HINWEIS, null, "Die Adresse antwortet mit " + status + ".");
            }
            if (bytesSoll != null && laenge != null && !bytesSoll.equals(laenge)) {
                return new Antwort(GEAENDERT, laenge, "Hinter der Adresse liegen " + laenge + " Byte, die Fassung nennt "
                        + bytesSoll + ".");
            }
            if (sha != null && shaSoll != null && gruendlich && !sha.equalsIgnoreCase(shaSoll)) {
                return new Antwort(GEAENDERT, laenge, "Gleiche Größe, anderer Inhalt (SHA-256).");
            }
            return new Antwort(UNVERAENDERT, laenge, bytesSoll == null ? "Antwortet; die Fassung nennt keine Größe"
                    + " zum Vergleichen." : sha != null && shaSoll != null && gruendlich ? "Antwortet; Größe und"
                    + " SHA-256 stimmen." : "Antwortet; die Größe stimmt.");
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            return new Antwort(HINWEIS, null, "Abgebrochen.");
        } catch (IOException | RuntimeException | java.security.NoSuchAlgorithmException x) {
            return new Antwort(FEHLT, null, "Die Adresse antwortet nicht – " + Protokoll.kurz(x));
        }
    }

    // ------------------------------------------------------------------ lesen

    private static final String LAUF = "SELECT abgleich_id, tabelle, quelle, art, gruendlich, ende, dauer_ms, dateien,"
            + " verweise, unveraendert, neu, geaendert, fehlt, hinweise FROM mdb_v_abgleich";

    private static Lauf lauf(java.sql.ResultSet rs) throws SQLException {
        return new Lauf(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), "J".equals(rs.getString(5)),
                rs.getTimestamp(6), rs.getLong(7), rs.getObject(8) == null ? null : rs.getInt(8), rs.getInt(9),
                rs.getInt(10), rs.getInt(11), rs.getInt(12), rs.getInt(13), rs.getInt(14));
    }

    public static Lauf lauf(Abfrage a, long id) throws SQLException {
        return a.erste(LAUF + " WHERE abgleich_id = ?", AbgleichDienst::lauf, id);
    }

    /** Je Quelle der jüngste fertige Lauf, dazu der jüngste zu den Adressen. */
    public static List<Lauf> letzte(Abfrage a, String tabelle) throws SQLException {
        return a.liste(LAUF + " WHERE tabelle = ? AND letzter = 'J' ORDER BY CASE WHEN art = 'ADRESSEN' THEN 1 ELSE 0"
                + " END, quelle", AbgleichDienst::lauf, name(tabelle));
    }

    /** Die Befunde der letzten Läufe einer Mediatabelle: erst was fehlt, dann geändert, neu, Hinweise, der Rest. */
    public static List<Zeile> zeilen(Abfrage a, String tabelle) throws SQLException {
        return a.liste("SELECT zeile_id, abgleich_id, quelle, art, datei, adresse, was, befund, medium_id, fassung_id,"
                + " kennung, bezeichnung, bytes_soll, bytes_ist, hinweis FROM mdb_v_abgleich_zeile WHERE tabelle = ?"
                + " ORDER BY DECODE(befund, 'FEHLT', 1, 'GEAENDERT', 2, 'NEU', 3, 'ZU_TEXT', 4, 'HINWEIS', 5,"
                + " 'EINGELAGERT', 6, 7), quelle NULLS LAST, UPPER(NVL(datei, adresse)), zeile_id", rs -> new Zeile(
                rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                rs.getString(7), rs.getString(8), lang(rs, 9), lang(rs, 10), rs.getString(11), rs.getString(12),
                lang(rs, 13), lang(rs, 14), rs.getString(15)), name(tabelle));
    }

    private static Long lang(java.sql.ResultSet rs, int i) throws SQLException {
        long l = rs.getLong(i);
        return rs.wasNull() ? null : l;
    }

    // ------------------------------------------------------------------ Folgen

    /**
     * Lädt Textdateien über den Lader – neue und geänderte gleichermaßen – in einem Ladelauf. Der Lader schließt
     * nach jeder Datei ab; ein Fehler in einer Datei hält die übrigen nicht auf.
     */
    public static Ergebnis ladeTexte(Abfrage a, String tabelle, List<Zeile> zeilen, Consumer<String> melder)
            throws SQLException {
        String t = name(tabelle);
        long t0 = System.nanoTime();
        long lauf = a.aufruf("BEGIN ? := mdb_laden.lauf_beginnen(?, ?); END;", cs -> {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, t);
            cs.setString(3, "Abgleich: " + zeilen.size() + (zeilen.size() == 1 ? " Textdatei" : " Textdateien"));
            cs.execute();
            return cs.getLong(1);
        }, t);
        int i = 0;
        for (Zeile z : zeilen) {
            melde(melder, "Laden: " + (++i) + " von " + zeilen.size() + " – " + z.datei());
            a.aufruf("BEGIN mdb_laden.lade(?, ?, ?); END;", cs -> {
                cs.setLong(1, lauf);
                cs.setString(2, z.quelle());
                cs.setString(3, z.datei());
                cs.execute();
                return null;
            }, lauf, z.quelle(), z.datei());
        }
        a.aufruf("BEGIN mdb_laden.lauf_beenden(?); END;", cs -> {
            cs.setLong(1, lauf);
            cs.execute();
            return null;
        }, lauf);
        List<String> fehler = a.liste("SELECT quelle || '/' || datei || ': ' || meldung FROM mdb_ladezeile WHERE lauf_id"
                + " = ? AND ergebnis = 'FEHLER' ORDER BY zeile_id", rs -> rs.getString(1), lauf);
        return new Ergebnis(zeilen.size() - fehler.size(), fehler, (System.nanoTime() - t0) / 1_000_000L);
    }

    /** Legt zu jeder neuen Mediendatei ein Medium mit einem Verweis an; jede für sich abgeschlossen. */
    public static Ergebnis legeAn(Abfrage a, String tabelle, List<Zeile> zeilen, Consumer<String> melder) {
        String t = name(tabelle);
        return jede(a, zeilen, melder, "Anlegen", z -> a.aufruf("BEGIN ? := mdb_abgleich.medium_aus_datei(?, ?, ?);"
                + " END;", cs -> {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setString(2, t);
                    cs.setString(3, z.quelle());
                    cs.setString(4, z.datei());
                    cs.execute();
                    return cs.getLong(1);
                }, t, z.quelle(), z.datei()));
    }

    /** Liest Größe, SHA-256 und Eigenschaften geänderter Verweise neu; jeder für sich abgeschlossen. */
    public static Ergebnis frischeAuf(Abfrage a, String tabelle, List<Zeile> zeilen, Consumer<String> melder) {
        String t = name(tabelle);
        return jede(a, zeilen, melder, "Auffrischen", z -> a.aufruf("BEGIN mdb_abgleich.fassung_auffrischen(?, ?);"
                + " END;", cs -> {
                    cs.setString(1, t);
                    cs.setLong(2, z.fassungId());
                    cs.execute();
                    return null;
                }, t, z.fassungId()));
    }

    private interface Schritt {
        Object tun(Zeile z) throws SQLException;
    }

    private static Ergebnis jede(Abfrage a, List<Zeile> zeilen, Consumer<String> melder, String was, Schritt s) {
        long t0 = System.nanoTime();
        List<String> fehler = new ArrayList<>();
        int i = 0;
        for (Zeile z : zeilen) {
            melde(melder, was + ": " + (++i) + " von " + zeilen.size() + " – " + z.datei());
            try {
                s.tun(z);
                a.ausfuehren("COMMIT");
            } catch (SQLException | RuntimeException x) {
                zurueck(a, x);
                fehler.add(z.quelle() + "/" + z.datei() + ": " + Protokoll.kurz(x));
            }
        }
        return new Ergebnis(zeilen.size() - fehler.size(), fehler, (System.nanoTime() - t0) / 1_000_000L);
    }

    // ------------------------------------------------------------------ Helfer

    private static void melde(Consumer<String> melder, String text) {
        if (melder != null) {
            melder.accept(text);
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
