package com.dan.mediadbstudio.eigenschaften;

import com.dan.mediadbstudio.betrachter.Inhaltsdienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.Abfrage;
import com.dan.ordx.Ergebnis;
import com.dan.ordx.Optionen;
import com.dan.ordx.Ordx;
import com.dan.ordx.quelle.ByteQuelle;
import java.io.IOException;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Liest die Eigenschaften von Fassungen und legt sie ab (Stufe E3, Entscheidungen 12 und 13).
 *
 * <p>Zwei Wege, ein Ergebnis: Eingelagerte und verwiesene Fassungen liest die Datenbank über ORDX
 * ({@code mdb_eigenschaften.lies}). Was sie nicht lesen kann – Adressen, und alles, wenn es ORDX dort nicht gibt –,
 * holt das Studio und liest es mit derselben Engine; abgelegt wird über {@code mdb_eigenschaften.ablegen}. Beide
 * lesen mit {@link #OPTIONEN}.</p>
 *
 * <p>Das Studio holt eine Datei dafür ganz in den Speicher, bis {@link #LESEN_BIS}. Ist sie größer oder nicht zu
 * erreichen, steht das als Grund an der Fassung – wie bei einem Format, das ORDX nicht kennt.</p>
 */
public final class EigenschaftenDienst {

    /** So tief wird gelesen – wie {@code mdb_eigenschaften.c_optionen}. */
    public static final String OPTIONEN = "tiefe=struktur";

    /** Bis zu dieser Größe holt das Studio eine Datei, um sie zu lesen. */
    public static final long LESEN_BIS = Inhaltsdienst.ANSEHEN_BIS;

    /** ORDX hat die Datei erkannt. */
    public static final String GELESEN = "GELESEN";
    /** ORDX kennt das Format nicht oder kam nicht an die Datei; der Grund steht an der Fassung. */
    public static final String NICHT_LESBAR = "NICHT_LESBAR";
    /** Die Datenbank liest keine Adressen. */
    public static final String ADRESSE = "ADRESSE";
    /** Die Datenbank erreicht ORDX nicht. */
    public static final String OHNE_ORDX = "OHNE_ORDX";

    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,29}");

    /**
     * Was ein Lauf von {@link #nachlesen} getan hat.
     *
     * @param inDatenbank  so viele hat ORDX in der Datenbank erkannt
     * @param imStudio     so viele das Studio
     * @param nichtLesbar  so viele ließen sich nicht lesen; der Grund steht an der Fassung
     */
    public record Lauf(int inDatenbank, int imStudio, int nichtLesbar, long ms) {

        public int gelesen() {
            return inDatenbank + imStudio;
        }

        public String text() {
            if (gelesen() + nichtLesbar == 0) {
                return "Es gab nichts nachzulesen: Jede Fassung hat ihre Eigenschaften.";
            }
            return gelesen() + (gelesen() == 1 ? " Fassung gelesen" : " Fassungen gelesen") + " (" + inDatenbank
                    + " von ORDX in der Datenbank, " + imStudio + " vom Studio)" + (nichtLesbar == 0 ? "" : ", "
                    + nichtLesbar + " nicht lesbar") + " · " + ms + " ms";
        }
    }

    /** Hört beim Nachlesen im Studio mit. */
    public interface Melder {
        void melde(int erledigt, int gesamt, String was);
    }

    private EigenschaftenDienst() {
    }

    /** Die Version von ORDX in der Datenbank; {@code null}, wenn MEDIADB es nicht erreicht. */
    public static String ordx(Abfrage a) throws SQLException {
        return a.aufruf("BEGIN ? := mdb_eigenschaften.ordx; END;", cs -> {
            cs.registerOutParameter(1, Types.VARCHAR);
            cs.execute();
            return cs.getString(1);
        });
    }

    /**
     * Lässt die Datenbank eine Fassung lesen. Schließt nicht ab.
     *
     * @return {@link #GELESEN}, {@link #NICHT_LESBAR}, {@link #ADRESSE} oder {@link #OHNE_ORDX}
     */
    public static String liesInDatenbank(Abfrage a, String tabelle, long fassungId) throws SQLException {
        return a.aufruf("BEGIN ? := mdb_eigenschaften.lies(?, ?); END;", cs -> {
            cs.registerOutParameter(1, Types.VARCHAR);
            cs.setString(2, tabelle);
            cs.setLong(3, fassungId);
            cs.execute();
            return cs.getString(1);
        }, tabelle, fassungId);
    }

    /**
     * Holt eine Fassung ins Studio, liest sie mit der Engine und legt das Ergebnis ab. Schließt nicht ab.
     *
     * @return {@link #GELESEN} oder {@link #NICHT_LESBAR}
     */
    public static String liesImStudio(Abfrage a, String tabelle, Fassung f) throws SQLException {
        String json;
        try {
            Inhaltsdienst.Inhalt i = "URL".equals(f.speicherart()) ? Inhaltsdienst.vonAdresse(f, LESEN_BIS, null, null)
                    : Inhaltsdienst.lesen(a, tabelle, f, LESEN_BIS, null);
            if (i == null) {
                json = fehler("Die Fassung hat keinen Inhalt mehr.");
            } else if (i.zuGross() || i.daten() == null) {
                json = fehler("Mit " + MedienDienst.groesse(i.bytes()) + " ist die Datei zu groß, um im Studio gelesen"
                        + " zu werden (bis " + MedienDienst.groesse(LESEN_BIS) + ").");
            } else {
                json = analysiere(i.daten(), Inhaltsdienst.name(f));
            }
        } catch (IOException x) {
            json = fehler("Die Adresse ließ sich nicht abrufen: " + Protokoll.kurz(x));
        }
        a.ausfuehren("BEGIN mdb_eigenschaften.ablegen(?, ?, ?); END;", tabelle, f.id(), json);
        return Eigenschaften.aus(json).ok() ? GELESEN : NICHT_LESBAR;
    }

    /**
     * Liest eine Fassung neu, auf dem Weg, der für sie geht: erst die Datenbank, sonst das Studio. Schließt mit
     * COMMIT ab.
     *
     * @return {@link #GELESEN} oder {@link #NICHT_LESBAR}; {@code null}, wenn es die Fassung nicht mehr gibt
     */
    public static String lies(Abfrage a, String tabelle, long fassungId) throws SQLException {
        try {
            String e = liesInDatenbank(a, tabelle, fassungId);
            if (ADRESSE.equals(e) || OHNE_ORDX.equals(e)) {
                Fassung f = BibliothekDienst.fassung(a, tabelle, fassungId);
                e = f == null ? null : liesImStudio(a, tabelle, f);
            }
            a.ausfuehren("COMMIT");
            return e;
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
    }

    /** Die Fassungen eines Mediums, an denen nichts Brauchbares steht: ihre Nummern. */
    public static List<Long> offene(Abfrage a, String tabelle, long mediumId) throws SQLException {
        return a.liste("SELECT fassung_id FROM " + name(tabelle) + "_fassung WHERE medium_id = ? AND (eigenschaften IS"
                + " NULL OR NVL(JSON_VALUE(eigenschaften, '$.status'), '-') NOT IN ('OK', 'WARNUNG')) ORDER BY fassung_id",
                rs -> rs.getLong(1), mediumId);
    }

    /**
     * Liest, was einem Medium noch fehlt – nach dem Anlegen einer Fassung: Eingelagertes und Verwiesenes hat die
     * Datenbank dabei schon gelesen, eine Adresse liest jetzt das Studio. Wirft nicht; schließt mit COMMIT ab.
     *
     * @return so viele Fassungen hat es gelesen
     */
    public static int ergaenze(Abfrage a, String tabelle, long mediumId) {
        int n = 0;
        try {
            for (long id : offene(a, tabelle, mediumId)) {
                if (lies(a, tabelle, id) != null) {
                    n++;
                }
            }
        } catch (SQLException | RuntimeException x) {
            Protokoll.info("Eigenschaften: nach dem Speichern nicht gelesen – " + Protokoll.kurz(x));
        }
        return n;
    }

    /**
     * Holt für eine Mediatabelle nach, was fehlt oder nicht lesbar war: erst die Datenbank mit ORDX, dann das Studio
     * für das, was ihr bleibt. Schließt nach der Datenbank und nach jeder Fassung im Studio ab.
     *
     * @param alle   jede Fassung neu lesen, nicht nur die ohne brauchbare Eigenschaften
     * @param melder hört beim Teil im Studio mit; darf {@code null} sein
     */
    public static Lauf nachlesen(Abfrage a, String tabelle, boolean alle, Melder melder) throws SQLException {
        long t0 = System.nanoTime();
        String t = name(tabelle);
        int[] zahlen;
        try {
            zahlen = a.aufruf("BEGIN mdb_eigenschaften.nachlesen(?, ?, ?, ?, ?); END;", cs -> {
                cs.setString(1, tabelle);
                cs.setString(2, alle ? "J" : "N");
                cs.registerOutParameter(3, Types.NUMERIC);
                cs.registerOutParameter(4, Types.NUMERIC);
                cs.registerOutParameter(5, Types.NUMERIC);
                cs.execute();
                return new int[] {cs.getInt(3), cs.getInt(4), cs.getInt(5)};
            }, tabelle, alle ? "J" : "N");
            a.ausfuehren("COMMIT");
        } catch (SQLException | RuntimeException x) {
            zurueck(a, x);
            throw x;
        }
        int imStudio = 0;
        int nicht = zahlen[1];
        if (zahlen[2] > 0) {
            // was der Datenbank bleibt: Adressen – und alles, wenn sie ORDX nicht erreicht
            boolean ohneOrdx = ordx(a) == null;
            List<Long> offen = a.liste("SELECT fassung_id FROM " + t + "_fassung WHERE (speicherart = 'URL' OR ? = 1)"
                    + " AND (? = 1 OR eigenschaften IS NULL OR NVL(JSON_VALUE(eigenschaften, '$.status'), '-') NOT IN ('OK', 'WARNUNG'))"
                    + " ORDER BY fassung_id", rs -> rs.getLong(1), ohneOrdx ? 1 : 0, alle ? 1 : 0);
            List<Long> ids = new ArrayList<>(offen);
            for (int i = 0; i < ids.size(); i++) {
                Fassung f = BibliothekDienst.fassung(a, tabelle, ids.get(i));
                if (f == null) {
                    continue;
                }
                if (melder != null) {
                    melder.melde(i, ids.size(), Inhaltsdienst.name(f));
                }
                try {
                    if (GELESEN.equals(liesImStudio(a, tabelle, f))) {
                        imStudio++;
                    } else {
                        nicht++;
                    }
                    a.ausfuehren("COMMIT");
                } catch (SQLException | RuntimeException x) {
                    zurueck(a, x);
                    throw x;
                }
            }
            if (melder != null) {
                melder.melde(ids.size(), ids.size(), "");
            }
        }
        return new Lauf(zahlen[0], imStudio, nicht, (System.nanoTime() - t0) / 1_000_000L);
    }

    /** Die Formate, die in einer Mediatabelle vorkommen – für den Filter der Suche. */
    public static List<String> formate(Abfrage a, String tabelle) throws SQLException {
        return a.liste("SELECT DISTINCT JSON_VALUE(eigenschaften, '$.format') FROM " + name(tabelle) + "_fassung WHERE"
                + " JSON_VALUE(eigenschaften, '$.format') IS NOT NULL ORDER BY 1", rs -> rs.getString(1));
    }

    /**
     * Liest Bytes mit der Engine von ORDX, wie die Datenbank es täte, und nennt die Antwort als JSON. Wirft nicht:
     * Scheitert die Engine, nennt das JSON den Grund.
     */
    public static String analysiere(byte[] daten, String name) {
        try {
            Ergebnis e = Ordx.analysieren(new ByteQuelle(daten), name == null || name.isBlank() ? "datei" : name,
                    Optionen.aus(OPTIONEN));
            String json = e.alsJson();
            return json == null || json.isBlank() ? fehler("Die Engine von ORDX hat nichts geantwortet.") : json;
        } catch (RuntimeException | LinkageError x) {
            return fehler("Die Engine von ORDX ist gescheitert: " + Protokoll.kurz(x));
        }
    }

    /** Ein JSON für etwas, das nicht ORDX selbst gemeldet hat. */
    static String fehler(String text) {
        StringBuilder b = new StringBuilder("{\"status\":\"FEHLER\",\"fehlertext\":\"");
        for (char c : (text == null ? "" : text).toCharArray()) {
            switch (c) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append(' ');
                    break;
                case '\r':
                    break;
                case '\t':
                    b.append(' ');
                    break;
                default:
                    if (c < 0x20) {
                        b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                    break;
            }
        }
        return b.append("\"}").toString();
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
            throw new IllegalArgumentException("Kein Name einer Mediatabelle: " + tabelle);
        }
        return t.toLowerCase(Locale.ROOT);
    }
}
