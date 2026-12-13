package de.freimarken.kern;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Die Shopmeldung im Speicher [K44 Nacharbeit] - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherShopmeldungen implements Shopmeldeablage {

    private final Map<UUID, Shopmeldeart> arten = new ConcurrentHashMap<>();
    private final Map<UUID, Shopumsatz> umsaetze = new ConcurrentHashMap<>();

    @Override
    public Optional<Shopmeldeart> art(UUID spieler) {
        return spieler == null ? Optional.empty() : Optional.ofNullable(arten.get(spieler));
    }

    @Override
    public void setzeArt(UUID spieler, Shopmeldeart art) {
        if (spieler == null || art == null) {
            throw new IllegalArgumentException("Spieler und Art sind Pflicht");
        }
        arten.put(spieler, art);
    }

    @Override
    public void addiere(Map<UUID, Shopumsatz> neu) {
        if (neu == null) {
            throw new IllegalArgumentException("Ohne Umsaetze gibt es nichts zu addieren");
        }
        neu.forEach((spieler, umsatz) -> umsaetze.merge(spieler, umsatz, Shopumsatz::plus));
    }

    @Override
    public Shopumsatz nimm(UUID spieler) {
        if (spieler == null) {
            return Shopumsatz.LEER;
        }
        Shopumsatz da = umsaetze.remove(spieler);
        return da == null ? Shopumsatz.LEER : da;
    }
}
