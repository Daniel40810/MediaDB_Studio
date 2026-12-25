package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.abgleich.UmlagerDienst;
import com.dan.mediadbstudio.modul.Modul;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

/**
 * Der Schalter „Umlagern …“ im Blatt „Fassungen“ der Bibliothek für die Prüfungen von F2. Das Modul baut und
 * bedient {@link E3Bibliothek}.
 */
public final class F2Bibliothek {

    private F2Bibliothek() {
    }

    private static BibliothekModul b(Modul m) {
        return (BibliothekModul) m;
    }

    /** Ob „Umlagern …“ für die gewählte Fassung frei ist, und was der Schalter dazu sagt. */
    public static String schalter(Modul m) {
        return (b(m).fassungUmlagern.isEnabled() ? "frei" : "gesperrt") + " · " + b(m).fassungUmlagern.getToolTipText();
    }

    /** Welche Ziele das Menü für eine Fassung anböte, ohne Fenster: nur die Beschriftungen. */
    public static List<String> zieleFuer(UmlagerDienst.Kandidat k, List<String> schreibquellen) {
        List<String> l = new ArrayList<>();
        for (String[] z : BibliothekModul.umlagerZiele(k, schreibquellen)) {
            l.add(z[0]);
        }
        return l;
    }

    /** Wo „Eigenschaften nachlesen …“ steht: im Kopf der Bibliothek, wenn nicht im Blatt „Fassungen“. */
    public static boolean nachlesenImKopf(Modul m) {
        return b(m).eigAlle.getParent() == b(m).aktualisieren.getParent() && b(m).eigAlle.getParent()
                != b(m).fassungUmlagern.getParent();
    }

    /**
     * Drückt „Umlagern …“ und nennt, was das Menü anbietet; das Menü wird wieder geschlossen. Leer, wenn es für die
     * Fassung kein Ziel gibt.
     */
    public static List<String> ziele(Modul m) throws Exception {
        JPopupMenu[] vorher = new JPopupMenu[1];
        boolean[] ging = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            vorher[0] = b(m).umlagerMenue();
            ging[0] = b(m).fassungUmlagern.isEnabled();
            b(m).fassungUmlagern.doClick(0);
        });
        List<String> l = new ArrayList<>();
        if (!ging[0]) {
            return l;
        }
        long ende = System.currentTimeMillis() + 15_000;
        while (b(m).umlagerMenue() == vorher[0] && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
            SwingUtilities.invokeAndWait(() -> {
            });
        }
        SwingUtilities.invokeAndWait(() -> {
            JPopupMenu menue = b(m).umlagerMenue();
            if (menue != null && menue != vorher[0]) {
                for (java.awt.Component c : menue.getComponents()) {
                    if (c instanceof JMenuItem i) {
                        l.add(i.getText());
                    }
                }
                menue.setVisible(false);
            }
        });
        return l;
    }

    /** Lagert um wie die Wahl im Menü, ohne die Rückfrage, und wartet, bis das Medium neu gelesen ist. */
    public static void umlagere(Modul m, UmlagerDienst.Kandidat k, String quelle, String datei) throws Exception {
        SwingUtilities.invokeAndWait(() -> b(m).umlagere(k, quelle, datei));
        // gelingt es, liest das Modul neu; scheitert es, bleibt nur die Meldung – beides endet damit, dass es ruht
        long ende = System.currentTimeMillis() + 60_000;
        boolean[] laedt = {true};
        while (laedt[0] && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
            SwingUtilities.invokeAndWait(() -> laedt[0] = b(m).laedt());
        }
    }
}
