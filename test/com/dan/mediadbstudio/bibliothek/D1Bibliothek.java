package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.betrachter.D1Zugang;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.bibliothek.C1Zugang.Melder;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Inhalt;
import com.dan.mediadbstudio.bibliothek.MedienDienst.Kern;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Was D1 an der Bibliothek ändert, geprüft im Paket des Moduls: „Ansehen“ (Schalter, Enter, Doppelklick, Fassung)
 * und das Vorschaubild im Blatt „Kern“.
 */
public final class D1Bibliothek {

    private static final String T = "ERKLAERVIDEO";

    private D1Bibliothek() {
    }

    /** Drückt „Ansehen“ im Modul Bibliothek – für die Prüfung am Hauptfenster. */
    public static void ansehen(Modul bibliothek) {
        ((BibliothekModul) bibliothek).ansehen();
    }

    /** Die Kennung des Mediums, das die Bibliothek gerade zeigt (seit E2), oder {@code null}. */
    public static String gewaehlt(Modul bibliothek) {
        Medium m = ((BibliothekModul) bibliothek).medium();
        return m == null ? null : m.kennung();
    }

    /** Hat das Modul Bibliothek alles gelesen, auch das Vorschaubild? */
    public static boolean fertig(Modul bibliothek) {
        BibliothekModul m = (BibliothekModul) bibliothek;
        return m.details() > 0 && m.medium() != null && !m.laedt();
    }

