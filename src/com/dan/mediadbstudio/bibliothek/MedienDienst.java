package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.verbindung.Abfrage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Blob;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Die schreibende Datenschicht der Bibliothek, Teilstufe C2: Medien und
 * Fassungen anlegen, ändern, löschen – ausschließlich über das Paket
 * {@code MDB_MEDIEN} (Entscheidung 2 zu Stufe C). Das Studio schreibt in keine
 * Tabelle selbst.
 *
 * <p>Jede Methode ist ein Vorgang: Sie endet mit COMMIT oder, wenn etwas
 * scheitert oder abgebrochen wird, mit ROLLBACK. Alle laufen auf dem Faden der
 * Sitzung.</p>
 */
public final class MedienDienst {

    /** Ab dieser Größe fragt das Studio vor dem Einlagern nach (Entscheidung 8). */
    public static final long RUECKFRAGE_AB = 100L * 1024 * 1024;

    /** Die Arten eines Mediums, wie die Datenbank sie kennt. */
    public static final String[] ARTEN = {"BILD", "TON", "FILM", "DOKUMENT", "SONSTIGES"};

    /** Wie der Inhalt einer Fassung in die Datenbank kommt. */
    public enum Weg {
        EINLAGERN("Datei einlagern", "BLOB"), VERWEIS("Datei verweisen", "BFILE"), ADRESSE("Adresse", "URL"),
        OHNE("Ohne Inhalt", null);

        public final String titel;
        public final String speicherart;

        Weg(String titel, String speicherart) {
            this.titel = titel;
            this.speicherart = speicherart;
        }
    }

    /**
     * Der feste Kern eines Mediums.
     *
     * @param art {@code null}: beim Anlegen nach der Datei bestimmen, beim Ändern lassen
     */
    public record Kern(String kennung, String titel, String art, String schlagworte, String sprache, Long dauerMs) {
    }

    /**
     * Der Inhalt einer neuen Fassung.
     *
     * @param datei     die Datei auf diesem Rechner ({@link Weg#EINLAGERN})
     * @param quelle    die Quelle ({@link Weg#VERWEIS})
     * @param dateiname die Datei in der Quelle ({@link Weg#VERWEIS})
     * @param url       die Adresse ({@link Weg#ADRESSE})
     */
    public record Inhalt(Weg weg, String bezeichnung, File datei, String quelle, String dateiname, String url) {

        public static Inhalt einlagern(String bezeichnung, File datei) {
            return new Inhalt(Weg.EINLAGERN, bezeichnung, datei, null, null, null);
        }

        public static Inhalt verweis(String bezeichnung, String quelle, String dateiname) {
            return new Inhalt(Weg.VERWEIS, bezeichnung, null, quelle, dateiname, null);
        }

        public static Inhalt adresse(String bezeichnung, String url) {
            return new Inhalt(Weg.ADRESSE, bezeichnung, null, null, null, url);
        }

        public static Inhalt ohne() {
            return new Inhalt(Weg.OHNE, null, null, null, null, null);
        }

        /** Der Name, nach dem sich Art und Typ richten. */
        public String name() {
            switch (weg) {
                case EINLAGERN:
                    return datei == null ? null : datei.getName();
                case VERWEIS:
                    return dateiname;
                case ADRESSE:
                    return url;
                default:
                    return null;
            }
        }
    }

    /** Eine Quelle für die Dialoge. */
    public record Quelle(String name, String titel, String art, String pfad) {

        public boolean schreibbar() {
            return "SCHREIBEN".equals(art);
        }
    }

    private MedienDienst() {
    }

    // ------------------------------------------------------------------ lesen für die Dialoge

    /** Die eingetragenen Quellen mit ihrem Ordner. */
    public static List<Quelle> quellen(Abfrage a) throws SQLException {
        List<Quelle> l = new ArrayList<>();
        for (Object[] z : a.zeilen("SELECT name, titel, art, pfad FROM mdb_v_quelle ORDER BY name")) {
            l.add(new Quelle(text(z[0]), text(z[1]), text(z[2]), text(z[3])));
        }
        return l;
    }

    // ------------------------------------------------------------------ Medien

