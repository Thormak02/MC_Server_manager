package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Art;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Rasterplan;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zustand;
import io.papermc.paper.command.brigadier.Commands;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.bukkit.Material;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn N53 [18.12.2026]: den abgebrochenen Zurueckbau nachholen (Plan 6.3, "Offen").
 *
 * <p>Den Befehl dafuer gibt es seit F37: {@code /freimarken boden <x> <z> [ok]}, Recht
 * {@code freimarken.verwalten}. Diese Bahn baut keinen zweiten - ein zweiter Befehl fuer
 * dieselbe Tat waere ein zweiter Ort fuer dieselbe Regel. Sie verbuergt, was die
 * Entscheidung vom 18.12. verlangt und die F37-Proben nur zum Teil festhalten: das GANZE
 * Auftrennen (ohne bleibende Gruppe), die Auswahl als Mengenaussage neben einer
 * bestehenden Gruppe, die oeffentliche Haelfte eines abgebrochenen Fuellens, Recht und
 * Bestaetigung gegen die anderen Team-Rechte und die Verdrahtung auf denselben Code.
 *
 * <p>Raster wie in {@code WegbauTest}: Parzellen 0..63, Weg 64..70 (Mauern auf 64 und 70).
 */
@DisplayName("Bahn N53: Zurueckbau nachholen (/freimarken boden)")
class ZurueckbauBahnN53Test {

    private static final String WELT = "freimarken:markstadt";
    private static final int UNTEN = -64;
    private static final int B = Stadtboden.BODEN;

    private final Rasterplan plan = Rasterplan.alt();
    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    private Parzelle feld(UUID wer, long eltern, int x, int z) {
        return new Parzelle(1L, WELT, x, z, wer, Set.of(), eltern, Instant.EPOCH,
                Art.PARZELLE, 7L, Zustand.AKTIV);
    }

    private List<Parzelle> gruppe(UUID wer, long eltern, int... xz) {
        List<Parzelle> felder = new ArrayList<>();
        for (int i = 0; i < xz.length; i += 2) {
            felder.add(feld(wer, eltern, xz[i], xz[i + 1]));
        }
        return felder;
    }

    /**
     * Annas Gruppe 0/0 + 1/0 gefuellt (und je weitere), dazu: auf ihrer Fuge ein Bau zwei
     * Bloecke hoch und daneben ein Loch zwei tief; auf beiden Parzellen ein Bau direkt an
     * der Kante zur Fuge und ein Boden aus Steinziegeln; eine Laterne der Stadt am
     * oeffentlichen Weg.
     */
    private Probewelt mitBauten(List<Parzelle> annas, List<List<Parzelle>> weitere) {
        Probewelt welt = new Probewelt(plan, UNTEN);
        new Wegbau(plan, welt).fuelle(annas, List.of());
        for (List<Parzelle> andere : weitere) {
            new Wegbau(plan, welt).fuelle(andere, List.of());
        }
        welt.setze(67, B + 1, 30, Material.OAK_PLANKS);
        welt.setze(67, B + 2, 30, Material.OAK_PLANKS);
        welt.setze(66, B, 20, Material.AIR);
        welt.setze(66, B - 1, 20, Material.AIR);
        welt.setze(63, B + 1, 30, Material.OAK_PLANKS);
        welt.setze(63, B, 31, Material.STONE_BRICKS);
        welt.setze(71, B + 1, 30, Material.OAK_PLANKS);
        welt.setze(30, B + 1, -3, Material.LANTERN);
        return welt;
    }

    /** Ein Zurueckbau, der nach fuenf Spalten abbricht - die Ablage hat schon aufgeloest. */
    private void brichAb(Probewelt welt, List<Parzelle> gruppe) {
        Wegbau.Lauf<Integer> halb = new Wegbau(plan, welt).rueckbauLauf(gruppe, List.of());
        for (int i = 0; i < 5; i++) {
            halb.spalte();
        }
        assertTrue(halb.offen() > 0, "der Lauf muss offen bleiben, sonst prueft das nichts");
        assertEquals(Material.OAK_PLANKS, welt.bei(67, B + 2, 30),
                "der Bau auf der alten Fuge steht noch - Gras auf dem Weg");
        assertEquals(Material.AIR, welt.bei(66, B, 20), "das Loch ist noch offen");
    }

