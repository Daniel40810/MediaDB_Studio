package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Feldliste.Feld;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JViewport;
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

    /**
     * Was bei dieser Fenstergröße nicht frei steht: Schalter, die abgeschnitten sind, und Schalter, die über der
     * Tabelle der Fassungen oder über den Feldern liegen. Leer, wenn alles in Ordnung ist. Verglichen wird, was
     * tatsächlich zu sehen ist; was eine Rollfläche oben oder unten verdeckt, zählt nicht.
     */
    public static List<String> auslegung(Modul m, JFrame fenster, int breite, int hoehe) throws Exception {
        SwingUtilities.invokeAndWait(() -> fenster.setSize(breite, hoehe));
        for (int i = 0; i < 6; i++) {
            Thread.sleep(80);
            SwingUtilities.invokeAndWait(() -> {
            });
        }
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            JComponent wurzel = (JComponent) b(m).ansicht();
            List<AbstractButton> knoepfe = new ArrayList<>();
            sammle(wurzel, knoepfe);
            JComponent[] flaechen = {b(m).fassungenTabelle.getTableHeader(), b(m).fassungenTabelle, b(m).fassungFelder};
            String[] namen = {"dem Tabellenkopf", "der Tabelle", "den Feldern"};
            for (AbstractButton k : knoepfe) {
                Rectangle zusehen = k.getVisibleRect();
                boolean rollt = SwingUtilities.getAncestorOfClass(JViewport.class, k) != null;
                boolean weggerollt = rollt && zusehen.isEmpty();
                if (!weggerollt && (zusehen.width < k.getWidth() || (!rollt && zusehen.height < k.getHeight()))) {
                    l.add("abgeschnitten: " + k.getText());
                }
                Rectangle r = SwingUtilities.convertRectangle(k, zusehen, wurzel);
                for (int i = 0; i < flaechen.length; i++) {
                    Rectangle f = SwingUtilities.convertRectangle(flaechen[i], flaechen[i].getVisibleRect(), wurzel);
                    if (flaechen[i].isShowing() && !r.isEmpty() && !f.isEmpty() && r.intersects(f)) {
                        l.add(k.getText() + " über " + namen[i]);
                    }
                }
            }
            for (int i = 0; i < knoepfe.size(); i++) {
                for (int j = i + 1; j < knoepfe.size(); j++) {
                    Rectangle x = SwingUtilities.convertRectangle(knoepfe.get(i), knoepfe.get(i).getVisibleRect(), wurzel);
                    Rectangle y = SwingUtilities.convertRectangle(knoepfe.get(j), knoepfe.get(j).getVisibleRect(), wurzel);
                    if (!x.isEmpty() && !y.isEmpty() && x.intersects(y)) {
                        l.add(knoepfe.get(i).getText() + " über " + knoepfe.get(j).getText());
                    }
                }
            }
        });
        return l;
    }

    /** Die Spalten der Tabelle „Fassungen“, die gerade zu sehen sind. */
    public static String spalten(Modul m) throws Exception {
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < b(m).fassungenTabelle.getColumnCount(); i++) {
                l.add(b(m).fassungenTabelle.getColumnName(i));
            }
        });
        return String.join(", ", l);
    }

    /** Die Spalten der Tabelle „Fassungen“, in denen der Kopf oder ein Wert nicht ganz zu lesen ist (seit 0.14.3). */
    public static List<String> gekuerzt(Modul m) throws Exception {
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            javax.swing.JTable t = b(m).fassungenTabelle;
            for (int i = 0; i < t.getColumnCount(); i++) {
                int breite = t.getColumnModel().getColumn(i).getWidth();
                int braucht = t.getTableHeader().getDefaultRenderer().getTableCellRendererComponent(t, t.getColumnName(i),
                        false, false, -1, i).getPreferredSize().width;
                for (int z = 0; z < t.getRowCount(); z++) {
                    braucht = Math.max(braucht, t.prepareRenderer(t.getCellRenderer(z, i), z, i).getPreferredSize().width);
                }
                if (braucht > breite) {
                    l.add(t.getColumnName(i));
                }
            }
        });
        return l;
    }

    /** Wie viele Zeilen die Schalter des Blatts „Fassungen“ gerade brauchen. */
    public static int schalterzeilen(Modul m) {
        java.util.Set<Integer> y = new java.util.TreeSet<>();
        for (AbstractButton k : new AbstractButton[] {b(m).fassungAnsehen, b(m).fassungName, b(m).fassungHaupt,
            b(m).fassungWeg, b(m).fassungDazu, b(m).eigLesen, b(m).fassungUmlagern}) {
            y.add(k.getY());
        }
        return y.size();
    }

    private static void sammle(Container c, List<AbstractButton> l) {
        for (Component k : c.getComponents()) {
            if (k instanceof AbstractButton a && a.isShowing()) {
                l.add(a);
            } else if (k instanceof Container u && k.isVisible()) {
                sammle(u, l);
            }
        }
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
