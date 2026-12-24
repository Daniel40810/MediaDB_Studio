package com.dan.mediadbstudio.verbindung;

import java.io.File;
import java.sql.SQLException;
import java.util.Locale;

/**
 * Gemerkte Passwörter für Verbindungen ohne eigenes Profil (seit 1.0.2) – die Prüfklassen, die bis 1.0.1 bei jedem
 * Lauf nach dem Passwort fragten. Dahinter steht derselbe {@link Tresor} wie hinter den Profilen des Studios: unter
 * Windows die DPAPI, also verschlüsselt und an das Windows-Konto auf diesem Rechner gebunden. Im Klartext liegt ein
 * Passwort nirgends.
 *
 * <p>Gesucht wird in zwei Schritten: erst unter dem Schlüssel der Verbindung ({@link #schluessel(Profil)}), dann bei
 * einem Profil des Studios mit derselben Verbindung und demselben Benutzer, das sein Passwort merkt. Wer das
 * Passwort im Studio gemerkt hat, wird also auch von den Prüfklassen nicht mehr gefragt.</p>
 */
public final class Passwortspeicher {

    /** Woher ein gemerktes Passwort stammt. */
    public enum Herkunft {
        /** unter dem Schlüssel der Verbindung, von einer Prüfklasse gemerkt */
        VERBINDUNG,
        /** bei einem Profil des Studios gemerkt */
        PROFIL
    }

    /** Ein gemerktes Passwort mit seiner Herkunft. */
    public record Fund(char[] passwort, Herkunft herkunft, String profilName) {
    }

    private final Tresor tresor;
    private final ProfilAblage profile;

    /**
     * @param profile die Profile des Studios oder {@code null}, wenn nur unter dem Schlüssel gesucht wird
     */
    public Passwortspeicher(Tresor tresor, ProfilAblage profile) {
        if (tresor == null) {
            throw new IllegalArgumentException("Tresor fehlt");
        }
        this.tresor = tresor;
        this.profile = profile;
    }

    /**
     * Der Speicher im Ordner {@code ~/.mediadbstudio} des Anwenders – auch dann, wenn ein Prüflauf die Ablage des Studios
     * umgelenkt hat. Ohne DPAPI (nicht unter Windows) gibt es keinen: {@code null}.
     */
    public static Passwortspeicher desAnwenders() {
        if (!DpapiTresor.moeglich()) {
            return null;
        }
        File ordner = new File(System.getProperty("user.home"), ".mediadbstudio");
        return new Passwortspeicher(new DpapiTresor(new File(ordner, "tresor.properties")), new ProfilAblage(new File(
                ordner, "verbindungen.properties")));
    }

    /** Überdauern die Passwörter den Programmlauf? */
    public boolean dauerhaft() {
        return tresor.dauerhaft();
    }

    /**
     * Der Schlüssel einer Verbindung im Tresor: {@code pruefung:BENUTZER@host:port/dienst}. Groß und klein zählen
     * nicht, der Name des Profils auch nicht.
     */
    public static String schluessel(Profil p) {
        String ziel = p.host().toLowerCase(Locale.ROOT) + ":" + p.port() + (p.sid() ? ":" : "/") + p.dienst().toLowerCase(
                Locale.ROOT);
        return "pruefung:" + p.benutzer().toUpperCase(Locale.ROOT) + "@" + ziel;
    }

    /** Das gemerkte Passwort zu dieser Verbindung oder {@code null}. */
    public Fund holen(Profil p) throws Exception {
        char[] pw = tresor.holen(schluessel(p));
        if (pw != null) {
            return new Fund(pw, Herkunft.VERBINDUNG, null);
        }
        if (profile != null) {
            for (Profil q : profile.liste()) {
                if (q.passwortMerken() && schluessel(q).equals(schluessel(p))) {
                    pw = tresor.holen(q.kennung());
                    if (pw != null) {
                        return new Fund(pw, Herkunft.PROFIL, q.name());
                    }
                }
            }
        }
        return null;
    }

    /** Merkt das Passwort unter dem Schlüssel der Verbindung. */
    public void merken(Profil p, char[] passwort) throws Exception {
        tresor.ablegen(schluessel(p), passwort);
    }

    /** Vergisst, was unter dem Schlüssel der Verbindung gemerkt ist; die Profile des Studios bleiben, wie sie sind. */
    public void vergessen(Profil p) throws Exception {
        tresor.entfernen(schluessel(p));
    }

    /** Hat die Datenbank Benutzer oder Passwort abgelehnt (ORA-01017)? Dann hilft kein zweiter Versuch mit demselben. */
    public static boolean abgelehnt(Throwable x) {
        for (Throwable t = x; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SQLException s && s.getErrorCode() == 1017) {
                return true;
            }
            if (t.getMessage() != null && t.getMessage().contains("ORA-01017")) {
                return true;
            }
        }
        return false;
    }
}
