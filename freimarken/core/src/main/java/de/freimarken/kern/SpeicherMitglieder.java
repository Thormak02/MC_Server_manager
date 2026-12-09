package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Mitgliedsrechte im Arbeitsspeicher - fuer den Betrieb ohne Datenbank und die Proben
 * [08.12.2026, Teil 8 M1].
 *
 * <p><b>Ohne Datenbank sieht der Manager keinen Beleg</b> und haelt an; nach einem
 * Neustart ist jedes Recht weg. Die Startwarnung sagt es. {@code synchronized} auf jeder
 * Methode: Pruefen und Schreiben muessen als EIN Schritt erscheinen.
 */
public final class SpeicherMitglieder implements Mitgliedsablage {

    private final Map<String, Mitgliedsbeleg> belege = new HashMap<>();

    private final Map<String, Mitgliedsrecht> rechte = new HashMap<>();

    @Override
    public synchronized Ergebnis setze(Mitgliedsbeleg beleg) {
        Mitgliedsablage.pruefePflichten(beleg);
        Mitgliedsbeleg da = belege.get(schluessel(beleg.beleg(), beleg.knoten()));
        if (da != null) {
            return da.spieler().equals(beleg.spieler()) && da.bis().equals(beleg.bis())
                    ? Ergebnis.GLEICH : Ergebnis.ABWEICHEND;
        }
        belege.put(schluessel(beleg.beleg(), beleg.knoten()), beleg);
        rechte.put(schluessel(beleg.spieler().toString(), beleg.knoten()),
                new Mitgliedsrecht(beleg.spieler(), beleg.knoten(), beleg.bis(),
                        beleg.beleg(), beleg.am()));
        return Ergebnis.NEU;
    }

    @Override
    public synchronized List<Mitgliedsrecht> gueltige(UUID spieler, Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt gilt nichts");
        }
        List<Mitgliedsrecht> gilt = new ArrayList<>();
        for (Mitgliedsrecht recht : alle(spieler)) {
            if (recht.giltAm(jetzt)) {
                gilt.add(recht);
            }
        }
        return List.copyOf(gilt);
    }

    @Override
    public synchronized List<Mitgliedsrecht> alle(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        List<Mitgliedsrecht> seine = new ArrayList<>();
        for (Mitgliedsrecht recht : rechte.values()) {
            if (recht.spieler().equals(spieler)) {
                seine.add(recht);
            }
        }
        seine.sort(Comparator.comparing(Mitgliedsrecht::knoten));
        return List.copyOf(seine);
    }

    /** Leerzeichen trennt: es steht in keinem Beleg, keiner Kennung und keinem Knoten. */
    private static String schluessel(String links, String knoten) {
        return links + " " + knoten;
    }
}