    /**
     * Legt ein Medium an, mit den Werten seiner eigenen Spalten und – wenn gewünscht – seiner ersten Fassung, die
     * damit die Hauptfassung ist. Ein Vorgang: Scheitert die Fassung, gibt es auch das Medium nicht.
     *
     * @param werte  eigene Spalten nach ihrem Namen, als Text
     * @param melder Fortschritt beim Einlagern oder {@code null}
     * @return der Schlüssel des neuen Mediums
     */
    public static long anlegen(Abfrage a, String tabelle, Kern k, Map<String, String> werte, Inhalt erste,
            Abfrage.Fortschritt melder) throws SQLException, IOException {
        return vorgang(a, () -> {
            String art = k.art();
            if (art == null && erste != null && erste.name() != null) {
                art = a.text("SELECT mdb_laden.art(?) FROM dual", erste.name());
            }
            merke(a, werte);
            String gewaehlt = art;
            long id = a.aufruf("BEGIN ? := mdb_medien.anlegen(?, ?, ?, ?, ?, ?, ?); END;", cs -> {
                cs.registerOutParameter(1, Types.NUMERIC);
                cs.setString(2, tabelle);
                cs.setString(3, k.kennung());
                cs.setString(4, k.titel());
                cs.setString(5, gewaehlt);
                cs.setString(6, k.schlagworte());
                cs.setString(7, k.sprache());
                if (k.dauerMs() == null) {
                    cs.setNull(8, Types.NUMERIC);
                } else {
                    cs.setLong(8, k.dauerMs());
                }
                cs.execute();
                return cs.getLong(1);
            }, tabelle, k.kennung(), k.titel(), gewaehlt, k.schlagworte(), k.sprache(), k.dauerMs());
            if (erste != null && erste.weg() != Weg.OHNE) {
                neueFassung(a, tabelle, id, erste, melder);
            }
            return id;
        });
    }

    /** Setzt den Kern und die genannten eigenen Spalten; ein leerer Wert leert die Spalte. */
    public static void aendern(Abfrage a, String tabelle, long id, Kern k, Map<String, String> werte)
            throws SQLException, IOException {
        vorgang(a, () -> {
            merke(a, werte);
            a.ausfuehren("BEGIN mdb_medien.aendern(?, ?, ?, ?, ?, ?, ?, ?); END;", tabelle, id, k.kennung(), k.titel(),
                    k.art(), k.schlagworte(), k.sprache(), k.dauerMs());
            return null;
        });
    }

    /** Löscht ein Medium mit seinen Fassungen und Marken. Dateien bleiben. */
    public static void loeschen(Abfrage a, String tabelle, long id) throws SQLException, IOException {
        vorgang(a, () -> {
            a.ausfuehren("BEGIN mdb_medien.loeschen(?, ?); END;", tabelle, id);
            return null;
        });
    }

    // ------------------------------------------------------------------ Fassungen

    /** Fügt einem Medium eine Fassung hinzu und nennt ihren Schlüssel. */
    public static long fassung(Abfrage a, String tabelle, long mediumId, Inhalt i, Abfrage.Fortschritt melder)
            throws SQLException, IOException {
        return vorgang(a, () -> neueFassung(a, tabelle, mediumId, i, melder));
    }

    public static void fassungAendern(Abfrage a, String tabelle, long fassungId, String bezeichnung)
            throws SQLException, IOException {
        vorgang(a, () -> {
            a.ausfuehren("BEGIN mdb_medien.fassung_aendern(?, ?, ?); END;", tabelle, fassungId, bezeichnung);
            return null;
        });
    }

    public static void fassungHaupt(Abfrage a, String tabelle, long fassungId) throws SQLException, IOException {
        vorgang(a, () -> {
            a.ausfuehren("BEGIN mdb_medien.fassung_haupt(?, ?); END;", tabelle, fassungId);
            return null;
        });
    }

    public static void fassungEntfernen(Abfrage a, String tabelle, long fassungId) throws SQLException, IOException {
        vorgang(a, () -> {
            a.ausfuehren("BEGIN mdb_medien.fassung_entfernen(?, ?); END;", tabelle, fassungId);
            return null;
        });
    }

    // ------------------------------------------------------------------ Textdatei (seit C3)

    /** Der Text, der zu einem Medium ohne Textdatei passt: Kopfzeilen aus Kern und eigenen Spalten. */
    public static String textVorschlag(Abfrage a, String tabelle, long mediumId) throws SQLException {
        return a.text("SELECT mdb_medien.text_vorschlag(?, ?) FROM dual", tabelle, mediumId);
    }

