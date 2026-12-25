package com.dan.mediadbstudio.modul;

import com.dan.ficons.FIcon;
import com.dan.mediadbstudio.oberflaeche.Glyphe;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Alle Module des Stufenplans (docs/KONZEPT.md) mit Stufe, Kurzzeile und dem
 * geplanten Umfang. Teil I steht heute in der Datenbank, Teil II entsteht im
 * Wechsel mit einer Schema-Stufe (in diesem Studio keines).
 */
public final class Modulkatalog {

    /** Ein Eintrag des Katalogs. */
    public record Eintrag(String kennung, String titel, FIcon glyphe, String stufe, String dbStufe, String zeile,
            String einleitung, List<String> umfang) {

        /** Gehört das Modul zu Teil II (im Wechsel mit einer Schema-Stufe)? */
        public boolean teilZwei() {
            return dbStufe != null;
        }
    }

    public static final List<Eintrag> ALLE = Collections.unmodifiableList(Arrays.asList(
            new Eintrag("start", "Start", Glyphe.START, "B1", null, "Kennzahlen und Umgebungscheck",
                    "Was im Schema MEDIADB liegt und ob alles zusammenpasst.", List.of()),
            new Eintrag("tabellen", "Mediatabellen", Glyphe.TABELLEN, "B2", null, "Anlegen und pflegen",
                    "Mediatabellen entwerfen, anlegen und ändern.", List.of(
                            "Liste der Mediatabellen mit Zustand und Zahl der Medien",
                            "Assistent: Name und Titel, eigene Spalten, DDL-Vorschau, Anlegen",
                            "Entwürfe fortsetzen; Spalte hinzufügen, leere Spalte entfernen",
                            "Mediatabelle entfernen – mit Medien nur nach Eintippen des Namens",
                            "DDL und DDL-Protokoll je Mediatabelle")),
            new Eintrag("bibliothek", "Bibliothek", Glyphe.ARCHIV, "C", null, "Medien anlegen, ändern, löschen",
                    "Die Medien einer Mediatabelle.", List.of(
                            "Liste und Detailblatt: Kern, eigene Spalten, Fassungen, Marken",
                            "Medium anlegen aus Datei (BLOB), Verweis (BFILE) oder Adresse (URL)",
                            "Ändern und Löschen – gelöscht wird nur der Datensatz",
                            "Editor für die Textdatei eines Mediums; die Datenbank schreibt sie")),
            new Eintrag("betrachter", "Betrachter", Glyphe.BETRACHTER, "D", null, "Ansehen und abspielen",
                    "Bild, Ton, Film und Dokument aus allen drei Speicherarten.", List.of(
                            "Wiedergabe über VLC",
                            "Kapitel und gesprochener Text als Sprungmarken",
                            "Umschalten zwischen den Fassungen eines Mediums")),
            new Eintrag("suche", "Suche", Glyphe.SUCHE, "E", null, "Volltext und Eigenschaften",
                    "Oracle Text auf den Beschreibungen, Eigenschaften aus ORDX.", List.of(
                            "Volltextsuche über alle Mediatabellen mit Treffer im Text",
                            "Sprung vom Treffer an die Stelle im Film",
                            "Eigenschaften der Medien aus ORDX, wo es installiert ist")),
            new Eintrag("abgleich", "Abgleich", Glyphe.LADEN, "F", null, "Ordner und Datenbank",
                    "Was im Ordner liegt und was in der Datenbank steht.", List.of(
                            "Ordner einer Quelle gegen die Mediatabelle: neu, geändert, fehlt",
                            "Laden aus den Textdateien mit Ladeprotokoll",
                            "Umlagern zwischen BFILE, BLOB und URL")),
            new Eintrag("dashboard", "Dashboard", Glyphe.DASHBOARD, "F", null, "Bestand im Überblick",
                    "Zahlen, Platz, Läufe und Zustand über alle Mediatabellen.", List.of(
                            "Bestand je Mediatabelle, Art, Format und Speicherart, mit Zuwachs",
                            "Platz in der Datenbank und in den Ordnern, die größten und die doppelten Fassungen",
                            "Laden, Abgleichen und Umlagern im Verlauf",
                            "Zustand: was offen ist, mit dem Weg dorthin",
                            "Bericht „Stand des Bestands“ als Markdown"))));

    private Modulkatalog() {
    }

    public static Eintrag eintrag(String kennung) {
        for (Eintrag e : ALLE) {
            if (e.kennung().equals(kennung)) {
                return e;
            }
        }
        return null;
    }
}
