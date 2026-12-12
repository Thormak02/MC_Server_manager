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

    /**
     * Eine offene Einladung [12.12.2026, J42] - dauerhaft, damit sie einen Neustart
     * ueberlebt und einen abwesenden Stadtbesitzer beim naechsten Beitritt erreicht.
     *
     * @param ziel die Kasse der eingeladenen Stadt
     * @param buendnis die Kennung des einladenden Buendnisses
     * @param einladender wer eingeladen hat
     * @param besitzer der Besitzer der Zielstadt beim Einladen - nur fuer Hinweis und
     *                 Vorschlag; annehmen und ablehnen prueft den JETZIGEN Besitzer
     * @param bis bis wann sie gilt (ausschliesslich)
     */
    record Einladung(UUID ziel, UUID buendnis, UUID einladender, UUID besitzer, Instant bis) {

        public Einladung {
            if (ziel == null || buendnis == null || einladender == null || besitzer == null
                    || bis == null) {
                throw new IllegalArgumentException("Eine Einladung braucht Ziel, Buendnis,"
                        + " Einladenden, Besitzer und Frist");
            }
        }
    }

    /** Alle Einladungen, auch abgelaufene, nach Ziel und Buendnis geordnet. */
    List<Einladung> einladungen();

    /** Legt eine Einladung an oder ersetzt die desselben Buendnisses an dasselbe Ziel. */
    void ladeEin(Einladung einladung);

    /** Loescht die Einladung dieses Buendnisses an dieses Ziel; true, wenn es sie gab. */
    boolean loescheEinladung(UUID ziel, UUID buendnis);

    /** Loescht alle Einladungen an diese Stadt. */
    void loescheEinladungenAn(UUID ziel);

    /** Loescht alle Einladungen dieses Buendnisses. */
    void loescheEinladungenVon(UUID buendnis);

    /** Loescht jede Einladung mit {@code bis <= jetzt}; gibt die Zahl zurueck. */
    int loescheAbgelaufene(Instant jetzt);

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
