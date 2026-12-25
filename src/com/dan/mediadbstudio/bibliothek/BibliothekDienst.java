package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Abfrage;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Datenschicht des Moduls Bibliothek, Teilstufe C1: liest die Medien einer
 * Mediatabelle – seitenweise mit Suche in der Datenbank (Entscheidung 4 zu
 * Stufe C) – und ein Medium mit Kern, eigenen Spalten, Fassungen, Marken und
 * Text. Geschrieben wird hier nichts; das tut {@link MedienDienst} über das
 * Paket {@code MDB_MEDIEN}. Alle Methoden laufen auf dem Faden der Sitzung.
 *
 * <p>Die Namen der Tabellen und Spalten stammen aus dem Katalog und werden vor
 * dem Einsetzen in die Anweisung geprüft ({@link #sicher}); alles andere geht
 * als Bindewert.</p>
 */
public final class BibliothekDienst {

    /** Medien je Seite. */
    public static final int JE_SEITE = 200;

    /** Höchstens so viele Suchworte; jedes muss in Kennung, Titel oder Schlagworten vorkommen. */
    public static final int SUCHWORTE = 5;

    private static final String ZEIT = "'DD.MM.YYYY HH24:MI'";

    /** Eine Zeile der Liste. */
    public record Eintrag(long id, String kennung, String titel, String art, Long dauerMs, int fassungen,
            String speicherarten) {
    }

    /** Eine Seite der Liste mit der Zahl aller Treffer. */
    public record Seite(String tabelle, String suche, int nummer, long treffer, List<Eintrag> eintraege) {

        public int seiten() {
            return (int) Math.max(1, (treffer + JE_SEITE - 1) / JE_SEITE);
        }

        /** Nummer des ersten Mediums der Seite, ab 1; 0 ohne Treffer. */
        public long von() {
            return eintraege.isEmpty() ? 0 : (long) nummer * JE_SEITE + 1;
        }

        public long bis() {
            return (long) nummer * JE_SEITE + eintraege.size();
        }

        /** „1–200 von 450“ oder „keine Medien“. */
        public String bereich() {
            if (treffer == 0) {
                return suche == null || suche.isBlank() ? "keine Medien" : "keine Treffer";
            }
            return von() + "–" + bis() + " von " + treffer;
        }

        public Eintrag eintrag(long id) {
            for (Eintrag e : eintraege) {
                if (e.id() == id) {
                    return e;
                }
            }
            return null;
        }
    }

    /** Der Wert einer eigenen Spalte, lesbar. */
    public record Wert(String name, String titel, String art, String text) {
    }

    /** Eine Fassung eines Mediums – ohne ihren Inhalt. */
    public record Fassung(long id, String bezeichnung, boolean haupt, String speicherart, String quelle, String datei,
            String url, String dateiname, String mime, Long bytes, String sha256, int position, String angelegt,
            String geaendert) {

        /** Wo der Inhalt liegt: Quelle und Datei, Adresse oder „in der Datenbank“. */
        public String ort() {
            switch (speicherart == null ? "" : speicherart) {
                case "BFILE":
                    return quelle + " / " + datei;
                case "URL":
                    return url;
                case "BLOB":
                    return "in der Datenbank" + (dateiname == null ? "" : " · " + dateiname);
                default:
                    return "";
            }
        }
    }

    /** Eine Sprungmarke: Kapitel oder gesprochener Text. */
    public record Marke(String art, long abMs, String text) {
    }

    /** Ein Medium mit allem, was das Detailblatt zeigt. */
    public record Medium(long id, String kennung, String titel, String art, String schlagworte, String sprache,
            Long dauerMs, String textQuelle, String textDatei, String textSha256, String textGeladen, long textZeichen,
            String angelegt, String geaendert, List<Wert> eigene, List<Fassung> fassungen, List<Marke> marken,
            String text) {

        public boolean mitTextdatei() {
            return textDatei != null;
        }

        /**
         * Nennt die Textdatei Dateien (Kopfzeilen DATEI…)? Dann kommen Verweise und Hauptfassung aus ihr und
         * lassen sich nicht von Hand ändern (seit C3; vorher galt das für jedes Medium mit Textdatei).
         */
        public boolean verweiseAusTextdatei() {
            return mitTextdatei() && Textdatei.lesen(text).nenntDateien();
        }

        public long kapitel() {
            return marken.stream().filter(k -> "KAPITEL".equals(k.art())).count();
        }

        public Wert wert(String spalte) {
            for (Wert w : eigene) {
                if (w.name().equalsIgnoreCase(spalte)) {
                    return w;
                }
            }
            return null;
        }
    }

    private BibliothekDienst() {
    }

    // ------------------------------------------------------------------ lesen

    /** Der Katalog der Mediatabellen mit ihren Spalten (drei Anweisungen, wie im Modul Mediatabellen). */
    public static Stand katalog(Abfrage a) throws SQLException {
        return TabellenDienst.lesen(a);
    }

    /**
     * Liest eine Seite der Medien in zwei Anweisungen: die Zahl der Treffer und die Zeilen.
     *
     * @param suche  Worte, die alle in Kennung, Titel oder Schlagworten vorkommen müssen; leer = alle
     * @param nummer gewünschte Seite ab 0; liegt sie hinter dem Ende, kommt die letzte
     */
    public static Seite liste(Abfrage a, String tabelle, String suche, int nummer) throws SQLException {
        return liste(a, tabelle, suche, nummer, null);
    }

    /**
     * Wie {@link #liste(Abfrage, String, String, int)}; ist {@code zeige} genannt und unter den Treffern, kommt die
     * Seite, auf der dieses Medium steht (eine Anweisung mehr) – für das Medium, das gerade angelegt wurde.
     */
    public static Seite liste(Abfrage a, String tabelle, String suche, int nummer, Long zeige) throws SQLException {
        String t = sicher(tabelle).toLowerCase(Locale.ROOT);
        StringBuilder wo = new StringBuilder();
        List<Object> binde = new ArrayList<>();
        for (String w : worte(suche)) {
            wo.append(wo.length() == 0 ? " WHERE " : " AND ");
            wo.append("(UPPER(m.kennung) LIKE '%' || UPPER(?) || '%' ESCAPE '\\'"
                    + " OR UPPER(m.titel) LIKE '%' || UPPER(?) || '%' ESCAPE '\\'"
                    + " OR UPPER(m.schlagworte) LIKE '%' || UPPER(?) || '%' ESCAPE '\\')");
            String muster = maskiert(w);
            binde.add(muster);
            binde.add(muster);
            binde.add(muster);
        }
        long treffer = a.zahl("SELECT COUNT(*) FROM " + t + " m" + wo, binde.toArray());
        int seiten = (int) Math.max(1, (treffer + JE_SEITE - 1) / JE_SEITE);
        int gewuenscht = nummer;
        if (zeige != null && treffer > JE_SEITE) {
            List<Object> mit = new ArrayList<>(binde);
            mit.add(zeige);
            long stelle = a.zahl("SELECT stelle FROM (SELECT m.medium_id, ROW_NUMBER() OVER (ORDER BY m.kennung,"
                    + " m.medium_id) AS stelle FROM " + t + " m" + wo + ") WHERE medium_id = ?", mit.toArray());
            if (stelle > 0) {
                gewuenscht = (int) ((stelle - 1) / JE_SEITE);
            }
        }
        int n = Math.max(0, Math.min(gewuenscht, seiten - 1));
        List<Eintrag> eintraege = new ArrayList<>();
        if (treffer > 0) {
            binde.add(n * JE_SEITE);
            binde.add(JE_SEITE);
            for (Object[] z : a.zeilen("SELECT s.medium_id, s.kennung, s.titel, s.art, s.dauer_ms,"
                    + " (SELECT COUNT(*) FROM " + t + "_fassung f WHERE f.medium_id = s.medium_id),"
                    + " (SELECT LISTAGG(DISTINCT f.speicherart, ' ') WITHIN GROUP (ORDER BY f.speicherart) FROM " + t
                    + "_fassung f WHERE f.medium_id = s.medium_id)"
                    + " FROM (SELECT m.medium_id, m.kennung, m.titel, m.art, m.dauer_ms FROM " + t + " m" + wo
                    + " ORDER BY m.kennung, m.medium_id OFFSET ? ROWS FETCH NEXT ? ROWS ONLY) s"
                    + " ORDER BY s.kennung, s.medium_id", binde.toArray())) {
                eintraege.add(new Eintrag(lang(z[0]), text(z[1]), text(z[2]), text(z[3]), langOderNull(z[4]),
                        (int) lang(z[5]), text(z[6])));
            }
        }
        return new Seite(tabelle, suche == null ? "" : suche.trim(), n, treffer, List.copyOf(eintraege));
    }

    /**
     * Liest ein Medium in vier Anweisungen: Kern mit eigenen Spalten, Fassungen, Marken, Text.
     *
     * @return das Medium oder {@code null}, wenn es das nicht (mehr) gibt
     */
    public static Medium medium(Abfrage a, Mediatabelle tabelle, long id) throws SQLException {
        String t = sicher(tabelle.name()).toLowerCase(Locale.ROOT);
        List<Spalte> eigene = new ArrayList<>();
        StringBuilder spalten = new StringBuilder();
        for (Spalte s : tabelle.spalten()) {
            if (s.angelegt()) {
                String n = sicher(s.name()).toLowerCase(Locale.ROOT);
                spalten.append(", ").append("DATUM".equals(s.art()) ? "TO_CHAR(" + n + ", 'DD.MM.YYYY')" : n);
                eigene.add(s);
            }
        }
        List<Object[]> kern = a.zeilen("SELECT medium_id, kennung, titel, art, schlagworte, sprache, dauer_ms,"
                + " text_quelle, text_datei, text_sha256, TO_CHAR(text_geladen_am, " + ZEIT + "),"
                + " DBMS_LOB.GETLENGTH(text), TO_CHAR(angelegt_am, " + ZEIT + "), TO_CHAR(geaendert_am, " + ZEIT + ")"
                + spalten + " FROM " + t + "_v WHERE medium_id = ?", id);
        if (kern.isEmpty()) {
            return null;
        }
        Object[] k = kern.get(0);
        List<Wert> werte = new ArrayList<>();
        for (int i = 0; i < eigene.size(); i++) {
            Spalte s = eigene.get(i);
            werte.add(new Wert(s.name(), s.titel(), s.art(), lesbar(s.art(), k[14 + i])));
        }
        List<Fassung> fassungen = new ArrayList<>();
        for (Object[] z : a.zeilen("SELECT fassung_id, bezeichnung, hauptfassung, speicherart, quelle, datei, url,"
                + " dateiname, mime, bytes, sha256, position, TO_CHAR(angelegt_am, " + ZEIT + "),"
                + " TO_CHAR(geaendert_am, " + ZEIT + ") FROM " + t + "_fassung_v WHERE medium_id = ?"
                + " ORDER BY position, fassung_id", id)) {
            fassungen.add(new Fassung(lang(z[0]), text(z[1]), "J".equals(text(z[2])), text(z[3]), text(z[4]), text(z[5]),
                    text(z[6]), text(z[7]), text(z[8]), langOderNull(z[9]), text(z[10]), (int) lang(z[11]), text(z[12]),
                    text(z[13])));
        }
        List<Marke> marken = new ArrayList<>();
        for (Object[] z : a.zeilen("SELECT art, ab_ms, text FROM " + t + "_marke WHERE medium_id = ?"
                + " ORDER BY ab_ms, art, marke_id", id)) {
            marken.add(new Marke(text(z[0]), lang(z[1]), text(z[2])));
        }
        String text = a.text("SELECT text FROM " + t + " WHERE medium_id = ?", id);
        return new Medium(lang(k[0]), text(k[1]), text(k[2]), text(k[3]), text(k[4]), text(k[5]), langOderNull(k[6]),
                text(k[7]), text(k[8]), text(k[9]), text(k[10]), lang(k[11]), text(k[12]), text(k[13]),
                List.copyOf(werte), List.copyOf(fassungen), List.copyOf(marken), text);
    }

    // ------------------------------------------------------------------ Hilfen (auch für Modul und Prüfklassen)

    /** Ein Name aus dem Katalog, wie der Generator ihn zulässt – sonst kommt er nicht in eine Anweisung. */
    public static String sicher(String name) {
        String n = name == null ? "" : name.trim().toUpperCase(Locale.ROOT);
        if (!n.matches("[A-Z][A-Z0-9_]{0,29}")) {
            throw new IllegalArgumentException("Kein gültiger Name aus dem Katalog: " + name);
        }
        return n;
    }

    /** Die Suchworte: durch Leerraum getrennt, höchstens {@link #SUCHWORTE}. */
    public static List<String> worte(String suche) {
        List<String> l = new ArrayList<>();
        if (suche != null) {
            for (String w : suche.trim().split("\\s+")) {
                if (!w.isEmpty() && l.size() < SUCHWORTE) {
                    l.add(w);
                }
            }
        }
        return l;
    }

    /** Macht {@code %}, {@code _} und {@code \} in einem Suchwort zu gewöhnlichen Zeichen für LIKE … ESCAPE '\'. */
    public static String maskiert(String wort) {
        return wort.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** Millisekunden als „1:12“ oder „1:02:03“; leer ohne Wert. */
    public static String dauer(Long ms) {
        if (ms == null) {
            return "";
        }
        long s = Math.round(ms / 1000.0);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Die Art eines Mediums lesbar. */
    public static String artText(String art) {
        switch (art == null ? "" : art) {
            case "BILD":
                return "Bild";
            case "TON":
                return "Ton";
            case "FILM":
                return "Film";
            case "DOKUMENT":
                return "Dokument";
            case "SONSTIGES":
                return "Sonstiges";
            default:
                return art == null ? "" : art;
        }
    }

    /** Die Speicherart einer Fassung lesbar. */
    public static String speicherText(String speicherart) {
        switch (speicherart == null ? "" : speicherart) {
            case "BLOB":
                return "eingelagert";
            case "BFILE":
                return "Verweis";
            case "URL":
                return "Adresse";
            default:
                return speicherart == null ? "" : speicherart;
        }
    }

    private static String lesbar(String art, Object o) {
        if (o == null) {
            return null;
        }
        if ("JANEIN".equals(art)) {
            return "J".equals(o.toString().trim()) ? "Ja" : "Nein";
        }
        if (o instanceof BigDecimal b) {
            return b.stripTrailingZeros().toPlainString().replace('.', ',');
        }
        return o.toString();
    }

    private static String text(Object o) {
        return o == null ? null : o.toString();
    }

    private static long lang(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static Long langOderNull(Object o) {
        return o instanceof Number n ? n.longValue() : null;
    }
}
