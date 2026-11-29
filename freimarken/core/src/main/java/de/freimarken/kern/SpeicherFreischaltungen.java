package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Freischaltungen und Gutscheine im Arbeitsspeicher - fuer den Betrieb ohne Datenbank und
 * fuer die Proben.
 *
 * <p><b>Ohne Datenbank kann der Manager keinen Beleg lesen.</b> Diese Fassung haelt den
 * Vertrag trotzdem vollstaendig, damit sich der Konsolenzweig und {@code /gutschein} im
 * fluechtigen Betrieb genauso verhalten wie im echten. Nach einem Neustart ist alles weg
 * - auch jeder offene Gutschein. Die Startwarnung sagt es.
 *
 * <p><b>{@code synchronized} auf jeder Methode</b>: Belegen und Einloesen sind je zwei
 * Schritte (pruefen, dann schreiben) und muessen als EINER erscheinen - sonst bekaemen
 * zwei gleichzeitige Einloesungen beide {@code true}.
 */
public final class SpeicherFreischaltungen implements Freischaltablage {

    private final Map<String, Freischaltbeleg> belege = new HashMap<>();

    private final Map<String, Gutschein> gutscheine = new HashMap<>();

    @Override
    public synchronized boolean belege(Freischaltbeleg beleg) {
        Freischaltablage.pruefePflichten(beleg);
        if (belege.containsKey(beleg.bestellung())) {
            return false;
        }
        boolean gutschein = beleg.art() == Freischaltbeleg.Art.GUTSCHEIN;
        if (gutschein && gutscheine.containsKey(beleg.codeHash())) {
            // ERST pruefen, dann aendern: Ein Wurf nach dem Eintragen des Belegs liesse
            // eine erledigte Bestellung ohne einloesbaren Gutschein zurueck - genau das,
            // was MariaDB mit dem rollback verhindert.
            throw new IllegalStateException("Der Gutscheincode gehoert schon einer"
                    + " anderen Bestellung - es ist nichts geaendert.");
        }
        belege.put(beleg.bestellung(), beleg);
        if (gutschein) {
            gutscheine.put(beleg.codeHash(), new Gutschein(beleg.codeHash(),
                    beleg.goldmark(), beleg.bestellung(), beleg.am(), null, null));
        }
        return true;
    }

    @Override
    public synchronized Optional<Freischaltbeleg> beleg(String bestellung) {
        if (bestellung == null) {
            throw new IllegalArgumentException("Ohne Bestellung gibt es nichts zu lesen");
        }
        return Optional.ofNullable(belege.get(bestellung));
    }

    @Override
    public synchronized Optional<Gutschein> gutschein(String codeHash) {
        if (codeHash == null) {
            throw new IllegalArgumentException("Ohne Hash gibt es nichts zu lesen");
        }
        return Optional.ofNullable(gutscheine.get(codeHash));
    }

    @Override
    public synchronized boolean beanspruche(String codeHash, UUID spieler, Instant am) {
        Freischaltablage.pruefePflichten(codeHash, spieler, am);
        Gutschein offen = gutscheine.get(codeHash);
        if (offen == null || offen.eingeloest()) {
            return false;
        }
        gutscheine.put(codeHash, new Gutschein(offen.codeHash(), offen.goldmark(),
                offen.bestellung(), offen.angelegtAm(), spieler, am));
        return true;
    }
}
