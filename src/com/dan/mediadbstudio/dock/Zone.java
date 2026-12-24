package com.dan.mediadbstudio.dock;

/** Die vier festen Zonen des Docks. */
public enum Zone {
    LINKS("Links"),
    MITTE("Mitte"),
    UNTEN("Unten"),
    RECHTS("Rechts");

    private final String bezeichnung;

    Zone(String bezeichnung) {
        this.bezeichnung = bezeichnung;
    }

    public String bezeichnung() {
        return bezeichnung;
    }

    /** Liest einen gemerkten Namen; Unbekanntes ergibt die Vorgabe. */
    public static Zone aus(String name, Zone vorgabe) {
        if (name == null) {
            return vorgabe;
        }
        for (Zone z : values()) {
            if (z.name().equals(name)) {
                return z;
            }
        }
        return vorgabe;
    }
}
