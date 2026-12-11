package de.freimarken.kern;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Der Kauf der Verbrauchsware im Muenzhaus [10.12.2026, A31, A7 Stufe 2] - die EINE Stelle,
 * die Menue und {@code /vorrat kaufen} fragen. Bezahlt wird in GOLDMARK ueber die
 * {@link Goldkasse} mit {@link Buchungsgrund#MUENZHAUS_KAUF}, wie Kosmetik und Verzierung.
 *
 * <p>Die Reihenfolge der Pruefung: Muenzhaus offen, Ware an, Steuerschuld (ein Kauf beim
 * Bund), genannter Preis und genannte Ladungen gleich den geltenden [A33], Hoechstvorrat,
 * Guthaben. Erst dann der
 * {@link Zug}: Ladungen dazu, dann abbuchen - sagt die Kasse nein, wirft der Zug und nimmt
 * die Ladungen zurueck (Muster {@link Verzierungsbuch}). Das Guthaben VOR dem Zug ist die
 * tragende Zeile, denn {@code Speicherzug} rollt nichts zurueck.
 */
public final class Vorratskauf {

    /** Was aus einem Versuch wird. */
    public enum Bescheid {
        /** Das Muenzhaus ist zu. Nichts gebucht. */
        AUS,
        /** Diese Ware wird gerade nicht verkauft ({@code vorrat.<art>.an: false}). */
        WARE_AUS,
        /** Grundsteuerschuld - ein Kauf beim Bund. Nichts gebucht. */
        STEUERSCHULD,
        /**
         * Preis oder Ladungen je Packung haben sich seit dem Angebot geaendert (Neuladen).
         * Nichts gebucht.
         */
        NEUES_ANGEBOT,
        /** Eine Packung mehr laege ueber dem Hoechstvorrat. Nichts gebucht. */
        UEBER_HOECHSTVORRAT,
        /** Zu wenig Goldmark. Nichts gebucht. */
        ZU_WENIG_GOLDMARK,
        /** Alles stimmt, es fehlt nur die Bestaetigung - nur aus {@link #pruefe}. */
        BEREIT,
        /** Bezahlt, die Ladungen liegen im Vorrat. */
        GEKAUFT,
        /** Der Zug meldet ungewiss - vielleicht gebucht; das Team sieht nach. */
        UNGEWISS,
        /** Ablage oder Kasse warfen, der Zug ist zurueckgerollt - nichts gebucht. */
        GESTOERT
    }

    /**
     * @param bescheid was daraus wurde
     * @param art      die Ware
     * @param preis    Goldmark je Packung (der geltende)
     * @param ladungen Ladungen je Packung
     * @param bestand  Ladungen des Spielers - nach einem Kauf die danach (gelesen)
     * @param stoerung was warf, fuer das Protokoll
     */
    public record Entscheid(Bescheid bescheid, Vorratsart art, long preis, int ladungen,
                            int bestand, Optional<Throwable> stoerung) {
    }

    private final Vorratsbuch buch;
    private final Goldkasse gold;
    private final Zug zug;
    private final Supplier<Vorratswerte> werte;
    private final BooleanSupplier offen;
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /**
     * @param offen ob das Muenzhaus verkauft ({@code muenzhaus.an}) - beim Gebrauch gefragt
     */
    public Vorratskauf(Vorratsbuch buch, Goldkasse gold, Zug zug, Supplier<Vorratswerte> werte,
                       BooleanSupplier offen) {
        this.buch = Objects.requireNonNull(buch, "buch");
        this.gold = Objects.requireNonNull(gold, "gold");
        this.zug = Objects.requireNonNull(zug, "zug");
        this.werte = Objects.requireNonNull(werte, "werte");
        this.offen = Objects.requireNonNull(offen, "offen");
    }

    /** Die Grundsteuerschuld - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /** Das Buch, an dem dieser Kauf haengt - fuer Stand und Verbrauch. */
    public Vorratsbuch buch() {
        return buch;
    }

    /** Die geltenden Werte. */
    public Vorratswerte werte() {
        return werte.get();
    }

    /** Alles pruefen, nichts tun - das Angebot. */
    public Entscheid pruefe(UUID spieler, Vorratsart art) {
        return vorab(spieler, art, ware(art), -1L, -1);
    }

    /**
     * Eine Packung kaufen - nur an den Preis gebunden (die Ladungen gelten, wie sie sind).
     *
     * @param genannt der Preis, den der Spieler gesehen hat; unter 0 heisst: keiner genannt
     *                (der getippte Befehl, wie bei der Kosmetik)
     */
    public Entscheid kaufe(UUID spieler, Vorratsart art, long genannt) {
        return kaufe(spieler, art, genannt, -1);
    }

    /**
     * Eine Packung kaufen, gebunden an das gesehene Angebot [A33]: weicht der Preis ODER die
     * Zahl der Ladungen je Packung ab, wird nichts gebucht ({@link Bescheid#NEUES_ANGEBOT}).
     *
     * @param genannt          der gesehene Preis; unter 0: keiner genannt
     * @param genannteLadungen die gesehenen Ladungen je Packung; unter 0: keine genannt
     */
    public Entscheid kaufe(UUID spieler, Vorratsart art, long genannt, int genannteLadungen) {
        // EINMAL gelesen [35j-2]: der Deckel im Zug ist derselbe wie in der Pruefung.
        Vorratswerte.Ware ware = ware(art);
        Entscheid geprueft = vorab(spieler, art, ware, genannt, genannteLadungen);
        if (geprueft.bescheid() != Bescheid.BEREIT) {
            return geprueft;
        }
        long preis = geprueft.preis();
        int ladungen = geprueft.ladungen();
        int hoechst = ware.hoechstvorrat();
        try {
            OptionalInt danach = zug.fuehreAus(() -> {
                // Der Deckel IN der Ablage [35j-2]: die Pruefung oben las den Bestand ohne
                // Sperre, ein gleichzeitiger zweiter Kauf saehe denselben.
                OptionalInt neu = buch.fuegeHinzuHoechstens(spieler, art, ladungen, hoechst);
                if (neu.isEmpty()) {
                    return neu;
                }
                if (preis > 0L && !gold.abbuchen(spieler, preis, Buchungsgrund.MUENZHAUS_KAUF)) {
                    // Wirft, damit der Zug die Ladungen zuruecknimmt.
                    throw new IllegalStateException("Vorratskauf nicht gedeckt trotz"
                            + " Pruefung: " + spieler);
                }
                return neu;
            });
            if (danach.isEmpty()) {
                return new Entscheid(Bescheid.UEBER_HOECHSTVORRAT, art, preis, ladungen,
                        geprueft.bestand(), Optional.empty());
            }
            return new Entscheid(Bescheid.GEKAUFT, art, preis, ladungen, danach.getAsInt(),
                    Optional.empty());
        } catch (Zug.Ungewiss ungewiss) {
            return new Entscheid(Bescheid.UNGEWISS, art, preis, ladungen,
                    geprueft.bestand(), Optional.of(ungewiss));
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, art, preis, ladungen,
                    geprueft.bestand(), Optional.of(fehler));
        }
    }

    private Vorratswerte.Ware ware(Vorratsart art) {
        return werte.get().ware(Objects.requireNonNull(art, "art"));
    }

    private Entscheid vorab(UUID spieler, Vorratsart art, Vorratswerte.Ware ware, long genannt,
                            int genannteLadungen) {
        Objects.requireNonNull(spieler, "spieler");
        Objects.requireNonNull(art, "art");
        long preis = ware.preis();
        int ladungen = ware.ladungen();
        if (!offen.getAsBoolean()) {
            return new Entscheid(Bescheid.AUS, art, preis, ladungen, 0, Optional.empty());
        }
        if (!ware.an()) {
            return new Entscheid(Bescheid.WARE_AUS, art, preis, ladungen, 0, Optional.empty());
        }
        if (preis > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Entscheid(Bescheid.STEUERSCHULD, art, preis, ladungen, 0,
                    Optional.empty());
        }
        if ((genannt >= 0L && genannt != preis)
                || (genannteLadungen >= 0 && genannteLadungen != ladungen)) {
            return new Entscheid(Bescheid.NEUES_ANGEBOT, art, preis, ladungen, 0,
                    Optional.empty());
        }
        int bestand = buch.ladungen(spieler, art);
        if (ware.ueberDeckel(bestand)) {
            return new Entscheid(Bescheid.UEBER_HOECHSTVORRAT, art, preis, ladungen, bestand,
                    Optional.empty());
        }
        if (gold.guthaben(spieler) < preis) {
            return new Entscheid(Bescheid.ZU_WENIG_GOLDMARK, art, preis, ladungen, bestand,
                    Optional.empty());
        }
        return new Entscheid(Bescheid.BEREIT, art, preis, ladungen, bestand, Optional.empty());
    }
}
