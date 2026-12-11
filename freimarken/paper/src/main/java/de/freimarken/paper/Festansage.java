package de.freimarken.paper;

import de.freimarken.kern.Festablage;
import de.freimarken.kern.Festbuch;
import de.freimarken.kern.Festwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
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
        return ankuendigung(fest, uhrzeit);
    }

    /** Die Zeilen der Ankuendigung, ohne die Frage nach dem Paket [E31: auch fuers Nachholen]. */
    private List<Component> ankuendigung(Festablage.Fest fest, Function<Instant, String> uhrzeit) {
        return sprache.bau(StadtmenueSatz.FEST_ANGEKUENDIGT, 1L, Einsatz.von("stadt",
                fest.stadt()).mit("paket", fest.paket()).mit("beginn",
                uhrzeit.apply(fest.beginn())));
    }

    /**
     * [E31] DER HAKEN NACH DER BUCHUNG: erst die Zeilen, dann die Drossel, dann senden - und
     * ERST DANACH angesagt ({@link Festdrossel#gesendet}). Wirft {@code sende}, ist das Fest
     * nicht angesagt (die Absage bleibt still), und der Takt holt die Ankuendigung nach
     * ({@link #erinnere}). Gelingt es, steht nichts mehr aus - keine zweite Ansage.
     */
    void kuendige(Festablage.Fest fest, Festwerte werte, Festdrossel drossel,
                  Function<Instant, String> uhrzeit, Consumer<String> protokoll,
                  Consumer<List<Component>> sende) {
        // [E33] Zuerst die Buchungszeit - auch ohne Ankuendigung (Paket ohne Mindestvorlauf).
        drossel.gebucht(fest);
        List<Component> zeilen = buchung(fest, werte, uhrzeit);
        if (!zeilen.isEmpty() && drossel.buchung(fest, werte.ansageAbstandStunden(),
                protokoll)) {
            sende.accept(zeilen);
            drossel.gesendet(fest.id());
        }
    }

    /**
     * [E31] DER TAKT: erst nachholen, was ein Wurf liegen liess (mit seiner Art), dann die
     * Erinnerungen dieses Laufs - je Fest senden, DANACH gesendet. [E32] Jeder werfende
     * Nachholversuch zaehlt ({@link Festdrossel#fehlversuch}); am Deckel
     * {@code stadtfest.nachhol-versuche} ist die Ansage aufgegeben - EINE Zeile an
     * {@code klage}. [E33, Pruefer 31] JEDES Fest hat seinen eigenen Fang, in beiden Schleifen:
     * ein werfendes Fest nimmt den anderen den Takt nicht weg, und die Erinnerungen laufen
     * IMMER, auch wenn das Nachholen warf. Der erste Wurf unter dem Deckel geht erst am Ende
     * weiter (die uebrigen angehaengt) - fuer die Zeile des Plugins; was warf, steht aus und
     * kommt im naechsten Takt.
     */
    void erinnere(List<Festablage.Fest> offene, Festwerte werte, Festdrossel drossel,
                  Function<Instant, String> uhrzeit, Consumer<String> protokoll,
                  Consumer<String> klage, Consumer<List<Component>> sende) {
        List<RuntimeException> wuerfe = new ArrayList<>();
        for (Festdrossel.Nachholen n : drossel.nachzuholen(offene)) {
            try {
                sende.accept(n.erinnerung() ? erinnerung(n.fest(), uhrzeit)
                        : ankuendigung(n.fest(), uhrzeit));
                drossel.gesendet(n.fest().id());
            } catch (RuntimeException wurf) {
                // [E32] Gezaehlt wird nur ein echter Versuch; am Deckel EINE Zeile, kein Wurf.
                if (!drossel.fehlversuch(n.fest(), werte.nachholVersuche(), wurf, klage)) {
                    wuerfe.add(wurf);
                }
            }
        }
        for (Festablage.Fest f : drossel.erinnerungen(offene, werte, protokoll)) {
            try {
                sende.accept(erinnerung(f, uhrzeit));
                drossel.gesendet(f.id());
            } catch (RuntimeException wurf) {
                // Die Freigabe galt: steht aus, der naechste Takt holt es nach.
                wuerfe.add(wurf);
            }
        }
        if (wuerfe.isEmpty()) {
            return;
        }
        RuntimeException erster = wuerfe.get(0);
        for (RuntimeException w : wuerfe) {
            if (w != erster) {
                erster.addSuppressed(w);
            }
        }
        throw erster;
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

    /**
     * Die EINE Sendestelle: jede Zeile an jeden - [E32] mit einem Fang JE EMPFAENGER. Wirft
     * es bei einem Spieler, hoeren die uebrigen die Ansage trotzdem, und zwar einmal: Erreicht
     * sie mindestens einen, gilt sie als gesendet (EINE Zeile an {@code klage}, wer fehlt und
     * warum) und wird nicht nachgeholt - eine Empfaengerliste je Fest waere neuer Zustand, und
     * "wer fehlt" waere beim Nachholen auch, wer erst danach kam. Werfen ALLE, geht der erste
     * Wurf weiter (die uebrigen angehaengt): dann hat sie niemand, und das Nachholen greift
     * wie bisher. Ist niemand online, ist nichts zu tun.
     */
    static void sende(Collection<? extends Player> an, List<Component> zeilen,
                      Consumer<String> klage) {
        sende(an, zeilen, "Stadtfest-Ansage",
                "Sie gilt als gesendet und wird nicht nachgeholt.", klage);
    }

    /**
     * Dieselbe Sendestelle fuer jede Zeile an viele [A32-Befund, alle-wege]: Fang JE
     * EMPFAENGER; erreicht sie mindestens einen, EINE Zeile an {@code klage} (was, an wie
     * viele, wer fehlt, Fehlertyp, dann {@code folge}); werfen ALLE, geht der erste Wurf
     * weiter (die uebrigen angehaengt). Was ein Wurf fuer den Aufrufer bedeutet, entscheidet
     * er selbst.
     *
     * @param was   wie die Klage die Sendung nennt (zum Beispiel "Stadtfest-Ansage")
     * @param folge der Schlusssatz der Klage
     */
    static void sende(Collection<? extends Player> an, List<Component> zeilen, String was,
                      String folge, Consumer<String> klage) {
        int erreicht = 0;
        RuntimeException erster = null;
        List<String> fehlt = new ArrayList<>();
        for (Player spieler : an) {
            try {
                zeilen.forEach(spieler::sendMessage);
                erreicht++;
            } catch (RuntimeException wurf) {
                if (erster == null) {
                    erster = wurf;
                } else if (wurf != erster) {
                    erster.addSuppressed(wurf);
                }
                fehlt.add(spieler.getName());
            }
        }
        if (erster == null) {
            return;
        }
        if (erreicht == 0) {
            throw erster;
        }
        klage.accept(was + " an " + erreicht + " von " + (erreicht + fehlt.size())
                + " Spielern - nicht an " + String.join(", ", fehlt) + " ("
                + erster.getClass().getSimpleName() + ": " + erster.getMessage()
                + "). " + folge);
    }
}
