package com.dan.mediadbstudio;

import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst;
import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Pruefung;
import com.dan.mediadbstudio.betrachter.bild.Bildleser;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.D1Bibliothek;
import com.dan.mediadbstudio.bibliothek.MedienDienst;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.tabellen.TabellenDienst;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Stufe D1 – der Betrachter gegen PDBORCL, mit der Datenschicht des Studios, als MEDIADB.
 *
 * <ol>
 *   <li>Schema: Version und Stand wie erwartet – D1 braucht keinen Nachtrag.</li>
 *   <li>Inhalt holen: ein Bild und drei Dokumente als BLOB, als BFILE aus der Quelle MEDIEN und von einer Adresse;
 *       in den Speicher und in eine Datei, mit Prüfsumme; eine Datei, die fehlt, und eine, die sich geändert hat.</li>
 *   <li>Die Probedaten: Standbild als BLOB, ein Film über BFILE in eine Datei, die Adresse im Netz.</li>
 *   <li>Das Modul Betrachter an der Datenbank: Bild, Text, PDF, Film, fehlende Datei.</li>
 *   <li>Die Bibliothek an der Datenbank: das Vorschaubild.</li>
 *   <li>Nichts geblieben, ERKLAERVIDEO unverändert.</li>
 * </ol>
 *
 * <p>Der Lauf legt die Mediatabelle {@code D1CHECK} an und entfernt sie wieder. Er schreibt Dateien
 * {@code d1check_*} in den Ordner der Quelle MEDIEN und löscht sie am Ende. Die Adressen der Prüfung liegen auf einem
 * kleinen Server, den der Lauf auf diesem Rechner startet; nur die Adresse der Probedaten liegt im Netz – ist sie
 * nicht erreichbar, steht das als Hinweis da. Die Ordner der Erklärvideos werden nur gelesen; an ERKLAERVIDEO ändert
 * er nichts.</p>
 *
 * <p>Start in NetBeans: Rechtsklick → Run File (Umschalt+F6), im Passwort-Dialog des Studios als MEDIADB anmelden.
 * Protokoll: {@code docs/pruefung/d1_check.txt}.</p>
 */
public final class D1Check {

    private static final String PROTOKOLL = "d1_check.txt";
    private static final String T = "D1CHECK";

    private final Pruefer p = new Pruefer("MediaDB_Studio · D1 Check – Betrachter gegen PDBORCL");
    private Studioverbindung v;
    private Sitzung s;
    private Mediatabelle tab;
    private File ordner;
    private File arbeit;
    private HttpServer netz;
    private String basis;
    private long bildId;
    private long dokId;
    private long wegId;
    private final byte[] bild = D1Zugang.png(960, 540, "D1 Check");
    private final byte[] text = D1Zugang.TEXT.getBytes(StandardCharsets.UTF_8);

    public static void main(String[] args) {
        System.exit(new D1Check().laufen());
    }

