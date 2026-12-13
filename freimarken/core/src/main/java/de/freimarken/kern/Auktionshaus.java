package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Die einfache Auktion [12.12.2026, H44, Nutzerentscheid 12.12.]: ein Stapel, ein
 * Mindestgebot, eine Laufzeit aus der Liste, wahlweise ein Sofortkaufpreis.
 *
 * <p><b>Geld genau einmal.</b> Jeder Schritt ist EIN {@link Zug}, und die Erlaubnis, Geld zu
 * bewegen, ist immer der bedingte Schreibzugriff auf die Auktionszeile
 * ({@link Auktionsablage#setzeGebot}, {@link Auktionsablage#entferne}):
 * <ul>
 *   <li><b>Bieten:</b> Das Gebot geht vom Bieter in die {@link Treuhand}; der bisher
 *       Hoechstbietende bekommt sein Gebot im SELBEN Zug aus der Treuhand zurueck. Zwei
 *       Gebote auf denselben Stand bekommen nie beide die Zeile.</li>
 *   <li><b>Ende:</b> Die Zeile wird bedingt geloescht; im selben Zug geht das Gebot aus der
 *       Treuhand an den Einsteller, die Marktgebuehr
 *       ({@code spielerhandel.marktgebuehr-prozent}, {@link Shopregel#gebuehrAuf}) als eigene
 *       Zeile wieder ab, und die Ware ins Abholfach des Hoechstbietenden. Ohne Gebot geht
 *       die Ware ins Abholfach des Einstellers. Das Abholfach ist der bestehende
 *       Zustellweg und wirkt auch, wenn der Empfaenger nicht da ist.</li>
 *   <li><b>Ungewiss:</b> Wird das Festschreiben ungewiss, liest das Haus die Zeile FRISCH
 *       und sagt, was es dort sieht - nie "nichts gebucht" ohne nachzusehen. Kann es nicht
 *       lesen, ist das Ergebnis {@code UNGEWISS} mit eigenem Satz. Die Abrechnung ist ohne
 *       Zutun wiederholbar: Ist die Zeile weg, ist sie abgerechnet.</li>
 * </ul>
 *
 * <p>Die Ware kennt der Kern nur als Text ({@link Abholgut}). Den Stapel aus der Hand nimmt
 * die Schicht darueber VOR {@link #stelleEin} und gibt ihn nur bei {@link Einstellung#gibZurueck()}
 * zurueck.
 *
 * <p>Nicht nebenlaeufig: Geboten und abgerechnet wird im Hauptfaden.
 */
public final class Auktionshaus {

    /** Wie die Herkunft im Abholfach lautet. Der Rest ist die Beschriftung der Ware. */
    public static final String HERKUNFT_GEWONNEN = "Auktion gewonnen";
    public static final String HERKUNFT_ZURUECK = "Auktion ohne Gebot";
    public static final String HERKUNFT_ZURUECKGEZOGEN = "Auktion zurueckgezogen";
    /** Nach Ungewiss beim Einstellen stand die Zeile nicht [H44 Behebung]. */
    public static final String HERKUNFT_NICHT_EINGESTELLT = "Auktion nicht eingestellt";

    /** Wie viele faellige Auktionen ein Lauf hoechstens abrechnet. */
    public static final int JE_LAUF = 20;
    /**
     * So viele gescheiterte Abrechnungen merkt sich das Haus hoechstens als "zurueckgestellt"
     * (der Merker waechst nie darueber)
     * [H44b]: Sie blockieren die Schlange nicht mehr - je Lauf werden sie erneut versucht, bis
     * die erste wieder scheitert, dahinter kommen JE_LAUF neue dran. Der Merker liegt im Speicher; nach einem Neustart
     * beginnt die Reihe von vorn, und das ist harmlos (eine abgerechnete Zeile ist weg).
     */
    static final int HOECHSTENS_ZURUECKGESTELLT = 200;

    /** Ausgang des Einstellens. */
    public enum Einstellung {
        EINGESTELLT,
        /** Auktionen sind abgeschaltet. */
        AUS,
        /** Die Art steht auf der Verbotsliste. */
        VERBOTEN,
        /** Die Laufzeit steht nicht in der Liste. */
        LAUFZEIT,
        /** Das Startgebot liegt unter dem kleinsten erlaubten. */
        STARTGEBOT,
        /** Sofortkauf ist aus, oder der Preis liegt nicht ueber dem Startgebot. */
        SOFORTKAUF,
        /** Der Spieler hat schon so viele Auktionen, wie er haben darf. */
        ZU_VIELE,
        /** Die Einstellgebuehr ist nicht gedeckt. */
        NICHT_GEDECKT,
        /**
         * Ungewiss, ob die Auktion steht; gesperrt nachgesehen steht sie nicht. Die Ware liegt
         * im Abholfach des Einstellers - NICHT wieder in der Hand [H44 Behebung].
         */
        ABGELEGT,
        /** Nichts ist geschehen - die Datenbank antwortete nicht. */
        GESTOERT,
        /** Unklar, ob die Auktion steht - die Ware bleibt beim Haus, das Protokoll nennt sie. */
        UNGEWISS;

        /** Ob die Schicht darueber den Stapel zurueckgeben muss. */
        public boolean gibZurueck() {
            return this != EINGESTELLT && this != UNGEWISS && this != ABGELEGT;
        }
    }

    /** Ausgang eines Gebots. */
    public enum Gebot {
        GEBOTEN,
        /** Das Gebot erreichte den Sofortkaufpreis: Die Auktion ist zu Ende. */
        SOFORT_GEKAUFT,
        AUS,
        /** Die Auktion gibt es nicht (mehr). */
        UNBEKANNT,
        /** Die Laufzeit ist um; abgerechnet wird gleich. */
        VORBEI,
        /** Auf die eigene Auktion wird nicht geboten. */
        EIGENE,
        /** Der Bieter teilt eine Adresse mit dem Einsteller (Zweitkonten-Erkennung). */
        ZWEITKONTO,
        /** Der Bieter ist schon der Hoechstbietende. */
        SCHON_HOECHSTER,
        /** Unter dem naechsten Mindestgebot. */
        ZU_NIEDRIG,
        NICHT_GEDECKT,
        /** Jemand war schneller; nichts ist gebucht. */
        VERALTET,
        /** Nichts ist gebucht - die Datenbank antwortete nicht. */
        GESTOERT,
        /** Unklar, ob gebucht - auch frisch nicht lesbar. */
        UNGEWISS
    }

    /** Ausgang des Zurueckziehens. */
    public enum Rueckzug {
        ZURUECKGEZOGEN, UNBEKANNT, FREMD, HAT_GEBOT, GESTOERT, UNGEWISS
    }

    /** Ausgang einer Abrechnung. */
    public enum Ende {
        VERKAUFT, ZURUECK, VERALTET, GESTOERT
    }

    /** Was ein Gebot ergab - mit dem Mindestgebot fuer den Satz bei {@link Gebot#ZU_NIEDRIG}. */
    public record Bescheid(Gebot gebot, long mindestens, Optional<Auktion> auktion,
                           Optional<Throwable> fehler) {
    }

    /** Was eine Abrechnung ergab. */
    public record Abschluss(Auktion auktion, Ende ende, long gebuehr,
                            Optional<Throwable> fehler) {
    }

    /** Ob zwei Konten eine Adresse teilen - die bestehende Zweitkonten-Erkennung. */
    public interface Zweitkonten extends BiPredicate<UUID, UUID> {
        Zweitkonten KEINE = (a, b) -> false;
    }

    private final Auktionsablage ablage;
    private final Kasse kasse;
    private final Treuhand treuhand;
    private final Abholablage abholfach;
    private final Zug zug;
    private volatile Zweitkonten zweitkonten = Zweitkonten.KEINE;
    private volatile Auktionswerte werte = Auktionswerte.VORGABE;
    private volatile int gebuehrProzent = Handelswerte.VORGABE.gebuehrProzent();
    /** Faellige, deren Abrechnung scheiterte [H44b] - nur im Hauptfaden benutzt. */
    private final java.util.Set<UUID> zurueckgestellt = new java.util.LinkedHashSet<>();

    public Auktionshaus(Auktionsablage ablage, Kasse kasse, Treuhand treuhand,
                        Abholablage abholfach, Zug zug) {
        this.ablage = Objects.requireNonNull(ablage);
        this.kasse = Objects.requireNonNull(kasse);
        this.treuhand = Objects.requireNonNull(treuhand);
        this.abholfach = Objects.requireNonNull(abholfach);
        this.zug = Objects.requireNonNull(zug);
    }

    /** Stellschrauben und Marktgebuehr - beim Start und beim Neuladen. */
    public void gibWerte(Auktionswerte neu, int marktgebuehrProzent) {
        if (!Shopregel.brauchbareGebuehr(marktgebuehrProzent)) {
            throw new IllegalArgumentException("Keine Gebuehr: " + marktgebuehrProzent);
        }
        this.werte = Objects.requireNonNull(neu);
        this.gebuehrProzent = marktgebuehrProzent;
    }

    public void gibZweitkonten(Zweitkonten erkennung) {
        this.zweitkonten = erkennung == null ? Zweitkonten.KEINE : erkennung;
    }

    public Auktionswerte werte() {
        return werte;
    }

    /** Die Marktgebuehr auf einen Erloes. */
    public long gebuehrAuf(long erloes) {
        return Shopregel.gebuehrAuf(erloes, gebuehrProzent);
    }

    /** Die laufenden Auktionen (ohne die abgelaufenen), das frueheste Ende zuerst. */
    public List<Auktion> laufende(Instant jetzt) {
        return ablage.alle().stream().filter(a -> !a.vorbei(jetzt)).toList();
    }

    public List<Auktion> vonEinsteller(UUID einsteller) {
        return ablage.vonEinsteller(einsteller);
    }

    public List<Auktion> mitGebotVon(UUID bieter) {
        return ablage.mitGebotVon(bieter);
    }

    public Optional<Auktion> lies(UUID kennung) {
        return ablage.lies(kennung);
    }

    /** Das kleinste naechste Gebot. */
    public long naechstesGebot(Auktion a) {
        return werte.naechstesGebot(a);
    }

    /** Das kleinste naechste Gebot eines Listenkopfs [H44b]. */
    public long naechstesGebot(Auktionskopf k) {
        return werte.naechstesGebot(k);
    }

    /** Eine Seite Listenkoepfe ohne Ware [H44b] - siehe {@link Auktionsablage#koepfe}. */
    public List<Auktionskopf> koepfe(Instant jetzt, UUID einsteller, UUID bieter, int ab,
                                     int anzahl) {
        return ablage.koepfe(jetzt, einsteller, bieter, ab, anzahl);
    }

    /**
     * Stellt einen Stapel ein. Die Schicht darueber hat ihn schon aus der Hand genommen und
     * gibt ihn bei {@link Einstellung#gibZurueck()} zurueck.
     *
     * @param kennung die vorher gewuerfelte Kennung - mit ihr wird bei Ungewiss nachgesehen
     */
    public Einstellung stelleEin(UUID kennung, UUID einsteller, Abholgut ware, String art,
                                 long startgebot, long sofortkauf, int laufzeitStunden,
                                 Instant jetzt) {
        Auktionswerte w = werte;
        if (!w.an()) {
            return Einstellung.AUS;
        }
        if (!w.erlaubt(art)) {
            return Einstellung.VERBOTEN;
        }
        if (!w.laufzeitenStunden().contains(laufzeitStunden)) {
            return Einstellung.LAUFZEIT;
        }
        if (startgebot < w.mindestStartgebot() || startgebot > Auktionswerte.HOECHSTER_BETRAG) {
            return Einstellung.STARTGEBOT;
        }
        if (sofortkauf != 0L && (!w.sofortkauf() || sofortkauf <= startgebot
                || sofortkauf > Auktionswerte.HOECHSTER_BETRAG)) {
            return Einstellung.SOFORTKAUF;
        }
        try {
            // Im try: Eine Auktion, die sich nicht bauen laesst, ist GESTOERT - der Stapel
            // geht zurueck, statt mit einem Wurf beim Haus zu bleiben.
            Auktion neu = new Auktion(kennung, einsteller, ware, art, startgebot, sofortkauf,
                    jetzt, jetzt.plus(Duration.ofHours(laufzeitStunden)), null, 0L);
            if (ablage.vonEinsteller(einsteller).size() >= w.hoechstensJeSpieler()) {
                return Einstellung.ZU_VIELE;
            }
            return zug.fuehreAus(() -> {
                if (w.einstellgebuehr() > 0L && !kasse.abbuchen(einsteller,
                        w.einstellgebuehr(), Buchungsgrund.AUKTION_EINSTELLGEBUEHR)) {
                    return Einstellung.NICHT_GEDECKT;
                }
                if (!ablage.lege(neu)) {
                    throw new IllegalStateException("Kennung schon vergeben: " + kennung);
                }
                return Einstellung.EINGESTELLT;
            });
        } catch (Zug.Ungewiss ungewiss) {
            return klaereEinstellung(kennung, einsteller, ware, jetzt);
        } catch (RuntimeException fehler) {
            return Einstellung.GESTOERT;
        }
    }

    /**
     * Nach Ungewiss beim Einstellen: in einem eigenen Zug SPERREND nachsehen. Ein nicht
     * sperrendes Lesen saehe die noch nicht festgeschriebene Zeile nicht (MVCC); GESTOERT gaebe
     * dann den Stapel zurueck, und kommt das commit doch an, steht derselbe Stapel auch in der
     * Auktion - doppelt. Das sperrende Lesen wartet auf commit oder rollback. Steht die Zeile
     * nicht, geht die Ware im selben Zug ins Abholfach des Einstellers, nie zurueck in die Hand.
     * Scheitert auch das, bleibt es UNGEWISS (Ware beim Haus, Protokoll) [H44 Behebung].
     */
    private Einstellung klaereEinstellung(UUID kennung, UUID einsteller, Abholgut ware,
                                          Instant jetzt) {
        boolean[] steht = {false};
        try {
            return zug.fuehreAus(() -> {
                if (ablage.liesGesperrt(kennung).isPresent()) {
                    steht[0] = true;
                    return Einstellung.EINGESTELLT;
                }
                abholfach.lege(einsteller, HERKUNFT_NICHT_EINGESTELLT, jetzt,
                        List.of(ware));
                return Einstellung.ABGELEGT;
            });
        } catch (RuntimeException auchDas) {
            // Gesperrt gesehen ist gesehen: Dieser Zug schrieb dann nichts, nur sein Ende hing.
            return steht[0] ? Einstellung.EINGESTELLT : Einstellung.UNGEWISS;
        }
    }

    /** Bietet {@code betrag} Mark. Erreicht er den Sofortkaufpreis, wird zu diesem gekauft. */
    public Bescheid biete(UUID bieter, UUID kennung, long betrag, Instant jetzt) {
        if (!werte.an()) {
            return nur(Gebot.AUS, 0L, null);
        }
        Optional<Auktion> gelesen;
        try {
            gelesen = ablage.lies(kennung);
        } catch (RuntimeException fehler) {
            return new Bescheid(Gebot.GESTOERT, 0L, Optional.empty(), Optional.of(fehler));
        }
        if (gelesen.isEmpty()) {
            return nur(Gebot.UNBEKANNT, 0L, null);
        }
        Auktion a = gelesen.get();
        if (a.vorbei(jetzt)) {
            return nur(Gebot.VORBEI, 0L, a);
        }
        if (a.einsteller().equals(bieter)) {
            return nur(Gebot.EIGENE, 0L, a);
        }
        if (bieter.equals(a.bieter())) {
            return nur(Gebot.SCHON_HOECHSTER, 0L, a);
        }
        try {
            if (zweitkonten.test(a.einsteller(), bieter)) {
                return nur(Gebot.ZWEITKONTO, 0L, a);
            }
        } catch (RuntimeException fehler) {
            return new Bescheid(Gebot.GESTOERT, 0L, Optional.of(a), Optional.of(fehler));
        }
        long mindestens = werte.naechstesGebot(a);
        boolean sofort = a.sofortkauf() > 0L && betrag >= a.sofortkauf();
        long zahlt = sofort ? a.sofortkauf() : betrag;
        if (!sofort && betrag < mindestens) {
            return nur(Gebot.ZU_NIEDRIG, mindestens, a);
        }
        try {
            Gebot g = zug.fuehreAus(() -> sofort ? sofortkauf(a, bieter, jetzt)
                    : gebot(a, bieter, zahlt));
            return nur(g, mindestens, a);
        } catch (Veraltet veraltet) {
            return nur(Gebot.VERALTET, mindestens, a);
        } catch (Zug.Ungewiss ungewiss) {
            return nachUngewiss(a, bieter, zahlt, sofort, mindestens, ungewiss);
        } catch (RuntimeException fehler) {
            return new Bescheid(Gebot.GESTOERT, mindestens, Optional.of(a), Optional.of(fehler));
        }
    }

    private Gebot gebot(Auktion a, UUID bieter, long betrag) {
        if (!kasse.abbuchen(bieter, betrag, Buchungsgrund.AUKTION_GEBOT)) {
            return Gebot.NICHT_GEDECKT;
        }
        if (!ablage.setzeGebot(a.kennung(), a.bieter(), a.gebot(), bieter, betrag)) {
            throw new Veraltet();
        }
        treuhand.einzahlen(betrag, Buchungsgrund.TREUHAND_EINGANG);
        gibZurueck(a);
        return Gebot.GEBOTEN;
    }

    private Gebot sofortkauf(Auktion a, UUID kaeufer, Instant jetzt) {
        long preis = a.sofortkauf();
        if (!kasse.abbuchen(kaeufer, preis, Buchungsgrund.AUKTION_GEBOT)) {
            return Gebot.NICHT_GEDECKT;
        }
        if (!ablage.entferne(a.kennung(), a.bieter(), a.gebot())) {
            throw new Veraltet();
        }
        gibZurueck(a);
        zahleAus(a.einsteller(), preis);
        abholfach.lege(kaeufer, HERKUNFT_GEWONNEN, jetzt, List.of(a.ware()));
        return Gebot.SOFORT_GEKAUFT;
    }

    /** Der bisher Hoechstbietende bekommt sein Gebot aus der Treuhand zurueck - im Zug. */
    private void gibZurueck(Auktion a) {
        if (a.bieter() == null) {
            return;
        }
        if (!treuhand.abbuchen(a.gebot(), Buchungsgrund.TREUHAND_AUSGANG)) {
            throw new IllegalStateException("Die Treuhand deckt das Gebot " + a.gebot()
                    + " der Auktion " + a.kennung() + " nicht");
        }
        kasse.gutschreiben(a.bieter(), a.gebot(), Buchungsgrund.AUKTION_UEBERBOTEN);
    }

    /** Erloes an den Einsteller, die Marktgebuehr als eigene Zeile wieder ab. */
    private long zahleAus(UUID einsteller, long erloes) {
        kasse.gutschreiben(einsteller, erloes, Buchungsgrund.AUKTION_ERLOES);
        long gebuehr = gebuehrAuf(erloes);
        if (gebuehr > 0L && !kasse.abbuchen(einsteller, gebuehr, Buchungsgrund.AUKTION_GEBUEHR)) {
            throw new IllegalStateException("Die Gebuehr " + gebuehr + " auf " + erloes
                    + " war nach der Gutschrift nicht gedeckt");
        }
        return gebuehr;
    }

    private Bescheid nachUngewiss(Auktion a, UUID bieter, long betrag, boolean sofort,
                                  long mindestens, Zug.Ungewiss ungewiss) {
        Optional<Auktion> frisch;
        try {
            frisch = ablage.lies(a.kennung());
        } catch (RuntimeException auchLesen) {
            ungewiss.addSuppressed(auchLesen);
            return new Bescheid(Gebot.UNGEWISS, mindestens, Optional.of(a),
                    Optional.of(ungewiss));
        }
        if (sofort) {
            // Die Zeile stand vorher; im Hauptfaden loescht sie nur dieser Zug.
            return frisch.isEmpty() ? nur(Gebot.SOFORT_GEKAUFT, mindestens, a)
                    : new Bescheid(Gebot.GESTOERT, mindestens, Optional.of(a),
                    Optional.of(ungewiss));
        }
        boolean steht = frisch.isPresent() && bieter.equals(frisch.get().bieter())
                && frisch.get().gebot() == betrag;
        return steht ? nur(Gebot.GEBOTEN, mindestens, a)
                : new Bescheid(Gebot.GESTOERT, mindestens, Optional.of(a), Optional.of(ungewiss));
    }

    /** Zieht eine Auktion OHNE Gebot zurueck; die Ware geht ins Abholfach. */
    public Rueckzug ziehZurueck(UUID einsteller, UUID kennung, Instant jetzt) {
        Optional<Auktion> gelesen;
        try {
            gelesen = ablage.lies(kennung);
        } catch (RuntimeException fehler) {
            return Rueckzug.GESTOERT;
        }
        if (gelesen.isEmpty()) {
            return Rueckzug.UNBEKANNT;
        }
        Auktion a = gelesen.get();
        if (!a.einsteller().equals(einsteller)) {
            return Rueckzug.FREMD;
        }
        if (a.bieter() != null) {
            return Rueckzug.HAT_GEBOT;
        }
        try {
            return zug.fuehreAus(() -> {
                if (!ablage.entferne(kennung, null, 0L)) {
                    return Rueckzug.HAT_GEBOT;
                }
                abholfach.lege(einsteller, HERKUNFT_ZURUECKGEZOGEN, jetzt, List.of(a.ware()));
                return Rueckzug.ZURUECKGEZOGEN;
            });
        } catch (Zug.Ungewiss ungewiss) {
            try {
                return ablage.lies(kennung).isEmpty() ? Rueckzug.ZURUECKGEZOGEN
                        : Rueckzug.GESTOERT;
            } catch (RuntimeException auchLesen) {
                return Rueckzug.UNGEWISS;
            }
        } catch (RuntimeException fehler) {
            return Rueckzug.GESTOERT;
        }
    }

    /**
     * Rechnet die abgelaufenen Auktionen ab - beim Start und im Takt. Wiederholbar: Was
     * abgerechnet ist, hat keine Zeile mehr; was scheiterte, steht beim naechsten Lauf wieder
     * an. Laeuft auch bei {@code an: false}, sonst laegen Ware und Gebote fest.
     */
    public List<Abschluss> rechneAb(Instant jetzt) {
        List<Auktion> faellig;
        try {
            // Die zurueckgestellten kommen dazu, damit hinter ihnen noch JE_LAUF neue Platz
            // haben [H44b, Abrechnungsschlange].
            faellig = ablage.faellig(jetzt, JE_LAUF
                    + Math.min(zurueckgestellt.size(), HOECHSTENS_ZURUECKGESTELLT));
        } catch (RuntimeException fehler) {
            return List.of();
        }
        List<Abschluss> ergebnis = new ArrayList<>();
        // Gescheiterte werden erneut versucht, bis die erste wieder scheitert - dann warten
        // die uebrigen bis zum naechsten Lauf; neue kommen bis JE_LAUF dran.
        boolean nochmal = true;
        int neue = 0;
        for (Auktion a : faellig) {
            boolean zurueck = zurueckgestellt.contains(a.kennung());
            if (zurueck ? !nochmal : neue >= JE_LAUF) {
                continue;
            }
            if (!zurueck) {
                neue++;
            }
            Abschluss abschluss = schliesse(a, jetzt);
            if (abschluss.ende() == Ende.GESTOERT) {
                if (zurueck || zurueckgestellt.size() < HOECHSTENS_ZURUECKGESTELLT) {
                    zurueckgestellt.add(a.kennung());
                }
                nochmal = nochmal && !zurueck;
            } else {
                zurueckgestellt.remove(a.kennung());
            }
            ergebnis.add(abschluss);
        }
        return ergebnis;
    }

    private Abschluss schliesse(Auktion a, Instant jetzt) {
        try {
            long[] gebuehr = {0L};
            Ende ende = zug.fuehreAus(() -> {
                if (!ablage.entferne(a.kennung(), a.bieter(), a.gebot())) {
                    return Ende.VERALTET;
                }
                if (a.bieter() == null) {
                    abholfach.lege(a.einsteller(), HERKUNFT_ZURUECK, jetzt, List.of(a.ware()));
                    return Ende.ZURUECK;
                }
                if (!treuhand.abbuchen(a.gebot(), Buchungsgrund.TREUHAND_AUSGANG)) {
                    throw new IllegalStateException("Die Treuhand deckt das Gebot "
                            + a.gebot() + " der Auktion " + a.kennung() + " nicht");
                }
                gebuehr[0] = zahleAus(a.einsteller(), a.gebot());
                abholfach.lege(a.bieter(), HERKUNFT_GEWONNEN, jetzt, List.of(a.ware()));
                return Ende.VERKAUFT;
            });
            return new Abschluss(a, ende, gebuehr[0], Optional.empty());
        } catch (RuntimeException fehler) {
            // Auch Ungewiss: Der naechste Lauf sieht nach - ist die Zeile weg, ist es erledigt.
            return new Abschluss(a, Ende.GESTOERT, 0L, Optional.of(fehler));
        }
    }

    private static Bescheid nur(Gebot g, long mindestens, Auktion a) {
        return new Bescheid(g, mindestens, Optional.ofNullable(a), Optional.empty());
    }

    /** Jemand war schneller - der Zug rollt zurueck, nichts ist gebucht. */
    private static final class Veraltet extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Veraltet() {
            super("Die Auktion hat sich inzwischen geaendert", null, false, false);
        }
    }
}
