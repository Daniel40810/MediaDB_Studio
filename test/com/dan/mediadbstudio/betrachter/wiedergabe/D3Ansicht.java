package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht.Uebernahme;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Der Teil von {@code D3SmokeTest}, der die Ansicht bedient: Listen der Sprungmarken, Striche auf der Leiste,
 * Untertitelzeile, Plakat, Standbild und die Übernahme beim Wechsel der Fassung – mit dem Stellvertreter für VLC.
 * Dazu Hilfen für {@code D3Zugang} und {@code D3Check}.
 */
public final class D3Ansicht {

    private D3Ansicht() {
    }

    /** Die Marken der Prüfung: sieben Kapitel, drei Zeilen gesprochener Text. */
    public static List<Sprungmarke> marken() {
        return List.of(new Sprungmarke(true, 0, "Vorspann"), new Sprungmarke(false, 0, "Willkommen zum Rundgang."),
                new Sprungmarke(true, 8_000, "Verbinden"), new Sprungmarke(false, 8_000, "Zuerst verbinden wir das"
                        + " Studio mit der Datenbank."), new Sprungmarke(true, 20_000, "Indizieren"),
                new Sprungmarke(true, 31_000, "Suchen"), new Sprungmarke(false, 31_000, "Die Suche findet Wörter,"
                        + " Wortstämme und ähnlich geschriebene Wörter – auch dann, wenn sie in einem langen Satz stehen,"
                        + " der über mehrere Zeilen läuft."), new Sprungmarke(true, 43_000, "Auswerten"),
                new Sprungmarke(true, 54_000, "Werkzeuge"), new Sprungmarke(true, 63_000, "Kurz gemerkt"));
    }

