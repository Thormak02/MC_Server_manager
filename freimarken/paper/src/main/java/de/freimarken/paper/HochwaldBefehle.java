package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Hochwaldbuch;
import de.freimarken.kern.Sicherung;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * {@code /hochwald} - die Hochwald-Sicherung [13.12.2026, V45, Plan 8.2].
 *
 * <p>Am STANDORT bedient: {@code /hochwald} sagt, was hier liegt, und zeigt die Grenze des
 * Feldes kurz als Partikel; {@code sichern} kauft das Feld, auf dem man steht;
 * {@code liste} nennt die eigenen; {@code aufgeben} fragt, {@code aufgeben bestaetigen}
 * gibt das Feld ohne Erstattung zurueck. Die Regel, wer in einem Feld bauen darf, steht
 * NICHT hier, sondern in der {@link Hochwaldwache}.
 */
final class HochwaldBefehle {

    static final String ARGUMENT = "hochwald";

    /** Ansehen, sichern, aufgeben - fuer jeden (plugin.yml). */
    static final String RECHT = "freimarken.hochwald";

    /** So oft wird die Grenze gezeichnet, im Abstand von einer halben Sekunde. */
    private static final int GRENZE_MALE = 8;

    private final Hochwaldbuch buch;
    private final Sprache sprache;
    private final String weltschluessel;
    private final Supplier<Location> ankunft;
    private final Plugin plugin;

    /**
     * @param buch           null, wenn die Welt fehlt - dann sagt jeder Zweig es
     * @param weltschluessel die Hochwaldwelt, schon umgewandelt
     * @param ankunft        der Ankunftspunkt der Welt (Erscheinungspunkt)
     * @param plugin         fuer den Takt der Grenzpartikel; null zeichnet nichts
     */
    HochwaldBefehle(Hochwaldbuch buch, Sprache sprache, String weltschluessel,
                    Supplier<Location> ankunft, Plugin plugin) {
        this.buch = buch;
        this.sprache = sprache;
        this.weltschluessel = weltschluessel == null ? "" : weltschluessel;
        this.ankunft = ankunft;
        this.plugin = plugin;
    }

