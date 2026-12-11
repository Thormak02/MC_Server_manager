package de.freimarken.paper;

import java.util.Set;

/**
 * Die zwei Saetze eines Themas im Mini-Wiki von {@code /hilfe} [10.12.2026, F32] - eine
 * offene Satzfamilie wie {@link Stationssatz}: Welche Themen es gibt, steht in der
 * {@code config.yml} unter {@code hilfe.themen}.
 *
 * <p>Pfad {@code hilfe.thema.<thema>.name} und {@code hilfe.thema.<thema>.text}. Fehlt
 * der Name, zeigt die Hilfe den Schluessel; fehlt der Text, steht nur die Befehlsliste
 * des Themas da. Die Startpruefung nennt beide Luecken.
 *
 * @param thema der Schluessel aus {@code hilfe.themen} - zugleich der Name der Wiki-Seite
 * @param teil  welcher der zwei Saetze gemeint ist
 */
record Hilfethema(String thema, Hilfethema.Teil teil) implements Satz {

    /** Die Vorsilbe - sie steht hier und in {@link Sprachschluessel} nirgends sonst. */
    static final String VORSILBE = "hilfe.thema.";

    /** Welche zwei Saetze ein Thema hat. */
    enum Teil {

        /** Wie das Thema heisst - ein WORT, das in die Zeilen eingesetzt wird. */
        NAME("name", Art.WORT),

        /** Die knappe Erklaerung - ein SATZ, mehrzeilig erlaubt. */
        TEXT("text", Art.SATZ);

        private final String nachsilbe;
        private final Art art;

        Teil(String nachsilbe, Art art) {
            this.nachsilbe = nachsilbe;
            this.art = art;
        }

        String nachsilbe() {
            return nachsilbe;
        }

        Art art() {
            return art;
        }
    }

    Hilfethema {
        if (!Hilfewerte.brauchbaresThema(thema)) {
            throw new IllegalArgumentException("Kein Thema: " + thema);
        }
        if (teil == null) {
            throw new IllegalArgumentException("Ein Hilfethema ohne Teil - Name oder Text");
        }
    }

    @Override
    public String pfad() {
        return VORSILBE + thema + "." + teil.nachsilbe();
    }

    @Override
    public Art art() {
        return teil.art();
    }

    @Override
    public Set<String> platzhalter() {
        return Set.of();
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }

    /** Ob dieser Pfad ein Hilfethema ist - fuer {@link Sprachschluessel}. */
    static boolean passt(String pfad) {
        if (pfad == null || !pfad.startsWith(VORSILBE)) {
            return false;
        }
        String rest = pfad.substring(VORSILBE.length());
        int punkt = rest.lastIndexOf('.');
        if (punkt <= 0 || !Hilfewerte.brauchbaresThema(rest.substring(0, punkt))) {
            return false;
        }
        String nachsilbe = rest.substring(punkt + 1);
        for (Teil teil : Teil.values()) {
            if (teil.nachsilbe().equals(nachsilbe)) {
                return true;
            }
        }
        return false;
    }

    /** Aus einem passenden Pfad wieder der Satz - siehe {@link #passt}. */
    static Hilfethema ausPfad(String pfad) {
        String rest = pfad.substring(VORSILBE.length());
        int punkt = rest.lastIndexOf('.');
        String nachsilbe = rest.substring(punkt + 1);
        for (Teil teil : Teil.values()) {
            if (teil.nachsilbe().equals(nachsilbe)) {
                return new Hilfethema(rest.substring(0, punkt), teil);
            }
        }
        throw new IllegalArgumentException(pfad + " ist kein Hilfethema");
    }
}
