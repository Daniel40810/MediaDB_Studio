package com.dan.mediadbstudio.bibliothek;

import com.dan.mediadbstudio.modul.Modul;

/** Was die Bibliothek nach einem Sprung aus dem Dashboard zeigt – für die Prüfungen von F3. */
public final class F3Bibliothek {

    private F3Bibliothek() {
    }

    /** „ERKLAERVIDEO · VIDEOS_CTX/E01 · Suche „““: Mediatabelle, gewähltes Medium, Text der Suche. */
    public static String zustand(Modul modul) {
        BibliothekModul m = (BibliothekModul) modul;
        return m.tabelle() + " · " + (m.medium() == null ? "kein Medium" : m.medium().kennung()) + " · Suche „"
                + m.suchfeld.getText() + "“";
    }

    public static boolean fertig(Modul modul) {
        BibliothekModul m = (BibliothekModul) modul;
        return m.seite() != null && !m.laedt();
    }

    /** Tippt in die Suche der Bibliothek und wartet nicht. */
    public static void suche(Modul modul, String text) throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> ((BibliothekModul) modul).suche(text));
    }
}
