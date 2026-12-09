package de.freimarken.kern;

import java.util.List;

/**
 * Die Regeln der Bundesprojekte [07.12.2026, B2] - alles aus {@code bundesprojekte:} der
 * {@code config.yml}. Hier steht nur, was ohne Datei gilt - gleich der ausgelieferten Datei.
 *
 * @param an              ob gespendet werden kann
 * @param mindestspende   kleinere Spenden werden abgewiesen
 * @param bestaetigenAb   ab diesem Betrag erst ein Angebot, dann "bestaetigen"; 0 = nie
 * @param zielVon         das kleinste Ziel eines neuen Projekts
 * @param zielBis         das groesste Ziel eines neuen Projekts
 * @param hoechstensOffen so viele Projekte nehmen hoechstens zugleich Spenden
 * @param meilensteine    Prozente unter 100, bei denen allen angesagt wird (aufsteigend)
 * @param ansageAb        eine Einzelspende ab diesem Betrag wird angesagt; 0 = nie
 * @param titelStufen     ab welcher Summe ueber alle Projekte welcher Titel kommt
 * @param tafelBreite     die Zeilenbreite der Tafel in Pixeln
 * @param tafelSpender    so viele groesste Spender nennt die Tafel je Projekt
 */
public record Bundesprojektwerte(boolean an, long mindestspende, long bestaetigenAb,
                                 long zielVon, long zielBis, int hoechstensOffen,
                                 List<Integer> meilensteine, long ansageAb,
                                 List<Titelstufe> titelStufen, int tafelBreite,
                                 int tafelSpender) {

    /** Ab {@code ab} Mark Spenden insgesamt gibt es den Kosmetikposten {@code kosmetik}. */
    public record Titelstufe(long ab, String kosmetik) {
        public Titelstufe {
            if (ab <= 0L || kosmetik == null || kosmetik.isBlank()) {
                throw new IllegalArgumentException("Eine Titelstufe braucht ab > 0 und einen"
                        + " Posten");
            }
        }
    }

    /** Der groesste Geldwert, den die Datei tragen darf. */
    public static final long HOECHSTER_BETRAG = 1_000_000_000L;

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Bundesprojektwerte VORGABE = new Bundesprojektwerte(true, 100L,
            10_000L, 250_000L, 2_000_000L, 3, List.of(25, 50, 75), 0L,
            List.of(new Titelstufe(50_000L, "titel-goenner"),
                    new Titelstufe(250_000L, "titel-maezen"),
                    new Titelstufe(1_000_000L, "titel-stadtvater")),
            240, 5);

    public Bundesprojektwerte {
        if (mindestspende < 1L || bestaetigenAb < 0L || zielVon < 1L || zielBis < zielVon
                || hoechstensOffen < 1 || ansageAb < 0L || tafelSpender < 0) {
            throw new IllegalArgumentException("Ungueltige Werte der Bundesprojekte");
        }
        meilensteine = List.copyOf(meilensteine);
        titelStufen = List.copyOf(titelStufen);
        for (int m : meilensteine) {
            if (m <= 0 || m >= 100) {
                throw new IllegalArgumentException("Ein Meilenstein liegt zwischen 1 und 99: "
                        + m);
            }
        }
    }

    /** Ob dieser Betrag erst ein Angebot braucht. */
    public boolean brauchtBestaetigung(long betrag) {
        return bestaetigenAb > 0L && betrag >= bestaetigenAb;
    }
}
