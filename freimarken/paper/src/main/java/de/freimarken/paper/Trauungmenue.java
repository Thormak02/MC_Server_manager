package de.freimarken.paper;

import de.freimarken.kern.Ehebuch;
import de.freimarken.kern.Eheablage;
import de.freimarken.kern.Ehewerte;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Das Menue des Pfarrers in der Stadtkirche [11.12.2026, B39] - die Figur mit
 * {@code menue: trauung}. Eine Seite, je nach Stand: ledig (wie man sich verlobt), verlobt
 * (der Trauungsknopf mit Gebuehr und eigenem Anteil) oder verheiratet (mit wem und seit
 * wann). Der Trauungsknopf TIPPT {@code /heirat trauung bestaetigen <preis>} - gebucht wird
 * nur dort; hat ein Neuladen die Gebuehr geaendert, bucht der Befehl nicht.
 */
final class Trauungmenue {

    private final Ehebuch buch;
    private final Sprache sprache;
    private final Supplier<Instant> uhr;
    private final Supplier<ZoneId> zone;
    private final Function<UUID, String> namen;

    Trauungmenue(Ehebuch buch, Sprache sprache, Supplier<Instant> uhr, Supplier<ZoneId> zone,
                 Function<UUID, String> namen) {
        if (buch == null || sprache == null || uhr == null || zone == null || namen == null) {
            throw new IllegalArgumentException("Das Trauungsmenue braucht alle Teile");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.uhr = uhr;
        this.zone = zone;
        this.namen = namen;
    }

    /** Die Naht zum Ortsmenue: Zeichnen oder - bei Stoerung - eine Zeile im Chat. */
    Ortsmenues.Ortsseite alsOrtsseite() {
        return (wer, figur, seite) -> {
            Optional<Menuetafel> tafel = seite(wer.getUniqueId());
            if (tafel.isEmpty()) {
                sprache.bau(HeiratSatz.GESTOERT, 1L, Einsatz.keine()).forEach(wer::sendMessage);
                return null;
            }
            return tafel.get();
        };
    }

    /** Die eine Seite fuer diesen Spieler - leer bei einer Stoerung. */
    Optional<Menuetafel> seite(UUID wer) {
        try {
            Optional<Eheablage.Ehe> ehe = buch.ehe(wer);
            if (ehe.isPresent()) {
                Eheablage.Ehe e = ehe.get();
                return Optional.of(tafel(new Menuetafel.Eintrag(13,
                        HeiratSatz.MENUE_VERHEIRATET_NAME,
                        HeiratSatz.MENUE_VERHEIRATET_ERKLAERUNG, "golden_apple",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("name",
                                namen.apply(e.partner())).mit("seit", sprache.muster(
                                HeiratSatz.ZEIT_MUSTER).withZone(zone.get())
                                .format(e.seit())))));
            }
            Ehewerte w = buch.werte();
            Optional<Ehebuch.Verlobung> v = buch.verlobung(wer, uhr.get());
            if (v.isPresent() && w.an()) {
                return Optional.of(tafel(new Menuetafel.Eintrag(13,
                        HeiratSatz.MENUE_TRAUUNG_NAME, HeiratSatz.MENUE_TRAUUNG_ERKLAERUNG,
                        "poppy", new Menuetafel.Ziel.Befehl("heirat trauung bestaetigen "
                                + HeiratBefehle.anteil(w, v.get(), wer)),
                        Einsatz.von("name", namen.apply(v.get().anderer(wer)))
                                .mit("preis", sprache.betrag(w.trauungGebuehr()))
                                .mit("anteil", sprache.betrag(HeiratBefehle.anteil(w,
                                        v.get(), wer))))));
            }
            return Optional.of(tafel(new Menuetafel.Eintrag(13, HeiratSatz.MENUE_LEDIG_NAME,
                    HeiratSatz.MENUE_LEDIG_ERKLAERUNG, "book", new Menuetafel.Ziel.Nichts(),
                    Einsatz.keine())));
        } catch (RuntimeException fehler) {
            return Optional.empty();
        }
    }

    private static Menuetafel tafel(Menuetafel.Eintrag eintrag) {
        return new Menuetafel(HeiratSatz.MENUE_TITEL, 3, List.of(eintrag));
    }
}
