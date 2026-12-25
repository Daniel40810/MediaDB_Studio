package com.dan.mediadbstudio.betrachter.wiedergabe;

/**
 * Eine Sprungmarke eines Mediums, wie die Wiedergabe sie braucht (Entscheidung 10 zu Stufe D): ein Kapitel oder eine
 * Zeile des gesprochenen Textes, mit der Stelle, an der sie beginnt.
 *
 * @param kapitel {@code true} für ein Kapitel, {@code false} für gesprochenen Text
 * @param abMs    die Stelle in Millisekunden
 */
public record Sprungmarke(boolean kapitel, long abMs, String text) {
}
