package com.dan.mediadbstudio.betrachter;

import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler.Zustand;
import com.dan.mediadbstudio.betrachter.wiedergabe.FilmAnsicht;
import com.dan.mediadbstudio.betrachter.wiedergabe.Stromzugang;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Medium;
import com.dan.mediadbstudio.modul.Modul;
import com.dan.mediadbstudio.tabellen.TabellenDienst.Mediatabelle;
import com.dan.mediadbstudio.verbindung.Sitzung;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/**
 * Das Modul Betrachter für die Prüfungen von E2: Ein Treffer der Suche öffnet ein Medium an einer Stelle – hier wird
 * nachgesehen, wo der Abspieler danach steht. Gespielt wird mit dem, was das Modul nimmt: VLC, wenn niemand einen
 * Stellvertreter eingesetzt hat.
 */
public final class E2Betrachter {

    /** Wo die Wiedergabe im vorderen Reiter steht. */
    public record Sprung(String zustand, long zeitMs, String meldung, int ansicht, long wartezeitMs) {

        public boolean spielt() {
            return "SPIELT".equals(zustand);
        }

        @Override
        public String toString() {
            return zustand + " bei " + zeitMs + " ms nach " + wartezeitMs + " ms · „" + meldung + "“";
        }
    }

    private E2Betrachter() {
    }

    /** Ein Betrachter in einem eigenen Fenster, mit der Sitzung verbunden. */
    public static Modul neu(Sitzung s, Stromzugang zugang, JFrame[] fenster) throws Exception {
        BetrachterModul[] b = new BetrachterModul[1];
        SwingUtilities.invokeAndWait(() -> {
            b[0] = new BetrachterModul();
            b[0].oeffnerSetzen(x -> { });
            if (zugang != null) {
                b[0].stromzugangSetzen(zugang);
            }
            fenster[0] = D1Zugang.rahmen(b[0].ansicht(), 1300, 800);
            b[0].sitzungGeaendert(s);
        });
        return b[0];
    }

    /** Wie das Hauptfenster einen Treffer der Suche öffnet; auf dem EDT zu rufen. */
    public static void oeffnen(Modul b, Mediatabelle t, Medium m, Long abMs) {
        if (abMs == null) {
            ((BetrachterModul) b).oeffnen(t, m, null);
        } else {
            ((BetrachterModul) b).oeffnen(t, m, null, abMs);
        }
    }

    /**
     * Wartet, bis der vordere Reiter spielt und seine Zeit zwischen {@code von} und {@code bis} liegt – oder bis die
     * Wiedergabe scheitert oder die Geduld endet – und nennt, wo sie dann steht.
     */
    public static Sprung warteAuf(Modul b, long von, long bis, long hoechstensMs) throws Exception {
        BetrachterModul m = (BetrachterModul) b;
        long t0 = System.currentTimeMillis();
        long ende = t0 + hoechstensMs;
        String zustand = "keine Wiedergabe";
        long zeit = -1;
        int ansicht = 0;
        while (System.currentTimeMillis() < ende) {
            Reiter r = m.vorn();
            FilmAnsicht v = r == null ? null : r.film();
            if (v != null && !m.laedt()) {
                Abspieler a = v.abspieler();
                Zustand z = a.zustand();
                zeit = a.zeitMs();
                zustand = String.valueOf(z);
                ansicht = System.identityHashCode(v);
                if (z == Zustand.FEHLER || z == Zustand.SPIELT && zeit >= von && zeit <= bis) {
                    break;
                }
            }
            Thread.sleep(15);
        }
        long gewartet = System.currentTimeMillis() - t0;
        String[] meldung = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            Reiter r = m.vorn();
            meldung[0] = r == null ? "kein Reiter" : r.film() == null && r.karte() != null ? r.karte().text()
                    : r.meldung();
        });
        return new Sprung(zustand, zeit, meldung[0], ansicht, gewartet);
    }

    /**
     * Läuft die Wiedergabe von dort wirklich weiter? Wartet, bis die Zeit des Abspielers um mindestens
     * {@code umMs} über {@code abMs} liegt, und nennt sie; -1 ohne Wiedergabe.
     */
    public static long laeuftWeiter(Modul b, long abMs, long umMs, long hoechstensMs) throws Exception {
        BetrachterModul m = (BetrachterModul) b;
        long ende = System.currentTimeMillis() + hoechstensMs;
        long zeit = -1;
        while (System.currentTimeMillis() < ende) {
            Reiter r = m.vorn();
            FilmAnsicht v = r == null ? null : r.film();
            if (v == null) {
                return -1;
            }
            zeit = v.abspieler().zeitMs();
            if (zeit >= abMs + umMs || v.abspieler().zustand() == Zustand.FEHLER) {
                break;
            }
            Thread.sleep(15);
        }
        return zeit;
    }

    /** Die Zeile unter dem Titel des vorderen Reiters – seit E3 mit den Eigenschaften der Fassung. */
    public static String kopfzeile(Modul b) {
        Reiter r = ((BetrachterModul) b).vorn();
        return r == null ? null : r.kopfzeile();
    }

    /** Das Medium im vorderen Reiter, oder {@code null}. */
    public static Medium medium(Modul b) {
        Reiter r = ((BetrachterModul) b).vorn();
        return r == null ? null : r.medium();
    }

    public static void schliessen(Modul b, JFrame fenster) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            if (b != null) {
                b.sitzungGeaendert(null);
            }
            if (fenster != null) {
                fenster.dispose();
            }
        });
    }
}
