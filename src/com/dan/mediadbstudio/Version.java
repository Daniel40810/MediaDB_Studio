package com.dan.mediadbstudio;

/**
 * Stand des Studios und des Schemas, das es erwartet. Die Stufen stehen in {@code docs/KONZEPT.md}.
 */
public final class Version {

    /** Version des Studios. */
    public static final String STUDIO = "0.9.0";

    /** Zuletzt gelieferte Stufe. */
    public static final String STUFE = "E1";

    /** Version des Schemas MEDIADB, die dieser Stand erwartet ({@code mdb_info.version}). */
    public static final String SCHEMA_ERWARTET = "0.5.0";

    /**
     * Stand der Skripte unter {@code db/} ({@code mdb_info.stand}). Ändert sich mit jeder Lieferung,
     * auch wenn die Version bleibt: Weicht die Datenbank ab, ist sie älter als die Skripte und
     * {@code db/install.sql} muss neu laufen.
     */
    public static final String SCHEMA_STAND = "E1-1";

    private Version() {
    }
}