    LiteralCommandNode<CommandSourceStack> hochwald() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(this::zeigeHier)
                .then(Commands.literal("sichern")
                        .executes(this::sichere))
                .then(Commands.literal("liste")
                        .executes(this::zeigeListe))
                .then(Commands.literal("aufgeben")
                        .executes(z -> gibAuf(z, false))
                        .then(Commands.literal("bestaetigen")
                                .executes(z -> gibAuf(z, true))))
                .build();
    }

    private int zeigeHier(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        Location ort = ortImHochwald(spieler);
        if (ort == null) {
            return Command.SINGLE_SUCCESS;
        }
        int x = ort.getBlockX();
        int z = ort.getBlockZ();
        Optional<Sicherung> hier = buch.an(weltschluessel, x, z);
        String feld = feldText(x, z);
        if (hier.isPresent()) {
            Sicherung s = hier.get();
            sende(spieler, s.darfBauen(spieler.getUniqueId())
                    ? sprache.bau(HochwaldSatz.HIER_EIGENE, 1L, Einsatz.von("feld", feld))
                    : sprache.bau(HochwaldSatz.HIER_FREMD, 1L, Einsatz.von("feld", feld)
                            .mit("besitzer", Spielername.von(s.eigentuemer()))));
        } else if (imAnkunftsbereich(x, z)) {
            sende(spieler, sprache.bau(HochwaldSatz.HIER_ANKUNFT, 1L,
                    Einsatz.von("abstand", ankunftsabstand())));
            return Command.SINGLE_SUCCESS;
        } else {
            sende(spieler, sprache.bau(HochwaldSatz.HIER_FREI, 1L, Einsatz.von("feld", feld)
                    .mit("preis", sprache.betrag(buch.preis()))));
        }
        zeigeGrenze(spieler, x, z);
        return Command.SINGLE_SUCCESS;
    }

    private int sichere(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        Location ort = ortImHochwald(spieler);
        if (ort == null) {
            return Command.SINGLE_SUCCESS;
        }
        int x = ort.getBlockX();
        int z = ort.getBlockZ();
        Location punkt = ankunft.get();
        Hochwaldbuch.Entscheid entscheid = buch.sichern(weltschluessel,
                spieler.getUniqueId(), x, z, punkt.getBlockX(), punkt.getBlockZ());
        String feld = feldText(x, z);
        sende(spieler, switch (entscheid.bescheid()) {
            case ERTEILT -> sprache.bau(HochwaldSatz.GESICHERT, 1L, Einsatz.von("feld", feld)
                    .mit("preis", sprache.betrag(entscheid.kosten())));
            case AUS -> sprache.bau(HochwaldSatz.ABSAGE_AUS, 1L, Einsatz.keine());
            case ANKUNFT -> sprache.bau(HochwaldSatz.HIER_ANKUNFT, 1L,
                    Einsatz.von("abstand", ankunftsabstand()));
            case EIGENE -> sprache.bau(HochwaldSatz.HIER_EIGENE, 1L,
                    Einsatz.von("feld", feld));
            case SCHON_VERGEBEN -> sprache.bau(HochwaldSatz.HIER_FREMD, 1L,
                    Einsatz.von("feld", feld).mit("besitzer", entscheid.sicherung()
                            .map(s -> Spielername.von(s.eigentuemer())).orElse("-")));
            case GRENZE_ERREICHT -> sprache.bau(HochwaldSatz.ABSAGE_GENUG, 1L,
                    Einsatz.von("hoechstzahl", buch.hoechstzahl()));
            case STEUERSCHULD -> sprache.bau(HochwaldSatz.ABSAGE_STEUERSCHULD, 1L,
                    Einsatz.keine());
            case FREMDER_BAU -> sprache.bau(HochwaldSatz.ABSAGE_FREMDER_BAU, 1L,
                    Einsatz.keine());
            case ZU_WENIG_MARK -> sprache.bau(HochwaldSatz.ABSAGE_ZU_WENIG, 1L,
                    Einsatz.von("preis", sprache.betrag(entscheid.kosten())));
            case UNGEWISS -> sprache.bau(HochwaldSatz.ABSAGE_UNGEWISS, 1L, Einsatz.keine());
            case GESTOERT -> sprache.bau(HochwaldSatz.ABSAGE_GESTOERT, 1L, Einsatz.keine());
        });
        if (entscheid.erteilt()) {
            zeigeGrenze(spieler, x, z);
        }
        return Command.SINGLE_SUCCESS;
    }

    private int zeigeListe(CommandContext<CommandSourceStack> zusammenhang) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        if (buch == null) {
            sende(spieler, sprache.bau(HochwaldSatz.ABSAGE_KEINE_WELT, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        List<Sicherung> meine = buch.vonSpieler(weltschluessel, spieler.getUniqueId());
        String preis = sprache.betrag(buch.preis());
        if (meine.isEmpty()) {
            sende(spieler, sprache.bau(HochwaldSatz.LISTE_LEER, 1L,
                    Einsatz.von("preis", preis)));
            return Command.SINGLE_SUCCESS;
        }
        List<Component> zeilen = new ArrayList<>(sprache.bau(HochwaldSatz.LISTE_KOPF, 1L,
                Einsatz.von("anzahl", meine.size()).mit("preis", preis)));
        for (Sicherung s : meine) {
            zeilen.addAll(sprache.bau(HochwaldSatz.LISTE_ZEILE, 1L, Einsatz.von("feld",
                    feldText(buch.feldAnfang(s.zelleX()), buch.feldAnfang(s.zelleZ())))));
        }
        sende(spieler, zeilen);
        return Command.SINGLE_SUCCESS;
    }

    private int gibAuf(CommandContext<CommandSourceStack> zusammenhang, boolean bestaetigt) {
        Player spieler = spielerAus(zusammenhang);
        if (spieler == null) {
            return 0;
        }
        Location ort = ortImHochwald(spieler);
        if (ort == null) {
            return Command.SINGLE_SUCCESS;
        }
        int x = ort.getBlockX();
        int z = ort.getBlockZ();
        String feld = feldText(x, z);
        Optional<Sicherung> hier = buch.an(weltschluessel, x, z);
        if (hier.isEmpty()) {
            sende(spieler, sprache.bau(HochwaldSatz.AUFGEBEN_KEINE, 1L, Einsatz.keine()));
            return Command.SINGLE_SUCCESS;
        }
        if (!hier.get().darfBauen(spieler.getUniqueId())) {
            sende(spieler, sprache.bau(HochwaldSatz.HIER_FREMD, 1L, Einsatz.von("feld", feld)
                    .mit("besitzer", Spielername.von(hier.get().eigentuemer()))));
            return Command.SINGLE_SUCCESS;
        }
        if (!bestaetigt) {
            sende(spieler, sprache.bau(HochwaldSatz.AUFGEBEN_FRAGE, 1L,
                    Einsatz.von("feld", feld)));
            zeigeGrenze(spieler, x, z);
            return Command.SINGLE_SUCCESS;
        }
        sende(spieler, switch (buch.aufgeben(weltschluessel, spieler.getUniqueId(), x, z)) {
            case AUFGEGEBEN -> sprache.bau(HochwaldSatz.AUFGEGEBEN, 1L,
                    Einsatz.von("feld", feld));
            case KEINE -> sprache.bau(HochwaldSatz.AUFGEBEN_KEINE, 1L, Einsatz.keine());
            case FREMD -> sprache.bau(HochwaldSatz.HIER_FREMD, 1L, Einsatz.von("feld", feld)
                    .mit("besitzer", Spielername.von(hier.get().eigentuemer())));
            case GESTOERT -> sprache.bau(HochwaldSatz.ABSAGE_GESTOERT, 1L, Einsatz.keine());
        });
        return Command.SINGLE_SUCCESS;
    }

    /** "von..bis / von..bis" - nur Zahlen und Zeichen, kein Wort im Quelltext. */
    private String feldText(int x, int z) {
        int vonX = buch.feldAnfang(buch.feldNummer(x));
        int vonZ = buch.feldAnfang(buch.feldNummer(z));
        int kante = buch.feldgroesse() - 1;
        return vonX + ".." + (vonX + kante) + " / " + vonZ + ".." + (vonZ + kante);
    }

    private boolean imAnkunftsbereich(int x, int z) {
        Location punkt = ankunft.get();
        return buch.beruehrtAnkunft(x, z, punkt.getBlockX(), punkt.getBlockZ());
    }

    private long ankunftsabstand() {
        return buch.ankunftsabstand();
    }

    /** Zeichnet die Kante des Feldes kurz in Augenhoehe - nur fuer diesen Spieler. */
    private void zeigeGrenze(Player spieler, int x, int z) {
        if (plugin == null) {
            return;
        }
        int vonX = buch.feldAnfang(buch.feldNummer(x));
        int vonZ = buch.feldAnfang(buch.feldNummer(z));
        int kante = buch.feldgroesse();
        for (int mal = 0; mal < GRENZE_MALE; mal++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!spieler.isOnline()) {
                    return;
                }
                double y = spieler.getLocation().getY() + 1.2;
                for (int i = 0; i <= kante; i += 2) {
                    punkt(spieler, vonX + i, y, vonZ);
                    punkt(spieler, vonX + i, y, vonZ + kante);
                    punkt(spieler, vonX, y, vonZ + i);
                    punkt(spieler, vonX + kante, y, vonZ + i);
                }
            }, mal * 10L);
        }
    }

    private static void punkt(Player spieler, double x, double y, double z) {
        spieler.spawnParticle(Particle.HAPPY_VILLAGER, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
    }

    private Location ortImHochwald(Player spieler) {
        if (buch == null || weltschluessel.isEmpty()) {
            sende(spieler, sprache.bau(HochwaldSatz.ABSAGE_KEINE_WELT, 1L, Einsatz.keine()));
            return null;
        }
        Location ort = spieler.getLocation();
        if (ort.getWorld() == null
                || !weltschluessel.equals(ort.getWorld().key().asString())) {
            sende(spieler, sprache.bau(HochwaldSatz.ABSAGE_FALSCHE_WELT, 1L, Einsatz.keine()));
            return null;
        }
        return ort;
    }

    private static Player spielerAus(CommandContext<CommandSourceStack> zusammenhang) {
        return zusammenhang.getSource().getExecutor() instanceof Player spieler
                ? spieler
                : null;
    }

    private static void sende(Player wer, List<Component> zeilen) {
        for (Component zeile : zeilen) {
            wer.sendMessage(zeile);
        }
    }
}
