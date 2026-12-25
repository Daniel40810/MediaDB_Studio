package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Quelle;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code C3SmokeTest}, im Paket des Moduls: das Modell der Textdatei, die Aufrufe zur
 * Textdatei, der Editor in seinen drei Gestalten und die Schalter des Moduls.
 */
public final class C3Zugang {

    private static final String T = "ERKLAERVIDEO";

    static final String PROBE = "\uFEFFKENNUNG: E01\r\nTITEL: Rundgang\r\nDATEI: e01.mp4\r\ndatei_ohne_stimme : e01_ohne.mp4\r\n"
            + "Zeile ohne Doppelpunkt\r\nSTAND:\r\n\r\n== KURZBESCHREIBUNG ==\r\nEin Rundgang.\r\nZweite Zeile.\r\n\r\n"
            + "== Kapitel ==\r\n0:00  Vorspann\r\n0:08  Verbinden\r\n      mit der Datenbank\r\n1:02:03 Ende\r\n\r\n"
            + "== GESPROCHENER TEXT ==\r\n0:00  Willkommen.\r\n";

    private C3Zugang() {
    }

    public static void pruefen(C1Zugang.Melder p, Sitzung s, C2Zugang.Stellvertreter f) throws Exception {
        modell(p);
        dienst(p, s, f);
        editor(p, s, f);
        modul(p, s, f);
    }

    // ================================================================ 1 Modell

    private static void modell(C1Zugang.Melder p) {
        p.abschnitt("1 Die Textdatei als Modell");
        Textdatei t = Textdatei.lesen(PROBE);
        p.gleich("Kopfzeilen: BOM und CRLF überlesen, Namen groß, was nicht passt, übergangen", "[Kopf[name=KENNUNG,"
                + " wert=E01], Kopf[name=TITEL, wert=Rundgang], Kopf[name=DATEI, wert=e01.mp4], Kopf[name=DATEI_OHNE_STIMME,"
                + " wert=e01_ohne.mp4], Kopf[name=STAND, wert=]]", String.valueOf(t.koepfe()));
        p.gleich("Abschnitte in ihrer Reihenfolge", "KURZBESCHREIBUNG, KAPITEL, GESPROCHENER TEXT", String.join(", ",
                t.teile().stream().map(Textdatei.Teil::name).toList()));
        p.gleich("Kapitel: eine Zeile ohne Zeit setzt das Kapitel davor fort", "[Kapitel[zeit=0:00, titel=Vorspann],"
                + " Kapitel[zeit=0:08, titel=Verbinden mit der Datenbank], Kapitel[zeit=1:02:03, titel=Ende]]",
                String.valueOf(t.kapitel()));
        String geschrieben = t.schreiben();
        p.gleich("geschrieben: feste Form, Kopfzeile ohne Wert bleibt weg", "KENNUNG: E01\nTITEL: Rundgang\nDATEI: e01.mp4\n"
                + "DATEI_OHNE_STIMME: e01_ohne.mp4\n\n== KURZBESCHREIBUNG ==\nEin Rundgang.\nZweite Zeile.\n\n== KAPITEL ==\n"
                + "0:00  Vorspann\n0:08  Verbinden\n      mit der Datenbank\n1:02:03 Ende\n\n== GESPROCHENER TEXT ==\n"
                + "0:00  Willkommen.\n", geschrieben);
        p.pruefe("gelesen und geschrieben bleibt gleich", Textdatei.lesen(geschrieben).schreiben().equals(geschrieben), null);
        p.pruefe("nennt Dateien: ja; ohne die Kopfzeilen DATEI: nein", t.nenntDateien()
                && !Textdatei.lesen("MEDIUM: X\nTITEL: y\n").nenntDateien() && !Textdatei.lesen("DATEI:\nTITEL: y").nenntDateien(),
                null);
        p.gleich("Kapitel als Text: leere Zeilen bleiben weg", "0:00  Anfang\n1:30  Mitte", Textdatei.kapiteltext(List.of(
                new Textdatei.Kapitel("0:00", "Anfang"), new Textdatei.Kapitel("", ""), new Textdatei.Kapitel("1:30", "Mitte"))));
        p.gleich("geprüft: gültig", "null", String.valueOf(t.fehler()));
        p.gleich("geprüft: Kopfzeile doppelt", "Die Kopfzeile TITEL steht mehrfach da.", Textdatei.lesen(
                "TITEL: a\ntitel: b\n").fehler());
        p.gleich("geprüft: keine Kopfzeile mit Wert", "Die Textdatei braucht Kopfzeilen (NAME: Wert), mindestens den Titel.",
                Textdatei.lesen("TITEL:\n\n== KAPITEL ==\n").fehler());
        p.gleich("geprüft: Zeit 0:75", "Kapitel „0:75 Unsinn“: Die Zeit schreibt sich 0:42 oder 1:02:03.", Textdatei.lesen(
                "TITEL: a\n\n== KAPITEL ==\n0:75 Unsinn\n").fehler());
        p.gleich("geprüft: Kapitel ohne Titel", "Kapitel 0:10 braucht einen Titel.", Textdatei.lesen(
                "TITEL: a\n\n== KAPITEL ==\n0:10\n").fehler());
    }

