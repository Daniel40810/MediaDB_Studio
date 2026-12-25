package com.dan.mediadbstudio.betrachter.wiedergabe;

import com.dan.mediadbstudio.protokoll.Protokoll;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import uk.co.caprica.vlcj.factory.MediaPlayerFactory;
import uk.co.caprica.vlcj.media.VideoTrackInfo;
import uk.co.caprica.vlcj.media.callback.seekable.SeekableCallbackMedia;
import uk.co.caprica.vlcj.player.base.MediaPlayer;
import uk.co.caprica.vlcj.player.base.MediaPlayerEventAdapter;
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer;
import uk.co.caprica.vlcj.player.embedded.videosurface.CallbackVideoSurface;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallback;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat;

/**
 * Der Abspieler über vlcj und VLC (Entscheidungen 4 und 5 zu Stufe D).
 *
 * <p><b>Bild:</b> VLC malt nicht selbst in ein Fenster, sondern liefert jedes Bild als RV32 in einen Puffer; der
 * Abspieler kopiert es in ein {@link BufferedImage}, und die Ansicht malt es wie jedes andere Bild. So liegt das
 * Video im Dock wie alles andere, und Leisten, Menüs und später Untertitel liegen darüber. Bilder über 1920 × 1080
 * lässt sich der Abspieler von VLC auf dieses Maß verkleinert geben.</p>
 *
 * <p><b>Inhalt:</b> Eine Adresse ruft VLC selbst ab. Einen {@link Datenstrom} liest VLC über Rückrufe – öffnen,
 * lesen, springen –, also stückweise und nur, was es braucht.</p>
 *
 * <p>Jeder Befehl an VLC läuft auf einem eigenen Faden je Abspieler, nie auf dem EDT und nie auf einem Faden, auf
 * dem VLC ein Ereignis meldet.</p>
 */
final class VlcAbspieler implements Abspieler {

    /** Größer liefert VLC die Bilder nicht. */
    static final int BREITE_BIS = 1920;
    static final int HOEHE_BIS = 1080;
    /** So lange nach einer Pause, die gleich auf einen Sprung folgt, geht es noch einmal an die Stelle. */
    static final int NACHZUG_MS = 300;
    /** So lange spielt {@link #zeigeStelle()} an der Stelle, bevor es anhält – dann sind die Bilder von dort. */
    static final int STELLE_MS = 250;

    private final EmbeddedMediaPlayer spieler;
    // vlcj hält seine Rückrufe nicht selbst fest: ohne diese Felder räumt die Speicherbereinigung sie ab
    private final CallbackVideoSurface flaeche;
    private final BufferFormatCallback format;
    private final RenderCallback maler;
    private Strommedium medium;
    private Datenstrom strom;

    private final ExecutorService befehle;
    private final List<Beobachter> beobachter = new CopyOnWriteArrayList<>();
    private final Object bildSperre = new Object();
    private BufferedImage bild;
    private int[] pixel;
    /** Die Maße, mit denen das Bild gezeigt wird; {@code null} ohne Bild. */
    private volatile Dimension groesse;
    /** Breite zu Höhe eines Bildpunkts der Bildspur; 1, wenn die Spur nichts anderes sagt. */
    private volatile double punktverhaeltnis = 1;
    private volatile long bilder;

