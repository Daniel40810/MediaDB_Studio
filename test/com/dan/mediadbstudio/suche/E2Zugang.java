package com.dan.mediadbstudio.suche;

import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.oberflaeche.Schalterleiste;
import com.dan.mediadbstudio.suche.SucheModul.Zeile;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.SwingUtilities;

/**
 * Zugang der Prüfklassen zum Modul „Suche“: Sie stehen in einem anderen Paket und kommen hierüber an das, was das
 * Modul nur seinem Paket zeigt. Alles, was das Modul ändert, läuft auf dem EDT.
 */
public final class E2Zugang {

    /** Was ein Oeffner oder Zeiger bekommen hat. */
    public static final List<String> RUFE = java.util.Collections.synchronizedList(new ArrayList<>());

    private E2Zugang() {
    }

    public static SucheModul neu() throws Exception {
        SucheModul[] m = new SucheModul[1];
        SwingUtilities.invokeAndWait(() -> {
            m[0] = new SucheModul();
            m[0].beiOeffnen((t, medium, ab) -> RUFE.add("öffnen " + t.name() + " " + medium.kennung() + " " + ab));
            m[0].beiZeigen((t, id) -> RUFE.add("zeigen " + t + " " + id));
        });
        return m[0];
    }

    /** Wie {@link #neu()}, reicht das Öffnen aber zusätzlich weiter – etwa an einen Betrachter. */
    public static SucheModul neu(SucheModul.Oeffner weiter) throws Exception {
        SucheModul m = neu();
        SwingUtilities.invokeAndWait(() -> m.beiOeffnen((t, medium, ab) -> {
            RUFE.add("öffnen " + t.name() + " " + medium.kennung() + " " + ab);
            if (weiter != null) {
                weiter.oeffnen(t, medium, ab);
            }
        }));
        return m;
    }

    /** Die gezeigten Treffer einer Mediatabelle, nach Kennung geordnet: Kennung und ihre Marken, ohne Bewertung. */
    public static List<String> zeilen(Modul m, String tabelle) {
        List<String> l = new ArrayList<>();
        for (Zeile z : s(m).treffer()) {
            if (tabelle == null || tabelle.equals(z.treffer().tabelle())) {
                StringBuilder b = new StringBuilder(z.treffer().kennung());
                for (SucheDienst.Markentreffer k : z.marken()) {
                    b.append(' ').append(k.art().charAt(0)).append(k.abMs());
                }
                l.add(b.toString());
            }
        }
        java.util.Collections.sort(l);
        return l;
    }

