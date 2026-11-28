package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Verknuepfung;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;

/**
 * {@code /verknuepfen} - ein Einmalcode fuer die Spielerseite (Schritt 17, Plan 12b.2).
 *
 * <p><b>Fuer JEDEN Spieler</b> ({@code default: true}), ohne Argument: Der Code beweist,
 * dass derjenige gerade mit diesem Minecraft-Konto auf dem Server steht. Mehr braucht die
 * Seite nicht - kein Passwort, keine Mailadresse.
 *
 * <p><b>Der Klartext steht genau an EINER Stelle: in der Antwort an den Spieler.</b> Nicht
 * in der Ablage (dort steht der Hash), nicht im Protokoll (dort steht nur, DASS jemand
 * einen Code geholt hat). Der Manager liest das Serverprotokoll mit, und ein Code darin
 * waere waehrend seiner Frist ein Zugang zum Konto des Spielers.
 *
 * <p><b>Anklickbar macht ihn das PROGRAMM, nicht die Sprachdatei.</b> Deren Vorrat kennt
 * mit Absicht kein {@code <click>} (siehe {@link Sprache#VORRAT}): Ein Klick-Tag in der
 * Datei koennte einen Befehl im Namen des Spielers ausloesen. Hier haengt der Befehl an
 * jede Zeile, in der der Code steht, ein {@link ClickEvent#copyToClipboard} mit genau
 * diesem Code - und mit nichts anderem.
 */
final class VerknuepfBefehle {

    /**
     * Wer einen Code holen darf - jeder Spieler. Angemeldet mit {@code default: true}.
     *
     * <p>Das LITERAL steht hier und nicht im Kern: {@code GrenzeTest} 31al liest die
     * {@code "freimarken.*"}-Literale dieses Moduls und haelt sie gegen die
     * {@code plugin.yml}.
     */
    static final String RECHT = "freimarken.verknuepfen";

    /** Der Name des Befehls. */
    static final String ARGUMENT = "verknuepfen";

    /** Die Uhr - als Naht, damit eine Probe einen festen Zeitpunkt hereingeben kann. */
    interface Uhr {
        Instant jetzt();
    }

    private final Verknuepfung verknuepfung;
    private final Sprache sprache;
    private final Uhr uhr;
    private final Logger protokoll;

    VerknuepfBefehle(Verknuepfung verknuepfung, Sprache sprache, Uhr uhr,
                     Logger protokoll) {
        if (verknuepfung == null || sprache == null || uhr == null || protokoll == null) {
            throw new IllegalArgumentException("/verknuepfen braucht die Verknuepfung,"
                    + " Sprache, eine Uhr und das Protokoll");
        }
        this.verknuepfung = verknuepfung;
        this.sprache = sprache;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    /** Der Baum: nur {@code /verknuepfen}, ohne Argument. */
    LiteralCommandNode<CommandSourceStack> verknuepfen() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::stelleAus)
                .build();
    }

    private int stelleAus(CommandContext<CommandSourceStack> z) {
        if (!(z.getSource().getSender() instanceof Player wer)) {
            // Gelesen und nicht verborgen: Ein Betreiber, der den Befehl an der Konsole
            // probiert, soll lesen, warum er dort nichts tut.
            sende(z.getSource().getSender(),
                    sprache.bau(VerknuepfSatz.NUR_SPIELER, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        Verknuepfung.Ausstellung aus;
        try {
            aus = verknuepfung.stelleAus(wer.getUniqueId(), uhr.jetzt());
        } catch (IllegalStateException gestoert) {
            // Den TYP in die Zeile - ein Programmfehler saehe sonst aus wie ein
            // Datenbankausfall. Weder Code noch Hash stehen in der Meldung der Ablage.
            protokoll.warning("Fuer " + wer.getName() + " liess sich kein"
                    + " Verknuepfungscode ablegen: " + gestoert.getClass().getSimpleName()
                    + ": " + gestoert.getMessage() + ". Sein voriger Code gilt weiter.");
            sende(wer, sprache.bau(VerknuepfSatz.GESTOERT, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        // DAS PROTOKOLL NENNT DEN CODE NICHT - nur, dass einer ausgestellt ist und bis
        // wann er gilt. Das reicht, um eine Beschwerde ("ich habe keinen bekommen")
        // nachzusehen.
        protokoll.info(wer.getName() + " hat einen Verknuepfungscode geholt (gilt bis "
                + aus.giltBis() + ").");
        sende(wer, kopierbar(sprache.bau(VerknuepfSatz.CODE, aus.fristMinuten(),
                Einsatz.von("code", aus.anzeige())
                        .mit("minuten", aus.fristMinuten())
                        .mit("adresse", aus.adresse())), aus.anzeige()));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Jede Zeile, in der der Code steht, kopiert ihn beim Anklicken.
     *
     * <p>Gefragt wird der TEXT der Zeile und nicht ihre Stelle im Satz: Der Betreiber
     * darf den Satz umbauen und den Code in die zweite Zeile stellen. Kopiert wird die
     * Anzeigeform mit Strich - die Seite nimmt sie so, wie sie gezeigt wird.
     */
    static List<Component> kopierbar(List<Component> zeilen, String code) {
        PlainTextComponentSerializer klartext = PlainTextComponentSerializer.plainText();
        List<Component> fertig = new ArrayList<>(zeilen.size());
        for (Component zeile : zeilen) {
            fertig.add(klartext.serialize(zeile).contains(code)
                    ? zeile.clickEvent(ClickEvent.copyToClipboard(code))
                    : zeile);
        }
        return fertig;
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private void sende(Audience an, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            an.sendMessage(zeile);
        }
    }
}
