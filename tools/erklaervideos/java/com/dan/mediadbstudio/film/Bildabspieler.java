package com.dan.mediadbstudio.film;

import com.dan.mediadbstudio.betrachter.wiedergabe.Abspieler;
import com.dan.mediadbstudio.betrachter.wiedergabe.Medienquelle;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

/**
 * Spielt beim Dreh statt VLC: Er liest den Film wie VLC aus dem Strom der Datenbank, zerlegt ihn mit {@code ffmpeg} in
 * Bilder und zeigt sie im Takt der Aufnahme. So stimmt jedes Bild, egal wie lange das Aufnehmen dauert. Ohne Ton.
 */
final class Bildabspieler implements Abspieler {

    private static final int TAKT = Regie.TAKT;

    private final File ordner;
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private volatile Zustand zustand = Zustand.LEER;
    private File film;
    private volatile double zeit;
    private volatile long dauer = -1;
    private volatile Dimension groesse;
    private volatile BufferedImage bild;
    /** Zerlegt ist das Stück ab hier. */
    private double stueckAb = -1;
    private int stueckBilder;
    private float tempo = 1f;
    private int lautstaerke = 80;
    private boolean stumm;
    private long bilder;
    private Medienquelle quelle;

    Bildabspieler(File ordner) {
        this.ordner = ordner;
    }

    // ------------------------------------------------------------------ für die Regie

    /** Zerlegt die nächsten Sekunden im Voraus. */
    void bereit(double sekunden) throws IOException {
        zerlege(zeit, sekunden + .2);
    }

    /** Lässt den Film so viele Sekunden weiterlaufen. */
    void vor(double sekunden) throws Exception {
        if (zustand == Zustand.SPIELT) {
            zeit += sekunden * tempo;
            zeige();
            SwingUtilities.invokeAndWait(() -> melde(Beobachter::bild));
        }
    }

    // ------------------------------------------------------------------ Bilder

    private void zerlege(double ab, double sekunden) throws IOException {
        File o = new File(ordner, "stueck");
        o.mkdirs();
        for (File f : o.listFiles()) {
            f.delete();
        }
        lauf("ffmpeg", "-v", "error", "-y", "-ss", String.format(Locale.ROOT, "%.3f", ab), "-i", film.getPath(), "-t", String.format(Locale.ROOT, "%.3f", sekunden), "-vf",
                "fps=" + TAKT, "-q:v", "2", new File(o, "b%05d.jpg").getPath());
        stueckAb = ab;
        stueckBilder = o.list().length;
    }

    private void zeige() throws IOException {
        int nr = (int) Math.round((zeit - stueckAb) * TAKT) + 1;
        if (stueckAb < 0 || nr < 1 || nr > stueckBilder) {
            zerlege(zeit, .2);
            nr = 1;
        }
        bild = ImageIO.read(new File(ordner, String.format("stueck/b%05d.jpg", nr)));
        groesse = new Dimension(bild.getWidth(), bild.getHeight());
        bilder++;
    }

    private static String lauf(String... befehl) throws IOException {
        Process p = new ProcessBuilder(befehl).redirectErrorStream(true).start();
        p.getOutputStream().close();
        String aus = new String(p.getInputStream().readAllBytes());
        try {
            if (p.waitFor() != 0) {
                throw new IOException(befehl[0] + ": " + aus);
            }
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
        return aus.trim();
    }

    private void setze(Zustand z) {
        zustand = z;
        aufEdt(() -> melde(b -> b.zustand(z)));
    }

    private void melde(Consumer<Beobachter> was) {
        beobachter.forEach(was);
    }

    private static void aufEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    // ------------------------------------------------------------------ Abspieler

    @Override
    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    /** Holt den Film aus dem Strom, wie VLC ihn läse. */
    @Override
    public void lade(Medienquelle q) {
        quelle = q;
        if (!(q instanceof Medienquelle.Strom s)) {
            setze(Zustand.FEHLER);
            return;
        }
        try {
            ordner.mkdirs();
            film = File.createTempFile("film", ".mp4", ordner);
            film.deleteOnExit();
            try (OutputStream aus = Files.newOutputStream(film.toPath())) {
                byte[] b = new byte[1 << 20];
                long ab = 0;
                for (int n = s.strom().lies(0, b, b.length); n > 0; n = s.strom().lies(ab, b, b.length)) {
                    aus.write(b, 0, n);
                    ab += n;
                }
            }
            dauer = Math.round(Double.parseDouble(lauf("ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", film.getPath())) * 1000);
            setze(Zustand.BEREIT);
        } catch (IOException e) {
            e.printStackTrace();
            setze(Zustand.FEHLER);
        }
    }

    @Override
    public void spielen() {
        try {
            zeige();
        } catch (IOException e) {
            e.printStackTrace();
        }
        aufEdt(() -> {
            melde(b -> b.dauer(dauer));
            melde(Beobachter::bildgroesse);
        });
        setze(Zustand.SPIELT);
    }

    @Override
    public void pause() {
        if (zustand == Zustand.SPIELT) {
            setze(Zustand.PAUSE);
        }
    }

    @Override
    public void zeigeStelle() {
        spielen();
        setze(Zustand.PAUSE);
    }

    @Override
    public void stopp() {
        zeit = 0;
        setze(Zustand.GESTOPPT);
    }

    @Override
    public void springe(long ms) {
        zeit = Math.max(0, ms / 1000.);
        if (zustand == Zustand.SPIELT || zustand == Zustand.PAUSE) {
            try {
                zeige();
                aufEdt(() -> melde(Beobachter::bild));
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void setzeTempo(float t) {
        tempo = t;
    }

    @Override
    public void setzeLautstaerke(int prozent) {
        lautstaerke = prozent;
    }

    @Override
    public void setzeStumm(boolean s) {
        stumm = s;
    }

    @Override
    public Zustand zustand() {
        return zustand;
    }

    @Override
    public long zeitMs() {
        return Math.round(zeit * 1000);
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
        return groesse == null || zustand == Zustand.GESTOPPT ? null : new Dimension(groesse);
    }

    @Override
    public long bilder() {
        return bilder;
    }

    @Override
    public void male(Graphics2D g, Rectangle ziel) {
        BufferedImage b = bild;
        if (b != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(b, ziel.x, ziel.y, ziel.width, ziel.height, null);
        }
    }

    @Override
    public BufferedImage standbild() {
        return bild;
    }

    @Override
    public void schliessen() {
        beobachter.clear();
        if (quelle instanceof Medienquelle.Strom s) {
            s.strom().close();
        }
    }
}
