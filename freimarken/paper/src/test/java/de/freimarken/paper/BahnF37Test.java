package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F37: der Boden der Marktstadt in Scheiben, der Hohlraum unter der Decke und das
 * Nachziehen nach einem abgebrochenen Zurueckbau.
 *
 * <p>Raster wie in {@code WegbauTest}: Parzellen 0..63, Weg 64..70 (Mauern auf 64 und 70).
 */
@DisplayName("Bahn F37: Bodenlauf in Scheiben, Hohlraum, /freimarken boden")
class BahnF37Test {

    private static final String WELT = "freimarken:marktstadt";
    private static final int UNTEN = -64;
    private static final int B = Stadtboden.BODEN;

    private final Rasterplan plan = Rasterplan.marktstadt();
    private final UUID anna = UUID.randomUUID();

    private Parzelle feld(long eltern, int x, int z) {
        return new Parzelle(1L, WELT, x, z, anna, Set.of(), eltern, Instant.EPOCH,
                Art.PARZELLE, 7L, Zustand.AKTIV);
    }

    private List<Parzelle> gruppe(int... xz) {
        List<Parzelle> felder = new ArrayList<>();
        for (int i = 0; i < xz.length; i += 2) {
            felder.add(feld(7L, xz[i], xz[i + 1]));
        }
        return felder;
    }

    private static Bodenlauf.Auftrag auftrag(Wegbau.Lauf<?> lauf, List<String> mitschrift,
                                            String name, boolean schreibt, UUID fuer) {
        return new Bodenlauf.Auftrag(lauf, () -> mitschrift.add(name + ":" + lauf.ergebnis()),
                fehler -> mitschrift.add(name + ":wurf"), schreibt, fuer, name);
    }

