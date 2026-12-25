package com.dan.mediadbstudio.abgleich;

import com.dan.fbutton.FButton;
import com.dan.mediadbstudio.abgleich.UmlagerDienst.Kandidat;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auslegung;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Das Blatt „Umlagern“ im Modul Abgleich für die Prüfungen von F2. Die Prüfklassen stehen in einem anderen Paket
 * und kommen hierüber an das, was das Modul nur seinem Paket zeigt. Das Modul selbst baut {@link F1Zugang#neu}.
 */
public final class F2Zugang {

    private F2Zugang() {
    }

    private static AbgleichModul a(Modul m) {
        return (AbgleichModul) m;
    }

    private static UmlagerBlatt u(Modul m) {
        return a(m).umlagern;
    }

    private static void warte(Modul m, int vorher) throws Exception {
        long ende = System.currentTimeMillis() + 60_000;
        while ((u(m).ladungen() <= vorher || a(m).arbeitet()) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    /** Welches Blatt vorn liegt: ABGLEICH oder UMLAGERN. */
    public static String vorn(Modul m) {
        return a(m).vorn();
    }

    /** Holt ein Blatt nach vorn wie ein Klick auf seinen Wahlknopf; beim Umlagern wartet es, bis gelesen ist. */
    public static void blatt(Modul m, String name) throws Exception {
        int vorher = u(m).ladungen();
        boolean[] liest = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            a(m).blaetter[AbgleichModul.UMLAGERN.equals(name) ? 1 : 0].doClick(0);
            liest[0] = u(m).arbeitet();
        });
        if (liest[0]) {
            warte(m, vorher);
        }
    }

    /** Die Pillen der Speicherarten mit ihren Zahlen: „Alle 8 · Verweise 3 · …“. */
    public static String arten(Modul m) {
        List<String> l = new ArrayList<>();
        for (Schalterleiste.Schalter s : u(m).arten.schalter()) {
            l.add(s.text() + " " + s.zahl());
        }
        return String.join(" · ", l);
    }

    public static void filter(Modul m, String kennung) throws Exception {
        SwingUtilities.invokeAndWait(() -> u(m).arten.umschalten(kennung));
    }

    /** Was in der Pille „Ziel“ zur Wahl steht. */
    public static List<String> ziele(Modul m) {
        List<String> l = new ArrayList<>();
        for (Schalterleiste.Schalter s : u(m).zielwahl.werte()) {
            l.add(s.text());
        }
        return l;
    }

    /** Wählt das Ziel: {@code null} = in die Datenbank, sonst die Quelle zum Schreiben. */
    public static void ziel(Modul m, String quelle) throws Exception {
        SwingUtilities.invokeAndWait(() -> u(m).zielwahl.waehle(quelle == null ? UmlagerBlatt.EIN : quelle));
    }

    /** Die gezeigten Zeilen, wie die Tabelle sie zeigt. */
    public static List<String> zeilen(Modul m) throws Exception {
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < u(m).tabelle.getRowCount(); i++) {
                StringBuilder b = new StringBuilder();
                for (int j = 0; j < u(m).tabelle.getColumnCount(); j++) {
                    Object o = u(m).tabelle.getValueAt(i, j);
                    b.append(j == 0 ? "" : " | ").append(o == null ? "" : o);
                }
                l.add(b.toString().trim());
            }
        });
        return l;
    }

    /** Die Zeile einer Fassung, wie die Tabelle sie zeigt; {@code null}, wenn sie nicht gezeigt ist. */
    public static String zeile(Modul m, long fassungId) throws Exception {
        List<String> z = zeilen(m);
        List<Kandidat> k = u(m).gezeigteKandidaten();
        for (int i = 0; i < k.size() && i < z.size(); i++) {
            if (k.get(i).fassungId() == fassungId) {
                return z.get(i);
            }
        }
        return null;
    }

    public static int gezeigt(Modul m) {
        return u(m).gezeigteKandidaten().size();
    }

    public static int gewaehlt(Modul m) {
        return u(m).gewaehlte().size();
    }

    /** Wechselt die Wahl einer Fassung wie ein Klick in ihre erste Spalte. */
    public static void kippe(Modul m, long fassungId) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<Kandidat> k = u(m).gezeigteKandidaten();
            for (int i = 0; i < k.size(); i++) {
                if (k.get(i).fassungId() == fassungId) {
                    u(m).kippe(i);
                }
            }
        });
    }

    public static void alleWaehlen(Modul m) throws Exception {
        SwingUtilities.invokeAndWait(() -> u(m).alleWaehlen.doClick(0));
    }

    /** Lagert die gewählten Fassungen um, ohne die Rückfrage, und wartet, bis das Blatt neu gelesen hat. */
    public static void umlagern(Modul m) throws Exception {
        int vorher = u(m).ladungen();
        boolean[] ging = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            u(m).umlagern();
            ging[0] = u(m).arbeitet();
        });
        if (ging[0]) {
            warte(m, vorher);
        }
    }

    /** Wechselt zwischen Fassungen und Protokoll wie der Schalter. */
    public static void protokoll(Modul m) throws Exception {
        int vorher = u(m).ladungen();
        boolean[] liest = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            u(m).protokoll.doClick(0);
            liest[0] = u(m).arbeitet();
        });
        if (liest[0]) {
            warte(m, vorher);
        }
    }

    public static boolean protokollSicht(Modul m) {
        return u(m).protokollSicht();
    }

    /** Die Schalter des Blatts und „Abgleichen“ oben rechts: was frei ist, mit Beschriftung. */
    public static String schalter(Modul m) {
        List<String> l = new ArrayList<>();
        for (FButton b : new FButton[] {a(m).abgleichen, u(m).los, u(m).alleWaehlen, u(m).protokoll, u(m).abbrechen}) {
            if (b.isEnabled() && b.isVisible()) {
                l.add(b.getText());
            }
        }
        return String.join(" · ", l);
    }

    /** Was bei dieser Fenstergröße nicht frei steht; leer, wenn alles in Ordnung ist. */
    public static List<String> auslegung(Modul m, JFrame fenster, int breite, int hoehe) throws Exception {
        return Auslegung.pruefe(fenster, breite, hoehe, a(m).ansicht(), u(m).tabelle, u(m).tabelle.getTableHeader(),
                u(m).arten, a(m).tabellenwahl, u(m).zielwahl);
    }

    /** Was bei dieser Fenstergröße in den kurzen Spalten gekürzt ist – der Fassungen oder, wenn es gezeigt ist, des Protokolls. */
    public static List<String> gekuerzt(Modul m, JFrame fenster, int breite, int hoehe) throws Exception {
        return u(m).protokollSicht() ? Auslegung.gekuerzt(fenster, breite, hoehe, u(m).tabelle, 0, 2, 3, 6, 7)
                : Auslegung.gekuerzt(fenster, breite, hoehe, u(m).tabelle, 2, 3, 5);
    }

    /** Der erste Satz der Rückfrage vor dem Umlagern. */
    public static String frage(int fassungen, long bytes, String quelle) {
        return UmlagerBlatt.frage(fassungen, bytes, quelle).split("\n")[0];
    }

    /** Der Text, mit dem das Blatt einen Lauf meldet. */
    public static String text(AbgleichDienst.Ergebnis e, boolean ein, String quelle) {
        return UmlagerBlatt.text(e, ein, quelle);
    }
}
