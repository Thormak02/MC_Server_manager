package de.freimarken.kern;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Shopmeldung liegt [13.12.2026, K44 Nacharbeit, Schema 119 {@code shop_meldung}]:
 * je Spieler die gewaehlte {@link Shopmeldeart} und der noch nicht gemeldete
 * {@link Shopumsatz}. Eine eigene Schnittstelle - die vorhandenen Ablagen und ihre
 * Attrappen bleiben unberuehrt.
 */
public interface Shopmeldeablage {

    /** Die gewaehlte Art - leer, wenn der Spieler nie etwas eingestellt hat. */
    Optional<Shopmeldeart> art(UUID spieler);

    /** Setzt die Art (anlegen oder ersetzen); der gesammelte Umsatz bleibt stehen. */
    void setzeArt(UUID spieler, Shopmeldeart art);

    /**
     * Zaehlt gesammelte Umsaetze GEBUENDELT dazu (je Spieler aufaddieren, nie ersetzen) -
     * ein Aufruf je Takt, nicht je Handel.
     */
    void addiere(Map<UUID, Shopumsatz> umsaetze);

    /**
     * Nimmt den gesammelten Umsatz heraus: liefert ihn und zieht GENAU ihn ab. Was zwischen
     * Lesen und Abziehen dazukam, bleibt stehen. {@link Shopumsatz#LEER}, wenn nichts da ist.
     */
    Shopumsatz nimm(UUID spieler);
}
