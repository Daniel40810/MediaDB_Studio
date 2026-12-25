package com.dan.mediadbstudio.betrachter.wiedergabe;

import java.io.Closeable;
import java.io.IOException;

/**
 * Ein Inhalt, aus dem sich an jeder Stelle lesen lässt (Entscheidung 5 zu Stufe D): Daraus holt sich der Abspieler,
 * was er gerade braucht – am Anfang den Kopf, beim Springen die Stelle, an die gesprungen wurde.
 */
public interface Datenstrom extends Closeable {

    /** Die Länge des Inhalts in Bytes. */
    long laenge();

    /**
     * Liest ab einer Stelle.
     *
     * @param ab  die Stelle, ab 0
     * @param ziel wohin gelesen wird, ab Index 0
     * @param hoechstens so viele Bytes höchstens
     * @return gelesene Bytes; 0 am Ende
     */
    int lies(long ab, byte[] ziel, int hoechstens) throws IOException;

    @Override
    void close();
}
