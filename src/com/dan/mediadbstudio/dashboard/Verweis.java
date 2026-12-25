package com.dan.mediadbstudio.dashboard;

import com.dan.mediadbstudio.oberflaeche.Look;
import java.awt.Cursor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Ein schmaler Verweis statt eines Knopfs: führt zu dem Modul oder der Ansicht, die weiterhilft. */
final class Verweis extends Textzeile {

    private static final long serialVersionUID = 1L;
    private transient Runnable aktion = () -> { };

    Verweis(String text) {
        super(text);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                klicken();
            }
        });
        faerben();
    }

    void beiKlick(Runnable r) {
        aktion = r == null ? () -> { } : r;
    }

    void faerben() {
        zeichnen(12.5f, false, isEnabled() ? Look.primaer() : Look.leise());
    }

    void klicken() {
        if (isEnabled()) {
            aktion.run();
        }
    }
}
