package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Freischaltung der Drachenfluege [11.12.2026, E40] - einmal je Spieler in Goldmark
 * ({@link Buchungsgrund#MUENZHAUS_KAUF} ueber die {@link Goldkasse}), wie ein Goldmark-Muster
 * beim Schmied. Komfort und keine Kiste (Plan 8.3). Die Steuerschuld sperrt sie wie jeden
 * Kauf beim Bund; der einzelne Flug kostet danach Mark und laeuft als Reise
 * ({@code Reise}, Grund REISEKOSTEN) - dort fragt die Steuer nicht.
 *
 * <p>Reihenfolge: Schalter, schon frei, Preis wie gezeigt, Steuersperre, Guthaben, dann im
 * Zug erst die Zeile, dann das Abbuchen (ein Wurf nimmt die Zeile zurueck).
 */
public final class Drachenbuch {

    /** Was aus einem Angebot oder Kauf wird. */
    public enum Bescheid {
        /** Angebot steht bzw. freigeschaltet. */
        GUT,
        AUS,
        SCHON_FREI,
        NEUES_ANGEBOT,
        STEUERSCHULD,
        ZU_WENIG_GOLDMARK
    }

    /** Der Ausgang mit dem Preis in Goldmark. */
    public record Ergebnis(Bescheid bescheid, long preis) {
    }

    private final Drachenablage ablage;
    private final Goldkasse gold;
    private final Zug zug;
    private final Supplier<Drachenwerte> werte;
    private final Supplier<Instant> uhr;
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    public Drachenbuch(Drachenablage ablage, Goldkasse gold, Zug zug,
                       Supplier<Drachenwerte> werte, Supplier<Instant> uhr) {
        if (ablage == null || gold == null || zug == null || werte == null || uhr == null) {
            throw new IllegalArgumentException("Das Drachenbuch braucht alle Teile");
        }
        this.ablage = ablage;
        this.gold = gold;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
    }

    /** Die echte Sperre hereingeben - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Drachenwerte werte() {
        return werte.get();
    }

    /** Ob der Spieler fliegen darf - freigeschaltet oder die Freischaltung kostet nichts. */
    public boolean istFrei(UUID spieler) {
        return werte.get().freischaltGoldmark() == 0L || ablage.istFrei(spieler);
    }

    /** Nennt den Preis der Freischaltung - ohne zu buchen. */
    public Ergebnis biete(UUID spieler) {
        Drachenwerte w = werte.get();
        if (!w.an()) {
            return new Ergebnis(Bescheid.AUS, 0L);
        }
        if (istFrei(spieler)) {
            return new Ergebnis(Bescheid.SCHON_FREI, 0L);
        }
        return new Ergebnis(Bescheid.GUT, w.freischaltGoldmark());
    }

    /** Schaltet zum GENANNTEN Preis frei - genau einmal. */
    public Ergebnis schalteFrei(UUID spieler, long gezeigt) {
        Ergebnis neu = biete(spieler);
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        long preis = neu.preis();
        if (preis != gezeigt) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, preis);
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return new Ergebnis(Bescheid.STEUERSCHULD, preis);
        }
        // Die tragende Zeile: Der Speicherzug rollt nichts zurueck.
        if (gold.guthaben(spieler) < preis) {
            return new Ergebnis(Bescheid.ZU_WENIG_GOLDMARK, preis);
        }
        return zug.fuehreAus(() -> {
            if (!ablage.schalteFrei(new Drachenablage.Freischaltung(spieler, preis,
                    uhr.get()))) {
                return new Ergebnis(Bescheid.SCHON_FREI, preis);
            }
            if (!gold.abbuchen(spieler, preis, Buchungsgrund.MUENZHAUS_KAUF)) {
                // Wirft, damit der Zug die Zeile zuruecknimmt.
                throw new IllegalStateException("Drachenflug-Freischaltung nicht gedeckt trotz"
                        + " Pruefung: " + spieler);
            }
            return new Ergebnis(Bescheid.GUT, preis);
        });
    }
}
