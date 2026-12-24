package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Seite;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Quelle;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Weg;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code C2SmokeTest}, im Paket des Moduls: die schreibende Datenschicht mit ihren Aufrufen von
 * {@code MDB_MEDIEN}, die Maske in ihren drei Gestalten und das Modul mit Löschen und den Fassungen.
 */
public final class C2Zugang {

    /** Was die Prüfungen vom Stellvertreter der Datenbank brauchen. */
    public interface Stellvertreter {
        void vergessen();

        /** Die Aufrufe von Paketen samt COMMIT und ROLLBACK, mit Bindewerten, in der Reihenfolge des Laufs. */
        List<String> aufrufe();

        /** Alle Anweisungen, auch die lesenden. */
        List<String> alle();

        void medien(int anzahl);

        void scheitert(String teil, String meldung);

        void alteVersion();

        void zuruecksetzen();

        long hochgeladen();

        int freigegeben();

        /** Pause je hochgeladenem Stück in Millisekunden. */
        void langsam(int ms);

        /** Der Ordner der Quelle MEDIEN. */
        void quellordner(String pfad);
    }

    private static final String T = "ERKLAERVIDEO";

    private C2Zugang() {
    }

    public static void pruefen(C1Zugang.Melder p, Sitzung s, Stellvertreter f, File ordner) throws Exception {
        dienst(p, s, f, ordner);
        maske(p, s, f, ordner);
        modul(p, s, f);
    }

