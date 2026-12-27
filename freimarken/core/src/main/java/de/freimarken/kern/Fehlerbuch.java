package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Regeln von {@code /bugreport} [27.12.2026]. Die Abklingzeit ist die von
 * {@code /melden}, gezaehlt wird getrennt: Wer einen Spieler gemeldet hat, kann sofort auch
 * einen Fehler melden. Die Hoechstzahl offener Berichte ist ein eigener Wert
 * ({@link Meldewerte#PFAD_HOECHSTE_BERICHTE}). Der Schalter
 * {@code moderation.melden.an} gilt hier nicht - abgestellt wird {@code /bugreport} ueber sein
 * Recht.
 */
public final class Fehlerbuch {

    /** So viele eigene Berichte zeigt {@code /bugreport}. */
    public static final int ZEILEN = 5;

    public enum Bescheid { ANGELEGT, TEXT_UNBRAUCHBAR, ABKLINGZEIT, ZU_VIELE_OFFENE, GESTOERT }

    /**
     * @param bericht nur bei ANGELEGT, sonst {@code null}
     * @param zahl    die Restsekunden bei ABKLINGZEIT, die Grenze bei ZU_VIELE_OFFENE
     */
    public record Entscheid(Bescheid bescheid, Fehlerbericht bericht, long zahl) {
    }

    private final Fehlerablage ablage;
    private final Supplier<Meldewerte> werte;

    public Fehlerbuch(Fehlerablage ablage, Supplier<Meldewerte> werte) {
        if (ablage == null || werte == null) {
            throw new IllegalArgumentException("Das Fehlerbuch braucht Ablage und Werte");
        }
        this.ablage = ablage;
        this.werte = werte;
    }

    public Entscheid melde(UUID melder, String text, String welt, int x, int y, int z,
                           String umgebung, Instant jetzt) {
        if (!Fehlerbericht.brauchbarerText(text)) {
            return new Entscheid(Bescheid.TEXT_UNBRAUCHBAR, null, 0L);
        }
        Meldewerte gelesen = werte.get();
        Meldewerte gueltig = gelesen == null ? Meldewerte.VORGABE : gelesen;
        try {
            long warten = gueltig.abklingzeitSekunden();
            long rest = ablage.letzterVon(melder)
                    // Eine Zeit in der Zukunft (verstellte Uhr) verlangt die volle Wartezeit.
                    .map(am -> warten - Math.max(0L, jetzt.getEpochSecond() - am.getEpochSecond()))
                    .orElse(0L);
            if (rest > 0L) {
                return new Entscheid(Bescheid.ABKLINGZEIT, null, rest);
            }
            int grenze = gueltig.hoechsteOffeneBerichte();
            if (ablage.offeneVon(melder) >= grenze) {
                return new Entscheid(Bescheid.ZU_VIELE_OFFENE, null, grenze);
            }
            return new Entscheid(Bescheid.ANGELEGT,
                    ablage.lege(melder, text, welt, x, y, z, umgebung, jetzt), 0L);
        } catch (IllegalStateException gestoert) {
            return new Entscheid(Bescheid.GESTOERT, null, 0L);
        }
    }

    /** Die eigenen Berichte, der neueste zuerst. */
    public List<Fehlerbericht> eigene(UUID melder) {
        return ablage.vonSpieler(melder, ZEILEN);
    }
}
