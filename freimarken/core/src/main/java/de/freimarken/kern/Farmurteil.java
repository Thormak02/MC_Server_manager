package de.freimarken.kern;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * DAS URTEIL "VON SPIELERHAND" [13.12.2026, R49 Plan 2.3, Bahn C] - reine Rechnung, ohne
 * Bukkit pruefbar: Anteil, Ueberschaden, Nachwirkung, Fremdschaden vorher, Dichte.
 *
 * <p><b>Der Anteil rechnet gegen das VOLLE Leben</b> und nicht gegen den gezaehlten
 * Schaden. Gezaehlt wird nur, was ein Spieler (oder seine Nachwirkung) nimmt; Fremdschaden
 * VOR dem ersten Spielertreffer steht nirgends. Rechnete man gegen den gezaehlten Schaden,
 * haette der eine Schlag auf ein Wesen mit 1 Leben nach dem Fallturm 100 % - gegen das
 * volle Leben (20) sind es 5 %, und genau so soll es sein.
 */
public final class Farmurteil {

    /** Warum ein Tod keinen Ertrag gibt - oder {@link #ERLAUBT}. */
    public enum Grund {
        /** Ertrag wie in Vanilla. */
        ERLAUBT,
        /** Kein Spieler als Toeter (Regel ertrag). */
        OHNE_SPIELER,
        /** Ein Spieler hat zu wenig selbst genommen (Regel ertrag). */
        ANTEIL,
        /** Ein Spawner-Wesen ausserhalb eines Farmgebiets (Regel spawner-ertrag). */
        SPAWNER,
        /** Zu weit vom Entstehungsort gestorben (Regel herkunft). */
        HERKUNFT,
        /** Zu viele Tode derselben Art an diesem Ort (Regel dichte). */
        DICHTE
    }

    /**
     * Wie ein Tod in die Regel dichte eingeht - nach dem Entstehungsgrund des Wesens
     * [Behebung C49, Plan 2.5 und 2.8].
     */
    public enum Dichteweg {
        /** Zaehlt und wird gerichtet - der Regelfall (auch Kueken aus Eiern). */
        ZAEHLT,
        /**
         * Der Spross eines Schleims oder Magmawuerfels: zaehlt nicht, ruht aber mit seinem
         * Stamm ({@link Dichtezaehler#spross}) - nur der Stamm zaehlt, ein grosser Schleim
         * von Hand waeren sonst rund 13 Tode. Stirbt er weiter als umkreis vom
         * {@link Stammort}, zaehlt er selbst [Behebung 2 C49].
         */
        FOLGT,
        /**
         * Weder gezaehlt noch gerichtet: ein gezuechtetes Tier (Plan 2.8 "Tierzucht per
         * Hand: Beute ja"). Die Regel ertrag gilt weiter.
         */
        FREI
    }

    /**
     * Der Weg in die Dichte zum Entstehungsgrund (Bukkit-Name, beliebige Schreibung):
     * {@code slime_split} folgt, {@code breeding} ist frei, alles andere zaehlt - auch
     * {@code egg}, sonst bliebe die Spender-Eier-Huehnerfarm offen.
     */
    public static Dichteweg dichteweg(String entstehung) {
        if (entstehung == null) {
            return Dichteweg.ZAEHLT;
        }
        return switch (entstehung.toLowerCase(java.util.Locale.ROOT)) {
            case "slime_split" -> Dichteweg.FOLGT;
            case "breeding" -> Dichteweg.FREI;
            default -> Dichteweg.ZAEHLT;
        };
    }

    /**
     * Der Stammort eines Schleim-/Magmawuerfel-Sprosses [Behebung 2 C49]: wo der STAMM
     * starb (Weltschluessel, Block-x, Block-z) und ob er dort ruhte (Dichte voll). Am Wesen
     * als Text {@code welt|x|z|0/1}; jede Teilung reicht ihn unveraendert weiter - auch der
     * kleine Schleim aus dem mittleren traegt den Ort des grossen.
     */
    public record Stammort(String welt, int x, int z, boolean ruhte) {

        /** Der Text fuer die Marke am Wesen. */
        public String text() {
            return welt + "|" + x + "|" + z + "|" + (ruhte ? "1" : "0");
        }

