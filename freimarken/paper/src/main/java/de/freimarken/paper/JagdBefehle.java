package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Jagdablage;
import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Jagdstation;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /jagd} - der Stempelpass der Schnitzeljagd, der Tipp, und fuer das Team die Liste,
 * das Neuziehen und das Zuruecksetzen [06.12.2026].
 *
 * <p><b>Der eigene Stand verraet keine Station</b>: nur den Stempelpass und das Raetsel, das
 * jetzt gilt. Die Liste mit Koordinaten, {@code neu} und {@code zuruecksetzen} tragen ein
 * eigenes Recht ({@link #RECHT_VERWALTEN}) - je Zweig.
 */
final class JagdBefehle {

    /** {@code /jagd} und {@code /jagd tipp} - fuer jeden. */
    static final String RECHT = "freimarken.jagd";
    /** {@code /jagd liste}, {@code neu} und {@code zuruecksetzen} - fuer das Team. */
    static final String RECHT_VERWALTEN = "freimarken.jagd.verwalten";
    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    static final String ARGUMENT = "jagd";
    static final String TIPP = "tipp";
    static final String LISTE = "liste";
    static final String NEU = "neu";
    static final String ZURUECKSETZEN = "zuruecksetzen";

    private final Jagdbuch buch;
    private final Sprache sprache;
    private final FundBefehle.Namenssuche suche;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;

    JagdBefehle(Jagdbuch buch, Sprache sprache, FundBefehle.Namenssuche suche,
                Blocktext.Namensgeber namen, Logger protokoll) {
        if (buch == null || sprache == null || suche == null || namen == null
                || protokoll == null) {
            throw new IllegalArgumentException("/jagd braucht Jagdbuch, Sprache, Namenssuche,"
                    + " Namen und Protokoll");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.suche = suche;
        this.namen = namen;
        this.protokoll = protokoll;
    }

    /** Der Baum. */
    LiteralCommandNode<CommandSourceStack> jagd() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> eigene(z.getSource().getExecutor())))
                .then(Commands.literal(TIPP)
                        .executes(z -> antworte(z, () -> tipp(z.getSource().getExecutor()))))
                .then(Commands.literal(LISTE)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        .executes(z -> antworte(z, this::liste)))
                .then(Commands.literal(NEU)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        .executes(z -> antworte(z, () -> neu(z.getSource().getSender()))))
                .then(Commands.literal(ZURUECKSETZEN)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        // Ein eigenes executes AUF DEM LITERAL: Sonst endet der Zweig ohne
                        // Namen in Brigadiers englischem "Unknown or incomplete command".
                        .executes(z -> antworte(z, () -> satz(JagdSatz.ZURUECKSETZEN_WER,
                                Einsatz.keine())))
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(z -> antworte(z, () -> setzeZurueck(
                                        z.getSource().getSender(),
                                        StringArgumentType.getString(z, "spieler"))))))
                .build();
    }

    /** Der eigene Stempelpass. {@code wer} ist {@code null} auf der Konsole. */
    List<Component> eigene(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(JagdSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        return Jagdwache.zeilen(sprache, buch.stand(spieler.getUniqueId()));
    }

    /** Der Tipp - erst nach einigen Minuten. */
    List<Component> tipp(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(JagdSatz.KEINE_KONSOLE, Einsatz.keine());
        }
        return Jagdwache.zeilen(sprache, buch.tipp(spieler.getUniqueId()));
    }

    /** Die Stationen dieser Woche in ihrer Reihenfolge, der Stand und der ganze Vorrat. */
    List<Component> liste() {
        List<Jagdstation> vorrat = buch.plan().alle();
        if (vorrat.isEmpty() || !buch.werte().an()) {
            return satz(JagdSatz.KEINE, Einsatz.keine());
        }
        List<Jagdstation> woche;
        int fertige;
        Optional<Jagdablage.Zeitzeile> bester;
        try {
            woche = buch.dieseWoche();
            fertige = buch.fertige();
            bester = buch.wochenbester();
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schnitzeljagd nicht lesbar: "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(JagdSatz.NICHT_LESBAR, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(satz(JagdSatz.LISTE_KOPF,
                Einsatz.von("alle", vorrat.size())));
        for (int nummer = 0; nummer < woche.size(); nummer++) {
            Jagdstation station = woche.get(nummer);
            zeilen.addAll(satz(JagdSatz.LISTE_WOCHE, Einsatz.von("nummer", nummer + 1)
                    .mit("name", station.schluessel()).mit("ort", station.ort())
                    .mit("block", station.blockText())));
        }
        if (bester.isPresent()) {
            zeilen.addAll(satz(JagdSatz.LISTE_STAND, Einsatz.von("fertige", fertige)
                    .mit("name", namen.von(bester.get().spieler()))
                    .mit("zeit", Rennzeit.text(bester.get().zeitMs()))));
        } else {
            zeilen.addAll(satz(JagdSatz.LISTE_STAND_LEER, Einsatz.keine()));
        }
        for (Jagdstation station : vorrat) {
            zeilen.addAll(satz(JagdSatz.LISTE_ZEILE, Einsatz.von("name", station.schluessel())
                    .mit("ort", station.ort())
                    .mit("bereich", FundBefehle.bereichswort(sprache, station.bereich()))
                    .mit("block", station.blockText())));
        }
        return zeilen;
    }

    /** Zieht neu - die Laeufe dieser Woche verfallen, bezahlt wird niemand doppelt. */
    List<Component> neu(CommandSender wer) {
        if (!buch.aktiv()) {
            return satz(JagdSatz.KEINE, Einsatz.keine());
        }
        Jagdbuch.Neuziehung ziehung;
        try {
            ziehung = buch.neu();
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schnitzeljagd nicht neu gezogen: "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(JagdSatz.NICHT_LESBAR, Einsatz.keine());
        }
        List<String> namenDerWoche = new ArrayList<>();
        ziehung.stationen().forEach(station -> namenDerWoche.add(station.schluessel()));
        protokoll.info(wer.getName() + " hat die Schnitzeljagd neu gezogen: " + namenDerWoche
                + " - " + ziehung.verfallen() + " Laeufe verfallen.");
        return satz(JagdSatz.NEU_GEZOGEN, Einsatz.von("verfallen", ziehung.verfallen())
                .mit("von", ziehung.stationen().size()));
    }

    /** Setzt den Lauf eines Spielers in dieser Woche zurueck. */
    List<Component> setzeZurueck(CommandSender wer, String name) {
        UUID kennung = suche.kennungVon(name);
        if (kennung == null) {
            return satz(JagdSatz.ZURUECKSETZEN_UNBEKANNT, Einsatz.von("spieler", name));
        }
        Jagdbuch.Ruecksetzung ruecksetzung;
        try {
            ruecksetzung = buch.setzeZurueck(kennung);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Schnitzeljagd von " + name + " nicht zurueckgesetzt: "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(JagdSatz.NICHT_LESBAR, Einsatz.keine());
        }
        if (ruecksetzung.weg() == 0) {
            return satz(JagdSatz.ZURUECKSETZEN_NICHTS, Einsatz.von("spieler", name));
        }
        protokoll.info(wer.getName() + " hat den Lauf der Schnitzeljagd von " + name + " ("
                + kennung + ") zurueckgesetzt" + (ruecksetzung.zweitlauf()
                ? " - der neue Lauf ist ein Zweitlauf." : "."));
        if (ruecksetzung.zweitlauf()) {
            return satz(JagdSatz.ZURUECKGESETZT_ZWEITLAUF, Einsatz.von("spieler", name));
        }
        return satz(JagdSatz.ZURUECKGESETZT, Einsatz.von("spieler", name));
    }

    private List<Component> satz(JagdSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
