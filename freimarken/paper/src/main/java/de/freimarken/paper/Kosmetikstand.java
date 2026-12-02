package de.freimarken.paper;

import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Namensbild;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.Style;
import org.bukkit.entity.Player;

/**
 * Was jeder anwesende Spieler gerade am Namen traegt - fertig gebaut, fuer den Chatfaden
 * lesbar (Plan 15 Zeile 18a). Dazu seit K6 seine Laufspur und sein Beitrittsfeuerwerk: Die
 * Spurwache fragt bei jedem Schritt, die Feuerwerkswache beim Zuenden, und keine von beiden
 * fragt die Ablage.
 *
 * <p><b>Geschrieben wird nur im Hauptfaden, gelesen auch im Chatfaden.</b> Die Chatwache
 * laeuft nebenlaeufig und fragt NUR diese Karte - nie die Ablage, denn es gibt genau eine
 * Datenbankverbindung, und die gehoert dem Hauptfaden. Darum eine nebenlaeufige Karte und
 * ein unveraenderlicher {@link Schnappschuss}: Der Chatfaden sieht den alten oder den
 * neuen, nie einen halben.
 *
 * <p><b>Gelesen wird beim Beitritt, nach jedem Kauf, Anlegen und Ablegen (ueber den
 * {@code Kosmetikwandel}), beim Neuladen und beim Start fuer alle, die schon da sind.</b>
 * Einen Takt gibt es nicht: Gekauftes laeuft nicht ab, und die Mitgliedschaft verleiht
 * nichts.
 *
 * <p><b>Wer nichts traegt, wird nicht angefasst</b> - kein Anzeigename, keine Tabliste,
 * kein Team, kein Renderer. Fuer alle anderen Spieler bleibt das Bild, wie es ohne dieses
 * Plugin waere. Wer etwas abgelegt hat, wird einmal zurueckgesetzt.
 */
final class Kosmetikstand {

    /**
     * Was ein Spieler am Namen und im Chat zeigt - alles schon gebaut.
     *
     * @param titel        der Titel vor dem Namen, oder {@code Component.empty()}
     * @param name         der Name in seiner Namensfarbe, mit Hinweis und Einfuegen
     * @param chatfarbe    die Farbe seiner Nachrichten
     * @param anzeigename  der Anzeigename - nur mit Namensfarbe, ohne Titel
     * @param tabliste     sein Name in der Tabliste - nur mit Titel oder Namensfarbe
     * @param kopf         was ueber dem Kopf vor dem Namen steht - nur mit Titel oder
     *                     Namensfarbe
     * @param kopffarbe    die Namensfarbe als einer der sechzehn Namen, fuer das Team
     * @param laufspur     die Laufspur, die beim Gehen gezeichnet wird [K6]
     * @param beitrittsfeuerwerk das Feuerwerk, das kurz nach dem Beitritt zuendet [K6]
     */
    record Schnappschuss(Component titel, Component name, Optional<Style> chatfarbe,
                         Optional<Component> anzeigename, Optional<Component> tabliste,
                         Optional<Component> kopf, Optional<String> kopffarbe,
                         Optional<Kosmetikposten.Laufspur> laufspur,
                         Optional<Kosmetikposten.Feuerwerk> beitrittsfeuerwerk) {

        /** Titel oder Namensfarbe - dann steht etwas am Namen. */
        boolean amNamen() {
            return kopf.isPresent();
        }

        /** Etwas, das die Chatzeile veraendert. */
        boolean imChat() {
            return amNamen() || chatfarbe.isPresent();
        }
    }

    private final Map<UUID, Schnappschuss> stand = new ConcurrentHashMap<>();
    private final Kosmetikablage ablage;
    private final Supplier<Kosmetikwerte> werte;
    private final Sprache sprache;
    private final Namensschild schild;
    private final Function<UUID, Player> spielerVon;
    private final Supplier<? extends Collection<? extends Player>> anwesende;
    private final Logger protokoll;

