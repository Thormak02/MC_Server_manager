package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Gutscheinwerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * {@code /gutschein <code>} - einen Gutschein aus dem Shop ohne Abo einloesen
 * (Plan 12b.7, Vertrag 9).
 *
 * <p><b>Fuer JEDEN Spieler</b> ({@code default: true}): Ein Gutschein ist zum
 * Weitergeben gekauft, und wer ihn geschenkt bekommt, hat nichts mit dem Shop zu tun. Er
 * gilt unabhaengig vom Shop-Schalter - ein verkaufter Gutschein bleibt einloesbar, auch
 * wenn der Shop zu ist.
 *
 * <p><b>Der Code steht NIRGENDS</b>: nicht in der Ablage (dort der Hash), nicht im
 * Protokoll (dort, WER eingeloest hat, der Betrag und die Bestellnummer), nicht in einer
 * Antwort. Die Regel ({@link Gutscheinregel}) gibt ihn nicht einmal zurueck. Die Zeile,
 * die Paper selbst VOR dem Befehl schreibt ({@code issued server command}), schwaerzt der
 * {@link Befehlsfilter} an der Wurzel des Protokolls - und angenommen wird nur ein Code in
 * einer Form, die diese Schwaerzung erkennt ({@code Gutscheincode.normalisiere}).
 *
 * <p><b>Das haengt daran, dass aus {@code loeseEin} KEIN Wurf herauskommt.</b> Paper
 * schreibt einen Wurf aus einem Befehl als {@code "Command exception: /<befehl>"} samt
 * Stapel ins Protokoll - mit der ganzen Befehlszeile, ohne die Marke, an der die
 * Schwaerzung haengt, und vor dem Einloesen mit einem noch gueltigen Code. Darum faengt
 * der Griff an die Regel {@code RuntimeException} UND {@code LinkageError} (etwa eine
 * Klasse, die nach einem Austausch der Jar im laufenden Betrieb nicht mehr zu laden ist)
 * und antwortet selbst.
 *
 * <p><b>Die Bremse gilt nach JEDEM Versuch</b>, auch nach einem ungueltigen: Ein Code hat
 * sechzehn Zeichen und laesst sich nicht erraten, aber jeder Versuch ist eine Abfrage an
 * die Datenbank im Hauptfaden des Servers - und die soll niemand im Takt eines
 * Makros ausloesen.
 */
final class GutscheinBefehle {

    /**
     * Wer einloesen darf - jeder Spieler. Angemeldet mit {@code default: true}.
     *
     * <p>NICHT unter {@code freimarken.shop}: Das gehoert dem Kistenshop, und ein Recht
     * unter einer angemeldeten Vorsilbe liesse jeden Vertipper durch.
     */
    static final String RECHT = "freimarken.gutschein";

    /**
     * Der Name des Befehls - aus den Gutscheinwerten: Die Liste
     * {@code gutschein.wache-befehle} nimmt ihn nie an, sonst braeche die Wache jedes
     * Einloesen ab, und dafuer muss sie ihn unter DEMSELBEN Namen kennen.
     */
    static final String ARGUMENT = Gutscheinwerte.EINLOESEBEFEHL;

    /** Der Name des Arguments - der Code, mit oder ohne Striche und Leerzeichen. */
    static final String CODE = "code";

    /**
     * Wie lange ein Spieler nach einem Versuch warten muss - eine feste Zahl.
     *
     * <p>Keine Einstellung: Sie legt nichts fest, was ein Betreiber einstellen WILL,
     * sondern haelt einen Makro vom Hauptfaden fern. Fuenf Sekunden stoeren niemanden,
     * der seinen Code abtippt.
     */
    static final Duration ZWISCHEN_ZWEI_VERSUCHEN = Duration.ofSeconds(5);

    /** Die Uhr fuer den Zeitpunkt des Einloesens - als Naht fuer die Probe. */
    interface Uhr {
        Instant jetzt();
    }

    /** Die Messuhr der Bremse - {@code System::nanoTime}, in der Probe eine feste Zahl. */
    interface Messuhr {
        long nanos();
    }

    private final Freischaltablage ablage;
    private final Goldkasse kasse;
    private final Sprache sprache;
    private final Uhr uhr;
    private final Messuhr messuhr;
    private final Logger protokoll;
    private final Abklingzeit bremse = new Abklingzeit(ZWISCHEN_ZWEI_VERSUCHEN);

    GutscheinBefehle(Freischaltablage ablage, Goldkasse kasse, Sprache sprache, Uhr uhr,
                     Messuhr messuhr, Logger protokoll) {
        if (ablage == null || kasse == null || sprache == null || uhr == null
                || messuhr == null || protokoll == null) {
            throw new IllegalArgumentException("/gutschein braucht die Ablage, die"
                    + " Goldkasse, Sprache, beide Uhren und das Protokoll");
        }
        this.ablage = ablage;
        this.kasse = kasse;
        this.sprache = sprache;
        this.uhr = uhr;
        this.messuhr = messuhr;
        this.protokoll = protokoll;
    }