        /** Aus dem Text der Marke - {@code null}, wenn er fehlt oder nicht passt. */
        public static Stammort aus(String text) {
            if (text == null) {
                return null;
            }
            String[] teile = text.split("\\|", -1);
            if (teile.length != 4 || teile[0].isEmpty()
                    || !(teile[3].equals("0") || teile[3].equals("1"))) {
                return null;
            }
            try {
                return new Stammort(teile[0], Integer.parseInt(teile[1]),
                        Integer.parseInt(teile[2]), teile[3].equals("1"));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        /**
         * Stirbt der Spross noch am Stammort: dieselbe Welt und waagerecht hoechstens
         * {@code umkreis} Bloecke - wie der Dichtezaehler, genau umkreis ist noch nah.
         */
        public boolean nah(String todWelt, int tx, int tz, int umkreis) {
            if (!welt.equals(todWelt)) {
                return false;
            }
            long dx = (long) tx - x;
            long dz = (long) tz - z;
            return dx * dx + dz * dz <= (long) umkreis * umkreis;
        }
    }

    private Farmurteil() {
    }

    /** Ueberschaden: Je Treffer zaehlt hoechstens das Leben VOR dem Treffer. */
    public static double zaehlbar(double schaden, double lebenVorher) {
        if (!(schaden > 0.0) || !(lebenVorher > 0.0)) {
            return 0.0;
        }
        return Math.min(schaden, lebenVorher);
    }

    /**
     * Zaehlt ein Schaden OHNE Spieler fuer den Spieler, der zuletzt traf? Nur eine
     * Ursache der Liste und nur bis {@code nachwirkungTicks} nach dem eigenen Treffer.
     *
     * @param letzterSpielerTick der Takt des letzten Spielertreffers, negativ = keiner
     */
    public static boolean nachwirkung(String ursache, long jetztTick, long letzterSpielerTick,
                                      Farmschutzwerte.Ertrag w) {
        if (ursache == null || letzterSpielerTick < 0L || w == null) {
            return false;
        }
        long abstand = jetztTick - letzterSpielerTick;
        return abstand >= 0L && abstand <= w.nachwirkungTicks()
                && w.nachwirkungUrsachen().contains(ursache);
    }

    /**
     * Der Anteil des Spielers am vollen Leben, abgerundet, 0 bis 100. Ohne bekanntes
     * volles Leben: 100, wenn ein Spieler ueberhaupt traf, sonst 0.
     */
    public static int anteilProzent(double spielerSchaden, double vollesLeben) {
        if (!(spielerSchaden > 0.0)) {
            return 0;
        }
        if (!(vollesLeben > 0.0)) {
            return 100;
        }
        double p = Math.floor(spielerSchaden * 100.0 / vollesLeben + 1e-9);
        return (int) Math.max(0.0, Math.min(100.0, p));
    }

    /** Ob ein Wesen zu weit von seinem Entstehungsort gestorben ist (drei Achsen). */
    public static boolean zuWeit(boolean gleicheWelt, double dx, double dy, double dz,
                                 int bloecke) {
        if (!gleicheWelt) {
            return true;
        }
        return dx * dx + dy * dy + dz * dz > (double) bloecke * bloecke;
    }

    /**
     * DAS URTEIL - in fester Reihenfolge: erst die Ertragsregel, dann Spawner, Herkunft,
     * Dichte. Jede Regel, die nicht gilt, wird uebergangen.
     *
     * @param ertrag      gilt die Regel ertrag?
     * @param hatToeter   hat das Spiel einen Spieler als Toeter ({@code getKiller})?
     * @param anteil      der Anteil des Spielers in Prozent
     * @param mindest     die Schwelle in Prozent
     * @param spawner     Regel spawner-ertrag gilt UND das Wesen kommt aus einem Spawner
     *                    ausserhalb eines Farmgebiets
     * @param zuWeit      Regel herkunft gilt UND das Wesen starb zu weit weg
     * @param dichteVoll  Regel dichte gilt UND der Ort ist voll
     */
    public static Grund urteil(boolean ertrag, boolean hatToeter, int anteil, int mindest,
                               boolean spawner, boolean zuWeit, boolean dichteVoll) {
        if (ertrag) {
            if (!hatToeter) {
                return Grund.OHNE_SPIELER;
            }
            if (anteil < mindest) {
                return Grund.ANTEIL;
            }
        }
        if (spawner) {
            return Grund.SPAWNER;
        }
        if (zuWeit) {
            return Grund.HERKUNFT;
        }
        if (dichteVoll) {
            return Grund.DICHTE;
        }
        return Grund.ERLAUBT;
    }

    /** Was ueber ein Wesen gezaehlt ist - seit seinem ersten Spielertreffer. */
    public static final class Treffer {
        private double spielerSchaden;
        private long letzterSpielerTick = -1L;
        private long zuletztMs;

        public double spielerSchaden() {
            return spielerSchaden;
        }

        public long letzterSpielerTick() {
            return letzterSpielerTick;
        }
    }

    /**
     * Die Trefferkarte im Speicher - je Wesen ein Eintrag, NUR nach einem Spielertreffer
     * angelegt. Ein Eintrag altert beim Zugriff: Ein Wesen, das entlaedt statt zu sterben,
     * bleibt nicht fuer immer stehen.
     */
    public static final class Trefferkarte {

        /** So lange haelt ein Eintrag ohne neuen Treffer. */
        public static final long HALTBAR_MS = 10L * 60L * 1000L;

        /** Je so viele Schreibvorgaenge einmal ausfegen. */
        private static final int FEGEN_JE = 512;

        private final Map<UUID, Treffer> karte = new HashMap<>();
        private int geschrieben;

        /** Ein Treffer von Spielerhand. */
        public void spieler(UUID wesen, double lebenVorher, double schaden, long tick,
                            long jetztMs) {
            if (wesen == null) {
                return;
            }
            Treffer t = karte.computeIfAbsent(wesen, k -> new Treffer());
            t.spielerSchaden += zaehlbar(schaden, lebenVorher);
            t.letzterSpielerTick = tick;
            t.zuletztMs = jetztMs;
            if (++geschrieben >= FEGEN_JE) {
                geschrieben = 0;
                fege(jetztMs);
            }
        }

        /**
         * Ein Schaden OHNE Spieler - zaehlt nur als Nachwirkung eines Spielertreffers.
         * Ohne Eintrag (Fremdschaden VOR dem ersten Spielertreffer) zaehlt er nie.
         */
        public void fremd(UUID wesen, String ursache, double lebenVorher, double schaden,
                          long tick, long jetztMs, Farmschutzwerte.Ertrag w) {
            Treffer t = wesen == null ? null : karte.get(wesen);
            if (t == null || !nachwirkung(ursache, tick, t.letzterSpielerTick, w)) {
                return;
            }
            t.spielerSchaden += zaehlbar(schaden, lebenVorher);
            t.zuletztMs = jetztMs;
        }

        /** Ob es zu diesem Wesen einen Eintrag gibt - der billige Vorfilter. */
        public boolean hat(UUID wesen) {
            return !karte.isEmpty() && wesen != null && karte.containsKey(wesen);
        }

        /** Nimmt den Eintrag heraus (beim Tod) - oder {@code null}. */
        public Treffer nimm(UUID wesen) {
            return wesen == null || karte.isEmpty() ? null : karte.remove(wesen);
        }

        /** Wirft alte Eintraege hinaus. */
        public void fege(long jetztMs) {
            karte.values().removeIf(t -> jetztMs - t.zuletztMs > HALTBAR_MS);
        }

        /** Vergisst alles - beim Abschalten. */
        public void leere() {
            karte.clear();
        }

        public int groesse() {
            return karte.size();
        }
    }

    /**
     * Der Dichtezaehler: je Welt und Art die Tode von Spielerhand, mit Ort und Zeit, im
     * Speicher. Alte Tode fallen beim Zugriff heraus.
     */
    public static final class Dichtezaehler {

        /** Hoechstens so viele Tode je Welt und Art - die aeltesten fallen zuerst. */
        public static final int HOECHSTENS = 4096;

        private final Map<String, ArrayDeque<long[]>> tode = new HashMap<>();

        /**
         * Zaehlt diesen Tod und sagt, ob der Ort damit VOLL ist: MEHR als {@code tode}
         * Tode derselben Art (dieser mitgezaehlt) im Umkreis (waagerecht) binnen der
         * Minuten. Der 40. Tod bei 40 gibt also noch Ertrag, der 41. nicht.
         */
        public boolean zaehle(String welt, String art, int x, int z, long jetztMs,
                              Farmschutzwerte.Dichte w) {
            String schluessel = welt + "|" + art;
            ArrayDeque<long[]> liste = tode.computeIfAbsent(schluessel,
                    k -> new ArrayDeque<>());
            altere(liste, jetztMs, w);
            liste.addLast(new long[] {x, z, jetztMs});
            while (liste.size() > HOECHSTENS) {
                liste.pollFirst();
            }
            return nah(liste, x, z, w) > w.tode();
        }

        /**
         * Fragt nur, ohne zu zaehlen [Behebung C49]: Ist der Ort SCHON voll - stehen dort
         * bereits MEHR als {@code tode} gezaehlte Tode derselben Art? So folgt der Spross
         * eines Schleims dem Urteil seines Stammes: Der 40. Stamm gibt noch, also auch
         * seine Sprosse; ab dem 41. ruhen beide.
         */
        public boolean voll(String welt, String art, int x, int z, long jetztMs,
                            Farmschutzwerte.Dichte w) {
            ArrayDeque<long[]> liste = tode.get(welt + "|" + art);
            if (liste == null) {
                return false;
            }
            altere(liste, jetztMs, w);
            return nah(liste, x, z, w) > w.tode();
        }

        /**
         * Die Dichte eines Sprosses [Behebung 2 C49] - Ruht er?
         * <ul>
         * <li>Ohne (lesbaren) Stammort: fragt nur am Todesort, wie vor der Behebung.</li>
         * <li>Am Stammort (dieselbe Welt, hoechstens umkreis): zaehlt NICHT; ruht, wenn der
         *     Stamm ruhte oder Stamm- oder Todesort voll ist. Die Handjagd an einem Ort
         *     ruht damit genau wie vorher.</li>
         * <li>Fern (andere Welt oder weiter als umkreis - die Farm traegt die kleinen weg):
         *     zaehlt SELBST am Todesort wie jeder andere Tod; ruht, wenn der Ort damit voll
         *     ist oder der Stamm ruhte.</li>
         * </ul>
         * "Stamm ruhte" haelt das Lager zu: Sprosse eines ruhenden Stammes geben auch
         * nichts, wenn die Farm sie festhaelt, bis die Tode am Ort vergessen sind.
         */
        public boolean spross(Stammort stamm, String welt, String art, int x, int z,
                              long jetztMs, Farmschutzwerte.Dichte w) {
            if (stamm == null) {
                return voll(welt, art, x, z, jetztMs, w);
            }
            if (!stamm.nah(welt, x, z, w.umkreis())) {
                return zaehle(welt, art, x, z, jetztMs, w) || stamm.ruhte();
            }
            return stamm.ruhte()
                    || voll(stamm.welt(), art, stamm.x(), stamm.z(), jetztMs, w)
                    || voll(welt, art, x, z, jetztMs, w);
        }

        private static void altere(ArrayDeque<long[]> liste, long jetztMs,
                                   Farmschutzwerte.Dichte w) {
            long fenster = w.minuten() * 60_000L;
            while (!liste.isEmpty() && jetztMs - liste.peekFirst()[2] > fenster) {
                liste.pollFirst();
            }
        }

        private static int nah(ArrayDeque<long[]> liste, int x, int z,
                               Farmschutzwerte.Dichte w) {
            long r2 = (long) w.umkreis() * w.umkreis();
            int nah = 0;
            for (Iterator<long[]> it = liste.iterator(); it.hasNext(); ) {
                long[] t = it.next();
                long dx = t[0] - x;
                long dz = t[1] - z;
                if (dx * dx + dz * dz <= r2) {
                    nah++;
                }
            }
            return nah;
        }

        /** Vergisst alles - beim Abschalten. */
        public void leere() {
            tode.clear();
        }
    }
}
