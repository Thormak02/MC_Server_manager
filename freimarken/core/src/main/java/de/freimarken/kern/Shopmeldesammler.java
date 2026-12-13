package de.freimarken.kern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Die Shopbesitzer-Meldung ohne Server [13.12.2026, K44 Nacharbeit].
 *
 * <p><b>Am Handel keine Datenbank.</b> {@link #vermerke} laeuft im Hauptfaden an der EINEN
 * Stelle, an der ein Spielershop-Handel vollzogen ist, und fragt nur den Speicher: die Art
 * aus dem Merker (geladen beim Beitritt) und den offenen Umsatz in einer Tabelle.
 * Geschrieben wird GEBUENDELT in {@link #schreibe} - im Takt ausserhalb des Hauptfadens und
 * beim Herunterfahren. Scheitert das Schreiben, liegt alles wieder im Speicher.
 *
 * <p><b>Unbekannte Art</b> (Besitzer offline, Merker leer) heisst: sammeln. Ob er AUS
 * gewaehlt hat, entscheidet {@link #nimmFuerMeldung} beim Beitritt - dann wird verworfen.
 */
public final class Shopmeldesammler {

    /** Was am Handel mit der Meldung geschieht. */
    public enum Weg {
        /** Der Besitzer ist online und will jeden Handel sofort lesen - der Aufrufer sendet. */
        SOFORT,
        /** In den Sammelstand gelegt - kommt beim Beitritt oder im Takt. */
        GESAMMELT,
        /** Nichts: AUS gewaehlt oder nichts umgesetzt. */
        NICHTS
    }

    private final Shopmeldeablage ablage;
    private final Map<UUID, Shopumsatz> offen = new ConcurrentHashMap<>();
    private final Map<UUID, Shopmeldeart> bekannt = new ConcurrentHashMap<>();

    public Shopmeldesammler(Shopmeldeablage ablage) {
        if (ablage == null) {
            throw new IllegalArgumentException("Ohne Ablage gibt es keine Shopmeldung");
        }
        this.ablage = ablage;
    }

    /**
     * Der Handel ist vollzogen - was wird aus der Meldung? Nur Speicher, nie die Ablage.
     *
     * @param online ob der Besitzer gerade auf dem Server ist
     */
    public Weg vermerke(UUID besitzer, boolean online, Shopumsatz umsatz) {
        if (besitzer == null || umsatz == null) {
            throw new IllegalArgumentException("Besitzer und Umsatz sind Pflicht");
        }
        Shopmeldeart art = bekannt.get(besitzer);
        if (art == Shopmeldeart.AUS || umsatz.istLeer()) {
            return Weg.NICHTS;
        }
        if (art == Shopmeldeart.SOFORT && online) {
            return Weg.SOFORT;
        }
        offen.merge(besitzer, umsatz, Shopumsatz::plus);
        return Weg.GESAMMELT;
    }

    /** Die gemerkte Art - {@link Shopmeldeart#VORGABE}, solange nichts geladen ist. */
    public Shopmeldeart art(UUID spieler) {
        Shopmeldeart art = spieler == null ? null : bekannt.get(spieler);
        return art == null ? Shopmeldeart.VORGABE : art;
    }

    /** Beim Beitritt (ausserhalb des Hauptfadens): die Art aus der Ablage merken. */
    public Shopmeldeart lade(UUID spieler) {
        Shopmeldeart art = ablage.art(spieler).orElse(Shopmeldeart.VORGABE);
        bekannt.put(spieler, art);
        return art;
    }

    /** Beim Verlassen: den Merker vergessen - offline wird wieder gesammelt. */
    public void vergiss(UUID spieler) {
        if (spieler != null) {
            bekannt.remove(spieler);
        }
    }

    /** Der Spieler waehlt: erst die Ablage, dann der Merker - scheitert sie, bleibt alles. */
    public void setze(UUID spieler, Shopmeldeart art) {
        ablage.setzeArt(spieler, art);
        bekannt.put(spieler, art);
    }

    /**
     * Schreibt alles Gesammelte in EINEM Aufruf an die Ablage. Wirft sie, liegt jeder Betrag
     * wieder im Speicher (und der Wurf geht an den Aufrufer, der klagt).
     *
     * @return wie viele Besitzer geschrieben wurden
     */
    public int schreibe() {
        if (offen.isEmpty()) {
            return 0;
        }
        Map<UUID, Shopumsatz> stapel = new HashMap<>();
        for (UUID wer : new ArrayList<>(offen.keySet())) {
            Shopumsatz umsatz = offen.remove(wer);
            if (umsatz != null) {
                stapel.put(wer, umsatz);
            }
        }
        try {
            ablage.addiere(stapel);
        } catch (RuntimeException fehler) {
            stapel.forEach(this::zurueck);
            throw fehler;
        }
        return stapel.size();
    }

    /**
     * Fuer die Sammelmeldung (ausserhalb des Hauptfadens): erst schreiben, dann den Umsatz
     * dieses Spielers aus der Ablage nehmen. Hat er AUS gewaehlt, wird er verworfen.
     *
     * <p>{@code synchronized}: Beitritt und Takt koennen fuer denselben Spieler zugleich im
     * Hintergrund laufen - zwei Leser saehen denselben Stand und meldeten ihn doppelt.
     */
    public synchronized Shopumsatz nimmFuerMeldung(UUID spieler) {
        schreibe();
        Shopumsatz umsatz = ablage.nimm(spieler);
        return art(spieler) == Shopmeldeart.AUS ? Shopumsatz.LEER : umsatz;
    }

    /** Eine Meldung kam nicht an (Spieler schon weg): zurueck in den Sammelstand. */
    public void zurueck(UUID spieler, Shopumsatz umsatz) {
        if (spieler != null && umsatz != null && !umsatz.istLeer()) {
            offen.merge(spieler, umsatz, Shopumsatz::plus);
        }
    }
}