    private volatile Zustand zustand = Zustand.LEER;
    private volatile long dauer = -1;
    private volatile long zeit;
    private volatile long zeitStempel = System.nanoTime();
    private volatile float tempo = 1f;
    private volatile int lautstaerke = 80;
    private volatile boolean stumm;
    /** Die Stelle, an die vor dem Start gesprungen wurde; -1: keine. */
    private volatile long startBei = -1;
    /** Nach dem Start gilt die Lautstärke manchmal erst, wenn die Tonausgabe steht: beim ersten Zeittakt noch einmal. */
    private volatile boolean tonOffen;
    /** Wann zuletzt beim Spielen gesprungen wurde ({@link System#nanoTime()}). */
    private volatile long sprungStempel = System.nanoTime() - 10_000_000_000L;
    /** Wohin dieser Sprung ging, in Millisekunden. */
    private volatile long sprungZiel;
    /** Zählt Sprünge und Pausen: Ein nachgezogener Sprung gilt nur, wenn seither nichts Neues kam. */
    private final AtomicLong nachzug = new AtomicLong();
    /** {@link #zeigeStelle()} läuft: anhalten, sobald das Bild der Stelle da ist. */
    private volatile boolean haltNachBild;
    /** VLC hat gemeldet, dass es an der Stelle ist; so viele Bilder waren bis dahin geliefert. */
    private volatile long bilderAnStelle = -1;
    private volatile long stelleStempel;
    /** Die Stelle, zu der {@link #zeigeStelle()} nach dem Anhalten zurückkehrt; -1: keine. */
    private volatile long zurueckZu = -1;
    private volatile boolean zu;

