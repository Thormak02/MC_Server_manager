package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;

/**
 * {@code /hilfe} - seit F32 [10.12.2026] ein Mini-Wiki: ohne Zusatz die Themen, mit einem
 * Thema ein paar Zeilen und die Befehle dazu, {@code /hilfe befehle} alle Befehle, nach
 * Bereichen geordnet und nach Rechten gefiltert. Daneben {@code /wiki} mit dem Link aufs
 * Spieler-Wiki.
 *
 * <p>Plan 11.1 fuehrt den Befehl, Plan 10 nennt den Grund: Papers eigenes {@code /help}
 * zeigt die Befehle JEDES Plugins in einer alphabetischen Wand, und ein Neuling findet
 * darin nichts. Diese Liste ist nach Bereichen geordnet und zeigt nur, was der Spieler
 * wirklich tippen darf.
 *
 * <p><b>Gefiltert wird mit dem Recht, das der Befehl selbst fragt</b> (siehe
 * {@link Hilfeplan}). Eine Liste, die etwas anbietet, das dann abgelehnt wird, waere
 * schlimmer als keine: Sie macht aus einer fehlenden Erlaubnis einen scheinbaren Fehler.
 * Eine Gruppe, von der nichts uebrig bleibt, verschwindet mit ihrer Ueberschrift.
 *
 * <p><b>Jede Zeile kommt ueber {@code sprache.bau} und nie ueber
 * {@code sprache.eineZeile}</b>, und das ist hier wichtiger als sonst: In jede Zeile wird
 * eine Befehlsbeschreibung EINGESETZT, und die gehoert dem Betreiber. Schreibt er eine
 * Umbruchmarke hinein, wird daraus eine zweite Zeile - und nicht ein Wurf mitten in der
 * Liste, der dem Spieler den Rest nimmt.
 */
final class HilfeBefehle {

    /** Wer die Hilfe lesen darf - jeder. Angemeldet mit {@code default: true}. */
    static final String RECHT = "freimarken.hilfe";

    /**
     * Wer {@code /wiki} benutzen darf - jeder [10.12.2026, F32]. Angemeldet mit
     * {@code default: true}.
     */
    static final String RECHT_WIKI = "freimarken.wiki";

    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    private static final String ARGUMENT = "hilfe";

    /** Der Name von {@code /wiki}. */
    private static final String WIKI = "wiki";

    /** Das Argument mit dem Thema - fuer {@code /hilfe} und {@code /wiki}. */
    private static final String THEMA = "thema";

    private final Sprache sprache;

    private final Supplier<Hilfewerte> werte;

    /** Ohne Einstellungen - die Vorgabe des Programms (keine Themen). */
    HilfeBefehle(Sprache sprache) {
        this(sprache, () -> Hilfewerte.VORGABE);
    }

    HilfeBefehle(Sprache sprache, Supplier<Hilfewerte> werte) {
        if (sprache == null) {
            throw new IllegalArgumentException("/hilfe braucht Sprache");
        }
        if (werte == null) {
            throw new IllegalArgumentException("/hilfe braucht seine Werte");
        }
        this.sprache = sprache;
        this.werte = werte;
    }

