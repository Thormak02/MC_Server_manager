package de.freimarken.kern;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Die Ratsherren-Orte im Speicher [09.12.2026, E15]: einmal beim Start gelesen, beim
 * Versetzen und Abschalten erst in die Ablage, dann hier erneuert. Die Figurenrechnung
 * (auch je geladenem Chunk) fragt NUR diesen Speicher, nie die Datenbank.
 */
public final class Ratsherrorte {

    private final Ratsherrablage ablage;
    private final Map<Long, Ratsherrablage.Ratsherrort> orte = new ConcurrentHashMap<>();

    public Ratsherrorte(Ratsherrablage ablage) {
        if (ablage == null) {
            throw new IllegalArgumentException("Die Ratsherren-Orte brauchen eine Ablage");
        }
        this.ablage = ablage;
    }

    /** Ohne Ablage (Proben, kein Buch): ueberall der Vorgabeort. */
    public static Ratsherrorte leer() {
        return new Ratsherrorte(new SpeicherRatsherr());
    }

    /** Liest alle Orte neu - beim Start. Wirft, wenn die Ablage nicht lesbar ist. */
    public void lade() {
        Map<Long, Ratsherrablage.Ratsherrort> neu = ablage.alle();
        orte.clear();
        orte.putAll(neu);
    }

    /** Der Ort einer Stadt - ohne Eintrag der Vorgabeort, sichtbar. */
    public Ratsherrablage.Ratsherrort von(long stadtId) {
        return orte.getOrDefault(stadtId, Ratsherrablage.Ratsherrort.VORGABE);
    }

    /** Erst die Ablage, dann der Speicher; wirft die Ablage, bleibt der Speicher. */
    public void versetze(long stadtId, int x, int y, int z) {
        ablage.setzeOrt(stadtId, x, y, z);
        orte.put(stadtId, von(stadtId).hier(x, y, z));
    }

    /** Erst die Ablage, dann der Speicher; wirft die Ablage, bleibt der Speicher. */
    public void schalte(long stadtId, boolean aus) {
        ablage.setzeAus(stadtId, aus);
        orte.put(stadtId, von(stadtId).mitAus(aus));
    }

    /** Vergisst Staedte, die es nicht mehr gibt - die Zeile nimmt der Fremdschluessel mit. */
    public void behalteNur(Set<Long> stadtIds) {
        orte.keySet().retainAll(stadtIds);
    }
}
