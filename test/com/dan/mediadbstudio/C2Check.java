package com.dan.mediadbstudio;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Wert;
import com.dan.mediadbstudio.bibliothek.C2Zugang;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Spalte;
import com.dan.mediadbstudio.verbindung.Abfrage;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Stufe C2 – Medien und Fassungen gegen PDBORCL, mit der Datenschicht des Studios ({@link MedienDienst}), als MEDIADB.
 *
 * <ol>
 *   <li>Schema-Nachtrag 0.4.0: Stand, Version, das Paket {@code MDB_MEDIEN} mit seinen elf Unterprogrammen, alles
 *       gültig.</li>
 *   <li>Medium anlegen: alle Arten eigener Spalten, was die Datenbank ablehnt, und dass danach nichts geblieben ist.</li>
 *   <li>Medium ändern.</li>
 *   <li>Fassungen in allen drei Speicherarten: eingelagert mit Größe und SHA-256 gegen die Datei, Verweis, Adresse;
 *       umbenennen, Hauptfassung, entfernen.</li>
 *   <li>Ein Medium mit Textdatei: was gesperrt ist und was geht.</li>
 *   <li>Löschen: Fassungen und Marken gehen mit.</li>
 *   <li>Maske und Modul an der Datenbank.</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Voraussetzung: {@code db/nachtrag_0.4.1.sql} ist als MEDIADB gelaufen. Der Lauf legt die Mediatabelle
 * {@code C2CHECK} an und entfernt sie wieder; an ERKLAERVIDEO ändert er nichts.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/c2_check.txt}.</p>
 */
public final class C2Check {

    private static final String PROTOKOLL = "c2_check.txt";
    private static final String T = "C2CHECK";