    /**
     * Zeigt eine Mediatabelle im Modul Bibliothek an der echten Datenbank und nennt das Vorschaubild ihres ersten
     * Mediums: „640 × 360 · Standbild“, sonst den Hinweis; {@code null} ohne Bildschirm.
     */
    public static String vorschauAmSchema(Sitzung s, String tabelle) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            m[0].sitzungGeaendert(s);
            fenster[0] = rahmen(m[0].ansicht(), 1600, 860);
        });
        warte(() -> m[0].ladungen() > 0 && (m[0].details() > 0 || m[0].seite() == null
                || m[0].seite().eintraege().isEmpty()) && !m[0].laedt(), 30000);
        if (m[0].stand() != null && m[0].stand().tabelle(tabelle) != null && !tabelle.equals(m[0].tabelle())) {
            int l = m[0].ladungen();
            int d = m[0].details();
            SwingUtilities.invokeAndWait(() -> m[0].waehleTabelle(tabelle));
            warte(() -> m[0].ladungen() > l && m[0].details() > d && !m[0].laedt(), 30000);
        }
        BufferedImage v = m[0].vorschau.bild();
        String aus = m[0].medium() == null ? "kein Medium" : m[0].medium().kennung() + " · " + (v == null
                ? String.valueOf(m[0].vorschau.hinweis()) : v.getWidth() + " × " + v.getHeight() + " · "
                + m[0].vorschau.fassung().bezeichnung());
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
        return aus;
    }

    /**
     * „In der Bibliothek zeigen“ an der echten Datenbank (seit E2): Das Modul Bibliothek wechselt zur Mediatabelle
     * und wählt das Medium; genannt wird dessen Kennung, {@code null} ohne Bildschirm.
     */
    public static String zeigeAmSchema(Sitzung s, String tabelle, long mediumId) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return null;
        }
        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            m[0].sitzungGeaendert(s);
            fenster[0] = rahmen(m[0].ansicht(), 1600, 860);
        });
        warte(() -> m[0].ladungen() > 0 && !m[0].laedt(), 30000);
        int l = m[0].ladungen();
        SwingUtilities.invokeAndWait(() -> m[0].zeige(tabelle, mediumId));
        warte(() -> m[0].ladungen() > l && m[0].medium() != null && m[0].medium().id() == mediumId && !m[0].laedt(),
                30000);
        String aus = (m[0].tabelle() == null ? "–" : m[0].tabelle()) + " · " + (m[0].medium() == null ? "kein Medium"
                : m[0].medium().kennung());
        SwingUtilities.invokeAndWait(() -> {
            m[0].sitzungGeaendert(null);
            fenster[0].dispose();
        });
        return aus;
    }

    public static void pruefen(Melder p, Sitzung s, D1Zugang.Stellvertreter f) throws Exception {
        p.abschnitt("4 Bibliothek: Ansehen und Vorschaubild");
        if (GraphicsEnvironment.isHeadless()) {
            p.info("kein Bildschirm – Bibliothek nicht geprüft");
            return;
        }
        f.zuruecksetzen();
        p.gleich("die Fassung für das Vorschaubild: das erste Bild, das eingelagert oder verwiesen ist – keine Adresse,"
                + " nichts über 16 MB", "Bild B · null · null", name(BibliothekModul.vorschauFassung(medium(
                fassung(1, "Film", "BFILE", "video/mp4", 1000L, null), fassung(2, "Netz", "URL", "image/png", 10L,
                        "https://example.org/a.png"), fassung(3, "Riesig", "BLOB", "image/tiff", 17L << 20, null),
                fassung(4, "Bild B", "BFILE", "image/jpeg", 2000L, null), fassung(5, "Bild C", "BLOB", "image/png",
                        2000L, null)))) + " · " + name(BibliothekModul.vorschauFassung(medium(fassung(1, "Film", "BFILE",
                "video/mp4", 1000L, null)))) + " · " + name(BibliothekModul.vorschauFassung(null)));

        BibliothekModul[] m = new BibliothekModul[1];
        JFrame[] fenster = new JFrame[1];
        List<String> geoeffnet = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            m[0].sitzungGeaendert(s);
            fenster[0] = rahmen(m[0].ansicht(), 1600, 860);
        });
        warte(() -> m[0].details() > 0 && !m[0].laedt(), 8000);
        p.pruefe("ohne Betrachter bleiben beide Schalter „Ansehen“ aus", !m[0].ansehen.isEnabled()
                && !m[0].fassungAnsehen.isEnabled(), null);
        SwingUtilities.invokeAndWait(() -> m[0].beiAnsehen((tabelle, medium, fassung) -> geoeffnet.add(tabelle.name()
                + " · " + medium.kennung() + " · " + (fassung == null ? "Hauptfassung" : fassung.bezeichnung()))));
        p.pruefe("mit Betrachter und gewähltem Medium sind sie an", m[0].ansehen.isEnabled()
                && m[0].fassungAnsehen.isEnabled(), null);

        // Vorschaubild
        BufferedImage v = m[0].vorschau.bild();
        p.pruefe("Blatt „Kern“: das Vorschaubild der Folge – ihr Standbild, verkleinert", m[0].abschnittVorschau.isVisible()
                && v != null && v.getWidth() == 640 && v.getHeight() == 360 && m[0].vorschau.getPreferredSize().width == 320
                && "Standbild".equals(m[0].vorschau.fassung().bezeichnung()) && m[0].vorschau.hinweis() == null
                && "Fassung „Standbild“".equals(m[0].abschnittVorschau.vermerk()), v == null ? m[0].vorschau.hinweis()
                : v.getWidth() + " × " + v.getHeight() + " · " + m[0].abschnittVorschau.vermerk());
        bild(fenster[0], "d1_bibliothek.png", p);
        f.vergessen();
        int d = m[0].details();
        SwingUtilities.invokeAndWait(() -> m[0].waehle(m[0].seite().eintraege().get(1).id()));
        warte(() -> m[0].details() > d && !m[0].laedt(), 8000);
        long geholt = f.anweisungen().stream().filter(x -> x.startsWith("SELECT inhalt FROM")).count();
        int d2 = m[0].details();
        SwingUtilities.invokeAndWait(() -> m[0].waehle(m[0].seite().eintraege().get(0).id()));
        warte(() -> m[0].details() > d2 && !m[0].laedt(), 8000);
        p.gleich("ein anderes Medium holt sein Standbild mit einer Anweisung; zurück beim ersten ist das Bild noch da",
                "1 · 1 · true", geholt + " · " + f.anweisungen().stream().filter(x -> x.startsWith("SELECT inhalt FROM"))
                        .count() + " · " + (m[0].vorschau.bild() == v));
        f.inhalt(33, "kein Bild".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        int d3 = m[0].details();
        SwingUtilities.invokeAndWait(() -> m[0].waehle(m[0].seite().eintraege().get(2).id()));
        warte(() -> m[0].details() > d3 && !m[0].laedt(), 8000);
        p.pruefe("lässt sich das Bild nicht lesen, steht das da – das Blatt bleibt, wie es ist", m[0].vorschau.bild() == null
                && "nicht lesbar".equals(m[0].vorschau.hinweis()) && m[0].abschnittVorschau.isVisible(),
                m[0].vorschau.hinweis());
        f.inhalt(33, null);

        // Ansehen
        int d4 = m[0].details();
        SwingUtilities.invokeAndWait(() -> m[0].waehle(m[0].seite().eintraege().get(0).id()));
        warte(() -> m[0].details() > d4 && !m[0].laedt(), 8000);
        SwingUtilities.invokeAndWait(() -> m[0].ansehen.doClick());
        p.gleich("„Ansehen“ übergibt Mediatabelle und Medium, ohne Fassung: die Hauptfassung",
                "[ERKLAERVIDEO · VIDEOS_CTX/E01 · Hauptfassung]", String.valueOf(geoeffnet));
        geoeffnet.clear();
        SwingUtilities.invokeAndWait(() -> {
            m[0].reiter("Fassungen");
            m[0].fassungenTabelle.getSelectionModel().setSelectionInterval(1, 1);
            m[0].fassungAnsehen.doClick();
        });
        p.gleich("Blatt „Fassungen“: „Ansehen“ übergibt die gewählte Fassung", "[ERKLAERVIDEO · VIDEOS_CTX/E01 · Ohne"
                + " Stimme]", String.valueOf(geoeffnet));
        geoeffnet.clear();
        SwingUtilities.invokeAndWait(() -> {
            m[0].reiter("Kern");
            m[0].vorschau.dispatchEvent(new MouseEvent(m[0].vorschau, MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(), 0, 20, 20, 1, false, MouseEvent.BUTTON1));
        });
        p.gleich("ein Klick auf das Vorschaubild öffnet diese Fassung", "[ERKLAERVIDEO · VIDEOS_CTX/E01 · Standbild]",
                String.valueOf(geoeffnet));
        geoeffnet.clear();
        int d5 = m[0].details();
        SwingUtilities.invokeAndWait(() -> {
            // wie ein Doppelklick auf eine andere Zeile: Der zweite Klick kommt, bevor das Medium gelesen ist
            m[0].liste.getSelectionModel().setSelectionInterval(6, 6);
            m[0].ansehen();
        });
        boolean sofort = geoeffnet.isEmpty();
        warte(() -> m[0].details() > d5 && !m[0].laedt(), 8000);
        p.gleich("Doppelklick auf eine andere Zeile: geöffnet wird erst, wenn das Medium gelesen ist – und zwar dieses",
                "true · [ERKLAERVIDEO · VIDEOS_CTX/E07 · Hauptfassung]", sofort + " · " + geoeffnet);
        Object enter = m[0].liste.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(
                javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0));
        p.gleich("Enter in der Liste öffnet das Medium", "bibliothek.ansehen", enter);

        // Medium ohne Bild
        long ohne = s.jetzt("anlegen", a -> MedienDienst.anlegen(a, T, new Kern("D1_OHNE", "Ohne Bild", null, null, null,
                null), null, Inhalt.ohne(), null));
        int l = m[0].ladungen();
        SwingUtilities.invokeAndWait(() -> m[0].nachAenderung(ohne, "angelegt", true));
        int d6 = m[0].details();
        warte(() -> m[0].ladungen() > l && m[0].details() > d6 && !m[0].laedt(), 8000);
        p.pruefe("ein Medium ohne Bild-Fassung hat kein Vorschaubild; „Ansehen“ geht trotzdem, die Fassung nicht",
                !m[0].abschnittVorschau.isVisible() && m[0].vorschau.fassung() == null && m[0].ansehen.isEnabled()
                        && !m[0].fassungAnsehen.isEnabled(), m[0].kopfName());
        SwingUtilities.invokeAndWait(() -> m[0].sitzungGeaendert(null));
        p.pruefe("getrennt: beide Schalter aus, kein Vorschaubild", !m[0].ansehen.isEnabled()
                && !m[0].fassungAnsehen.isEnabled() && !m[0].abschnittVorschau.isVisible(), null);
        SwingUtilities.invokeAndWait(() -> fenster[0].dispose());
    }

    private static String name(Fassung f) {
        return f == null ? "null" : f.bezeichnung();
    }

    private static Fassung fassung(long id, String bezeichnung, String art, String mime, Long bytes, String url) {
        return new Fassung(id, bezeichnung, id == 1, art, "BFILE".equals(art) ? "MEDIEN" : null, "BFILE".equals(art)
                ? "datei" + id : null, url, "datei" + id, mime, bytes, null, (int) id, null, null);
    }

    private static Medium medium(Fassung... f) {
        return new Medium(1, "K", "Titel", "FILM", null, null, null, null, null, null, null, 0, null, null, List.of(),
                List.of(f), List.of(), null);
    }

    private static JFrame rahmen(JComponent inhalt, int b, int h) {
        JFrame f = new JFrame("D1");
        f.setContentPane(inhalt);
        f.setPreferredSize(new Dimension(b, h));
        f.pack();
        f.setVisible(true);
        return f;
    }

    private static void bild(JFrame f, String datei, Melder p) throws Exception {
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

    private static void warte(BooleanSupplier bedingung, long ms) throws Exception {
        long ende = System.currentTimeMillis() + ms;
        while (!bedingung.getAsBoolean() && System.currentTimeMillis() < ende) {
            Thread.sleep(25);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }
}
