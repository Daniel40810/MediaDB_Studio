package com.dan.mediadbstudio;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/**
 * Spielt für {@code F3SmokeTest} das Paket {@code MDB_DASHBOARD}: zwei angelegte Mediatabellen und ein Entwurf, mit
 * Zahlen, die zueinander passen. Was das Paket wirklich rechnet, prüft {@code F3Check} an der Datenbank.
 */
final class F3Fake {

    static final String EV = "ERKLAERVIDEO";
    static final String KL = "KLANG";
    static final String[] FUNKTIONEN = {"tabellen", "arten", "speicherarten", "formate", "zuwachs", "platz",
        "tablespaces", "quellen", "abgleiche", "groesste(", "doppelte(", "laeufe(", "zustand", "offen("};

    /** Ein Medium mehr, als hätte jemand nebenan eines angelegt – für das Neulesen. */
    volatile boolean einesMehr;

    F3Fake(FakeJdbc f) {
        f.antwort("mdb_dashboard.tabellen", (s, b) -> {
            List<Object[]> l = new ArrayList<>(List.of(
                    z(EV, "Erklärvideos", "ANGELEGT", t(24, 21, 40), einesMehr ? 41 : 40, 40, 121, 905, 1_347_813_713L,
                            t(24, 21, 43)),
                    z("FOTO", "Fotos", "ENTWURF", t(24, 22, 5), 0, 0, 0, 0, 0, null),
                    z(KL, "Klänge", "ANGELEGT", t(27, 10, 0), 6, 4, 7, 12, 24_600_000L, t(28, 18, 30))));
            return l;
        });
        antwort(f, "arten", List.of(z(EV, "FILM", 40, 2_729_000), z(KL, "BILD", 1, 0), z(KL, "TON", 5, 632_000)));
        antwort(f, "speicherarten", List.of(z(EV, "FILM", "BFILE", 80, 1_346_571_264L, 0),
                z(EV, "FILM", "BLOB", 40, 1_242_449, 0), z(EV, "FILM", "URL", 1, 0, 1),
                z(KL, "BILD", "BLOB", 2, 600_000, 0), z(KL, "TON", "BFILE", 5, 24_000_000, 0)));
        antwort(f, "formate", List.of(z(EV, "VIDEO", "MP4", 80, 40, 1_346_571_264L), z(EV, "BILD", "JFIF", 40, 40,
                1_242_449), z(EV, null, null, 1, 1, 0), z(KL, "AUDIO", "WAVE", 5, 5, 24_000_000), z(KL, "BILD", "PNG", 2,
                        1, 600_000)));
        antwort(f, "zuwachs", List.of(z(EV, t(24, 0, 0), 40, 120, 1_347_813_713L), z(EV, t(25, 0, 0), 0, 1, 0), z(KL,
                t(27, 0, 0), 4, 5, 24_000_000), z(KL, t(28, 0, 0), 2, 2, 600_000)));
        antwort(f, "platz", List.of(z(EV, "INHALT", 2, 3_145_728), z(EV, "TEXT", 3, 1_048_576), z(EV, "SUCHE", 14,
                4_194_304), z(EV, "ZEILEN", 9, 1_310_720), z(KL, "INHALT", 2, 1_048_576), z(KL, "SUCHE", 14, 1_835_008), z(
                        KL, "ZEILEN", 9, 589_824), z(null, "KATALOG", 40, 2_621_440), z(null, "UEBRIGE", 3, 196_608)));
        antwort(f, "tablespaces", List.<Object[]>of(z("MEDIADB_DATA", 15_990_784, -1)));
        antwort(f, "quellen", List.of(
                z("MEDIEN", "Eigene Medien", "SCHREIBEN", "C:\\NetBeansProjects\\MediaDB_Studio\\medien",
                        "OK|lesen und schreiben", 1, 5, 5, 24_000_000, 4),
                z("STANDBILDER", "Standbilder", "LESEN", "C:\\NetBeansProjects\\MediaDB_Studio\\medien\\standbilder",
                        "OK|lesen", 0, 0, 0, 0, 0),
                z("VIDEOS_CTX", "CTX Studio", "LESEN", "C:\\NetBeansProjects\\CTX_Studio\\docs\\videos", "OK|lesen", 1, 20,
                        20, 336_642_816, 10),
                z("VIDEOS_GEOTIFF", "GeoTIFF Studio", "LESEN", "C:\\NetBeansProjects\\GeoTiffReader\\docs\\videos",
                        "OK|lesen", 1, 20, 20, 336_642_816, 10),
                z("VIDEOS_ORADEV", "Oracle Developer", "LESEN", null, "FEHLT|kein Verzeichnisobjekt", 1, 20, 20,
                        336_642_816, 10),
                z("VIDEOS_ORD", "ORD Studio", "LESEN", "C:\\NetBeansProjects\\ORD_Studio\\docs\\videos", "OK|lesen", 1, 20,
                        20, 336_642_816, 10)));
        antwort(f, "abgleiche", List.of(
                z(EV, "VIDEOS_CTX", 11, "ORDNER", "J", t(26, 9, 1), 31, 20, 30, 0, 0, 0, 1, 337_000_000),
                z(EV, "VIDEOS_GEOTIFF", 12, "ORDNER", "N", t(26, 9, 2), 30, 20, 30, 0, 0, 0, 0, 336_900_000),
                z(EV, "VIDEOS_ORADEV", 13, "ORDNER", "N", t(26, 9, 3), 30, 20, 30, 0, 0, 0, 0, 336_900_000),
                z(EV, "VIDEOS_ORD", 14, "ORDNER", "N", t(26, 9, 4), 33, 20, 27, 3, 1, 2, 0, 390_000_000),
                z(KL, "MEDIEN", null, null, null, null, null, 5, 0, 0, 0, 0, 0, null)));
        f.antwort("mdb_dashboard.groesste(", (s, b) -> {
            List<Object[]> l = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                l.add(z(EV, 40 - i, "VIDEOS_ORD/E" + String.format("%02d", 10 - i), "Folge " + (10 - i) + " der Reihe",
                        "FILM", i % 2 == 0 ? "Original" : "Ohne Stimme", "BFILE", "VIDEOS_ORD/e" + String.format("%02d",
                                10 - i) + "_ord.mp4", 21_000_000 - i * 210_000));
            }
            return l;
        });
        antwort(f, "doppelte(", List.of(
                z(KL, 102, "KLANG/BRANDUNG", "Brandung", "TON", "Original", "BFILE", "MEDIEN/brandung.wav", 6_000_000,
                        "ab".repeat(32), "MEDIEN/brandung.wav"),
                z(KL, 103, "KLANG/BRANDUNG_2", "Brandung, noch einmal", "TON", "Original", "BFILE",
                        "MEDIEN/brandung_kopie.wav", 6_000_000, "ab".repeat(32), "MEDIEN/brandung_kopie.wav")));
        f.antwort("mdb_dashboard.laeufe(", (s, b) -> laeufe());
        f.antwort("mdb_dashboard.laufzeilen(", (s, b) -> laufzeilen(b));
        antwort(f, "zustand", List.of(
                z("SCHEMA", null, 118, 117, null), z("QUELLEN", null, 6, 5, null),
                z("SUCHE", EV, 2, 2, t(26, 9, 40)), z("SUCHE", KL, 2, 1, t(28, 18, 31)),
                z("ABGLEICH", EV, 4, 3, t(26, 9, 4)), z("ABGLEICH", KL, 1, 0, null),
                z("ADRESSEN", EV, 1, 0, t(26, 9, 5)), z("ADRESSEN", KL, 0, 0, null),
                z("EIGENSCHAFTEN", EV, 121, 120, t(25, 6, 30)), z("EIGENSCHAFTEN", KL, 7, 7, t(28, 18, 30)),
                z("PRUEFSUMMEN", EV, 120, 120, null), z("PRUEFSUMMEN", KL, 7, 6, null)));
        antwort(f, "offen(", List.of(
                z("SCHEMA", null, null, "MDB_ALT", "PACKAGE BODY", "UNGUELTIG", 0, 0, 0, null, 8),
                z("QUELLEN", null, null, "VIDEOS_ORADEV", null, "NICHT_ERREICHBAR", 0, 0, 0, "kein Verzeichnisobjekt", 8),
                z("SUCHE", KL, null, "KLANG_SUCHE_CTX", "MEDIEN", "AUSSTEHEND", 2, 0, 0, null, 8),
                z("ABGLEICH", EV, null, "VIDEOS_ORD", null, "BEFUNDE", 3, 1, 2, null, 8),
                z("ABGLEICH", KL, null, "MEDIEN", null, "NIE", 0, 0, 0, null, 8),
                z("ADRESSEN", EV, 1, "VIDEOS_CTX/E01", "Standbild im Netz", "FEHLT", 0, 0, 0,
                        "Die Adresse antwortet mit 404.", 8),
                z("EIGENSCHAFTEN", EV, 1, "VIDEOS_CTX/E01", "Standbild im Netz", "UNGELESEN", 0, 0, 0, null, 8),
                z("PRUEFSUMMEN", KL, 102, "KLANG/BRANDUNG", "Original", "OHNE_SHA", 0, 0, 0, null, 8)));
    }

    /** Neun Läufe, der jüngste zuerst: vom Laden bis zu einem, der nicht zu Ende kam. */
    static List<Object[]> laeufe() {
        List<Object[]> l = new ArrayList<>(List.of(
                z("LADEN", 9, KL, "nach dem Abgleich", t(28, 18, 30), 4_200, "FERTIG", 6, 2, 0, 4, 0, 0, "MEDIADB", 9),
                z("LADEN", 8, KL, null, t(27, 10, 6), null, "LAEUFT", 6, 0, 0, 0, 0, 0, "MEDIADB", 9),
                z("LADEN", 7, KL, null, t(27, 10, 1), 3_100, "FERTIG", 6, 4, 0, 0, 2, 0, "MEDIADB", 9),
                z("EINZELN", 31, EV, "BLOB", t(26, 11, 20), 420, "FERTIG", 1, 1, 0, 0, 0, 0, "MEDIADB", 9),
                z("UMLAGERN", 5, EV, "BFILE", t(26, 11, 0), 2_310, "FERTIG", 5, 4, 0, 0, 1, 0, "MEDIADB", 9),
                z("ABGLEICH", 14, EV, "VIDEOS_ORD", t(26, 9, 4), 8_100, "FERTIG", 33, 3, 1, 27, 2, 0, "MEDIADB", 9),
                z("ABGLEICH", 10, EV, "VIDEOS_ORD", t(25, 21, 0), 61, "FERTIG", 30, 0, 0, 30, 0, 0, "MEDIADB", 9),
                z("LADEN", 2, "F2CHECK", null, t(25, 20, 0), 900, "FERTIG", 3, 3, 0, 0, 0, 0, "MEDIADB", 9),
                z("LADEN", 1, EV, "Probedaten", t(24, 21, 42), 31_400, "FERTIG", 40, 40, 0, 0, 0, 0, "MEDIADB", 9)));
        return l;
    }

    private static List<Object[]> laufzeilen(List<Object> b) throws SQLException {
        String was = String.valueOf(b.get(0));
        long id = ((Number) b.get(1)).longValue();
        if (was.equals("LADEN") && id == 7) {
            return List.of(
                    z("regen.txt", null, null, "FEHLER", "ORA-20911: Die Kopfzeile MEDIUM fehlt.", null, 12, 6),
                    z("wind.txt", null, null, "FEHLER", "ORA-20914: Die Datei wind.wav gibt es in MEDIEN nicht.", null, 9,
                            6),
                    z("brandung.txt", "KLANG/BRANDUNG", 102, "GELADEN", null, 1_204, 310, 6),
                    z("brandung_2.txt", "KLANG/BRANDUNG_2", 103, "GELADEN", null, 1_180, 260, 6),
                    z("moewen.txt", "KLANG/MOEWEN", 104, "GELADEN", null, 980, 240, 6),
                    z("nebelhorn.txt", "KLANG/NEBELHORN", 105, "GELADEN", null, 1_010, 250, 6));
        }
        if (was.equals("ABGLEICH") && id == 10) {
            return List.of();    // ein neuerer Abgleich derselben Quelle hat die Befunde ersetzt
        }
        if (was.equals("LADEN") && id == 2) {
            return List.<Object[]>of(z("f2check_a.txt", "F2CHECK/A", 9001, "GELADEN", null, 400, 90, 1));
        }
        return List.<Object[]>of(z("e01_ord.mp4", "VIDEOS_ORD/E01", 31, was.equals("LADEN") ? "GELADEN" : was.equals(
                "ABGLEICH") ? "FEHLT" : "OK", null, 16_931_000, 80, 1));
    }

    private static void antwort(FakeJdbc f, String funktion, List<Object[]> zeilen) {
        f.antwort("mdb_dashboard." + funktion, (s, b) -> zeilen);
    }

    /** Ein Zeitpunkt im Dezember 2026. */
    static Timestamp t(int tag, int stunde, int minute) {
        return Timestamp.valueOf(java.time.LocalDateTime.of(2026, 12, tag, stunde, minute));
    }

    /** Eine Zeile; ganze Zahlen werden wie bei Oracle zu {@link BigDecimal}. */
    static Object[] z(Object... w) {
        Object[] z = new Object[w.length];
        for (int i = 0; i < w.length; i++) {
            z[i] = w[i] instanceof Integer n ? BigDecimal.valueOf(n) : w[i] instanceof Long n ? BigDecimal.valueOf(n)
                    : w[i];
        }
        return z;
    }
}