    private final Pruefer p = new Pruefer("MediaDB_Studio · C2 Check – Medien und Fassungen gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private Mediatabelle tab;
    private File ordner;
    private String letzte;

    public static void main(String[] args) {
        System.exit(new C2Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "C2 Check");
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
            ordner = Files.createTempDirectory("mediadbstudio-c2check-").toFile();
            p.abschnitt("1 Schema-Nachtrag 0.4.0");
            String stand = eins("SELECT mdb_info.stand FROM dual");
            p.gleich("mdb_info.version", Version.SCHEMA_ERWARTET, eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND, stand)) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.4.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("MDB_MEDIEN: die elf Unterprogramme aus C2", "11", eins("SELECT COUNT(DISTINCT procedure_name) FROM"
                    + " user_procedures WHERE object_name = 'MDB_MEDIEN' AND procedure_name IN ('WERT', 'WERTE_VERWERFEN',"
                    + " 'ANLEGEN', 'AENDERN', 'LOESCHEN', 'FASSUNG_VERWEIS', 'FASSUNG_ADRESSE', 'FASSUNG_INHALT',"
                    + " 'FASSUNG_AENDERN', 'FASSUNG_HAUPT', 'FASSUNG_ENTFERNEN')"));
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status <>"
                    + " 'VALID'"));
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;
            s.jetzt("anlegen", a -> {
                TabellenDienst.entwerfen(a, T, "C2 Check", "Wird vom C2Check angelegt und wieder entfernt.");
                TabellenDienst.spalte(a, T, new Spalte("ORT", "Ort", "TEXT", 20, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("BETRAG", "Betrag", "ZAHL", null, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("TAG", "Tag", "DATUM", null, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("FERTIG", "Fertig", "JANEIN", null, false, null, 0, false));
                TabellenDienst.spalte(a, T, new Spalte("STIMMUNG", "Stimmung", "AUSWAHL", null, false, "ruhig|bewegt", 0,
                        false));
                TabellenDienst.spalte(a, T, new Spalte("MUSS", "Muss sein", "TEXT", 50, true, null, 0, false));
                TabellenDienst.anlegen(a, T);
                return null;
            });
            tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
            schritt("2 Medium anlegen", this::anlegen);
            schritt("3 Medium ändern", this::aendern);
            schritt("4 Fassungen", this::fassungen);
            schritt("5 Medium mit Textdatei", this::textdatei);
            schritt("6 Löschen", this::loeschen);
            schritt("7 Maske und Modul an der Datenbank", this::oberflaeche);
            p.abschnitt("8 Nichts geblieben");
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

    // ================================================================ 2 Anlegen

    private void anlegen() throws Exception {
        Map<String, String> werte = new LinkedHashMap<>();
        werte.put("MUSS", "ja");
        werte.put("ORT", "Hafen");
        werte.put("BETRAG", "12,5");
        werte.put("TAG", "24.12.2026");
        werte.put("FERTIG", "J");
        werte.put("STIMMUNG", "bewegt");
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("  K1 ", "Mole im Nebel", null, "hafen, nebel",
                "de", 72_300L), werte, Inhalt.ohne(), null));
        p.gleich("angelegt und festgeschrieben: die andere Verbindung sieht es", "1/" + id, eins("SELECT COUNT(*) || '/' ||"
                + " MAX(medium_id) FROM c2check"));
        Medium m = lies(id);
        p.gleich("Kern: Kennung getrimmt, ohne Art SONSTIGES", "K1 · Mole im Nebel · SONSTIGES · hafen, nebel · de · 72300",
                m.kennung() + " · " + m.titel() + " · " + m.art() + " · " + m.schlagworte() + " · " + m.sprache() + " · "
                        + m.dauerMs());
        p.gleich("eigene Spalten aller Arten", "Ort=Hafen, Betrag=12,5, Tag=24.12.2026, Fertig=Ja, Stimmung=bewegt,"
                + " Muss sein=ja", werte(m));
        p.pruefe("ohne Textdatei, ohne Fassungen und Marken", !m.mitTextdatei() && m.fassungen().isEmpty()
                && m.marken().isEmpty(), null);

        long id2 = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("K2", "Zweites", "BILD", null, null, null),
                Map.of("MUSS", "x", "TAG", "2026-02-03", "BETRAG", "3.25", "FERTIG", "nein"), Inhalt.ohne(), null));
        p.gleich("Datum JJJJ-MM-TT, Zahl mit Punkt, „nein“; die übrigen Spalten leer", "Ort=null, Betrag=3,25,"
                + " Tag=03.02.2026, Fertig=Nein, Stimmung=null, Muss sein=x · BILD", werte(lies(id2)) + " · "
                + lies(id2).art());

        Kern k = new Kern("K3", "Drittes", null, null, null, null);
        ab(20926, "dieselbe Kennung noch einmal", a -> MedienDienst.anlegen(a, T, new Kern("K1", "x", null, null, null,
                null), Map.of("MUSS", "x"), Inhalt.ohne(), null));
        ab(20922, "ohne die Pflichtspalte", a -> MedienDienst.anlegen(a, T, k, Map.of("ORT", "x"), Inhalt.ohne(), null));
        ab(20922, "Text länger als die Spalte", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x", "ORT",
                "x".repeat(21)), Inhalt.ohne(), null));
        ab(20922, "keine Zahl", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x", "BETRAG", "zwölf"), Inhalt.ohne(),
                null));
        ab(20922, "ein Datum, das es nicht gibt", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x", "TAG",
                "31.02.2026"), Inhalt.ohne(), null));
        ab(20922, "weder Ja noch Nein", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x", "FERTIG", "vielleicht"),
                Inhalt.ohne(), null));
        ab(20922, "kein Wert der Auswahl", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x", "STIMMUNG", "wild"),
                Inhalt.ohne(), null));
        ab(20915, "eine Spalte, die es nicht gibt", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x", "GIBTSNICHT",
                "x"), Inhalt.ohne(), null));
        ab(20906, "eine Art, die es nicht gibt", a -> MedienDienst.anlegen(a, T, new Kern("K3", "x", "HOLOGRAMM", null,
                null, null), Map.of("MUSS", "x"), Inhalt.ohne(), null));
        ab(20906, "ohne Kennung", a -> MedienDienst.anlegen(a, T, new Kern(" ", "x", null, null, null, null),
                Map.of("MUSS", "x"), Inhalt.ohne(), null));
        ab(20906, "Titel mit 401 Zeichen", a -> MedienDienst.anlegen(a, T, new Kern("K3", "x".repeat(401), null, null,
                null, null), Map.of("MUSS", "x"), Inhalt.ohne(), null));
        ab(20906, "Dauer unter null", a -> MedienDienst.anlegen(a, T, new Kern("K3", "x", null, null, null, -1L),
                Map.of("MUSS", "x"), Inhalt.ohne(), null));
        ab(20910, "eine Mediatabelle, die es nicht gibt", a -> MedienDienst.anlegen(a, "GIBTSNICHT", k, Map.of(),
                Inhalt.ohne(), null));
        ab(20923, "die Datei der ersten Fassung fehlt", a -> MedienDienst.anlegen(a, T, k, Map.of("MUSS", "x"),
                Inhalt.verweis("Original", "MEDIEN", "c2check_gibt_es_nicht.mp4"), null));
        p.gleich("nach allen abgelehnten Versuchen: weiter zwei Medien – auch das mit der fehlenden Datei gibt es nicht",
                "2", eins("SELECT COUNT(*) FROM c2check"));

        // vorgemerkte Werte überleben einen Fehler nicht
        s.jetzt("vormerken", a -> {
            a.ausfuehren("BEGIN mdb_medien.wert('ORT', 'Rest'); mdb_medien.wert('MUSS', 'x'); END;");
            try {
                a.ausfuehren("DECLARE n NUMBER; BEGIN n := mdb_medien.anlegen('C2CHECK', 'K1', 'doppelt'); END;");
            } catch (SQLException erwartet) {
                // ORA-20926
            }
            a.ausfuehren("DECLARE n NUMBER; BEGIN mdb_medien.wert('MUSS', 'y'); n := mdb_medien.anlegen('C2CHECK', 'K9',"
                    + " 'Neun'); END;");
            return a.ausfuehren("COMMIT");
        });
        p.gleich("ein Fehler verbraucht die vorgemerkten Werte: K9 hat keinen Ort", "/y", eins("SELECT ort || '/' || muss"
                + " FROM c2check WHERE kennung = 'K9'"));
    }

    // ================================================================ 3 Ändern

    private void aendern() throws Exception {
        long id = id("K1");
        Map<String, String> werte = new LinkedHashMap<>();
        werte.put("ORT", null);
        werte.put("BETRAG", "7");
        s.jetzt("ändern", a -> {
            MedienDienst.aendern(a, T, id, new Kern("K1B", "Mole im Nebel, früh", "BILD", null, "de", 60_000L), werte);
            return null;
        });
        Medium m = lies(id);
        p.gleich("Kern neu gesetzt", "K1B · Mole im Nebel, früh · BILD · null · de · 60000", m.kennung() + " · " + m.titel()
                + " · " + m.art() + " · " + m.schlagworte() + " · " + m.sprache() + " · " + m.dauerMs());
        p.gleich("nur die genannten eigenen Spalten: Ort geleert, Betrag neu, der Rest bleibt", "Ort=null, Betrag=7,"
                + " Tag=24.12.2026, Fertig=Ja, Stimmung=bewegt, Muss sein=ja", werte(m));
        p.pruefe("geändert am ist gesetzt", m.geaendert() != null, m.geaendert());
        s.jetzt("ändern", a -> {
            MedienDienst.aendern(a, T, id, new Kern("K1B", "Mole im Nebel, früh", null, null, "de", 60_000L), Map.of());
            return null;
        });
        p.gleich("ohne Art bleibt die Art", "BILD", lies(id).art());
        ab(20926, "auf eine Kennung, die es schon gibt", a -> MedienDienst.aendern(a, T, id, new Kern("K2", "x", null, null,
                null, null), Map.of()));
        Map<String, String> leer = new LinkedHashMap<>();
        leer.put("MUSS", null);
        ab(20922, "die Pflichtspalte leeren", a -> MedienDienst.aendern(a, T, id, new Kern("K1B", "x", null, null, null,
                null), leer));
        ab(20924, "ein Medium, das es nicht gibt", a -> MedienDienst.aendern(a, T, -1, new Kern("K7", "x", null, null, null,
                null), Map.of()));
        p.gleich("nach den abgelehnten Versuchen unverändert", "K1B · Mole im Nebel, früh · ja", lies(id).kennung() + " · "
                + lies(id).titel() + " · " + lies(id).wert("MUSS").text());
    }

    // ================================================================ 4 Fassungen

    private void fassungen() throws Exception {
        long id = id("K1B");
        long netz = s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse("Netz",
                "https://example.org/bilder/mole.jpg?w=800"), null));
        Fassung f = lies(id).fassungen().get(0);
        p.gleich("Adresse: die erste Fassung ist die Hauptfassung; Name und Typ aus der Adresse", netz + " · Netz · true ·"
                + " URL · https://example.org/bilder/mole.jpg?w=800 · mole.jpg · image/jpeg · null", f.id() + " · "
                + f.bezeichnung() + " · " + f.haupt() + " · " + f.speicherart() + " · " + f.url() + " · " + f.dateiname()
                + " · " + f.mime() + " · " + f.bytes());

        File datei = new File(ordner, "c2check_bild.png");
        byte[] inhalt = new byte[2_300_000];
        for (int i = 0; i < inhalt.length; i++) {
            inhalt[i] = (byte) (i * 7 + i / 251);
        }
        Files.write(datei.toPath(), inhalt);
        StringBuilder sha = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(inhalt)) {
            sha.append(String.format("%02x", b));
        }
        long[] stand = new long[2];
        long t0 = System.nanoTime();
        long blob = s.jetzt("einlagern", a -> MedienDienst.fassung(a, T, id, Inhalt.einlagern("Eingelagert", datei),
                (n, gesamt) -> {
                    stand[0]++;
                    stand[1] = n;
                }));
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        f = fassung(id, blob);
        p.gleich("eingelagert: Größe und SHA-256 der Datenbank wie die der Datei", "BLOB · false · c2check_bild.png ·"
                + " image/png · 2300000 · " + sha, f.speicherart() + " · " + f.haupt() + " · " + f.dateiname() + " · "
                + f.mime() + " · " + f.bytes() + " · " + f.sha256());
        p.gleich("der Inhalt steht in der Tabelle", "2300000", eins("SELECT DBMS_LOB.GETLENGTH(inhalt) FROM c2check_fassung"
                + " WHERE fassung_id = ?", blob));
        p.pruefe("Fortschritt in Stücken bis zur ganzen Datei", stand[0] == 3 && stand[1] == inhalt.length, stand[0]
                + " Stücke");
        p.info("2,2 MB eingelagert in " + ms + " ms (hochladen, übernehmen, SHA-256 rechnen)");
        File leer = new File(ordner, "c2check_leer.bin");
        Files.write(leer.toPath(), new byte[0]);
        String meldung = wirft(a -> MedienDienst.fassung(a, T, id, Inhalt.einlagern("Leer", leer), null));
        p.pruefe("eine leere Datei wird nicht eingelagert", meldung.contains("ist leer"), meldung);

        long verweis = -1;
        if ("1".equals(eins("SELECT mdb_datei.vorhanden('STANDBILDER', 'e01_ctx_rundgang.jpg') FROM dual"))) {
            verweis = s.jetzt("Verweis", a -> MedienDienst.fassung(a, T, id, Inhalt.verweis("Verweis", "standbilder",
                    "e01_ctx_rundgang.jpg"), null));
            f = fassung(id, verweis);
            p.gleich("Verweis: Quelle, Datei, Größe und SHA-256 wie MDB_DATEI sie nennt", "BFILE · STANDBILDER ·"
                    + " e01_ctx_rundgang.jpg · image/jpeg · " + eins("SELECT mdb_datei.laenge('STANDBILDER',"
                    + " 'e01_ctx_rundgang.jpg') || ' · ' || mdb_datei.sha256('STANDBILDER', 'e01_ctx_rundgang.jpg')"
                    + " FROM dual"), f.speicherart() + " · " + f.quelle() + " · " + f.datei() + " · " + f.mime() + " · "
                    + f.bytes() + " · " + f.sha256());
        } else {
            p.info("Das Standbild e01_ctx_rundgang.jpg liegt nicht in der Quelle STANDBILDER – Verweis nicht geprüft.");
        }
        ab(20923, "Verweis auf eine Datei, die es nicht gibt", a -> MedienDienst.fassung(a, T, id, Inhalt.verweis("Fehlt",
                "MEDIEN", "c2check_gibt_es_nicht.mp4"), null));
        ab(20901, "Verweis in eine Quelle, die es nicht gibt", a -> MedienDienst.fassung(a, T, id, Inhalt.verweis("Fehlt",
                "GIBTSNICHT", "a.mp4"), null));
        ab(20925, "eine Bezeichnung, die das Medium schon hat", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse("Netz",
                "https://example.org/b.jpg"), null));
        ab(20925, "eine Adresse ohne http", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse("Ftp",
                "ftp://example.org/b.jpg"), null));
        ab(20925, "ohne Bezeichnung", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse(" ", "https://example.org/b.jpg"),
                null));
        ab(20924, "zu einem Medium, das es nicht gibt", a -> MedienDienst.fassung(a, T, -1, Inhalt.adresse("Netz",
                "https://example.org/b.jpg"), null));
        int erwartet = verweis > 0 ? 3 : 2;
        p.gleich("nach den abgelehnten Versuchen: Zahl der Fassungen, Positionen lückenlos", erwartet + " · "
                + (erwartet == 3 ? "1,2,3" : "1,2"), eins("SELECT COUNT(*) || ' · ' || LISTAGG(position, ',') WITHIN GROUP"
                + " (ORDER BY position) FROM c2check_fassung WHERE medium_id = ?", id));

        s.jetzt("umbenennen", a -> {
            MedienDienst.fassungAendern(a, T, blob, "Im Schrank");
            return null;
        });
        p.gleich("umbenannt", "Im Schrank", fassung(id, blob).bezeichnung());
        ab(20925, "umbenennen auf eine Bezeichnung, die es schon gibt", a -> MedienDienst.fassungAendern(a, T, blob,
                "Netz"));
        ab(20929, "eine Fassung, die es nicht gibt", a -> MedienDienst.fassungAendern(a, T, -1, "x"));

        s.jetzt("Hauptfassung", a -> {
            MedienDienst.fassungHaupt(a, T, blob);
            return null;
        });
        p.gleich("Hauptfassung gewechselt: genau eine, und zwar die eingelagerte", "1 · Im Schrank", eins("SELECT COUNT(*)"
                + " || ' · ' || MAX(bezeichnung) FROM c2check_fassung WHERE medium_id = ? AND hauptfassung = 'J'", id));
        ab(20928, "die Hauptfassung entfernen, solange es andere gibt", a -> MedienDienst.fassungEntfernen(a, T, blob));
        long weg = verweis;
        s.jetzt("entfernen", a -> {
            MedienDienst.fassungEntfernen(a, T, netz);
            if (weg > 0) {
                MedienDienst.fassungEntfernen(a, T, weg);
            }
            return null;
        });
        p.gleich("die anderen entfernt: es bleibt die Hauptfassung", "1 · Im Schrank", lies(id).fassungen().size() + " · "
                + lies(id).fassungen().get(0).bezeichnung());
        s.jetzt("entfernen", a -> {
            MedienDienst.fassungEntfernen(a, T, blob);
            return null;
        });
        p.gleich("als einzige geht auch die Hauptfassung", 0, lies(id).fassungen().size());
        ab(20929, "noch einmal entfernen", a -> MedienDienst.fassungEntfernen(a, T, blob));
    }

    // ================================================================ 5 Textdatei

    private void textdatei() throws Exception {
        long id = id("K2");
        // wie nach einem Ladelauf: das Medium hat eine Textdatei, die eine Datei nennt, und den Verweis aus ihr
        aendere("UPDATE c2check SET text_quelle_id = (SELECT quelle_id FROM mdb_quelle WHERE name = 'MEDIEN'),"
                + " text_datei = 'c2check_k2.txt', text = 'TITEL: Zweites' || CHR(10) || 'DATEI: c2check_k2.mp4'"
                + " WHERE medium_id = ?", id);
        aendere("INSERT INTO c2check_fassung (medium_id, bezeichnung, hauptfassung, speicherart, quelle_id, datei,"
                + " dateiname, position) SELECT ?, 'Original', 'J', 'BFILE', quelle_id, 'c2check_k2.mp4', 'c2check_k2.mp4', 1"
                + " FROM mdb_quelle WHERE name = 'MEDIEN'", id);
        v.ref.commit();
        long original = Long.parseLong(eins("SELECT fassung_id FROM c2check_fassung WHERE medium_id = ?", id));
        ab(20927, "Kern ändern", a -> MedienDienst.aendern(a, T, id, new Kern("K2", "anders", null, null, null, null),
                Map.of()));
        ab(20927, "einen Verweis hinzufügen", a -> MedienDienst.fassung(a, T, id, Inhalt.verweis("Zweiter", "MEDIEN",
                "c2check_gibt_es_nicht.mp4"), null));
        long netz = s.jetzt("Adresse", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse("Netz",
                "https://example.org/k2.jpg"), null));
        p.gleich("eine Adresse geht auch hier; die Hauptfassung bleibt der Verweis aus der Textdatei", "2 · Original",
                eins("SELECT COUNT(*) || ' · ' || MAX(CASE WHEN hauptfassung = 'J' THEN bezeichnung END) FROM"
                        + " c2check_fassung WHERE medium_id = ?", id));
        ab(20927, "den Verweis umbenennen", a -> MedienDienst.fassungAendern(a, T, original, "Anders"));
        ab(20927, "die Hauptfassung wechseln", a -> MedienDienst.fassungHaupt(a, T, netz));
        ab(20927, "den Verweis entfernen", a -> MedienDienst.fassungEntfernen(a, T, original));
        s.jetzt("Adresse", a -> {
            MedienDienst.fassungAendern(a, T, netz, "Im Netz");
            MedienDienst.fassungEntfernen(a, T, netz);
            return null;
        });
        p.gleich("die Adresse lässt sich umbenennen und entfernen; der Verweis ist unberührt", "1 · Original · Zweites",
                lies(id).fassungen().size() + " · " + lies(id).fassungen().get(0).bezeichnung()
                + " · " + lies(id).titel());
        p.pruefe("letzte Meldung nennt die Textdatei", letzte.contains("c2check_k2.txt"), letzte);
    }

    // ================================================================ 6 Löschen

    private void loeschen() throws Exception {
        long id = id("K2");
        aendere("INSERT INTO c2check_marke (medium_id, art, ab_ms, text) VALUES (?, 'KAPITEL', 0, 'Anfang')", id);
        v.ref.commit();
        s.jetzt("löschen", a -> {
            MedienDienst.loeschen(a, T, id);
            return null;
        });
        p.gleich("gelöscht – auch ein Medium mit Textdatei; Fassungen und Marken sind mitgegangen", "0/0/0", eins("SELECT"
                + " (SELECT COUNT(*) FROM c2check WHERE medium_id = ?) || '/' || (SELECT COUNT(*) FROM c2check_fassung WHERE"
                + " medium_id = ?) || '/' || (SELECT COUNT(*) FROM c2check_marke WHERE medium_id = ?) FROM dual", id, id,
                id));
        ab(20924, "noch einmal löschen", a -> MedienDienst.loeschen(a, T, id));
        p.gleich("die übrigen Medien sind da", "K1B, K9", eins("SELECT LISTAGG(kennung, ', ') WITHIN GROUP (ORDER BY"
                + " medium_id) FROM c2check"));
    }

    // ================================================================ 7 Maske und Modul

    private void oberflaeche() throws Exception {
        File datei = new File(ordner, "c2check_abend.jpg");
        byte[] inhalt = new byte[150_000];
        for (int i = 0; i < inhalt.length; i++) {
            inhalt[i] = (byte) (i * 13);
        }
        Files.write(datei.toPath(), inhalt);
        String aus = C2Zugang.maskeAmSchema(s, T, datei, "ABEND", "Abend am Hafen", Map.of("MUSS", "ja", "TAG",
                "24.12.2026"));
        if (aus == null) {
            p.info("kein Bildschirm – Maske und Modul nicht geprüft");
            return;
        }
        String nummer = aus.substring(0, aus.indexOf('|'));
        if (!p.pruefe("Maske „Neu“: Medium mit eingelagerter Datei angelegt", !nummer.isEmpty(), aus)) {
            return;
        }
        long id = Long.parseLong(nummer);
        Medium m = lies(id);
        p.gleich("was die Maske angelegt hat: Art nach der Datei, eigene Spalten, eine eingelagerte Hauptfassung",
                "ABEND · Abend am Hafen · BILD · 24.12.2026 · Original/BLOB/true/150000", m.kennung() + " · " + m.titel()
                        + " · " + m.art() + " · " + m.wert("TAG").text() + " · " + m.fassungen().get(0).bezeichnung() + "/"
                        + m.fassungen().get(0).speicherart() + "/" + m.fassungen().get(0).haupt() + "/"
                        + m.fassungen().get(0).bytes());
        String doppelt = C2Zugang.maskeAmSchema(s, T, datei, "ABEND", "Noch einmal", Map.of("MUSS", "ja"));
        p.pruefe("dieselbe Kennung noch einmal: die Maske bleibt offen und zeigt ORA-20926", doppelt.startsWith("|")
                && doppelt.contains("ORA-20926"), doppelt);
        String modul = C2Zugang.modulAmSchema(s, T, id);
        p.gleich("Modul: zeigt das neue Medium, Ändern und Löschen frei, löscht es", "ABEND|true true|ABEND gelöscht.|2",
                modul);
        p.gleich("nach dem Löschen im Modul: Medium und Inhalt sind weg", "0/0", eins("SELECT (SELECT COUNT(*) FROM c2check"
                + " WHERE medium_id = ?) || '/' || (SELECT COUNT(*) FROM c2check_fassung WHERE medium_id = ?) FROM dual", id,
                id));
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
            s.jetzt("C2 Check", a -> {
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

    private String wirft(Aufruf r) {
        try {
            s.jetzt("C2 Check", a -> {
                r.tun(a);
                return null;
            });
            return "lief ohne Fehler durch";
        } catch (Exception x) {
            StringBuilder b = new StringBuilder();
            for (Throwable t = x; t != null; t = t.getCause()) {
                b.append(t.getMessage()).append(" | ");
            }
            return b.toString();
        }
    }

    private Medium lies(long id) throws Exception {
        return s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
    }

    private Fassung fassung(long medium, long fassungId) throws Exception {
        for (Fassung f : lies(medium).fassungen()) {
            if (f.id() == fassungId) {
                return f;
            }
        }
        throw new IllegalStateException("Fassung " + fassungId + " nicht gefunden");
    }

    private long id(String kennung) throws SQLException {
        return Long.parseLong(eins("SELECT medium_id FROM c2check WHERE kennung = ?", kennung));
    }

    private static String werte(Medium m) {
        List<String> l = new ArrayList<>();
        for (Wert w : m.eigene()) {
            l.add(w.titel() + "=" + w.text());
        }
        return String.join(", ", l);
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
