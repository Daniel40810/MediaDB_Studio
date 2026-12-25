package com.dan.mediadbstudio.abgleich;

import com.dan.mediadbstudio.modul.Modul;
import java.lang.reflect.InvocationTargetException;
import javax.swing.SwingUtilities;

/** Was das Modul Abgleich nach einem Sprung aus dem Dashboard zeigt – für die Prüfungen von F3. */
public final class F3Abgleich {

    private F3Abgleich() {
    }

    /** „ABGLEICH · ERKLAERVIDEO · Quelle VIDEOS_CTX“ oder „UMLAGERN · ERKLAERVIDEO · Speicherart BLOB“ oder „… · Protokoll“. */
    public static String zustand(Modul modul) {
        AbgleichModul m = (AbgleichModul) modul;
        String kopf = m.vorn() + " · " + m.gewaehlteTabelle() + " · ";
        if (AbgleichModul.ABGLEICH.equals(m.vorn())) {
            String q = m.quellenwahl.gewaehlt();
            return kopf + "Quelle " + (AbgleichModul.ALLE.equals(q) ? "alle" : q);
        }
        if (m.umlagern.protokollSicht()) {
            return kopf + "Protokoll";
        }
        String a = m.umlagern.arten.gewaehlt();
        return kopf + "Speicherart " + (a == null || UmlagerBlatt.ALLE.equals(a) ? "alle" : a);
    }

    /**
     * Ist alles gelesen? Gefragt wird im Faden der Oberfläche: Nach dem Lesen des Abgleichs beginnt dort noch das Lesen
     * des Umlagerns, und von außen sähe man dazwischen einen Augenblick lang „fertig“.
     */
    public static boolean fertig(Modul modul) {
        AbgleichModul m = (AbgleichModul) modul;
        boolean[] ja = new boolean[1];
        try {
            SwingUtilities.invokeAndWait(() -> ja[0] = m.ladungen() > 0 && !m.arbeitet());
        } catch (InterruptedException | InvocationTargetException x) {
            throw new IllegalStateException(x);
        }
        return ja[0];
    }

    public static String meldung(Modul modul) {
        return ((AbgleichModul) modul).meldung().trim();
    }
}
