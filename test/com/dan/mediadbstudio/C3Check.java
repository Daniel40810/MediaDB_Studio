package com.dan.mediadbstudio;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Wert;
import com.dan.mediadbstudio.bibliothek.C3Zugang;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.bibliothek.Textdatei;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.verbindung.Abfrage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stufe C3 – die Textdatei gegen PDBORCL, mit der Datenschicht des Studios, als MEDIADB.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.4.1: Stand, Version, die vier neuen Unterprogramme, alles gültig.</li>
 *   <li>Kopie nach MEDIEN: eine Folge aus einer Quelle, die nur gelesen wird, in eine eigene Mediatabelle laden,
 *       kopieren, umhängen; der Lader lässt das umgehängte Medium danach in Ruhe.</li>
 *   <li>Speichern: Titel, Kapitel und eigene Spalte ändern, Umlaute, ein langer Text; was die Datenbank ablehnt,
 *       und dass die Datei danach wieder ist, wie sie war.</li>
 *   <li>Textdatei anlegen: Vorschlag aus dem Datensatz, anlegen, Datensatz unverändert; Verweise bleiben frei.</li>
 *   <li>Der Editor an der Datenbank.</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Voraussetzung: {@code db/nachtrag_0.4.1.sql} ist als MEDIADB gelaufen. Der Lauf legt die Mediatabelle
 * {@code C3CHECK} an und entfernt sie wieder. Er schreibt Dateien {@code c3check_*.txt} in den Ordner der Quelle
 * MEDIEN und löscht sie am Ende. Die Ordner der Erklärvideos werden nur gelesen; an ERKLAERVIDEO ändert er
 * nichts.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/c3_check.txt}.</p>
 */
public final class C3Check {

    private static final String PROTOKOLL = "c3_check.txt";
    private static final String T = "C3CHECK";
    private static final String KOPIE = "c3check_e01.txt";

