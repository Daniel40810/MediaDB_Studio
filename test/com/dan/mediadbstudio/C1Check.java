package com.dan.mediadbstudio;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Eintrag;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Marke;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Seite;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Wert;
import com.dan.mediadbstudio.bibliothek.C1Zugang;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Stand;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Stufe C1 – die Bibliothek gegen PDBORCL, mit der Datenschicht des Studios ({@link BibliothekDienst}), als MEDIADB.
 *
 * <ol>
 *   <li>Schema: Version und Stand wie erwartet (C1 braucht keinen Nachtrag).</li>
 *   <li>ERKLAERVIDEO lesen: Liste, Reihenfolge, Suche und ein Medium gegen eigene Abfragen; alle Medien der Seite
 *       einmal lesen.</li>
 *   <li>Eigene Mediatabelle {@code C1CHECK} mit 205 Medien: zwei Seiten, Suche mit Umlauten und mit {@code %},
 *       {@code _} und {@code \}, alle Arten eigener Spalten, eine später hinzugefügte Spalte, alle drei
 *       Speicherarten, Marken, Text.</li>
 *   <li>Das Modul an der Datenbank: ERKLAERVIDEO und C1CHECK; Bild {@code docs/pruefung/c1_check_bibliothek.png}.</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Der Lauf liest ERKLAERVIDEO nur. Er legt die Mediatabelle {@code C1CHECK} an und entfernt sie wieder; es
 * bleiben nur Zeilen im DDL-Protokoll.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/c1_check.txt}.</p>
 */
public final class C1Check {

    private static final String PROTOKOLL = "c1_check.txt";
    private static final String T = "C1CHECK";
    private static final String E = "ERKLAERVIDEO";

