package com.dan.mediadbstudio;

import com.dan.mediadbstudio.verbindung.PasswortAbfrage;
import com.dan.mediadbstudio.verbindung.Profil;
import com.dan.mediadbstudio.verbindung.Sitzung;
import com.dan.mediadbstudio.verbindung.Verbindungen;
import com.dan.steuerhaus.thema.Thema;
import java.awt.GraphicsEnvironment;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Arrays;
import java.util.Properties;
import javax.swing.SwingUtilities;

/**
 * Die Verbindung einer Prüfklasse über den Code des Studios: eine {@link Sitzung} wie im Studio und daneben eine
 * schlichte JDBC-Verbindung zum Vergleichen. Adresse und Benutzer kommen aus
 * {@code ~/.mediadbstudio/pruefung.properties} oder {@code -Dmediadb.url=…}/{@code -Dmediadb.benutzer=…}; das Passwort
 * fragt der Passwort-Dialog des Studios, gemerkt wird es hier nicht.
 */
final class Studioverbindung implements AutoCloseable {

    static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";

    Connection ref;
    Verbindungen verbindungen;
    Sitzung s;

    private Studioverbindung() {
    }

    /** @return die Verbindung oder {@code null}, wenn die Passwortabfrage abgebrochen wurde */
    static Studioverbindung oeffnen(Pruefer p, String titel) throws Exception {
        File datei = new File(new File(System.getProperty("user.home"), ".mediadbstudio"), "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("mediadb.url", gemerkt.getProperty("mediadb.url", URL_VORGABE));
        String benutzer = System.getProperty("mediadb.benutzer", gemerkt.getProperty("mediadb.benutzer", "MEDIADB"));
        Profil profil = Profil.vorschlag().name(titel).benutzer(benutzer);
        if (!profil.ausUrl(url)) {
            throw new IOException("URL nicht lesbar: " + url);
        }
        String problem = profil.pruefen();
        if (problem != null) {
            throw new IllegalStateException(problem);
        }
        char[] pw;
        if (!GraphicsEnvironment.isHeadless()) {
            char[][] aus = new char[1][];
            SwingUtilities.invokeAndWait(() -> {
                Thema.NAUTIK.anwenden();
                aus[0] = PasswortAbfrage.fragen(null, profil);
            });
            pw = aus[0];
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                throw new IllegalStateException("weder Bildschirm noch Konsole für die Passwortabfrage");
            }
            pw = konsole.readPassword("Passwort für %s an %s: ", benutzer, url);
        }
        if (pw == null) {
            return null;
        }
        Studioverbindung v = new Studioverbindung();
        try {
            Properties props = new Properties();
            props.setProperty("user", benutzer);
            props.setProperty("password", new String(pw));
            v.ref = DriverManager.getConnection(profil.url(), props);
            props.remove("password");
            v.ref.setAutoCommit(false);
            v.verbindungen = new Verbindungen();
            v.s = v.verbindungen.oeffnen(profil, pw);
        } finally {
            Arrays.fill(pw, '\0');
        }
        p.info("verbunden: " + v.s.beschreibung() + " (Studio-Sitzung und Vergleichsverbindung)");
        return v;
    }

    @Override
    public void close() {
        try {
            if (verbindungen != null) {
                verbindungen.schliessen();
            }
            if (ref != null) {
                ref.rollback();
                ref.close();
            }
        } catch (Exception ignoriert) {
            // die Verbindung ist ohnehin weg
        }
    }
}