    int laufen() {
        try {
            v = Studioverbindung.oeffnen(p, "D1 Check");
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
            p.gleich("mdb_info.version (D1 braucht keinen Nachtrag)", Version.SCHEMA_ERWARTET,
                    eins("SELECT mdb_info.version FROM dual"));
            if (!p.gleich("Stand der Datenbank = Stand der Skripte (mdb_info.stand)", Version.SCHEMA_STAND,
                    eins("SELECT mdb_info.stand FROM dual"))) {
                p.info("Die Datenbank ist älter als die Skripte unter db/. Bitte als MEDIADB @db/nachtrag_0.4.1.sql"
                        + " ausführen und den Check wiederholen.");
                return p.ende(PROTOKOLL);
            }
            p.gleich("alle Objekte im Schema sind gültig", "0", eins("SELECT COUNT(*) FROM user_objects WHERE status <>"
                    + " 'VALID'"));
            String pfad = eins("SELECT pfad FROM mdb_v_quelle WHERE name = 'MEDIEN'");
            ordner = pfad == null ? null : new File(pfad);
            if (!p.pruefe("der Ordner der Quelle MEDIEN ist von hier aus zu erreichen (Studio und Datenbank auf einem"
                    + " Rechner)", ordner != null && ordner.isDirectory(), String.valueOf(pfad))) {
                return p.ende(PROTOKOLL);
            }
            arbeit = Files.createTempDirectory("mediadbstudio-d1check-").toFile();
            netz = D1Zugang.netz();
            basis = "http://127.0.0.1:" + netz.getAddress().getPort();
            aufraeumen(true);
            String vorher = schnappschuss();
            boolean probedaten = "1".equals(eins("SELECT COUNT(*) FROM mdb_mediatabelle WHERE name = 'ERKLAERVIDEO'"
                    + " AND zustand = 'ANGELEGT'"));
            String erklaervideoVorher = probedaten ? erklaervideo() : null;

            schritt("2 Inhalt holen: BLOB, BFILE, Adresse", this::holen);
            if (probedaten) {
                schritt("3 Die Probedaten", this::probedaten);
            } else {
                p.abschnitt("3 Die Probedaten");
                p.info("Die Mediatabelle ERKLAERVIDEO gibt es nicht – Abschnitt übersprungen (erst @db/laden.sql).");
            }
            schritt("4 Das Modul Betrachter an der Datenbank", () -> modul(probedaten));
            schritt("5 Die Bibliothek an der Datenbank", () -> bibliothek(probedaten));

            p.abschnitt("6 Nichts geblieben");
            aufraeumen(false);
            p.gleich("Mediatabellen und Objekte vorher = nachher", vorher, schnappschuss());
            if (probedaten) {
                p.gleich("ERKLAERVIDEO unverändert (Medien/Fassungen/Marken/letzte Änderung)", erklaervideoVorher,
                        erklaervideo());
            }
            File[] reste = ordner.listFiles((d, n) -> n.startsWith("d1check_"));
            p.gleich("die Dateien des Laufs sind aus dem Ordner der Quelle MEDIEN gelöscht", 0, reste == null ? -1
                    : reste.length);
            String tx = s.jetzt("Transaktion", a -> a.text("SELECT dbms_transaction.local_transaction_id FROM dual"));
            p.pruefe("keine offene Transaktion in der Studio-Sitzung – der Betrachter liest nur", tx == null, tx);
        } catch (Throwable t) {
            p.ausnahme("Ablauf", t);
        } finally {
            try {
                aufraeumen(false);
            } catch (Exception ignoriert) {
                // steht dann schon im Protokoll
            }
            if (netz != null) {
                netz.stop(0);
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

    // ================================================================ 2 Inhalt holen

    private void holen() throws Exception {
        File bildDatei = new File(arbeit, "d1check_original.png");
        Files.write(bildDatei.toPath(), bild);
        File textDatei = new File(arbeit, "d1check_text.txt");
        Files.write(textDatei.toPath(), text);
        File csvDatei = new File(arbeit, "d1check_liste.csv");
        Files.write(csvDatei.toPath(), D1Zugang.CSV.getBytes(StandardCharsets.UTF_8));
        File pdfDatei = new File(arbeit, "d1check_handzettel.pdf");
        Files.write(pdfDatei.toPath(), D1Zugang.pdf("Hallo MediaDB"));
        Files.write(new File(ordner, "d1check_bild.png").toPath(), bild);
        Files.write(new File(ordner, "d1check_notiz.txt").toPath(), text);
        Files.write(new File(ordner, "d1check_weg.txt").toPath(), text);

        s.jetzt("anlegen", a -> {
            TabellenDienst.entwerfen(a, T, "D1 Check", "Wird vom D1Check angelegt und wieder entfernt.");
            TabellenDienst.anlegen(a, T);
            return null;
        });
        tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(T);
        bildId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d1check_bild", "D1 Check – Bild", null, null,
                null, null), null, Inhalt.einlagern("Original", bildDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, bildId, Inhalt.verweis("Verweis", "MEDIEN", "d1check_bild.png"),
                null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, bildId, Inhalt.adresse("Adresse", basis + "/bild.png"), null));
        dokId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d1check_dok", "D1 Check – Dokumente", null,
                null, null, null), null, Inhalt.einlagern("Text", textDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, dokId, Inhalt.einlagern("Tabelle", csvDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, dokId, Inhalt.einlagern("Handzettel", pdfDatei), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, dokId, Inhalt.verweis("Notiz", "MEDIEN", "d1check_notiz.txt"),
                null));
        wegId = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("d1check_weg", "D1 Check – Datei fehlt", null,
                null, null, null), null, Inhalt.verweis("Original", "MEDIEN", "d1check_weg.txt"), null));
        Medium m = lies(tab, bildId);
        Medium dok = lies(tab, dokId);
        p.gleich("angelegt: ein Bild mit drei Fassungen (BLOB, BFILE, URL), vier Dokumente, ein Verweis",
                "BILD · BLOB/BFILE/URL · DOKUMENT · BLOB/BLOB/BLOB/BFILE", m.art() + " · " + arten(m) + " · " + dok.art()
                        + " · " + arten(dok));
        p.gleich("wie der Betrachter die Fassungen zeigt", "BILD BILD BILD · DOKUMENT DOKUMENT DOKUMENT DOKUMENT",
                darstellungen(m) + " · " + darstellungen(dok));

        // BLOB
        Fassung fb = m.fassungen().get(0);
        Inhaltsdienst.Inhalt b = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, fb, Inhaltsdienst.ANSEHEN_BIS, null));
        p.pruefe("BLOB: der Inhalt ist die eingelagerte Datei, SHA-256 wie im Katalog", Arrays.equals(b.daten(), bild)
                && b.pruefung() == Pruefung.STIMMT && b.sha256().equalsIgnoreCase(fb.sha256()), b.bytes() + " Byte · "
                + b.ms() + " ms · " + b.pruefung());
        Inhaltsdienst.Inhalt klein = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, T, fb, 100, null));
        p.pruefe("über der Obergrenze wird nichts gelesen", klein.zuGross() && klein.daten() == null && klein.bytes()
                == bild.length, klein.bytes() + " Byte · zuGross " + klein.zuGross());
        File ausBlob = new File(arbeit, "aus_blob.png");
        Inhaltsdienst.Inhalt bd = s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, T, fb, ausBlob, null));
        p.pruefe("BLOB in eine Datei: Inhalt gleich, keine Datei .teil", Arrays.equals(Files.readAllBytes(ausBlob.toPath()),
                bild) && bd.pruefung() == Pruefung.STIMMT && !new File(arbeit, "aus_blob.png.teil").exists(), bd.bytes()
                + " Byte · " + bd.pruefung());

        // BFILE
        Fassung fv = m.fassungen().get(1);
        Inhaltsdienst.Inhalt z = s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, T, fv, Inhaltsdienst.ANSEHEN_BIS, null));
        p.pruefe("BFILE: die Datei aus dem Ordner der Quelle kommt über die Datenbank, SHA-256 wie im Katalog",
                Arrays.equals(z.daten(), bild) && z.pruefung() == Pruefung.STIMMT, z.bytes() + " Byte · " + z.ms() + " ms · "
                        + z.pruefung());
        File ausBfile = new File(arbeit, "aus_bfile.png");
        Inhaltsdienst.Inhalt zd = s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, T, fv, ausBfile, null));
        p.pruefe("BFILE in eine Datei: Inhalt gleich", Arrays.equals(Files.readAllBytes(ausBfile.toPath()), bild)
                && zd.pruefung() == Pruefung.STIMMT, zd.bytes() + " Byte · " + zd.pruefung());
        String oft = null;
        int mal = 0;
        try {
            for (; mal < 24; mal++) {
                // jedes Mal wird die Datei geöffnet; die Sitzung darf nur wenige zugleich offen haben (ORA-22290)
                Inhaltsdienst.Inhalt x = s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, T, fv, 100, null));
                if (!x.zuGross()) {
                    break;
                }
            }
        } catch (Exception x) {
            oft = String.valueOf(x.getCause() == null ? x : x.getCause());
        }
        p.pruefe("24-mal hintereinander geöffnet und wieder geschlossen – auch wenn über der Obergrenze nichts gelesen"
                + " wird, bleibt keine Datei offen", mal == 24 && oft == null, mal + " von 24" + (oft == null ? ""
                : " · " + oft));

        // Adresse
        Fassung fu = m.fassungen().get(2);
        Inhaltsdienst.Inhalt u = Inhaltsdienst.vonAdresse(fu, Inhaltsdienst.ANSEHEN_BIS, null, null);
        p.pruefe("Adresse: das Studio ruft sie selbst ab; im Katalog steht keine Prüfsumme", Arrays.equals(u.daten(),
                D1Zugang.png(480, 270, "URL")) && u.pruefung() == Pruefung.OHNE, u.bytes()
                + " Byte · " + u.ms() + " ms · " + u.pruefung());

        // geänderte und fehlende Datei
        Fassung fn = dok.fassungen().get(3);
        Files.write(new File(ordner, "d1check_notiz.txt").toPath(), "Jetzt steht etwas anderes da.\n".getBytes(
                StandardCharsets.UTF_8));
        Inhaltsdienst.Inhalt anders = s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, T, fn, Inhaltsdienst.ANSEHEN_BIS, null));
        p.pruefe("die Datei hat sich seit dem Verweisen geändert: Die Prüfsumme weicht vom Katalog ab",
                anders.pruefung() == Pruefung.WEICHT_AB && new String(anders.daten(), StandardCharsets.UTF_8).startsWith(
                        "Jetzt steht"), anders.bytes() + " Byte · " + anders.pruefung());
        Files.write(new File(ordner, "d1check_notiz.txt").toPath(), text);
        loesche("d1check_weg.txt");
        Fassung fw = lies(tab, wegId).fassungen().get(0);
        String fehlt = null;
        int code = 0;
        try {
            s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, T, fw, Inhaltsdienst.ANSEHEN_BIS, null));
        } catch (Exception x) {
            Throwable t = x;
            while (t != null && !(t instanceof SQLException)) {
                t = t.getCause();
            }
            fehlt = Protokoll.kurz(t == null ? x : t);
            code = t == null ? 0 : ((SQLException) t).getErrorCode();
        }
        p.pruefe("die Datei fehlt: Die Datenbank meldet ORA-22288", code == 22288, fehlt);
        File nichts = new File(arbeit, "nichts.txt");
        try {
            s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, T, fw, nichts, null));
        } catch (Exception erwartet) {
            // geprüft wird, was am Ziel liegt
        }
        p.pruefe("und am Ziel von „Speichern unter …“ entsteht dann nichts", !nichts.exists()
                && !new File(arbeit, "nichts.txt.teil").exists(), null);
    }

    // ================================================================ 3 Probedaten

    private void probedaten() throws Exception {
        Mediatabelle e = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle("ERKLAERVIDEO");
        String id = eins("SELECT medium_id FROM erklaervideo WHERE kennung = 'VIDEOS_CTX/E01'");
        if (id == null) {
            p.info("Die Folge VIDEOS_CTX/E01 steht nicht in ERKLAERVIDEO – Abschnitt übersprungen.");
            return;
        }
        Medium m = lies(e, Long.parseLong(id));
        Fassung standbild = fassung(m, "BLOB");
        Fassung film = fassung(m, "BFILE");
        Fassung adresse = fassung(m, "URL");
        if (standbild != null) {
            Inhaltsdienst.Inhalt i = s.jetzt("blob", a -> Inhaltsdienst.lesen(a, "ERKLAERVIDEO", standbild,
                    Inhaltsdienst.ANSEHEN_BIS, null));
            Bildleser.Ergebnis b = Bildleser.lesen(i.daten(), Inhaltsdienst.name(standbild));
            p.pruefe("das Standbild der Folge E01: als BLOB geholt, SHA-256 wie im Katalog, ein JPEG 640 × 360",
                    i.pruefung() == Pruefung.STIMMT && b.daten() != null && b.daten().breite() == 640
                            && b.daten().hoehe() == 360, i.bytes() + " Byte · " + i.ms() + " ms · " + i.pruefung());
        }
        if (film != null && "1".equals(eins("SELECT mdb_datei.vorhanden(?, ?) FROM dual", film.quelle(), film.datei()))) {
            File aus = new File(arbeit, "film.mp4");
            Inhaltsdienst.Inhalt i = s.jetzt("datei", a -> Inhaltsdienst.inDatei(a, "ERKLAERVIDEO", film, aus, null));
            p.pruefe("der Film der Folge E01 über BFILE in eine Datei: Größe und SHA-256 wie im Katalog", i.bytes()
                    == film.bytes() && aus.length() == film.bytes() && i.pruefung() == Pruefung.STIMMT,
                    MedienDienst.groesse(i.bytes()) + " in " + i.ms() + " ms (" + String.format(Locale.GERMANY, "%.0f",
                            i.bytes() / 1048576.0 / Math.max(0.001, i.ms() / 1000.0)) + " MB/s) · " + i.pruefung());
            aus.delete();
            Inhaltsdienst.Inhalt z = s.jetzt("bfile", a -> Inhaltsdienst.lesen(a, "ERKLAERVIDEO", film, 1 << 20, null));
            p.pruefe("zum Ansehen in den Speicher geholt wird ein Film nicht: über der Obergrenze nur die Länge",
                    z.zuGross() && z.daten() == null && z.bytes() == film.bytes(), MedienDienst.groesse(z.bytes())
                            + " · " + z.ms() + " ms");
        } else {
            p.info("Der Film der Folge E01 liegt nicht in seiner Quelle – nicht geholt.");
        }
        if (adresse != null) {
            try {
                Inhaltsdienst.Inhalt i = Inhaltsdienst.vonAdresse(adresse, Inhaltsdienst.ANSEHEN_BIS, null, null);
                Bildleser.Ergebnis b = Bildleser.lesen(i.daten(), Inhaltsdienst.name(adresse));
                p.info("die Adresse der Probedaten im Netz: " + i.bytes() + " Byte in " + i.ms() + " ms, " + (b.daten()
                        == null ? "kein Bild" : b.daten().breite() + " × " + b.daten().hoehe()) + " – " + adresse.url());
            } catch (Exception x) {
                p.info("die Adresse der Probedaten im Netz ist von hier nicht zu holen: " + x.getMessage());
            }
        }
    }

    // ================================================================ 4 Modul

    private void modul(boolean probedaten) throws Exception {
        Medium m = lies(tab, bildId);
        Medium dok = lies(tab, dokId);
        Medium weg = lies(tab, wegId);
        D1Zugang.Befund b = D1Zugang.amSchema(s, tab, m, null, "d1_check_bild.png", C1SmokeTest.melder(p));
        if (b == null) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        p.pruefe("das Bild aus dem BLOB: 960 × 540, Prüfsumme wie im Katalog, dekodiert auf einem Faden des Betrachters",
                "BILD 960 × 540".equals(b.ansicht()) && b.meldung().contains("(aus der Datenbank) · SHA-256 wie im Katalog")
                        && String.valueOf(b.faden()).startsWith("mediadbstudio-betrachter-"), b.ansicht() + " · "
                        + b.meldung());
        D1Zugang.Befund z = D1Zugang.amSchema(s, tab, m, m.fassungen().get(1), null, C1SmokeTest.melder(p));
        p.pruefe("dasselbe Bild als Verweis: über die Datenbank aus MEDIEN", "BILD 960 × 540".equals(z.ansicht())
                && z.meldung().contains("(über die Datenbank aus MEDIEN) · SHA-256 wie im Katalog"), z.ansicht() + " · "
                + z.meldung());
        D1Zugang.Befund u = D1Zugang.amSchema(s, tab, m, m.fassungen().get(2), null, C1SmokeTest.melder(p));
        p.pruefe("das Bild von der Adresse", "BILD 480 × 270".equals(u.ansicht()) && u.meldung().contains(
                "(von der Adresse) · ohne Prüfsumme im Katalog"), u.ansicht() + " · " + u.meldung());
        D1Zugang.Befund t = D1Zugang.amSchema(s, tab, dok, null, null, C1SmokeTest.melder(p));
        p.pruefe("der Text: Art, Zeichensatz, Zeilen", "DOKUMENT text".equals(t.ansicht()) && t.text().startsWith(
                "Text · UTF-8 · LF · 3 Zeilen"), t.ansicht() + " · " + t.text());
        D1Zugang.Befund c = D1Zugang.amSchema(s, tab, dok, dok.fassungen().get(1), null, C1SmokeTest.melder(p));
        p.pruefe("die CSV-Datei als Tabelle", "DOKUMENT tabelle".equals(c.ansicht()), c.ansicht() + " · " + c.text());
        D1Zugang.Befund f = D1Zugang.amSchema(s, tab, dok, dok.fassungen().get(2), "d1_check_pdf.png",
                C1SmokeTest.melder(p));
        p.pruefe("das PDF in Seiten", "DOKUMENT seiten".equals(f.ansicht()) && f.text().startsWith("PDF 1.4 · 1 Seite"),
                f.ansicht() + " · " + f.text());
        D1Zugang.Befund w = D1Zugang.amSchema(s, tab, weg, null, null, C1SmokeTest.melder(p));
        p.pruefe("die Datei fehlt: eine Karte mit der Meldung der Datenbank", "KARTE FEHLER".equals(w.ansicht())
                && w.text().contains("ORA-22288"), w.ansicht() + " · " + w.text());
        if (probedaten) {
            Mediatabelle e = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle("ERKLAERVIDEO");
            String id = eins("SELECT medium_id FROM erklaervideo WHERE kennung = 'VIDEOS_CTX/E01'");
            if (id != null) {
                Medium folge = lies(e, Long.parseLong(id));
                D1Zugang.Befund k = D1Zugang.amSchema(s, e, folge, null, null, C1SmokeTest.melder(p));
                p.pruefe("die Folge E01: ihre Hauptfassung ist ein Film – ohne VLC eine Karte (die Wiedergabe prüft D2Check)",
                        "KARTE HINWEIS".equals(k.ansicht()) && k.text().startsWith("Film |"), k.ansicht() + " · "
                                + k.zeile());
                Fassung standbild = fassung(folge, "BLOB");
                if (standbild != null) {
                    D1Zugang.Befund sb = D1Zugang.amSchema(s, e, folge, standbild, "d1_check_standbild.png",
                            C1SmokeTest.melder(p));
                    p.pruefe("ihr Standbild im Betrachter", "BILD 640 × 360".equals(sb.ansicht()) && sb.meldung().contains(
                            "SHA-256 wie im Katalog"), sb.ansicht() + " · " + sb.meldung());
                }
            }
        }
    }

    // ================================================================ 5 Bibliothek

    private void bibliothek(boolean probedaten) throws Exception {
        String eigene = D1Bibliothek.vorschauAmSchema(s, T);
        if (eigene == null) {
            p.info("kein Bildschirm – Bibliothek nicht geprüft");
            return;
        }
        p.gleich("Vorschaubild in der eigenen Mediatabelle: das eingelagerte Bild, auf 640 × 360 verkleinert",
                "d1check_bild · 640 × 360 · Original", eigene);
        if (probedaten) {
            String folge = D1Bibliothek.vorschauAmSchema(s, "ERKLAERVIDEO");
            p.pruefe("Vorschaubild der ersten Folge: ihr Standbild", folge != null && folge.endsWith("· 640 × 360 ·"
                    + " Standbild"), folge);
        }
    }

    // ================================================================ Hilfen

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
        File[] reste = ordner == null ? null : ordner.listFiles((d, n) -> n.startsWith("d1check_"));
        if (reste != null) {
            for (File f : reste) {
                loesche(f.getName());
                if (melden && !f.exists()) {
                    p.info("Datei eines früheren Laufs gelöscht: " + f.getName());
                }
            }
        }
        if (!melden && arbeit != null) {
            File[] eigene = arbeit.listFiles();
            if (eigene != null) {
                for (File f : eigene) {
                    f.delete();
                }
            }
            arbeit.delete();
        }
    }

    /** Löscht eine Datei im Ordner der Quelle MEDIEN – gehört sie dem Datenbankdienst, löscht er sie. */
    private void loesche(String datei) {
        File f = new File(ordner, datei);
        if (f.exists() && !f.delete()) {
            try (java.sql.CallableStatement cs = v.ref.prepareCall("DECLARE l_verz VARCHAR2(128); BEGIN SELECT verzeichnis"
                    + " INTO l_verz FROM mdb_quelle WHERE name = 'MEDIEN'; UTL_FILE.FREMOVE(l_verz, ?); END;")) {
                cs.setString(1, datei);
                cs.execute();
            } catch (SQLException x) {
                p.info("Die Datei " + datei + " ließ sich nicht löschen: " + Protokoll.kurz(x));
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

    private Medium lies(Mediatabelle t, long id) throws Exception {
        return s.jetzt("lesen", a -> BibliothekDienst.medium(a, t, id));
    }

    /** Die erste Fassung eines Mediums mit dieser Speicherart oder {@code null}. */
    private static Fassung fassung(Medium m, String speicherart) {
        for (Fassung f : m.fassungen()) {
            if (speicherart.equals(f.speicherart())) {
                return f;
            }
        }
        return null;
    }

    private static String arten(Medium m) {
        StringBuilder b = new StringBuilder();
        for (Fassung f : m.fassungen()) {
            b.append(b.length() == 0 ? "" : "/").append(f.speicherart());
        }
        return b.toString();
    }

    private static String darstellungen(Medium m) {
        StringBuilder b = new StringBuilder();
        for (Fassung f : m.fassungen()) {
            b.append(b.length() == 0 ? "" : " ").append(Inhaltsdienst.darstellung(f));
        }
        return b.toString();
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
