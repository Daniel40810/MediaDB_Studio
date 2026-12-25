package com.dan.mediadbstudio.betrachter;

import com.dan.mediadbstudio.betrachter.Inhaltsdienst.Darstellung;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.D2Medien;
import com.dan.mediadbstudio.betrachter.wiedergabe.D3Ansicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Probeabspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.betrachter.wiedergabe.Vlc;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Dateiwahl;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * Die Prüfungen von {@code D3SmokeTest} und der Teil von {@code D3Check}, der das Modul Betrachter bedient:
 * Sprungmarken, Plakat, Wechsel der Fassung, Standbild – im Paket des Moduls, weil sie dieselben Methoden rufen wie
 * die Schalter.
 */
public final class D3Zugang {

    /** Was die Prüfungen vom Stellvertreter der Datenbank brauchen – über das von D2 hinaus. */
    public interface Stellvertreter extends D2Zugang.Stellvertreter {

        /** Legt fest, was der Stellvertreter auf Anweisungen mit diesem Teil antwortet. */
        void antwort(String teil, List<Object[]> zeilen);
    }

    /**
     * Was {@code D3Check} von einem Lauf mit VLC an der Datenbank wissen will.
     *
     * @param plakat          Maße des Plakats, oder „keines“
     * @param schalter        die Listen der Sprungmarken mit ihrer Zahl
     * @param laufendesKapitel das Kapitel, das nach dem Spielen hervorgehoben war
     * @param untertitel      die Untertitelzeile nach dem Spielen
     * @param zeitVorWechsel  die Stelle beim Wechsel der Fassung
     * @param zeitNachWechsel die Stelle kurz danach
     * @param nachWechsel     der Zustand nach dem Wechsel aus dem Spielen
     * @param nachWechselPause der Zustand nach dem Wechsel aus der Pause
     * @param bildNachPause   die Stelle, die das Bild nach dem Wechsel aus der Pause zeigt (Probefilm), sonst -1
     * @param zeitInPause     die Stelle nach dem Wechsel aus der Pause
     * @param standbild       Maße der PNG-Datei
     * @param stelleImStandbild die Stelle, die das Standbild zeigt (Probefilm), sonst -1
     * @param zeitStandbild   die Stelle, an der es aufgenommen wurde
     * @param eingelagert     die Bezeichnung der neuen Fassung, oder die Fehlermeldung
     * @param medium          das Medium nach dem Einlagern
     * @param spieltWeiter    lief die Wiedergabe nach dem Einlagern in derselben Ansicht weiter?
     */
    public record Lauf(String plakat, List<String> schalter, int striche, String laufendesKapitel, String untertitel,
            long zeitVorWechsel, long zeitNachWechsel, String nachWechsel, String meldungNachWechsel,
            String nachWechselPause, double bildNachPause, long zeitInPause, String standbild, double stelleImStandbild,
            long zeitStandbild, String meldungStandbild, String eingelagert, Medium medium, boolean spieltWeiter) {
    }

    private static final String T = "ERKLAERVIDEO";

    private D3Zugang() {
    }

    public static void pruefen(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang, File ordner) throws Exception {
        D3Ansicht.pruefen(p);
        modul(p, s, f, zugang, ordner);
        vlc(p, s, f, zugang, ordner);
    }

    // ================================================================ 2 Modul

