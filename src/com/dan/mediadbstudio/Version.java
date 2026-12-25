package com.dan.mediadbstudio;

/**
 * Stand des Studios und des Schemas, das es erwartet. Die Stufen stehen in {@code docs/KONZEPT.md}.
 */
public final class Version {

    /** Version des Studios. */
    public static final String STUDIO = "0.11.1";

    /** Zuletzt gelieferte Stufe. */
    public static final String STUFE = "E3";

    /** Version des Schemas MEDIADB, die dieser Stand erwartet ({@code mdb_info.version}). */
    public static final String SCHEMA_ERWARTET = "0.5.1";

    /**
     * Stand der Skripte unter {@code db/} ({@code mdb_info.stand}). Ändert sich mit jeder Lieferung,
     * auch wenn die Version bleibt: Weicht die Datenbank ab, ist sie älter als die Skripte und
     * {@code db/install.sql} muss neu laufen.
     */
    public static final String SCHEMA_STAND = "E3-1";

    private Version() {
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
