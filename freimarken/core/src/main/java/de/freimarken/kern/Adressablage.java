package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Welche Konten von welcher Adresse kamen [D40, Zweitkonten] - NUR als Hash.
 *
 * <p><b>Datensparsamkeit ist die Gestalt dieser Ablage:</b> Sie kennt keine Adresse, nur
 * den gesalzenen Hash aus {@link Adresshash}. Was laenger als die Aufbewahrungsfrist nicht
 * gesehen wurde, nimmt {@link #raeumeAuf} heraus.
 */
public interface Adressablage {

    /** Ein anderes Konto mit gemeinsamer Adresse. */
    record Eintrag(UUID spieler, Instant zuletzt) {
    }

    /** Laengster Hash (64 Hexzeichen, SHA-256). */
    int HASHLAENGE = 64;

    /**
     * Merkt, dass dieses Konto jetzt von dieser Adresse kam - ein zweites Mal erneuert nur
     * {@code zuletzt}.
     */
    void merke(String hash, UUID spieler, Instant jetzt);

    /**
     * Erneuert nur {@code zuletzt} eines SCHON VORHANDENEN Eintrags dieses Kontos mit
     * dieser Adresse und legt keinen neuen an [D41] - fuer das abgewiesene Anmelden eines
     * Gebannten: Sein Hash bleibt, solange er es versucht, eine neue Adresse wird nicht
     * gemerkt.
     *
     * @return ob es den Eintrag gab
     */
    boolean frische(String hash, UUID spieler, Instant jetzt);

    /**
     * Die ANDEREN Konten, die mindestens eine Adresse mit diesem teilen - jedes einmal,
     * mit dem juengsten {@code zuletzt}, die juengsten zuerst. Ohne das Konto selbst.
     */
    List<Eintrag> teilen(UUID spieler);

    /** Loescht hoechstens so viele Zeilen, deren {@code zuletzt} vor der Grenze liegt. */
    int raeumeAuf(Instant aelterAls, int hoechstens);

    /** Gemeinsame Pruefung fuer jede Umsetzung. */
    static void pruefe(String hash, UUID spieler) {
        if (hash == null || hash.isEmpty() || hash.length() > HASHLAENGE) {
            throw new IllegalArgumentException("Ein Adresshash hat 1 bis " + HASHLAENGE
                    + " Zeichen");
        }
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es keinen Eintrag");
        }
    }
}