    // ================================================================ 2 Datenschicht

    private static void dienst(C1Zugang.Melder p, Sitzung s, C2Zugang.Stellvertreter f) throws Exception {
        p.abschnitt("2 Datenschicht: Textdatei");
        f.medien(40);
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("MOLE", "Mole im Nebel", "BILD", null, null,
                null), Map.of("REIHE", "Hafen"), Inhalt.ohne(), null));
        f.vergessen();
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, id));
        p.pruefe("Vorschlag für ein Medium ohne Textdatei: eine lesende Anweisung", vorschlag.startsWith("MEDIUM: MOLE\n"
                + "TITEL: Mole im Nebel\n") && f.aufrufe().isEmpty() && f.alle().equals(List.of(
                        "SELECT mdb_medien.text_vorschlag(?, ?) FROM dual [ERKLAERVIDEO, " + id + "]")), String.valueOf(
                                f.alle()));
        String name = s.jetzt("anlegen", a -> MedienDienst.textAnlegen(a, T, id, vorschlag));
        List<String> soll = List.of("BEGIN ? := mdb_medien.text_anlegen(?, ?, ?); END; [ERKLAERVIDEO, " + id + ", "
                + vorschlag + "]", "COMMIT []");
        p.pruefe("Textdatei anlegen: ein Aufruf mit dem Text, COMMIT; der Name kommt zurück", "mole.txt".equals(name)
                && soll.equals(f.aufrufe()), name + " · " + f.aufrufe().size() + " Aufrufe");
        f.vergessen();
        String lang = vorschlag + "\n== ANMERKUNG ==\n" + "Lang und länger. ".repeat(900) + "\n";
        String erg = s.jetzt("speichern", a -> MedienDienst.textSpeichern(a, T, id, lang.replace("Mole im Nebel",
                "Mole am Abend")));
        String wieder = s.jetzt("speichern", a -> MedienDienst.textSpeichern(a, T, id, lang.replace("Mole im Nebel",
                "Mole am Abend")));
        p.pruefe("Speichern: der Text geht ganz hinüber, auch ein langer (als CLOB); Ergebnis des Laders",
                "AKTUALISIERT".equals(erg) && "UNVERAENDERT".equals(wieder) && f.aufrufe().size() == 4
                        && f.aufrufe().get(0).startsWith("BEGIN ? := mdb_medien.text_speichern(?, ?, ?); END; [ERKLAERVIDEO, "
                        + id + ", MEDIUM: MOLE\n") && f.aufrufe().get(0).endsWith("länger. \n]")
                        && f.aufrufe().get(0).length() > 15_000 && "COMMIT []".equals(f.aufrufe().get(1)), erg + " · "
                        + wieder + " · " + f.aufrufe().get(0).length() + " Zeichen");
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium m = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
        p.gleich("danach: Titel aus der Textdatei, Textdatei in MEDIEN, keine Verweise aus ihr", "Mole am Abend · MEDIEN ·"
                + " mole.txt · false", m.titel() + " · " + m.textQuelle() + " · " + m.textDatei() + " · "
                + m.verweiseAusTextdatei());
        f.vergessen();
        String kopie = s.jetzt("kopieren", a -> MedienDienst.textKopieren(a, T, 1, null, null));
        Medium e01 = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));
        f.vergessen();
        s.jetzt("kopieren", a -> MedienDienst.textKopieren(a, T, 2, "MEDIEN", "anders.txt"));
        p.pruefe("Kopie nach MEDIEN: ein Aufruf, COMMIT; das Medium hängt an der Kopie, die Dateien tragen ihre Quelle",
                "e01_ctx_rundgang.txt".equals(kopie) && "MEDIEN".equals(e01.textQuelle()) && e01.text().startsWith(
                        "MEDIUM: VIDEOS_CTX/E01\n") && e01.text().contains("DATEI: VIDEOS_CTX/e01_ctx_rundgang.mp4")
                        && e01.verweiseAusTextdatei() && f.aufrufe().equals(List.of(
                                "BEGIN ? := mdb_medien.text_kopieren(?, ?, NVL(?, 'MEDIEN'), ?); END; [ERKLAERVIDEO, 2,"
                                        + " MEDIEN, anders.txt]", "COMMIT []")), kopie + " · " + f.aufrufe());
        f.scheitert("mdb_medien.text_speichern(", "ORA-20922: Kopfzeile ERSTELLT: \"bald\" ist kein Datum.");
        f.vergessen();
        String fehler;
        try {
            s.jetzt("speichern", a -> MedienDienst.textSpeichern(a, T, id, "TITEL: x\n"));
            fehler = "lief durch";
        } catch (Exception x) {
            fehler = String.valueOf(x.getCause() == null ? x : x.getCause());
        }
        p.pruefe("lehnt die Datenbank ab: ROLLBACK", fehler.contains("ORA-20922") && "ROLLBACK []".equals(f.aufrufe().get(
                f.aufrufe().size() - 1)), fehler);
        f.zuruecksetzen();
    }

    // ================================================================ 3 Editor

    private static void editor(C1Zugang.Melder p, Sitzung s, C2Zugang.Stellvertreter f) throws Exception {
        p.abschnitt("3 Editor für die Textdatei");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Editor nicht geprüft");
            return;
        }
        f.medien(40);
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium e01 = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));

        // ---- nur lesen
        Texteditor[] n = new Texteditor[1];
        String[] fertig = new String[1];
        String[] aus = new String[10];
        f.vergessen();
        SwingUtilities.invokeAndWait(() -> {
            n[0] = new Texteditor(s, T, e01, Texteditor.Modus.NUR_LESEN, e01.text(), x -> fertig[0] = x);
            aus[0] = n[0].ok.getText() + " · " + n[0].kopf("TITEL").isEnabled() + " · " + n[0].rohtext.isEditable() + " · "
                    + n[0].kopfFelder.size() + " Kopfzeilen · " + n[0].kapitelFelder.size() + " Kapitel · "
                    + n[0].teilFelder.keySet();
            aus[1] = n[0].kopfzeile();
        });
        p.gleich("Quelle nur zum Lesen: Felder gesperrt, Schalter „Kopie nach MEDIEN“", "Kopie nach MEDIEN · false · false ·"
                + " 10 Kopfzeilen · 7 Kapitel · [KURZBESCHREIBUNG, SCHRITTE, GESPROCHENER TEXT]", aus[0]);
        p.pruefe("oben steht, wo die Datei liegt und was der Schalter tut", aus[1].startsWith("VIDEOS_CTX /"
                + " e01_ctx_rundgang.txt · die Quelle wird nur gelesen"), aus[1]);
        tue(n[0], n[0]::ok);
        p.pruefe("Kopie nach MEDIEN: ein Aufruf, COMMIT, Editor zu, Meldung für das Modul", n[0].geschlossen()
                && f.aufrufe().size() == 2 && f.aufrufe().get(0).startsWith("BEGIN ? := mdb_medien.text_kopieren(")
                && String.valueOf(fertig[0]).startsWith("Kopie e01_ctx_rundgang.txt in MEDIEN angelegt"), fertig[0]);

        // ---- bearbeiten (die Kopie liegt jetzt in MEDIEN)
        Medium kopie = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));
        Texteditor[] e = new Texteditor[1];
        JFrame[] fenster = new JFrame[1];
        boolean[] gefragt = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            e[0] = new Texteditor(s, T, kopie, Texteditor.Modus.BEARBEITEN, kopie.text(), x -> fertig[0] = x);
            e[0].verwerfen = () -> {
                gefragt[0] = true;
                return false;
            };
            fenster[0] = rahmen(e[0], 1020, 800);
            aus[0] = e[0].ok.getText() + " · " + e[0].kopf("TITEL").isEnabled() + " · " + e[0].kopf("MEDIUM").isEnabled()
                    + " · " + e[0].kopf("KENNUNG").isEnabled() + " · " + e[0].kopf("DATEI").getText() + " · "
                    + e[0].geaendert();
            e[0].schliesse();
            aus[1] = e[0].geschlossen() + " " + gefragt[0];
        });
        int[] oben = new int[2];
        SwingUtilities.invokeAndWait(() -> {
            e[0] = new Texteditor(s, T, kopie, Texteditor.Modus.BEARBEITEN, kopie.text() + "\n== NACHWEISE ==\n" + "Zeile\n".repeat(40),
                    x -> fertig[0] = x);
            fenster[0].getContentPane().removeAll();
            fenster[0].getContentPane().add(e[0]);
            fenster[0].validate();
        });
        for (int i = 0; i < 2; i++) {
            Thread.sleep(250); // die Schreibmarken der Felder rücken ihr Feld erst danach ins Bild
            int nr = i;
            SwingUtilities.invokeAndWait(() -> {
                javax.swing.JScrollPane r = (javax.swing.JScrollPane) SwingUtilities.getAncestorOfClass(javax.swing.JScrollPane.class,
                        e[0].kopf("TITEL"));
                oben[nr] = r.getVerticalScrollBar().getValue() + (r.getVerticalScrollBar().getMaximum() > 2 * r.getHeight() ? 0 : 10_000);
                if (nr == 0) {
                    e[0].kopfHinzufuegen();
                }
            });
        }
        p.gleich("eine lange Textdatei öffnet der Editor am Anfang; eine neue Kopfzeile verschiebt das Formular nicht (seit"
                + " 0.14.5)", "0 · 0", oben[0] + " · " + oben[1]);
        p.gleich("Quelle zum Schreiben: „Speichern“, Felder frei – nur MEDIUM und KENNUNG liegen fest", "Speichern · true ·"
                + " false · false · VIDEOS_CTX/e01_ctx_rundgang.mp4 · false", aus[0]);
        p.gleich("unverändert schließt der Editor ohne Frage", "true false", aus[1]);
        SwingUtilities.invokeAndWait(() -> {
            e[0] = new Texteditor(s, T, kopie, Texteditor.Modus.BEARBEITEN, kopie.text(), x -> fertig[0] = x);
            e[0].verwerfen = () -> {
                gefragt[0] = true;
                return false;
            };
            fenster[0].getContentPane().removeAll();
            fenster[0].getContentPane().add(e[0]);
            fenster[0].validate();
            e[0].kopf("TITEL").setze("Rundgang, neu geschnitten");
            e[0].kapitelFelder.get(1)[1].setze("Anmelden");
            e[0].kapitelHinzufuegen();
            e[0].kapitelFelder.get(7)[0].setze("1:75");
            e[0].kapitelFelder.get(7)[1].setze("Abspann");
            e[0].kopfHinzufuegen();
            e[0].kopfFelder.get(e[0].kopfFelder.size() - 1)[0].setze("anlass");
            e[0].kopfFelder.get(e[0].kopfFelder.size() - 1)[1].setze("Jahresende");
            e[0].teilFelder.get("KURZBESCHREIBUNG").setze("Neu: kürzer.");
            e[0].ok();
            aus[2] = e[0].meldung();
            e[0].kapitelFelder.get(7)[0].setze("1:15");
            e[0].schliesse();
            aus[3] = e[0].geschlossen() + " " + gefragt[0] + " " + e[0].geaendert();
        });
        p.gleich("Kapitelzeit 1:75: abgelehnt, bevor die Datenbank gefragt wird", "Kapitel „1:75  Abspann“: Die Zeit schreibt"
                + " sich 0:42 oder 1:02:03.", aus[2]);
        p.gleich("geändert: „Schließen“ fragt; ohne Ja bleibt der Editor offen", "false true true", aus[3]);
        bild(fenster[0], "c3_editor.png", p);
        SwingUtilities.invokeAndWait(() -> {
            e[0].zeige(Texteditor.ROHTEXT);
            aus[4] = e[0].rohtext.getText();
        });
        p.pruefe("Rohtext zeigt, was im Formular steht: Titel, Kapitel, neue Kopfzeile, Abschnitt", aus[4].contains(
                "TITEL: Rundgang, neu geschnitten\n") && aus[4].contains("\nANLASS: Jahresende\n") && aus[4].contains(
                        "0:08  Anmelden\n") && aus[4].contains("1:15  Abspann\n") && aus[4].contains(
                                "== KURZBESCHREIBUNG ==\nNeu: kürzer.\n") && aus[4].startsWith("MEDIUM: VIDEOS_CTX/E01\n"),
                aus[4].substring(0, Math.min(60, aus[4].length())).replace("\n", "⏎"));
        bild(fenster[0], "c3_rohtext.png", p);
        SwingUtilities.invokeAndWait(() -> {
            e[0].rohtext.setText(e[0].rohtext.getText().replace("SPRACHE: de\n", "SPRACHE: de\nORT: Mole\n"));
            e[0].zeige(Texteditor.FORMULAR);
            aus[5] = e[0].kopf("ORT") == null ? "fehlt" : e[0].kopf("ORT").getText() + " · " + e[0].kapitelFelder.size()
                    + " Kapitel · " + e[0].kopf("TITEL").getText();
        });
        p.gleich("im Rohtext ergänzt, zurück im Formular: die Kopfzeile ist da", "Mole · 8 Kapitel · Rundgang, neu"
                + " geschnitten", aus[5]);
        f.scheitert("mdb_medien.text_speichern(", "ORA-20923: Die Datei e01_ctx_rundgang.mp4 der Fassung \"Original\" gibt"
                + " es in der Quelle VIDEOS_CTX nicht.");
        tue(e[0], e[0]::ok);
        p.pruefe("die Datenbank lehnt ab: der Editor bleibt offen und zeigt die Meldung", !e[0].geschlossen()
                && e[0].meldung().contains("ORA-20923") && e[0].ok.isEnabled(), e[0].meldung());
        f.zuruecksetzen();
        f.vergessen();
        tue(e[0], e[0]::ok);
        p.pruefe("Speichern: ein Aufruf mit dem ganzen Text, COMMIT, Editor zu", e[0].geschlossen() && f.aufrufe().size() == 2
                && f.aufrufe().get(0).startsWith("BEGIN ? := mdb_medien.text_speichern(?, ?, ?); END; [ERKLAERVIDEO, 1,"
                        + " MEDIUM: VIDEOS_CTX/E01\n") && f.aufrufe().get(0).contains("\nORT: Mole\n")
                && "Textdatei gespeichert, VIDEOS_CTX/E01 neu geladen.".equals(fertig[0]), fertig[0]);

        // ---- anlegen
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("IMG 1", "Abend", "BILD", null, null, null),
                Map.of("REIHE", "Hafen"), Inhalt.ohne(), null));
        Medium neu = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, id));
        Texteditor[] an = new Texteditor[1];
        f.vergessen();
        SwingUtilities.invokeAndWait(() -> {
            an[0] = new Texteditor(s, T, neu, Texteditor.Modus.ANLEGEN, vorschlag, x -> fertig[0] = x);
            aus[6] = an[0].ok.getText() + " · " + an[0].kopf("MEDIUM").getText() + " · " + an[0].kopf("REIHE").getText()
                    + " · " + an[0].teilFelder.keySet();
            an[0].kopf("TITEL").setze("Abend am Hafen");
        });
        p.gleich("ohne Textdatei: der Editor beginnt mit dem Vorschlag aus dem Datensatz", "Anlegen · IMG 1 · Hafen ·"
                + " [KURZBESCHREIBUNG]", aus[6]);
        tue(an[0], an[0]::ok);
        p.pruefe("Anlegen: ein Aufruf, COMMIT, Editor zu", an[0].geschlossen() && f.aufrufe().size() == 2
                && f.aufrufe().get(0).startsWith("BEGIN ? := mdb_medien.text_anlegen(?, ?, ?); END; [ERKLAERVIDEO, " + id
                        + ", MEDIUM: IMG 1\nTITEL: Abend am Hafen\n") && "Textdatei img_1.txt in MEDIEN angelegt.".equals(
                                fertig[0]), fertig[0]);
        SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
    }

    // ================================================================ 4 Modul

    private static void modul(C1Zugang.Melder p, Sitzung s, C2Zugang.Stellvertreter f) throws Exception {
        p.abschnitt("4 Modul Bibliothek: Textdatei");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        f.medien(40);
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        List<Quelle> quellen = s.jetzt("quellen", MedienDienst::quellen);
        long id = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("AAA", "Ganz vorn", "BILD", null, null, null),
                Map.of("REIHE", "Hafen"), Inhalt.adresse("Original", "https://example.org/a.jpg"), null));
        s.jetzt("fassung", a -> MedienDienst.fassung(a, T, id, Inhalt.verweis("Roh", "MEDIEN", "a.tif"), null));
        Medium ohne = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
        Medium e01 = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 1));
        Medium ord = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, 31));
        p.gleich("wie der Editor öffnet: ohne Textdatei anlegen; Quelle nur zum Lesen oder unbekannt: nur lesen",
                "ANLEGEN · NUR_LESEN · NUR_LESEN", BibliothekModul.editorModus(ohne, quellen) + " · "
                        + BibliothekModul.editorModus(e01, quellen) + " · " + BibliothekModul.editorModus(ord, quellen));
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
            m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(1, 1);
            aus[0] = m[0].medium().kennung() + " · " + m[0].textKnopf.getText() + " · " + m[0].fassungName.isEnabled() + " "
                    + m[0].fassungHaupt.isEnabled() + " " + m[0].fassungWeg.isEnabled();
        });
        p.gleich("Medium ohne Textdatei: „Textdatei anlegen …“; sein Verweis ist frei", "AAA · Textdatei anlegen … · true"
                + " true true", aus[0]);
        String vorschlag = s.jetzt("vorschlag", a -> MedienDienst.textVorschlag(a, T, id));
        s.jetzt("anlegen", a -> MedienDienst.textAnlegen(a, T, id, vorschlag));
        lade(m[0], () -> m[0].nachAenderung(id, "Textdatei aaa.txt in MEDIEN angelegt.", false));
        SwingUtilities.invokeAndWait(() -> {
            m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(1, 1);
            aus[1] = m[0].textKnopf.getText() + " · " + BibliothekModul.editorModus(m[0].medium(), quellen) + " · "
                    + m[0].medium().textDatei() + " · " + m[0].fassungName.isEnabled() + " " + m[0].fassungHaupt.isEnabled()
                    + " " + m[0].fassungWeg.isEnabled() + " · " + m[0].meldung();
        });
        p.gleich("danach: „Textdatei …“ zum Bearbeiten; die Textdatei nennt keine Dateien, der Verweis bleibt frei",
                "Textdatei … · BEARBEITEN · aaa.txt · true true true · Textdatei aaa.txt in MEDIEN angelegt.", aus[1]);
        bild(fenster[0], "c3_bibliothek.png", p);
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
        f.medien(40);
    }

    // ================================================================ Editor an der echten Datenbank (C3Check)

    /**
     * Öffnet den Editor zum Bearbeiten, setzt im Formular die Kopfzeile {@code kopf} und speichert.
     *
     * @return „wie geöffnet|Meldung für das Modul“ – oder die Meldung des Editors, wenn er offen blieb
     */
    public static String editorAmSchema(Sitzung s, String tabelle, long id, String kopf, String wert) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        Mediatabelle tab = s.jetzt("Katalog", BibliothekDienst::katalog).tabelle(tabelle);
        Medium m = s.jetzt("lesen", a -> BibliothekDienst.medium(a, tab, id));
        List<Quelle> quellen = s.jetzt("Quellen", MedienDienst::quellen);
        Texteditor[] e = new Texteditor[1];
        String[] fertig = new String[1];
        List<String> modus = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            Texteditor.Modus wie = BibliothekModul.editorModus(m, quellen);
            modus.add(wie.name());
            e[0] = new Texteditor(s, tabelle, m, wie, m.text(), x -> fertig[0] = x);
            if (e[0].kopf(kopf) != null && e[0].kopf(kopf).isEnabled()) {
                e[0].kopf(kopf).setze(wert);
            }
            e[0].ok();
        });
        warte(() -> !e[0].beschaeftigt(), 60000);
        return modus.get(0) + "|" + (fertig[0] != null ? fertig[0] : "offen geblieben: " + e[0].meldung().trim());
    }

    // ================================================================ Hilfen

    private static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("C3");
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

    private static void tue(Texteditor e, Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
        warte(() -> !e.beschaeftigt(), 5000);
    }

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
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
