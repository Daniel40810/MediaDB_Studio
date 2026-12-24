package com.dan.mediadbstudio;

/**
 * Stand des Studios und des Schemas, das es erwartet. Die Stufen stehen in {@code docs/KONZEPT.md}.
 */
public final class Version {

    /** Version des Studios. */
    public static final String STUDIO = "0.0.1";

    /** Zuletzt gelieferte Stufe. */
    public static final String STUFE = "A1";

    /** Version des Schemas MEDIADB, die dieser Stand erwartet ({@code mdb_info.version}). */
    public static final String SCHEMA_ERWARTET = "0.1.0";

    private Version() {
    }
}