    /**
     * Der Baum: {@code /gutschein} zeigt, wie es geht; {@code /gutschein <code>} loest
     * ein.
     *
     * <p>{@code greedyString} und nicht {@code word()}: Wer den Code mit Leerzeichen
     * abtippt ("ABCD EFGH JKLM NPQR"), bekaeme sonst Brigadiers englische Meldung. Die
     * Leerzeichen nimmt danach die Normalisierung heraus.
     */
    LiteralCommandNode<CommandSourceStack> gutschein() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::benutzung)
                .then(Commands.argument(CODE, StringArgumentType.greedyString())
                        .executes(this::loeseEin))
                .build();
    }

    private int benutzung(CommandContext<CommandSourceStack> z) {
        Audience an = z.getSource().getSender();
        sende(an, sprache.bau(an instanceof Player ? GutscheinSatz.BENUTZUNG
                : GutscheinSatz.NUR_SPIELER, 1L, Einsatz.keine()));
        return Command.SINGLE_SUCCESS;
    }

    private int loeseEin(CommandContext<CommandSourceStack> z) {
        if (!(z.getSource().getSender() instanceof Player wer)) {
            // Gelesen und nicht verborgen: Ein Betreiber, der den Befehl an der Konsole
            // probiert, soll lesen, warum er dort nichts tut.
            sende(z.getSource().getSender(),
                    sprache.bau(GutscheinSatz.NUR_SPIELER, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        long rest = bremse.restNs(wer.getUniqueId(), messuhr.nanos());
        if (rest > 0L) {
            long sekunden = (rest + 999_999_999L) / 1_000_000_000L;
            sende(wer, sprache.bau(GutscheinSatz.ABKLINGZEIT, sekunden,
                    Einsatz.von("anzahl", String.valueOf(sekunden))));
            return Command.SINGLE_SUCCESS;
        }
        Gutscheinregel.Ergebnis ergebnis;
        try {
            ergebnis = Gutscheinregel.loeseEin(ablage, kasse, wer.getUniqueId(),
                    StringArgumentType.getString(z, CODE), uhr.jetzt());
        } catch (RuntimeException | LinkageError gestoert) {
            // Den TYP in die Zeile - ein Programmfehler saehe sonst aus wie ein
            // Datenbankausfall. Weder Code noch Hash stehen in der Meldung der Ablage.
            // LinkageError mit gefangen: Kaeme er hier heraus, schriebe Paper die
            // Befehlszeile samt Code ungeschwaerzt ins Protokoll (siehe Klassenkopf).
            // Nicht weiter: Ein VirtualMachineError ist kein Zustand, in dem ein Befehl
            // noch antworten soll.
            protokoll.warning("Fuer " + wer.getName() + " liess sich ein Gutschein nicht"
                    + " pruefen: " + gestoert.getClass().getSimpleName() + ": "
                    + gestoert.getMessage() + ". Es ist nichts eingeloest.");
            sende(wer, sprache.bau(GutscheinSatz.GESTOERT, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        sende(wer, switch (ergebnis.ausgang()) {
            case EINGELOEST -> {
                // DAS PROTOKOLL NENNT DEN CODE NICHT - nur wer, wie viel und aus welcher
                // Bestellung. Das reicht, um eine Beschwerde nachzusehen.
                protokoll.info(wer.getName() + " hat einen Gutschein eingeloest ("
                        + sprache.goldmark(ergebnis.goldmark()) + ", Bestellung "
                        + ergebnis.bestellung() + ").");
                yield betrag(GutscheinSatz.EINGELOEST, ergebnis.goldmark());
            }
            case OHNE_GOLD -> {
                protokoll.log(Level.SEVERE, "GUTSCHEIN OHNE GOLD: " + wer.getName()
                        + " (" + wer.getUniqueId() + ") hat den Gutschein der Bestellung "
                        + ergebnis.bestellung() + " eingeloest, die Gutschrift von "
                        + sprache.goldmark(ergebnis.goldmark()) + " ist GESCHEITERT."
                        + " Von Hand nachbuchen: /freimarken goldgeld " + wer.getName()
                        + " " + ergebnis.goldmark(), ergebnis.stoerung());
                yield betrag(GutscheinSatz.OHNE_GOLD, ergebnis.goldmark());
            }
            case UNGUELTIG -> sprache.bau(GutscheinSatz.UNGUELTIG, 1L, Einsatz.keine());
            case UNBEKANNT -> sprache.bau(GutscheinSatz.UNBEKANNT, 1L, Einsatz.keine());
            case SCHON_EINGELOEST -> sprache.bau(GutscheinSatz.SCHON_EINGELOEST, 1L,
                    Einsatz.keine());
        });
        return Command.SINGLE_SUCCESS;
    }

    /** Ein Satz mit dem Betrag in Goldmark - das Wort kommt aus der Sprachdatei. */
    private List<Component> betrag(GutscheinSatz satz, long goldmark) {
        return sprache.bau(satz, 1L, Einsatz.von("betrag", sprache.goldmark(goldmark)));
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private void sende(Audience an, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            an.sendMessage(zeile);
        }
    }
}
