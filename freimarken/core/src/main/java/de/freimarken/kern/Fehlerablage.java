package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Fehlerberichte liegen (Tabelle {@code fehlerberichte}). Eine Stoerung der Datenbank
 * kommt als {@link IllegalStateException}.
 */
public interface Fehlerablage {

    /** Legt einen offenen Bericht an und gibt ihn mit seiner Nummer zurueck. */
    Fehlerbericht lege(UUID melder, String text, String welt, int x, int y, int z,
                       String umgebung, Instant jetzt);

    /** Wie viele Berichte dieses Spielers noch nicht fertig bearbeitet sind. */
    int offeneVon(UUID melder);

    /** Wann er zuletzt berichtet hat. */
    Optional<Instant> letzterVon(UUID melder);

    /** Seine neuesten Berichte, der juengste zuerst. */
    List<Fehlerbericht> vonSpieler(UUID melder, int hoechstens);

    /**
     * Setzt Stand und Antwort. Der Melder steht mit in der Bedingung: Eine Nummer allein
     * koennte nach einem Neuaufbau der Datenbank einem anderen gehoeren.
     *
     * @param gelesen ob der Spieler davon nichts erfahren muss
     * @return ob es den Bericht gibt
     */
    boolean setze(long nummer, UUID melder, Fehlerstand stand, String antwort, boolean gelesen,
                  Instant jetzt);

    /** Berichte mit einer Neuigkeit, die der Spieler noch nicht gelesen hat, aelteste zuerst. */
    List<Fehlerbericht> ungelesen(UUID melder);

    /**
     * Vermerkt GENAU diese gelesene Fassung. Hat der Manager inzwischen etwas Neues gesetzt,
     * bleibt der Bericht ungelesen.
     */
    void vermerkeGelesen(Fehlerbericht gelesen);
}
