package com.dan.mediadbstudio.verbindung;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ein gespeichertes Verbindungsprofil (nach {@code ConnectionProfile} aus
 * Oracle_Developer). Das Passwort gehört nicht dazu; es liegt, wenn gewünscht,
 * im {@link Tresor}. Eine Anmelderolle (SYSDBA) gibt es bewusst nicht:
 * das Studio meldet sich nur als MEDIADB an.
 */
public final class Profil {

    /** Farbmarken zur Auswahl: Türkis, Weinrot, Messing, Blau, Grün, Violett. */
    public static final String[] FARBEN = {"#00B5AD", "#8B0024", "#C9A227", "#3B82C4", "#4CC38A", "#9B6BD3"};

    private static final Pattern URL_DIENST = Pattern.compile("jdbc:oracle:thin:@//([^:/]+):(\\d+)/(.+)");
    private static final Pattern URL_SID = Pattern.compile("jdbc:oracle:thin:@([^:/]+):(\\d+):(.+)");

    private final String kennung;
    private String name = "";
    private String host = "localhost";
    private int port = 1521;
    private String dienst = "";
    private boolean sid;
    private String benutzer = "";
    private String farbe = FARBEN[0];
    private boolean passwortMerken;

    public Profil() {
        this(UUID.randomUUID().toString());
    }

    public Profil(String kennung) {
        if (kennung == null || kennung.isEmpty()) {
            throw new IllegalArgumentException("Kennung fehlt");
        }
        this.kennung = kennung;
    }

    /** Das Profil, das das Studio beim ersten Start vorschlägt. */
    public static Profil vorschlag() {
        Profil p = new Profil();
        p.name = "MediaDB";
        p.host = "localhost";
        p.port = 1521;
        p.dienst = "PDBORCL";
        p.benutzer = "MEDIADB";
        return p;
    }

    /**
     * Übernimmt Host, Port und Dienst aus einer Thin-URL
     * ({@code jdbc:oracle:thin:@//host:port/dienst} oder {@code @host:port:sid}).
     *
     * @return {@code true}, wenn die URL gelesen werden konnte
     */
    public boolean ausUrl(String url) {
        if (url == null) {
            return false;
        }
        Matcher m = URL_DIENST.matcher(url.trim());
        boolean alsSid = false;
        if (!m.matches()) {
            m = URL_SID.matcher(url.trim());
            alsSid = true;
            if (!m.matches()) {
                return false;
            }
        }
        host = m.group(1);
        port = Integer.parseInt(m.group(2));
        dienst = m.group(3);
        sid = alsSid;
        return true;
    }

    public Profil kopie() {
        Profil c = new Profil(kennung);
        c.name = name;
        c.host = host;
        c.port = port;
        c.dienst = dienst;
        c.sid = sid;
        c.benutzer = benutzer;
        c.farbe = farbe;
        c.passwortMerken = passwortMerken;
        return c;
    }

    /** Thin-URL: Dienst als {@code @//host:port/dienst}, SID als {@code @host:port:sid}. */
    public String url() {
        return sid ? "jdbc:oracle:thin:@" + host + ":" + port + ":" + dienst
                : "jdbc:oracle:thin:@//" + host + ":" + port + "/" + dienst;
    }

    /** Kurzform für Statuszeile und Protokoll, z. B. {@code MEDIADB@PDBORCL}. */
    public String kurz() {
        return benutzer.toUpperCase(Locale.ROOT) + "@" + dienst.toUpperCase(Locale.ROOT);
    }

    /** Was am Profil fehlt, oder {@code null}, wenn es vollständig ist. */
    public String pruefen() {
        if (leer(name)) {
            return "Name fehlt";
        }
        if (leer(host)) {
            return "Host fehlt";
        }
        if (port < 1 || port > 65535) {
            return "Port muss zwischen 1 und 65535 liegen";
        }
        if (leer(dienst)) {
            return sid ? "SID fehlt" : "Dienst fehlt";
        }
        if (leer(benutzer)) {
            return "Benutzer fehlt";
        }
        if (benutzer.toLowerCase(Locale.ROOT).contains(" as sys")) {
            return "Das Studio meldet sich ohne SYSDBA an";
        }
        return null;
    }

    private static boolean leer(String s) {
        return s == null || s.trim().isEmpty();
    }

    public String kennung() {
        return kennung;
    }

    public String name() {
        return name;
    }

    public Profil name(String n) {
        name = n == null ? "" : n.trim();
        return this;
    }

    public String host() {
        return host;
    }

    public Profil host(String h) {
        host = h == null ? "" : h.trim();
        return this;
    }

    public int port() {
        return port;
    }

    public Profil port(int p) {
        port = p;
        return this;
    }

    public String dienst() {
        return dienst;
    }

    public Profil dienst(String d) {
        dienst = d == null ? "" : d.trim();
        return this;
    }

    public boolean sid() {
        return sid;
    }

    public Profil sid(boolean s) {
        sid = s;
        return this;
    }

    public String benutzer() {
        return benutzer;
    }

    public Profil benutzer(String b) {
        benutzer = b == null ? "" : b.trim();
        return this;
    }

    public String farbe() {
        return farbe;
    }

    public Profil farbe(String f) {
        farbe = f == null || f.isEmpty() ? FARBEN[0] : f;
        return this;
    }

    public boolean passwortMerken() {
        return passwortMerken;
    }

    public Profil passwortMerken(boolean m) {
        passwortMerken = m;
        return this;
    }

    @Override
    public String toString() {
        return name;
    }
}