    @Test
    @DisplayName("37f-1 Hohlraum unter einer stehengelassenen Decke wird gezaehlt und gefuellt")
    void hohlraumUnterDecke() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        List<Parzelle> zwei = gruppe(0, 0, 1, 0);
        wegbau.fuelle(zwei, List.of());
        // Ein Keller auf 57..59 unter der Fuge, darueber Erde auf 60 und 61: die Decke.
        for (int y = B - 5; y <= B - 3; y++) {
            welt.setze(67, y, 30, Material.AIR);
        }
        welt.setze(67, B - 4, 30, Material.CHEST);
        assertEquals(new Wegbau.Aufwand(1, 2), wegbau.aufwandBeimAuftrennen(zwei, List.of()),
                "die Truhe im Keller verschwindet, zwei Luftstellen werden gefuellt");
        wegbau.baueZurueck(zwei, List.of());
        assertEquals(Set.of(), welt.abweichungen().keySet(), "kein Hohlraum bleibt");
    }

    @Test
    @DisplayName("37f-2 eine grosse Arbeit laeuft in Scheiben; Auftrennen und sofort wieder"
            + " Zusammenlegen ergibt das frische Bauland (EINE Reihe)")
    void scheibenUndReihenfolge() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        Bodenlauf lauf = new Bodenlauf(wegbau, Logger.getAnonymousLogger());
        List<String> mitschrift = new ArrayList<>();
        List<Parzelle> vier = gruppe(0, 0, 1, 0, 0, 1, 1, 1);
        int n = wegbau.fuelle(vier, List.of());
        java.util.Map<Probewelt.Ort, Material> gefuellt = welt.abweichungen();

        // Zurueckbau: rund 1.900 Fugenspalten bis zur Unterkante sind weit ueber dem Mass.
        lauf.stelle(auftrag(wegbau.rueckbauLauf(vier, List.of()), mitschrift, "zurueck",
                true, null));
        assertEquals(1, lauf.offen(), "der Befehl hat nur die erste Scheibe gemacht");
        assertEquals(List.of(), mitschrift);
        // Sofort wieder zusammenlegen - das Fuellen stellt sich HINTEN an.
        lauf.stelle(auftrag(wegbau.fuellLauf(vier, List.of()), mitschrift, "fuellen", true,
                null));
        assertEquals(2, lauf.offen());
        int takte = 0;
        while (lauf.offen() > 0 && takte < 100) {
            lauf.takt();
            takte++;
        }
        assertTrue(takte >= 1, "der Rest kam aus dem Takt");
        assertEquals(List.of("zurueck:" + n, "fuellen:" + n), mitschrift);
        assertEquals(gefuellt, welt.abweichungen(), "die Welt ist das frische Bauland");
    }

    @Test
    @DisplayName("37f-3 Abschalten: was schreibt, laeuft zu Ende; Abschaetzungen fallen weg,"
            + " eine neue desselben Spielers ersetzt die offene")
    void leerlaufenUndErsetzen() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        Bodenlauf lauf = new Bodenlauf(wegbau, Logger.getAnonymousLogger());
        List<String> mitschrift = new ArrayList<>();
        List<Parzelle> vier = gruppe(0, 0, 1, 0, 0, 1, 1, 1);
        int n = wegbau.fuelle(vier, List.of());
        UUID bert = UUID.randomUUID();
        lauf.stelle(auftrag(wegbau.aufwandLauf(vier, List.of()), mitschrift, "alt", false,
                bert));
        assertEquals(1, lauf.offen(), "die Abschaetzung bis zur Unterkante ist ueber dem Mass");
        lauf.stelle(auftrag(wegbau.aufwandLauf(vier, List.of()), mitschrift, "neu", false,
                bert));
        assertEquals(1, lauf.offen(), "die alte Abschaetzung ist ersetzt");
        lauf.stelle(auftrag(wegbau.rueckbauLauf(vier, List.of()), mitschrift, "zurueck",
                true, null));
        assertEquals(2, lauf.offen());
        lauf.leerlaufen();
        assertEquals(0, lauf.offen());
        assertEquals(List.of("zurueck:" + n), mitschrift);
        assertEquals(Set.of(), welt.abweichungen().keySet(), "der Weg ist ganz zurueck");
    }

    @Test
    @DisplayName("37f-4 Nachziehen nach abgebrochenem Herausloesen: Vorschau zaehlt, ok zieht"
            + " nach wie ein ganzer Zurueckbau; Laterne und Bau der bleibenden Gruppe stehen")
    void nachziehenNachAbbruch() {
        List<Parzelle> l = gruppe(0, 0, 1, 0, 0, 1);
        List<Parzelle> bleibend = gruppe(0, 0, 0, 1);
        Probewelt abgebrochen = vorbereitet();
        Probewelt ganz = vorbereitet();

        // Die Ablage hat 1/0 herausgeloest; der Zurueckbau bricht nach 40 Spalten ab.
        Wegbau.Lauf<Integer> halb = new Wegbau(plan, abgebrochen).rueckbauLauf(l,
                List.of(bleibend));
        for (int i = 0; i < 40; i++) {
            halb.spalte();
        }
        assertTrue(halb.offen() > 0);
        assertEquals(Material.OAK_PLANKS, abgebrochen.bei(67, B + 1, 30),
                "der Bau auf der Fuge steht noch - Gras auf dem Weg");
        new Wegbau(plan, ganz).baueZurueck(l, List.of(bleibend));

        Wegbau wegbau = new Wegbau(plan, abgebrochen);
        Wegbau.Nachzug vorschau = wegbau.nachzugLauf(0, 0, List.of(bleibend), false)
                .bisZumEnde();
        assertTrue(vorschau.spalten() > 0);
        assertEquals(1, vorschau.aufwand().verschwindet(), "der Bau auf der alten Fuge");
        assertEquals(0, vorschau.geaendert(), "die Vorschau setzt nichts");
        Wegbau.Bereich b = vorschau.bereich();
        assertNotNull(b, "die Vorschau nennt, wo [37f-4b]");
        assertTrue(b.vonX() >= 64 && b.bisX() <= 70 && b.vonZ() <= 30 && b.bisZ() >= 30,
                "der Bereich liegt auf der alten Fuge und umfasst den Bau: " + b);
        assertEquals(Material.OAK_PLANKS, abgebrochen.bei(67, B + 1, 30));

        Wegbau.Nachzug getan = wegbau.nachzugLauf(0, 0, List.of(bleibend), true).bisZumEnde();
        assertEquals(vorschau.spalten(), getan.spalten());
        assertEquals(ganz.abweichungen(), abgebrochen.abweichungen(),
                "nachgezogen sieht die Welt aus wie nach einem ganzen Zurueckbau");
        assertEquals(Material.LANTERN, abgebrochen.bei(30, B + 1, -3), "die Laterne steht");
        assertEquals(Material.OAK_PLANKS, abgebrochen.bei(30, B + 1, 67),
                "der Bau auf der Fuge der bleibenden Gruppe steht");
        assertEquals(0, wegbau.nachzugLauf(0, 0, List.of(bleibend), false).bisZumEnde()
                .spalten(), "danach passt alles");
    }

    /** L-Gruppe 0/0 + 1/0 + 0/1 gefuellt, je ein Bau auf beiden Fugen, eine Laterne am Weg. */
    private Probewelt vorbereitet() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        new Wegbau(plan, welt).fuelle(gruppe(0, 0, 1, 0, 0, 1), List.of());
        welt.setze(67, B + 1, 30, Material.OAK_PLANKS);
        welt.setze(30, B + 1, 67, Material.OAK_PLANKS);
        welt.setze(30, B + 1, -3, Material.LANTERN);
        return welt;
    }

    @Test
    @DisplayName("37f-5 Bauland einer bestehenden Gruppe fasst das Nachziehen nie an - auch"
            + " einen Boden aus Steinziegeln mit Truhe darauf nicht")
    void baulandBleibtUnberuehrt() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        List<Parzelle> zwei = gruppe(0, 0, 1, 0);
        wegbau.fuelle(zwei, List.of());
        welt.setze(67, B, 30, Material.STONE_BRICKS);
        welt.setze(67, B + 1, 30, Material.CHEST);
        welt.setze(64, B, 10, Material.SMOOTH_STONE);
        java.util.Map<Probewelt.Ort, Material> vorher = welt.abweichungen();
        assertEquals(0, wegbau.nachzugLauf(0, 0, List.of(zwei), false).bisZumEnde()
                .spalten(), "die Vorschau sieht nichts zu tun");
        wegbau.nachzugLauf(0, 0, List.of(zwei), true).bisZumEnde();
        assertEquals(vorher, welt.abweichungen(), "Boden und Truhe des Eigentuemers stehen");
        assertEquals(Material.CHEST, welt.bei(67, B + 1, 30));
    }

    @Test
    @DisplayName("37f-6 Quelltext: Takt und Leerlaufen im Plugin verdrahtet; alle Bodenarbeit"
            + " der Befehle geht durch den Bodenlauf")
    void verdrahtet() {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String plugin = Quellen.ohneKommentare(Quellen.text(
                quellen.resolve("FreimarkenPlugin.java")));
        assertEquals(1, Quellen.zaehle(plugin, "runTaskTimer(this, befehle::bodenTakt, 1L, 1L)"));
        assertEquals(1, Quellen.zaehle(plugin, "befehle.bodenLeerlaufen()"));
        assertEquals(1, Quellen.zaehle(plugin, ".bodenEinhaengen("));
        String befehle = Quellen.ohneKommentare(Quellen.text(
                quellen.resolve("ParzellenBefehle.java")));
        for (String sofort : List.of("wegbau.fuelle(", "wegbau.baueZurueck(",
                "wegbau.aufwandBeimAuftrennen(")) {
            assertEquals(0, Quellen.zaehle(befehle, sofort), sofort);
        }
        assertEquals(3, Quellen.zaehle(befehle, "bodenlauf.stelle("),
                "andereDenBoden, schaetze und bodenNachziehen");
        // [37f-6b] die Rueckfrage an EINER Stelle fuer beide Warnungen, der Fehler der
        // Abschaetzung erreicht den Spieler, die offene Abschaetzung faellt vor der Tat weg,
        // und die Protokollzeile nennt alle Felder.
        assertEquals(3, Quellen.zaehle(befehle, "erstAufWunsch("), "Methode + zwei Warnungen");
        assertEquals(1, Quellen.zaehle(befehle,
                "fehler -> aufwandFehlerZeilen(sprache).forEach(spieler::sendMessage)"));
        assertEquals(1, Quellen.zaehle(befehle, "bodenlauf.verwirf(spieler.getUniqueId());"));
        assertEquals(1, Quellen.zaehle(befehle, ".append(\" (Felder\")"));
        assertEquals(2, Quellen.zaehle(befehle, "Commands.literal(\"abschaetzen\")"));
    }

    /** Ein Protokoll, das mitschreibt: "STUFE: Text". */
    private static Logger mitschreibend(List<String> zeilen) {
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord satz) {
                zeilen.add(satz.getLevel() + ": " + satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return protokoll;
    }

    @Test
    @DisplayName("37f-9 Abschalten: auch eine Abschaetzung HINTER einer schreibenden Arbeit"
            + " faellt weg")
    void leerlaufenHinterSchreibendem() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        Bodenlauf lauf = new Bodenlauf(wegbau, Logger.getAnonymousLogger());
        List<String> mitschrift = new ArrayList<>();
        List<Parzelle> vier = gruppe(0, 0, 1, 0, 0, 1, 1, 1);
        int n = wegbau.fuelle(vier, List.of());
        lauf.stelle(auftrag(wegbau.rueckbauLauf(vier, List.of()), mitschrift, "zurueck",
                true, null));
        lauf.stelle(auftrag(wegbau.aufwandLauf(vier, List.of()), mitschrift, "schaetzung",
                false, UUID.randomUUID()));
        assertEquals(2, lauf.offen(), "beide stehen noch in der Reihe");
        long vorher = wegbau.zugriffe();
        lauf.leerlaufen();
        assertEquals(List.of("zurueck:" + n), mitschrift, "keine Zeile der Abschaetzung");
        assertTrue(wegbau.zugriffe() - vorher < 150_000L,
                "die Abschaetzung wurde nicht mehr gelesen: " + (wegbau.zugriffe() - vorher));
    }

    @Test
    @DisplayName("37f-10 die Klage nach einem Wurf: nur eine schreibende Arbeit verweist auf"
            + " /freimarken boden")
    void klageNachWurf() {
        Probewelt heil = new Probewelt(plan, UNTEN);
        Weltgriff kaputt = new Weltgriff() {
            @Override
            public int unten() {
                return heil.unten();
            }

            @Override
            public int oben(int x, int z) {
                return heil.oben(x, z);
            }

            @Override
            public Material bei(int x, int y, int z) {
                throw new IllegalStateException("Chunk nicht geladen");
            }

            @Override
            public void setze(int x, int y, int z, Material block) {
                heil.setze(x, y, z, block);
            }
        };
        Wegbau wegbau = new Wegbau(plan, kaputt);
        List<String> protokoll = new ArrayList<>();
        Bodenlauf lauf = new Bodenlauf(wegbau, mitschreibend(protokoll));
        List<String> mitschrift = new ArrayList<>();
        List<Parzelle> zwei = gruppe(0, 0, 1, 0);
        lauf.stelle(auftrag(wegbau.aufwandLauf(zwei, List.of()), mitschrift, "Abschaetzung",
                false, anna));
        lauf.stelle(auftrag(wegbau.rueckbauLauf(zwei, List.of()), mitschrift, "Zurueckbau",
                true, null));
        assertEquals(List.of("Abschaetzung:wurf", "Zurueckbau:wurf"), mitschrift);
        assertEquals(List.of("SEVERE: Bodenlauf: Abschaetzung abgebrochen"
                        + " (IllegalStateException) - nur gelesen, an der Welt hat sich nichts"
                        + " geaendert.",
                "SEVERE: Bodenlauf: Zurueckbau abgebrochen (IllegalStateException) - die"
                        + " Ablage stimmt, die Welt nicht; /freimarken boden zieht sie nach."),
                protokoll);
        assertEquals(List.of("&#d9564d  Die Abschaetzung liess sich nicht beenden. Es hat sich"
                + " nichts geaendert - sag einem Operator Bescheid."), List.of(Sprachprobe.bild(
                ParzellenBefehle.aufwandFehlerZeilen(Sprachprobe.spracheAusDemJar()))));
    }

    @Test
    @DisplayName("37f-11 wer auftrennt, verliert seine offene Abschaetzung - fremde und"
            + " schreibende Arbeit bleiben")
    void verwirftNurDieEigeneAbschaetzung() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        Bodenlauf lauf = new Bodenlauf(wegbau, Logger.getAnonymousLogger());
        List<String> mitschrift = new ArrayList<>();
        List<Parzelle> vier = gruppe(0, 0, 1, 0, 0, 1, 1, 1);
        UUID bert = UUID.randomUUID();
        lauf.stelle(auftrag(wegbau.rueckbauLauf(vier, List.of()), mitschrift, "zurueck",
                true, anna));
        lauf.stelle(auftrag(wegbau.aufwandLauf(vier, List.of()), mitschrift, "anna", false,
                anna));
        lauf.stelle(auftrag(wegbau.aufwandLauf(vier, List.of()), mitschrift, "bert", false,
                bert));
        // Der Zurueckbau ist nach drei Befehlsscheiben fertig, Annas Abschaetzung angelesen.
        assertEquals(2, lauf.offen());
        lauf.verwirf(anna);
        assertEquals(1, lauf.offen(), "nur Annas Abschaetzung ist weg");
        while (lauf.offen() > 0) {
            lauf.takt();
        }
        assertEquals(List.of("zurueck", "bert"), mitschrift.stream()
                .map(zeile -> zeile.substring(0, zeile.indexOf(':'))).toList());
    }

    @Test
    @DisplayName("37f-12 schreibende Arbeit ueber mehrere Ticks: Beginn und Ende im Protokoll;"
            + " eine kleine bleibt still")
    void beginnUndEndeImProtokoll() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        List<String> protokoll = new ArrayList<>();
        Bodenlauf lauf = new Bodenlauf(wegbau, mitschreibend(protokoll));
        List<String> mitschrift = new ArrayList<>();
        lauf.stelle(auftrag(wegbau.fuellLauf(gruppe(0, 0, 1, 0), List.of()), mitschrift,
                "klein", true, null));
        assertEquals(List.of(), protokoll, "im Befehl fertig - kein Absturzfenster");
        List<Parzelle> vier = gruppe(2, 0, 3, 0, 2, 1, 3, 1);
        wegbau.fuelle(vier, List.of());
        lauf.stelle(auftrag(wegbau.rueckbauLauf(vier, List.of()), mitschrift,
                "Zurueckbau 2/0 (Felder 2/0 3/0 2/1 3/1)", true, null));
        assertEquals(List.of("INFO: Bodenlauf: Zurueckbau 2/0 (Felder 2/0 3/0 2/1 3/1) beginnt"
                + " und laeuft ueber mehrere Ticks - fehlt die Zeile 'fertig', dort mit"
                + " /freimarken boden nachziehen."), protokoll);
        while (lauf.offen() > 0) {
            lauf.takt();
        }
        assertEquals("INFO: Bodenlauf: Zurueckbau 2/0 (Felder 2/0 3/0 2/1 3/1) fertig.",
                protokoll.get(protokoll.size() - 1));
        assertEquals(2, protokoll.size());
    }

    @Test
    @DisplayName("37f-13 Fuellen ueberschreibt nur, was der Weg-Generator gelegt hat - was der"
            + " Spieler vor seiner Spalte gebaut hat, bleibt")
    void fuellenLaesstFruehenBauStehen() {
        Probewelt welt = new Probewelt(plan, UNTEN);
        Wegbau wegbau = new Wegbau(plan, welt);
        // Die Ablage sagt schon Bauland, das Fuellen steht noch in der Schlange.
        welt.setze(67, B + 1, 30, Material.CHEST);
        welt.setze(66, B, 20, Material.DIRT);
        assertEquals(Material.STONE_BRICK_SLAB, welt.bei(64, B + 1, 10), "Mauer am Rand");
        wegbau.fuelle(gruppe(0, 0, 1, 0), List.of());
        assertEquals(Material.CHEST, welt.bei(67, B + 1, 30), "die Truhe steht");
        assertEquals(Material.GRASS_BLOCK, welt.bei(67, B, 30), "darunter Bauland");
        assertEquals(Material.DIRT, welt.bei(66, B, 20), "der ersetzte Weg-Stein bleibt Erde");
        assertEquals(Material.GRASS_BLOCK, welt.bei(64, B, 10), "die Mauer wird Bauland");
        assertEquals(Material.AIR, welt.bei(64, B + 1, 10), "die Halbstufe geht");
    }

    @Test
    @DisplayName("37f-14 Rueckfrage ab 800 Fugenspalten: zwei Felder darunter, drei darueber")
    void rueckfrageGrenze() {
        assertTrue(!Bodenlauf.mitRueckfrage(Bodenlauf.RUECKFRAGE_AB_SPALTEN - 1));
        assertTrue(Bodenlauf.mitRueckfrage(Bodenlauf.RUECKFRAGE_AB_SPALTEN));
        assertEquals(800, Bodenlauf.RUECKFRAGE_AB_SPALTEN);
        Wegbau wegbau = new Wegbau(plan, new Probewelt(plan, UNTEN));
        int zwei = wegbau.aufwandLauf(gruppe(0, 0, 1, 0), List.of()).offen();
        int drei = wegbau.aufwandLauf(gruppe(0, 0, 1, 0, 2, 0), List.of()).offen();
        assertTrue(!Bodenlauf.mitRueckfrage(zwei), "zwei Felder: " + zwei);
        assertTrue(Bodenlauf.mitRueckfrage(drei), "drei Felder: " + drei);
    }

    private final List<String> gerufen = new ArrayList<>();

    private Befehlsprobe baum(boolean eingehaengt) {
        BundBefehle bund = new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null);
        if (eingehaengt) {
            bund.bodenEinhaengen((an, wer, x, z, ok) -> gerufen.add(wer + ":" + x + "/" + z
                    + (ok ? ":ok" : "")));
        }
        return new Befehlsprobe(List.of(bund.freimarken()));
    }

    @Test
    @DisplayName("37f-7 /freimarken boden: nur mit verwalten; ohne ok Vorschau, mit ok"
            + " Nachziehen; unvollstaendig die Benutzung; nicht eingehaengt nicht bereit")
    void zweig() throws CommandSyntaxException {
        Befehlsprobe baum = baum(true);
        Spielerprobe ohneRecht = new Spielerprobe("Dora", Spielerprobe.kennungAus(371));
        for (String form : List.of("freimarken boden", "freimarken boden 1 2",
                "freimarken boden 1 2 ok")) {
            assertThrows(CommandSyntaxException.class, () -> baum.tippe(form, ohneRecht),
                    form);
        }
        Spielerprobe team = new Spielerprobe("Tilo", Spielerprobe.kennungAus(372),
                BundBefehle.RECHT_VERWALTEN);
        baum.tippe("freimarken boden 1 -2", team);
        baum.tippe("freimarken boden 1 -2 ok", team);
        assertEquals(List.of("Tilo:1/-2", "Tilo:1/-2:ok"), gerufen);
        baum.tippeAufDerKonsole("freimarken boden");
        baum.tippeAufDerKonsole("freimarken boden 1");
        var hilfeSatz = Bodennachzug.hilfeZeilen(Sprachprobe.spracheAusDemJar());
        assertEquals(List.of("Benutzung: /freimarken boden x z zeigt, was am Weg um Parzelle"
                + " x/z nicht zur Ablage passt; mit ok dahinter wird nachgezogen."),
                klar(hilfeSatz));
        String hilfe = Sprachprobe.bild(hilfeSatz.get(0));
        assertEquals(List.of(hilfe, hilfe), baum.konsoleBild());
        assertEquals(2, gerufen.size());

        Befehlsprobe roh = baum(false);
        roh.tippeAufDerKonsole("freimarken boden 0 0 ok");
        assertEquals(List.of("&#a5b4bf/freimarken boden ist nicht bereit - ohne Marktstadt"
                + " gibt es keinen Weg nachzuziehen."), roh.konsoleBild());
    }

    @Test
    @DisplayName("37f-8 die Worte der Vorschau und des Nachziehens")
    void worte() {
        assertEquals(List.of("Boden um Parzelle 2/-1: Weg und Mauer passen zur Ablage -"
                + " nichts zu tun."), klar(Bodennachzug.zeilen(S, 2, -1, false,
                new Wegbau.Nachzug(0, new Wegbau.Aufwand(0, 0), 0, null))));
        assertEquals(List.of("Boden um Parzelle 2/-1: 5 Spalten passen nicht zur Ablage.",
                "Betroffen: x 64 bis 70, z -7 bis 3 - Weg-Schmuck der Stadt dort wuerde mit"
                        + " geraeumt.",
                "Dabei verschwinden 3 Bloecke, 4 Fehlstellen werden gefuellt.",
                "Nachziehen mit /freimarken boden 2 -1 ok"), klar(Bodennachzug.zeilen(S, 2, -1,
                false, new Wegbau.Nachzug(5, new Wegbau.Aufwand(3, 4), 0,
                        new Wegbau.Bereich(64, -7, 70, 3)))));
        assertEquals(List.of("Boden um Parzelle 2/-1 nachgezogen: 5 Spalten, 9 Bloecke"
                + " gesetzt."), klar(Bodennachzug.zeilen(S, 2, -1, true,
                new Wegbau.Nachzug(5, new Wegbau.Aufwand(0, 0), 9, null))));
        assertEquals(List.of("Boden um Parzelle 2/-1: abgebrochen, siehe Serverprotokoll."),
                klar(Bodennachzug.fehlerZeilen(S, 2, -1)));
    }

    private static final Sprache S = Sprachprobe.spracheAusDemJar();

    private static List<String> klar(List<net.kyori.adventure.text.Component> zeilen) {
        List<String> raus = new ArrayList<>();
        zeilen.forEach(z -> raus.add(net.kyori.adventure.text.serializer.plain
                .PlainTextComponentSerializer.plainText().serialize(z)));
        return raus;
    }
}