    /** Die Stellen, an denen sich zwei Abzuege der Welt unterscheiden. */
    private static Set<Probewelt.Ort> geaendert(Map<Probewelt.Ort, Material> vorher,
                                               Map<Probewelt.Ort, Material> nachher) {
        Set<Probewelt.Ort> orte = new HashSet<>(vorher.keySet());
        orte.addAll(nachher.keySet());
        orte.removeIf(ort -> java.util.Objects.equals(vorher.get(ort), nachher.get(ort)));
        return orte;
    }

    @Test
    @DisplayName("53n-1 ganzes Auftrennen abgebrochen: die Vorschau setzt keinen Block, ok"
            + " macht die Welt gleich einem ganzen Zurueckbau - Bauten auf den Parzellen und"
            + " die Laterne bleiben")
    void ganzesAuftrennenNachgeholt() {
        List<Parzelle> zwei = gruppe(anna, 7L, 0, 0, 1, 0);
        Probewelt abgebrochen = mitBauten(zwei, List.of());
        Probewelt ganz = mitBauten(zwei, List.of());
        brichAb(abgebrochen, zwei);
        new Wegbau(plan, ganz).baueZurueck(zwei, List.of());
        assertNotEquals(ganz.abweichungen(), abgebrochen.abweichungen(),
                "der Abbruch hat etwas stehen lassen");

        // Die Ablage kennt keine Gruppe mehr: bodenNachziehen findet um 0/0 nur
        // Einzelparzellen, also keine Gruppe - wie hier.
        Wegbau wegbau = new Wegbau(plan, abgebrochen);
        Map<Probewelt.Ort, Material> vorher = abgebrochen.abweichungen();
        Wegbau.Nachzug vorschau = wegbau.nachzugLauf(0, 0, List.of(), false).bisZumEnde();
        assertTrue(vorschau.spalten() > 0, "die Vorschau sieht den Rest");
        assertTrue(vorschau.aufwand().verschwindet() >= 2, "beide Stockwerke des Baus: "
                + vorschau.aufwand());
        assertTrue(vorschau.aufwand().verfuellt() >= 2, "das Loch: " + vorschau.aufwand());
        assertEquals(0, vorschau.geaendert());
        assertEquals(vorher, abgebrochen.abweichungen(), "die Vorschau setzt keinen Block");
        assertNotNull(vorschau.bereich());

        Wegbau.Nachzug getan = wegbau.nachzugLauf(0, 0, List.of(), true).bisZumEnde();
        assertEquals(vorschau.spalten(), getan.spalten(), "Zusage und Tat zaehlen gleich");
        assertTrue(getan.geaendert() > 0);
        assertEquals(ganz.abweichungen(), abgebrochen.abweichungen(),
                "nachgezogen sieht die Welt aus wie nach einem ganzen Zurueckbau");
        assertEquals(Material.OAK_PLANKS, abgebrochen.bei(63, B + 1, 30), "Annas Bau auf 0/0");
        assertEquals(Material.STONE_BRICKS, abgebrochen.bei(63, B, 31), "Annas Boden auf 0/0");
        assertEquals(Material.OAK_PLANKS, abgebrochen.bei(71, B + 1, 30), "Annas Bau auf 1/0");
        assertEquals(Material.LANTERN, abgebrochen.bei(30, B + 1, -3), "die Laterne");
        assertEquals(0, wegbau.nachzugLauf(1, 0, List.of(), false).bisZumEnde().spalten(),
                "von der anderen Parzelle aus gesehen passt danach alles");
        assertEquals(0, wegbau.nachzugLauf(0, 0, List.of(), false).bisZumEnde().spalten(),
                "ein zweites ok haette nichts mehr zu tun");
    }

