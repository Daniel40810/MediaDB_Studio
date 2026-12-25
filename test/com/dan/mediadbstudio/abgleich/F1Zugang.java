package com.dan.mediadbstudio.abgleich;

import com.dan.mediadbstudio.abgleich.AbgleichDienst.Zeile;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Auslegung;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.verbindung.Sitzung;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Das Modul Abgleich für die Prüfungen von F1. Die Prüfklassen stehen in einem anderen Paket und kommen hierüber
 * an das, was das Modul nur seinem Paket zeigt.
 */
public final class F1Zugang {

    private F1Zugang() {
    }

    /** Ein Modul Abgleich in einem eigenen Fenster, verbunden und gelesen. */
    public static Modul neu(Sitzung s, JFrame[] fenster, int breite, int hoehe) throws Exception {
        AbgleichModul[] m = new AbgleichModul[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new AbgleichModul();
            m[0].sitzungGeaendert(s);
            fenster[0] = new JFrame("F1 · Abgleich");
            fenster[0].getContentPane().setLayout(new BorderLayout());
            fenster[0].getContentPane().add(m[0].ansicht(), BorderLayout.CENTER);
            fenster[0].setSize(breite, hoehe);
            fenster[0].setVisible(true);
            m[0].gezeigt();
        });
        warte(m[0], 0);
        return m[0];
    }

    private static AbgleichModul a(Modul m) {
        return (AbgleichModul) m;
    }

    public static int ladungen(Modul m) {
        return a(m).ladungen();
    }

    /** Wartet, bis das Modul öfter gelesen hat als {@code vorher} und ruht. */
    public static void warte(Modul m, int vorher) throws Exception {
        long ende = System.currentTimeMillis() + 60_000;
        while ((a(m).ladungen() <= vorher || a(m).arbeitet()) && System.currentTimeMillis() < ende) {
            Thread.sleep(20);
        }
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    public static String tabelle(Modul m) {
        return a(m).gewaehlteTabelle();
    }

    /** Die Pillen der Befunde mit ihren Zahlen: „Alle 14 · Fehlt 1 · …“. */
    public static String pillen(Modul m) {
        List<String> l = new ArrayList<>();
        for (Schalterleiste.Schalter s : a(m).befunde.schalter()) {
            l.add(s.text() + " " + s.zahl());
        }
        return String.join(" · ", l);
    }

    public static List<String> quellen(Modul m) {
        List<String> l = new ArrayList<>();
        for (Schalterleiste.Schalter s : a(m).quellenwahl.werte()) {
            l.add(s.text());
        }
        return l;
    }

    public static List<String> zuordenbar(Modul m) {
        List<String> l = new ArrayList<>();
        for (Schalterleiste.Schalter s : a(m).zuordnenwahl.werte()) {
            l.add(s.kennung());
        }
        return l;
    }

    /** Die gezeigten Zeilen, wie die Tabelle sie zeigt: Wahl, Befund, Datei, Was, Medium, Größe. */
    public static List<String> zeilen(Modul m) throws Exception {
        List<String> l = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (int i = 0; i < a(m).tabelle.getRowCount(); i++) {
                StringBuilder b = new StringBuilder();
                for (int j = 0; j < 6; j++) {
                    Object o = a(m).tabelle.getValueAt(i, j);
                    b.append(j == 0 ? "" : " | ").append(o == null ? "" : o);
                }
                l.add(b.toString().trim());
            }
        });
        return l;
    }

    /** Die Zeile zu einer Datei, wie die Tabelle sie zeigt; {@code null}, wenn sie nicht gezeigt ist. */
    public static String zeile(Modul m, String datei) throws Exception {
        for (String z : zeilen(m)) {
            if (z.contains("| " + datei + " |")) {
                return z;
            }
        }
        return null;
    }

    public static int gezeigt(Modul m) {
        return a(m).gezeigteZeilen().size();
    }

    public static int gewaehlt(Modul m) {
        return a(m).markiert().size();
    }

    public static void filter(Modul m, String kennung) throws Exception {
        SwingUtilities.invokeAndWait(() -> a(m).befunde.umschalten(kennung));
    }

    /** Wählt eine Mediatabelle wie in der Pille und wartet, bis sie gelesen ist. */
    public static void waehleTabelle(Modul m, String name) throws Exception {
        if (name.equals(a(m).gewaehlteTabelle())) {
            return;
        }
        int vorher = a(m).ladungen();
        SwingUtilities.invokeAndWait(() -> a(m).tabellenwahl.waehle(name));
        warte(m, vorher);
    }

    /** Liest neu, wie „Aktualisieren“. */
    public static void gelesen(Modul m) throws Exception {
        int vorher = a(m).ladungen();
        SwingUtilities.invokeAndWait(() -> a(m).aktualisieren());
        warte(m, vorher);
    }

    public static void quelle(Modul m, String name) throws Exception {
        SwingUtilities.invokeAndWait(() -> a(m).quellenwahl.waehle(name));
    }

    public static void gruendlich(Modul m, boolean an) throws Exception {
        SwingUtilities.invokeAndWait(() -> a(m).gruendlich.setze(an));
    }

    private static int stelle(Modul m, String datei) {
        List<Zeile> l = a(m).gezeigteZeilen();
        for (int i = 0; i < l.size(); i++) {
            if (datei.equals(l.get(i).name())) {
                return i;
            }
        }
        return -1;
    }

    /** Wechselt die Wahl einer Zeile wie ein Klick in ihre erste Spalte. */
    public static void kippe(Modul m, String datei) throws Exception {
        SwingUtilities.invokeAndWait(() -> a(m).kippe(stelle(m, datei)));
    }

    /** Wählt die Zeile einer Datei in der Tabelle (für „In der Bibliothek zeigen“). */
    public static void waehleZeile(Modul m, String datei) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            int i = stelle(m, datei);
            if (i >= 0) {
                a(m).tabelle.getSelectionModel().setSelectionInterval(i, i);
            }
        });
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    /** Drückt einen Schalter und wartet, bis das Modul wieder ruht (und, wo es liest, neu gelesen hat). */
    public static void druecke(Modul m, String was) throws Exception {
        int vorher = a(m).ladungen();
        boolean[] ging = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            com.dan.fbutton.FButton b = knopf(m, was);
            ging[0] = b.isEnabled();
            b.doClick(0);
        });
        if (ging[0] && !"bibliothek".equals(was)) {
            warte(m, vorher);
        }
    }

    private static com.dan.fbutton.FButton knopf(Modul m, String was) {
        switch (was) {
            case "abgleichen":
                return a(m).abgleichen;
            case "adressen":
                return a(m).adressen;
            case "laden":
                return a(m).laden;
            case "auffrischen":
                return a(m).auffrischen;
            case "loesen":
                return a(m).loesen;
            case "bibliothek":
                return a(m).inBibliothek;
            default:
                return a(m).aktualisieren;
        }
    }

    /** Ordnet eine Quelle zu wie die Wahl in der Pille „Quelle zuordnen“. */
    public static void zuordnen(Modul m, String quelle) throws Exception {
        int vorher = a(m).ladungen();
        SwingUtilities.invokeAndWait(() -> a(m).zuordnenwahl.waehle(quelle));
        warte(m, vorher);
    }

    /** Die Schalter, die gerade frei sind, mit ihrer Beschriftung. */
    public static String schalter(Modul m) {
        AbgleichModul x = a(m);
        List<String> l = new ArrayList<>();
        for (com.dan.fbutton.FButton b : new com.dan.fbutton.FButton[] {x.abgleichen, x.laden, x.auffrischen,
            x.inBibliothek, x.adressen, x.loesen}) {
            if (b.isEnabled()) {
                l.add(b.getText());
            }
        }
        return String.join(" · ", l);
    }

    public static String meldung(Modul m) {
        return a(m).meldung().trim();
    }

    public static String unterzeile(Modul m) {
        return a(m).unterzeile();
    }

    /** Merkt, wen das Modul in der Bibliothek zeigen will. */
    public static void beiZeigen(Modul m, List<String> rufe) throws Exception {
        SwingUtilities.invokeAndWait(() -> a(m).beiZeigen((t, id) -> rufe.add(t + "/" + id)));
    }

    /** Was bei dieser Fenstergröße nicht frei steht; leer, wenn alles in Ordnung ist. */
    public static List<String> auslegung(Modul m, JFrame fenster, int breite, int hoehe) throws Exception {
        AbgleichModul x = a(m);
        return Auslegung.pruefe(fenster, breite, hoehe, x.ansicht(), x.tabelle, x.tabelle.getTableHeader(), x.befunde,
                x.tabellenwahl, x.quellenwahl);
    }

    /** Was bei dieser Fenstergröße in Befund, Was, Größe und Quelle gekürzt ist. */
    public static List<String> gekuerzt(Modul m, JFrame fenster, int breite, int hoehe) throws Exception {
        return Auslegung.gekuerzt(fenster, breite, hoehe, a(m).tabelle, 1, 3, 5, 6);
    }

    /** Was die Sprechblase über einer Zelle zeigt, wenn der Hinweis nur noch so breit ist: der ganze Text. */
    public static String sprechblase(Modul m, String datei, int spalte, int breite) throws Exception {
        waehleZeile(m, datei);
        String[] s = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            AbgleichModul x = a(m);
            x.tabelle.getColumnModel().getColumn(spalte).setWidth(breite);
            java.awt.Rectangle r = x.tabelle.getCellRect(x.tabelle.getSelectedRow(), spalte, true);
            s[0] = x.tabelle.getToolTipText(new java.awt.event.MouseEvent(x.tabelle, java.awt.event.MouseEvent.MOUSE_MOVED, 0, 0,
                    r.x + 5, r.y + 5, 0, false));
        });
        return s[0];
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
}