    /**
     * @param werte      die Kosmetik, die GILT - beim Gebrauch gefragt, damit ein
     *                   Neuladen sofort wirkt
     * @param spielerVon der anwesende Spieler zu einer Kennung, oder {@code null}
     * @param anwesende  alle, die gerade da sind
     */
    Kosmetikstand(Kosmetikablage ablage, Supplier<Kosmetikwerte> werte, Sprache sprache,
                  Namensschild schild, Function<UUID, Player> spielerVon,
                  Supplier<? extends Collection<? extends Player>> anwesende,
                  Logger protokoll) {
        if (ablage == null || werte == null || sprache == null || schild == null
                || spielerVon == null || anwesende == null || protokoll == null) {
            throw new IllegalArgumentException("Der Kosmetikstand braucht Ablage, Werte,"
                    + " Sprache, Namensschild, Spieler, Anwesende und Protokoll");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.sprache = sprache;
        this.schild = schild;
        this.spielerVon = spielerVon;
        this.anwesende = anwesende;
        this.protokoll = protokoll;
    }

    /** Was dieser Spieler zeigt - leer, wenn er nichts traegt. Auch fuer den Chatfaden. */
    Optional<Schnappschuss> bild(UUID wer) {
        return wer == null ? Optional.empty() : Optional.ofNullable(stand.get(wer));
    }

    /**
     * Liest neu, was dieser Spieler traegt - nach einem Kauf, Anlegen oder Ablegen.
     *
     * <p>Ist er nicht da, wird nur vergessen: Gezeigt wird beim naechsten Beitritt.
     */
    void erneuere(UUID wer) {
        Player spieler = spielerVon.apply(wer);
        if (spieler == null) {
            stand.remove(wer);
            return;
        }
        erneuere(spieler);
    }

    /**
     * Liest neu, was dieser Spieler traegt, und setzt es am Namen.
     *
     * <p>Ein Fehler beim Lesen laesst stehen, was er zuletzt zeigte, und sagt es mit dem
     * Typnamen: Eine schweigende Datenbank und ein Fehler im Plugin sehen sonst gleich aus.
     */
    void erneuere(Player spieler) {
        UUID wer = spieler.getUniqueId();
        Kosmetikwerte gilt = werte.get();
        Optional<Schnappschuss> neu;
        try {
            neu = schnappschuss(spieler, Namensbild.aus(ablage.auswahl(wer), gilt));
        } catch (RuntimeException fehler) {
            protokoll.warning("Kosmetik von " + spieler.getName() + " (" + wer + ") liess"
                    + " sich nicht lesen - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Am Namen bleibt, was zuletzt zu sehen war;"
                    + " der naechste Beitritt oder Kauf liest neu.");
            return;
        }
        Schnappschuss alt = neu.isPresent() ? stand.put(wer, neu.get()) : stand.remove(wer);
        try {
            if (neu.isPresent() && neu.get().amNamen()) {
                schild.zeige(spieler, neu.get(), gilt.anzeige());
            } else if (alt != null && alt.amNamen()) {
                schild.raeume(spieler);
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Der Name von " + spieler.getName() + " (" + wer + ") liess"
                    + " sich nicht setzen - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Im Chat gilt der Schmuck trotzdem.");
        }
    }

    /**
     * Liest jeden Anwesenden neu - nach dem Neuladen und am Ende des Starts.
     *
     * <p>Nach dem Neuladen setzt das auch zurueck, was abgeschaltet wurde: Ein Ort mit
     * {@code false} wird geleert, ein Posten, den die Datei nicht mehr kennt, verschwindet.
     *
     * @return wie viele Anwesende danach etwas tragen, das die Datei kennt
     */
    int alleErneuern() {
        int geschmueckt = 0;
        for (Player spieler : new ArrayList<>(anwesende.get())) {
            erneuere(spieler);
            if (stand.containsKey(spieler.getUniqueId())) {
                geschmueckt++;
            }
        }
        return geschmueckt;
    }

    /**
     * Beim Verlassen: zuruecksetzen, was gesetzt war, und vergessen.
     *
     * <p>Das Team wird aufgeloest - das Haupt-Scoreboard wird gespeichert, und ein Team
     * eines Abwesenden stuende dort sonst bis zum naechsten Start.
     */
    void verlasse(Player spieler) {
        Schnappschuss alt = stand.remove(spieler.getUniqueId());
        if (alt != null && alt.amNamen()) {
            schild.raeume(spieler);
        }
    }

    /**
     * Beim Abschalten: jeden zuruecksetzen und jedes unserer Teams aufloesen.
     *
     * <p>PFLICHT und nicht Ordnungssinn: Das Haupt-Scoreboard steht in der
     * {@code scoreboard.dat}, und ohne Plugin wuerde niemand die Teams je wieder
     * aufloesen.
     *
     * @return wie viele Teams dabei weggeraeumt wurden
     */
    int beende() {
        for (Player spieler : new ArrayList<>(anwesende.get())) {
            Schnappschuss alt = stand.remove(spieler.getUniqueId());
            if (alt != null && alt.amNamen()) {
                schild.raeume(spieler);
            }
        }
        return schild.fegeReste();
    }

    /**
     * Der Schnappschuss zu einem Namensbild - leer, wenn nichts zu sehen ist.
     *
     * <p>Der Titel ist das WORT des Postens aus {@code muenzhaus.posten.<name>}, gesetzt in
     * {@code kosmetik.anzeige.titel}; Tabliste und Kopf bekommen ihn als fertiges Stueck.
     */
    private Optional<Schnappschuss> schnappschuss(Player spieler, Namensbild gezeigt) {
        if (gezeigt.leer()) {
            return Optional.empty();
        }
        String spielername = spieler.getName();
        Optional<Style> namensstil = gezeigt.farbeDesNamens().map(Farbtafel::farbstil);
        Component name = Component.text(spielername)
                .style(namensstil.orElse(Style.empty()))
                .hoverEvent(spieler)
                .insertion(spielername);
        Component titel = gezeigt.titel()
                .map(posten -> sprache.eineZeile(KosmetikSatz.ANZEIGE_TITEL,
                        Einsatz.von("titel", titelwort(posten))))
                .orElse(Component.empty());
        boolean amNamen = gezeigt.titel().isPresent() || namensstil.isPresent();
        Optional<Component> tabliste = amNamen
                ? Optional.of(sprache.zeileMitTeilen(KosmetikSatz.ANZEIGE_TABLISTE,
                        Map.of("titel", titel, "name", name)))
                : Optional.empty();
        Optional<Component> kopf = amNamen
                ? Optional.of(sprache.zeileMitTeilen(KosmetikSatz.ANZEIGE_KOPF,
                        Map.of("titel", titel)))
                : Optional.empty();
        return Optional.of(new Schnappschuss(titel, name,
                gezeigt.farbeDesChats().map(Farbtafel::farbstil),
                namensstil.map(stil -> Component.text(spielername).style(stil)),
                tabliste, kopf, gezeigt.farbeDesNamens(), gezeigt.merkmalDerSpur(),
                gezeigt.merkmalDesFeuerwerks()));
    }

    private String titelwort(Kosmetikposten posten) {
        return sprache.wort(new Muenzname(posten.schluessel()), Einsatz.keine());
    }

    /**
     * Die Berichtzeilen ueber angelegte Posten, die nicht mehr zu sehen sind - beim Start
     * und nach jedem Neuladen.
     *
     * <p>Ein Posten, der aus der Datei verschwindet, wird niemandem genommen; er ist nur
     * unsichtbar. Dieselbe Frage wie die Anzeige ({@link Namensbild#gezeigt}): Was sie
     * nicht zeigt, nennt dieser Bericht, und nichts sonst. Zwei Faelle, zwei Saetze - der
     * Posten fehlt, oder die Datei fuehrt ihn unter einer anderen Art.
     *
     * @param angelegt je Art und Posten, bei wie vielen er angelegt ist
     */
    static List<String> verwaisteZeilen(Map<Kosmetikart, Map<String, Integer>> angelegt,
                                        Kosmetikwerte werte) {
        List<String> zeilen = new ArrayList<>();
        for (var jeArt : angelegt.entrySet()) {
            Kosmetikart art = jeArt.getKey();
            for (var eintrag : jeArt.getValue().entrySet()) {
                String posten = eintrag.getKey();
                if (Namensbild.gezeigt(art, posten, werte).isPresent()) {
                    continue;
                }
                Optional<Kosmetikposten> jetzt = werte.posten(posten);
                if (jetzt.isEmpty()) {
                    zeilen.add("Kosmetik: " + posten + " (" + art.schluessel() + ") ist bei "
                            + eintrag.getValue() + " angelegt, die Datei kennt ihn nicht"
                            + " mehr. Er bleibt gekauft und angelegt, ist aber unsichtbar,"
                            + " bis er wieder unter " + Kosmetikwerte.PFAD_POSTEN
                            + " steht.");
                } else {
                    zeilen.add("Kosmetik: " + posten + " ist bei " + eintrag.getValue()
                            + " als " + art.schluessel() + " angelegt, die Datei fuehrt ihn"
                            + " jetzt als " + jetzt.get().art().schluessel() + ". Er ist"
                            + " unsichtbar und laesst sich unter der neuen Art nicht"
                            + " anlegen - stell die alte Art wieder ein und lege fuer die"
                            + " neue einen neuen Schluessel an.");
                }
            }
        }
        return List.copyOf(zeilen);
    }
}