    private final Pruefer p = new Pruefer("MediaDB_Studio · C1 Check – Bibliothek gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;

    public static void main(String[] args) {
        System.exit(new C1Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "C1 Check");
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
            p.abschnitt("1 Schema");
            String stand = eins("SELECT mdb_info.stand FROM dual");
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand)) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.4.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + E
                    + "' AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            if (probedaten) {
                schritt("2 ERKLAERVIDEO lesen", this::erklaervideoLesen);
            } else {
                p.abschnitt("2 ERKLAERVIDEO lesen");
                p.info("Die Mediatabelle ERKLAERVIDEO fehlt – als MEDIADB @db/laden.sql lädt die Probedaten."
                        + " Abschnitt übersprungen.");
            }
            schritt("3 Eigene Mediatabelle " + T, this::eigeneTabelle);
            schritt("4 Modul an der Datenbank", () -> modul(probedaten));
            p.abschnitt("5 Nichts geblieben");
            aufraeumen(false);
            p.gleich("Mediatabellen und Objekte vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
            }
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
        v.ref.rollback();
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

    private String erklaervideo() throws SQLException {
        return eins("SELECT (SELECT COUNT(*) FROM erklaervideo) || '/' || (SELECT COUNT(*) FROM erklaervideo_fassung)"
                + " || '/' || (SELECT COUNT(*) FROM erklaervideo_marke) || '/' || (SELECT TO_CHAR(MAX(NVL(geaendert_am,"
                + " angelegt_am)), 'YYYYMMDDHH24MISS') FROM erklaervideo) FROM dual");
    }

    // ================================================================ 2 ERKLAERVIDEO

    private void erklaervideoLesen() throws Exception {
        Stand st = s.jetzt("Katalog", BibliothekDienst::katalog);
        Mediatabelle tab = st.tabelle(E);
        long medien = Long.parseLong(eins("SELECT COUNT(*) FROM erklaervideo"));
        long t0 = System.nanoTime();
        Seite seite = s.jetzt("Liste", a -> BibliothekDienst.liste(a, E, "", 0));
        long msListe = (System.nanoTime() - t0) / 1_000_000L;
        p.gleich("Liste: Treffer = Zahl der Medien", medien, seite.treffer());
        p.gleich("Liste: Zeilen der ersten Seite", (int) Math.min(medien, BibliothekDienst.JE_SEITE),
                seite.eintraege().size());
        if (seite.eintraege().isEmpty()) {
            p.info("ERKLAERVIDEO ist leer – als MEDIADB @db/laden.sql lädt die Probedaten. Rest des Abschnitts"
                    + " übersprungen.");
            return;
        }
        p.info("Liste gelesen in " + msListe + " ms (zwei Anweisungen)");
        List<String> soll = new ArrayList<>();
        try (PreparedStatement ps = v.ref.prepareStatement("SELECT m.kennung || '|' || m.titel || '|' || m.art || '|'"
                + " || (SELECT COUNT(*) FROM erklaervideo_fassung f WHERE f.medium_id = m.medium_id) FROM erklaervideo m"
                + " ORDER BY m.kennung, m.medium_id FETCH FIRST 200 ROWS ONLY"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                soll.add(rs.getString(1));
            }
        }
        List<String> ist = new ArrayList<>();
        for (Eintrag e : seite.eintraege()) {
            ist.add(e.kennung() + "|" + e.titel() + "|" + e.art() + "|" + e.fassungen());
        }
        p.pruefe("Liste: Kennung, Titel, Art und Zahl der Fassungen in der Reihenfolge der Kennung", soll.equals(ist),
                soll.equals(ist) ? ist.get(0) + " … " + ist.get(ist.size() - 1) : abweichung(soll, ist));
        String artenSoll = eins("SELECT LISTAGG(speicherart, ' ') WITHIN GROUP (ORDER BY speicherart) FROM (SELECT"
                + " DISTINCT speicherart FROM erklaervideo_fassung WHERE medium_id = ?)", seite.eintraege().get(0).id());
        p.gleich("Liste: Speicherarten des ersten Mediums", artenSoll, seite.eintraege().get(0).speicherarten());

        for (String[] suche : new String[][] {{"rundgang"}, {"ctxsys", "index"}, {"ORD/E0"}, {"gibt", "es", "nicht"}}) {
            StringBuilder wo = new StringBuilder();
            for (String w : suche) {
                String m = w.toUpperCase(java.util.Locale.ROOT);
                wo.append(wo.length() == 0 ? "" : " AND ").append("(UPPER(kennung) LIKE '%").append(m)
                        .append("%' OR UPPER(titel) LIKE '%").append(m).append("%' OR UPPER(schlagworte) LIKE '%")
                        .append(m).append("%')");
            }
            long erwartet = Long.parseLong(eins("SELECT COUNT(*) FROM erklaervideo WHERE " + wo));
            String worte = String.join(" ", suche);
            Seite treffer = s.jetzt("Suche", a -> BibliothekDienst.liste(a, E, worte, 0));
            p.pruefe("Suche „" + worte + "“: Treffer wie die eigene Abfrage", treffer.treffer() == erwartet
                    && treffer.eintraege().size() == Math.min(erwartet, BibliothekDienst.JE_SEITE), treffer.treffer()
                    + " Treffer, erwartet " + erwartet);
        }

        Eintrag wahl = seite.eintraege().get(0);
        for (Eintrag e : seite.eintraege()) {
            if ("VIDEOS_CTX/E01".equals(e.kennung())) {
                wahl = e;
            }
        }
        long id = wahl.id();
        long t1 = System.nanoTime();
        Medium m = s.jetzt("Medium", a -> BibliothekDienst.medium(a, tab, id));
        long msMedium = (System.nanoTime() - t1) / 1_000_000L;
        p.info("Medium " + wahl.kennung() + " gelesen in " + msMedium + " ms (vier Anweisungen)");
        p.gleich("Medium: Kern gegen die Tabelle", eins("SELECT kennung || '|' || titel || '|' || art || '|' || dauer_ms"
                + " || '|' || sprache || '|' || text_datei || '|' || text_sha256 || '|' || DBMS_LOB.GETLENGTH(text)"
                + " FROM erklaervideo WHERE medium_id = ?", id), m.kennung() + "|" + m.titel() + "|" + m.art() + "|"
                + leer(m.dauerMs()) + "|" + leer(m.sprache()) + "|" + leer(m.textDatei()) + "|" + leer(m.textSha256())
                + "|" + m.textZeichen());
        p.gleich("Medium: Quelle der Textdatei", eins("SELECT q.name FROM erklaervideo m JOIN mdb_quelle q ON q.quelle_id"
                + " = m.text_quelle_id WHERE m.medium_id = ?", id), m.textQuelle());
        p.pruefe("Medium: der Text ist ganz gelesen", m.text() != null && m.text().length() == m.textZeichen()
                && m.textZeichen() > 0, m.textZeichen() + " Zeichen, beginnt mit „" + (m.text() == null ? ""
                : m.text().lines().findFirst().orElse("")) + "“");
        List<String> eigen = new ArrayList<>();
        for (Wert w : m.eigene()) {
            eigen.add(w.name() + "=" + leer(w.text()));
        }
        if (tab.spalte("REIHE") != null && tab.spalte("ERSTELLT") != null) {
            p.pruefe("Medium: eigene Spalten REIHE und ERSTELLT gegen die Tabelle", eins("SELECT reihe || '|' ||"
                    + " TO_CHAR(erstellt, 'DD.MM.YYYY') FROM erklaervideo WHERE medium_id = ?", id).equals(
                            leer(m.wert("REIHE").text()) + "|" + leer(m.wert("ERSTELLT").text())), String.join(", ", eigen));
        } else {
            p.info("eigene Spalten: " + String.join(", ", eigen));
        }
        List<String> fas = new ArrayList<>();
        for (Fassung f : m.fassungen()) {
            fas.add(f.bezeichnung() + "/" + f.speicherart() + "/" + (f.haupt() ? "J" : "N") + "/" + leer(f.bytes()) + "/"
                    + leer(f.quelle()));
        }
        p.gleich("Medium: Fassungen gegen die Tabelle", eins("SELECT LISTAGG(f.bezeichnung || '/' || f.speicherart || '/'"
                + " || f.hauptfassung || '/' || f.bytes || '/' || q.name, ', ') WITHIN GROUP (ORDER BY f.position,"
                + " f.fassung_id) FROM erklaervideo_fassung f LEFT JOIN mdb_quelle q ON q.quelle_id = f.quelle_id"
                + " WHERE f.medium_id = ?", id), String.join(", ", fas));
        p.gleich("Medium: Marken und Kapitel gegen die Tabelle", eins("SELECT COUNT(*) || '/' || COUNT(CASE WHEN art ="
                + " 'KAPITEL' THEN 1 END) FROM erklaervideo_marke WHERE medium_id = ?", id), m.marken().size() + "/"
                + m.kapitel());
        boolean steigend = true;
        for (int i = 1; i < m.marken().size(); i++) {
            steigend &= m.marken().get(i - 1).abMs() <= m.marken().get(i).abMs();
        }
        p.pruefe("Medium: Marken in der Reihenfolge der Zeit", steigend, null);

        long t2 = System.nanoTime();
        int[] gut = new int[1];
        s.jetzt("alle Medien der Seite", a -> {
            for (Eintrag e : seite.eintraege()) {
                Medium x = BibliothekDienst.medium(a, tab, e.id());
                if (x != null && x.kennung().equals(e.kennung()) && x.fassungen().size() == e.fassungen()) {
                    gut[0]++;
                }
            }
            return null;
        });
        p.gleich("alle Medien der Seite einzeln gelesen, Fassungen wie in der Liste", seite.eintraege().size(), gut[0]);
        p.info(seite.eintraege().size() + " Medien einzeln gelesen in " + (System.nanoTime() - t2) / 1_000_000L + " ms");
    }

    // ================================================================ 3 Eigene Mediatabelle

    private void eigeneTabelle() throws Exception {
        s.jetzt("anlegen", a -> {
            TabellenDienst.entwerfen(a, T, "C1 Check", "Wird vom C1Check angelegt und wieder entfernt.");
            TabellenDienst.spalte(a, T, new Spalte("ORT", "Ort", "TEXT", 100, false, null, 0, false));
            TabellenDienst.spalte(a, T, new Spalte("BETRAG", "Betrag", "ZAHL", null, false, null, 0, false));
            TabellenDienst.spalte(a, T, new Spalte("TAG", "Tag", "DATUM", null, false, null, 0, false));
            TabellenDienst.spalte(a, T, new Spalte("FERTIG", "Fertig", "JANEIN", null, false, null, 0, false));
            TabellenDienst.anlegen(a, T);
            // eine Spalte, die erst nach dem Anlegen dazukommt
            TabellenDienst.spalte(a, T, new Spalte("STIMMUNG", "Stimmung", "AUSWAHL", null, false, "ruhig|bewegt", 0, false));
            return null;
        });
        aendere("INSERT INTO c1check (kennung, titel, art, schlagworte, dauer_ms, ort, betrag, tag, fertig)"
                + " SELECT 'K' || TO_CHAR(LEVEL, 'FM000'), 'Titel ' || LEVEL, 'BILD',"
                + " CASE WHEN MOD(LEVEL, 10) = 0 THEN 'rund, zehner' END, LEVEL * 1000, 'Ort ' || LEVEL, LEVEL,"
                + " DATE '2026-01-01' + LEVEL, 'N' FROM dual CONNECT BY LEVEL <= 205");
        aendere("UPDATE c1check SET titel = ?, schlagworte = ?, betrag = 12.5, tag = DATE '2026-02-03', fertig = 'J',"
                + " stimmung = 'bewegt', text = ? WHERE kennung = 'K001'", "Übergröße 100%_Rabatt \\ Ende",
                "Äpfel, Straße", "Zeile 1\nZeile 2 äöü");
        aendere("UPDATE c1check SET betrag = 1000000 WHERE kennung = 'K002'");
        aendere("UPDATE c1check SET ort = NULL, betrag = NULL, tag = NULL, fertig = NULL WHERE kennung = 'K003'");
        aendere("INSERT INTO c1check_fassung (medium_id, bezeichnung, hauptfassung, speicherart, url, dateiname, mime,"
                + " position) SELECT medium_id, 'Netz', 'J', 'URL', 'https://example.org/bild.jpg', 'bild.jpg',"
                + " 'image/jpeg', 1 FROM c1check WHERE kennung = 'K001'");
        aendere("INSERT INTO c1check_fassung (medium_id, bezeichnung, hauptfassung, speicherart, inhalt, dateiname, mime,"
                + " bytes, position) SELECT medium_id, 'Eingelagert', 'N', 'BLOB', TO_BLOB(HEXTORAW('616263')), 'abc.txt',"
                + " 'text/plain', 3, 2 FROM c1check WHERE kennung = 'K001'");
        aendere("INSERT INTO c1check_fassung (medium_id, bezeichnung, hauptfassung, speicherart, quelle_id, datei,"
                + " dateiname, position) SELECT m.medium_id, 'Verweis', 'N', 'BFILE', q.quelle_id, 'gibt_es_nicht.mp4',"
                + " 'gibt_es_nicht.mp4', 3 FROM c1check m CROSS JOIN mdb_quelle q WHERE m.kennung = 'K001'"
                + " AND q.name = 'MEDIEN'");
        aendere("INSERT INTO c1check_marke (medium_id, art, ab_ms, text) SELECT medium_id, 'KAPITEL', 61000, 'Ende'"
                + " FROM c1check WHERE kennung = 'K001'");
        aendere("INSERT INTO c1check_marke (medium_id, art, ab_ms, text) SELECT medium_id, 'TEXT', 1500, 'Hallo'"
                + " FROM c1check WHERE kennung = 'K001'");
        aendere("INSERT INTO c1check_marke (medium_id, art, ab_ms, text) SELECT medium_id, 'KAPITEL', 0, 'Anfang'"
                + " FROM c1check WHERE kennung = 'K001'");
        v.ref.commit();
        p.gleich(T + " angelegt und gefüllt", "205/3/3", eins("SELECT (SELECT COUNT(*) FROM c1check) || '/' || (SELECT"
                + " COUNT(*) FROM c1check_fassung) || '/' || (SELECT COUNT(*) FROM c1check_marke) FROM dual"));

        Stand st = s.jetzt("Katalog", BibliothekDienst::katalog);
        Mediatabelle tab = st.tabelle(T);
        p.pruefe("Katalog: angelegt, 205 Medien, fünf eigene Spalten", tab != null && tab.angelegt() && tab.medien() == 205
                && tab.spalten().size() == 5, String.valueOf(tab));

        // Seiten
        Seite eins = s.jetzt("Seite 1", a -> BibliothekDienst.liste(a, T, "", 0));
        Seite zwei = s.jetzt("Seite 2", a -> BibliothekDienst.liste(a, T, "", 1));
        Seite hinten = s.jetzt("Seite 9", a -> BibliothekDienst.liste(a, T, "", 9));
        p.gleich("Seite 1 von 2", "200 · 1–200 von 205 · 2 · K001 … K200", eins.eintraege().size() + " · " + eins.bereich()
                + " · " + eins.seiten() + " · " + eins.eintraege().get(0).kennung() + " … "
                + eins.eintraege().get(eins.eintraege().size() - 1).kennung());
        p.gleich("Seite 2 von 2", "5 · 201–205 von 205 · K201 … K205", zwei.eintraege().size() + " · " + zwei.bereich()
                + " · " + zwei.eintraege().get(0).kennung() + " … " + zwei.eintraege().get(zwei.eintraege().size() - 1)
                .kennung());
        p.gleich("eine Seite hinter dem Ende liefert die letzte", "1 · 5", hinten.nummer() + " · "
                + hinten.eintraege().size());
        p.gleich("Liste: Fassungen und Speicherarten", "3 · BFILE BLOB URL · 0 · null", eins.eintraege().get(0).fassungen()
                + " · " + eins.eintraege().get(0).speicherarten() + " · " + eins.eintraege().get(1).fassungen() + " · "
                + eins.eintraege().get(1).speicherarten());

        // Suche
        suche("zehner", 20, "in den Schlagworten");
        suche("zehner titel", 20, "zwei Worte, Schlagworte und Titel");
        suche("zehner 20", 3, "zwei Worte: K020, K120, K200");
        suche("übergröße", 1, "klein getippt, mit Umlaut und ß");
        suche("ÄPFEL straße", 1, "groß getippt, Schlagworte");
        suche("%", 1, "% ist ein gewöhnliches Zeichen");
        suche("_", 1, "_ ist ein gewöhnliches Zeichen");
        suche("\\", 1, "\\ ist ein gewöhnliches Zeichen");
        suche("100%_rabatt", 1, "alles zusammen");
        suche("k2", 6, "in der Kennung: K200 bis K205");
        suche("nirgends", 0, "ohne Treffer");

        // Medium mit allem
        long id1 = eins.eintraege().get(0).id();
        Medium m = s.jetzt("Medium K001", a -> BibliothekDienst.medium(a, tab, id1));
        p.gleich("K001: Kern", "K001 · Übergröße 100%_Rabatt \\ Ende · BILD · 1000 · Äpfel, Straße", m.kennung() + " · "
                + m.titel() + " · " + m.art() + " · " + m.dauerMs() + " · " + m.schlagworte());
        p.gleich("K001: eigene Spalten – Text, Zahl mit Komma, Datum, Ja/Nein, Auswahl (später hinzugefügt)",
                "Ort=Ort 1, Betrag=12,5, Tag=03.02.2026, Fertig=Ja, Stimmung=bewegt", werte(m));
        p.pruefe("K001: ohne Textdatei, geändert nach dem Anlegen", !m.mitTextdatei() && m.textQuelle() == null
                && m.angelegt() != null && m.geaendert() != null, m.angelegt() + " · " + m.geaendert());
        p.gleich("K001: Text mit Zeilenwechsel und Umlauten", "Zeile 1\nZeile 2 äöü · 19", m.text() + " · "
                + m.textZeichen());
        List<String> fas = new ArrayList<>();
        for (Fassung f : m.fassungen()) {
            fas.add(f.bezeichnung() + "/" + f.speicherart() + "/" + f.haupt() + "/" + f.ort() + "/" + f.bytes());
        }
        p.gleich("K001: drei Fassungen in ihrer Reihenfolge, je Speicherart der Ort", "Netz/URL/true/"
                + "https://example.org/bild.jpg/null, Eingelagert/BLOB/false/in der Datenbank · abc.txt/3,"
                + " Verweis/BFILE/false/MEDIEN / gibt_es_nicht.mp4/null", String.join(", ", fas));
        List<String> mar = new ArrayList<>();
        for (Marke k : m.marken()) {
            mar.add(k.art() + " " + k.abMs() + " " + k.text());
        }
        p.gleich("K001: Marken nach der Zeit", "KAPITEL 0 Anfang, TEXT 1500 Hallo, KAPITEL 61000 Ende",
                String.join(", ", mar));

        long id2 = eins.eintraege().get(1).id();
        long id3 = eins.eintraege().get(2).id();
        Medium m2 = s.jetzt("Medium K002", a -> BibliothekDienst.medium(a, tab, id2));
        Medium m3 = s.jetzt("Medium K003", a -> BibliothekDienst.medium(a, tab, id3));
        p.gleich("K002: große Zahl ohne Exponent, Nein, keine Auswahl", "Ort=Ort 2, Betrag=1000000, Tag=03.01.2026,"
                + " Fertig=Nein, Stimmung=null", werte(m2));
        p.pruefe("K002: ohne Fassungen, Marken und Text", m2.fassungen().isEmpty() && m2.marken().isEmpty()
                && m2.text() == null && m2.textZeichen() == 0 && m2.geaendert() != null, null);
        p.gleich("K003: leere Werte bleiben leer", "Ort=null, Betrag=null, Tag=null, Fertig=null, Stimmung=null", werte(m3));
        p.pruefe("ein Medium, das es nicht gibt: null", s.jetzt("Medium", a -> BibliothekDienst.medium(a, tab, -1))
                == null, null);
    }

    private void suche(String worte, long erwartet, String was) throws Exception {
        Seite se = s.jetzt("Suche", a -> BibliothekDienst.liste(a, T, worte, 0));
        p.gleich("Suche „" + worte + "“ – " + was, erwartet, se.treffer());
    }

    private static String werte(Medium m) {
        List<String> l = new ArrayList<>();
        for (Wert w : m.eigene()) {
            l.add(w.titel() + "=" + w.text());
        }
        return String.join(", ", l);
    }

    // ================================================================ 4 Modul

    private void modul(boolean probedaten) throws Exception {
        C1Zugang.Melder melder = C1SmokeTest.melder(p);
        if (probedaten && !"0".equals(eins("SELECT COUNT(*) FROM erklaervideo"))) {
            long medien = Long.parseLong(eins("SELECT COUNT(*) FROM erklaervideo"));
            String kennung = eins("SELECT kennung FROM erklaervideo ORDER BY CASE WHEN kennung = 'VIDEOS_CTX/E01'"
                    + " THEN 0 ELSE 1 END, kennung, medium_id FETCH FIRST 1 ROW ONLY");
            C1Zugang.Befund b = C1Zugang.amSchema(s, E, kennung, "rundgang", "c1_check_bibliothek.png", melder);
            if (b == null) {
                p.info("kein Bildschirm – Modul nicht geprüft");
                return;
            }
            p.pruefe("ERKLAERVIDEO im Modul: Liste gelesen, ohne Meldung", b.treffer() == medien
                    && b.medien() == Math.min(medien, BibliothekDienst.JE_SEITE) && b.meldung().isBlank(), b.bereich()
                    + (b.meldung().isBlank() ? "" : " · " + b.meldung()));
            p.gleich("ERKLAERVIDEO im Modul: gewähltes Medium", kennung, b.kennung());
            p.gleich("ERKLAERVIDEO im Modul: Fassungen/Marken/Zeichen wie in der Tabelle", eins("SELECT (SELECT COUNT(*)"
                    + " FROM erklaervideo_fassung f WHERE f.medium_id = m.medium_id) || '/' || (SELECT COUNT(*) FROM"
                    + " erklaervideo_marke k WHERE k.medium_id = m.medium_id) || '/' || DBMS_LOB.GETLENGTH(m.text)"
                    + " FROM erklaervideo m WHERE m.kennung = ?", kennung), b.fassungen() + "/" + b.marken() + "/"
                    + b.textZeichen());
            p.gleich("ERKLAERVIDEO im Modul: Suche „rundgang“", Long.parseLong(eins("SELECT COUNT(*) FROM erklaervideo"
                    + " WHERE UPPER(kennung) LIKE '%RUNDGANG%' OR UPPER(titel) LIKE '%RUNDGANG%' OR UPPER(schlagworte)"
                    + " LIKE '%RUNDGANG%'")), (long) b.trefferSuche());
            p.info("Kopf: " + b.kopfName() + " · " + b.kopfZeile());
            p.info("Modul geöffnet und gelesen in " + b.msListe() + " ms (Katalog, Seite, erstes Medium), Medium gewählt"
                    + " und gelesen in " + b.msMedium() + " ms");
        }
        C1Zugang.Befund c = C1Zugang.amSchema(s, T, "K001", "zehner", null, melder);
        if (c == null) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        p.gleich(T + " im Modul: zwei Seiten", "200 · 1–200 von 205 · Seite 1 von 2", c.medien() + " · " + c.bereich());
        p.gleich(T + " im Modul: K001 mit drei Fassungen, drei Marken, fünf eigenen Spalten", "K001 · 3 · 3 · 5",
                c.kennung() + " · " + c.fassungen() + " · " + c.marken() + " · " + c.eigene());
        p.gleich(T + " im Modul: Suche „zehner“", "20 · 1–20 von 20", c.trefferSuche() + " · " + c.bereichSuche());
    }

    // ================================================================ Hilfen

    private static String leer(Object o) {
        return o == null ? "" : o.toString();
    }

    private static String abweichung(List<String> soll, List<String> ist) {
        for (int i = 0; i < Math.max(soll.size(), ist.size()); i++) {
            String a = i < soll.size() ? soll.get(i) : "(fehlt)";
            String b = i < ist.size() ? ist.get(i) : "(fehlt)";
            if (!a.equals(b)) {
                return "Stelle " + (i + 1) + ": soll „" + a + "“, ist „" + b + "“";
            }
        }
        return ist.size() + " Zeilen";
    }

    private void aendere(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            ps.executeUpdate();
        }
    }

    private String eins(String sql, Object... binde) throws SQLException {
        try (PreparedStatement ps = v.ref.prepareStatement(sql)) {
            for (int i = 0; i < binde.length; i++) {
                ps.setObject(i + 1, binde[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }
}