    private final Pruefer p = new Pruefer("MediaDB_Studio · C3 Check – Textdatei gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private Mediatabelle tab;
    private String letzte;

    public static void main(String[] args) {
        System.exit(new C3Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "C3 Check");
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
            p.abschnitt("1 Schema-Nachtrag 0.4.1");
            String stand = eins("SELECT mdb_info.stand FROM dual");
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand)) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.4.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("MDB_MEDIEN: die vier Unterprogramme zur Textdatei", "4", eins("SELECT COUNT(DISTINCT procedure_name)"
                    + " FROM user_procedures WHERE object_name = 'MDB_MEDIEN' AND procedure_name IN ('TEXT_VORSCHLAG',"
                    + " 'TEXT_ANLEGEN', 'TEXT_SPEICHERN', 'TEXT_KOPIEREN')"));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status <>"
                    + " 'VALID'"));
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            s.jetzt("anlegen", a -> {
                TabellenDienst.entwerfen(a, T, "C3 Check", "Wird vom C3Check angelegt und wieder entfernt.");
                TabellenDienst.spalte(a, T, new Spalte("REIHE", "Reihe", "TEXT", 100, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("ERSTELLT", "Erstellt am", "DATUM", null, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("BETRAG", "Betrag", "ZAHL", null, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("FERTIG", "Fertig", "JANEIN", null, false, null, 0, false));
                TabellenDienst.anlegen(a, T);
                return null;
            });
            tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
            boolean folge = "1".equals(eins("SELECT mdb_datei.vorhanden('VIDEOS_CTX', 'e01_ctx_rundgang.txt') FROM dual"))
                    && "1".equals(eins("SELECT mdb_datei.vorhanden('VIDEOS_CTX', 'e01_ctx_rundgang.mp4') FROM dual"));
            if (folge) {
                schritt("2 Kopie nach MEDIEN", this::kopie);
                schritt("3 Speichern", this::speichern);
            } else {
                p.abschnitt("2 Kopie nach MEDIEN");
                p.info("Die Folge e01_ctx_rundgang liegt nicht in der Quelle VIDEOS_CTX – Abschnitte 2 und 3 übersprungen.");
            }
            schritt("4 Textdatei anlegen", this::anlegen);
            schritt("5 Der Editor an der Datenbank", this::editor);
            p.abschnitt("6 Nichts geblieben");
            aufraeumen(false);
            p.gleich("Mediatabellen und Objekte vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
            }
            p.gleich("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht", "0/0/0", eins("SELECT"
                    + " mdb_datei.vorhanden('MEDIEN', '" + KOPIE + "') || '/' || mdb_datei.vorhanden('MEDIEN',"
                    + " 'c3check_neu.txt') || '/' || mdb_datei.vorhanden('MEDIEN', 'c3check_editor.txt') FROM dual"));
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

    /** Entfernt die Mediatabelle des Laufs und seine Dateien im Ordner der Quelle MEDIEN. */
    private void aufraeumen(boolean melden) throws Exception {
        v.ref.rollback();
        s.jetzt("zurück", a -> a.ausfuehren("ROLLBACK"));
        if (!"0".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = '" + T + "'"))) {
            s.jetzt("aufräumen", a -> {
                TabellenDienst.entfernen(a, T, true);
                return null;
            });
            if (melden) {
                p.info("Rest eines früheren Laufs entfernt: " + T);
            }
        }
        String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = 'MEDIEN'");
        File[] reste = pfad == null ? null : new File(pfad).listFiles((d, n) -> n.startsWith("c3check_")
                && n.endsWith(".txt"));
        if (reste != null) {
            for (File f : reste) {
                if (!f.delete()) {
                    // die Datei gehört dem Datenbankdienst: dann löscht er sie
                    loescheUeberDatenbank(f.getName());
                }
                if (melden && !f.exists()) {
                    p.info("Datei eines früheren Laufs gelöscht: " + f.getName());
                }
            }
        }
    }

    private void loescheUeberDatenbank(String datei) {
        try (java.sql.CallableStatement cs = v.ref.prepareCall("DECLARE l_verz VARCHAR2(128); BEGIN SELECT verzeichnis"
                + " INTO l_verz FROM mdb_quelle WHERE name = 'MEDIEN'; UTL_FILE.FREMOVE(l_verz, ?); END;")) {
            cs.setString(1, datei);
            cs.execute();
        } catch (SQLException x) {
            p.info("Die Datei " + datei + " ließ sich nicht löschen: " + Protokoll.kurz(x));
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

    // ================================================================ 2 Kopie

    private void kopie() throws Exception {
        String geladen = lade("e01_ctx_rundgang.txt");
        long id = id("VIDEOS_CTX/E01");
        Medium vor = lies(id);
        p.gleich("die Folge aus der Quelle VIDEOS_CTX geladen (nur lesen)", "GELADEN · VIDEOS_CTX · e01_ctx_rundgang.txt ·"
                + " FILM · 2", geladen + " · " + vor.textQuelle() + " · " + vor.textDatei() + " · " + vor.art() + " · "
                + vor.fassungen().size());
        ab(20905, "die Textdatei in einer Quelle speichern, die nur gelesen wird", a -> MedienDienst.textSpeichern(a, T, id,
                vor.text()));
        String name = s.jetzt("kopieren", a -> MedienDienst.textKopieren(a, T, id, "MEDIEN", KOPIE));
        Medium nach = lies(id);
        p.gleich("Kopie angelegt, das Medium hängt an ihr; Kennung, Titel und Art bleiben", KOPIE + " · MEDIEN · " + KOPIE
                + " · " + vor.kennung() + " · " + vor.titel() + " · FILM", name + " · " + nach.textQuelle() + " · "
                + nach.textDatei() + " · " + nach.kennung() + " · " + nach.titel() + " · " + nach.art());
        p.pruefe("die Kopie nennt ihr Medium und ihre Dateien mit Quelle", nach.text().startsWith("MEDIUM: VIDEOS_CTX/E01")
                && nach.text().contains("DATEI: VIDEOS_CTX/e01_ctx_rundgang.mp4")
                && nach.text().contains("DATEI_OHNE_STIMME: VIDEOS_CTX/e01_ctx_rundgang_ohne_stimme.mp4")
                && nach.text().length() > vor.text().length(), nach.text().lines().limit(2).toList().toString());
        p.gleich("die Fassungen sind dieselben geblieben: Nummern, Quelle, Größe", fassungen(vor), fassungen(nach));
        p.gleich("Marken und eigene Spalten wie vorher", vor.marken().size() + " · " + werte(vor), nach.marken().size()
                + " · " + werte(nach));
        p.gleich("die Datei liegt in MEDIEN, ihre SHA-256 steht beim Medium", "1 · " + nach.textSha256(), eins("SELECT"
                + " mdb_datei.vorhanden('MEDIEN', '" + KOPIE + "') || ' · ' || mdb_datei.sha256('MEDIEN', '" + KOPIE + "')"
                + " FROM dual"));
        ab(20906, "die Kopie auf sich selbst kopieren", a -> MedienDienst.textKopieren(a, T, id, "MEDIEN", KOPIE));
        ab(20905, "in eine Quelle kopieren, die nur gelesen wird", a -> MedienDienst.textKopieren(a, T, id, "VIDEOS_CTX",
                "c3check_x.txt"));
        String wieder = lade("e01_ctx_rundgang.txt");
        Medium danach = lies(id);
        p.gleich("der Lader lässt das umgehängte Medium in Ruhe, wenn er die alte Datei wieder liest", "UNVERAENDERT ·"
                + " MEDIEN · " + KOPIE + " · 1", wieder + " · " + danach.textQuelle() + " · " + danach.textDatei() + " · "
                + eins("SELECT COUNT(*) FROM c3check"));
    }

    // ================================================================ 3 Speichern

    private void speichern() throws Exception {
        long id = id("VIDEOS_CTX/E01");
        Medium vor = lies(id);
        Textdatei t = Textdatei.lesen(vor.text());
        List<Textdatei.Kopf> koepfe = new ArrayList<>(t.koepfe());
        setze(koepfe, "TITEL", "Rundgang für Überflieger – äöüß €");
        setze(koepfe, "REIHE", "C3 Check");
        setze(koepfe, "ERSTELLT", "2026-12-25");
        setze(koepfe, "BETRAG", "12,5");
        setze(koepfe, "FERTIG", "ja");
        List<Textdatei.Kapitel> kapitel = new ArrayList<>(t.kapitel());
        kapitel.add(new Textdatei.Kapitel("1:10", "Abspann"));
        List<Textdatei.Teil> teile = new ArrayList<>();
        for (Textdatei.Teil teil : t.teile()) {
            teile.add(teil.name().equals(Textdatei.KAPITEL) ? new Textdatei.Teil(teil.name(), Textdatei.kapiteltext(kapitel))
                    : teil);
        }
        String neu = new Textdatei(koepfe, teile).schreiben();
        long t0 = System.nanoTime();
        String erg = s.jetzt("speichern", a -> MedienDienst.textSpeichern(a, T, id, neu));
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        Medium nach = lies(id);
        p.gleich("gespeichert und neu geladen: Titel mit Umlauten, eigene Spalten aus den Kopfzeilen", "AKTUALISIERT ·"
                + " Rundgang für Überflieger – äöüß € · C3 Check · 25.12.2026 · 12,5 · Ja", erg + " · " + nach.titel()
                + " · " + nach.wert("REIHE").text() + " · " + nach.wert("ERSTELLT").text() + " · "
                + nach.wert("BETRAG").text() + " · " + nach.wert("FERTIG").text());
        p.pruefe("der Text beim Medium ist der gespeicherte; die Datei hat dieselbe SHA-256", neu.equals(nach.text())
                && nach.textSha256().equals(eins("SELECT mdb_datei.sha256('MEDIEN', '" + KOPIE + "') FROM dual")),
                nach.textZeichen() + " Zeichen");
        p.gleich("ein Kapitel mehr, die Fassungen unberührt", (vor.kapitel() + 1) + " · " + fassungen(vor), nach.kapitel()
                + " · " + fassungen(nach));
        p.info("Textdatei gespeichert und Medium neu geladen in " + ms + " ms (zwei Filme mit zusammen "
                + MedienDienst.groesse(nach.fassungen().stream().mapToLong(f -> f.bytes() == null ? 0 : f.bytes()).sum())
                + " neu vermessen)");
        p.gleich("derselbe Text noch einmal: unverändert", "UNVERAENDERT", s.jetzt("speichern",
                a -> MedienDienst.textSpeichern(a, T, id, neu)));

        String sha = nach.textSha256();
        ab(20930, "ein Text, der nach seinen Kopfzeilen zu einem anderen Medium gehört", a -> MedienDienst.textSpeichern(a,
                T, id, neu.replace("MEDIUM: VIDEOS_CTX/E01", "MEDIUM: VIDEOS_CTX/E99")));
        List<Textdatei.Kopf> falsch = new ArrayList<>(koepfe);
        setze(falsch, "ERSTELLT", "bald");
        String keinDatum = new Textdatei(falsch, teile).schreiben();
        ab(20922, "ein Datum, das keines ist", a -> MedienDienst.textSpeichern(a, T, id, keinDatum));
        ab(20923, "eine Datei, die es nicht gibt", a -> MedienDienst.textSpeichern(a, T, id, neu.replace(
                "DATEI: VIDEOS_CTX/e01_ctx_rundgang.mp4", "DATEI: VIDEOS_CTX/c3check_gibt_es_nicht.mp4")));
        ab(20901, "eine Datei in einer Quelle, die es nicht gibt", a -> MedienDienst.textSpeichern(a, T, id, neu.replace(
                "DATEI: VIDEOS_CTX/", "DATEI: GIBTSNICHT/")));
        ab(20921, "ein leerer Text", a -> MedienDienst.textSpeichern(a, T, id, ""));
        Medium danach = lies(id);
        p.pruefe("nach den abgelehnten Versuchen: Medium unverändert, und die Datei ist wieder, wie sie war",
                neu.equals(danach.text()) && sha.equals(danach.textSha256()) && sha.equals(eins("SELECT"
                        + " mdb_datei.sha256('MEDIEN', '" + KOPIE + "') FROM dual")), danach.titel());

        String lang = neu + "\n== ANMERKUNG ==\n" + "Zeile mit Umlauten: äöü ÄÖÜ ß € – und noch etwas Text dazu.\n".repeat(1000);
        String erg2 = s.jetzt("speichern", a -> MedienDienst.textSpeichern(a, T, id, lang));
        Medium gross = lies(id);
        p.pruefe("ein langer Text (über 60 000 Zeichen) geht ganz hinüber und kommt gleich zurück", "AKTUALISIERT".equals(erg2)
                && lang.length() > 60_000 && gross.text().equals(lang), gross.textZeichen() + " Zeichen");
    }

    // ================================================================ 4 Anlegen

    private void anlegen() throws Exception {
        Map<String, String> werte = new LinkedHashMap<>();
        werte.put("REIHE", "Hafen");
        werte.put("ERSTELLT", "24.12.2026");
        werte.put("BETRAG", "12,5");
        werte.put("FERTIG", "N");
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("c3check_neu", "Mole im Nebel", "BILD",
                "hafen, nebel", "de", 72_300L), werte, Inhalt.adresse("Original", "https://example.org/mole.jpg"), null));
        Medium vor = lies(id);
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, id));
        p.gleich("Vorschlag aus dem Datensatz", "MEDIUM: c3check_neu\nTITEL: Mole im Nebel\nART: BILD\nDAUER_S: 72.3\n"
                + "SPRACHE: de\nSCHLAGWORTE: hafen, nebel\nREIHE: Hafen\nERSTELLT: 2026-12-24\nBETRAG: 12.5\nFERTIG: N\n\n"
                + "== KURZBESCHREIBUNG ==\n", vorschlag);
        ab(20932, "speichern, bevor es eine Textdatei gibt", a -> MedienDienst.textSpeichern(a, T, id, vorschlag));
        ab(20932, "kopieren, bevor es eine Textdatei gibt", a -> MedienDienst.textKopieren(a, T, id, null, null));
        String name = s.jetzt("anlegen", a -> MedienDienst.textAnlegen(a, T, id, vorschlag));
        Medium nach = lies(id);
        p.gleich("Textdatei angelegt: Name aus der Kennung, Quelle MEDIEN", "c3check_neu.txt · MEDIEN · c3check_neu.txt ·"
                + " 1", name + " · " + nach.textQuelle() + " · " + nach.textDatei() + " · " + eins("SELECT"
                + " mdb_datei.vorhanden('MEDIEN', 'c3check_neu.txt') FROM dual"));
        p.gleich("der Datensatz ist derselbe geblieben: Kern und eigene Spalten", kern(vor) + " · " + werte(vor), kern(nach)
                + " · " + werte(nach));
        p.gleich("seine Fassung auch", fassungen(vor), fassungen(nach));
        ab(20932, "noch einmal anlegen", a -> MedienDienst.textAnlegen(a, T, id, vorschlag));
        if ("1".equals(eins("SELECT mdb_datei.vorhanden('MEDIEN', '" + KOPIE + "') FROM dual"))) {
            ab(20931, "auf eine Datei kopieren, die es am Ziel schon gibt", a -> MedienDienst.textKopieren(a, T, id,
                    "MEDIEN", KOPIE));
        }
        ab(20927, "den Kern jetzt noch von Hand ändern", a -> MedienDienst.aendern(a, T, id, new Kern("c3check_neu", "x",
                null, null, null, null), Map.of()));
        long zweite = s.jetzt("Fassung", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse("Klein",
                "https://example.org/klein.jpg"), null));
        s.jetzt("Hauptfassung", a -> {
            MedienDienst.fassungHaupt(a, T, zweite);
            return null;
        });
        p.gleich("die Textdatei nennt keine Dateien: Hauptfassung und Fassungen bleiben frei", "Klein", eins("SELECT"
                + " MAX(bezeichnung) FROM c3check_fassung WHERE medium_id = ? AND hauptfassung = 'J'", id));
        String geaendert = vorschlag.replace("TITEL: Mole im Nebel", "TITEL: Mole am Abend").replace("FERTIG: N", "FERTIG: J");
        p.gleich("und die neue Textdatei lässt sich speichern", "AKTUALISIERT · Mole am Abend · Ja · BILD · Klein",
                s.jetzt("speichern", a -> MedienDienst.textSpeichern(a, T, id, geaendert)) + " · " + lies(id).titel() + " · "
                        + lies(id).wert("FERTIG").text() + " · " + lies(id).art() + " · " + eins("SELECT MAX(bezeichnung)"
                        + " FROM c3check_fassung WHERE medium_id = ? AND hauptfassung = 'J'", id));
    }

    // ================================================================ 5 Editor

    private void editor() throws Exception {
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("c3check_editor", "Für den Editor", "TON",
                null, null, null), Map.of(), Inhalt.ohne(), null));
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, id));
        s.jetzt("anlegen", a -> MedienDienst.textAnlegen(a, T, id, vorschlag));
        String aus = C3Zugang.editorAmSchema(s, T, id, "TITEL", "Im Editor geändert");
        if (aus == null) {
            p.info("kein Bildschirm – Editor nicht geprüft");
            return;
        }
        p.gleich("Editor zum Bearbeiten: Titel im Formular geändert, gespeichert", "BEARBEITEN|Textdatei gespeichert,"
                + " c3check_editor neu geladen. · Im Editor geändert · TON", aus + " · " + lies(id).titel() + " · "
                + lies(id).art());
    }

    // ================================================================ Hilfen

    private interface Aufruf {
        void tun(Abfrage a) throws Exception;
    }

    /** Erwartet, dass die Datenbank mit ORA-{@code code} ablehnt. */
    private void ab(int code, String was, Aufruf r) {
        letzte = "lief ohne Fehler durch";
        boolean ok = false;
        try {
            s.jetzt("C3 Check", a -> {
                r.tun(a);
                return null;
            });
        } catch (Exception x) {
            Throwable t = x;
            while (t != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            letzte = Protokoll.kurz(t == null ? x : t);
            ok = t != null && ((SQLException) t).getErrorCode() == code;
        }
        p.pruefe("abgelehnt mit ORA-" + code + ": " + was, ok, letzte);
    }

    /** Lädt eine Textdatei aus VIDEOS_CTX mit dem Lader in die Mediatabelle des Laufs. */
    private String lade(String datei) throws Exception {
        return s.jetzt("laden", a -> {
            String erg = a.aufruf("BEGIN ? := mdb_laden.medium(?, 'VIDEOS_CTX', ?); END;", cs -> {
                cs.registerOutParameter(1, java.sql.Types.VARCHAR);
                cs.setString(2, T);
                cs.setString(3, datei);
                cs.execute();
                return cs.getString(1);
            }, T, datei);
            a.ausfuehren("COMMIT");
            return erg;
        });
    }

    private Medium lies(long id) throws Exception {
        return s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
    }

    private long id(String kennung) throws SQLException {
        return Long.parseLong(eins("SELECT medium_id FROM c3check WHERE kennung = ?", kennung));
    }

    /** Setzt eine Kopfzeile: ersetzt sie, wo sie steht, sonst kommt sie ans Ende. */
    private static void setze(List<Textdatei.Kopf> koepfe, String name, String wert) {
        for (int i = 0; i < koepfe.size(); i++) {
            if (koepfe.get(i).name().equals(name)) {
                koepfe.set(i, new Textdatei.Kopf(name, wert));
                return;
            }
        }
        koepfe.add(new Textdatei.Kopf(name, wert));
    }

    private static String kern(Medium m) {
        return m.kennung() + "/" + m.titel() + "/" + m.art() + "/" + m.schlagworte() + "/" + m.sprache() + "/" + m.dauerMs();
    }

    private static String werte(Medium m) {
        List<String> l = new ArrayList<>();
        for (Wert w : m.eigene()) {
            l.add(w.titel() + "=" + w.text());
        }
        return String.join(", ", l);
    }

    private static String fassungen(Medium m) {
        List<String> l = new ArrayList<>();
        for (Fassung f : m.fassungen()) {
            l.add(f.id() + ":" + f.bezeichnung() + "/" + f.speicherart() + "/" + f.haupt() + "/" + f.quelle() + "/"
                    + f.bytes());
        }
        return String.join(", ", l);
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
