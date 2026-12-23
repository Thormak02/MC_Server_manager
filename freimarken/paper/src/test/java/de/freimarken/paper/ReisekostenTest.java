package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Reisekasse;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Reisekosten an der Reise [06.12.2026, Senke B3].
 *
 * <p>Erreichbar ist alles VOR {@code Reise.pruefe}: Der Geld-Riegel sitzt davor. Das Ziel
 * liegt darum bei y 100000 - wer zahlen kann, kommt am Geld vorbei und scheitert an der
 * Welthoehe, der naechsten Wache, die ohne Server antwortet. Was hinter {@code pruefe}
 * liegt (Abbuchen, Erstatten), pruefen {@code ReisekasseTest} und {@link #erstattung}.
 */
class ReisekostenTest {

    private static final Reise.Zutritt ALLES_OFFEN =
            (wer, welt) -> java.util.Optional.empty();

    private World welt;
    private SpeicherKasse kasse;
    private Reisekasse reisekasse;
    private Reise reise;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        // Ein Griff, der nur die Hoehe kennt und bei jedem Block WIRFT: Kaeme eine Probe
        // bis zur Bodenpruefung, saehe man es - die Welthoehe haelt vorher an.
        Serverprobe.keineWeltenMehr();
        welt = Serverprobe.welt("minecraft:kornmark", new Weltgriff() {
            @Override
            public int unten() {
                return -64;
            }

            @Override
            public int oben(int x, int z) {
                throw new UnsupportedOperationException("Diese Probe liest keinen Boden");
            }

            @Override
            public org.bukkit.Material bei(int x, int y, int z) {
                throw new UnsupportedOperationException("Diese Probe liest keinen Boden");
            }

            @Override
            public void setze(int x, int y, int z, org.bukkit.Material block) {
                throw new UnsupportedOperationException("Diese Probe baut nicht");
            }
        });
        kasse = new SpeicherKasse(1_000L);
        reisekasse = new Reisekasse(kasse, new Speicherzug());
        // Eigene Zahlen statt der Vorgabe: Die Probe haengt nicht an den Werkspreisen.
        Reisekostenwerte werte = new Reisekostenwerte(210L, 220L, 230L, 240L, 250L,
                java.util.Map.of("nether", 500L), 160L);
        reise = new Reise(Logger.getLogger("ReisekostenTest"), new Rueckweg(),
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), ALLES_OFFEN, reisekasse, () -> werte,
                "altfurt");
    }

    private Spielerprobe spieler(String name, int zahl, String... rechte) {
        String[] alle = java.util.Arrays.copyOf(rechte, rechte.length + 1);
        alle[rechte.length] = Aufwaermzeit.RECHT_SOFORT;
        return new Spielerprobe(name, Spielerprobe.kennungAus(zahl), alle).inWelt(welt);
    }

    /** Ein Ziel, das an der Welthoehe scheitert - die naechste Wache nach dem Geld. */
    private Location zuHoch() {
        return new Location(welt, 0.5, 100_000, 0.5);
    }

    @Test
    @DisplayName("Zu wenig Geld: Absage mit Preis, kein Teleport, nichts gebucht")
    void zuWenigGeld() {
        Spielerprobe cara = spieler("Cara", 1);
        kasse.abbuchen(cara.kennung(), 900L, Buchungsgrund.BETREIBER_ABZUG);
        Player p = cara.spieler();

        reise.fuehre(p, zuHoch(), "Kornmark", null,
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.ZURUECK)));

        assertEquals(1, cara.chatBild().size(), cara.chatBild().toString());
        assertTrue(cara.chatBild().get(0).contains("kostet dich 240"),
                cara.chatBild().get(0));
        assertFalse(cara.chatBild().get(0).contains("Welthoehe"));
        assertEquals(100L, kasse.guthaben(cara.kennung()));
    }

    @Test
    @DisplayName("37d-q - /warp mit Anzeigenamen: der Preis kommt vom Schluessel, der Satz nennt den Anzeigenamen")
    void preisVomSchluesselSatzMitAnzeigenamen() {
        // 400 Mark: genug fuer den allgemeinen Warp (250), zu wenig fuer den eigenen
        // Preis von nether (500). Suchte der Preis unter dem Anzeigenamen, kaeme 250
        // heraus, und die Reise liefe bis an die Welthoehe.
        Spielerprobe cara = spieler("Cara", 37);
        kasse.abbuchen(cara.kennung(), 600L, Buchungsgrund.BETREIBER_ABZUG);
        Player p = cara.spieler();

        reise.fuehre(p, zuHoch(), "nether", "Die Unterwelt", null,
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.WARP_WELT)),
                Reise.NACHHER_NICHTS);

        assertEquals(1, cara.chatBild().size(), cara.chatBild().toString());
        assertTrue(cara.chatBild().get(0).contains("Reiseziel Die Unterwelt: Die Reise kostet"
                + " dich 500"), cara.chatBild().get(0));
        assertEquals(400L, kasse.guthaben(cara.kennung()));
    }

    @Test
    @DisplayName("Genug Geld: der Riegel laesst durch - gebucht wird erst im Sprung")
    void genugGeld() {
        Spielerprobe cara = spieler("Cara", 2);
        Player p = cara.spieler();

        reise.fuehre(p, zuHoch(), "Kornmark", null,
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.ZURUECK)));

        assertEquals(1, cara.chatBild().size(), cara.chatBild().toString());
        assertTrue(cara.chatBild().get(0).contains("Welthoehe"), cara.chatBild().get(0));
        assertEquals(1_000L, kasse.guthaben(cara.kennung()), "vor dem Sprung kein Abzug");
    }

    @Test
    @DisplayName("Tore und Portale (alte Fassung, FREI) fragen keine Kasse - auch ohne Geld")
    void torUndPortalFrei() {
        Spielerprobe cara = spieler("Cara", 3);
        kasse.abbuchen(cara.kennung(), 1_000L, Buchungsgrund.BETREIBER_ABZUG);

        reise.fuehre(cara.spieler(), zuHoch(), "Osttor", (Quader) null);

        assertEquals(1, cara.chatBild().size(), cara.chatBild().toString());
        assertTrue(cara.chatBild().get(0).contains("Welthoehe"), cara.chatBild().get(0));
        assertEquals(0L, kasse.guthaben(cara.kennung()));
    }

    @Test
    @DisplayName("Jeder Weg sein Preis: /warp altfurt frei, /zurueck nach Altfurt nicht")
    void jederWeg() {
        Player p = spieler("Cara", 4).spieler();

        assertEquals(List.of(), reise.anteile(
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.WARP_WELT)), "altfurt"));
        assertEquals(List.of(new Reise.Anteil(p, 250L)), reise.anteile(
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.WARP_WELT)), "kornmark"));
        assertEquals(List.of(new Reise.Anteil(p, 500L)), reise.anteile(
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.WARP_WELT)), "nether"));
        assertEquals(List.of(new Reise.Anteil(p, 240L)), reise.anteile(
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.ZURUECK)), "altfurt"));
        assertEquals(List.of(new Reise.Anteil(p, 210L)), reise.anteile(
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.TPA)), "Anna"));
        assertEquals(List.of(new Reise.Anteil(p, 160L)), reise.anteile(
                List.of(new Reise.Zahler(p, Reisekostenwerte.Weg.WARP_FREISTADT)),
                "Stadt neustadt"));
        assertEquals(List.of(), reise.anteile(Reise.FREI, "kornmark"));
    }

    @Test
    @DisplayName("Mit freimarken.reisekosten.frei kostet nichts etwas")
    void rechtMachtFrei() {
        Player p = spieler("Olaf", 5, Reise.RECHT_REISEKOSTEN_FREI).spieler();

        assertEquals(List.of(), reise.anteile(List.of(
                new Reise.Zahler(p, Reisekostenwerte.Weg.ZURUECK),
                new Reise.Zahler(p, Reisekostenwerte.Weg.WARP_WELT)), "kornmark"));
    }

    @Test
    @DisplayName("/tpa zahlt der Fragende, /tpahere zahlen BEIDE je ihren Preis")
    void fahrgeld() {
        Player anna = spieler("Anna", 6).spieler();
        Player bert = spieler("Bert", 7).spieler();

        // /tpa: Anna fragt, Bert nimmt an und bleibt - Anna reist und zahlt.
        assertEquals(List.of(new Reise.Anteil(anna, 210L)), reise.anteile(
                AnfragenBefehle.fahrgeld(bert, anna, false), "Bert"));
        // /tpahere: Anna laedt ein, Bert nimmt an und reist - beide zahlen.
        assertEquals(List.of(new Reise.Anteil(anna, 220L), new Reise.Anteil(bert, 230L)),
                reise.anteile(AnfragenBefehle.fahrgeld(bert, anna, true), "Anna"));
    }

    @Test
    @DisplayName("/tpahere: kann einer nicht zahlen, bekommen BEIDE die Absage, nichts gebucht")
    void tpahereBeideAbsage() {
        Spielerprobe anna = spieler("Anna", 8);
        Spielerprobe bert = spieler("Bert", 9);
        kasse.abbuchen(bert.kennung(), 900L, Buchungsgrund.BETREIBER_ABZUG);

        reise.fuehre(bert.spieler(), zuHoch(), "Anna", null,
                AnfragenBefehle.fahrgeld(bert.spieler(), anna.spieler(), true));

        assertEquals(1, bert.chatBild().size(), bert.chatBild().toString());
        assertTrue(bert.chatBild().get(0).contains("kostet dich 230"),
                bert.chatBild().get(0));
        assertEquals(1, anna.chatBild().size(), anna.chatBild().toString());
        assertTrue(anna.chatBild().get(0).contains("Bert"), anna.chatBild().get(0));
        assertTrue(anna.chatBild().get(0).contains("nicht bezahlen"),
                anna.chatBild().get(0));
        assertEquals(1_000L, kasse.guthaben(anna.kennung()));
        assertEquals(100L, kasse.guthaben(bert.kennung()));
    }

    @Test
    @DisplayName("Scheitert der Teleport, kommt das Geld zurueck; gelingt er, die Quittung")
    void erstattung() {
        Spielerprobe anna = spieler("Anna", 10);
        Spielerprobe bert = spieler("Bert", 11);
        List<Reise.Anteil> anteile = reise.anteile(
                AnfragenBefehle.fahrgeld(bert.spieler(), anna.spieler(), true), "Anna");
        assertTrue(reisekasse.bezahle(anteile.stream()
                .map(a -> new Reisekasse.Posten(a.wer().getUniqueId(), a.betrag()))
                .toList()));
        assertEquals(780L, kasse.guthaben(anna.kennung()));

        reise.nachDemSprung(false, bert.spieler(), "Anna", "minecraft:kornmark", anteile);

        assertEquals(1_000L, kasse.guthaben(anna.kennung()));
        assertEquals(1_000L, kasse.guthaben(bert.kennung()));
        assertTrue(bert.chatBild().get(0).contains("nicht geklappt"), bert.chatBild()
                .toString());
        assertTrue(bert.chatBild().get(1).contains("230"), bert.chatBild().toString());
        assertTrue(anna.chatBild().get(0).contains("220"), anna.chatBild().toString());

        Spielerprobe cara = spieler("Cara", 12);
        reise.nachDemSprung(true, cara.spieler(), "Kornmark", "minecraft:kornmark",
                List.of(new Reise.Anteil(cara.spieler(), 250L)));
        assertEquals(1, cara.chatBild().size(), cara.chatBild().toString());
        assertTrue(cara.chatBild().get(0).contains("gekostet"), cara.chatBild().get(0));
    }

    @Test
    @DisplayName("Endet der Teleport mit einer AUSNAHME, kommt das Geld trotzdem zurueck")
    void ausnahmeErstattet() {
        // Gutachten W1 [07.12.2026]: thenAccept lief bei einem Wurf gar nicht - bezahlt,
        // stehen geblieben, keine Zeile.
        Spielerprobe dora = spieler("Dora", 13);
        List<Reise.Anteil> anteile = List.of(new Reise.Anteil(dora.spieler(), 250L));
        assertTrue(reisekasse.bezahle(List.of(new Reisekasse.Posten(dora.kennung(), 250L))));
        assertEquals(750L, kasse.guthaben(dora.kennung()));

        reise.werteAus(java.util.concurrent.CompletableFuture.failedFuture(
                new IllegalStateException("Chunk nicht ladbar")), dora.spieler(), "Kornmark",
                "minecraft:kornmark", anteile);

        assertEquals(1_000L, kasse.guthaben(dora.kennung()));
        assertTrue(dora.chatBild().get(0).contains("nicht geklappt"),
                dora.chatBild().toString());
        assertTrue(dora.chatBild().get(1).contains("250"), dora.chatBild().toString());
    }

    @Test
    @DisplayName("Wirft das Erstatten, steht es mit Posten im Protokoll - und nichts wirft weiter")
    void erstattenWirft() {
        Kasse echte = new SpeicherKasse(1_000L);
        Kasse kaputt = (Kasse) java.lang.reflect.Proxy.newProxyInstance(
                Kasse.class.getClassLoader(), new Class<?>[] {Kasse.class},
                (stellvertreter, methode, argumente) -> {
                    if (methode.getName().equals("gutschreiben")) {
                        throw new IllegalStateException("Datenbank weg");
                    }
                    try {
                        return methode.invoke(echte, argumente);
                    } catch (java.lang.reflect.InvocationTargetException wurf) {
                        throw wurf.getCause();
                    }
                });
        List<LogRecord> zeilen = new ArrayList<>();
        Logger protokoll = Logger.getLogger("ReisekostenTest-" + java.util.UUID.randomUUID());
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                zeilen.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Reisekostenwerte werte = new Reisekostenwerte(210L, 220L, 230L, 240L, 250L,
                java.util.Map.of(), 160L);
        Reise kaputteReise = new Reise(protokoll, new Rueckweg(),
                new Aufwaermzeit(null, Sprachprobe.spracheAusDemJar()),
                Sprachprobe.spracheAusDemJar(), ALLES_OFFEN,
                new Reisekasse(kaputt, new Speicherzug()), () -> werte, "altfurt");
        Spielerprobe emil = spieler("Emil", 14);

        kaputteReise.nachDemSprung(false, emil.spieler(), "Kornmark", "minecraft:kornmark",
                List.of(new Reise.Anteil(emil.spieler(), 250L)));

        List<LogRecord> schwer = zeilen.stream()
                .filter(satz -> satz.getLevel() == Level.SEVERE).toList();
        assertEquals(1, schwer.size(), zeilen.toString());
        assertTrue(schwer.get(0).getMessage().contains("NICHT erstattet"),
                schwer.get(0).getMessage());
        assertTrue(schwer.get(0).getMessage().contains(emil.kennung().toString()),
                schwer.get(0).getMessage());
        assertTrue(schwer.get(0).getMessage().contains("250"), schwer.get(0).getMessage());
        // Keine "erstattet"-Zeile an den Spieler - es ist ja nichts zurueckgekommen.
        assertEquals(1, emil.chatBild().size(), emil.chatBild().toString());
    }

    @Test
    @DisplayName("Verdrahtung: das Plugin baut die Reise MIT Kasse, jeder Bezahlweg reicht Zahler")
    void verdrahtung() {
        // Gutachten W1: Wolken-Riegel und Auswertung des Teleports haengen wirklich dran.
        assertTrue(quelle("FreimarkenPlugin.java").contains(
                "wolkenbuch, wolkenbuch == null ? null : weltschluessel(wolkenwelt))"));
        assertTrue(quelle("HeimatBefehle.java").contains("absage = wolkenAbsage("));
        // Seit E40 springt die Reise ueber Reise.Sprung; ab Werk ist das der Teleport
        // [Merge 40]. Die Auswertung haengt weiter am Sprung, und fuehre reicht TELEPORT.
        String reise = quelle("Reise.java");
        assertTrue(reise.contains("werteAus(sprung.springe(spieler, ziel),"));
        assertTrue(reise.contains("static final Sprung TELEPORT = (spieler, ziel) -> spieler.teleportAsync(ziel,"));
        assertTrue(reise.contains("() -> anteile(zahler, preisziel, ziel), TELEPORT,"));
        assertFalse(quelle("Reise.java").contains(".thenAccept("));
        // Eine Regel ohne Anschluss waere gruen geprueft und im Spiel wirkungslos: Der
        // alte Konstruktor ist frei, und nimmAn ist ohne Server nicht aufrufbar.
        assertTrue(quelle("FreimarkenPlugin.java").contains(
                "new de.freimarken.kern.Reisekasse(kasse, zug)"));
        assertTrue(quelle("FreimarkenPlugin.java").contains(
                "() -> wirtschaft.werte().reisekosten(), ankunftsweltName)"));
        String warp = quelle("WarpBefehle.java");
        assertTrue(warp.contains("new Reise.Zahler(spieler, Reisekostenwerte.Weg.WARP_WELT)"));
        assertTrue(warp.contains(
                "new Reise.Zahler(spieler, Reisekostenwerte.Weg.WARP_FREISTADT)"));
        // [R61b] Zum eigenen Grund zahlt nur der nicht, der im Ankunftshaus steht.
        assertTrue(warp.contains("reise.zumEigenen(spieler, freistadtwelt,"));
        assertTrue(quelle("FreimarkenPlugin.java").contains(
                "bezahlt\n                                            ? reise.zumEigenen(wer, ziel.getWorld(),"));
        assertTrue(quelle("RueckwegBefehle.java").contains(
                "new Reise.Zahler(spieler, Reisekostenwerte.Weg.ZURUECK)"));
        assertTrue(quelle("AnfragenBefehle.java").contains(
                "fahrgeld(annehmer, fragender, annehmerWandert)"));
        // Tore und Portale bleiben frei: Sie nennen keinen Zahler.
        assertFalse(quelle("Torwache.java").contains("Zahler"));
        assertFalse(quelle("Portalwache.java").contains("Zahler"));
    }

    private static String quelle(String name) {
        for (java.nio.file.Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }
}