    @Test
    @DisplayName("53n-2 Auswahl: neben einer bestehenden Gruppe aendert das Nachziehen nur die"
            + " Naht der aufgeloesten Gruppe - nie eine Parzelle, nie die Fuge der anderen")
    void nurDieNahtDerAufgeloestenGruppe() {
        List<Parzelle> annas = gruppe(anna, 7L, 0, 0, 1, 0);
        List<Parzelle> berts = gruppe(bert, 8L, 0, 1, 1, 1);
        Probewelt abgebrochen = mitBauten(annas, List.of(berts));
        Probewelt ganz = mitBauten(annas, List.of(berts));
        for (Probewelt welt : List.of(abgebrochen, ganz)) {
            // Bert hat auf seiner Fuge (x 64..70, z 71..134) Steinziegel gelegt - sieht aus
            // wie Mauer, ist aber Bauland - und eine Truhe darauf; daneben Holz auf Gras.
            welt.setze(66, B, 100, Material.STONE_BRICKS);
            welt.setze(66, B + 1, 100, Material.CHEST);
            welt.setze(68, B + 1, 90, Material.OAK_PLANKS);
        }
        brichAb(abgebrochen, annas);
        new Wegbau(plan, ganz).baueZurueck(annas, List.of());

        // Das Team zieht um beide angrenzenden Zellen nach; die Ablage kennt dort nur noch
        // Berts Gruppe (Zellen 0/1 und 1/1 liegen in den neun Zellen um beide).
        Wegbau wegbau = new Wegbau(plan, abgebrochen);
        Map<Probewelt.Ort, Material> vorher = abgebrochen.abweichungen();
        wegbau.nachzugLauf(0, 0, List.of(berts), true).bisZumEnde();
        wegbau.nachzugLauf(0, 1, List.of(berts), true).bisZumEnde();
        Set<Probewelt.Ort> orte = geaendert(vorher, abgebrochen.abweichungen());

        assertFalse(orte.isEmpty(), "es gab etwas nachzuziehen");
        List<Probewelt.Ort> falsch = new ArrayList<>();
        for (Probewelt.Ort ort : orte) {
            boolean aufParzelle = plan.feldBei(ort.x(), ort.z()) == Rasterplan.Feld.PARZELLE;
            boolean aufBertsFuge = ort.x() >= 64 && ort.x() <= 70 && ort.z() >= 71
                    && ort.z() <= 134;
            boolean inAnnasNaht = ort.x() >= 64 && ort.x() <= 70 && ort.z() >= -1
                    && ort.z() <= 64;
            if (aufParzelle || aufBertsFuge || !inAnnasNaht) {
                falsch.add(ort);
            }
        }
        assertEquals(List.of(), falsch, "nur die Naht der aufgeloesten Gruppe (x 64..70,"
                + " z -1..64) - nie eine Parzelle, nie Berts Fuge");
        assertEquals(Material.STONE_BRICKS, abgebrochen.bei(66, B, 100), "Berts Boden");
        assertEquals(Material.CHEST, abgebrochen.bei(66, B + 1, 100), "Berts Truhe");
        assertEquals(Material.OAK_PLANKS, abgebrochen.bei(68, B + 1, 90), "Berts Bau");
        assertEquals(ganz.abweichungen(), abgebrochen.abweichungen(),
                "nachgezogen = ein ganzer Zurueckbau neben der bestehenden Gruppe");
        assertEquals(0, wegbau.nachzugLauf(0, 1, List.of(berts), false).bisZumEnde()
                .spalten(), "um Berts Zelle passt danach alles");
    }

