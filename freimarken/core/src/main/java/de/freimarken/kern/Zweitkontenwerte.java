package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code moderation.zweitkonten} [D40]: ob Adressen (gehasht) gemerkt werden, wie lange,
 * und ob das Team beim Beitritt einen Hinweis liest. KEINE Strafe von selbst.
 *
 * @param an                   ob gemerkt und gemeldet wird
 * @param aufbewahrungTage     Loeschfrist in Tagen, 1 bis {@link #LAENGSTE_FRIST}
 * @param hinweisBeimBeitritt  ob das Team beim Beitritt eines geteilten Kontos liest
 */
public record Zweitkontenwerte(boolean an, int aufbewahrungTage, boolean hinweisBeimBeitritt) {

    public static final String PFAD_AN = "moderation.zweitkonten.an";
    public static final String PFAD_FRIST = "moderation.zweitkonten.aufbewahrung-tage";
    public static final String PFAD_HINWEIS = "moderation.zweitkonten.hinweis-beim-beitritt";

    public static final int LAENGSTE_FRIST = 365;

    public static final Zweitkontenwerte VORGABE = new Zweitkontenwerte(true, 30, true);

    public Zweitkontenwerte {
        if (aufbewahrungTage < 1 || aufbewahrungTage > LAENGSTE_FRIST) {
            throw new IllegalArgumentException(PFAD_FRIST + " ist 1 bis " + LAENGSTE_FRIST
                    + ", nicht " + aufbewahrungTage);
        }
    }

    public List<String> ungereimtheiten() {
        List<String> saetze = new ArrayList<>();
        if (an && !hinweisBeimBeitritt) {
            saetze.add(PFAD_HINWEIS + " ist false - Adressen werden gemerkt, aber nur"
                    + " /zweitkonten zeigt sie.");
        }
        return List.copyOf(saetze);
    }

    public String rechenprobe() {
        return an ? "Zweitkonten: an, Loeschfrist " + aufbewahrungTage + " Tag(e), Hinweis"
                + " beim Beitritt " + (hinweisBeimBeitritt ? "an" : "aus") + "."
                : "Zweitkonten: aus - keine Adresse wird gemerkt.";
    }
}
