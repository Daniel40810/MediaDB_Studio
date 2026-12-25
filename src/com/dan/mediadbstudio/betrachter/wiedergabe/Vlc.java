package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.start.Umgebungscheck;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import uk.co.caprica.vlcj.factory.MediaPlayerFactory;
import uk.co.caprica.vlcj.factory.discovery.NativeDiscovery;

/**
 * Der Zugang zu VLC (Entscheidung 13 zu Stufe D): Das Studio bringt VLC nicht mit, es nutzt das installierte –
 * gefunden über vlcj, und wenn {@code -Dmediadbstudio.vlc=…} oder der Umgebungscheck einen Ordner nennt, dort zuerst.
 * Eine {@link MediaPlayerFactory} für das ganze Studio; sie entsteht beim ersten Film und wird beim Beenden
 * freigegeben.
 *
 * <p>Schalter für Prüfklassen und zur Fehlersuche: {@code -Dmediadbstudio.vlc.ton=aus} spielt ohne Tonausgabe,
 * {@code -Dmediadbstudio.vlc.args=…} gibt weitere Optionen an VLC (durch Leerzeichen getrennt, etwa
 * {@code --avcodec-hw=none}).</p>
 */
public final class Vlc {

    /** System-Property: {@code aus} spielt ohne Tonausgabe (stumme Prüfläufe, Rechner ohne Tongerät). */
    public static final String PROP_TON = "mediadbstudio.vlc.ton";
    /** System-Property: weitere Optionen für VLC. */
    public static final String PROP_ARGS = "mediadbstudio.vlc.args";
    /**
     * System-Property: womit VLC den Inhalt zerlegt. Ohne Angabe nimmt das Studio für Ströme aus der Datenbank und für
     * Adressen einzelner Mediendateien den Zerleger {@code avformat} (siehe {@link #optionen}); {@code vlc} überlässt
     * VLC die Wahl, jeder andere Wert nennt den Zerleger.
     */
    public static final String PROP_DEMUX = "mediadbstudio.vlc.demux";
    /** Endungen einzelner Mediendateien: Adressen mit einer solchen Endung behandelt das Studio wie einen Strom. */
    private static final Set<String> DATEIEN = Set.of("mp4", "m4v", "mov", "m4a", "3gp", "avi", "mkv", "webm", "ts",
            "mts", "m2ts", "wmv", "wma", "asf", "ogg", "oga", "ogv", "mp3", "wav", "flac", "aac");
    /** System-Property: {@code aus} schaltet die Wiedergabe im Studio ab – Film und Ton gehen dann nur extern. */
    public static final String PROP_WIEDERGABE = "mediadbstudio.wiedergabe";

    /**
     * Ob VLC zu gebrauchen ist.
     *
     * @param version z. B. {@code 3.0.20 Vetinari}; {@code null}, wenn VLC nicht bereit ist
     * @param ort     woher die Bibliothek geladen wurde, soweit bekannt
     * @param hinweis warum VLC nicht bereit ist; {@code null}, wenn es bereit ist
     */
    public record Stand(boolean bereit, String version, String ort, String hinweis) {
    }

    private static MediaPlayerFactory fabrik;
    private static Stand stand;
    private static int zaehler;
    private static final Set<VlcAbspieler> OFFEN = ConcurrentHashMap.newKeySet();

    private Vlc() {
    }