    public static void pruefen(Melder p) throws Exception {
        p.abschnitt("1 Sprungmarken, Untertitel, Plakat, Standbild – die Ansicht");
        p.gleich("die laufende Marke ist die letzte, die begonnen hat", "-1 0 1 1 2", lauf(-1) + " " + lauf(0) + " "
                + lauf(8_000) + " " + lauf(19_999) + " " + lauf(20_000));
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Ansicht nicht geprüft");
            return;
        }
        Probeabspieler a = new Probeabspieler(72_000, new Dimension(1920, 1080));
        FilmAnsicht[] v = new FilmAnsicht[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            v[0] = new FilmAnsicht(a, false, "Rundgang", "e01_ctx_rundgang.mp4 · 21,8 MB");
            fenster[0] = new JFrame("D3");
            fenster[0].setContentPane(v[0]);
            fenster[0].setPreferredSize(new Dimension(1500, 900));
            fenster[0].pack();
            fenster[0].setVisible(true);
            v[0].setzeSprungmarken(marken());
            v[0].lade(new Medienquelle.Adresse("http://127.0.0.1/e01.mp4"));
        });
        Transportleiste l = v[0].leiste();
        Markenliste ml = v[0].markenliste();
        D2Ansicht.warte(() -> v[0].flaeche().getWidth() > 0, 3000);

        // Listen
        p.pruefe("rechts neben dem Bild stehen die Sprungmarken: zwei Listen, „Kapitel“ vorn", ml.isVisible()
                && ml.schalter().equals(List.of("Kapitel 7", "Gesprochener Text 3")) && ml.zeigtKapitel()
                && ml.zeilen().size() == 7 && "0:08 Verbinden".equals(ml.zeilen().get(1)) && ml.getX()
                >= v[0].flaeche().getWidth() - 2 && l.liste.an(), ml.schalter() + " · " + ml.zeilen());
        p.pruefe("vor dem Start: Kapitelknöpfe, Untertitel und Liste gehen, ein Standbild gibt es noch nicht",
                l.kapitelVor.isEnabled() && l.kapitelZurueck.isEnabled() && l.untertitel.isEnabled()
                        && l.liste.isEnabled() && !l.standbild.isEnabled() && v[0].standbild() == null
                        && !l.untertitel.an(), "Standbild-Knopf frei: " + l.standbild.isEnabled());

        // Plakat
        BufferedImage plakat = new BufferedImage(640, 360, BufferedImage.TYPE_INT_RGB);
        Graphics2D pg = plakat.createGraphics();
        pg.setColor(new Color(200, 120, 40));
        pg.fillRect(0, 0, 640, 360);
        pg.dispose();
        SwingUtilities.invokeAndWait(() -> v[0].setzePlakat(plakat));
        int[] rgb = farbe(v[0], 0.15, 0.2);
        p.pruefe("das Plakat steht vor dem Start in der Fläche, abgedunkelt, mit Knopf und Titel darüber",
                v[0].flaeche().plakat() == plakat && rgb[0] > 60 && rgb[0] > rgb[2] * 2 && rgb[0] < 200, "Farbe links oben "
                        + rgb[0] + "/" + rgb[1] + "/" + rgb[2]);
        D2Ansicht.bild(fenster[0].getContentPane(), "d3_plakat.png", p);

        // spielen: laufende Marke, Striche
        D2Ansicht.taste(v[0], KeyEvent.VK_SPACE);
        a.vor(9_000);
        D2Ansicht.warte(() -> ml.laufend() == 1, 2000);
        rgb = farbe(v[0], 0.15, 0.2);
        p.pruefe("nach dem Start: das Bild statt des Plakats; sieben Striche auf der Leiste, das laufende Kapitel ist"
                + " „Verbinden“, und es gibt ein Standbild", l.stelle.marken().length == 7 && ml.laufend() == 1
                && rgb[2] > rgb[0] && l.standbild.isEnabled(), l.stelle.marken().length + " Striche · laufend "
                + ml.laufend() + " · Farbe " + rgb[0] + "/" + rgb[1] + "/" + rgb[2]);
        a.vergessen();
        SwingUtilities.invokeAndWait(() -> ml.klicke(4));
        D2Ansicht.warte(() -> ml.laufend() == 4, 2000);
        p.pruefe("ein Klick auf „Auswerten“ springt dorthin; die Zeile ist hervorgehoben", a.befehle().equals(List.of(
                "springe 43000")) && ml.laufend() == 4 && "0:43".equals(l.zeit()), a.befehle() + " · laufend "
                + ml.laufend());

        // gesprochener Text und Untertitel
        SwingUtilities.invokeAndWait(() -> ml.zeige(false));
        p.pruefe("umgeschaltet auf „Gesprochener Text“: drei Zeilen, die dritte läuft", !ml.zeigtKapitel()
                && ml.zeilen().size() == 3 && ml.laufend() == 2 && ml.laufendeImBlick(), ml.zeilen().size()
                + " Zeilen · laufend " + ml.laufend());
        // seit 0.14.3: Umbrochen war nach der normalen Schrift, der laufende Satz steht aber fett
        p.gleich("jeder Satz passt auch fett in die Liste, also auch, wenn er gerade läuft", "0", String.valueOf(ml
                .ueberhang()));
        String aus = v[0].flaeche().untertitel();
        SwingUtilities.invokeAndWait(() -> v[0].springe(33_000));
        D2Ansicht.taste(v[0], KeyEvent.VK_U);
        D2Ansicht.warte(() -> v[0].flaeche().untertitel() != null, 2000);
        p.pruefe("U schaltet die Untertitelzeile zu: der gesprochene Text der Stelle", aus == null && l.untertitel.an()
                && String.valueOf(v[0].flaeche().untertitel()).startsWith("Die Suche findet Wörter"),
                v[0].flaeche().untertitel());
        Thread.sleep(150);
        D2Ansicht.bild(fenster[0].getContentPane(), "d3_marken.png", p);
        SwingUtilities.invokeAndWait(() -> v[0].springe(9_000));
        String bei9 = v[0].flaeche().untertitel();
        SwingUtilities.invokeAndWait(() -> v[0].springe(19_000));
        String bei19 = v[0].flaeche().untertitel();
        p.pruefe("eine Zeile steht bis zur nächsten, höchstens zehn Sekunden: bei 0:09 die zweite, bei 0:19 keine",
                "Zuerst verbinden wir das Studio mit der Datenbank.".equals(bei9) && bei19 == null && ml.laufend() == 1,
                bei9 + " · " + bei19);
        D2Ansicht.taste(v[0], KeyEvent.VK_U);
        p.pruefe("U noch einmal: keine Untertitel", v[0].flaeche().untertitel() == null && !l.untertitel.an(),
                String.valueOf(v[0].flaeche().untertitel()));

        // Liste aus und an
        int breiteMit = v[0].flaeche().getWidth();
        D2Ansicht.taste(v[0], KeyEvent.VK_L);
        D2Ansicht.warte(() -> v[0].flaeche().getWidth() > breiteMit, 2000);
        p.pruefe("L blendet die Sprungmarken aus – das Bild bekommt den Platz", !ml.isVisible() && !l.liste.an()
                && v[0].flaeche().getWidth() > breiteMit, breiteMit + " → " + v[0].flaeche().getWidth());
        D2Ansicht.taste(v[0], KeyEvent.VK_L);

        // Standbild
        BufferedImage sb = v[0].standbild();
        p.pruefe("das Standbild ist das Bild in seiner eigenen Größe, nicht in der des Fensters", sb != null
                && sb.getWidth() == 1920 && sb.getHeight() == 1080, sb == null ? "keines" : sb.getWidth() + " × "
                + sb.getHeight());
        boolean[] gedrueckt = {false};
        SwingUtilities.invokeAndWait(() -> {
            v[0].beiStandbild(() -> gedrueckt[0] = true);
            l.standbild.druecken();
        });
        p.pruefe("der Knopf „Standbild“ meldet sich", gedrueckt[0], null);

        // Klick in die Liste vor dem Start
        Probeabspieler b = new Probeabspieler(72_000, new Dimension(1920, 1080));
        FilmAnsicht[] w = new FilmAnsicht[1];
        SwingUtilities.invokeAndWait(() -> {
            v[0].schliessen();
            w[0] = new FilmAnsicht(b, false, "Rundgang", "e01_ohne_stimme.mp4");
            fenster[0].setContentPane(w[0]);
            fenster[0].revalidate();
            w[0].setzeSprungmarken(marken());
            w[0].lade(new Medienquelle.Adresse("http://127.0.0.1/e01.mp4"));
            b.vergessen();
            w[0].markenliste().zeige(true);
            w[0].markenliste().klicke(2);
        });
        p.pruefe("ein Klick in die Liste vor dem Start: dorthin springen und gleich spielen; die Wahl „Liste an,"
                + " Untertitel aus“ gilt für den nächsten Film weiter", b.befehle().equals(List.of("springe 20000",
                "spielen")) && b.zustand() == Zustand.SPIELT && b.zeitMs() == 20_000 && w[0].markenliste().isVisible()
                && !w[0].untertitelAn(), String.valueOf(b.befehle()));

        // Übernahme beim Wechsel der Fassung
        Probeabspieler c = new Probeabspieler(72_000, new Dimension(1920, 1080));
        FilmAnsicht[] x = new FilmAnsicht[1];
        SwingUtilities.invokeAndWait(() -> {
            w[0].schliessen();
            x[0] = new FilmAnsicht(c, false, "Rundgang", "e01.mp4");
            fenster[0].setContentPane(x[0]);
            fenster[0].revalidate();
            c.vergessen();
            x[0].lade(new Medienquelle.Adresse("http://127.0.0.1/e01.mp4"), new Uebernahme(43_000, true, 1.5f));
        });
        p.pruefe("Übernahme einer laufenden Wiedergabe: das Tempo setzen, laden, an die Stelle springen, spielen",
                c.befehle().equals(List.of("tempo 1.5", "lade http://127.0.0.1/e01.mp4", "springe 43000", "spielen"))
                        && c.zustand() == Zustand.SPIELT && c.zeitMs() == 43_000 && c.tempo() == 1.5f && "1.5".equals(
                        x[0].leiste().tempo.gewaehlt()), String.valueOf(c.befehle()));
        Probeabspieler d = new Probeabspieler(72_000, new Dimension(1920, 1080));
        FilmAnsicht[] y = new FilmAnsicht[1];
        SwingUtilities.invokeAndWait(() -> {
            x[0].schliessen();
            y[0] = new FilmAnsicht(d, false, "Rundgang", "e01.mp4");
            fenster[0].setContentPane(y[0]);
            fenster[0].revalidate();
            d.vergessen();
            y[0].lade(new Medienquelle.Adresse("http://127.0.0.1/e01.mp4"), new Uebernahme(43_000, false, 1f));
        });
        p.pruefe("Übernahme aus der Pause: an die Stelle springen und ihr Bild zeigen – kurz starten, anhalten; so"
                + " steht das Bild da, nicht das Plakat", d.befehle().equals(List.of("lade http://127.0.0.1/e01.mp4",
                "springe 43000", "zeigeStelle", "  spielen", "  pause")) && d.zustand() == Zustand.PAUSE && d.zeitMs() == 43_000 && y[0].flaeche().bildlage() != null,
                String.valueOf(d.befehle()));

        // Ton mit Plakat
        Probeabspieler t = new Probeabspieler(3_000, null);
        FilmAnsicht[] tv = new FilmAnsicht[1];
        SwingUtilities.invokeAndWait(() -> {
            y[0].schliessen();
            tv[0] = new FilmAnsicht(t, true, "Hörfassung", "ton.wav · 258 KB");
            fenster[0].setContentPane(tv[0]);
            fenster[0].revalidate();
            tv[0].setzeSprungmarken(marken().subList(0, 4));
            tv[0].setzePlakat(plakat);
            tv[0].lade(new Medienquelle.Adresse("http://127.0.0.1/ton.wav"));
            tv[0].umschalten();
        });
        t.vor(1_000);
        Thread.sleep(250);
        rgb = farbe(tv[0], 0.15, 0.2);
        p.pruefe("Ton: das Plakat bleibt auch beim Spielen; Sprungmarken und Untertitel gehen, ein Standbild nicht",
                rgb[0] > 60 && rgb[0] > rgb[2] * 2 && tv[0].markenliste().isVisible() && tv[0].leiste().untertitel
                        .isEnabled() && !tv[0].leiste().standbild.isVisible() && tv[0].standbild() == null, "Farbe "
                        + rgb[0] + "/" + rgb[1] + "/" + rgb[2]);
        D2Ansicht.bild(fenster[0].getContentPane(), "d3_ton.png", p);
        SwingUtilities.invokeAndWait(() -> {
            tv[0].setzeUntertitel(false);
            tv[0].setzeListe(true);
            tv[0].schliessen();
            fenster[0].dispose();
        });
    }

    private static int lauf(long ms) {
        return Markenliste.laufende(marken().stream().filter(Sprungmarke::kapitel).toList(), ms);
    }

    // ================================================================ Hilfen (auch für D3Zugang und D3Check)

    /** Die Farbe der Fläche an einer Stelle (Anteile von Breite und Höhe): Rot, Grün, Blau. */
    public static int[] farbe(FilmAnsicht v, double x, double y) throws Exception {
        int[] aus = new int[3];
        SwingUtilities.invokeAndWait(() -> {
            Videoflaeche f = v.flaeche();
            if (f.getWidth() < 2 || f.getHeight() < 2) {
                return;
            }
            BufferedImage b = new BufferedImage(f.getWidth(), f.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            f.paint(g);
            g.dispose();
            int rgb = b.getRGB((int) (f.getWidth() * x), (int) (f.getHeight() * y));
            aus[0] = rgb >> 16 & 0xff;
            aus[1] = rgb >> 8 & 0xff;
            aus[2] = rgb & 0xff;
        });
        return aus;
    }

    /** Drückt einen Knopf der Leiste: {@code standbild}, {@code untertitel}, {@code liste}, {@code kapitelVor}. */
    public static void druecke(FilmAnsicht v, String knopf) throws Exception {
        Transportleiste l = v.leiste();
        Symbolknopf k;
        switch (knopf) {
            case "standbild":
                k = l.standbild;
                break;
            case "untertitel":
                k = l.untertitel;
                break;
            case "liste":
                k = l.liste;
                break;
            case "kapitelVor":
                k = l.kapitelVor;
                break;
            default:
                throw new IllegalArgumentException(knopf);
        }
        SwingUtilities.invokeAndWait(k::druecken);
    }

    /** Ist der Knopf „Standbild“ zu sehen und frei? */
    public static boolean standbildFrei(FilmAnsicht v) {
        return v.leiste().standbild.isVisible() && v.leiste().standbild.isEnabled();
    }

    /** Wie viele Striche die Leiste für die Stelle trägt. */
    public static int striche(FilmAnsicht v) {
        return v.leiste().stelle.marken().length;
    }

    /**
     * Liest an einem Standbild des Probefilms ab, an welcher Stelle es aufgenommen wurde (das Feld rechts oben).
     *
     * @return der Anteil von 0 bis 1, oder -1, wenn dort kein Bild des Probefilms liegt
     */
    public static double stelleImStandbild(BufferedImage b) {
        int rgb = b.getRGB(b.getWidth() - b.getWidth() / 16, b.getHeight() / 12);
        int rot = rgb >> 16 & 0xff;
        int gruen = rgb >> 8 & 0xff;
        return gruen > 70 ? -1 : Math.max(0, Math.min(1, (rot - 40) / 200.0));
    }
}
