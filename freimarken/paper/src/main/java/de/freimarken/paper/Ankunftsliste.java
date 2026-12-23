package de.freimarken.paper;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Abschnitt {@code ankunft:} - ob es Ankunftshaeuser gibt, und in welchen Welten
 * [R61a]. NUR BEIM START gelesen.
 *
 * <p>Die Vorgabe steht hier: Fehlt der Abschnitt - auf jedem Server, dessen config.yml
 * aelter ist -, sind alle zehn an. Gefragt wird nach den bekannten Namen und nicht nach den
 * Schluesseln der Datei; ein fremder Name bewirkt nichts.
 */
record Ankunftsliste(Set<Ankunftshaus> an, List<String> klagen) {

    private static final String AN = "ankunft.an";
    private static final String WELTEN = "ankunft.welten.";

    Ankunftsliste {
        an = Set.copyOf(an);
        klagen = List.copyOf(klagen);
    }

    static Ankunftsliste ausKonfiguration(ConfigurationSection datei) {
        List<String> klagen = new ArrayList<>();
        Set<Ankunftshaus> an = EnumSet.noneOf(Ankunftshaus.class);
        if (schalter(datei, AN, klagen)) {
            for (Ankunftshaus haus : Ankunftshaus.values()) {
                if (schalter(datei, WELTEN + haus.welt(), klagen)) {
                    an.add(haus);
                }
            }
        }
        return new Ankunftsliste(an, klagen);
    }

    /** Fehlt er, ist er an. Was kein true/false ist, wird genannt und gilt als an. */
    private static boolean schalter(ConfigurationSection datei, String pfad,
                                    List<String> klagen) {
        Object wert = datei.get(pfad);
        if (wert == null) {
            return true;
        }
        if (wert instanceof Boolean ja) {
            return ja;
        }
        klagen.add(pfad + ": \"" + wert + "\" ist weder true noch false - es gilt true.");
        return true;
    }

    /** Ob diese Welt ihr Haus bekommt. */
    boolean gilt(Ankunftshaus haus) {
        return an.contains(haus);
    }
}
