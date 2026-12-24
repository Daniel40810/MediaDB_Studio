package com.dan.mediadbstudio;

import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.start.Uebersicht;
import com.dan.mediadbstudio.start.UebersichtLader;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Abfrage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Stufe B2 – Mediatabellen gegen PDBORCL, mit der Datenschicht des Studios ({@link TabellenDienst}), als MEDIADB.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.3.1: Stand, Version, die neuen Unterprogramme, alles gültig; {@code befund} je Quelle.</li>
 *   <li>Katalog lesen: gegen eigene Abfragen.</li>
 *   <li>Entwurf: anlegen, Spalten vormerken, ändern (auch ein abgelehntes Ändern lässt die Spalte, wie sie war),
 *       verschieben, Titel ändern, DDL.</li>
 *   <li>Anlegen: Reihenfolge der Spalten in der Tabelle; was danach noch geht und was nicht.</li>
 *   <li>Entfernen: mit einem Medium nur ausdrücklich.</li>
 *   <li>Startseite: Quellen mit einer Probe je Quelle.</li>
 *   <li>Nichts geblieben.</li>
 * </ol>
 *
 * <p>Voraussetzung: {@code db/nachtrag_0.3.1.sql} ist als MEDIADB gelaufen. Der Lauf legt die Mediatabelle
 * {@code B2CHECK} an und entfernt sie wieder; es bleiben nur Zeilen im DDL-Protokoll.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/b2_check.txt}.</p>
 */
public final class B2Check {

    private static final String PROTOKOLL = "b2_check.txt";
    private static final String T = "B2CHECK";