    private static void modul(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang, File ordner) throws Exception {
        p.abschnitt("2 Modul Betrachter: Marken, Plakat, Fassungswechsel, Standbild");
        p.gleich("Name und Bezeichnung eines Standbilds", "VIDEOS_CTX_E01_0-43.png · Standbild 1:02:05",
                BetrachterModul.standbildName(medium("VIDEOS_CTX/E01", List.of()), 43_900) + " · "
                        + BetrachterModul.standbildBezeichnung(medium("x", List.of()), 3_725_000));
        p.gleich("gibt es die Bezeichnung schon, bekommt sie eine Nummer", "Standbild 0:43 (3)",
                BetrachterModul.standbildBezeichnung(medium("x", List.of(D1Zugang.fassung(1, "Standbild 0:43", "BLOB", null,
                        null, null, "a.png", "image/png", 5L, null), D1Zugang.fassung(2, "standbild 0:43 (2)", "BLOB",
                        null, null, null, "b.png", "image/png", 5L, null))), 43_000));
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Modul nicht geprüft");
            return;
        }
        f.zuruecksetzen();
        byte[] film = D1Zugang.muster(2_600_000);
        f.inhalt(11, film);
        f.inhalt(12, film);
        long ton = f.fassung(1, "Hörfassung", "BLOB", null, null, null, "ton.wav", "audio/wav", D1Zugang.muster(300_000));
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));

        BetrachterModul[] m = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        List<Probeabspieler> spieler = Collections.synchronizedList(new ArrayList<>());
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BetrachterModul();
            m[0].oeffnerSetzen(x -> { });
            m[0].stromzugangSetzen(zugang);
            D2Zugang.probeEinsetzen(m[0], spieler);
            fenster[0] = D1Zugang.rahmen(m[0].ansicht(), 1500, 900);
            m[0].sitzungGeaendert(s);
        });

        // Marken und Plakat
        f.vergessen();
        D1Zugang.oeffne(m[0], tab, eins, null);
        Reiter r = m[0].vorn();
        FilmAnsicht v = r.film();
        if (v == null) {
            p.pruefe("der Reiter zeigt die Wiedergabe", false, String.valueOf(r.ansicht()));
            SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
            return;
        }
        Probeabspieler a = spieler.get(0);
        p.pruefe("die Wiedergabe bekommt die Marken des Mediums: sieben Kapitel, zwei Zeilen gesprochener Text",
                v.markenliste().isVisible() && v.markenliste().schalter().equals(List.of("Kapitel 7",
                        "Gesprochener Text 2")) && "0:43 Auswerten".equals(v.markenliste().zeilen().get(4)),
                v.markenliste().schalter() + " · " + v.markenliste().zeilen());
        BufferedImage plakat = v.flaeche().plakat();
        p.pruefe("das Plakat ist die Bild-Fassung „Standbild“ (640 × 360), geholt über die Sitzung – der Strom für"
                + " den Film kommt weiter über die zweite Verbindung", plakat != null && plakat.getWidth() == 640
                && plakat.getHeight() == 360 && D2Zugang.nurStromUndPlakat(f, 11), (plakat == null ? "kein Plakat"
                : plakat.getWidth() + " × " + plakat.getHeight()) + " · " + f.faeden());
        Thread.sleep(150);
        D1Zugang.bild(fenster[0], "d3_bereit.png", p);
        SwingUtilities.invokeAndWait(v::umschalten);
        a.vor(43_500);
        D2Ansicht.warte(() -> v.markenliste().laufend() == 4, 2000);
        p.pruefe("gespielt bis 0:43: sieben Striche auf der Leiste, das Kapitel „Auswerten“ läuft", D3Ansicht.striche(v)
                == 7 && v.markenliste().laufend() == 4, D3Ansicht.striche(v) + " Striche · laufend "
                + v.markenliste().laufend());
        a.vergessen();
        D3Ansicht.druecke(v, "kapitelVor");
        p.gleich("„Kapitel vor“ springt zum nächsten Kapitel", "[springe 54000]", String.valueOf(a.befehle()));
        SwingUtilities.invokeAndWait(() -> v.springe(43_500));
        D3Ansicht.druecke(v, "untertitel");
        SwingUtilities.invokeAndWait(() -> v.springe(9_000));
        p.gleich("Untertitel zugeschaltet, bei 0:09", "Zuerst verbinden wir das Studio mit der Datenbank.",
                v.flaeche().untertitel());
        Thread.sleep(150);
        D1Zugang.bild(fenster[0], "d3_film.png", p);
        D3Ansicht.druecke(v, "untertitel");
        SwingUtilities.invokeAndWait(() -> v.springe(43_500));

        // Wechsel der Fassung: spielend, daneben der gesprochene Text
        boolean anfangsKapitel = v.markenliste().zeigtKapitel();
        SwingUtilities.invokeAndWait(() -> v.markenliste().zeige(false));
        f.vergessen();
        D1Zugang.waehle(m[0], r, eins.fassungen().get(1));
        Probeabspieler b = spieler.get(spieler.size() - 1);
        FilmAnsicht vb = r.film();
        p.pruefe("Fassung „Ohne Stimme“ gewählt, während der Film läuft: Die neue Wiedergabe setzt bei 0:43 fort und"
                + " spielt; die alte ist freigegeben", vb != null && vb != v && b != a && a.geschlossen()
                && nachLade(b).equals(List.of("lade Strom e01_ctx_rundgang_ohne_stimme.mp4", "springe 43500", "spielen"))
                && b.zustand() == Zustand.SPIELT && b.zeitMs() == 43_500, nachLade(b) + " · " + b.zustand());
        p.pruefe("Meldezeile nennt den Wechsel; das Plakat wird nicht noch einmal geholt, die Marken bleiben",
                r.meldung().startsWith("Fassung gewechselt bei 0:43 – gelesen wird stückweise") && f.anweisungen().equals(
                        List.of("SELECT zeiger FROM erklaervideo_fassung_v WHERE fassung_id = ? [12]")) && vb != null
                        && vb.flaeche().plakat() == plakat && vb.markenliste().schalter().size() == 2, r.meldung()
                        + " · " + f.anweisungen());
        if (vb == null) {
            SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
            return;
        }
        p.pruefe("die Liste neben dem Bild bleibt beim Wechsel, was sie war: Sie zeigt weiter den gesprochenen Text und nicht"
                + " wieder die Kapitel (seit 0.14.4)", anfangsKapitel && !vb.markenliste().zeigtKapitel()
                && vb.markenliste().zeilen().size() == 2, vb.markenliste().zeilen().toString());
        // Wechsel der Fassung: in der Pause, mit Tempo
        SwingUtilities.invokeAndWait(() -> {
            b.setzeTempo(1.5f);
            vb.umschalten();
        });
        D1Zugang.waehle(m[0], r, eins.fassungen().get(0));
        Probeabspieler c = spieler.get(spieler.size() - 1);
        p.pruefe("zurück zur Fassung „Original“ aus der Pause, Tempo 1,5×: Stelle und Tempo bleiben, und die"
                + " Wiedergabe steht wieder in der Pause", nachLade(c).equals(List.of("lade Strom e01_ctx_rundgang.mp4",
                "springe 43500", "zeigeStelle", "  spielen", "  pause")) && c.tempo() == 1.5f && c.zustand() == Zustand.PAUSE && c.zeitMs()
                == 43_500, nachLade(c) + " · Tempo " + c.tempo() + " · " + c.zustand());
        // über ein Bild hinweg: von vorn
        D1Zugang.waehle(m[0], r, eins.fassungen().get(2));
        D1Zugang.waehle(m[0], r, eins.fassungen().get(0));
        Probeabspieler d = spieler.get(spieler.size() - 1);
        FilmAnsicht vd = r.film();
        p.pruefe("über die Fassung „Standbild“ hinweg (ein Bild) beginnt der Film von vorn: bereit, nichts übernommen",
                nachLade(d).equals(List.of("lade Strom e01_ctx_rundgang.mp4")) && d.zustand() == Zustand.BEREIT
                        && r.meldung().startsWith("Wiedergabe über VLC"), nachLade(d) + " · " + r.meldung());
        boolean text = !vd.markenliste().zeigtKapitel();
        SwingUtilities.invokeAndWait(() -> vd.markenliste().zeige(true));
        p.pruefe("auch über das Bild hinweg bleibt es der gesprochene Text; ein Klick auf „Kapitel“ schaltet zurück (seit 0.14.4)",
                text && vd.markenliste().zeigtKapitel(), null);

        // Standbild: vor dem Start gibt es keines
        List<Dateiwahl.Anfrage> gefragt = new ArrayList<>();
        File png = new File(ordner, "standbild.png");
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> {
            gefragt.add(anfrage);
            return List.of(png);
        });
        SwingUtilities.invokeAndWait(() -> m[0].standbildSpeichern(r));
        D2Ansicht.warte(() -> !m[0].laedt(), 5000);
        p.pruefe("vor dem Start gibt es kein Standbild: Die Meldezeile sagt es, gefragt und geschrieben wird nichts",
                !D3Ansicht.standbildFrei(vd) && gefragt.isEmpty() && !png.exists() && r.meldung().contains(
                        "erst die Wiedergabe starten"), r.meldung());
        // Standbild als PNG
        SwingUtilities.invokeAndWait(vd::umschalten);
        d.vor(12_300);
        D2Ansicht.warte(() -> D3Ansicht.standbildFrei(vd), 2000);
        D3Ansicht.druecke(vd, "standbild");
        JPopupMenu menue = m[0].standbildMenue();
        List<String> punkte = new ArrayList<>();
        if (menue != null) {
            for (java.awt.Component k : menue.getComponents()) {
                if (k instanceof JMenuItem i) {
                    punkte.add(i.getText());
                }
            }
            SwingUtilities.invokeAndWait(() -> menue.setVisible(false));
        }
        p.gleich("der Knopf „Standbild“ fragt, wohin mit dem Bild", "[Als PNG speichern …, Als neue Fassung einlagern]",
                String.valueOf(punkte));
        SwingUtilities.invokeAndWait(() -> m[0].standbildSpeichern(r));
        D2Ansicht.warte(() -> !m[0].laedt(), 5000);
        BufferedImage gelesen = png.isFile() ? ImageIO.read(png) : null;
        p.pruefe("„Als PNG speichern …“ schlägt Kennung und Stelle als Namen vor und schreibt das Bild in seiner"
                + " eigenen Größe", gefragt.size() == 1 && "VIDEOS_CTX_E01_0-12.png".equals(gefragt.get(0).vorschlag())
                && gelesen != null && gelesen.getWidth() == 1920 && gelesen.getHeight() == 1080 && r.meldung().startsWith(
                "Standbild bei 0:12 gespeichert: " + png.getAbsolutePath() + " · 1920 × 1080 · ") && !new File(ordner,
                "standbild.png.teil").exists(), (gefragt.isEmpty() ? "nicht gefragt" : gefragt.get(0).vorschlag()) + " · "
                + r.meldung());
        Dateiwahl.waehlerSetzen(null);

        // Standbild einlagern
        f.vergessen();
        int reste = standbildOrdner();
        SwingUtilities.invokeAndWait(() -> m[0].standbildEinlagern(r));
        D2Ansicht.warte(() -> !m[0].laedt(), 8000);
        Fassung neu = r.medium().fassungen().stream().filter(x -> "Standbild 0:12".equals(x.bezeichnung())).findFirst()
                .orElse(null);
        p.pruefe("„Als neue Fassung einlagern“: Das Medium hat eine Fassung mehr – eingelagert, mit Kennung und Stelle"
                + " als Dateiname", neu != null && "BLOB".equals(neu.speicherart()) && "VIDEOS_CTX_E01_0-12.png".equals(
                neu.dateiname()) && neu.bytes() != null && neu.bytes() > 1000 && r.medium().fassungen().size()
                == eins.fassungen().size() + 1 && D1Zugang.texte(r).contains("Standbild 0:12 · eingelagert"),
                neu == null ? "keine neue Fassung · " + r.meldung() : neu.bezeichnung() + " · " + neu.dateiname() + " · "
                        + neu.bytes() + " Byte");
        List<String> anw = f.anweisungen();
        p.pruefe("eingelagert wird über die Sitzung und MDB_MEDIEN, mit COMMIT – wie in der Bibliothek",
                anw.stream().anyMatch(x -> x.contains("mdb_medien.fassung_inhalt(")) && anw.stream().anyMatch(x
                        -> x.startsWith("COMMIT")) && f.faeden().keySet().stream().allMatch(x -> x.startsWith(
                        "mediadbstudio-db-")), anw.size() + " Anweisungen · " + f.faeden().keySet());
        p.pruefe("die Wiedergabe läuft dabei weiter: dieselbe Ansicht, derselbe Abspieler, dieselbe Fassung",
                r.film() == vd && d.zustand() == Zustand.SPIELT && !d.geschlossen() && r.fassung().id() == 11
                        && r.meldung().startsWith("Eingelagert als Fassung „Standbild 0:12“ · 1920 × 1080 · "),
                r.meldung());
        D2Ansicht.warte(() -> standbildOrdner() <= reste, 3000);
        p.gleich("die Datei im Temp-Ordner ist wieder weg", reste, standbildOrdner());
        SwingUtilities.invokeAndWait(() -> m[0].standbildEinlagern(r));
        D2Ansicht.warte(() -> !m[0].laedt(), 8000);
        p.pruefe("an derselben Stelle noch einmal: die Bezeichnung bekommt eine Nummer", r.medium().fassungen().stream()
                .anyMatch(x -> "Standbild 0:12 (2)".equals(x.bezeichnung())), r.meldung());
        Thread.sleep(150);
        D1Zugang.bild(fenster[0], "d3_standbild.png", p);

        // das Schema passt nicht
        f.antwort("mdb_info.version", List.<Object[]>of(new Object[] {"9.9.9", "A", "A3", "X"}));
        f.vergessen();
        int vorher = r.medium().fassungen().size();
        SwingUtilities.invokeAndWait(() -> m[0].standbildEinlagern(r));
        D2Ansicht.warte(() -> !m[0].laedt(), 8000);
        p.pruefe("passt das Schema nicht zu diesem Studio, lagert der Betrachter nichts ein", r.medium().fassungen()
                .size() == vorher && f.anweisungen().stream().noneMatch(x -> x.contains("mdb_medien.")) && r.meldung()
                .startsWith("Nicht eingelagert: Das Schema passt nicht zu diesem Studio") && d.zustand()
                == Zustand.SPIELT, r.meldung());

        // Ton
        D1Zugang.waehle(m[0], r, D1Zugang.fassung(eins, ton));
        FilmAnsicht tv = r.film();
        Probeabspieler t = spieler.get(spieler.size() - 1);
        p.pruefe("Fassung „Hörfassung“ aus dem laufenden Film gewählt: Der Ton setzt an derselben Stelle fort – mit"
                + " Plakat und Marken, ohne Standbild", tv != null && tv.ton() && r.darstellung() == Darstellung.TON
                && nachLade(t).contains("springe 12300") && tv.flaeche().plakat() == plakat && tv.markenliste()
                .isVisible() && !D3Ansicht.standbildFrei(tv), nachLade(t) + " · " + (tv == null ? "" : tv.infoText()));
        SwingUtilities.invokeAndWait(() -> {
            m[0].beenden();
            fenster[0].dispose();
        });
        f.zuruecksetzen();
    }

    // ================================================================ 3 VLC

    private static void vlc(Melder p, Sitzung s, Stellvertreter f, Stromzugang zugang, File ordner) throws Exception {
        p.abschnitt("3 VLC selbst – wenn es auf diesem Rechner da ist");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – nicht geprüft");
            return;
        }
        Vlc.Stand stand = Vlc.stand();
        if (!stand.bereit()) {
            p.info("VLC steht hier nicht bereit (" + stand.hinweis() + ") – Abschnitt übersprungen. D3Check spielt an der"
                    + " Datenbank.");
            return;
        }
        p.info("VLC " + stand.version() + (stand.ort() == null ? "" : " aus " + stand.ort()));
        f.zuruecksetzen();
        byte[] film = D2Medien.avi(640, 360, 100, 25, "MediaDB_Studio · D3");
        f.inhalt(11, film);
        f.inhalt(12, film);
        Mediatabelle tab = s.jetzt("katalog", BibliothekDienst::katalog).tabelle(T);
        Medium eins = s.jetzt("medium", a -> BibliothekDienst.medium(a, tab, 1));
        Lauf l = lauf(s, zugang, tab, eins, eins.fassungen().get(0), eins.fassungen().get(1), new File(ordner,
                "vlc_standbild.png"), "d3_vlc.png", p, true);
        if (l == null) {
            return;
        }
        pruefeLauf(p, l, 4_000);
        p.pruefe("das Medium hat danach die Fassung „" + l.eingelagert() + "“", l.medium() != null
                && l.medium().fassungen().stream().anyMatch(x -> x.bezeichnung().equals(l.eingelagert()) && "BLOB".equals(
                x.speicherart())), l.eingelagert());
        D2Ansicht.warte(() -> Vlc.offen() == 0, 5000);
        p.gleich("kein Abspieler ist mehr offen", 0, Vlc.offen());
        f.zuruecksetzen();
    }

    /** Die Prüfungen an einem Lauf mit dem Probefilm (640 × 360, {@code dauerMs} lang) – in SmokeTest und Check gleich. */
    public static void pruefeLauf(Melder p, Lauf l, long dauerMs) {
        p.pruefe("Wechsel der Fassung beim Spielen: VLC spielt an derselben Stelle weiter", "SPIELT".equals(
                l.nachWechsel()) && l.zeitNachWechsel() >= l.zeitVorWechsel() - 200 && l.zeitNachWechsel()
                <= l.zeitVorWechsel() + 2_000 && l.meldungNachWechsel().startsWith("Fassung gewechselt bei "),
                "vorher " + l.zeitVorWechsel() + " ms · danach " + l.zeitNachWechsel() + " ms · " + l.nachWechsel());
        p.pruefe("Wechsel der Fassung in der Pause: Die Wiedergabe steht wieder in der Pause, und zu sehen ist das Bild"
                + " dieser Stelle", "PAUSE".equals(l.nachWechselPause()) && l.bildNachPause() >= 0 && Math.abs(
                l.bildNachPause() - (double) l.zeitInPause() / dauerMs) <= 0.2, l.nachWechselPause() + " · Zeit "
                + l.zeitInPause() + " ms · " + String.format(Locale.GERMANY, "im Bild %.2f", l.bildNachPause()));
        p.pruefe("Standbild als PNG: 640 × 360, und es zeigt die Stelle, an der es aufgenommen wurde", "640 × 360".equals(
                l.standbild()) && l.stelleImStandbild() >= 0 && Math.abs(l.stelleImStandbild() - (double) l.zeitStandbild()
                / dauerMs) <= 0.2 && l.meldungStandbild().contains(" gespeichert: "), l.standbild() + " · Zeit "
                + l.zeitStandbild() + " ms · " + String.format(Locale.GERMANY, "im Bild %.2f", l.stelleImStandbild()));
        p.pruefe("Standbild eingelagert, die Wiedergabe lief dabei weiter", l.eingelagert().startsWith("Standbild ")
                && l.spieltWeiter(), l.eingelagert() + " · spielt weiter: " + l.spieltWeiter());
    }

    // ================================================================ D3Check: ein Lauf mit VLC

    /**
     * Öffnet ein Medium im Modul Betrachter und geht mit VLC durch D3: Plakat und Marken ablesen, spielen, die
     * Fassung beim Spielen wechseln, anhalten, zurückwechseln, ein Standbild als PNG schreiben und – wenn
     * {@code einlagern} – als neue Fassung einlagern. Der Lauf dauert rund zehn Sekunden.
     *
     * @param zweite    eine zweite Film-Fassung für den Wechsel; {@code null}: kein Wechsel
     * @param png       wohin das Standbild geht
     * @param einlagern soll das Standbild auch eingelagert werden? Das ändert das Medium
     * @return {@code null}, wenn der Reiter keine Wiedergabe zeigt – der Grund steht dann als Prüfung im Protokoll
     */
    public static Lauf lauf(Sitzung s, Stromzugang zugang, Mediatabelle tab, Medium m, Fassung erste, Fassung zweite,
            File png, String bildDatei, Melder p, boolean einlagern) throws Exception {
        BetrachterModul[] b = new BetrachterModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            b[0] = new BetrachterModul();
            b[0].oeffnerSetzen(x -> { });
            b[0].stromzugangSetzen(zugang);
            fenster[0] = D1Zugang.rahmen(b[0].ansicht(), 1500, 900);
            b[0].sitzungGeaendert(s);
            b[0].oeffnen(tab, m, erste);
        });
        Dateiwahl.waehlerSetzen((besitzer, anfrage) -> List.of(png));
        try {
            D2Ansicht.warte(() -> !b[0].laedt(), 30_000);
            Reiter r = b[0].vorn();
            FilmAnsicht v = r == null ? null : r.film();
            if (v == null) {
                p.pruefe("der Reiter zeigt die Wiedergabe von " + m.kennung(), false, r == null ? "kein Reiter"
                        : r.karte() != null ? r.karte().text() : String.valueOf(r.ansicht()));
                return null;
            }
            D2Ansicht.warte(() -> v.abspieler().zustand() == Zustand.BEREIT || v.abspieler().zustand()
                    == Zustand.FEHLER, 10_000);
            BufferedImage plakat = v.flaeche().plakat();
            List<String> schalter = v.markenliste().schalter();
            SwingUtilities.invokeAndWait(() -> {
                v.markenliste().zeige(true);
                v.setzeUntertitel(true);
                v.umschalten();
            });
            spielt(v, p, m);
            Thread.sleep(1_300);
            int striche = D3Ansicht.striche(v);
            int laufend = v.markenliste().laufend();
            String kapitel = laufend < 0 ? null : v.markenliste().zeilen().get(laufend);
            String untertitel = v.flaeche().untertitel();
            if (bildDatei != null) {
                D1Zugang.bild(fenster[0], bildDatei, p);
            }
            SwingUtilities.invokeAndWait(() -> v.setzeUntertitel(false));

            // Wechsel beim Spielen
            long vorWechsel = -1;
            long nachWechsel = -1;
            String zustandNachWechsel = "";
            String meldung = "";
            String zustandPause = "";
            double bildPause = -1;
            long zeitPause = -1;
            FilmAnsicht jetzt = v;
            if (zweite != null) {
                vorWechsel = v.abspieler().zeitMs();
                SwingUtilities.invokeAndWait(() -> r.fassungswahl.waehle(String.valueOf(zweite.id())));
                D2Ansicht.warte(() -> !b[0].laedt() && r.film() != null && r.film() != v, 15_000);
                FilmAnsicht w = r.film();
                if (w == null || w == v) {
                    p.pruefe("nach dem Wechsel zeigt der Reiter die Wiedergabe der zweiten Fassung", false, r.meldung());
                    return null;
                }
                Abspieler wa = w.abspieler();
                D2Ansicht.warte(() -> wa.zustand() == Zustand.SPIELT && wa.bilder() > 0 || wa.zustand() == Zustand.FEHLER
                        || wa.zustand() == Zustand.ENDE, 15_000);
                Thread.sleep(300);
                nachWechsel = wa.zeitMs();
                zustandNachWechsel = wa.zustand().name();
                meldung = r.meldung();
                // anhalten und zurückwechseln
                SwingUtilities.invokeAndWait(w::umschalten);
                D2Ansicht.warte(() -> wa.zustand() == Zustand.PAUSE, 5_000);
                SwingUtilities.invokeAndWait(() -> r.fassungswahl.waehle(String.valueOf(erste.id())));
                D2Ansicht.warte(() -> !b[0].laedt() && r.film() != null && r.film() != w, 15_000);
                FilmAnsicht x = r.film();
                if (x == null || x == w) {
                    p.pruefe("nach dem Wechsel zurück zeigt der Reiter wieder die erste Fassung", false, r.meldung());
                    return null;
                }
                Abspieler xa = x.abspieler();
                D2Ansicht.warte(() -> xa.zustand() == Zustand.PAUSE && xa.bilder() > 0 || xa.zustand() == Zustand.FEHLER,
                        15_000);
                // das Bild der Stelle kommt nach der Pause
                Thread.sleep(900);
                zustandPause = xa.zustand().name();
                zeitPause = xa.zeitMs();
                bildPause = D2Ansicht.stelleImBild(x);
                jetzt = x;
            }

            // Standbild
            FilmAnsicht y = jetzt;
            long zeitStandbild = y.abspieler().zeitMs();
            png.delete();
            SwingUtilities.invokeAndWait(() -> b[0].standbildSpeichern(r));
            D2Ansicht.warte(() -> !b[0].laedt(), 10_000);
            String meldungStandbild = r.meldung();
            BufferedImage gelesen = png.isFile() ? ImageIO.read(png) : null;
            String masse = gelesen == null ? "keine Datei" : gelesen.getWidth() + " × " + gelesen.getHeight();
            double stelle = gelesen == null ? -1 : D3Ansicht.stelleImStandbild(gelesen);
            String eingelagert = "";
            boolean weiter = true;
            if (einlagern) {
                SwingUtilities.invokeAndWait(y::umschalten);
                D2Ansicht.warte(() -> y.abspieler().zustand() == Zustand.SPIELT, 5_000);
                int vorher = r.medium().fassungen().size();
                SwingUtilities.invokeAndWait(() -> b[0].standbildEinlagern(r));
                D2Ansicht.warte(() -> !b[0].laedt(), 20_000);
                String text = r.meldung();
                eingelagert = text.startsWith("Eingelagert als Fassung „") && r.medium().fassungen().size() == vorher + 1
                        ? text.substring(text.indexOf('„') + 1, text.indexOf('“')) : text;
                Zustand z = y.abspieler().zustand();
                weiter = r.film() == y && (z == Zustand.SPIELT || z == Zustand.ENDE);
            }
            return new Lauf(plakat == null ? "keines" : plakat.getWidth() + " × " + plakat.getHeight(), schalter, striche,
                    kapitel, untertitel, vorWechsel, nachWechsel, zustandNachWechsel, meldung, zustandPause, bildPause,
                    zeitPause, masse, stelle, zeitStandbild, meldungStandbild, eingelagert, r.medium(), weiter);
        } finally {
            Dateiwahl.waehlerSetzen(null);
            SwingUtilities.invokeAndWait(() -> {
                b[0].sitzungGeaendert(null);
                fenster[0].dispose();
            });
        }
    }

    private static void spielt(FilmAnsicht v, Melder p, Medium m) throws Exception {
        Abspieler a = v.abspieler();
        D2Ansicht.warte(() -> a.zustand() == Zustand.SPIELT && (v.ton() || a.bilder() > 0) || a.zustand()
                == Zustand.FEHLER, 20_000);
        if (a.zustand() != Zustand.SPIELT) {
            p.pruefe("die Wiedergabe von " + m.kennung() + " startet", false, String.valueOf(a.zustand()));
        }
    }

    // ================================================================ Hilfen

    /** Die Wiedergabe im vorderen Reiter: Listen der Sprungmarken und Plakat – für die Prüfung am Hauptfenster. */
    public static String markenUndPlakat(Modul m) {
        FilmAnsicht v = D2Zugang.film(m);
        if (v == null) {
            return "keine Wiedergabe";
        }
        BufferedImage b = v.flaeche().plakat();
        return v.markenliste().schalter() + " · Plakat " + (b == null ? "keines" : b.getWidth() + " × " + b.getHeight());
    }

    /** Was der Abspieler ab dem Laden zu tun bekam. */
    private static List<String> nachLade(Probeabspieler a) {
        List<String> l = a.befehle();
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).startsWith("lade ")) {
                return l.subList(i, l.size());
            }
        }
        return l;
    }

    private static Medium medium(String kennung, List<Fassung> fassungen) {
        return new Medium(1, kennung, "Titel", "FILM", null, "de", null, null, null, null, null, 0, null, null, List.of(),
                fassungen, List.of(), null);
    }

    /** Wie viele Temp-Ordner für Standbilder gerade da sind. */
    private static int standbildOrdner() {
        File[] l = new File(System.getProperty("java.io.tmpdir")).listFiles((d, n) -> n.startsWith(
                "mediadbstudio-standbild-"));
        return l == null ? 0 : l.length;
    }
}
