package com.dan.mediadbstudio;

/**
 * Stand des Studios und des Schemas, das es erwartet. Die Stufen stehen in {@code docs/KONZEPT.md}.
 *
 * <p>Die Werte sind mit Absicht keine Festwerte für den Übersetzer, sondern das Ergebnis eines Aufrufs (seit F3):
 * Einen Festwert schreibt der Übersetzer in jede Klasse, die ihn benutzt. Ändert sich dann nur diese Datei, erwartet
 * eine Klasse, die niemand angefasst hat, weiter das Schema von gestern.</p>
 */
public final class Version {

    /** Version des Studios. */
    public static final String STUDIO = wert("0.14.3");

    /** Zuletzt gelieferte Stufe. */
    public static final String STUFE = wert("F3");

    /** Version des Schemas MEDIADB, die dieser Stand erwartet ({@code mdb_info.version}). */
    public static final String SCHEMA_ERWARTET = wert("0.6.2");

    /**
     * Stand der Skripte unter {@code db/} ({@code mdb_info.stand}). Ändert sich mit jeder Lieferung,
     * auch wenn die Version bleibt: Weicht die Datenbank ab, ist sie älter als die Skripte und
     * {@code db/install.sql} muss neu laufen.
     */
    public static final String SCHEMA_STAND = wert("F3-2");

    private Version() {
    }

    private static String wert(String w) {
        return w;
    }

    /** Ist das Studio mindestens so neu wie {@code version}? Verglichen wird Zahl für Zahl: 0.10.0 kommt nach 0.9.0. */
    public static boolean mindestens(String version) {
        String[] ist = STUDIO.split("\\.");
        String[] soll = version.split("\\.");
        for (int i = 0; i < Math.max(ist.length, soll.length); i++) {
            int x = i < ist.length ? Integer.parseInt(ist[i]) : 0;
            int y = i < soll.length ? Integer.parseInt(soll[i]) : 0;
            if (x != y) {
                return x > y;
            }
        }
        return true;
    }
}
