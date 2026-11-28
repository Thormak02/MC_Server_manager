package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Verknuepfungscodes im Arbeitsspeicher - fuer den Betrieb ohne Datenbank und fuer
 * die Proben.
 *
 * <p><b>Ohne Datenbank kann die Spielerseite keinen Code lesen.</b> Diese Fassung haelt
 * den Vertrag trotzdem vollstaendig, damit {@code /verknuepfen} sich im fluechtigen
 * Betrieb genauso verhaelt wie im echten - ein Code, der hier ausgestellt wird, ist nur
 * nirgends einzuloesen. Die Startwarnung sagt es.
 *
 * <p><b>{@code synchronized} auf jeder Methode</b>, und hier nicht aus Vorsicht: Das
 * Ersetzen ist zwei Schritte (alten weg, neuen hinein) und muss als EINER erscheinen.
 */
public final class SpeicherVerknuepfungen implements Verknuepfablage {

    /** Je Spieler sein Code - die Wahrheit. */
    private final Map<UUID, Verknuepfeintrag> jeSpieler = new HashMap<>();

    /** Je Hash derselbe Eintrag - das Verzeichnis fuer die Frage der Seite. */
    private final Map<String, Verknuepfeintrag> jeHash = new HashMap<>();

    @Override
    public synchronized void ersetze(Verknuepfeintrag eintrag) {
        Verknuepfablage.pruefePflichten(eintrag);
        Verknuepfeintrag fremd = jeHash.get(eintrag.codeHash());
        if (fremd != null && !fremd.spieler().equals(eintrag.spieler())) {
            // ERST pruefen, dann aendern: Ein Wurf danach liesse den alten Code des
            // Ausstellenden schon geloescht zurueck - genau das, was MariaDB mit dem
            // rollback verhindert.
            throw new IllegalStateException("Der Hash gehoert schon einem anderen"
                    + " Spieler - es ist nichts geaendert.");
        }
        Verknuepfeintrag vorher = jeSpieler.remove(eintrag.spieler());
        if (vorher != null) {
            jeHash.remove(vorher.codeHash());
        }
        jeSpieler.put(eintrag.spieler(), eintrag);
        jeHash.put(eintrag.codeHash(), eintrag);
    }

    @Override
    public synchronized Optional<Verknuepfeintrag> vonSpieler(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        return Optional.ofNullable(jeSpieler.get(spieler));
    }

    @Override
    public synchronized Optional<Verknuepfeintrag> zuHash(String codeHash) {
        if (codeHash == null) {
            throw new IllegalArgumentException("Ohne Hash gibt es nichts zu lesen");
        }
        return Optional.ofNullable(jeHash.get(codeHash));
    }

    @Override
    public synchronized int raeumeAb(Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt ist nichts abgelaufen");
        }
        int weg = 0;
        var zeilen = jeSpieler.values().iterator();
        while (zeilen.hasNext()) {
            Verknuepfeintrag eintrag = zeilen.next();
            if (!eintrag.giltNoch(jetzt)) {
                zeilen.remove();
                jeHash.remove(eintrag.codeHash());
                weg++;
            }
        }
        return weg;
    }
}