    @Test
    @DisplayName("53n-3 Fuellen abgebrochen: nachgezogen werden nur die Mauerstuecke an den"
            + " Bandenden (oeffentlich) - die Fuge ist laut Ablage Bauland und bleibt, wie"
            + " sie ist")
    void fuellenNurDieOeffentlicheHaelfte() {
        List<Parzelle> zwei = gruppe(anna, 7L, 0, 0, 1, 0);
        // Die Ablage hat zusammengelegt, der Fuellauftrag kam nicht mehr dran (Absturz
        // direkt danach). Anna baut schon auf ihrer Fuge: Holz auf dem Glattstein und ein
        // Boden aus Steinziegeln - beides darf sie, die Fuge ist ihr Bauland.
        Probewelt welt = new Probewelt(plan, UNTEN);
        welt.setze(67, B + 1, 30, Material.OAK_PLANKS);
        welt.setze(66, B, 10, Material.STONE_BRICKS);
        Probewelt ganz = new Probewelt(plan, UNTEN);
        new Wegbau(plan, ganz).fuelle(zwei, List.of());

        Map<Probewelt.Ort, Material> mauerstuecke = new HashMap<>();
        ganz.abweichungen().forEach((ort, block) -> {
            if (block == Material.STONE_BRICKS || block == Material.STONE_BRICK_SLAB) {
                mauerstuecke.put(ort, block);
            }
        });
        assertFalse(mauerstuecke.isEmpty(), "das Fuellen setzt Mauerstuecke");

        Map<Probewelt.Ort, Material> vorher = welt.abweichungen();
        Wegbau.Nachzug n = new Wegbau(plan, welt).nachzugLauf(0, 0, List.of(zwei), true)
                .bisZumEnde();
        assertEquals(mauerstuecke.keySet(), geaendert(vorher, welt.abweichungen()),
                "geaendert genau die Mauerstuecke, die das Fuellen gesetzt haette");
        mauerstuecke.forEach((ort, block) -> assertEquals(block,
                welt.bei(ort.x(), ort.y(), ort.z()), "Mauerstueck " + ort));
        assertEquals(mauerstuecke.size(), 2 * n.spalten(), "je Mauerstueck zwei Schichten");
        assertEquals(Material.SMOOTH_STONE, welt.bei(67, B, 30),
                "die Fuge sieht weiter nach Weg aus - harmlos, sie ist Bauland");
        assertEquals(Material.OAK_PLANKS, welt.bei(67, B + 1, 30), "Annas Holz");
        assertEquals(Material.STONE_BRICKS, welt.bei(66, B, 10), "Annas Boden");
    }

    private final List<String> gerufen = new ArrayList<>();

