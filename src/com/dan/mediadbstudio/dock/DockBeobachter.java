package com.dan.mediadbstudio.dock;

/** Ereignisse des Docks; alle auf dem EDT. */
public interface DockBeobachter {

    /** Eine Ansicht kam in ihrer Zone nach vorn. */
    default void gewaehlt(Ansicht a, Zone zone) {
    }

    /** Eine Ansicht wurde geschlossen (Knopf am Reiter oder programmatisch). */
    default void geschlossen(Ansicht a, Zone zone) {
    }

    /** Eine Ansicht wanderte in eine andere Zone. */
    default void verschoben(Ansicht a, Zone von, Zone nach) {
    }
}
