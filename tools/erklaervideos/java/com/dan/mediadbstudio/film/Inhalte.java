package com.dan.mediadbstudio.film;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Der Inhalt der Fassungen beim Dreh: Der Mitschnitt nennt nur Quelle und Dateiname, die Dateien selbst liegen in den
 * Projekten nebenan ({@code docs/videos}) und unter {@code medien/standbilder}.
 */
final class Inhalte implements Abspieler.Inhalte {

    private static final Map<String, String> ORDNER = Map.of("VIDEOS_CTX", "CTX_Studio", "VIDEOS_GEOTIFF", "GeoTiffReader", "VIDEOS_ORADEV", "Oracle_Developer",
            "VIDEOS_ORD", "ORD_Studio");

    private Abspieler.Inhalte sonst = (tabelle, fassungId) -> null;
    /** Je Fassung die Datei. */
    private final Map<Long, File> dateien = new HashMap<>();

    /** Liest aus der Liste der Fassungen (Blatt „Umlagern“), welche Fassung welche Datei ist. */
    @SuppressWarnings("unchecked")
    Inhalte(Abspieler datenbank) {
        File neben = new File(System.getProperty("film.nachbarn", ".."));
        for (Object o : (List<Object>) datenbank.antwort("SELECT f.fassung_id, f.medium_id, m.kennung, m.titel, f.bezeichnung", null).get("zeilen")) {
            List<Object> z = (List<Object>) o;
            String name = (String) (z.get(8) != null ? z.get(8) : z.get(10));
            String kennung = (String) z.get(2);
            if (name == null) {
                continue;
            }
            String ordner = ORDNER.get(kennung.contains("/") ? kennung.substring(0, kennung.indexOf('/')) : kennung);
            dateien.put(Ergebnis.zahl(z.get(0)).longValue(), name.endsWith(".jpg") ? new File("medien/standbilder", name) : new File(neben, ordner + "/docs/videos/" + name));
        }
    }

    /** Wird zuerst gefragt: Inhalte, die erst im Film entstehen. */
    void ergaenze(Abspieler.Inhalte quelle) {
        Abspieler.Inhalte davor = sonst;
        sonst = (tabelle, fassungId) -> {
            byte[] b = davor.von(tabelle, fassungId);
            return b != null ? b : quelle.von(tabelle, fassungId);
        };
    }

    File datei(long fassungId) {
        return dateien.get(fassungId);
    }

    @Override
    public byte[] von(String tabelle, long fassungId) throws IOException {
        byte[] b = sonst.von(tabelle, fassungId);
        if (b != null) {
            return b;
        }
        File f = dateien.get(fassungId);
        return f == null || !f.isFile() ? null : Files.readAllBytes(f.toPath());
    }
}