    private Befehlsprobe baum() {
        BundBefehle bund = new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null);
        bund.bodenEinhaengen((an, wer, x, z, ok) -> gerufen.add(wer + ":" + x + "/" + z
                + (ok ? ":ok" : ":vorschau")));
        return new Befehlsprobe(List.of(bund.freimarken()));
    }

    @Test
    @DisplayName("53n-4 Recht und Bestaetigung: nur freimarken.verwalten - besitz, geld,"
            + " werkzeug und bauen.ueberall reichen nicht; erst ok setzt etwas")
    void rechtUndBestaetigung() throws CommandSyntaxException {
        Befehlsprobe baum = baum();
        int kennung = 5301;
        for (String recht : List.of(BundBefehle.RECHT_BESITZ, BundBefehle.RECHT_GELD,
                BundBefehle.RECHT_WERKZEUG, Schutzwache.UEBERALL)) {
            Spielerprobe andere = new Spielerprobe("Olaf", Spielerprobe.kennungAus(kennung++),
                    recht);
            for (String form : List.of("freimarken boden 0 0", "freimarken boden 0 0 ok")) {
                assertThrows(CommandSyntaxException.class, () -> baum.tippe(form, andere),
                        recht + ": " + form);
            }
        }
        assertEquals(List.of(), gerufen, "ohne verwalten kommt nichts beim Nachzug an");

        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(kennung),
                BundBefehle.RECHT_VERWALTEN);
        baum.tippe("freimarken boden 0 -1", team);
        assertEquals(List.of("Tilo:0/-1:vorschau"), gerufen, "ohne ok nur die Vorschau");
        baum.tippe("freimarken boden 0 -1 ok", team);
        assertEquals(List.of("Tilo:0/-1:vorschau", "Tilo:0/-1:ok"), gerufen);
        assertThrows(CommandSyntaxException.class,
                () -> baum.tippe("freimarken boden 0 -1 jetzt", team),
                "ein anderes Wort ist keine Bestaetigung");
        assertEquals(2, gerufen.size());
    }

    @Test
    @DisplayName("53n-5 Quelltext: das Nachziehen laeuft ueber DENSELBEN Zurueckbau"
            + " (zurueck, ueberDieSpalte, zaehle, Gruppenflaeche.anspruch) - keine zweite"
            + " Solltabelle, Recht verwalten, tun durchgereicht, Protokollzeile nur beim Tun")
    void derselbeZurueckbau() {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String wegbau = Quellen.ohneKommentare(Quellen.text(quellen.resolve("Wegbau.java")));
        // Alle Bloecke kommen aus Stadtboden - eine zweite Tabelle hier waere eine zweite
        // Fassung der Zurueckbau-Regeln.
        assertFalse(Pattern.compile("Material\\.[A-Z_]{2,}").matcher(wegbau).find(),
                "Wegbau nennt keinen Block selbst");
        assertEquals(1, Quellen.zaehle(wegbau, "private int zurueck("));
        assertEquals(1, Quellen.zaehle(wegbau, "private void ueberDieSpalte("));
        int rueckbau = wegbau.indexOf("Lauf<Integer> rueckbauLauf(");
        int nachzug = wegbau.indexOf("Lauf<Nachzug> nachzugLauf(");
        int ziehNach = wegbau.indexOf("private void ziehNach(");
        int zurueck = wegbau.indexOf("private int zurueck(");
        assertTrue(rueckbau >= 0 && rueckbau < nachzug && nachzug < ziehNach
                && ziehNach < zurueck, "Reihenfolge der Methoden in Wegbau");
        assertTrue(wegbau.substring(rueckbau, nachzug)
                        .contains("zurueck(s.x(), s.z(), s.mitGruppe(), s.ohneGruppe())"),
                "der Zurueckbau schreibt ueber zurueck(...)");
        assertTrue(wegbau.substring(nachzug, ziehNach)
                        .contains("Gruppenflaeche.anspruch(plan, flaechen, x, z)"),
                "das Soll des Nachzugs kommt aus derselben Regel wie beim Auftrennen");
        String zieh = wegbau.substring(ziehNach, zurueck);
        assertTrue(zieh.contains("zurueck(x, z, Rasterplan.Feld.PARZELLE, soll)"),
                "eine Spalte mit Gras: derselbe Zurueckbau einer Fuge");
        assertTrue(zieh.contains("ueberDieSpalte(x, z, Rasterplan.Feld.PARZELLE, soll,")
                        && zieh.contains("zaehle(aufwand, ist, gefuellt, zurueck)"),
                "die Vorschau zaehlt dieselbe Spalte mit derselben Wertung");
        assertTrue(zieh.contains("if (soll == Rasterplan.Feld.PARZELLE) {"),
                "Bauland laut Ablage fasst das Nachziehen nie an");

        String befehle = Quellen.ohneKommentare(Quellen.text(
                quellen.resolve("ParzellenBefehle.java")));
        assertEquals(1, Quellen.zaehle(befehle, "wegbau.nachzugLauf("));
        // Vorschau ohne Wirkung reicht bis hierher: Der Befehl gibt sein tun unveraendert an
        // den Lauf und an den Bodenlauf weiter, und die Gruppen kommen aus der Ablage.
        int nachziehen = befehle.indexOf("void bodenNachziehen(");
        int danach = befehle.indexOf("static List<Component> auftrennenWarnungZeilen(");
        assertTrue(nachziehen > 0 && danach > nachziehen, "bodenNachziehen gefunden");
        String rumpf = befehle.substring(nachziehen, danach);
        assertTrue(rumpf.contains("buch.gruppenFelder(welt,"), "die Gruppen aus der Ablage");
        assertTrue(rumpf.contains("wegbau.nachzugLauf(zelleX, zelleZ,")
                && rumpf.contains("List.copyOf(gruppen.values()), tun);"),
                "tun geht unveraendert an den Lauf - sonst schriebe die Vorschau");
        assertTrue(rumpf.contains("tun, null, \"Nachzug \""),
                "nur das Tun ist eine schreibende Arbeit im Bodenlauf");
        int info = befehle.indexOf("protokoll.info(\"Boden um \"");
        assertTrue(info > 0 && befehle.lastIndexOf("if (tun) {", info) > befehle.indexOf(
                "void bodenNachziehen("), "die INFO-Zeile nur beim Tun");
        String bund = Quellen.ohneKommentare(Quellen.text(quellen.resolve("BundBefehle.java")));
        int boden = bund.indexOf("Commands.literal(\"boden\")");
        assertTrue(boden > 0, "der Zweig boden");
        assertTrue(bund.substring(boden, boden + 120).contains(".requires(darfVerwalten())"),
                "Recht verwalten direkt am Zweig");
        assertEquals(1, Quellen.zaehle(bund, "rufeBoden(z, true)"), "nur ok fuehrt aus");
        String plugin = Quellen.ohneKommentare(Quellen.text(
                quellen.resolve("FreimarkenPlugin.java")));
        assertEquals(1, Quellen.zaehle(plugin, "parzellen.bodenNachziehen(an, wer, x, z, ok)"));
    }
}
