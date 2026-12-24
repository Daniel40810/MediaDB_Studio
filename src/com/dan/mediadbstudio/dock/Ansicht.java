package com.dan.mediadbstudio.dock;

import com.dan.ficons.FIcon;
import javax.swing.JComponent;

/** Eine Ansicht im Dock: eindeutige Kennung, Titel, Inhalt, Glyphe. */
public final class Ansicht {

    private final String kennung;
    private final String titel;
    private final JComponent inhalt;
    private final FIcon glyphe;
    private final boolean schliessbar;

    public Ansicht(String kennung, String titel, JComponent inhalt, FIcon glyphe, boolean schliessbar) {
        if (kennung == null || kennung.isEmpty() || inhalt == null) {
            throw new IllegalArgumentException("Kennung und Inhalt sind Pflicht");
        }
        this.kennung = kennung;
        this.titel = titel == null ? kennung : titel;
        this.inhalt = inhalt;
        this.glyphe = glyphe;
        this.schliessbar = schliessbar;
    }

    public String kennung() {
        return kennung;
    }

    public String titel() {
        return titel;
    }

    public JComponent inhalt() {
        return inhalt;
    }

    public FIcon glyphe() {
        return glyphe;
    }

    public boolean schliessbar() {
        return schliessbar;
    }

    @Override
    public String toString() {
        return kennung;
    }
}