    /** Gibt einem Medium ohne Textdatei eine in der Quelle MEDIEN und nennt ihren Namen. */
    public static String textAnlegen(Abfrage a, String tabelle, long mediumId, String text)
            throws SQLException, IOException {
        return vorgang(a, () -> mitText(a, "BEGIN ? := mdb_medien.text_anlegen(?, ?, ?); END;", tabelle, mediumId, text));
    }

    /** Ersetzt die Textdatei eines Mediums und lädt es daraus neu; nennt das Ergebnis des Laders. */
    public static String textSpeichern(Abfrage a, String tabelle, long mediumId, String text)
            throws SQLException, IOException {
        return vorgang(a, () -> mitText(a, "BEGIN ? := mdb_medien.text_speichern(?, ?, ?); END;", tabelle, mediumId,
                text));
    }

    /**
     * Legt von der Textdatei eine Kopie an und hängt das Medium um (Entscheidung 12).
     *
     * @param quelle die Quelle zum Schreiben, {@code null} für MEDIEN
     * @param datei  der Name der Kopie, {@code null} für den des Originals
     * @return der Name der Kopie
     */
    public static String textKopieren(Abfrage a, String tabelle, long mediumId, String quelle, String datei)
            throws SQLException, IOException {
        return vorgang(a, () -> a.aufruf("BEGIN ? := mdb_medien.text_kopieren(?, ?, NVL(?, 'MEDIEN'), ?); END;", cs -> {
            cs.registerOutParameter(1, Types.VARCHAR);
            cs.setString(2, tabelle);
            cs.setLong(3, mediumId);
            cs.setString(4, quelle);
            cs.setString(5, datei);
            cs.execute();
            return cs.getString(1);
        }, tabelle, mediumId, quelle, datei));
    }

    /** Ein Aufruf mit einem Text als CLOB: kurze Texte als Zeichenkette, lange als Strom. */
    /** Bis zu dieser Länge wird ein Text als Zeichenkette gebunden, darüber als CLOB. */
    private static final int ALS_ZEICHENKETTE = 4000;

    private static String mitText(Abfrage a, String sql, String tabelle, long mediumId, String text)
            throws SQLException {
        return a.aufruf(sql, cs -> {
            cs.registerOutParameter(1, Types.VARCHAR);
            cs.setString(2, tabelle);
            cs.setLong(3, mediumId);
            if (text == null || text.length() <= ALS_ZEICHENKETTE) {
                cs.setString(4, text);
                cs.execute();
                return cs.getString(1);
            }
            // ein langer Text geht als CLOB hinüber – unabhängig davon, wie viele Bytes seine Zeichen brauchen
            java.sql.Clob c = a.verbindung().createClob();
            try {
                c.setString(1, text);
                cs.setClob(4, c);
                cs.execute();
                return cs.getString(1);
            } finally {
                try {
                    c.free();
                } catch (SQLException ignoriert) {
                    // die Sitzung räumt ihn sonst selbst ab
                }
            }
        }, tabelle, mediumId, text == null ? null : text.length() + " Zeichen");
    }

    // ------------------------------------------------------------------ Bausteine

    private interface Arbeit<T> {
        T tun() throws SQLException, IOException;
    }

    /** Führt {@code arbeit} aus und schließt mit COMMIT – oder mit ROLLBACK, wenn sie scheitert oder abbricht. */
    private static <T> T vorgang(Abfrage a, Arbeit<T> arbeit) throws SQLException, IOException {
        try {
            T t = arbeit.tun();
            a.ausfuehren("COMMIT");
            return t;
        } catch (SQLException | IOException | RuntimeException x) {
            try {
                a.ausfuehren("ROLLBACK");
            } catch (SQLException | RuntimeException zweiter) {
                x.addSuppressed(zweiter);
            }
            throw x;
        }
    }

    /** Merkt die Werte eigener Spalten für das nächste Anlegen oder Ändern vor; verwirft erst, was noch da ist. */
    private static void merke(Abfrage a, Map<String, String> werte) throws SQLException {
        a.ausfuehren("BEGIN mdb_medien.werte_verwerfen; END;");
        if (werte != null) {
            for (Map.Entry<String, String> w : werte.entrySet()) {
                a.ausfuehren("BEGIN mdb_medien.wert(?, ?); END;", w.getKey(), w.getValue());
            }
        }
    }

