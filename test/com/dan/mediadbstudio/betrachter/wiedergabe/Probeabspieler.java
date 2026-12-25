package com.dan.mediadbstudio.betrachter.wiedergabe;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/**
 * Der Abspieler der Prüfklassen ohne VLC (Entscheidung 13 zu Stufe D): Er hält sich an die Schnittstelle, spielt
 * aber nichts – die Zeit stellt die Prüfung mit {@link #vor(long)} weiter. Aus einem {@link Datenstrom} liest er
 * dabei so, wie ein Abspieler es täte: beim Start den Anfang, beim Weiterlaufen der Reihe nach, nach einem Sprung
 * an der neuen Stelle.
 */
public final class Probeabspieler implements Abspieler {

    private final long dauerVoll;
    private final Dimension bild;
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private final List<String> befehle = Collections.synchronizedList(new ArrayList<>());
    private volatile Zustand zustand = Zustand.LEER;
    private volatile Medienquelle quelle;
    private volatile long zeit;
    private volatile long dauer = -1;
    private volatile float tempo = 1f;
    private volatile int lautstaerke = 80;
    private volatile boolean stumm;
    private volatile boolean gestartet;
    private volatile boolean geschlossen;
    private volatile long bilder;
    private volatile long gelesen;
    private volatile String lesefehler;

    /**
     * @param dauerMs wie lang das Medium ist; bekannt wird es erst mit dem Start
     * @param bild    die Größe des Bildes; {@code null} für Ton
     */
    public Probeabspieler(long dauerMs, Dimension bild) {
        this.dauerVoll = dauerMs;
        this.bild = bild;
    }

    // ------------------------------------------------------------------ für die Prüfung

    /** Lässt die Zeit laufen, wenn gespielt wird: so viele Millisekunden mal Tempo; am Ende ist Schluss. */
    public void vor(long ms) {
        if (zustand != Zustand.SPIELT) {
            return;
        }
        long neu = zeit + Math.round(ms * (double) tempo);
        lies(zeit, Math.min(neu, dauerVoll));
        bilder += bild == null ? 0 : Math.max(1, ms / 40);
        if (neu >= dauerVoll) {
            zeit = dauerVoll;
            setze(Zustand.ENDE);
        } else {
            zeit = neu;
        }
        for (Beobachter b : beobachter) {
            b.bild();
        }
    }

    /** Lässt die Wiedergabe scheitern, wie VLC es bei einem Medium täte, das es nicht lesen kann. */
    public void scheitere(String text) {
        zustand = Zustand.FEHLER;
        aufEdt(() -> {
            melde(b -> b.zustand(Zustand.FEHLER));
            melde(b -> b.fehler(text));
        });
    }

    public Medienquelle quelle() {
        return quelle;
    }

    public boolean geschlossen() {
        return geschlossen;
    }

    /** Was die Ansicht vom Abspieler wollte, in der Reihenfolge der Aufrufe. */
    public List<String> befehle() {
        synchronized (befehle) {
            return new ArrayList<>(befehle);
        }
    }

    public void vergessen() {
        befehle.clear();
    }

    /** Wie viele Bytes der Abspieler aus dem Strom gelesen hat. */
    public long gelesen() {
        return gelesen;
    }

    public String lesefehler() {
        return lesefehler;
    }

    /** Liest den Teil des Stroms, der zu dieser Spanne der Zeit gehört – mindestens 64 KB, in Stücken wie VLC. */
    private void lies(long vonMs, long bisMs) {
        if (!(quelle instanceof Medienquelle.Strom s) || dauerVoll <= 0) {
            return;
        }
        long n = s.strom().laenge();
        long von = Math.min(n, n * vonMs / dauerVoll);
        long bis = Math.min(n, Math.max(von + 65_536, n * bisMs / dauerVoll));
        byte[] puffer = new byte[16_384];
        try {
            while (von < bis) {
                int k = s.strom().lies(von, puffer, (int) Math.min(puffer.length, bis - von));
                if (k <= 0) {
                    break;
                }
                von += k;
                gelesen += k;
            }
        } catch (IOException x) {
            lesefehler = x.getMessage();
            scheitere(String.valueOf(x.getMessage()));
        }
    }

    private void setze(Zustand z) {
        if (zustand != z) {
            zustand = z;
            aufEdt(() -> melde(b -> b.zustand(z)));
        }
    }

    private void melde(Consumer<Beobachter> was) {
        for (Beobachter b : beobachter) {
            was.accept(b);
        }
    }

