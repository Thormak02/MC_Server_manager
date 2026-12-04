package de.freimarken.paper;

import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelskasse.Fall;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Bringt einen ungewissen Handel zu Ende: Jeden Takt fragt sie die {@link Handelskasse}, ob
 * die Datenbank wieder antwortet. Ein Mitfahrer des Spielzeittakts.
 */
final class Handelsklaerung {

    private final Handelskasse kasse;
    private final Function<UUID, String> name;
    private final LongFunction<String> betrag;
    private final Logger protokoll;

    /** Der offene Fall, wie er zuletzt gesehen wurde - auch einer aus dem vorigen Lauf. */
    private Optional<Fall> offen;

    Handelsklaerung(Handelskasse kasse, Function<UUID, String> name,
                    LongFunction<String> betrag, Logger protokoll) {
        this.kasse = kasse;
        this.name = name;
        this.betrag = betrag;
        this.protokoll = protokoll;
        this.offen = kasse.offen();
    }

    void imTakt() {
        kasse.klaere();
        sieheNach();
    }

    /** Auch nach jedem Handel gerufen: Er klaert den offenen Fall zuerst. */
    void sieheNach() {
        Optional<Fall> jetzt = kasse.offen();
        if (offen.isPresent() && !offen.equals(jetzt)) {
            protokoll.info("Der ungewisse Handel ist geklaert, gebuchte Zahlungen sind zurueck: "
                    + beschreibe(offen.get()));
        }
        offen = jetzt;
        kasse.nimmFehlbetraege().forEach((wer, fehlt) -> protokoll.warning(wer(wer)
                + " hatte das Geld aus dem ungewissen Handel schon ausgegeben. Der Zahler hat es"
                + " trotzdem zurueck, neu entstanden ist darum: " + betrag.apply(fehlt)));
    }

    /** Wie der offene Fall zu Ende geht - fuer das Protokoll. */
    String aussicht() {
        if (kasse.gemerkt()) {
            return "Ist die Zahlung gebucht, kommt sie von selbst zurueck, sobald die Datenbank"
                    + " antwortet - auch nach einem Neustart. ";
        }
        return "Ist die Zahlung gebucht, kommt sie von selbst zurueck, aber NUR solange der"
                + " Server laeuft. " + kasse.offen().map(this::vonHand).orElse("");
    }

    private String vonHand(Fall fall) {
        String ab = " mit id ueber " + fall.vorher();
        return "Danach von Hand, in der Tabelle buchungen: Steht bei " + wer(fall.zeuge())
                + " eine Zeile " + fall.zeichen().schluessel() + ab + " und keine "
                + fall.gegenzeichen().schluessel() + ab + ", dann "
                + fall.wege().stream().flatMap(weg -> Stream.of(
                        weg.an() == null ? "" : "ERST bei " + wer(weg.an()) + " "
                                + betrag.apply(weg.netto()) + " abziehen",
                        weg.von() == null ? "" : "dann " + wer(weg.von()) + " "
                                + betrag.apply(weg.betrag()) + " gutschreiben"))
                .filter(schritt -> !schritt.isEmpty()).collect(Collectors.joining(", "))
                + ". ";
    }

    /** Beim Abschalten, solange die Datenbank noch offen ist. */
    void beende() {
        imTakt();
        offen.ifPresent(fall -> {
            if (kasse.gemerkt()) {
                protokoll.warning("Ein ungewisser Handel wird nach dem naechsten Start geklaert: "
                        + beschreibe(fall));
            } else {
                protokoll.severe("EIN HANDEL IST NICHT GEKLAERT: " + beschreibe(fall)
                        + ". Die Ware ist geblieben. " + aussicht());
            }
        });
    }

    private String beschreibe(Fall fall) {
        return fall.wege().stream().map(weg -> wer(weg.von()) + " an " + wer(weg.an()) + " "
                + betrag.apply(weg.betrag())).collect(Collectors.joining("; "));
    }

    private String wer(UUID kennung) {
        return kennung == null ? "der Bund" : name.apply(kennung) + " (" + kennung + ")";
    }
}