    private static long neueFassung(Abfrage a, String tabelle, long mediumId, Inhalt i, Abfrage.Fortschritt melder)
            throws SQLException, IOException {
        switch (i.weg()) {
            case VERWEIS:
                return a.aufruf("BEGIN ? := mdb_medien.fassung_verweis(?, ?, ?, ?, ?); END;", cs -> {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setString(2, tabelle);
                    cs.setLong(3, mediumId);
                    cs.setString(4, i.bezeichnung());
                    cs.setString(5, i.quelle());
                    cs.setString(6, i.dateiname());
                    cs.execute();
                    return cs.getLong(1);
                }, tabelle, mediumId, i.bezeichnung(), i.quelle(), i.dateiname());
            case ADRESSE:
                return a.aufruf("BEGIN ? := mdb_medien.fassung_adresse(?, ?, ?, ?); END;", cs -> {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setString(2, tabelle);
                    cs.setLong(3, mediumId);
                    cs.setString(4, i.bezeichnung());
                    cs.setString(5, i.url());
                    cs.execute();
                    return cs.getLong(1);
                }, tabelle, mediumId, i.bezeichnung(), i.url());
            case EINLAGERN:
                File datei = i.datei();
                if (datei == null || !datei.isFile()) {
                    throw new IOException("Die Datei gibt es nicht: " + datei);
                }
                if (datei.length() == 0) {
                    throw new IOException("Die Datei " + datei.getName() + " ist leer – es gibt nichts einzulagern.");
                }
                Blob blob;
                try (InputStream in = new FileInputStream(datei)) {
                    blob = a.hochladen(in, datei.length(), melder, datei.getName());
                }
                try {
                    return a.aufruf("BEGIN ? := mdb_medien.fassung_inhalt(?, ?, ?, ?, ?); END;", cs -> {
                        cs.registerOutParameter(1, Types.NUMERIC);
                        cs.setString(2, tabelle);
                        cs.setLong(3, mediumId);
                        cs.setString(4, i.bezeichnung());
                        cs.setString(5, datei.getName());
                        cs.setBlob(6, blob);
                        cs.execute();
                        return cs.getLong(1);
                    }, tabelle, mediumId, i.bezeichnung(), datei.getName(), groesse(datei.length()));
                } finally {
                    Abfrage.freigeben(blob);
                }
            default:
                throw new IllegalArgumentException("Ohne Inhalt gibt es keine Fassung.");
        }
    }

    // ------------------------------------------------------------------ Hilfen (auch für Formular und Prüfklassen)

    /** Bytes lesbar: „132,7 MB“. */
    public static String groesse(long b) {
        if (b < 1024) {
            return b + " Byte";
        }
        double kb = b / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.GERMANY, "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        return mb < 1024 ? String.format(Locale.GERMANY, "%.1f MB", mb) : String.format(Locale.GERMANY, "%.2f GB",
                mb / 1024.0);
    }

    /**
     * Liest eine Dauer: „1:12“, „1:02:03“, „72“ oder „72,3“ (Sekunden).
     *
     * @return Millisekunden, {@code null} für leer
     * @throws IllegalArgumentException wenn der Text keine Dauer ist
     */
    public static Long dauerMs(String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            String[] teile = t.split(":");
            if (teile.length > 3) {
                throw new NumberFormatException();
            }
            double sekunden = 0;
            for (int i = 0; i < teile.length; i++) {
                boolean letzter = i == teile.length - 1;
                double w = letzter ? Double.parseDouble(teile[i].trim().replace(',', '.'))
                        : Integer.parseInt(teile[i].trim());
                if (w < 0 || (i > 0 && w >= 60)) {
                    throw new NumberFormatException();
                }
                sekunden = sekunden * 60 + w;
            }
            return Math.round(sekunden * 1000);
        } catch (NumberFormatException x) {
            throw new IllegalArgumentException("Die Dauer schreibt sich 1:12, 1:02:03 oder in Sekunden, nicht „" + t
                    + "“.");
        }
    }

    /** Vorschlag für die Kennung aus einem Dateinamen: ohne Endung, höchstens 60 Zeichen. */
    public static String kennungAus(String dateiname) {
        String n = dateiname == null ? "" : dateiname.trim();
        int schraeg = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        n = n.substring(schraeg + 1);
        int frage = n.indexOf('?');
        if (frage >= 0) {
            n = n.substring(0, frage);
        }
        int punkt = n.lastIndexOf('.');
        if (punkt > 0) {
            n = n.substring(0, punkt);
        }
        return n.length() > 60 ? n.substring(0, 60) : n;
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }
}
