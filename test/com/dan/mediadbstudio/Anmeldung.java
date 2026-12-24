package com.dan.mediadbstudio;

import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.Console;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

/**
 * Fragt für die Prüfklassen Verbindung, Benutzer und Passwort und verbindet.
 *
 * <p>Verbindung und Benutzer merkt sie sich in {@code ~/.mediadbstudio/pruefung.properties}
 * unter {@code <schluessel>.url} und {@code <schluessel>.benutzer}, das Passwort nie.
 * Vorgaben lassen sich mit {@code -Dmediadb.url=…} und {@code -Dmediadb.benutzer=…} setzen.</p>
 */
final class Anmeldung {

    static final String URL_VORGABE = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";

    private Anmeldung() {
    }

    /**
     * @param titel           Titel des Dialogs
     * @param schluessel      Vorsilbe der gemerkten Werte, z. B. {@code mediadb}
     * @param benutzerVorgabe Benutzer, solange keiner gemerkt ist
     * @param hinweis         Text unter den Feldern (HTML erlaubt) oder {@code null}
     * @return die Verbindung oder {@code null}, wenn abgebrochen wurde
     */
    static Connection verbinden(Pruefer p, String titel, String schluessel, String benutzerVorgabe, String hinweis)
            throws SQLException, IOException {
        File ablage = new File(System.getProperty("user.home"), ".mediadbstudio");
        File datei = new File(ablage, "pruefung.properties");
        Properties gemerkt = new Properties();
        if (datei.isFile()) {
            try (InputStream in = new FileInputStream(datei)) {
                gemerkt.load(in);
            }
        }
        String url = System.getProperty("mediadb.url", gemerkt.getProperty(schluessel + ".url", URL_VORGABE));
        String benutzer = System.getProperty("mediadb.benutzer",
                gemerkt.getProperty(schluessel + ".benutzer", benutzerVorgabe));
        char[] passwort;

        if (!GraphicsEnvironment.isHeadless()) {
            JTextField feldUrl = new JTextField(url, 34);
            JTextField feldBenutzer = new JTextField(benutzer, 34);
            JPasswordField feldPasswort = new JPasswordField(34);
            JPanel panel = new JPanel(new GridBagLayout());
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new Insets(4, 4, 4, 4);
            g.anchor = GridBagConstraints.WEST;
            String[] namen = {"Verbindung", "Benutzer", "Passwort"};
            JComponent[] felder = {feldUrl, feldBenutzer, feldPasswort};
            for (int i = 0; i < 3; i++) {
                g.gridx = 0;
                g.gridy = i;
                panel.add(new JLabel(namen[i]), g);
                g.gridx = 1;
                panel.add(felder[i], g);
            }
            if (hinweis != null) {
                g.gridx = 0;
                g.gridy = 3;
                g.gridwidth = 2;
                panel.add(new JLabel("<html>" + hinweis + "</html>"), g);
            }
            feldPasswort.addAncestorListener(new javax.swing.event.AncestorListener() {
                @Override
                public void ancestorAdded(javax.swing.event.AncestorEvent e) {
                    feldPasswort.requestFocusInWindow();
                }

                @Override
                public void ancestorRemoved(javax.swing.event.AncestorEvent e) {
                }

                @Override
                public void ancestorMoved(javax.swing.event.AncestorEvent e) {
                }
            });
            int wahl = JOptionPane.showConfirmDialog(null, panel, titel, JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE);
            if (wahl != JOptionPane.OK_OPTION) {
                return null;
            }
            url = feldUrl.getText().trim();
            benutzer = feldBenutzer.getText().trim();
            passwort = feldPasswort.getPassword();
        } else {
            Console konsole = System.console();
            if (konsole == null) {
                p.info("keine Oberfläche und keine Konsole – das Passwort lässt sich nicht erfragen");
                return null;
            }
            passwort = konsole.readPassword("Passwort für %s @ %s: ", benutzer, url);
            if (passwort == null) {
                return null;
            }
        }

        Properties props = new Properties();
        props.setProperty("user", benutzer);
        props.setProperty("password", new String(passwort));
        Arrays.fill(passwort, '\0');
        Connection verbindung;
        try {
            verbindung = DriverManager.getConnection(url, props);
        } finally {
            props.remove("password");
        }
        p.info("verbunden: " + benutzer + " @ " + url);

        gemerkt.setProperty(schluessel + ".url", url);
        gemerkt.setProperty(schluessel + ".benutzer", benutzer);
        if (ablage.isDirectory() || ablage.mkdirs()) {
            try (OutputStream aus = new FileOutputStream(datei)) {
                gemerkt.store(aus, "MediaDB_Studio - Vorgaben der Pruefklassen (kein Passwort)");
            }
        }
        return verbindung;
    }
}