    /** Wo ein Treffer in der gezeigten Liste steht, oder -1. */
    public static int zeile(Modul m, String tabelle, String kennung) {
        List<Zeile> l = s(m).treffer();
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).treffer().tabelle().equals(tabelle) && l.get(i).treffer().kennung().equals(kennung)) {
                return i;
            }
        }
        return -1;
    }

    /** Die wievielte gezeigte Marke eines Treffers bei {@code abMs} liegt, oder -1. */
    public static int marke(Modul m, int zeile, long abMs) {
        List<Zeile> l = s(m).treffer();
        if (zeile < 0 || zeile >= l.size()) {
            return -1;
        }
        List<SucheDienst.Markentreffer> k = l.get(zeile).marken();
        for (int i = 0; i < k.size() && i < SucheModul.MARKEN_JE_TREFFER; i++) {
            if (k.get(i).abMs() == abMs) {
                return i;
            }
        }
        return -1;
    }

    /** Der erste gezeigte Treffer einer Mediatabelle, der Marken hat: Zeile und Stelle der ersten Marke. */
    public static long[] ersteMitMarke(Modul m, String tabelle) {
        List<Zeile> l = s(m).treffer();
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).treffer().tabelle().equals(tabelle) && !l.get(i).marken().isEmpty()) {
                return new long[] {i, l.get(i).marken().get(0).abMs()};
            }
        }
        return null;
    }

    /** Ein Treffer, wie die Liste ihn zeigt: Kennung, Titel, Bewertung, Ausschnitt ohne die Hervorhebung. */
    public static String beschreibe(Modul m, int zeile) {
        List<Zeile> l = s(m).treffer();
        if (zeile < 0 || zeile >= l.size()) {
            return "–";
        }
        SucheDienst.Treffer t = l.get(zeile).treffer();
        String a = t.ausschnitt() == null ? "" : t.ausschnitt().replace(SucheDienst.AN, "").replace(SucheDienst.AUS, "");
        return t.kennung() + " · " + t.titel() + " · " + t.bewertung() + " · " + l.get(zeile).marken().size()
                + " Stellen · " + (a.length() > 110 ? a.substring(0, 110) + " …" : a);
    }

    // ------------------------------------------------------------------ Filter (seit E3)

    /** Die vier Pillen des Filters, wie sie stehen: „Art: alle | Dauer: beliebig | …“. */
    public static String filter(Modul m) {
        return s(m).artwahl.text() + " | " + s(m).dauerwahl.text() + " | " + s(m).groessewahl.text() + " | "
                + s(m).formatwahl.text();
    }

    /** Die Werte einer Pille des Filters ({@code ART}, {@code DAUER}, {@code GROESSE}, {@code FORMAT}). */
    public static List<String> filterwerte(Modul m, String welche) {
        List<String> l = new ArrayList<>();
        for (Schalterleiste.Schalter x : pille(m, welche).werte()) {
            l.add(x.text());
        }
        return l;
    }

    /** Wählt in einer Pille des Filters wie ein Klick in ihrer Liste. */
    public static void filtere(Modul m, String welche, String kennung) throws Exception {
        SwingUtilities.invokeAndWait(() -> pille(m, welche).waehle(kennung));
    }

    private static com.dan.mediadbstudio.oberflaeche.Auswahlpille pille(Modul m, String welche) {
        switch (welche) {
            case "ART":
                return s(m).artwahl;
            case "DAUER":
                return s(m).dauerwahl;
            case "GROESSE":
                return s(m).groessewahl;
            default:
                return s(m).formatwahl;
        }
    }

    /**
     * Klappt die Liste „Dauer“ auf, malt sie und vergleicht ihre häufigste Farbe mit der Fläche des Themas: „ja“, oder
     * was stattdessen da ist (seit 0.14.3).
     */
    public static String listeImThema(Modul m) throws Exception {
        String[] e = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            com.dan.mediadbstudio.oberflaeche.Auswahlpille p = pille(m, "DAUER");
            p.aufklappen();
            javax.swing.JPopupMenu liste = p.liste();
            java.awt.image.BufferedImage b = new java.awt.image.BufferedImage(liste.getWidth(), liste.getHeight(),
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = b.createGraphics();
            liste.paint(g);
            g.dispose();
            liste.setVisible(false);
            java.util.Map<Integer, Integer> zahl = new java.util.HashMap<>();
            for (int c : b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth())) {
                zahl.merge(c & 0xFFFFFF, 1, Integer::sum);
            }
            int da = java.util.Collections.max(zahl.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
            int soll = com.dan.mediadbstudio.oberflaeche.Look.flaeche().getRGB() & 0xFFFFFF;
            e[0] = da == soll ? "ja" : String.format("#%06X statt #%06X", da, soll);
        });
        return e[0];
    }

    /** Setzt die Suchzeile, ohne zu suchen. */
    public static void tippe(Modul m, String text) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).suchfeld.setText(text));
    }

    public static boolean filterWegZuSehen(Modul m) {
        return s(m).filterWeg.isVisible();
    }

    public static void filterAufheben(Modul m) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).filterWeg.doClick());
    }

    /** Was ein gezeigter Treffer über seine Hauptfassung sagt: „1920 × 1080 · 1:03 · MP4“. */
    public static String merkmale(Modul m, int zeile) {
        List<Zeile> l = s(m).treffer();
        return zeile < 0 || zeile >= l.size() ? null : l.get(zeile).merkmale();
    }

    /** Was die Liste sagt, wenn sie leer ist; sonst {@code null}. */
    public static String leer(Modul m) {
        return s(m).treffer().isEmpty() ? s(m).liste.leer() : null;
    }

    public static void aktualisieren(Modul m) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).aktualisieren());
    }

    private static SucheModul s(Modul m) {
        return (SucheModul) m;
    }

    public static boolean fertig(Modul m) {
        return !s(m).laedt();
    }

    public static void suche(Modul m, String text, boolean roh) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            s(m).roh.setze(roh);
            s(m).suchfeld.setText(text);
            s(m).suche();
        });
    }

    public static List<String> kennungen(Modul m) {
        return s(m).kennungen();
    }

    /** Je gezeigtem Treffer: Kennung, Bewertung und die Marken mit Art und Stelle. */
    public static String treffer(Modul m) {
        StringBuilder b = new StringBuilder();
        for (Zeile z : s(m).treffer()) {
            b.append(b.length() == 0 ? "" : " | ").append(z.treffer().kennung()).append(' ')
                    .append(z.treffer().bewertung());
            for (SucheDienst.Markentreffer k : z.marken()) {
                b.append(' ').append(k.art().charAt(0)).append(k.abMs());
            }
        }
        return b.length() == 0 ? "–" : b.toString();
    }

    public static int suchen(Modul m) {
        return s(m).suchen();
    }

    public static String meldung(Modul m) {
        return s(m).meldung().trim();
    }

    public static String unterzeile(Modul m) {
        return s(m).unterzeile();
    }

    public static List<String> stand(Modul m) {
        return s(m).standfeld.zeilen();
    }

    public static String pillen(Modul m) {
        return text(s(m).tabellen) + " · " + s(m).tabellen.gewaehlt();
    }

    public static String bereiche(Modul m) {
        return text(s(m).bereiche) + " · " + s(m).bereiche.gewaehlt();
    }

    private static String text(Schalterleiste l) {
        StringBuilder b = new StringBuilder();
        for (Schalterleiste.Schalter x : l.schalter()) {
            b.append(b.length() == 0 ? "" : ", ").append(x.text()).append(x.zahl() < 0 ? "" : " " + x.zahl());
        }
        return b.toString();
    }

    public static void tabelle(Modul m, String kennung) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).tabellen.umschalten(kennung));
    }

    public static void bereich(Modul m, String kennung) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).bereiche.umschalten(kennung));
    }

    public static String schalter(Modul m) {
        SucheModul x = s(m);
        return (x.suchen.isEnabled() ? "Suchen " : "") + (x.ansehen.isEnabled() ? "Ansehen " : "")
                + (x.inBibliothek.isEnabled() ? "Bibliothek " : "") + (x.abgleichen.isEnabled() ? "Abgleichen " : "")
                + (x.neuAufbauen.isEnabled() ? "Neu " : "") + (x.aktualisieren.isEnabled() ? "Aktualisieren" : "");
    }

    /** Ein Klick mit der Maus in die Liste: auf die Marke eines Treffers oder, mit {@code marke < 0}, auf den Treffer. */
    public static void klick(Modul m, int zeile, int marke, int zahl) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SucheModul.Liste l = s(m).liste;
            Rectangle r = marke < 0 ? l.block(zeile) : l.markenflaeche(zeile, marke);
            int x = marke < 0 ? r.x + r.width - 200 : r.x + r.width / 2;
            int y = marke < 0 ? r.y + 8 : r.y + r.height / 2;
            l.dispatchEvent(new MouseEvent(l, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0, x, y, zahl,
                    false, MouseEvent.BUTTON1));
        });
    }

    public static int gewaehlt(Modul m) {
        return s(m).gewaehlt();
    }

    public static void ansehen(Modul m) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).ansehen.doClick());
    }

    public static void inBibliothek(Modul m) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).inBibliothek.doClick());
    }

    public static void pflege(Modul m, String was) throws Exception {
        SwingUtilities.invokeAndWait(() -> s(m).pflege(was));
    }

    public static int bilder(Modul m) {
        int n = 0;
        for (Zeile z : s(m).alleTreffer()) {
            if (s(m).bild(z) != null) {
                n++;
            }
        }
        return n;
    }

    public static String zeit(long ms) {
        return SucheModul.zeit(ms);
    }
}
