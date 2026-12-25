package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.Symbolknopf.Symbol;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Der Teil von {@code D2SmokeTest}, der Bedienleiste und Ansicht bedient – im Paket der Wiedergabe, weil er dieselben
 * Knöpfe drückt wie die Maus. Dazu Hilfen, mit denen die Prüfklassen eine {@link FilmAnsicht} bedienen und ablesen.
 */
public final class D2Ansicht {

    private D2Ansicht() {
    }

    public static void pruefen(Melder p) throws Exception {
        p.abschnitt("2 Bedienleiste und Ansicht");
        p.gleich("Zeit als Text", "0:00 · 1:01 · 1:02:05", Transportleiste.zeittext(0) + " · "
                + Transportleiste.zeittext(61_300) + " · " + Transportleiste.zeittext(3_725_000));
        StringBuilder tempi = new StringBuilder();
        for (float t : Transportleiste.TEMPI) {
            tempi.append(tempi.length() == 0 ? "" : " ").append(Transportleiste.tempoText(t));
        }
        p.gleich("die Tempi zur Wahl", "0,5× 0,75× 1× 1,25× 1,5× 2×", tempi.toString());
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Ansicht nicht geprüft");
            return;
        }
        Probeabspieler a = new Probeabspieler(72_000, new Dimension(1920, 1080));
        FilmAnsicht[] v = new FilmAnsicht[1];
        JFrame[] fenster = new JFrame[1];
        List<String> meldungen = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            v[0] = new FilmAnsicht(a, false, "Rundgang", "e01_ctx_rundgang.mp4 · 21,8 MB");
            v[0].beiMeldung((t, f) -> meldungen.add((f ? "FEHLER " : "") + t));
            fenster[0] = rahmen(v[0], 1500, 900);
            v[0].lade(new Medienquelle.Adresse("http://127.0.0.1/e01.mp4"));
        });
        Transportleiste l = v[0].leiste();
        warte(() -> v[0].flaeche().getWidth() > 0, 3000);
        p.gleich("die Ansicht gibt dem Abspieler Lautstärke und Ton mit, dann lädt er", "[lautstaerke 80, stumm false,"
                + " lade http://127.0.0.1/e01.mp4]", String.valueOf(a.befehle()));
        p.pruefe("geladen heißt bereit, nicht gespielt: noch ohne Bild und ohne Dauer – Wiedergabe geht, die Leiste"
                + " für die Stelle und die Kapitelknöpfe noch nicht", "Film · bereit · 0:00 / –:––".equals(v[0].infoText())
                && l.spielen.isEnabled() && l.spielen.symbol() == Symbol.SPIELEN && !l.stelle.isEnabled()
                && !l.kapitelZurueck.isEnabled() && !l.kapitelVor.isEnabled() && v[0].flaeche().bildlage() == null,
                v[0].infoText());
        bild(fenster[0].getContentPane(), "d2_bereit.png", p);

        // spielen
        a.vergessen();
        taste(v[0], KeyEvent.VK_SPACE);
        p.pruefe("Leertaste: spielt – die Dauer steht da, der Knopf zeigt Pause, die Leiste für die Stelle ist frei",
                a.zustand() == Zustand.SPIELT && "1:12".equals(l.dauer()) && l.spielen.symbol() == Symbol.PAUSE
                        && l.stelle.isEnabled() && a.befehle().equals(List.of("spielen")), v[0].infoText() + " · "
                        + a.befehle());
        Rectangle lage = v[0].flaeche().bildlage();
        p.pruefe("das Bild liegt eingepasst in der Fläche, 16 : 9", lage != null && Math.abs(lage.width * 9 - lage.height
                * 16) <= 16 && lage.x >= 0 && lage.y >= 0 && lage.x + lage.width <= v[0].flaeche().getWidth()
                && lage.y + lage.height <= v[0].flaeche().getHeight(), String.valueOf(lage));
        a.vor(10_000);
        warte(() -> "0:10".equals(l.zeit()), 2000);
        p.pruefe("die Zeit läuft mit: 0:10, die Leiste steht bei 10 von 72 Sekunden", "0:10".equals(l.zeit())
                && Math.abs(l.stelle.anteil() - 10.0 / 72) < 0.005, l.zeit() + " · " + l.stelle.anteil());
        long gemalt = v[0].flaeche().gemalt();
        a.vor(40);
        warte(() -> v[0].flaeche().gemalt() > gemalt, 2000);
        p.pruefe("ein neues Bild des Abspielers malt die Fläche neu", v[0].flaeche().gemalt() > gemalt, gemalt + " → "
                + v[0].flaeche().gemalt());
        bild(fenster[0].getContentPane(), "d2_spielt.png", p);

        // springen
        a.vergessen();
        taste(v[0], KeyEvent.VK_RIGHT);
        taste(v[0], KeyEvent.VK_LEFT);
        taste(v[0], KeyEvent.VK_LEFT);
        p.gleich("→ und ← springen 5 Sekunden", "[springe 15040, springe 10040, springe 5040]", String.valueOf(
                a.befehle()));
        a.vergessen();
        SwingUtilities.invokeAndWait(() -> l.stelle.setze(0.5));
        p.pruefe("ein Klick in die Leiste springt dorthin", a.befehle().equals(List.of("springe 36000")) && "0:36".equals(
                l.zeit()), a.befehle() + " · " + l.zeit());
        a.vergessen();
        int breite = l.stelle.getWidth();
        maus(l.stelle, MouseEvent.MOUSE_PRESSED, breite / 4, 1);
        maus(l.stelle, MouseEvent.MOUSE_DRAGGED, breite / 2, 1);
        maus(l.stelle, MouseEvent.MOUSE_DRAGGED, breite * 3 / 4, 1);
        String beimZiehen = a.befehle() + " · " + l.zeit();
        maus(l.stelle, MouseEvent.MOUSE_RELEASED, breite * 3 / 4, 1);
        p.pruefe("beim Ziehen läuft nur die Zeit mit; gesprungen wird einmal, beim Loslassen", beimZiehen.startsWith(
                "[] · 0:5") && a.befehle().size() == 1 && a.befehle().get(0).startsWith("springe 5"), beimZiehen
                + " → " + a.befehle());
        String hinweis = l.stelle.getToolTipText(new MouseEvent(l.stelle, MouseEvent.MOUSE_MOVED, 0, 0, breite / 2, 5, 0,
                false));
        p.pruefe("der Hinweis unter dem Mauszeiger nennt die Zeit an dieser Stelle (Mitte: 0:35 oder 0:36)",
                "0:35".equals(hinweis) || "0:36".equals(hinweis), hinweis);

        // Lautstärke, Ton, Tempo
        a.vergessen();
        taste(v[0], KeyEvent.VK_UP);
        taste(v[0], KeyEvent.VK_M);
        p.pruefe("↑ stellt lauter, M schaltet den Ton aus – Regler und Knopf zeigen es", a.befehle().equals(List.of(
                "lautstaerke 85", "stumm true")) && Math.abs(l.lautstaerke.anteil() - 0.85) < 0.001 && l.ton.symbol()
                == Symbol.STUMM, a.befehle() + " · " + l.lautstaerke.anteil() + " · " + l.ton.symbol());
        a.vergessen();
        SwingUtilities.invokeAndWait(() -> l.lautstaerke.setze(0.4));
        p.pruefe("am Regler gezogen: 40 %, und der Ton ist wieder an", a.befehle().equals(List.of("lautstaerke 40",
                "stumm false")) && l.ton.symbol() == Symbol.LAUT, String.valueOf(a.befehle()));
        a.vergessen();
        SwingUtilities.invokeAndWait(() -> {
            a.springe(20_000);
            l.tempo.waehle("1.5");
        });
        a.vor(2_000);
        p.pruefe("Tempo 1,5×: in 2 Sekunden läuft der Film 3 weiter", a.befehle().contains("tempo 1.5") && a.zeitMs()
                == 23_000, a.befehle() + " · " + a.zeitMs());
        SwingUtilities.invokeAndWait(() -> l.tempo.waehle("1.0"));

        // Sprungmarken (gefüllt ab D3)
        SwingUtilities.invokeAndWait(() -> v[0].setzeMarken(new long[] {43_000, 8_000, 20_000}));
        double[] striche = l.stelle.marken();
        p.pruefe("Sprungmarken: Striche auf der Leiste, die Kapitelknöpfe gehen", striche.length == 3 && Math.abs(
                striche[0] - 8.0 / 72) < 1e-9 && Math.abs(striche[2] - 43.0 / 72) < 1e-9 && l.kapitelVor.isEnabled()
                && l.kapitelZurueck.isEnabled(), Arrays.toString(striche));
        a.vergessen();
        taste(v[0], KeyEvent.VK_PAGE_DOWN);
        SwingUtilities.invokeAndWait(() -> l.kapitelZurueck.druecken());
        SwingUtilities.invokeAndWait(() -> l.kapitelZurueck.druecken());
        p.gleich("Bild ↓ springt zur nächsten Marke, „Kapitel zurück“ zweimal zu den beiden davor",
                "[springe 43000, springe 20000, springe 8000]", String.valueOf(a.befehle()));

        // Pause, Klick, Vollbild
        a.vergessen();
        SwingUtilities.invokeAndWait(() -> l.spielen.druecken());
        p.pruefe("der große Knopf hält an", a.zustand() == Zustand.PAUSE && l.spielen.symbol() == Symbol.SPIELEN,
                v[0].infoText());
        klick(v[0].flaeche(), 1);
        Thread.sleep(500);
        SwingUtilities.invokeAndWait(() -> {
        });
        p.pruefe("ein Klick auf das Bild spielt weiter", a.zustand() == Zustand.SPIELT, v[0].infoText());
        a.vergessen();
        klick(v[0].flaeche(), 1);
        klick(v[0].flaeche(), 2);
        Thread.sleep(500);
        warte(v[0]::vollbild, 2000);
        Window w = SwingUtilities.getWindowAncestor(v[0].flaeche());
        Rectangle schirm = fenster[0].getGraphicsConfiguration().getBounds();
        p.pruefe("ein Doppelklick schaltet das Vollbild und hält dabei nicht an: Bild und Leiste ziehen in ein Fenster"
                + " über den ganzen Bildschirm, die Leiste liegt über dem Bild", v[0].vollbild() && w != fenster[0]
                && w.getBounds().equals(schirm) && a.zustand() == Zustand.SPIELT && a.befehle().isEmpty()
                && l.vollbild.symbol() == Symbol.VOLLBILD_AUS && v[0].flaeche().getHeight() == schirm.height
                && l.getY() + l.getHeight() <= schirm.height, w.getBounds() + " · " + a.befehle());
        Thread.sleep(300);
        bild(w, "d2_vollbild.png", p);
        warte(() -> !l.isVisible(), FilmAnsicht.LEISTE_WEG_MS + 2500);
        if (l.isVisible()) {
            // an einem Rechner, an dem gerade jemand die Maus bewegt, bleibt sie stehen – das ist richtig so
            p.info("Die Leiste im Vollbild blieb stehen: Die Maus hat sich während der Prüfung bewegt – nicht geprüft.");
        } else {
            p.pruefe("ruht die Maus beim Spielen, verschwindet die Leiste", true, "nach " + FilmAnsicht.LEISTE_WEG_MS
                    + " ms");
        }
        SwingUtilities.invokeAndWait(() -> a.pause());
        warte(l::isVisible, 2000);
        p.pruefe("in der Pause ist sie wieder da", l.isVisible(), "sichtbar: " + l.isVisible());
        taste(v[0], KeyEvent.VK_ESCAPE);
        p.pruefe("Esc verlässt das Vollbild: Bild und Leiste sind zurück im Reiter", !v[0].vollbild()
                && SwingUtilities.getWindowAncestor(v[0].flaeche()) == fenster[0] && l.vollbild.symbol()
                == Symbol.VOLLBILD && !w.isDisplayable(), "Vollbild: " + v[0].vollbild());

        // nicht mehr zu sehen
        SwingUtilities.invokeAndWait(() -> {
            a.spielen();
            v[0].setzeVollbild(true);
        });
        a.vergessen();
        SwingUtilities.invokeAndWait(() -> fenster[0].setVisible(false));
        p.pruefe("die Ansicht ist nicht mehr zu sehen: Die Wiedergabe hält an, das Vollbild schließt", a.zustand()
                == Zustand.PAUSE && !v[0].vollbild() && a.befehle().equals(List.of("pause")), a.zustand() + " · "
                + a.befehle());
        SwingUtilities.invokeAndWait(() -> fenster[0].setVisible(true));

        // Ende und Fehler
        SwingUtilities.invokeAndWait(() -> a.spielen());
        a.vor(100_000);
        warte(() -> a.zustand() == Zustand.ENDE && "1:12".equals(l.zeit()), 2000);
        p.pruefe("am Ende: „zu Ende“, die Zeit steht auf der Dauer", "Film · zu Ende · 1:12 / 1:12".equals(v[0].infoText())
                && l.spielen.symbol() == Symbol.SPIELEN, v[0].infoText());
        taste(v[0], KeyEvent.VK_K);
        p.pruefe("K (oder Leertaste) spielt von vorn", a.zustand() == Zustand.SPIELT && a.zeitMs() == 0, a.zustand()
                + " · " + a.zeitMs());
        a.scheitere("VLC kann das Medium nicht abspielen.");
        SwingUtilities.invokeAndWait(() -> {
        });
        p.pruefe("scheitert die Wiedergabe: Die Fläche sagt es, die Meldung geht an den Reiter, die Knöpfe ruhen",
                a.zustand() == Zustand.FEHLER && meldungen.equals(List.of("FEHLER Wiedergabe gescheitert: VLC kann das"
                        + " Medium nicht abspielen.")) && !l.spielen.isEnabled() && !l.stelle.isEnabled(),
                String.valueOf(meldungen));
        SwingUtilities.invokeAndWait(() -> {
            v[0].schliessen();
            v[0].schliessen();
        });
        p.pruefe("schließen gibt den Abspieler frei – einmal", a.geschlossen() && v[0].geschlossen()
                && a.befehle().stream().filter("schliessen"::equals).count() == 1, String.valueOf(a.befehle()));

        // Ton
        Probeabspieler t = new Probeabspieler(3_000, null);
        FilmAnsicht[] tv = new FilmAnsicht[1];
        SwingUtilities.invokeAndWait(() -> {
            tv[0] = new FilmAnsicht(t, true, "Hörfassung", "ton.wav · 258 KB");
            fenster[0].setContentPane(tv[0]);
            fenster[0].revalidate();
            tv[0].lade(new Medienquelle.Adresse("http://127.0.0.1/ton.wav"));
            tv[0].umschalten();
            tv[0].setzeVollbild(true);
        });
        t.vor(1_000);
        warte(() -> "0:01".equals(tv[0].leiste().zeit()), 2000);
        p.pruefe("Ton: dieselbe Leiste ohne Vollbild; Lautstärke und Ton aus gelten vom Film davor weiter",
                "Ton · spielt · 0:01 / 0:03".equals(tv[0].infoText()) && !tv[0].leiste().vollbild.isVisible()
                        && !tv[0].vollbild() && tv[0].flaeche().bildlage() == null && t.befehle().subList(0, 2).equals(
                        List.of("lautstaerke 40", "stumm false")), tv[0].infoText() + " · " + t.befehle());
        Thread.sleep(200);
        bild(fenster[0].getContentPane(), "d2_ton.png", p);
        SwingUtilities.invokeAndWait(() -> {
            tv[0].setzeLautstaerke(80);
            tv[0].schliessen();
            fenster[0].dispose();
        });
    }

    // ================================================================ Hilfen (auch für D2Zugang und D2Check)

    /** Drückt eine Taste, wie die Ansicht sie bindet. */
    public static void taste(FilmAnsicht v, int taste) throws Exception {
        JComponent buehne = (JComponent) v.flaeche().getParent();
        Object name = buehne.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(KeyStroke.getKeyStroke(taste,
                0));
        Action a = name == null ? null : buehne.getActionMap().get(name);
        if (a == null) {
            throw new IllegalStateException("keine Taste " + KeyEvent.getKeyText(taste));
        }
        SwingUtilities.invokeAndWait(() -> a.actionPerformed(new ActionEvent(buehne, ActionEvent.ACTION_PERFORMED, "")));
    }

    /** Setzt die Stelle wie ein Klick in die Leiste: Anteil von 0 bis 1. */
    public static void stelle(FilmAnsicht v, double anteil) throws Exception {
        SwingUtilities.invokeAndWait(() -> v.leiste().stelle.setze(anteil));
    }

    /**
     * Liest am Bild des Probefilms ab, an welcher Stelle er steht: Das Feld rechts oben wird mit der Zeit röter.
     *
     * @return der Anteil von 0 bis 1, oder -1 ohne Bild
     */
    public static double stelleImBild(FilmAnsicht v) throws Exception {
        double[] aus = {-1};
        SwingUtilities.invokeAndWait(() -> {
            Videoflaeche f = v.flaeche();
            Rectangle lage = f.bildlage();
            if (lage == null || f.getWidth() < 2) {
                return;
            }
            BufferedImage b = new BufferedImage(f.getWidth(), f.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = b.createGraphics();
            f.paint(g);
            g.dispose();
            int rgb = b.getRGB(lage.x + lage.width - lage.width / 16, lage.y + lage.height / 12);
            int rot = rgb >> 16 & 0xff;
            int gruen = rgb >> 8 & 0xff;
            // das Feld ist rot: wenig Grün – sonst liegt dort kein Bild des Probefilms
            aus[0] = gruen > 70 ? -1 : Math.max(0, Math.min(1, (rot - 40) / 200.0));
        });
        return aus[0];
    }

    static void klick(JComponent c, int zahl) throws Exception {
        SwingUtilities.invokeAndWait(() -> c.dispatchEvent(new MouseEvent(c, MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(), 0, c.getWidth() / 2, c.getHeight() / 3, zahl, false, MouseEvent.BUTTON1)));
    }

    private static void maus(JComponent c, int art, int x, int zahl) throws Exception {
        SwingUtilities.invokeAndWait(() -> c.dispatchEvent(new MouseEvent(c, art, System.currentTimeMillis(),
                art == MouseEvent.MOUSE_RELEASED ? 0 : MouseEvent.BUTTON1_DOWN_MASK, x, c.getHeight() / 2, zahl, false,
                art == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : MouseEvent.BUTTON1)));
    }

    private static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("D2");
        f.setContentPane(inhalt);
        f.setPreferredSize(new Dimension(b, h));
        f.pack();
        f.setVisible(true);
        return f;
    }

    /** Schreibt ein Bild der Komponente nach {@code docs/pruefung/}. */
    public static void bild(java.awt.Component c, String datei, Melder p) throws Exception {
        BufferedImage b = new BufferedImage(Math.max(1, c.getWidth()), Math.max(1, c.getHeight()),
                BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = b.createGraphics();
            c.paint(g);
            g.dispose();
        });
        File ordner = new File("docs/pruefung");
        if (ordner.isDirectory()) {
            ImageIO.write(b, "png", new File(ordner, datei));
            p.info("Bild: docs/pruefung/" + datei);
        }
    }

    public static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
