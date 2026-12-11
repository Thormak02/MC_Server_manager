package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Buendnisse zwischen Freistaedten [11.12.2026, A39] - Tabelle {@code buendnis_mitglied}
 * (Schema 109), je Mitgliedsstadt EINE Zeile.
 *
 * <p>Die Stadt steht mit ihrer KASSENKENNUNG darin, nie mit ihrer {@code id}: AUTO_INCREMENT
 * vergibt nach einem Neustart wieder, und eine neue Stadt erbte sonst die Mitgliedschaft einer
 * entfernten. Name und Fuehrung stehen in jeder Zeile des Buendnisses; geaendert wird je
 * Buendnis in EINER Anweisung. Der Primaerschluessel auf {@code stadt} ist die Regel "jede
 * Stadt hoechstens ein Buendnis".
 */
public interface Buendnisablage {

    /**
     * Eine Mitgliedsstadt.
     *
     * @param stadt      die Kassenkennung der Stadt
     * @param buendnis   die Kennung des Buendnisses - zugleich sein Kassenkonto
     * @param fuehrt     ob diese Stadt das Buendnis fuehrt; genau eine je Buendnis
     * @param eingezahlt was diese Stadt in die Buendniskasse gezahlt hat - der Schluessel
     *                   fuer die Verteilung bei der Aufloesung
     */
    record Mitglied(UUID stadt, UUID buendnis, String name, boolean fuehrt, long eingezahlt,
                    Instant seit) {

        public Mitglied {
            if (stadt == null || buendnis == null || name == null || seit == null) {
                throw new IllegalArgumentException("Ein Mitglied braucht Stadt, Buendnis,"
                        + " Name und Beitrittszeit");
            }
            if (eingezahlt < 0L) {
                throw new IllegalArgumentException("Eingezahlt ist nie negativ: " + eingezahlt);
            }
        }
    }

    /** Alle Mitglieder aller Buendnisse. */
    List<Mitglied> alle();

    /** Die Zeile dieser Stadt - leer, wenn sie in keinem Buendnis ist. */
    Optional<Mitglied> vonStadt(UUID stadt);

    /** Die Mitglieder eines Buendnisses, das aelteste zuerst. */
    List<Mitglied> mitglieder(UUID buendnis);

    /**
     * Traegt eine Stadt ein.
     *
     * @throws IllegalStateException wenn sie schon in einem Buendnis ist
     */
    void trageEin(Mitglied mitglied);

    /** Nimmt eine Stadt heraus; {@code false}, wenn sie in keinem war. */
    boolean trageAus(UUID stadt);

    /** Neuer Name fuer alle Zeilen des Buendnisses. */
    void benenne(UUID buendnis, String name);

    /** Diese Stadt fuehrt, alle anderen des Buendnisses nicht mehr. */
    void setzeFuehrung(UUID buendnis, UUID stadt);

    /** Erhoeht das Eingezahlte einer Stadt. */
    void zahleEin(UUID stadt, long betrag);
}