    private static void aufEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(r);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            } catch (InvocationTargetException x) {
                throw new IllegalStateException(x.getCause());
            }
        }
    }

    // ------------------------------------------------------------------ Abspieler

    @Override
    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    @Override
    public void lade(Medienquelle q) {
        befehle.add("lade " + (q instanceof Medienquelle.Adresse a ? a.url() : "Strom " + ((Medienquelle.Strom) q).name()));
        quelle = q;
        zeit = 0;
        dauer = -1;
        gestartet = false;
        setze(Zustand.BEREIT);
    }

    @Override
    public void spielen() {
        befehle.add("spielen");
        spielenOhneEintrag();
    }

    private void spielenOhneEintrag() {
        Zustand z = zustand;
        if (z == Zustand.LEER || z == Zustand.FEHLER) {
            return;
        }
        if (z == Zustand.ENDE) {
            zeit = 0;
        }
        if (!gestartet) {
            // erst mit dem Start liest der Abspieler: den Anfang, und er kennt die Dauer
            gestartet = true;
            lies(0, 0);
            if (zustand == Zustand.FEHLER) {
                return;
            }
            dauer = dauerVoll;
            aufEdt(() -> {
                melde(b -> b.dauer(dauerVoll));
                melde(Beobachter::bildgroesse);
            });
        }
        setze(Zustand.SPIELT);
    }

    @Override
    public void pause() {
        befehle.add("pause");
        if (zustand == Zustand.SPIELT) {
            setze(Zustand.PAUSE);
        }
    }

    @Override
    public void zeigeStelle() {
        befehle.add("zeigeStelle");
        Zustand z = zustand;
        if (z == Zustand.LEER || z == Zustand.FEHLER || z == Zustand.SPIELT) {
            return;
        }
        long steht = zeit;
        befehle.add("  spielen");
        spielenOhneEintrag();
        if (zustand == Zustand.SPIELT) {
            zeit = steht;
            befehle.add("  pause");
            setze(Zustand.PAUSE);
        }
    }

    @Override
    public void stopp() {
        befehle.add("stopp");
        zeit = 0;
        setze(Zustand.GESTOPPT);
    }

    @Override
    public void springe(long ms) {
        long hin = Math.max(0, dauer > 0 ? Math.min(ms, dauer) : ms);
        befehle.add("springe " + hin);
        Zustand z = zustand;
        if (z == Zustand.LEER || z == Zustand.FEHLER) {
            return;
        }
        zeit = hin;
        if (z == Zustand.SPIELT || z == Zustand.PAUSE) {
            lies(hin, hin);
        } else if (z == Zustand.ENDE) {
            setze(Zustand.GESTOPPT);
        }
    }

    @Override
    public void setzeTempo(float t) {
        befehle.add("tempo " + t);
        tempo = t;
    }

    @Override
    public void setzeLautstaerke(int prozent) {
        befehle.add("lautstaerke " + prozent);
        lautstaerke = prozent;
    }

    @Override
    public void setzeStumm(boolean s) {
        befehle.add("stumm " + s);
        stumm = s;
    }

    @Override
    public Zustand zustand() {
        return zustand;
    }

    @Override
    public long zeitMs() {
        return zeit;
    }

    @Override
    public long dauerMs() {
        return dauer;
    }

    @Override
    public float tempo() {
        return tempo;
    }

    @Override
    public int lautstaerke() {
        return lautstaerke;
    }

    @Override
    public boolean stumm() {
        return stumm;
    }

    @Override
    public Dimension bildgroesse() {
        return bild == null || !gestartet || zustand == Zustand.GESTOPPT ? null : new Dimension(bild);
    }

    @Override
    public long bilder() {
        return bilder;
    }

    @Override
    public void male(Graphics2D g, Rectangle ziel) {
        if (bild == null) {
            return;
        }
        g.setColor(new Color(14, 44, 70));
        g.fillRect(ziel.x, ziel.y, ziel.width, ziel.height);
        g.setColor(new Color(221, 180, 92));
        int w = dauerVoll <= 0 ? 0 : (int) (ziel.width * zeit / dauerVoll);
        g.fillRect(ziel.x, ziel.y + ziel.height - ziel.height / 14, w, ziel.height / 14);
        g.setColor(new Color(240, 246, 250));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, ziel.height / 9)));
        String t = "Probebild bei " + Transportleiste.zeittext(zeit);
        g.drawString(t, ziel.x + (ziel.width - g.getFontMetrics().stringWidth(t)) / 2, ziel.y + ziel.height / 2);
    }

    @Override
    public BufferedImage standbild() {
        Dimension d = bildgroesse();
        if (d == null) {
            return null;
        }
        BufferedImage b = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = b.createGraphics();
        male(g, new Rectangle(0, 0, d.width, d.height));
        g.dispose();
        return b;
    }

    @Override
    public void schliessen() {
        if (geschlossen) {
            return;
        }
        befehle.add("schliessen");
        geschlossen = true;
        beobachter.clear();
        if (quelle instanceof Medienquelle.Strom s) {
            s.strom().close();
        }
    }
}
