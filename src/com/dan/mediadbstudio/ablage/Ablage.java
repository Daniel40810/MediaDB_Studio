package com.dan.mediadbstudio.ablage;

import java.io.File;

/**
 * Der lokale Ordner des Studios: {@code ~/.mediadbstudio}.
 *
 * <p>Alles Lokale liegt hier, damit das Studio auch ohne laufende Datenbank
 * startet. Mit der System-Property {@code mediadbstudio.home} lässt sich der Ort
 * umlenken (Prüfläufe, zweite Umgebung).</p>
 *
 * <table>
 *   <caption>Dateien</caption>
 *   <tr><td>{@code einstellungen.properties}</td><td>Fenster, Dock, Thema, offene Module</td></tr>
 *   <tr><td>{@code verbindungen.properties}</td><td>Verbindungsprofile ohne Passwörter</td></tr>
 *   <tr><td>{@code tresor.properties}</td><td>gemerkte Passwörter, DPAPI-geschützt: je Profil und, seit 1.0.2, je
 *       Verbindung der Prüfklassen ({@code pruefung:BENUTZER@host:port/dienst})</td></tr>
 *   <tr><td>{@code protokoll/}</td><td>Protokoll je Tag</td></tr>
 *   <tr><td>{@code pruefung.properties}</td><td>Verbindung der Prüfklassen (seit A0)</td></tr>
 *   <tr><td>{@code dateiwahl.properties}</td><td>Ordner je Zweck, Größe und Schalter der Dateiauswahl (seit 1.0.1)</td></tr>
 * </table>
 */
public final class Ablage {

    /** System-Property, die den Ordner umlenkt. */
    public static final String PROP_ORDNER = "mediadbstudio.home";

    private Ablage() {
    }

    /** Der Ordner; wird bei Bedarf angelegt. */
    public static File ordner() {
        String vorgabe = System.getProperty(PROP_ORDNER);
        File d = vorgabe != null && !vorgabe.trim().isEmpty() ? new File(vorgabe.trim())
                : new File(System.getProperty("user.home"), ".mediadbstudio");
        if (!d.isDirectory() && !d.mkdirs() && !d.isDirectory()) {
            throw new IllegalStateException("Ablage nicht anlegbar: " + d);
        }
        return d;
    }

    /** Eine Datei im Ordner. */
    public static File datei(String name) {
        return new File(ordner(), name);
    }

    /** Ein Unterordner; wird bei Bedarf angelegt. */
    public static File unterordner(String name) {
        File d = new File(ordner(), name);
        if (!d.isDirectory() && !d.mkdirs() && !d.isDirectory()) {
            throw new IllegalStateException("Ordner nicht anlegbar: " + d);
        }
        return d;
    }
}
