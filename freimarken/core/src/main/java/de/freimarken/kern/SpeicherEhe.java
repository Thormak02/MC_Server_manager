package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Die Ehen im Arbeitsspeicher [B39] - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherEhe implements Eheablage {

    private final Map<UUID, Ehe> ehen = new HashMap<>();
    private final Map<UUID, Heim> heime = new HashMap<>();
    private final Map<UUID, Vermerk> vermerke = new HashMap<>();

    @Override
    public synchronized Optional<Ehe> ehe(UUID spieler) {
        return Optional.ofNullable(ehen.get(spieler));
    }

    @Override
    public synchronized boolean schliesse(UUID a, UUID b, Instant seit) {
        // Pruefen und Schreiben in EINEM Schritt: Der Speicherzug rollt nichts zurueck.
        if (a == null || b == null || a.equals(b) || ehen.containsKey(a)
                || ehen.containsKey(b)) {
            return false;
        }
        ehen.put(a, new Ehe(a, b, seit, null, null));
        ehen.put(b, new Ehe(b, a, seit, null, null));
        return true;
    }

    @Override
    public synchronized boolean setzeScheidung(UUID spieler, UUID von, Instant ab) {
        Ehe ehe = ehen.get(spieler);
        if (ehe == null) {
            return false;
        }
        if (von == null) {
            ab = null;
        }
        ehen.put(ehe.spieler(), new Ehe(ehe.spieler(), ehe.partner(), ehe.seit(), von, ab));
        Ehe andere = ehen.get(ehe.partner());
        ehen.put(andere.spieler(), new Ehe(andere.spieler(), andere.partner(), andere.seit(),
                von, ab));
        return true;
    }

    @Override
    public synchronized boolean loese(UUID spieler, Instant am) {
        Ehe ehe = ehen.remove(spieler);
        if (ehe == null) {
            return false;
        }
        ehen.remove(ehe.partner());
        heime.remove(spieler);
        heime.remove(ehe.partner());
        vermerke.put(ehe.partner(), new Vermerk(ehe.partner(), spieler, am));
        return true;
    }

    @Override
    public synchronized Optional<Vermerk> vermerk(UUID spieler) {
        return Optional.ofNullable(vermerke.get(spieler));
    }

    @Override
    public synchronized boolean quittiere(UUID spieler) {
        return vermerke.remove(spieler) != null;
    }

    @Override
    public synchronized Optional<Heim> heim(UUID spieler) {
        return ehen.containsKey(spieler) ? Optional.ofNullable(heime.get(spieler))
                : Optional.empty();
    }

    @Override
    public synchronized boolean setzeHeim(UUID spieler, Heim heim) {
        Ehe ehe = ehen.get(spieler);
        if (ehe == null || heim == null) {
            return false;
        }
        heime.put(spieler, heim);
        heime.put(ehe.partner(), heim);
        return true;
    }
}
