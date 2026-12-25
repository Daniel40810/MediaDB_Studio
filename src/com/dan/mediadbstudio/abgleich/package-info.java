/**
 * Abgleich mit den Ordnern (Stufe F1): was im Ordner einer Quelle liegt, gegen das, was eine Mediatabelle davon
 * weiß.
 *
 * <p>Die Datenbank kann einen Ordner nicht auflisten – das Studio sichtet ihn und nennt ihr die Dateien; alles
 * Weitere prüft und entscheidet das Paket {@code MDB_ABGLEICH}. {@link com.dan.mediadbstudio.abgleich.AbgleichDienst}
 * sichtet, ruft auf und liest die Befunde, {@link com.dan.mediadbstudio.abgleich.AbgleichModul} zeigt sie und
 * stößt an, was daraus folgt: neue Dateien laden, geänderte auffrischen. Gelöscht wird nichts.</p>
 */
package com.dan.mediadbstudio.abgleich;
