package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Die Funde im Arbeitsspeicher - ohne Datenbank und fuer die Proben.
 *
 * <p><b>Vergisst beim Neustart</b>, und das kostet hier Geld: Nach einem Neustart zahlt
 * jeder Fund noch einmal. Fuer einen Probelauf ist das tragbar; die Startwarnung sagt es.
 *
 * <p><b>{@code synchronized} auf jeder Methode</b>: {@link #merke} bildet seine Antwort aus
 * dem Vergleich mit dem Vorherigen, und an dieser Antwort haengt die Belohnung.
 */
public final class SpeicherFunde implements Fundablage {

    private final Map<UUID, Set<String>> gefunden = new HashMap<>();

    @Override
    public synchronized Set<String> gefunden(UUID spieler) {
        Fundablage.pruefePflichten(spieler);
        // Eine Kopie heraus: Wer die Menge veraenderte, aenderte den Stand, ohne durch
        // merke zu gehen - und damit ohne die Antwort "war es neu".
        return Set.copyOf(gefunden.getOrDefault(spieler, Set.of()));
    }

    @Override
    public synchronized boolean merke(UUID spieler, String stelle, Instant jetzt) {
        String name = Fundablage.pruefeUndNormalisiere(spieler, stelle, jetzt);
        return gefunden.computeIfAbsent(spieler, wer -> new LinkedHashSet<>()).add(name);
    }

    @Override
    public synchronized int vergiss(UUID spieler) {
        Fundablage.pruefePflichten(spieler);
        Set<String> weg = gefunden.remove(spieler);
        return weg == null ? 0 : weg.size();
    }
}
