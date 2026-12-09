package de.freimarken.kern;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Kauf, Ersatz und Reparatur der Spezialwerkzeuge [08.12.2026, E3, J5a] - beim
 * Werkzeugschmied, zum GENANNTEN Preis.
 *
 * <p>Ein Stueck je Art und Spieler, an den Kaeufer gebunden. Der Ersatz hebt die Generation:
 * Jedes alte Stueck ist danach erloschen. Die Abnutzung bleibt beim Ersatz stehen - sonst
 * waere der Ersatz eine billige Reparatur. Die Reparatur setzt die Abnutzung in der Ablage
 * auf 0 und bucht {@link Buchungsgrund#SCHMIED_REPARATUR} - EINE Reparatursenke.
 *
 * <p>Ablage und Abbuchung stehen in EINEM Zug, die Ablage bedingt auf den gelesenen Stand:
 * Ein zweites Bestaetigen zahlt nie ein zweites Mal.
 */
public final class Werkzeugbuch {

    /** Wie lange ein gelesenes Stueck gilt. */
    private static final long VERFALL_MS = 30_000L;
    private static final int HOECHSTZAHL = 1_000;

    /** Was der Schmied mit einem Spezialwerkzeug tut. */
    public enum Tat {
        KAUF, ERSATZ, REPARATUR
    }

    /** Was ein Angebot oder eine Buchung ergab. */
    public enum Bescheid {
        GUT, AUS, UNBEKANNTE_ART, SCHON_GEKAUFT, NICHT_GEKAUFT, UNBESCHAEDIGT, STEUERSCHULD, ZU_WENIG_GELD,
        NEUES_ANGEBOT, VERALTET, UNGEWISS
    }

    /** Ob ein Stueck in der Hand noch gilt. */
    public enum Gueltigkeit {
        /** Nummer, Art und Generation stimmen, und es gehoert dem, der es haelt. */
        GUELTIG,
        /** Ersetzt: die Generation ist aelter als die der Ablage - fuer jeden erloschen. */
        ERLOSCHEN,
        /** Es gehoert einem anderen - es tut fuer diesen nichts, bleibt aber bestehen. */
        FREMD,
        /**
         * Nichts Sicheres: keine Zeile (Betrieb ohne Datenbank nach einem Neustart), Art
         * oder Generation passen nicht, die Ablage antwortet nicht. Nie ein Grund zu
         * entfernen.
         */
        UNBEKANNT
    }

    /**
     * Die Marke am Gegenstand: Art, Nummer, Generation - als Text {@code art:nummer:gen}.
     */
    public record Marke(Werkzeugart art, long nummer, int generation) {

        public String text() {
            return art.schluessel() + ":" + nummer + ":" + generation;
        }

        /**
         * Liest eine Marke - nur Ziffern, ohne Vorzeichen; alles andere ist {@code null}.
         */
        public static Marke lies(String text) {
            if (text == null) {
                return null;
            }
            String[] teile = text.split(":", -1);
            if (teile.length != 3 || !ziffern(teile[1], 18) || !ziffern(teile[2], 9)) {
                return null;
            }
            Optional<Werkzeugart> art = Werkzeugart.von(teile[0]);
            long nummer = Long.parseLong(teile[1]);
            int generation = Integer.parseInt(teile[2]);
            if (art.isEmpty() || nummer < 1L || generation < 1) {
                return null;
            }
            return new Marke(art.get(), nummer, generation);
        }

        private static boolean ziffern(String s, int hoechstens) {
            if (s.isEmpty() || s.length() > hoechstens) {
                return false;
            }
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Ein Angebot - mit dem Stand, auf den es sich bezieht (Nummer, Generation, Abnutzung).
     * Nach einer Buchung traegt es den NEUEN Stand: Kauf die neue Nummer, Ersatz die neue
     * Generation - daraus macht der Schmied den Gegenstand.
     */
    public record Angebot(Bescheid bescheid, Tat tat, Werkzeugart art, long nummer,
                          int generation, int abnutzung, long preis) {
        public boolean gut() {
            return bescheid == Bescheid.GUT;
        }

        /** Die Marke des Stuecks, auf das sich das Angebot bezieht. */
        public Marke marke() {
            return new Marke(art, nummer, generation);
        }
    }

    private record Eintrag(Optional<Werkzeugablage.Stueck> stueck, long bis) {
    }

    private final Werkzeugablage ablage;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Werkzeugwerte> werte;
    private final Supplier<Instant> uhr;
    private final Map<Long, Eintrag> speicher = new ConcurrentHashMap<>();

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }
    public Werkzeugbuch(Werkzeugablage ablage, Kasse kasse, Zug zug,
                        Supplier<Werkzeugwerte> werte, Supplier<Instant> uhr) {
        if (ablage == null || kasse == null || zug == null || werte == null || uhr == null) {
            throw new IllegalArgumentException("Ablage, Kasse, Zug, Werte und Uhr sind Pflicht");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
    }

    public Werkzeugwerte werte() {
        return werte.get();
    }

    /** Das Stueck dieser Art, das der Spieler hat - leer, wenn keines. */
    public Optional<Werkzeugablage.Stueck> stueck(UUID spieler, Werkzeugart art) {
        return ablage.von(spieler).stream().filter(s -> s.art() == art).findFirst();
    }

    /** Leert den Zwischenspeicher - nach jeder Buchung, auch einer ungewissen. */
    public void leeren() {
        speicher.clear();
    }

    /**
     * Ob die Marke in der Hand von {@code wer} gilt. Liest aus dem Zwischenspeicher (30 s);
     * eine Stoerung der Ablage ist {@link Gueltigkeit#UNBEKANNT}.
     */
    public Gueltigkeit pruefe(UUID wer, Marke marke) {
        if (marke == null) {
            return Gueltigkeit.UNBEKANNT;
        }
        Optional<Werkzeugablage.Stueck> zeile;
        try {
            zeile = lies(marke.nummer());
        } catch (RuntimeException stoerung) {
            return Gueltigkeit.UNBEKANNT;
        }
        return gueltigkeit(zeile.orElse(null), wer, marke);
    }

    /** Die Regel ohne Ablage - paketweit sichtbar fuer die Probe. */
    static Gueltigkeit gueltigkeit(Werkzeugablage.Stueck zeile, UUID wer, Marke marke) {
        if (zeile == null || zeile.art() != marke.art()
                || marke.generation() > zeile.generation()) {
            return Gueltigkeit.UNBEKANNT;
        }
        if (marke.generation() < zeile.generation()) {
            return Gueltigkeit.ERLOSCHEN;
        }
        return zeile.besitzer().equals(wer) ? Gueltigkeit.GUELTIG : Gueltigkeit.FREMD;
    }

    private Optional<Werkzeugablage.Stueck> lies(long nummer) {
        long jetzt = System.currentTimeMillis();
        Eintrag e = speicher.get(nummer);
        if (e != null && jetzt < e.bis()) {
            return e.stueck();
        }
        if (speicher.size() >= HOECHSTZAHL) {
            speicher.values().removeIf(x -> x.bis() <= jetzt);
        }
        Optional<Werkzeugablage.Stueck> frisch = ablage.nummer(nummer);
        speicher.put(nummer, new Eintrag(frisch, jetzt + VERFALL_MS));
        return frisch;
    }

    /** Nennt den Preis - ohne zu buchen. */
    public Angebot biete(Tat tat, UUID spieler, Werkzeugart art) {
        Werkzeugwerte w = werte.get();
        if (!w.an()) {
            return new Angebot(Bescheid.AUS, tat, art, 0L, 0, 0, 0L);
        }
        if (art == null || w.art(art) == null) {
            return new Angebot(Bescheid.UNBEKANNTE_ART, tat, art, 0L, 0, 0, 0L);
        }
        Optional<Werkzeugablage.Stueck> hat = stueck(spieler, art);
        long preis;
        long nummer = hat.map(Werkzeugablage.Stueck::nummer).orElse(0L);
        int generation = hat.map(Werkzeugablage.Stueck::generation).orElse(0);
        int abnutzung = hat.map(Werkzeugablage.Stueck::abnutzung).orElse(0);
        switch (tat) {
            case KAUF -> {
                if (hat.isPresent()) {
                    return new Angebot(Bescheid.SCHON_GEKAUFT, tat, art, nummer, generation,
                            abnutzung, 0L);
                }
                preis = w.art(art).preis();
            }
            case ERSATZ -> {
                if (hat.isEmpty()) {
                    return new Angebot(Bescheid.NICHT_GEKAUFT, tat, art, 0L, 0, 0, 0L);
                }
                preis = w.ersatzpreis(art);
            }
            default -> {
                if (hat.isEmpty()) {
                    return new Angebot(Bescheid.NICHT_GEKAUFT, tat, art, 0L, 0, 0, 0L);
                }
                if (abnutzung <= 0) {
                    return new Angebot(Bescheid.UNBESCHAEDIGT, tat, art, nummer, generation,
                            abnutzung, 0L);
                }
                preis = w.reparaturpreis(art, abnutzung);
            }
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return new Angebot(Bescheid.STEUERSCHULD, tat, art, nummer, generation, abnutzung,
                    preis);
        }
        if (kasse.guthaben(spieler) < preis) {
            return new Angebot(Bescheid.ZU_WENIG_GELD, tat, art, nummer, generation, abnutzung,
                    preis);
        }
        return new Angebot(Bescheid.GUT, tat, art, nummer, generation, abnutzung, preis);
    }

    /**
     * Bucht zum GEMERKTEN Angebot. Hat sich Preis oder Stand seither geaendert (oder fehlt
     * das Angebot), kommt das neue zurueck und nichts ist gebucht.
     */
    public Angebot bezahle(UUID spieler, Tat tat, Werkzeugart art, Angebot gemerkt) {
        Angebot jetzt = biete(tat, spieler, art);
        if (!jetzt.gut()) {
            return jetzt;
        }
        if (gemerkt == null || !gemerkt.gut() || gemerkt.tat() != tat || gemerkt.art() != art
                || gemerkt.preis() != jetzt.preis() || gemerkt.nummer() != jetzt.nummer()
                || gemerkt.generation() != jetzt.generation()
                || gemerkt.abnutzung() != jetzt.abnutzung()) {
            return new Angebot(Bescheid.NEUES_ANGEBOT, tat, art, jetzt.nummer(),
                    jetzt.generation(), jetzt.abnutzung(), jetzt.preis());
        }
        Buchungsgrund grund = switch (tat) {
            case KAUF -> Buchungsgrund.WERKZEUG_KAUF;
            case ERSATZ -> Buchungsgrund.WERKZEUG_ERSATZ;
            case REPARATUR -> Buchungsgrund.SCHMIED_REPARATUR;
        };
        try {
            Angebot neu = zug.fuehreAus(() -> {
                Instant am = uhr.get();
                Angebot ergebnis;
                switch (tat) {
                    case KAUF -> {
                        long nummer = ablage.lege(spieler, art, am);
                        if (nummer < 1L) {
                            return null;
                        }
                        ergebnis = new Angebot(Bescheid.GUT, tat, art, nummer, 1, 0,
                                jetzt.preis());
                    }
                    case ERSATZ -> {
                        if (!ablage.ersetze(jetzt.nummer(), spieler, jetzt.generation(), am)) {
                            return null;
                        }
                        ergebnis = new Angebot(Bescheid.GUT, tat, art, jetzt.nummer(),
                                jetzt.generation() + 1, jetzt.abnutzung(), jetzt.preis());
                    }
                    default -> {
                        if (!ablage.repariere(jetzt.nummer(), spieler, jetzt.abnutzung(), am)) {
                            return null;
                        }
                        ergebnis = new Angebot(Bescheid.GUT, tat, art, jetzt.nummer(),
                                jetzt.generation(), 0, jetzt.preis());
                    }
                }
                if (jetzt.preis() > 0L && !kasse.abbuchen(spieler, jetzt.preis(), grund)) {
                    throw new IllegalStateException("Spezialwerkzeug nicht gedeckt trotz"
                            + " Pruefung: " + spieler);
                }
                return ergebnis;
            });
            return neu != null ? neu : new Angebot(Bescheid.VERALTET, tat, art, jetzt.nummer(),
                    jetzt.generation(), jetzt.abnutzung(), jetzt.preis());
        } catch (Zug.Ungewiss u) {
            leeren();
            return nachUngewiss(spieler, tat, art, jetzt);
        } finally {
            leeren();
        }
    }

    /**
     * Der Team-Weg [08.12.2026, F5]: ein Stueck OHNE Kasse und ohne Buchung - fuer den Fall
     * nach einem ungewissen Zug ("Zeile da, Stueck nicht geliefert") oder als Ersatz von Hand.
     * {@link Tat#KAUF} legt die Zeile an (Generation 1; eine vorhandene ist
     * {@link Bescheid#SCHON_GEKAUFT}), {@link Tat#ERSATZ} hebt die Generation um eins - das
     * alte Stueck ist danach erloschen. Derselbe Riegel wie {@link #bezahle}: die gelesene
     * Generation ist die Schranke beim Schreiben, danach wird der Zwischenspeicher geleert.
     * Den freien Platz prueft der Aufrufer VOR diesem Aufruf.
     */
    public Angebot teamGib(UUID spieler, Tat tat, Werkzeugart art) {
        if (spieler == null || tat == null || tat == Tat.REPARATUR) {
            throw new IllegalArgumentException("Team-Weg nur fuer Kauf oder Ersatz");
        }
        Werkzeugwerte w = werte.get();
        if (!w.an()) {
            return new Angebot(Bescheid.AUS, tat, art, 0L, 0, 0, 0L);
        }
        if (art == null || w.art(art) == null) {
            return new Angebot(Bescheid.UNBEKANNTE_ART, tat, art, 0L, 0, 0, 0L);
        }
        Optional<Werkzeugablage.Stueck> hat = stueck(spieler, art);
        if (tat == Tat.KAUF && hat.isPresent()) {
            return new Angebot(Bescheid.SCHON_GEKAUFT, tat, art, hat.get().nummer(),
                    hat.get().generation(), hat.get().abnutzung(), 0L);
        }
        if (tat == Tat.ERSATZ && hat.isEmpty()) {
            return new Angebot(Bescheid.NICHT_GEKAUFT, tat, art, 0L, 0, 0, 0L);
        }
        Angebot jetzt = new Angebot(Bescheid.GUT, tat, art,
                hat.map(Werkzeugablage.Stueck::nummer).orElse(0L),
                hat.map(Werkzeugablage.Stueck::generation).orElse(0),
                hat.map(Werkzeugablage.Stueck::abnutzung).orElse(0), 0L);
        try {
            Angebot neu = zug.fuehreAus(() -> {
                Instant am = uhr.get();
                if (tat == Tat.KAUF) {
                    long nummer = ablage.lege(spieler, art, am);
                    return nummer < 1L ? null
                            : new Angebot(Bescheid.GUT, tat, art, nummer, 1, 0, 0L);
                }
                return ablage.ersetze(jetzt.nummer(), spieler, jetzt.generation(), am)
                        ? new Angebot(Bescheid.GUT, tat, art, jetzt.nummer(),
                                jetzt.generation() + 1, jetzt.abnutzung(), 0L)
                        : null;
            });
            return neu != null ? neu : new Angebot(Bescheid.VERALTET, tat, art, jetzt.nummer(),
                    jetzt.generation(), jetzt.abnutzung(), 0L);
        } catch (Zug.Ungewiss u) {
            leeren();
            return nachUngewiss(spieler, tat, art, jetzt);
        } finally {
            leeren();
        }
    }

    /**
     * Nach einem ungewissen Zug [Gutachten J5a]: Ablage und Abbuchung stehen im SELBEN Zug -
     * also sagt die frisch gelesene Ablage, ob gebucht ist. Gebucht: dasselbe Ergebnis wie
     * nach einem guten Zug, der Schmied liefert also genau einmal (ein zweites Bestaetigen
     * trifft SCHON_GEKAUFT bzw. eine andere Generation). Unveraendert: {@link
     * Bescheid#VERALTET}, nichts gebucht, keine Sperre. Weder noch, oder das Nachlesen
     * scheitert auch: {@link Bescheid#UNGEWISS}.
     */
    private Angebot nachUngewiss(UUID spieler, Tat tat, Werkzeugart art, Angebot jetzt) {
        Angebot ungewiss = new Angebot(Bescheid.UNGEWISS, tat, art, jetzt.nummer(),
                jetzt.generation(), jetzt.abnutzung(), jetzt.preis());
        Werkzeugablage.Stueck nun;
        try {
            nun = stueck(spieler, art).orElse(null);
        } catch (RuntimeException stoerung) {
            return ungewiss;
        }
        Angebot veraltet = new Angebot(Bescheid.VERALTET, tat, art, jetzt.nummer(),
                jetzt.generation(), jetzt.abnutzung(), jetzt.preis());
        switch (tat) {
            case KAUF -> {
                if (nun == null) {
                    return veraltet;
                }
                return nun.generation() == 1 ? new Angebot(Bescheid.GUT, tat, art, nun.nummer(),
                        1, nun.abnutzung(), jetzt.preis()) : ungewiss;
            }
            case ERSATZ -> {
                if (nun == null || nun.nummer() != jetzt.nummer()) {
                    return ungewiss;
                }
                if (nun.generation() == jetzt.generation()) {
                    return veraltet;
                }
                return nun.generation() == jetzt.generation() + 1 ? new Angebot(Bescheid.GUT,
                        tat, art, nun.nummer(), nun.generation(), nun.abnutzung(),
                        jetzt.preis()) : ungewiss;
            }
            default -> {
                if (nun == null || nun.nummer() != jetzt.nummer()) {
                    return ungewiss;
                }
                if (nun.abnutzung() == jetzt.abnutzung()) {
                    return veraltet;
                }
                return nun.abnutzung() == 0 ? new Angebot(Bescheid.GUT, tat, art, nun.nummer(),
                        nun.generation(), 0, jetzt.preis()) : ungewiss;
            }
        }
    }

    /** Was eine Nutzung ergab [J6]. */
    public enum Nutzung {
        /** Gueltig, nicht stumpf, die Abnutzung steht in der Ablage - jetzt wirken. */
        GENUTZT,
        /** Gueltig, aber die Haltbarkeit ist aufgebraucht (oder es ist eben ersetzt). */
        STUMPF,
        /** Nicht seines, erloschen, unbekannt oder die Ablage antwortet nicht. */
        UNGUELTIG
    }

    /**
     * Das EINE Tor jeder Werkzeugfunktion [J6, Gutachten J5a]: erst {@link #pruefe} ==
     * {@link Gueltigkeit#GUELTIG}, dann die Abnutzung in die Ablage (bedingt auf Besitzer,
     * Generation und "noch nicht stumpf"), DANN darf die Funktion wirken. Stumpf heisst:
     * Das Werkzeug tut nichts bis zur Reparatur.
     *
     * @param mal so viele Nutzungen auf einmal (Laterne: 5 je Wegweisung), mindestens 1
     */
    public Nutzung nutze(UUID wer, Marke marke, int mal) {
        if (wer == null || marke == null || pruefe(wer, marke) != Gueltigkeit.GUELTIG) {
            return Nutzung.UNGUELTIG;
        }
        Werkzeugwerte.Art a = werte.get().art(marke.art());
        if (a == null) {
            return Nutzung.UNGUELTIG;
        }
        long punkte = (long) a.abnutzungJeNutzung() * Math.max(1, Math.min(mal, 1_000));
        try {
            if (punkte <= 0L) {
                Optional<Werkzeugablage.Stueck> zeile = lies(marke.nummer());
                return zeile.isPresent() && zeile.get().abnutzung() < a.haltbarkeit()
                        ? Nutzung.GENUTZT : Nutzung.STUMPF;
            }
            boolean genutzt = ablage.nutze(marke.nummer(), wer, marke.generation(),
                    (int) Math.min(punkte, a.haltbarkeit()), a.haltbarkeit(), uhr.get());
            return genutzt ? Nutzung.GENUTZT : Nutzung.STUMPF;
        } catch (RuntimeException stoerung) {
            return Nutzung.UNGUELTIG;
        } finally {
            speicher.remove(marke.nummer());
        }
    }
}