    private static File datei(File ordner, String name, int bytes) throws Exception {
        File d = new File(ordner, name);
        byte[] b = new byte[bytes];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) (i * 31);
        }
        Files.write(d.toPath(), b);
        return d;
    }

    // ================================================================ 1 Datenschicht

    private static void dienst(C1Zugang.Melder p, Sitzung s, Stellvertreter f, File ordner) throws Exception {
        p.abschnitt("1 Datenschicht (schreibend)");
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        f.vergessen();
        Map<String, String> werte = new LinkedHashMap<>();
        werte.put("REIHE", "Hafen");
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("MOLE", "Mole im Nebel", null,
                "hafen, nebel", "de", 72_300L), werte, Inhalt.adresse("Original", "https://example.org/mole.jpg"), null));
        List<String> soll = List.of(
                "SELECT mdb_laden.art(?) FROM dual [https://example.org/mole.jpg]",
                "BEGIN mdb_medien.werte_verwerfen; END; []",
                "BEGIN mdb_medien.wert(?, ?); END; [REIHE, Hafen]",
                "BEGIN ? := mdb_medien.anlegen(?, ?, ?, ?, ?, ?, ?); END; [ERKLAERVIDEO, MOLE, Mole im Nebel, BILD,"
                        + " hafen, nebel, de, 72300]",
                "BEGIN ? := mdb_medien.fassung_adresse(?, ?, ?, ?); END; [ERKLAERVIDEO, " + id + ", Original,"
                        + " https://example.org/mole.jpg]",
                "COMMIT []");
        p.pruefe("anlegen mit Adresse: Art nach der Datei, Werte vormerken, Medium, Fassung, COMMIT", id > 0
                && soll.equals(f.aufrufe()), abweichung(soll, f.aufrufe()));

        f.vergessen();
        s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("LEER", "Ohne Inhalt", "DOKUMENT", null, null, null),
                Map.of(), Inhalt.ohne(), null));
        soll = List.of("BEGIN mdb_medien.werte_verwerfen; END; []",
                "BEGIN ? := mdb_medien.anlegen(?, ?, ?, ?, ?, ?, ?); END; [ERKLAERVIDEO, LEER, Ohne Inhalt, DOKUMENT, null,"
                        + " null, null]", "COMMIT []");
        p.pruefe("anlegen ohne Inhalt mit gewählter Art: keine Frage nach der Art, keine Fassung", soll.equals(f.aufrufe()),
                abweichung(soll, f.aufrufe()));

        File bild = datei(ordner, "mole_im_nebel.jpg", 2_600_000);
        f.vergessen();
        long vorher = f.hochgeladen();
        int frei = f.freigegeben();
        long[] stand = new long[3];
        long id2 = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("MOLE2", "Mole", null, null, null, null),
                null, Inhalt.einlagern("Original", bild), (n, gesamt) -> {
                    stand[0]++;
                    stand[1] = n;
                    stand[2] = gesamt;
                }));
        p.pruefe("einlagern: die Datei geht in Stücken hoch, der Fortschritt endet bei ihrer Größe", f.hochgeladen() - vorher
                == bild.length() && stand[0] == 3 && stand[1] == bild.length() && stand[2] == bild.length(), stand[0]
                + " Stücke, " + MedienDienst.groesse(stand[1]));
        p.pruefe("einlagern: der Inhalt geht als BLOB an fassung_inhalt, danach ist er freigegeben", f.aufrufe().contains(
                "BEGIN ? := mdb_medien.fassung_inhalt(?, ?, ?, ?, ?); END; [ERKLAERVIDEO, " + id2 + ", Original,"
                        + " mole_im_nebel.jpg, Blob(2600000 Byte)]") && f.freigegeben() == frei + 1
                && "COMMIT []".equals(letzter(f)), String.valueOf(f.aufrufe()));
        Medium neu = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id2));
        p.pruefe("das neue Medium: eine eingelagerte Fassung, sie ist die Hauptfassung", neu != null
                && neu.fassungen().size() == 1 && neu.fassungen().get(0).haupt()
                && "BLOB".equals(neu.fassungen().get(0).speicherart()) && !neu.mitTextdatei(), String.valueOf(neu));

        f.scheitert("mdb_medien.fassung_verweis(", "ORA-20923: Die Datei fehlt.mp4 gibt es in der Quelle MEDIEN nicht.");
        f.vergessen();
        String fehler = wirft(() -> s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("FEHLT", "Fehlt", null, null,
                null, null), null, Inhalt.verweis("Original", "MEDIEN", "fehlt.mp4"), null)));
        p.pruefe("scheitert die Fassung, gibt es auch das Medium nicht: ROLLBACK statt COMMIT", fehler.contains("ORA-20923")
                && "ROLLBACK []".equals(letzter(f)) && !f.aufrufe().contains("COMMIT []"), fehler);
        f.zuruecksetzen();

        File leer = datei(ordner, "leer.bin", 0);
        f.vergessen();
        fehler = wirft(() -> s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("LEER2", "Leer", null, null, null,
                null), null, Inhalt.einlagern("Original", leer), null)));
        p.pruefe("eine leere Datei wird nicht eingelagert", fehler.contains("ist leer") && "ROLLBACK []".equals(letzter(f)),
                fehler);

        File gross = datei(ordner, "gross.bin", 8_000_000);
        f.vergessen();
        f.langsam(40);
        long davor = f.hochgeladen();
        int frei2 = f.freigegeben();
        String[] aus = new String[1];
        s.auftrag("einlagern", a -> MedienDienst.fassung(a, T, id2, Inhalt.einlagern("Groß", gross), null),
                x -> aus[0] = "fertig", x -> aus[0] = String.valueOf(x));
        warte(() -> f.hochgeladen() > davor, 5000);
        s.abbrechen();
        warte(() -> aus[0] != null, 5000);
        f.langsam(0);
        p.pruefe("Abbrechen beim Einlagern: zwischen zwei Stücken, ROLLBACK, BLOB freigegeben, kein Aufruf",
                String.valueOf(aus[0]).contains("abgebrochen") && f.hochgeladen() - davor < gross.length()
                        && f.aufrufe().equals(List.of("ROLLBACK []")) && f.freigegeben() == frei2 + 1, aus[0] + " nach "
                        + MedienDienst.groesse(f.hochgeladen() - davor));

        f.vergessen();
        Map<String, String> geaendert = new LinkedHashMap<>();
        geaendert.put("STAND", null);
        geaendert.put("REIHE", "Küste");
        long fid = s.jetzt("schreiben", a -> {
            MedienDienst.aendern(a, T, id, new Kern("MOLE", "Mole im Nebel, früh", null, null, "de", null), geaendert);
            long roh = MedienDienst.fassung(a, T, id, Inhalt.verweis("Roh", "MEDIEN", "mole.tif"), null);
            MedienDienst.fassungAendern(a, T, roh, "Rohbild");
            MedienDienst.fassungHaupt(a, T, roh);
            MedienDienst.fassungEntfernen(a, T, roh);
            MedienDienst.loeschen(a, T, id);
            return roh;
        });
        List<String> ist = f.aufrufe();
        soll = List.of("BEGIN mdb_medien.werte_verwerfen; END; []",
                "BEGIN mdb_medien.wert(?, ?); END; [STAND, null]",
                "BEGIN mdb_medien.wert(?, ?); END; [REIHE, Küste]",
                "BEGIN mdb_medien.aendern(?, ?, ?, ?, ?, ?, ?, ?); END; [ERKLAERVIDEO, " + id + ", MOLE, Mole im Nebel,"
                        + " früh, null, null, de, null]", "COMMIT []",
                "BEGIN ? := mdb_medien.fassung_verweis(?, ?, ?, ?, ?); END; [ERKLAERVIDEO, " + id + ", Roh, MEDIEN,"
                        + " mole.tif]", "COMMIT []",
                "BEGIN mdb_medien.fassung_aendern(?, ?, ?); END; [ERKLAERVIDEO, " + fid + ", Rohbild]", "COMMIT []",
                "BEGIN mdb_medien.fassung_haupt(?, ?); END; [ERKLAERVIDEO, " + fid + "]", "COMMIT []",
                "BEGIN mdb_medien.fassung_entfernen(?, ?); END; [ERKLAERVIDEO, " + fid + "]", "COMMIT []",
                "BEGIN mdb_medien.loeschen(?, ?); END; [ERKLAERVIDEO, " + id + "]", "COMMIT []");
        p.pruefe("ändern, Fassung dazu, umbenennen, Hauptfassung, entfernen, löschen: je ein Aufruf und COMMIT",
                soll.equals(ist), abweichung(soll, ist));

        List<Quelle> quellen = s.jetzt("quellen", MedienDienst::quellen);
        p.pruefe("Quellen für die Dialoge: drei, MEDIEN zum Schreiben", quellen.size() == 3
                && quellen.get(0).schreibbar() && !quellen.get(1).schreibbar(), String.valueOf(quellen.get(0)));

        p.gleich("Dauer lesen", "72000 · 3723000 · 72300 · null", MedienDienst.dauerMs("1:12") + " · "
                + MedienDienst.dauerMs("1:02:03") + " · " + MedienDienst.dauerMs("72,3") + " · " + MedienDienst.dauerMs(" "));
        p.pruefe("keine Dauer: 1:75, abc, 1:2:3:4", wirft(() -> MedienDienst.dauerMs("1:75")).contains("Dauer")
                && wirft(() -> MedienDienst.dauerMs("abc")).contains("Dauer")
                && wirft(() -> MedienDienst.dauerMs("1:2:3:4")).contains("Dauer"), wirft(() -> MedienDienst.dauerMs("abc")));
        p.gleich("Kennung aus dem Dateinamen", "IMG_0001 · bild · " + "x".repeat(60), MedienDienst.kennungAus(
                "C:\\Bilder\\IMG_0001.JPG") + " · " + MedienDienst.kennungAus("https://example.org/a/bild.png?w=2") + " · "
                + MedienDienst.kennungAus("x".repeat(80) + ".mp4"));

        f.medien(450);
        f.vergessen();
        long ziel = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("ZZZ_GANZ_HINTEN", "Neu", "BILD", null, null,
                null), null, Inhalt.ohne(), null));
        f.vergessen();
        Seite seite = s.jetzt("liste", a -> BibliothekDienst.liste(a, T, "", 0, ziel));
        p.pruefe("Liste mit „zeige dieses Medium“: eine Anweisung mehr, und es kommt seine Seite", seite.nummer() == 2
                && seite.eintrag(ziel) != null && seite.treffer() == 451, seite.bereich());
        f.medien(40);
        f.vergessen();
        s.jetzt("liste", a -> BibliothekDienst.liste(a, T, "", 0, 1L));
        p.gleich("bei einer einzigen Seite fragt die Liste nicht nach der Stelle: zwei Anweisungen", 2, f.alle().size());
    }

    private static String letzter(Stellvertreter f) {
        List<String> l = f.aufrufe();
        return l.isEmpty() ? "" : l.get(l.size() - 1);
    }

    private interface Wurf {
        void tun() throws Exception;
    }

    private static String wirft(Wurf w) {
        try {
            w.tun();
            return "lief ohne Fehler durch";
        } catch (Throwable x) {
            StringBuilder b = new StringBuilder();
            for (Throwable t = x; t != null; t = t.getCause()) {
                b.append(t.getMessage()).append(" | ");
            }
            return b.toString();
        }
    }

    private static String abweichung(List<String> soll, List<String> ist) {
        for (int i = 0; i < Math.max(soll.size(), ist.size()); i++) {
            String a = i < soll.size() ? soll.get(i) : "(fehlt)";
            String b = i < ist.size() ? ist.get(i) : "(fehlt)";
            if (!a.equals(b)) {
                return "Stelle " + (i + 1) + ": soll „" + a + "“, ist „" + b + "“";
            }
        }
        return ist.size() + " Aufrufe";
    }

    // ================================================================ 2 Maske

    private static void maske(C1Zugang.Melder p, Sitzung s, Stellvertreter f, File ordner) throws Exception {
        p.abschnitt("2 Maske für ein Medium");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Maske nicht geprüft");
            return;
        }
        f.quellordner(ordner.getAbsolutePath());
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        List<Quelle> quellen = s.jetzt("quellen", MedienDienst::quellen);
        File bild = datei(ordner, "abend_am_hafen.jpg", 40_000);
        File fremd = datei(Files.createTempDirectory("c2-fremd").toFile(), "woanders.jpg", 10);
        File[] wahl = {bild};
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> wahl[0] == null ? List.of() : List.of(wahl[0]));
        try {
            // ---- neu
            Medienmaske[] m = new Medienmaske[1];
            Long[] fertig = new Long[1];
            JFrame[] fenster = new JFrame[1];
            String[] aus = new String[8];
            SwingUtilities.invokeAndWait(() -> {
                m[0] = new Medienmaske(s, tab, Medienmaske.Modus.NEU, null, quellen, id -> fertig[0] = id);
                fenster[0] = rahmen(m[0], 880, 720);
                m[0].ok();
                aus[0] = m[0].meldung();
                m[0].dateiWaehlen.doClick();
                aus[1] = m[0].kennung.getText() + " · " + m[0].titel.getText();
                m[0].ok();
                aus[2] = m[0].meldung();
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) m[0].felder.get("REIHE")).setze("Hafen");
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) m[0].felder.get("ERSTELLT")).setze("31.02.2026");
                m[0].ok();
                aus[3] = m[0].meldung();
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) m[0].felder.get("ERSTELLT")).setze("24.12.2026");
                m[0].dauer.setze("1:75");
                m[0].ok();
                aus[4] = m[0].meldung();
                m[0].dauer.setze("0:45");
                m[0].titel.setze("Abend am Hafen");
                aus[5] = String.valueOf(m[0].fehler());
                aus[6] = m[0].kern() + " · " + m[0].werte() + " · " + m[0].inhalt().weg() + " · " + m[0].inhalt().bezeichnung();
            });
            p.gleich("neu: vier Wege, „Datei einlagern“ zuerst, Bezeichnung Original", "[EINLAGERN, VERWEIS, ADRESSE, OHNE]"
                    + " · EINLAGERN · Original", m[0].wege() + " · " + m[0].weg() + " · " + m[0].bezeichnung.getText());
            p.gleich("ohne Datei abgelehnt", "Zum Einlagern eine Datei wählen.", aus[0]);
            p.gleich("Datei gewählt: Kennung und Titel vorgeschlagen", "abend_am_hafen · abend am hafen", aus[1]);
            p.gleich("Pflichtspalte leer: abgelehnt", "„Reihe“ ist Pflicht.", aus[2]);
            p.gleich("Datum, das es nicht gibt: abgelehnt", "„Erstellt am“ ist ein Datum, z. B. 24.12.2026.", aus[3]);
            p.pruefe("Dauer 1:75 abgelehnt", aus[4].startsWith("Die Dauer schreibt sich"), aus[4]);
            p.gleich("alles gültig", "null", aus[5]);
            p.gleich("gelesen: Kern, nur die gefüllten eigenen Spalten, Inhalt", "Kern[kennung=abend_am_hafen,"
                    + " titel=Abend am Hafen, art=null, schlagworte=null, sprache=null, dauerMs=45000] · {REIHE=Hafen,"
                    + " ERSTELLT=24.12.2026} · EINLAGERN · Original", aus[6]);
            bild(fenster[0], "c2_maske_neu.png", p);

            f.scheitert("mdb_medien.anlegen(", "ORA-20926: Die Mediatabelle ERKLAERVIDEO hat schon ein Medium mit der"
                    + " Kennung abend_am_hafen.");
            f.vergessen();
            tue(m[0], m[0]::ok);
            p.pruefe("die Datenbank lehnt ab: die Maske bleibt offen und zeigt die Meldung, ROLLBACK", !m[0].geschlossen()
                    && m[0].meldung().contains("ORA-20926") && m[0].ok.isEnabled() && "ROLLBACK []".equals(letzter(f)),
                    m[0].meldung());
            f.zuruecksetzen();
            f.quellordner(ordner.getAbsolutePath());
            f.vergessen();
            tue(m[0], m[0]::ok);
            p.pruefe("zweiter Versuch: angelegt, Maske zu, das neue Medium gemeldet", m[0].geschlossen() && fertig[0] != null
                    && fertig[0] > 0 && f.aufrufe().stream().anyMatch(x -> x.contains("mdb_medien.fassung_inhalt(")
                    && x.endsWith("Original, abend_am_hafen.jpg, Blob(40000 Byte)]")) && "COMMIT []".equals(letzter(f)),
                    "Medium " + fertig[0]);
            p.pruefe("die Art blieb „nach der Datei“: das Studio fragt die Datenbank", f.aufrufe().get(0).equals(
                    "SELECT mdb_laden.art(?) FROM dual [abend_am_hafen.jpg]") && f.aufrufe().stream().anyMatch(
                            x -> x.contains("mdb_medien.anlegen(") && x.contains(", BILD, ")), f.aufrufe().get(0));
            SwingUtilities.invokeAndWait(() -> fenster[0].dispose());

            // ---- verweisen und Adresse
            Medienmaske[] v = new Medienmaske[1];
            String[] aus2 = new String[8];
            SwingUtilities.invokeAndWait(() -> {
                v[0] = new Medienmaske(s, tab, Medienmaske.Modus.NEU, null, quellen, null);
                v[0].waehleWeg(Weg.VERWEIS);
                v[0].quelle.setSelectedItem("MEDIEN");
                v[0].quelleWaehlen.doClick();
                aus2[0] = v[0].dateiname.getText() + " · " + v[0].kennung.getText();
                wahl[0] = fremd;
                v[0].quelleWaehlen.doClick();
                aus2[1] = v[0].meldung() + " · " + v[0].dateiname.getText();
                v[0].quelle.setSelectedItem("VIDEOS_CTX");
                v[0].quelleWaehlen.doClick();
                aus2[2] = v[0].meldung();
                v[0].dateiname.setze("unter/ordner.mp4");
                aus2[3] = String.valueOf(v[0].fehler());
                v[0].dateiname.setze("e01_ctx_rundgang.mp4");
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) v[0].felder.get("REIHE")).setze("CTX");
                aus2[4] = v[0].fehler() + " · " + v[0].inhalt();
                v[0].waehleWeg(Weg.ADRESSE);
                v[0].url.setze("ftp://example.org/a.jpg");
                aus2[5] = String.valueOf(v[0].fehler());
                v[0].url.setze("https://example.org/a.jpg");
                aus2[6] = v[0].fehler() + " · " + v[0].inhalt().url();
                v[0].waehleWeg(Weg.OHNE);
                aus2[7] = v[0].fehler() + " · " + v[0].inhalt().weg() + " · " + v[0].bezeichnung.isEnabled();
            });
            p.gleich("verweisen: Datei im Ordner der Quelle gewählt – ihr Name und der Vorschlag", "abend_am_hafen.jpg ·"
                    + " abend_am_hafen", aus2[0]);
            p.pruefe("eine Datei außerhalb des Ordners der Quelle wird nicht genommen", aus2[1].startsWith("woanders.jpg"
                    + " liegt nicht im Ordner der Quelle MEDIEN") && aus2[1].endsWith(" · abend_am_hafen.jpg"), aus2[1]);
            p.pruefe("Ordner der Quelle von hier nicht erreichbar: Hinweis, den Namen eintippen", aus2[2].startsWith(
                    "Der Ordner der Quelle VIDEOS_CTX ist von hier nicht erreichbar"), aus2[2]);
            p.pruefe("Dateiname mit Ordneranteil abgelehnt", aus2[3].contains("Ordneranteil"), aus2[3]);
            p.gleich("getippter Name gilt", "null · Inhalt[weg=VERWEIS, bezeichnung=Original, datei=null, quelle=VIDEOS_CTX,"
                    + " dateiname=e01_ctx_rundgang.mp4, url=null]", aus2[4]);
            p.pruefe("Adresse ohne http abgelehnt", aus2[5].startsWith("Eine Adresse beginnt mit http"), aus2[5]);
            p.gleich("Adresse gilt", "null · https://example.org/a.jpg", aus2[6]);
            p.gleich("ohne Inhalt: nichts zu prüfen, Bezeichnung aus", "null · OHNE · false", aus2[7]);

            // ---- große Datei und Abbrechen
            File gross = new File(ordner, "riesig.bin");
            try (RandomAccessFile r = new RandomAccessFile(gross, "rw")) {
                r.setLength(MedienDienst.RUECKFRAGE_AB + 1);
            }
            File mittel = datei(ordner, "mittel.bin", 6_000_000);
            Medienmaske[] g = new Medienmaske[1];
            List<String> gefragt = new ArrayList<>();
            f.vergessen();
            SwingUtilities.invokeAndWait(() -> {
                g[0] = new Medienmaske(s, tab, Medienmaske.Modus.NEU, null, quellen, null);
                g[0].nachfrage = d -> {
                    gefragt.add(d.getName() + " " + MedienDienst.groesse(d.length()));
                    return false;
                };
                g[0].datei.setze(gross.getAbsolutePath());
                g[0].kennung.setze("RIESIG");
                g[0].titel.setze("Riesig");
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) g[0].felder.get("REIHE")).setze("x");
                g[0].ok();
            });
            p.pruefe("ab 100 MB fragt die Maske nach; ohne Ja geschieht nichts", gefragt.equals(List.of(
                    "riesig.bin 100,0 MB")) && !g[0].beschaeftigt() && f.aufrufe().isEmpty(), String.valueOf(gefragt));
            Files.deleteIfExists(gross.toPath());
            f.langsam(60);
            long davor = f.hochgeladen();
            SwingUtilities.invokeAndWait(() -> {
                g[0].datei.setze(mittel.getAbsolutePath());
                g[0].ok();
            });
            warte(() -> f.hochgeladen() > davor, 5000);
            String unterwegs = g[0].meldung() + " · Schalter „" + g[0].abbrechen.getText() + "“ · Anlegen frei: "
                    + g[0].ok.isEnabled();
            SwingUtilities.invokeAndWait(g[0]::abbruch);
            warte(() -> !g[0].beschaeftigt(), 5000);
            f.langsam(0);
            p.pruefe("beim Einlagern: Fortschritt in der Maske, „Abbrechen“ bricht ab, nichts gespeichert",
                    unterwegs.contains("Abbrechen") && unterwegs.endsWith("Anlegen frei: false")
                            && "Abgebrochen – nichts gespeichert.".equals(g[0].meldung()) && !g[0].geschlossen()
                            && "ROLLBACK []".equals(letzter(f)) && !f.aufrufe().contains("COMMIT []"), unterwegs + " → "
                            + g[0].meldung());

            // ---- ändern
            long id = fertig[0];
            Medium med = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
            Medienmaske[] ae = new Medienmaske[1];
            Long[] gespeichert = new Long[1];
            String[] aus3 = new String[4];
            f.vergessen();
            SwingUtilities.invokeAndWait(() -> {
                ae[0] = new Medienmaske(s, tab, Medienmaske.Modus.AENDERN, med, quellen, x -> gespeichert[0] = x);
                aus3[0] = ae[0].kennung.getText() + " · " + ae[0].titel.getText() + " · " + ae[0].art.getSelectedItem() + " · "
                        + ae[0].dauer.getText() + " · " + ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) ae[0].felder
                        .get("REIHE")).getText() + " · " + ae[0].ok.getText();
                aus3[1] = String.valueOf(ae[0].werte());
                ae[0].titel.setze("Abend am Hafen, spät");
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) ae[0].felder.get("STAND")).setze("1.0");
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) ae[0].felder.get("REIHE")).setze("");
                aus3[2] = String.valueOf(ae[0].fehler());
                ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) ae[0].felder.get("REIHE")).setze("Küste");
                aus3[3] = ae[0].fehler() + " · " + ae[0].werte() + " · " + ae[0].kern().art() + " · " + ae[0].kern().dauerMs();
            });
            p.gleich("ändern: die Maske ist gefüllt, ohne den Teil „Inhalt“", "abend_am_hafen · Abend am Hafen · Sonstiges ·"
                    + " 0:45 · Hafen · Speichern", aus3[0]);
            p.gleich("unverändert: keine eigene Spalte zu schreiben", "{}", aus3[1]);
            p.gleich("Pflichtspalte geleert: abgelehnt", "„Reihe“ ist Pflicht.", aus3[2]);
            p.gleich("nur die geänderten eigenen Spalten gehen mit; Art und Dauer bleiben", "null · {REIHE=Küste, STAND=1.0}"
                    + " · SONSTIGES · 45000", aus3[3]);
            tue(ae[0], ae[0]::ok);
            List<String> soll = List.of("BEGIN mdb_medien.werte_verwerfen; END; []",
                    "BEGIN mdb_medien.wert(?, ?); END; [REIHE, Küste]", "BEGIN mdb_medien.wert(?, ?); END; [STAND, 1.0]",
                    "BEGIN mdb_medien.aendern(?, ?, ?, ?, ?, ?, ?, ?); END; [ERKLAERVIDEO, " + id + ", abend_am_hafen,"
                            + " Abend am Hafen, spät, SONSTIGES, null, null, 45000]", "COMMIT []");
            p.pruefe("Speichern: Werte vormerken, aendern, COMMIT – Maske zu", soll.equals(f.aufrufe()) && ae[0].geschlossen()
                    && gespeichert[0] != null && gespeichert[0] == id, abweichung(soll, f.aufrufe()));

            // ---- Fassung zu einem Medium mit Textdatei
            Medium e01 = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));
            Medienmaske[] fa = new Medienmaske[1];
            String[] aus4 = new String[3];
            f.vergessen();
            SwingUtilities.invokeAndWait(() -> {
                fa[0] = new Medienmaske(s, tab, Medienmaske.Modus.FASSUNG, e01, quellen, null);
                aus4[0] = fa[0].wege() + " · „" + fa[0].bezeichnung.getText() + "“ · " + fa[0].ok.getText();
                fa[0].waehleWeg(Weg.ADRESSE);
                fa[0].url.setze("https://example.org/rundgang.webm");
                fa[0].bezeichnung.setze("Original");
                aus4[1] = String.valueOf(fa[0].fehler());
                fa[0].bezeichnung.setze("Im Netz, klein");
                aus4[2] = String.valueOf(fa[0].fehler());
            });
            p.gleich("Fassung zu einem Medium mit Textdatei: kein Verweis – der steht in der Textdatei",
                    "[EINLAGERN, ADRESSE] · „“ · Hinzufügen", aus4[0]);
            p.gleich("eine Bezeichnung, die das Medium schon hat: abgelehnt", "Das Medium hat schon eine Fassung „Original“.",
                    aus4[1]);
            tue(fa[0], fa[0]::ok);
            soll = List.of("BEGIN ? := mdb_medien.fassung_adresse(?, ?, ?, ?); END; [ERKLAERVIDEO, 1, Im Netz, klein,"
                    + " https://example.org/rundgang.webm]", "COMMIT []");
            p.pruefe("Hinzufügen: ein Aufruf, COMMIT, Maske zu", "null".equals(aus4[2]) && soll.equals(f.aufrufe())
                    && fa[0].geschlossen(), abweichung(soll, f.aufrufe()));
        } finally {
            Dateiwahl.waehlerSetzen(null);
        }
    }

    // ================================================================ 3 Modul

    private static void modul(C1Zugang.Melder p, Sitzung s, Stellvertreter f) throws Exception {
        p.abschnitt("3 Modul Bibliothek: ändern");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        f.medien(40);
        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            fenster[0] = rahmen(m[0].ansicht(), 1600, 860);
            m[0].sitzungGeaendert(s);
        });
        warte(() -> m[0].ladungen() > 0 && !m[0].laedt(), 5000);
        String[] aus = new String[4];
        SwingUtilities.invokeAndWait(() -> {
            m[0].reiter("Fassungen");
            aus[0] = m[0].neu.isEnabled() + " " + m[0].aendern.isEnabled() + " " + m[0].loeschen.isEnabled() + " "
                    + m[0].fassungDazu.isEnabled();
            aus[1] = m[0].fassungName.isEnabled() + " " + m[0].fassungHaupt.isEnabled() + " " + m[0].fassungWeg.isEnabled();
            m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(2, 2);
            aus[2] = m[0].fassungName.isEnabled() + " " + m[0].fassungHaupt.isEnabled() + " " + m[0].fassungWeg.isEnabled();
            m[0].aendern.doClick();
            aus[3] = m[0].meldung();
        });
        p.gleich("Medium mit Textdatei: Neu, Ändern, Löschen, Fassung hinzufügen frei", "true true true true", aus[0]);
        p.gleich("sein Verweis „Original“: umbenennen, Hauptfassung, entfernen gesperrt", "false false false", aus[1]);
        p.gleich("sein eingelagertes Standbild: umbenennen und entfernen frei, Hauptfassung bleibt die der Textdatei",
                "true false true", aus[2]);
        p.pruefe("„Ändern“ bei einem Medium mit Textdatei: Hinweis statt Maske", aus[3].contains("hat die Textdatei"
                + " e01_ctx_rundgang.txt") && aus[3].contains("C3"), aus[3]);
        p.gleich("Rückfrage vor dem Löschen: was mitgeht und was bleibt", "Das Medium VIDEOS_CTX/E01 – „Rundgang“ löschen?\n"
                + "Mit ihm gehen 4 Fassungen und 9 Marken.\n1 eingelagerter Inhalt ist dann endgültig weg (26,5 KB).\n"
                + "Dateien in den Ordnern bleiben. Auch die Textdatei e01_ctx_rundgang.txt bleibt; ein Ladelauf legt das"
                + " Medium wieder an.", BibliothekModul.loeschText(m[0].medium()));
        bild(fenster[0], "c2_bibliothek.png", p);

        // ein neues Medium ganz hinten: die Liste springt auf seine Seite
        f.medien(450);
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("ZZZ_NEU", "Ganz neu", "BILD", null, null, null),
                Map.of("REIHE", "Hafen"), Inhalt.adresse("Original", "https://example.org/neu.jpg"), null));
        lade(m[0], () -> {
            m[0].suchfeld.setText("rundgang");
            m[0].nachAenderung(id, "Medium angelegt.", true);
        });
        p.pruefe("nach dem Anlegen: Suche geleert, die Seite des neuen Mediums, es ist gewählt, Meldung unten",
                m[0].suchfeld.getText().isEmpty() && m[0].seite().nummer() == 2 && m[0].medium() != null
                        && m[0].medium().id() == id && "Medium angelegt.".equals(m[0].meldung()), m[0].bereich() + " · "
                        + m[0].kopfName() + " · " + m[0].meldung());
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, id, Inhalt.adresse("Klein", "https://example.org/klein.jpg"), null));
        lade(m[0], m[0]::aktualisieren);
        String[] aus2 = new String[2];
        SwingUtilities.invokeAndWait(() -> {
            aus2[0] = m[0].fassungName.isEnabled() + " " + m[0].fassungHaupt.isEnabled() + " " + m[0].fassungWeg.isEnabled();
            m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(1, 1);
            aus2[1] = m[0].fassungName.isEnabled() + " " + m[0].fassungHaupt.isEnabled() + " " + m[0].fassungWeg.isEnabled();
        });
        p.gleich("Medium ohne Textdatei, Hauptfassung gewählt: umbenennen ja, entfernen erst, wenn sie die einzige ist",
                "true false false", aus2[0]);
        p.gleich("die zweite Fassung: alles frei", "true true true", aus2[1]);
        long zweite = m[0].gewaehlteFassung().id();

        f.vergessen();
        lade(m[0], m[0]::fassungZurHaupt);
        p.pruefe("„Zur Hauptfassung“: Aufruf, COMMIT, neu gelesen", f.aufrufe().subList(0, 2).equals(List.of(
                "BEGIN mdb_medien.fassung_haupt(?, ?); END; [ERKLAERVIDEO, " + zweite + "]", "COMMIT []"))
                && m[0].medium().fassungen().get(1).haupt() && !m[0].medium().fassungen().get(0).haupt()
                && m[0].meldung().contains("ist jetzt die Hauptfassung"), m[0].meldung());
        SwingUtilities.invokeAndWait(() -> m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(0, 0));
        long erste = m[0].gewaehlteFassung().id();
        f.vergessen();
        lade(m[0], () -> m[0].fassungUmbenennen("Groß"));
        p.pruefe("umbenennen", f.aufrufe().get(0).equals("BEGIN mdb_medien.fassung_aendern(?, ?, ?); END; [ERKLAERVIDEO, "
                + erste + ", Groß]") && "Groß".equals(m[0].medium().fassungen().get(0).bezeichnung()), m[0].meldung());
        f.vergessen();
        lade(m[0], m[0]::fassungEntfernen);
        p.pruefe("entfernen", f.aufrufe().get(0).equals("BEGIN mdb_medien.fassung_entfernen(?, ?); END; [ERKLAERVIDEO, "
                + erste + "]") && m[0].medium().fassungen().size() == 1, m[0].meldung());

        f.scheitert("mdb_medien.loeschen(", "ORA-20924: Die Mediatabelle ERKLAERVIDEO hat kein Medium mit der Nummer 1.");
        f.vergessen();
        SwingUtilities.invokeAndWait(m[0]::loesche);
        warte(() -> !m[0].laedt(), 5000);
        p.pruefe("die Datenbank lehnt das Löschen ab: Meldung unten, ROLLBACK, das Medium bleibt gewählt",
                m[0].meldung().contains("ORA-20924") && "ROLLBACK []".equals(letzter(f)) && m[0].medium() != null
                        && m[0].medium().id() == id && m[0].loeschen.isEnabled(), m[0].meldung());
        f.zuruecksetzen();
        int zeile = m[0].liste.getSelectedRow();
        long treffer = m[0].seite().treffer();
        f.vergessen();
        lade(m[0], m[0]::loesche);
        p.pruefe("löschen: Aufruf, COMMIT, die Liste hat eines weniger, gewählt ist die Zeile an derselben Stelle",
                f.aufrufe().subList(0, 2).equals(List.of("BEGIN mdb_medien.loeschen(?, ?); END; [ERKLAERVIDEO, " + id + "]",
                        "COMMIT []")) && m[0].seite().treffer() == treffer - 1 && m[0].seite().eintrag(id) == null
                        && m[0].liste.getSelectedRow() == Math.min(zeile, m[0].liste.getRowCount() - 1)
                        && "ZZZ_NEU gelöscht.".equals(m[0].meldung()), m[0].meldung() + " · " + m[0].bereich());

        f.alteVersion();
        lade(m[0], m[0]::aktualisieren);
        f.vergessen();
        String[] aus3 = new String[2];
        SwingUtilities.invokeAndWait(() -> {
            aus3[0] = m[0].neu.isEnabled() + " " + m[0].aendern.isEnabled() + " " + m[0].loeschen.isEnabled() + " "
                    + m[0].fassungDazu.isEnabled() + " " + m[0].fassungWeg.isEnabled();
            m[0].loesche();
            aus3[1] = m[0].meldung();
        });
        p.pruefe("Schema mit anderer Version: alle Schalter aus, die ändern; kein Aufruf", "false false false false false"
                .equals(aus3[0]) && aus3[1].contains("zeigt nur an") && f.aufrufe().isEmpty() && m[0].gesperrt(), aus3[0]
                + " · " + aus3[1]);
        f.zuruecksetzen();
        f.medien(40);
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
    }

    // ================================================================ Maske und Modul an der echten Datenbank (C2Check)

    /**
     * Legt über die Maske „Neu“ ein Medium mit einer eingelagerten Datei an – wie am Bildschirm, nur ohne Dialog.
     *
     * @param eigene Werte für Textfelder eigener Spalten, nach dem Namen der Spalte
     * @return „Nummer|Meldung der Maske“; die Nummer ist leer, wenn nichts angelegt wurde
     */
    public static String maskeAmSchema(Sitzung s, String tabelle, File datei, String kennung, String titel,
            Map<String, String> eigene) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        Mediatabelle tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(tabelle);
        List<Quelle> quellen = s.jetzt("Quellen", MedienDienst::quellen);
        Medienmaske[] m = new Medienmaske[1];
        Long[] fertig = new Long[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new Medienmaske(s, tab, Medienmaske.Modus.NEU, null, quellen, id -> fertig[0] = id);
            m[0].datei.setze(datei.getAbsolutePath());
            m[0].kennung.setze(kennung);
            m[0].titel.setze(titel);
            eigene.forEach((k, w) -> ((com.dan.mediadbstudio.oberflaeche.Kurzfeld) m[0].felder.get(k)).setze(w));
            m[0].ok();
        });
        warte(() -> !m[0].beschaeftigt(), 60000);
        return (fertig[0] == null ? "" : fertig[0]) + "|" + m[0].meldung().trim();
    }

    /**
     * Öffnet das Modul, zeigt das Medium wie nach „Neu“ und löscht es über das Modul.
     *
     * @return „gewähltes Medium|Schalter Ändern, Löschen frei|Meldung nach dem Löschen|Medien danach“
     */
    public static String modulAmSchema(Sitzung s, String tabelle, long id) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            fenster[0] = rahmen(m[0].ansicht(), 1600, 860);
            m[0].sitzungGeaendert(s);
        });
        warte(() -> m[0].ladungen() > 0 && !m[0].laedt(), 20000);
        if (!tabelle.equals(m[0].tabelle())) {
            lade(m[0], () -> m[0].waehleTabelle(tabelle));
        }
        lade(m[0], () -> m[0].nachAenderung(id, "Medium angelegt.", true));
        String gewaehlt = m[0].medium() == null ? "keines" : m[0].medium().kennung();
        String schalter = m[0].aendern.isEnabled() + " " + m[0].loeschen.isEnabled();
        lade(m[0], m[0]::loesche);
        String aus = gewaehlt + "|" + schalter + "|" + m[0].meldung().trim() + "|" + (m[0].seite() == null ? -1
                : m[0].seite().treffer());
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
        return aus;
    }

    // ================================================================ Hilfen

    private static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("C2");
        f.getContentPane().setBackground(com.dan.mediadbstudio.oberflaeche.Look.grund());
        f.getContentPane().add(inhalt);
        f.setPreferredSize(new Dimension(b, h));
        f.pack();
        f.setVisible(true);
        return f;
    }

    private static void bild(JFrame f, String datei, C1Zugang.Melder p) throws Exception {
        Thread.sleep(300);
        BufferedImage b = new BufferedImage(f.getContentPane().getWidth(), f.getContentPane().getHeight(),
                BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = b.createGraphics();
            f.getContentPane().paint(g);
            g.dispose();
        });
        File ordner = new File("docs/pruefung");
        if (ordner.isDirectory()) {
            ImageIO.write(b, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        }
    }

    /** Führt {@code r} auf dem EDT aus und wartet, bis die Maske wieder frei ist. */
    private static void tue(Medienmaske m, Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
        warte(() -> !m.beschaeftigt(), 5000);
    }

    /** Führt {@code r} auf dem EDT aus und wartet, bis das Modul Seite und Medium neu gelesen hat. */
    private static void lade(BibliothekModul m, Runnable r) throws Exception {
        int vorher = m.ladungen();
        SwingUtilities.invokeAndWait(r);
        warte(() -> m.ladungen() > vorher && !m.laedt(), 10000);
    }

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeAndWait(() -> {
            });
        }
    }
}