    /** Sucht VLC und richtet es ein – beim ersten Aufruf; nicht auf dem EDT rufen, das kann einen Augenblick dauern. */
    public static synchronized Stand stand() {
        if (stand != null) {
            return stand;
        }
        if ("aus".equalsIgnoreCase(System.getProperty(PROP_WIEDERGABE, ""))) {
            stand = new Stand(false, null, null, "die Wiedergabe ist abgeschaltet (-D" + PROP_WIEDERGABE + "=aus)");
            return stand;
        }
        try {
            File ordner = Umgebungscheck.lokal().vlc();
            if (ordner != null && System.getProperty("jna.library.path") == null) {
                System.setProperty("jna.library.path", ordner.getAbsolutePath());
            }
            List<String> args = new ArrayList<>(List.of("--intf=dummy", "--quiet", "--no-video-title-show", "--no-osd",
                    "--no-snapshot-preview", "--no-metadata-network-access", "--no-sub-autodetect-file"));
            if ("aus".equalsIgnoreCase(System.getProperty(PROP_TON, ""))) {
                args.add("--aout=adummy");
            }
            for (String a : System.getProperty(PROP_ARGS, "").trim().split("\\s+")) {
                if (!a.isEmpty()) {
                    args.add(a);
                }
            }
            NativeDiscovery suche = new NativeDiscovery();
            fabrik = new MediaPlayerFactory(suche, args);
            String ort = suche.discoveredPath();
            stand = new Stand(true, fabrik.application().version(), ort != null ? ort : fabrik.nativeLibraryPath(), null);
            Protokoll.info("VLC " + stand.version() + (stand.ort() == null ? "" : " aus " + stand.ort()));
        } catch (Throwable x) {
            // VLC fehlt, hat die falsche Bitzahl, oder vlcj liegt nicht im Klassenpfad
            fabrik = null;
            String m = x.getMessage() == null ? x.getClass().getSimpleName() : x.getMessage().lines().findFirst().orElse("");
            stand = new Stand(false, null, null, x instanceof NoClassDefFoundError
                    ? "vlcj liegt nicht im Klassenpfad (" + m + ") – siehe README" : "VLC nicht gefunden oder nicht zu laden: "
                    + m);
            Protokoll.warnung("Wiedergabe nicht möglich – " + stand.hinweis());
        }
        return stand;
    }

    /** Ein neuer Abspieler; {@code null}, wenn VLC nicht bereit ist. Nicht auf dem EDT rufen. */
    public static synchronized Abspieler neu() {
        if (!stand().bereit()) {
            return null;
        }
        VlcAbspieler a = new VlcAbspieler(fabrik, ++zaehler);
        OFFEN.add(a);
        return a;
    }

    /**
     * Die Optionen, mit denen VLC ein Medium öffnet.
     *
     * <p>Ein Strom aus der Datenbank lässt sich an jeder Stelle lesen, aber VLC stuft ihn – wie jede Quelle im Netz –
     * als „langsam im Springen“ ein. Mit dieser Einstufung melden VLCs eigene Zerleger bei manchen Dateien keine
     * brauchbare Zeit: bei MP4 mit nur einer Spur (Film ohne Ton, M4A) bleibt sie stehen, bei AVI läuft sie voraus,
     * bei MPEG-TS fehlt die Dauer. Der Zerleger {@code avformat} hat das Problem nicht (gemessen mit VLC 3.0.20 an
     * 15 Formaten, siehe docs/pruefung/D2.md). Darum nennt das Studio ihn zuerst; fehlt er, nimmt VLC den eigenen.</p>
     */
    static String[] optionen(Medienquelle q) {
        String wahl = System.getProperty(PROP_DEMUX, "").trim();
        if ("vlc".equalsIgnoreCase(wahl)) {
            return new String[0];
        }
        if (!wahl.isEmpty()) {
            return new String[] {":demux=" + wahl};
        }
        if (q instanceof Medienquelle.Adresse a) {
            // Wiedergabelisten und Sendungen im Netz (HLS, DASH) kennt nur VLC selbst
            String pfad = a.url();
            int ende = pfad.indexOf('?');
            pfad = ende < 0 ? pfad : pfad.substring(0, ende);
            int punkt = pfad.lastIndexOf('.');
            if (punkt < 0 || !DATEIEN.contains(pfad.substring(punkt + 1).toLowerCase(java.util.Locale.ROOT))) {
                return new String[0];
            }
        }
        return new String[] {":demux=avformat,any"};
    }

    /** Wie viele Abspieler noch nicht freigegeben sind. */
    public static int offen() {
        return OFFEN.size();
    }

    static void abgemeldet(VlcAbspieler a) {
        OFFEN.remove(a);
    }

    /**
     * Gibt VLC frei – beim Beenden des Studios. Abspieler, die noch offen sind, schließt der Aufruf und wartet kurz,
     * bis sie freigegeben sind (und mit ihnen ihre Verbindungen zur Datenbank).
     */
    public static synchronized void beenden() {
        long bis = System.currentTimeMillis() + 3_000;
        for (VlcAbspieler a : new ArrayList<>(OFFEN)) {
            a.schliessen();
        }
        for (VlcAbspieler a : new ArrayList<>(OFFEN)) {
            a.warteAufEnde(Math.max(1, bis - System.currentTimeMillis()));
        }
        OFFEN.clear();
        MediaPlayerFactory f = fabrik;
        fabrik = null;
        stand = null;
        if (f != null) {
            try {
                f.release();
            } catch (RuntimeException | Error x) {
                // beim Beenden ohne Belang
            }
        }
    }
}
