package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festbuch;
import de.freimarken.kern.Festwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;

/**
 * Die Ansagen des Stadtfests [09.12.2026, E18, J3]: je Wechsel im Takt ({@link Festbuch#takt})
 * genau EINE Ansage an alle - Beginn mit dem Klicktext {@code /warp freistadt <name>}, Ende
 * ohne. Die Zeilen baut {@link #zeilen} ohne Server (Probe), gesendet wird an EINER Stelle.
 * Dazu [E23] die Ankuendigung bei der Buchung eines Fests mit Mindestvorlauf
 * ({@link #buchung}).
 */
final class Festansage {

    /** Der Befehl hinter dem Klicktext - derselbe Weg wie jede Reise in eine Freistadt. */
    static final String WARP = "/warp freistadt ";

    private final Sprache sprache;

    Festansage(Sprache sprache) {
        if (sprache == null) {
            throw new IllegalArgumentException("Die Festansage braucht die Sprache");
        }
        this.sprache = sprache;
    }

    /** Die Zeilen eines Wechsels: Beginn mit Klicktext, Ende ohne. */
    List<Component> zeilen(Festbuch.Wechsel wechsel) {
        String stadt = wechsel.fest().stadt();
        if (!wechsel.begonnen()) {
            return sprache.bau(StadtmenueSatz.FEST_ENDET, 1L, Einsatz.von("stadt", stadt));
        }
        List<Component> zeilen = new ArrayList<>(sprache.bau(StadtmenueSatz.FEST_BEGINNT, 1L,
                Einsatz.von("stadt", stadt).mit("paket", wechsel.fest().paket())));
        zeilen.add(Component.text("  ").append(sprache.eineZeile(StadtmenueSatz.FEST_HINREISEN,
                Einsatz.von("stadt", stadt)).clickEvent(ClickEvent.runCommand(WARP + stadt))));
        return List.copyOf(zeilen);
    }

    /**
     * Die Ankuendigung einer Buchung [E23] - leer, wenn das Paket keinen Mindestvorlauf hat
     * (oder nicht mehr in den Werten steht). Beginn als Uhrzeit ueber {@code uhrzeit}
     * (Stadtmenue.festZeit in zeit.zone).
     */
    List<Component> buchung(Festablage.Fest fest, Festwerte werte,
                            Function<Instant, String> uhrzeit) {
        if (!kuendigtAn(fest, werte)) {
            return List.of();
        }
        return sprache.bau(StadtmenueSatz.FEST_ANGEKUENDIGT, 1L, Einsatz.von("stadt",
                fest.stadt()).mit("paket", fest.paket()).mit("beginn",
                uhrzeit.apply(fest.beginn())));
    }

    /**
     * Hat die Buchung dieses Fests eine Ankuendigung an alle [E27]? Ja, wenn sein Paket in den
     * Werten steht und einen Mindestvorlauf hat - DIE EINE Regel fuer {@link #buchung}. Den
     * Hinweis an den Bucher loest nur {@link Festdrossel#gedrosselt} aus [E29].
     */
    static boolean kuendigtAn(Festablage.Fest fest, Festwerte werte) {
        Festwerte.Paket p = werte == null ? null : werte.pakete().get(fest.paket());
        return p != null && p.mindestVorlaufStunden() > 0;
    }

    /**
     * Die Absage eines angesagten Fests [E24] - OB sie hinausgeht, entscheidet allein die
     * {@link Festdrossel} [E25]: nur, wenn DIESES Fest angesagt wurde. Darum hier keine
     * Frage an den heutigen Paketwert; Stadt, Paket und Beginn stehen im Fest.
     */
    List<Component> absage(Festablage.Fest fest, Function<Instant, String> uhrzeit) {
        return sprache.bau(StadtmenueSatz.FEST_ABGESAGT_ANSAGE, 1L, Einsatz.von("stadt",
                fest.stadt()).mit("paket", fest.paket()).mit("beginn",
                uhrzeit.apply(fest.beginn())));
    }

    /** Die Erinnerung an ein Fest [E25] - ob und wann, entscheidet {@link Festdrossel}. */
    List<Component> erinnerung(Festablage.Fest fest, Function<Instant, String> uhrzeit) {
        return sprache.bau(StadtmenueSatz.FEST_ERINNERUNG_ANSAGE, 1L, Einsatz.von("stadt",
                fest.stadt()).mit("paket", fest.paket()).mit("beginn",
                uhrzeit.apply(fest.beginn())));
    }

    /** Die EINE Sendestelle: jede Zeile an jeden. */
    static void sende(Collection<? extends Player> an, List<Component> zeilen) {
        for (Player spieler : an) {
            zeilen.forEach(spieler::sendMessage);
        }
    }
}
