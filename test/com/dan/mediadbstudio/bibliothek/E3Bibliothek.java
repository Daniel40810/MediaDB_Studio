package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Feldliste.Feld;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Das Modul Bibliothek für die Prüfungen von E3: das Blatt „Fassungen“ mit den Eigenschaften, „Eigenschaften
 * lesen“ und „Alle nachlesen“. Die Prüfklassen stehen in einem anderen Paket und kommen hierüber an das, was das
 * Modul nur seinem Paket zeigt.
 */
public final class E3Bibliothek {

    private E3Bibliothek() {
    }

    /** Ein Modul Bibliothek in einem eigenen Fenster, verbunden und gelesen. */
    public static Modul neu(Sitzung s, JFrame[] fenster) throws Exception {
        BibliothekModul[] m = new BibliothekModul[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new BibliothekModul();
            m[0].sitzungGeaendert(s);
            fenster[0] = new JFrame("E3 · Bibliothek");
            fenster[0].getContentPane().setLayout(new BorderLayout());
            fenster[0].getContentPane().add(m[0].ansicht(), BorderLayout.CENTER);
            fenster[0].setSize(1600, 900);
            fenster[0].setVisible(true);
        });
        warte(() -> m[0].ladungen() > 0 && (m[0].details() > 0 || m[0].seite() == null || m[0].seite().eintraege()
                .isEmpty()) && !m[0].laedt(), 30_000);
        return m[0];
    }

    private static BibliothekModul b(Modul m) {
        return (BibliothekModul) m;
    }

    /** Wechselt zu einer Mediatabelle und zeigt ein Medium. */
    public static void zeige(Modul m, String tabelle, long mediumId) throws Exception {
        int l = b(m).ladungen();
        SwingUtilities.invokeAndWait(() -> b(m).zeige(tabelle, mediumId));
        warte(() -> b(m).ladungen() > l && b(m).medium() != null && b(m).medium().id() == mediumId && !b(m).laedt(),
                30_000);
    }

    public static String medium(Modul m) {
        return b(m).medium() == null ? null : b(m).medium().kennung();
    }

    /** Zeigt das Blatt „Fassungen“ und wählt dort eine Fassung nach ihrer Bezeichnung. */
    public static boolean waehleFassung(Modul m, String bezeichnung) throws Exception {
        boolean[] da = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            b(m).reiter("Fassungen");
            if (b(m).medium() != null) {
                for (int i = 0; i < b(m).medium().fassungen().size(); i++) {
                    if (b(m).medium().fassungen().get(i).bezeichnung().equals(bezeichnung)) {
                        b(m).fassungenTabelle.getSelectionModel().setSelectionInterval(i, i);
                        da[0] = true;
                    }
                }
            }
        });
        SwingUtilities.invokeAndWait(() -> {
        });
        return da[0];
    }

    /** Die Nummer der gewählten Fassung, oder -1. */
    public static long fassung(Modul m) {
        return b(m).gewaehlteFassung() == null ? -1 : b(m).gewaehlteFassung().id();
    }

    /** Die Felder der gewählten Fassung ab „Angelegt am“: die Eigenschaften, je „Name: Wert“. */
    public static List<String> eigenschaften(Modul m) {
        List<String> l = new ArrayList<>();
        boolean ab = false;
        for (Feld f : b(m).fassungFelder.felder()) {
            if (ab) {
                l.add(f.name() + ": " + f.wert());
            }
            ab |= "Angelegt am".equals(f.name());
        }
        return l;
    }

    /** Welche der beiden Schalter frei sind. */
    public static String schalter(Modul m) {
        return (b(m).eigLesen.isEnabled() ? "lesen " : "") + (b(m).eigAlle.isEnabled() ? "alle" : "");
    }

    /** Drückt „Eigenschaften lesen“ und wartet, bis das Medium neu gelesen ist. */
    public static void lesen(Modul m) throws Exception {
        int l = b(m).ladungen();
        SwingUtilities.invokeAndWait(() -> b(m).eigLesen.doClick());
        warte(() -> b(m).ladungen() > l && !b(m).laedt(), 60_000);
    }

    /** „Alle nachlesen“ ohne die Rückfrage; wartet, bis das Medium neu gelesen ist. */
    public static void nachlesen(Modul m) throws Exception {
        int l = b(m).ladungen();
        SwingUtilities.invokeAndWait(() -> b(m).eigenschaftenNachlesen());
        warte(() -> b(m).ladungen() > l && !b(m).laedt(), 180_000);
    }

    public static String meldung(Modul m) {
        return b(m).meldung().trim();
    }

    public static void schliessen(Modul m, JFrame fenster) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (m != null) {
                m.sitzungGeaendert(null);
            }
            if (fenster != null) {
                fenster.dispose();
            }
        });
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
