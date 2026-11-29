package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die zuletzt gesehenen Namen im Arbeitsspeicher - fuer den Betrieb ohne Datenbank und
 * fuer die Proben.
 *
 * <p><b>Vergisst beim Neustart, und das ist hier billig:</b> Der naechste Beitritt
 * schreibt den Namen neu. Ohne Datenbank gibt es ohnehin keine Spielerseite, die ihn
 * lesen koennte.
 *
 * <p>{@code synchronized} auf jeder Methode, damit ein Lesen nie die halbe Zeile eines
 * gleichzeitigen Schreibens sieht - dieselbe Linie wie {@link SpeicherAnmeldungen}.
 */
public final class SpeicherSpielernamen implements Namensablage {

    /** Je Spieler sein Eintrag - wer hier fehlt, ist nie beigetreten. */
    private final Map<UUID, Namenseintrag> namen = new HashMap<>();

    @Override
    public synchronized Optional<Namenseintrag> lies(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        return Optional.ofNullable(namen.get(spieler));
    }

    @Override
    public synchronized void schreibe(Namenseintrag eintrag) {
        Namensablage.pruefePflichten(eintrag);
        namen.put(eintrag.spieler(), eintrag);
    }

    @Override
    public synchronized boolean schreibeWennNeu(Namenseintrag eintrag) {
        Namensablage.pruefePflichten(eintrag);
        return namen.putIfAbsent(eintrag.spieler(), eintrag) == null;
    }
}
