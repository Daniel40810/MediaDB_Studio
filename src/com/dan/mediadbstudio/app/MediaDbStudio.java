package com.dan.mediadbstudio.app;

import com.dan.mediadbstudio.ablage.Einstellungen;
import com.dan.mediadbstudio.protokoll.Protokoll;
import com.dan.mediadbstudio.verbindung.DpapiTresor;
import com.dan.mediadbstudio.verbindung.ProfilAblage;
import com.dan.mediadbstudio.verbindung.SpeicherTresor;
import com.dan.mediadbstudio.verbindung.Tresor;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import java.io.IOException;
import javax.swing.SwingUtilities;

/**
 * Einstiegspunkt von MediaDB_Studio.
 *
 * <p>Stufe A1: Hülle mit Modulleiste, Dock, Befehlen und Themen, Verbindung als
 * MEDIADB mit Profilen und Protokoll, Startübersicht mit Umgebungscheck. Das
 * Studio startet auch ohne Datenbank.</p>
 */
public final class MediaDbStudio {

    private MediaDbStudio() {
    }

    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            Protokoll.fehler("Unerwarteter Fehler in " + t.getName(), e);
            e.printStackTrace();
        });
        SwingUtilities.invokeLater(() -> {
            Einstellungen einstellungen = new Einstellungen();
            ProfilAblage ablage = new ProfilAblage();
            try {
                ablage.ersterStart();
            } catch (IOException x) {
                Protokoll.warnung("Erstes Profil nicht angelegt: " + Protokoll.kurz(x));
            }
            Tresor tresor = DpapiTresor.moeglich() ? new DpapiTresor() : new SpeicherTresor();
            Hauptfenster fenster = new Hauptfenster(einstellungen, ablage, tresor, new Verbindungen());
            fenster.zeigen();
        });
    }
}
