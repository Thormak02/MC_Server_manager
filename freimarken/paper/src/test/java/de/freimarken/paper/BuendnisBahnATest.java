package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Buendnis-Chat und Verdrahtung (Bahn A, A39)")
class BuendnisBahnATest {

    private static final UUID ANNA = new UUID(0L, 0xA1L);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private static Player spieler(List<String> mitschrift) {
        return (Player) Proxy.newProxyInstance(BuendnisBahnATest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> ANNA;
                    case "getName" -> "Anna";
                    case "sendMessage" -> {
                        mitschrift.add(PlainTextComponentSerializer.plainText()
                                .serialize((Component) a[0]));
                        yield null;
                    }
                    case "hashCode" -> ANNA.hashCode();
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException("Player." + m.getName());
                });
    }

    private static BuendnisBefehle befehle(List<Component> stumm, List<String> rufe) {
        return new BuendnisBefehle(() -> null, () -> null, () -> "freistadt", SPRACHE,
                wer -> {
                    rufe.add("stumm?" + wer);
                    return stumm;
                }, Runnable::run, List::of, Logger.getLogger("BuendnisBahnATest"), wer -> { });
    }

    @Test
    @DisplayName("39a-12 Buendnis-Chat per Befehl: stumm heisst die Zeilen der Strafwache, nichts"
            + " sonst - ohne Stummschaltung geht derselbe Weg weiter bis zum Buendnis")
    void stummPerBefehl() {
        List<String> rufe = new ArrayList<>();
        List<String> mitschrift = new ArrayList<>();
        befehle(List.of(Component.text("STUMM-ABSAGE")), rufe)
                .sprich(spieler(mitschrift), "hallo Buendnis");
        assertEquals(List.of("stumm?" + ANNA), rufe);
        assertEquals(List.of("STUMM-ABSAGE"), mitschrift);
        // Gegenprobe: nicht stumm - dann kommt er an der Wache vorbei und hoert, dass er in
        // keinem Buendnis ist (die Stelle, an der sonst verteilt wird).
        List<String> frei = new ArrayList<>();
        befehle(List.of(), new ArrayList<>()).sprich(spieler(frei), "hallo Buendnis");
        assertEquals(SPRACHE.bau(BuendnisSatz.CHAT_KEIN_BUENDNIS, 1L, Einsatz.keine())
                .stream().map(PlainTextComponentSerializer.plainText()::serialize).toList(),
                frei);
    }

    @Test
    @DisplayName("39a-13 Buendnis-Chat: ein Gutscheincode geht nie hinaus")
    void gutscheincode() {
        List<String> mitschrift = new ArrayList<>();
        befehle(List.of(), new ArrayList<>()).sprich(spieler(mitschrift),
                "nimm ABCD-EFGH-JKLM-NPQR");
        List<String> erwartet = SPRACHE.bau(GutscheinSatz.IM_CHAT, 1L, Einsatz.keine())
                .stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
        assertTrue(de.freimarken.kern.Befehlszeile.enthaeltCode("nimm ABCD-EFGH-JKLM-NPQR"));
        assertEquals(erwartet, mitschrift);
    }

    @Test
    @DisplayName("39a-14 Verdrahtung: Umschalter hinter den Wachen, Strafwache am Chat,"
            + " eigener Stadtende-Haken, Befehl angemeldet, Neuladen")
    void verdrahtung() {
        String befehle = quelle("BuendnisBefehle.java");
        assertTrue(befehle.contains("@EventHandler(priority = EventPriority.NORMAL,"
                + " ignoreCancelled = true)"), "Umschalter");
        String plugin = quelle("FreimarkenPlugin.java");
        assertTrue(plugin.contains(": strafwache.absageFuerChat(wer, Spielername.von(wer)),\n"),
                "Strafwache am Buendnis-Chat");
        // [A39, Pruefer] runTask nur auf einem eingeschalteten Plugin - wie die Messwache.
        assertTrue(plugin.contains("                aufgabe -> {\n"
                + "                    if (isEnabled()) {\n"
                + "                        getServer().getScheduler().runTask(this, aufgabe);\n"),
                "isEnabled vor runTask");
        assertTrue(plugin.contains(
                "stelle.melde(wer, de.freimarken.kern.Lebenszeichen.SPRECHEN);"),
                "Messstelle am Umschalter");
        assertTrue(plugin.contains("        stadtmenue.gibBuendnis(() -> buendnisbuch);\n"),
                "Buendnis-Knopf beim Ratsherrn verdrahtet");
        String menue = quelle("Stadtmenue.java");
        assertTrue(menue.contains(
                "            case BUENDNIS_AUSKUNFT -> buendnisDa() ? buendnis(wer, b, s)"),
                "Seite des Buendnis-Knopfs");
        assertTrue(menue.contains("new Menuetafel.Ziel.Seite(BUENDNIS)"), "Buendnis-Knopf");
        assertTrue(plugin.contains("freistadtbuch.gibBuendnisende(neu::stadtEndetImZug);"),
                "Stadtende");
        assertTrue(plugin.contains("registerEvents(buendnisBefehle, this);"), "Umschalter an");
        assertTrue(plugin.contains("verzeichnis.register(buendnisBefehle.buendnis(),"), "Befehl");
        assertTrue(plugin.contains("Buendnisliste.neuladezeilen(buendniswerte,"), "Neuladen");
        assertTrue(plugin.contains("        richteBuendnisseEin();\n"), "Einrichten gerufen");
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError("Quelle fehlt: " + name);
    }
}