    /**
     * Der Baum von {@code /hilfe} [10.12.2026, F32]: ohne Zusatz die Uebersicht des
     * Mini-Wikis, {@code /hilfe befehle} die ganze Befehlsliste, {@code /hilfe <thema>} ein
     * Thema.
     *
     * <p>Das Literal {@code befehle} hat sein eigenes {@code executes} - es verdeckt das
     * Argument daneben, und ein Thema dieses Namens weist schon der Leser ab.
     */
    LiteralCommandNode<CommandSourceStack> hilfe() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::zeigeUebersicht)
                .then(Commands.literal(Hilfewerte.BEFEHLE)
                        .executes(this::zeige))
                .then(Commands.argument(THEMA, StringArgumentType.word())
                        .suggests(this::themenVorschlag)
                        .executes(this::zeigeThema))
                .build();
    }

    /**
     * Der Baum von {@code /wiki} [10.12.2026, F32]: der Link aufs Wiki, mit Thema auf
     * genau dessen Seite.
     */
    LiteralCommandNode<CommandSourceStack> wiki() {
        return Commands.literal(WIKI)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT_WIKI))
                .executes(this::zeigeWiki)
                .then(Commands.argument(THEMA, StringArgumentType.word())
                        .suggests(this::themenVorschlag)
                        .executes(this::zeigeWikiSeite))
                .build();
    }

    private int zeige(CommandContext<CommandSourceStack> zusammenhang) {
        var leser = zusammenhang.getSource().getSender();
        sende(leser, zeilen(leser::hasPermission));
        return Command.SINGLE_SUCCESS;
    }

    private int zeigeUebersicht(CommandContext<CommandSourceStack> zusammenhang) {
        sende(zusammenhang.getSource().getSender(), uebersicht());
        return Command.SINGLE_SUCCESS;
    }

    private int zeigeThema(CommandContext<CommandSourceStack> zusammenhang) {
        var leser = zusammenhang.getSource().getSender();
        sende(leser, thema(StringArgumentType.getString(zusammenhang, THEMA),
                leser::hasPermission));
        return Command.SINGLE_SUCCESS;
    }

    private int zeigeWiki(CommandContext<CommandSourceStack> zusammenhang) {
        sende(zusammenhang.getSource().getSender(), wikiLink());
        return Command.SINGLE_SUCCESS;
    }

    private int zeigeWikiSeite(CommandContext<CommandSourceStack> zusammenhang) {
        sende(zusammenhang.getSource().getSender(),
                wikiSeite(StringArgumentType.getString(zusammenhang, THEMA)));
        return Command.SINGLE_SUCCESS;
    }

    private CompletableFuture<Suggestions> themenVorschlag(
            CommandContext<CommandSourceStack> zusammenhang, SuggestionsBuilder bauer) {
        String anfang = bauer.getRemainingLowerCase();
        for (String thema : werte.get().themenliste()) {
            if (thema.startsWith(anfang)) {
                bauer.suggest(thema);
            }
        }
        return bauer.buildFuture();
    }

    /** {@code /wiki}: eine Zeile, die das Wiki oeffnet. */
    List<Component> wikiLink() {
        String adresse = werte.get().wikiAdresse();
        return oeffnet(sprache.bau(HilfeSatz.WIKI_LINK, 1L, Einsatz.von("adresse", adresse)),
                adresse);
    }

    /**
     * {@code /wiki <thema>}: der Link auf die Seite - nur fuer ein BEKANNTES Thema.
     *
     * <p>Ein unbekanntes bekommt die Absage mit der Themenliste und KEINEN Link: Die
     * Adresse entsteht nur aus einem Schluessel der Datei, nie aus der Eingabe.
     */
    List<Component> wikiSeite(String eingabe) {
        Hilfewerte w = werte.get();
        if (!w.kennt(eingabe)) {
            return unbekannt(w);
        }
        String adresse = w.seite(eingabe);
        return oeffnet(sprache.bau(HilfeSatz.WIKI_SEITE, 1L,
                Einsatz.von("name", name(eingabe)).mit("adresse", adresse)), adresse);
    }

    /**
     * {@code /hilfe}: die Uebersicht des Mini-Wikis - je Thema eine klickbare Zeile, der
     * Link ins Wiki und der Weg zur ganzen Befehlsliste.
     */
    List<Component> uebersicht() {
        Hilfewerte w = werte.get();
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(HilfeSatz.UEBERSICHT_KOPF, 1L, Einsatz.keine()));
        for (String thema : w.themenliste()) {
            zeilen.addAll(mitKlick(sprache.bau(HilfeSatz.UEBERSICHT_THEMA, 1L,
                            Einsatz.von("name", name(thema))),
                    ClickEvent.runCommand("/" + ARGUMENT + " " + thema),
                    HilfeSatz.KLICK_THEMA));
        }
        zeilen.addAll(oeffnet(sprache.bau(HilfeSatz.UEBERSICHT_WIKI, 1L,
                Einsatz.von("adresse", w.wikiAdresse())), w.wikiAdresse()));
        zeilen.addAll(mitKlick(sprache.bau(HilfeSatz.UEBERSICHT_BEFEHLE, 1L,
                        Einsatz.keine()),
                ClickEvent.runCommand("/" + ARGUMENT + " " + Hilfewerte.BEFEHLE),
                HilfeSatz.KLICK_THEMA));
        return List.copyOf(zeilen);
    }

    /**
     * {@code /hilfe <thema>}: Ueberschrift, die knappe Erklaerung, die Befehle des Themas
     * (gefiltert mit demselben Recht wie die Befehlsliste, klickbar in die Eingabe) und
     * der Link auf genau diese Wiki-Seite.
     */
    List<Component> thema(String eingabe, Rechtefrage darf) {
        Hilfewerte w = werte.get();
        if (!w.kennt(eingabe)) {
            return unbekannt(w);
        }
        List<Component> zeilen = new ArrayList<>(sprache.bau(HilfeSatz.THEMA_KOPF, 1L,
                Einsatz.von("name", name(eingabe))));
        Hilfethema text = new Hilfethema(eingabe, Hilfethema.Teil.TEXT);
        if (sprache.hat(text)) {
            zeilen.addAll(sprache.bau(text, 1L, Einsatz.keine()));
        }
        for (String befehl : w.themen().get(eingabe)) {
            String recht = Hilfeplan.ALLE.recht(befehl);
            if (recht == null || (!Hilfeplan.JEDER.equals(recht) && !darf.hat(recht))) {
                continue;
            }
            Hilfeplan.Eintrag eintrag = eintrag(befehl);
            zeilen.addAll(mitKlick(sprache.bau(HilfeSatz.ZEILE, 1L,
                            Einsatz.von("befehl", befehl).mit("beschreibung",
                                    sprache.wort(eintrag.beschreibung(), Einsatz.keine()))),
                    ClickEvent.suggestCommand("/" + befehl + " "), HilfeSatz.KLICK_BEFEHL));
        }
        String adresse = w.seite(eingabe);
        zeilen.addAll(oeffnet(sprache.bau(HilfeSatz.THEMA_WIKI, 1L,
                Einsatz.von("adresse", adresse)), adresse));
        return List.copyOf(zeilen);
    }

    /** Die Absage fuer ein Thema, das es nicht gibt - mit den Themen, die es gibt. */
    private List<Component> unbekannt(Hilfewerte w) {
        return sprache.bau(HilfeSatz.UNBEKANNT, 1L,
                Einsatz.von("themen", String.join(", ", w.themenliste())));
    }

    /** Der Name eines Themas - aus der Sprachdatei, sonst sein Schluessel. */
    private String name(String thema) {
        Hilfethema satz = new Hilfethema(thema, Hilfethema.Teil.NAME);
        return sprache.hat(satz) ? sprache.wort(satz, Einsatz.keine()) : thema;
    }

    private static Hilfeplan.Eintrag eintrag(String befehl) {
        for (Hilfeplan.Eintrag eintrag : Hilfeplan.ALLE.eintraege()) {
            if (eintrag.befehl().equals(befehl)) {
                return eintrag;
            }
        }
        throw new IllegalArgumentException("/" + befehl + " steht nicht im Hilfeplan");
    }

    /** Jede Zeile oeffnet die Adresse - Klick UND Hover setzt das Programm. */
    private List<Component> oeffnet(List<Component> zeilen, String adresse) {
        return mitKlick(zeilen, ClickEvent.openUrl(adresse), HilfeSatz.KLICK_OEFFNEN);
    }

    private List<Component> mitKlick(List<Component> zeilen, ClickEvent<?> klick,
                                     Satz hover) {
        Component hinweis = Component.join(JoinConfiguration.newlines(),
                sprache.bau(hover, 1L, Einsatz.keine()));
        List<Component> mit = new ArrayList<>();
        for (Component zeile : zeilen) {
            mit.add(zeile.clickEvent(klick).hoverEvent(HoverEvent.showText(hinweis)));
        }
        return List.copyOf(mit);
    }

    /**
     * Die Liste fuer diesen Leser.
     *
     * <p>Paketweit sichtbar, damit die Probe sie fuer jede Rechtelage bauen kann - ohne
     * Server, ohne Spieler, ohne Brigadier.
     */
    List<Component> zeilen(Rechtefrage darf) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.addAll(sprache.bau(HilfeSatz.KOPF, 1L, Einsatz.keine()));
        for (Hilfeplan.Gruppe gruppe : Hilfeplan.ALLE.gruppen()) {
            List<Component> eintraege = new ArrayList<>();
            for (Hilfeplan.Eintrag eintrag : gruppe.eintraege()) {
                if (!eintrag.fuerJeden() && !darf.hat(eintrag.recht())) {
                    continue;
                }
                eintraege.addAll(sprache.bau(HilfeSatz.ZEILE, 1L,
                        Einsatz.von("befehl", eintrag.befehl())
                                .mit("beschreibung", sprache.wort(eintrag.beschreibung(),
                                        Einsatz.keine()))));
            }
            if (eintraege.isEmpty()) {
                // Die Ueberschrift kommt NACH ihren Zeilen - erst wenn eine uebrig ist.
                continue;
            }
            zeilen.addAll(sprache.bau(gruppe.name(), 1L, Einsatz.keine()));
            zeilen.addAll(eintraege);
        }
        if (!sprache.leerGelassen(HilfeSatz.FUSS)) {
            zeilen.addAll(sprache.bau(HilfeSatz.FUSS, 1L, Einsatz.keine()));
        }
        return List.copyOf(zeilen);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private void sende(Audience an, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            an.sendMessage(zeile);
        }
    }
}