    VlcAbspieler(MediaPlayerFactory fabrik, int nummer) {
        befehle = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "mediadbstudio-wiedergabe-" + nummer);
            t.setDaemon(true);
            return t;
        });
        spieler = fabrik.mediaPlayers().newEmbeddedMediaPlayer();
        format = new BufferFormatCallback() {
            @Override
            public BufferFormat getBufferFormat(int breite, int hoehe) {
                // VLC nennt hier die Maße seines Bildspeichers, und der ist oft ein paar Zeilen größer als das Bild
                // (1920 × 1088 statt 1920 × 1080). Maßgeblich sind die Maße der Bildspur: Dann kommt jedes Bild
                // Punkt für Punkt an, ohne dass VLC es staucht.
                Dimension e = spurmass();
                int qb = e != null ? e.width : breite;
                int qh = e != null ? e.height : hoehe;
                double f = Math.min(1, Math.min((double) BREITE_BIS / qb, (double) HOEHE_BIS / qh));
                int b = Math.max(2, (int) Math.round(qb * f));
                int h = Math.max(2, (int) Math.round(qh * f));
                synchronized (bildSperre) {
                    if (bild == null || bild.getWidth() != b || bild.getHeight() != h) {
                        bild = new BufferedImage(b, h, BufferedImage.TYPE_INT_RGB);
                        pixel = ((DataBufferInt) bild.getRaster().getDataBuffer()).getData();
                    }
                }
                // gezeigt wird mit dem Seitenverhältnis der Bildpunkte, wenn die Spur eines nennt
                Dimension zeigen = new Dimension(Math.max(2, (int) Math.round(b * punktverhaeltnis)), h);
                if (!zeigen.equals(groesse)) {
                    groesse = zeigen;
                    SwingUtilities.invokeLater(() -> melde(Beobachter::bildgroesse));
                }
                return new RV32BufferFormat(b, h);
            }

            @Override
            public void allocatedBuffers(ByteBuffer[] puffer) {
                // nichts: gelesen wird in display
            }
        };
        maler = (mp, puffer, f) -> {
            synchronized (bildSperre) {
                if (pixel != null) {
                    IntBuffer quelle = puffer[0].asIntBuffer();
                    quelle.get(pixel, 0, Math.min(pixel.length, quelle.remaining()));
                }
            }
            bilder++;
            if (haltNachBild && bilderAnStelle >= 0 && bilder > bilderAnStelle + 1
                    && System.nanoTime() - stelleStempel > STELLE_MS * 1_000_000L) {
                // das Bild der Stelle ist da – was gleich nach der Meldung kommt, sind oft noch Bilder von vorher
                haltAn();
            }
            for (Beobachter b : beobachter) {
                b.bild();
            }
        };
        flaeche = fabrik.videoSurfaces().newVideoSurface(format, maler, true);
        spieler.videoSurface().set(flaeche);
        spieler.events().addMediaPlayerEventListener(new Ereignisse());
    }

    // ------------------------------------------------------------------ Ereignisse von VLC

    private final class Ereignisse extends MediaPlayerEventAdapter {

        @Override
        public void opening(MediaPlayer mp) {
            setze(Zustand.LAEDT);
        }

        @Override
        public void playing(MediaPlayer mp) {
            zeitStempel = System.nanoTime();
            long hin = startBei;
            startBei = -1;
            if (hin > 0) {
                zeit = hin;
                // gilt als Sprung: Folgt gleich eine Pause, holt sie das Bild dieser Stelle
                sprungStempel = zeitStempel;
                sprungZiel = hin;
                befehl(() -> spieler.controls().setTime(hin));
            }
            // was vor dem Start eingestellt wurde, gilt erst jetzt
            befehl(() -> {
                spieler.audio().setVolume(lautstaerke);
                // zeigeStelle spielt nur, um an das Bild zu kommen: ohne Ton
                spieler.audio().setMute(stumm || haltNachBild);
                if (tempo != 1f) {
                    spieler.controls().setRate(tempo);
                }
            });
            tonOffen = true;
            setze(Zustand.SPIELT);
        }

        @Override
        public void paused(MediaPlayer mp) {
            long seit = System.nanoTime() - sprungStempel;
            long zurueck = zurueckZu;
            zurueckZu = -1;
            if (zurueck >= 0) {
                // zeigeStelle: genau dorthin zurück, wo der Abspieler stand – und der Ton gilt wieder wie eingestellt
                zeit = zurueck;
                befehl(() -> spieler.audio().setMute(stumm));
                long marke = nachzug.incrementAndGet();
                CompletableFuture.delayedExecutor(NACHZUG_MS, TimeUnit.MILLISECONDS).execute(() -> {
                    if (!zu && zustand == Zustand.PAUSE && nachzug.get() == marke) {
                        befehl(() -> spieler.controls().setTime(zurueck));
                    }
                });
            } else if (seit < 1_500_000_000L) {
                // Pause gleich nach einem Sprung: VLC hält oft an, bevor das Bild der neuen Stelle da ist, und meldet
                // bis dahin noch die Zeit von vorher. Die Stelle ergibt sich deshalb aus dem Ziel des Sprungs und der
                // eigenen Uhr; kurz darauf geht es noch einmal dorthin – ein Sprung in der Pause liefert das Bild.
                long d = dauer;
                long steht = sprungZiel + (long) (seit / 1_000_000.0 * tempo);
                long hin = Math.max(0, d > 0 ? Math.min(steht, d) : steht);
                zeit = hin;
                long marke = nachzug.incrementAndGet();
                CompletableFuture.delayedExecutor(NACHZUG_MS, TimeUnit.MILLISECONDS).execute(() -> {
                    if (!zu && zustand == Zustand.PAUSE && nachzug.get() == marke) {
                        befehl(() -> spieler.controls().setTime(hin));
                    }
                });
            } else {
                zeit = zeitMs();
            }
            setze(Zustand.PAUSE);
        }

        @Override
        public void stopped(MediaPlayer mp) {
            if (zustand != Zustand.ENDE && zustand != Zustand.FEHLER) {
                // steht schon eine Stelle für den nächsten Start fest, bleibt sie stehen
                zeit = Math.max(0, startBei);
                // angehalten zeigt die Ansicht wieder den Anfang, nicht das letzte Bild
                groesse = null;
                SwingUtilities.invokeLater(() -> melde(Beobachter::bildgroesse));
                setze(Zustand.GESTOPPT);
            }
        }

        @Override
        public void finished(MediaPlayer mp) {
            haltNachBild = false;
            zurueckZu = -1;
            if (dauer > 0) {
                zeit = dauer;
            }
            setze(Zustand.ENDE);
        }

        @Override
        public void timeChanged(MediaPlayer mp, long neu) {
            long jetzt = System.nanoTime();
            if (jetzt - sprungStempel < 600_000_000L && Math.abs(neu - sprungZiel) > 2_000) {
                // kurz nach einem Sprung meldet VLC manchmal noch die Zeit von vorher: Die gilt nicht mehr
                return;
            }
            zeit = neu;
            zeitStempel = jetzt;
            if (haltNachBild && bilderAnStelle < 0 && zurueckZu >= 0 && neu >= zurueckZu - 300
                    && neu <= zurueckZu + 3_000) {
                // VLC ist an der Stelle – nicht mehr am Anfang, von dem es gestartet ist: Das nächste Bild ist ihres.
                // Hielte der Abspieler vorher an, bliebe das erste Bild stehen. Ohne Bildspur wird gleich angehalten.
                bilderAnStelle = bilder;
                stelleStempel = jetzt;
                if (groesse == null && spieler.video().trackCount() <= 0) {
                    haltAn();
                }
            }
            if (tonOffen) {
                tonOffen = false;
                befehl(() -> {
                    spieler.audio().setVolume(lautstaerke);
                    spieler.audio().setMute(stumm || haltNachBild);
                });
            }
        }

        @Override
        public void lengthChanged(MediaPlayer mp, long neu) {
            if (neu > 0 && neu != dauer) {
                dauer = neu;
                SwingUtilities.invokeLater(() -> melde(b -> b.dauer(neu)));
            }
        }

        @Override
        public void error(MediaPlayer mp) {
            scheitert("VLC kann das Medium nicht abspielen.");
        }
    }

    /**
     * Die Maße der Bildspur, die gerade gespielt wird – aus den Angaben des Mediums; {@code null}, wenn VLC keine
     * nennt. Gerufen von dem Faden, auf dem VLC nach dem Format fragt.
     */
    private Dimension spurmass() {
        try {
            List<VideoTrackInfo> spuren = spieler.media().info().videoTracks();
            if (spuren != null) {
                for (VideoTrackInfo t : spuren) {
                    if (t.width() > 1 && t.height() > 1) {
                        punktverhaeltnis = t.sampleAspectRatio() > 0 && t.sampleAspectRatioBase() > 0
                                ? (double) t.sampleAspectRatio() / t.sampleAspectRatioBase() : 1;
                        return new Dimension(t.width(), t.height());
                    }
                }
            }
        } catch (RuntimeException | Error x) {
            // dann gelten die Maße, die VLC beim Fragen nennt
        }
        punktverhaeltnis = 1;
        return null;
    }

    private void setze(Zustand z) {
        if (zu || zustand == z) {
            return;
        }
        zustand = z;
        SwingUtilities.invokeLater(() -> melde(b -> b.zustand(z)));
    }

    private void scheitert(String text) {
        if (zu) {
            return;
        }
        zustand = Zustand.FEHLER;
        SwingUtilities.invokeLater(() -> {
            melde(b -> b.zustand(Zustand.FEHLER));
            melde(b -> b.fehler(text));
        });
    }

    private void melde(Consumer<Beobachter> was) {
        if (!zu) {
            for (Beobachter b : beobachter) {
                was.accept(b);
            }
        }
    }

    /** Stellt einen Befehl an VLC in die Reihe dieses Abspielers. */
    private void befehl(Runnable r) {
        try {
            befehle.execute(() -> {
                if (!zu) {
                    try {
                        r.run();
                    } catch (RuntimeException | Error x) {
                        Protokoll.fehler("Wiedergabe: Befehl an VLC gescheitert", x);
                        scheitert(Protokoll.kurz(x));
                    }
                }
            });
        } catch (RejectedExecutionException geschlossen) {
            // der Abspieler ist zu
        }
    }

    // ------------------------------------------------------------------ Abspieler

    @Override
    public void beobachten(Beobachter b) {
        beobachter.add(b);
    }

    @Override
    public void lade(Medienquelle quelle) {
        dauer = -1;
        zeit = 0;
        startBei = -1;
        groesse = null;
        punktverhaeltnis = 1;
        haltNachBild = false;
        zurueckZu = -1;
        befehl(() -> {
            boolean ok;
            String[] optionen = Vlc.optionen(quelle);
            if (quelle instanceof Medienquelle.Adresse a) {
                ok = spieler.media().prepare(a.url(), optionen);
            } else {
                Medienquelle.Strom s = (Medienquelle.Strom) quelle;
                strom = s.strom();
                medium = new Strommedium(s.strom());
                ok = spieler.media().prepare(medium, optionen);
            }
            if (ok) {
                setze(Zustand.BEREIT);
            } else {
                scheitert("VLC nimmt das Medium nicht an.");
            }
        });
    }

    @Override
    public void spielen() {
        Zustand z = zustand;
        if (z == Zustand.LEER || z == Zustand.FEHLER) {
            return;
        }
        befehl(() -> {
            if (z == Zustand.ENDE) {
                // nach dem Ende beginnt es von vorn
                zeit = 0;
                spieler.controls().stop();
            }
            spieler.controls().play();
        });
    }

    @Override
    public void pause() {
        if (haltNachBild) {
            // mitten in zeigeStelle: Der Ton gilt wieder wie eingestellt
            befehl(() -> spieler.audio().setMute(stumm));
        }
        haltNachBild = false;
        zurueckZu = -1;
        if (zustand == Zustand.SPIELT) {
            befehl(() -> spieler.controls().setPause(true));
        }
    }

    @Override
    public void zeigeStelle() {
        Zustand z = zustand;
        if (z == Zustand.LEER || z == Zustand.FEHLER || z == Zustand.SPIELT) {
            return;
        }
        long hin = Math.max(0, startBei >= 0 ? startBei : zeit);
        zurueckZu = hin;
        bilderAnStelle = -1;
        haltNachBild = true;
        spielen();
        // kommt kein Bild (kaputte Bildspur, sehr langsamer Start), wird nach drei Sekunden trotzdem angehalten
        long marke = nachzug.incrementAndGet();
        CompletableFuture.delayedExecutor(3_000, TimeUnit.MILLISECONDS).execute(() -> {
            if (haltNachBild && nachzug.get() == marke) {
                haltAn();
            }
        });
    }

    private void haltAn() {
        if (haltNachBild) {
            haltNachBild = false;
            befehl(() -> spieler.controls().setPause(true));
        }
    }

    @Override
    public void stopp() {
        startBei = -1;
        befehl(() -> spieler.controls().stop());
    }

    @Override
    public void springe(long ms) {
        long hin = Math.max(0, dauer > 0 ? Math.min(ms, dauer) : ms);
        Zustand z = zustand;
        nachzug.incrementAndGet();
        if (z == Zustand.SPIELT || z == Zustand.PAUSE) {
            zeit = hin;
            zeitStempel = System.nanoTime();
            if (z == Zustand.SPIELT) {
                sprungStempel = zeitStempel;
                sprungZiel = hin;
            }
            befehl(() -> spieler.controls().setTime(hin));
        } else if (z != Zustand.FEHLER) {
            // gespielt wird noch nicht: die Stelle gilt beim Start
            startBei = hin;
            zeit = hin;
            if (z == Zustand.ENDE) {
                zustand = Zustand.GESTOPPT;
                befehl(() -> spieler.controls().stop());
                SwingUtilities.invokeLater(() -> melde(b -> b.zustand(Zustand.GESTOPPT)));
            }
        }
    }

    @Override
    public void setzeTempo(float t) {
        tempo = Math.max(0.25f, Math.min(4f, t));
        zeit = zeitMs();
        zeitStempel = System.nanoTime();
        if (zustand == Zustand.SPIELT || zustand == Zustand.PAUSE) {
            befehl(() -> spieler.controls().setRate(tempo));
        }
    }

    @Override
    public void setzeLautstaerke(int prozent) {
        lautstaerke = Math.max(0, Math.min(100, prozent));
        befehl(() -> spieler.audio().setVolume(lautstaerke));
    }

    @Override
    public void setzeStumm(boolean s) {
        stumm = s;
        befehl(() -> spieler.audio().setMute(s));
    }

    @Override
    public Zustand zustand() {
        return zustand;
    }

    @Override
    public long zeitMs() {
        long z = zeit;
        if (zustand == Zustand.SPIELT) {
            // VLC meldet die Zeit nur einige Male je Sekunde: dazwischen läuft die Uhr mit
            z += (long) ((System.nanoTime() - zeitStempel) / 1_000_000.0 * tempo);
        }
        long d = dauer;
        return Math.max(0, d > 0 ? Math.min(z, d) : z);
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
        Dimension d = groesse;
        return d == null ? null : new Dimension(d);
    }

    @Override
    public long bilder() {
        return bilder;
    }

    @Override
    public void male(Graphics2D g, Rectangle ziel) {
        synchronized (bildSperre) {
            if (bild != null && groesse != null) {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(bild, ziel.x, ziel.y, ziel.width, ziel.height, null);
            }
        }
    }

    @Override
    public BufferedImage standbild() {
        synchronized (bildSperre) {
            Dimension d = groesse;
            if (bild == null || d == null || bilder == 0) {
                return null;
            }
            // in der Größe, in der das Bild gezeigt wird: Sie weicht nur ab, wenn die Bildpunkte nicht quadratisch sind
            BufferedImage kopie = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = kopie.createGraphics();
            try {
                if (d.width != bild.getWidth() || d.height != bild.getHeight()) {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                }
                g.drawImage(bild, 0, 0, d.width, d.height, null);
            } finally {
                g.dispose();
            }
            return kopie;
        }
    }

    @Override
    public void schliessen() {
        if (zu) {
            return;
        }
        // erst die Reihe: Der letzte Befehl hält an und gibt frei, dann ist der Abspieler zu
        try {
            befehle.execute(() -> {
                try {
                    spieler.controls().stop();
                    spieler.release();
                } catch (RuntimeException | Error x) {
                    Protokoll.warnung("Wiedergabe nicht sauber beendet: " + Protokoll.kurz(x));
                } finally {
                    Datenstrom s = strom;
                    if (s != null) {
                        s.close();
                    }
                    Vlc.abgemeldet(this);
                }
            });
        } catch (RejectedExecutionException schonZu) {
            // nichts mehr zu tun
        }
        zu = true;
        beobachter.clear();
        befehle.shutdown();
    }

    /** Wartet, bis alles freigegeben ist – beim Beenden des Studios und in den Prüfklassen. */
    boolean warteAufEnde(long ms) {
        try {
            return befehle.awaitTermination(ms, TimeUnit.MILLISECONDS);
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // ------------------------------------------------------------------ der Strom als Medium für VLC

    /** Was VLC über Rückrufe liest: öffnen, lesen, springen, schließen. */
    private static final class Strommedium extends SeekableCallbackMedia {

        private final Datenstrom strom;
        private long stelle;

        Strommedium(Datenstrom strom) {
            this.strom = strom;
        }

        @Override
        protected long onGetSize() {
            return strom.laenge();
        }

        @Override
        protected boolean onOpen() {
            stelle = 0;
            return true;
        }

        @Override
        protected int onRead(byte[] puffer, int groesse) throws IOException {
            int n = strom.lies(stelle, puffer, groesse);
            if (n > 0) {
                stelle += n;
            }
            return Math.max(0, n);
        }

        @Override
        protected boolean onSeek(long hin) {
            stelle = hin;
            return true;
        }

        @Override
        protected void onClose() {
            // der Strom bleibt offen: VLC öffnet ihn beim nächsten Start wieder
        }
    }
}
