package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Fundbuch;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Quader;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /funde} - der eigene Stand der Fundstuecke, und fuer das Team die Liste und das
 * Zuruecksetzen [05.12.2026].
 *
 * <p><b>Der eigene Stand verraet keinen Ort</b>: nur Zahlen - gesamt, je Stufe, je Bereich.
 * Auch kein Titel: "Ueber den Daechern" ist ein Hinweis, und eine Liste offener Titel waere
 * ein Wegweiser.
 *
 * <p><b>Liste und Zuruecksetzen tragen ein eigenes Recht</b> ({@link #RECHT_VERWALTEN}),
 * und zwar je Zweig: Die Liste nennt jede Stelle mit Koordinaten, und das Zuruecksetzen
 * laesst jeden Fund erneut zahlen.
 */
final class FundBefehle {

    /** {@code /funde} - fuer jeden. */
    static final String RECHT = "freimarken.funde";

    /** {@code /funde liste} und {@code /funde zuruecksetzen} - fuer das Team. */
    static final String RECHT_VERWALTEN = "freimarken.funde.verwalten";

    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    static final String ARGUMENT = "funde";

    static final String LISTE = "liste";

    static final String ZURUECKSETZEN = "zuruecksetzen";

    /**
     * Woher die Kennung zu einem getippten Namen kommt - eine Naht, denn
     * {@code Bukkit.getOfflinePlayer} wirft ohne Server.
     */
    interface Namenssuche {

        /** Die Kennung, oder {@code null}, wenn der Server den Namen nicht kennt. */
        UUID kennungVon(String name);
    }

    private final Fundbuch buch;
    private final Sprache sprache;
    private final Namenssuche suche;
    private final Logger protokoll;

    FundBefehle(Fundbuch buch, Sprache sprache, Namenssuche suche, Logger protokoll) {
        if (buch == null || sprache == null || suche == null || protokoll == null) {
            throw new IllegalArgumentException("/funde braucht Fundbuch, Sprache,"
                    + " Namenssuche und Protokoll");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.suche = suche;
        this.protokoll = protokoll;
    }

    /** Der Baum. */
    LiteralCommandNode<CommandSourceStack> funde() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                // Gelesen wird der Stand des AUSFUEHRENDEN, gesendet an den, der getippt
                // hat - wie bei /spielzeit; ueber /execute as sind das zwei.
                .executes(z -> antworte(z, () -> eigene(z.getSource().getExecutor())))
                .then(Commands.literal(LISTE)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor()))))
                .then(Commands.literal(ZURUECKSETZEN)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        // Ein eigenes executes AUF DEM LITERAL: Sonst endet der Zweig ohne
                        // Namen in Brigadiers englischem "Unknown or incomplete command".
                        .executes(z -> antworte(z, () -> satz(FundSatz.ZURUECKSETZEN_WER,
                                Einsatz.keine())))
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(z -> antworte(z, () -> setzeZurueck(
                                        z.getSource().getSender(),
                                        StringArgumentType.getString(z, "spieler"))))))
                .build();
    }

    /** Der eigene Stand - nur Zahlen. {@code wer} ist {@code null} auf der Konsole. */
    List<Component> eigene(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(FundSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        if (buch.verzeichnis().leer()) {
            return satz(FundSatz.KEINE, Einsatz.keine());
        }
        Fundbuch.Stand stand;
        try {
            stand = buch.stand(spieler.getUniqueId());
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Fundstand nicht lesbar fuer " + spieler.getName()
                    + ": " + fehler.getClass().getSimpleName(), fehler);
            return satz(FundSatz.NICHT_LESBAR, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(satz(FundSatz.KOPF,
                Einsatz.von("gefunden", stand.gesamt().gefunden())
                        .mit("alle", stand.gesamt().von())));
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            Fundbuch.Zahl zahl = stand.jeStufe().get(stufe);
            if (zahl.von() > 0) {
                zeilen.addAll(zeile(stufenwort(sprache, stufe), zahl));
            }
        }
        for (Fundstelle.Bereich bereich : Fundstelle.Bereich.values()) {
            Fundbuch.Zahl zahl = stand.jeBereich().get(bereich);
            if (zahl.von() > 0) {
                zeilen.addAll(zeile(bereichswort(sprache, bereich), zahl));
            }
        }
        zeilen.addAll(satz(FundSatz.FUSS, Einsatz.keine()));
        return zeilen;
    }

    private List<Component> zeile(String was, Fundbuch.Zahl zahl) {
        return satz(FundSatz.ZEILE, Einsatz.von("was", was)
                .mit("gefunden", zahl.gefunden()).mit("alle", zahl.von()));
    }

    /**
     * Alle Stellen mit Ort - und, fuer einen Spieler, ob ER sie gefunden hat. Auf der
     * Konsole ({@code wer} ist {@code null}) gibt es niemanden, der etwas gefunden haette;
     * dort steht die Zeile ohne.
     */
    List<Component> liste(Entity wer) {
        List<Fundstelle> stellen = buch.verzeichnis().alle();
        if (stellen.isEmpty()) {
            return satz(FundSatz.KEINE, Einsatz.keine());
        }
        Set<String> gefunden = null;
        if (wer instanceof Player spieler) {
            try {
                gefunden = buch.gefunden(spieler.getUniqueId());
            } catch (RuntimeException fehler) {
                protokoll.log(Level.WARNING, "Funde nicht lesbar fuer " + spieler.getName()
                        + ": " + fehler.getClass().getSimpleName(), fehler);
                return satz(FundSatz.NICHT_LESBAR, Einsatz.keine());
            }
        }
        List<Component> zeilen = new ArrayList<>(satz(FundSatz.LISTE_KOPF,
                Einsatz.von("alle", stellen.size())));
        for (Fundstelle stelle : stellen) {
            Einsatz werte = Einsatz.von("name", stelle.schluessel())
                    .mit("titel", stelle.titel())
                    .mit("art", artwort(sprache, stelle.art()))
                    .mit("stufe", stufenwort(sprache, stelle.stufe()))
                    .mit("bereich", bereichswort(sprache, stelle.bereich()))
                    .mit("ort", ort(stelle));
            if (gefunden == null) {
                zeilen.addAll(satz(FundSatz.LISTE_ZEILE_KONSOLE, werte));
            } else {
                zeilen.addAll(satz(FundSatz.LISTE_ZEILE, werte.mit("status",
                        sprache.wort(gefunden.contains(stelle.schluessel())
                                ? FundSatz.STATUS_GEFUNDEN : FundSatz.STATUS_OFFEN,
                                Einsatz.keine()))));
            }
        }
        return zeilen;
    }

    /** Ein Klick als ein Block, ein Ort als seine zwei Ecken - zum Hinteleportieren. */
    private static String ort(Fundstelle stelle) {
        Quader ort = stelle.ort();
        if (stelle.art() == Fundstelle.Art.KLICK) {
            return ort.vonX() + " " + ort.vonY() + " " + ort.vonZ();
        }
        return ort.alsText();
    }

    /** Setzt die Funde eines Spielers zurueck - danach zahlt jeder Fund erneut. */
    List<Component> setzeZurueck(CommandSender wer, String name) {
        UUID kennung = suche.kennungVon(name);
        if (kennung == null) {
            return satz(FundSatz.ZURUECKSETZEN_UNBEKANNT, Einsatz.von("spieler", name));
        }
        int geloescht;
        try {
            geloescht = buch.setzeZurueck(kennung);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Funde von " + name + " nicht zurueckgesetzt: "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(FundSatz.NICHT_LESBAR, Einsatz.keine());
        }
        if (geloescht == 0) {
            return satz(FundSatz.ZURUECKSETZEN_NICHTS, Einsatz.von("spieler", name));
        }
        protokoll.info(wer.getName() + " hat die Fundstuecke von " + name + " (" + kennung
                + ") zurueckgesetzt - " + geloescht + " Zeilen. Jeder Fund zahlt erneut.");
        return satz(FundSatz.ZURUECKGESETZT, Einsatz.von("spieler", name)
                .mit("anzahl", geloescht));
    }

    /** Das Wort einer Stufe - auch fuer die Fundmeldung der {@link Fundwache}. */
    static String stufenwort(Sprache sprache, Fundstelle.Stufe stufe) {
        FundSatz wort = switch (stufe) {
            case LEICHT -> FundSatz.STUFE_LEICHT;
            case MITTEL -> FundSatz.STUFE_MITTEL;
            case SCHWER -> FundSatz.STUFE_SCHWER;
        };
        return sprache.wort(wort, Einsatz.keine());
    }

    private static String bereichswort(Sprache sprache, Fundstelle.Bereich bereich) {
        FundSatz wort = switch (bereich) {
            case STADT -> FundSatz.BEREICH_STADT;
            case UMLAND -> FundSatz.BEREICH_UMLAND;
        };
        return sprache.wort(wort, Einsatz.keine());
    }

    private static String artwort(Sprache sprache, Fundstelle.Art art) {
        FundSatz wort = switch (art) {
            case KLICK -> FundSatz.ART_KLICK;
            case ORT -> FundSatz.ART_ORT;
        };
        return sprache.wort(wort, Einsatz.keine());
    }

    private List<Component> satz(FundSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
