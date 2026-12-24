package com.dan.mediadbstudio.verbindung;

import java.util.HashMap;
import java.util.Map;

/** Merkt Passwörter nur für den laufenden Programmlauf (ohne DPAPI, Prüfläufe). */
public final class SpeicherTresor implements Tresor {

    private final Map<String, char[]> werte = new HashMap<>();

    @Override
    public boolean dauerhaft() {
        return false;
    }

    @Override
    public synchronized void ablegen(String profil, char[] passwort) {
        werte.put(profil, passwort.clone());
    }

    @Override
    public synchronized char[] holen(String profil) {
        char[] p = werte.get(profil);
        return p == null ? null : p.clone();
    }

    @Override
    public synchronized void entfernen(String profil) {
        werte.remove(profil);
    }
}
