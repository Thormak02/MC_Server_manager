package de.freimarken.paper;

import java.util.List;

/**
 * Wer in welchem Ankunftshaus steht [R61b]. Fest im Programm wie die Haeuser selbst: Die
 * Figuren kommen mit dem Haus und verschwinden mit ihm, der Betreiber traegt nichts ein.
 */
final class Ankunftsfiguren {

    /** Das Ortsmenue, unter dem die Seiten gemeldet sind. */
    static final String MENUE = "ankunft";

    /** So beginnt jede Kennung - in {@code figuren:} steht keine, die so heisst. */
    static final String KENNUNG = "ankunft-";

    private Ankunftsfiguren() {
    }

    static Figurenliste.Figur figur(Ankunftshaus haus, Ankunftsort ort) {
        return switch (haus) {
            case MARKSTADT -> figur(haus, ort, "mason", "plains", "Parzellenmeisterin Hedwig");
            case HAFENWERDER -> figur(haus, ort, "fisherman", "swamp", "Hafenlotsin Frauke");
            case WOLKENWERDER -> figur(haus, ort, "cartographer", "snow", "Wolkenlotse Kaspar");
            case FREISTAEDTE -> figur(haus, ort, "librarian", "plains",
                    "Stadtschreiberin Adelheid");
            case HOCHWALD -> figur(haus, ort, "fletcher", "taiga", "Forstwart Eckbert");
            case KORNMARK -> figur(haus, ort, "farmer", "plains", "Feldhauptfrau Gesine");
            case STOLLENBERG -> figur(haus, ort, "toolsmith", "savanna", "Steigerin Barbara");
            case NETHER -> figur(haus, ort, "weaponsmith", "desert", "Kundschafter Falk");
            case END -> figur(haus, ort, "cleric", "snow", "Sternwart Leberecht");
            case VOGTEI -> figur(haus, ort, "armorer", "plains", "Vogt Sieghard");
        };
    }

    private static Figurenliste.Figur figur(Ankunftshaus haus, Ankunftsort ort, String beruf,
                                            String typ, String name) {
        return new Figurenliste.Figur(KENNUNG + haus.welt(), haus.welt(), ort.figurX(),
                ort.figurY(), ort.figurZ(), Ankunftsort.FIGUR_BLICK, beruf, typ, name, MENUE,
                List.of());
    }
}
