package com.dan.mediadbstudio.betrachter;

import com.dan.mediadbstudio.ablage.Ablage;
import com.dan.mediadbstudio.bibliothek.BibliothekDienst.Fassung;
import java.io.File;
import java.util.Locale;

/**
 * Wo der Betrachter Inhalte für „Extern öffnen“ ablegt: der Ordner {@code zwischenablage} in der Ablage des Studios
 * ({@code ~/.mediadbstudio}), je Fassung ein Unterordner, darin die Datei unter ihrem Namen – das fremde Programm
 * erkennt sie an der Endung. Beim Start des Studios wird der Ordner geleert.
 */
final class Zwischenablage {

    static final String ORDNER = "zwischenablage";

    private Zwischenablage() {
    }

    static File ordner() {
        return Ablage.unterordner(ORDNER);
    }

    /** Die Datei, in die der Inhalt einer Fassung zum Öffnen geht; der Unterordner ist danach angelegt. */
    static File datei(String tabelle, Fassung f) {
        File d = new File(ordner(), tabelle.toLowerCase(Locale.ROOT) + "_" + f.id());
        d.mkdirs();
        return new File(d, Inhaltsdienst.dateiname(Inhaltsdienst.name(f)));
    }

    /**
     * Löscht, was vom letzten Lauf noch daliegt. Eine Datei, die ein anderes Programm noch offen hat, bleibt liegen.
     *
     * @return Zahl der gelöschten Dateien
     */
    static int leeren() {
        int n = 0;
        File[] unter = ordner().listFiles();
        if (unter == null) {
            return 0;
        }
        for (File u : unter) {
            if (u.isDirectory()) {
                File[] dateien = u.listFiles();
                if (dateien != null) {
                    for (File d : dateien) {
                        if (d.isFile() && d.delete()) {
                            n++;
                        }
                    }
                }
                u.delete();
            } else if (u.delete()) {
                n++;
            }
        }
        return n;
    }
}