    private final Pruefer p = new Pruefer("MediaDB_Studio · B2 Check – Mediatabellen gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private String letzte;

    public static void main(String[] args) {
        System.exit(new B2Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "B2 Check");
        } catch (Throwable t) {
            p.ausnahme("Verbindung", t);
            return p.ende(PROTOKOLL);
        }
        if (v == null) {
            p.info("abgebrochen – keine Verbindung");
            return p.ende(PROTOKOLL);
        }
        s = v.s;
        try {
            p.abschnitt("1 Schema-Nachtrag 0.3.1");
            String stand = eins("SELECT mdb_info.stand FROM dual");
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand)) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.3.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            schritt("1 Schema-Nachtrag 0.3.1 (Fortsetzung)", this::schema);
            aufraeumen(true);
            String vorher = schnappschuss();
            schritt("2 Katalog lesen", this::katalog);
            schritt("3 Entwurf", this::entwurf);
            schritt("4 Anlegen", this::anlegen);
            schritt("5 Entfernen", this::entfernen);
            schritt("6 Startseite", this::startseite);
            p.abschnitt("7 Nichts geblieben");
            aufraeumen(false);
            p.gleich("Mediatabellen und Objekte vorher = nachher", vorher, schnappschuss());
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            v.close();
        }
        return p.ende(PROTOKOLL);
    }

    private interface Schritt {
        void laufen() throws Exception;
    }

    private void schritt(String titel, Schritt sch) {
        p.abschnitt(titel);
        try {
            sch.laufen();
        } catch (Throwable t) {
            p.ausnahme(titel, t);
        }
    }

    private void aufraeumen(boolean melden) throws Exception {
        if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + T + "'"))) {
            s.jetzt("aufräumen", a -> {
                TabellenDienst.entfernen(a, T, true);
                return null;
            });
            if (melden) {
                p.info("Rest eines früheren Laufs entfernt: " + T);
            }
        }
    }

    private String schnappschuss() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM mdb_mediatabelle) || ' Mediatabellen, ' || (SELECT COUNT(*)"
                + " FROM mdb_spalte) || ' Spalten, ' || (SELECT COUNT(*) FROM user_objects) || ' Objekte' FROM dual");
    }

    // ================================================================ 1 Schema

    private void schema() throws Exception {
        p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
        p.gleich("die neuen Unterprogramme sind da", "MDB_QUELLEN.BEFUND, MDB_TABELLEN.SPALTE_AENDERN,"
                + " MDB_TABELLEN.SPALTE_VERSCHIEBEN, MDB_TABELLEN.TITEL_AENDERN",
                eins("SELECT LISTAGG(object_name || '.' || procedure_name, ', ') WITHIN GROUP (ORDER BY object_name,"
                        + " procedure_name) FROM user_procedures WHERE procedure_name IN ('BEFUND', 'SPALTE_AENDERN',"
                        + " 'SPALTE_VERSCHIEBEN', 'TITEL_AENDERN')"));
        p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status <> 'VALID'"));
        List<String> anders = new ArrayList<>();
        int quellen = 0;
        try (PreparedStatement ps = v.ref.prepareStatement("SELECT name, mdb_quellen.befund(name), mdb_quellen.zustand(name)"
                + " || '|' || mdb_quellen.hinweis(name) FROM mdb_quelle ORDER BY quelle_id"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                quellen++;
                if (!String.valueOf(rs.getString(2)).equals(rs.getString(3))) {
                    anders.add(rs.getString(1) + ": „" + rs.getString(2) + "“ statt „" + rs.getString(3) + "“");
                }
            }
        }
        p.pruefe("befund = Zustand|Hinweis, für alle " + quellen + " Quellen", quellen > 0 && anders.isEmpty(),
                anders.isEmpty() ? null : anders.toString());
    }

    // ================================================================ 2 Katalog

    private void katalog() throws Exception {
        Protokoll.leeren();
        Stand st = s.jetzt("Katalog lesen", TabellenDienst::lesen);
        p.gleich("drei Anweisungen", 3L, Protokoll.eintraege().stream().filter(Protokoll.Eintrag::istSql).count());
        p.pruefe("Version gelesen, passt zu diesem Studio", st.passt(), st.schemaVersion());
        p.gleich("Mediatabellen wie im Katalog", eins("SELECT LISTAGG(name || ':' || zustand, ', ') WITHIN GROUP"
                + " (ORDER BY name) FROM mdb_mediatabelle"), liste(st));
        for (Mediatabelle m : st.tabellen()) {
            p.gleich(m.name() + ": eigene Spalten in ihrer Reihenfolge", eins("SELECT LISTAGG(s.name, ', ') WITHIN GROUP"
                    + " (ORDER BY s.position, s.spalte_id) FROM mdb_spalte s JOIN mdb_mediatabelle t"
                    + " ON t.tabelle_id = s.tabelle_id WHERE t.name = '" + m.name() + "'"), namen(m));
            if (m.angelegt()) {
                p.gleich(m.name() + ": Zahl der Medien", eins("SELECT COUNT(*) FROM " + m.name()), String.valueOf(m.medien()));
            }
        }
    }

    private static String liste(Stand st) {
        List<String> l = new ArrayList<>();
        for (Mediatabelle m : st.tabellen()) {
            l.add(m.name() + ":" + m.zustand());
        }
        return l.isEmpty() ? null : String.join(", ", l);
    }

    private static String namen(Mediatabelle m) {
        List<String> l = new ArrayList<>();
        for (Spalte sp : m.spalten()) {
            l.add(sp.name());
        }
        return l.isEmpty() ? null : String.join(", ", l);
    }

    private Mediatabelle lies() throws Exception {
        return s.jetzt("Katalog lesen", TabellenDienst::lesen).tabelle(T);
    }

    private static Spalte spalte(String name, String titel, String art, Integer laenge, boolean pflicht, String auswahl) {
        return new Spalte(name, titel, art, laenge, pflicht, auswahl, 0, false);
    }

    // ================================================================ 3 Entwurf

    private void entwurf() throws Exception {
        tue(a -> TabellenDienst.entwerfen(a, "b2check", "Prüftabelle B2", "wird wieder entfernt"));
        tue(a -> TabellenDienst.spalte(a, T, spalte("ORT", "Ort", "TEXT", 100, false, null)));
        tue(a -> TabellenDienst.spalte(a, T, spalte("WERTUNG", "Wertung", "ZAHL", null, false, null)));
        tue(a -> TabellenDienst.spalte(a, T, spalte("STIMMUNG", "Stimmung", "AUSWAHL", null, true, "ruhig|stürmisch")));
        Mediatabelle m = lies();
        p.pruefe("Entwurf im Katalog mit drei Spalten", m != null && !m.angelegt() && "Prüftabelle B2".equals(m.titel())
                && "ORT, WERTUNG, STIMMUNG".equals(namen(m)), m == null ? "fehlt" : namen(m));
        p.pruefe("derselbe Name noch einmal: ORA-20911", scheitert(20911, a -> TabellenDienst.entwerfen(a, T, "x", null)),
                letzte);

        tue(a -> TabellenDienst.spalteAendern(a, T, spalte("ORT", "Aufnahmeort", "TEXT", 50, true, null)));
        Spalte ort = lies().spalte("ORT");
        p.gleich("Spalte geändert: Titel, Länge, Pflicht – Stelle bleibt", "Aufnahmeort · Text, 50 Zeichen · true · 1",
                ort.titel() + " · " + ort.artText() + " · " + ort.pflicht() + " · " + ort.position());
        p.pruefe("Ändern in eine Auswahl ohne Werte: ORA-20914", scheitert(20914,
                a -> TabellenDienst.spalteAendern(a, T, spalte("ORT", "Ort", "AUSWAHL", null, false, null))), letzte);
        Spalte danach = lies().spalte("ORT");
        p.pruefe("nach dem abgelehnten Ändern ist die Spalte, wie sie war", danach != null && danach.equals(ort),
                String.valueOf(danach));
        p.pruefe("unbekannte Spalte ändern: ORA-20915", scheitert(20915,
                a -> TabellenDienst.spaltentitel(a, T, "GIBTSNICHT", "x")), letzte);

        tue(a -> TabellenDienst.spalteVerschieben(a, T, "STIMMUNG", 1));
        p.gleich("STIMMUNG nach vorn", "STIMMUNG, ORT, WERTUNG", namen(lies()));
        tue(a -> TabellenDienst.spalteVerschieben(a, T, "STIMMUNG", 99));
        p.gleich("Stelle 99: ans Ende", "ORT, WERTUNG, STIMMUNG", namen(lies()));
        tue(a -> TabellenDienst.spalteVerschieben(a, T, "STIMMUNG", 2));
        p.gleich("an Stelle 2", "ORT, STIMMUNG, WERTUNG", namen(lies()));
        p.gleich("die Stellen sind lückenlos 1 bis 3", "1, 2, 3", eins("SELECT LISTAGG(s.position, ', ') WITHIN GROUP"
                + " (ORDER BY s.position) FROM mdb_spalte s JOIN mdb_mediatabelle t ON t.tabelle_id = s.tabelle_id"
                + " WHERE t.name = '" + T + "'"));

        tue(a -> TabellenDienst.spaltentitel(a, T, "WERTUNG", "Wertung von 1 bis 5"));
        tue(a -> TabellenDienst.titelAendern(a, T, "Prüftabelle für B2", null));
        m = lies();
        p.gleich("Titel der Spalte und der Mediatabelle geändert, Beschreibung geleert",
                "Wertung von 1 bis 5 · Prüftabelle für B2 · null",
                m.spalte("WERTUNG").titel() + " · " + m.titel() + " · " + m.beschreibung());
        p.pruefe("Titel leer: ORA-20906", scheitert(20906, a -> TabellenDienst.titelAendern(a, T, " ", null)), letzte);

        String ddl = s.jetzt("DDL", a -> TabellenDienst.ddl(a, T));
        int o = ddl.indexOf("  ort   ");
        int st = ddl.indexOf("  stimmung   ");
        int w = ddl.indexOf("  wertung   ");
        p.pruefe("DDL-Vorschau: Spalten in der neuen Reihenfolge, ORT mit 50 Zeichen und Pflicht", o > 0 && o < st && st < w
                && ddl.contains("VARCHAR2(50 CHAR) NOT NULL"), "ort@" + o + " stimmung@" + st + " wertung@" + w);
        p.gleich("noch kein Objekt im Schema", "0", eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE 'B2CHECK%'"));
    }

    // ================================================================ 4 Anlegen

    private void anlegen() throws Exception {
        tue(a -> TabellenDienst.anlegen(a, T));
        Mediatabelle m = lies();
        p.pruefe("angelegt, leer, drei eigene Spalten", m != null && m.angelegt() && m.medien() == 0
                && m.spalten().size() == 3 && m.spalten().stream().allMatch(Spalte::angelegt), String.valueOf(m));
        p.gleich("eigene Spalten in der Tabelle in der Reihenfolge des Entwurfs", "ORT, STIMMUNG, WERTUNG",
                eins("SELECT LISTAGG(column_name, ', ') WITHIN GROUP (ORDER BY column_id) FROM user_tab_columns"
                        + " WHERE table_name = '" + T + "' AND column_name IN ('ORT', 'STIMMUNG', 'WERTUNG')"));
        p.pruefe("Art ändern nach dem Anlegen: ORA-20912", scheitert(20912,
                a -> TabellenDienst.spalteAendern(a, T, spalte("ORT", "Ort", "TEXT", 80, false, null))), letzte);
        p.pruefe("verschieben nach dem Anlegen: ORA-20912", scheitert(20912,
                a -> TabellenDienst.spalteVerschieben(a, T, "ORT", 3)), letzte);
        tue(a -> TabellenDienst.spaltentitel(a, T, "ORT", "Ort"));
        tue(a -> TabellenDienst.titelAendern(a, T, "Prüftabelle B2, angelegt", "mit Beschreibung"));
        m = lies();
        p.gleich("Titel ändern geht weiter", "Ort · Prüftabelle B2, angelegt · mit Beschreibung",
                m.spalte("ORT").titel() + " · " + m.titel() + " · " + m.beschreibung());
        tue(a -> TabellenDienst.spalte(a, T, spalte("KAMERA", "Kamera", "TEXT", null, false, null)));
        p.gleich("Spalte hinzugefügt: im Katalog und in der Tabelle", "4 · 1", lies().spalten().size() + " · "
                + eins("SELECT COUNT(*) FROM user_tab_columns WHERE table_name = '" + T + "' AND column_name = 'KAMERA'"));
        tue(a -> TabellenDienst.spalteEntfernen(a, T, "KAMERA"));
        p.gleich("leere Spalte entfernt", "3 · 0", lies().spalten().size() + " · "
                + eins("SELECT COUNT(*) FROM user_tab_columns WHERE table_name = '" + T + "' AND column_name = 'KAMERA'"));
        List<TabellenDienst.Zeile> protokoll = s.jetzt("Protokoll", a -> TabellenDienst.protokoll(a, T));
        p.pruefe("DDL-Protokoll: jüngste Zeile zuerst, alles OK", !protokoll.isEmpty()
                && protokoll.stream().allMatch(z -> "OK".equals(z.ergebnis()))
                && protokoll.stream().anyMatch(z -> "ANLEGEN".equals(z.vorgang()))
                && protokoll.stream().anyMatch(z -> "SPALTE_WEG".equals(z.vorgang())), protokoll.size() + " Zeilen, zuerst "
                + (protokoll.isEmpty() ? "–" : protokoll.get(0).vorgang()));
        p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status <> 'VALID'"));
    }

    // ================================================================ 5 Entfernen

    private void entfernen() throws Exception {
        try (PreparedStatement ps = v.ref.prepareStatement("INSERT INTO b2check (kennung, titel, ort, stimmung)"
                + " VALUES ('B2/1', 'Prüfmedium', 'Am Hafen', 'ruhig')")) {
            ps.executeUpdate();
        }
        v.ref.commit();
        p.gleich("ein Medium eingefügt", 1L, lies().medien());
        p.pruefe("entfernen ohne „mit Daten“: ORA-20913", scheitert(20913, a -> TabellenDienst.entfernen(a, T, false)), letzte);
        p.pruefe("Spalte mit Wert entfernen: ORA-20913", scheitert(20913, a -> TabellenDienst.spalteEntfernen(a, T, "ORT")),
                letzte);
        tue(a -> TabellenDienst.entfernen(a, T, true));
        p.pruefe("mit Daten entfernt: nicht mehr im Katalog, kein Objekt, nichts im Papierkorb", lies() == null
                && "0".equals(eins("SELECT COUNT(*) FROM user_objects WHERE object_name LIKE 'B2CHECK%'"))
                && "0".equals(eins("SELECT COUNT(*) FROM user_recyclebin")), null);
    }

    // ================================================================ 6 Startseite

    private void startseite() throws Exception {
        Protokoll.leeren();
        Uebersicht u = s.jetzt("Startübersicht", a -> UebersichtLader.laden(a, s));
        p.pruefe("gelesen ohne Probleme", u.probleme.isEmpty(), u.probleme.toString());
        p.pruefe("Quellen mit Zustand, alle OK", !u.quellen.isEmpty() && u.quellen.stream().allMatch(Uebersicht.Quelle::ok),
                u.quellen.size() + " Quellen");
        Protokoll.eintraege().stream().filter(e -> e.istSql() && e.sql.contains("mdb_quellen.befund"))
                .findFirst().ifPresent(e -> p.info("Quellen gelesen in " + e.dauerMs + " ms (in B1 mit zwei Proben je"
                        + " Quelle: 1217 ms), Startseite zusammen " + u.dauerMs + " ms"));
        p.pruefe("Schema passt zu diesem Studio", u.schemaPasst() && u.standPasst(), u.schemaVersion + " · " + u.schemaStand);
    }

    // ================================================================ Hilfen

    private interface Aufruf {
        void tun(Abfrage a) throws SQLException;
    }

    private void tue(Aufruf r) throws Exception {
        s.jetzt("B2 Check", a -> {
            r.tun(a);
            return null;
        });
    }

    private boolean scheitert(int code, Aufruf r) {
        letzte = "lief ohne Fehler durch";
        try {
            tue(r);
            return false;
        } catch (Exception x) {
            Throwable t = x;
            while (t != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            letzte = Protokoll.kurz(t == null ? x : t);
            return t != null && ((SQLException) t).getErrorCode() == code;
        }
    }

    private String eins(String sql) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }
}
