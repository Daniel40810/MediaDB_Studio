package com.dan.mediadbstudio.verbindung;

/** Ablage für gemerkte Passwörter, je Profil-Kennung. */
public interface Tresor {

    /** {@code true}, wenn Passwörter den Programmlauf überdauern. */
    boolean dauerhaft();

    void ablegen(String profil, char[] passwort) throws Exception;

    /** Gemerktes Passwort oder {@code null}. */
    char[] holen(String profil) throws Exception;

    void entfernen(String profil) throws Exception;
}
