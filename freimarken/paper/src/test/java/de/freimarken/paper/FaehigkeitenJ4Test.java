package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitsregel;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Kettensuche;
import de.freimarken.kern.Wachstumsregel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** J4: Gutachten-Befunde und die Setz-/Wachstumsfaehigkeiten [08.12.2026]. */
class FaehigkeitenJ4Test {

    private static final Instant T0 = Instant.parse("2026-12-08T10:00:00Z");

    /** Eine Hand, die mitschreibt - VOR dem Wirken. */
    private static final class Hand implements Faehigkeiten.Hand {
        final Map<Faehigkeitsart, Instant> bereit = new EnumMap<>(Faehigkeitsart.class);
        final List<String> taten = new ArrayList<>();
        boolean haengt;

        @Override
        public Instant bereitAb(Player wer, Faehigkeitsart art) {
            return bereit.get(art);
        }

        @Override
        public void merkeBereitAb(Player wer, Faehigkeitsart art, Instant ab) {
            bereit.put(art, ab);
        }

        @Override
        public Faehigkeitsregel.Lage lage(Player wer) {
            return new Faehigkeitsregel.Lage(true, false, true);
        }

        @Override
        public void starte(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
            taten.add("starte " + art.schluessel());
        }

        @Override
        public void beende(Player wer, Faehigkeitsart art, Faehigkeiten.Endgrund grund) {
            taten.add("beende " + art.schluessel() + " " + grund);
        }

        @Override
        public void spaeter(Runnable was, long ticks) {
            taten.add("spaeter " + ticks);
        }

        @Override
        public boolean haengtNoch(Player wer, Faehigkeitsart art) {
            return haengt && art == Faehigkeitsart.GLUECKSKOEDER;
        }
    }

    private final Hand hand = new Hand();
    private final Spielerprobe cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1));

    private Faehigkeiten baue(Set<String> berufe, Map<String, Integer> stufen) {
        return new Faehigkeiten(() -> Berufsstufenwerte.VORGABE, wer -> berufe,
                wer -> stufen, (UUID wer, Instant j) -> true,
                Clock.fixed(T0, ZoneOffset.UTC), Sprachprobe.spracheAusDemJar(), hand);
    }

    @Test
    @DisplayName("1 - Dauer 0 (Giesskanne): wirkt einmal, kein Ablauf, kein Eintrag; dann Abklingen")
    void sofort() {
        Faehigkeiten f = baue(Set.of("bauer"), Map.of("bauer", 3));
        for (Faehigkeitsart art : List.of(Faehigkeitsart.GIESSKANNE, Faehigkeitsart.ERNTESEGEN)) {
            hand.taten.clear();
            cara.vergessen();
            assertEquals(Faehigkeitsregel.Grund.GUT, f.aktiviere(cara.spieler(), art).grund());
            assertEquals(List.of("starte " + art.schluessel()), hand.taten, "kein spaeter");
            assertFalse(f.wirkt(cara.kennung(), art));
            assertEquals(1, cara.chatBild().size());
            assertFalse(cara.chatBild().get(0).contains("Sekunden"), cara.chatBild().toString());
            assertEquals(T0.plusSeconds(art == Faehigkeitsart.GIESSKANNE ? 900 : 1800),
                    hand.bereit.get(art));
            assertEquals(Faehigkeitsregel.Grund.ABKLINGEN,
                    f.aktiviere(cara.spieler(), art).grund());
        }
    }

    @Test
    @DisplayName("2 - Anmeldung zum Wettbewerb beendet die Angel-Arten - auch ohne Eintrag, wenn noch etwas haengt")
    void anmeldung() {
        Faehigkeiten ohne = baue(Set.of("fischer"), Map.of("fischer", 2));
        assertFalse(ohne.beimAnmelden(cara.spieler()), "nichts wirkt, nichts haengt");
        assertEquals(List.of(), hand.taten);
        hand.haengt = true;
        assertTrue(ohne.beimAnmelden(cara.spieler()));
        assertEquals(List.of("beende glueckskoeder ABBRUCH"), hand.taten);
        assertTrue(ohne.wirktOderHaengt(cara.spieler(), Faehigkeitsart.GLUECKSKOEDER));
        hand.haengt = false;
        assertFalse(ohne.wirktOderHaengt(cara.spieler(), Faehigkeitsart.GLUECKSKOEDER));
    }

    @Test
    @DisplayName("3 - Wachstum: erst die Bauwache, dann das Ereignis; fremd ruft kein Ereignis, abgebrochen zaehlt nicht")
    void wachstumReihenfolge() {
        List<Wachstumsregel.Schub> ziele = List.of(
                new Wachstumsregel.Schub(new Kettensuche.Ort(0, 0, 0), 7),
                new Wachstumsregel.Schub(new Kettensuche.Ort(1, 0, 0), 7),
                new Wachstumsregel.Schub(new Kettensuche.Ort(2, 0, 0), 7));
        List<String> mit = new ArrayList<>();
        int n = Wachstum.wende(ziele, s -> {
            mit.add("darf " + s.ort().x());
            return s.ort().x() != 1;
        }, s -> {
            mit.add("ereignis " + s.ort().x());
            return s.ort().x() != 2;
        });
        assertEquals(1, n);
        assertEquals(List.of("darf 0", "ereignis 0", "darf 1", "darf 2", "ereignis 2"), mit);
    }

    @Test
    @DisplayName("4 - Nachpflanzen: abgebrochenes Setz-Ereignis setzt zurueck und nimmt keinen Setzling")
    void nachpflanzen() {
        List<String> mit = new ArrayList<>();
        assertFalse(Faehigkeitshand.pflanzeInOrdnung(() -> {
            mit.add("setze");
            return false;
        }, () -> mit.add("zurueck"), () -> mit.add("nimm")));
        assertEquals(List.of("setze", "zurueck"), mit);
        mit.clear();
        assertTrue(Faehigkeitshand.pflanzeInOrdnung(() -> {
            mit.add("setze");
            return true;
        }, () -> mit.add("zurueck"), () -> mit.add("nimm")));
        assertEquals(List.of("setze", "nimm"), mit);
    }

    @Test
    @DisplayName("5 - Tafel: Giesskanne und Erntesegen EIN Schub; BlockGrowEvent nur in Wachstum; kein Trank, kein Lohn")
    void tafel() throws Exception {
        String hand = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitshand.java")));
        assertTrue(hand.contains("case GIESSKANNE, ERNTESEGEN ->"), "ein Zweig fuer beide");
        assertEquals(1, hand.split("wachstum\\.schub\\(", -1).length - 1, "ein Aufruf");
        assertFalse(hand.contains("removePotionEffect"), "nie den Trank des Spielers nehmen");
        assertTrue(hand.contains("addTransientModifier(new AttributeModifier(glueck"));
        for (String lohn : List.of("verdiene(", "kasse", "buche(", "zahle(")) {
            assertFalse(hand.contains(lohn), "kein Geldweg in den Wirkungen: " + lohn);
        }
        List<String> mitGrow = new ArrayList<>();
        try (var dateien = Files.list(Quellen.ordner())) {
            for (Path p : dateien.filter(x -> x.toString().endsWith(".java")).toList()) {
                if (Quellen.ohneKommentare(Quellen.text(p)).contains("new BlockGrowEvent(")) {
                    mitGrow.add(p.getFileName().toString());
                }
            }
        }
        assertEquals(List.of("Wachstum.java"), mitGrow);
        String wachstum = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Wachstum.java")));
        assertTrue(wachstum.contains("darf.test(wer,") && wachstum.contains("Wachstumsregel.auswahl("));
    }

    @Test
    @DisplayName("6 - Mitfahrer mit Aufruf: Berufswechsel, Anmeldung, Bauwache und Hand verdrahtet")
    void verdrahtet() {
        String plugin = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("FreimarkenPlugin.java")));
        for (String aufruf : List.of("hand.setzeFaehigkeiten(faehigkeiten)",
                "wettbewerbBefehle.setzeNachAnmeldung(faehigkeiten::beimAnmelden)",
                "f.beendeAlle(p, Faehigkeiten.Endgrund.BERUFSWECHSEL)",
                "schutzwache.darfHandeln(wer, de.freimarken.kern.Tat.BAUEN, ort)")) {
            assertTrue(plugin.contains(aufruf), aufruf);
        }
        assertTrue(Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("BerufeBefehle.java"))).contains("nachAblegen.accept(wer);"));
        assertTrue(Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("WettbewerbBefehle.java"))).contains("nachAnmeldung.accept(wer);"));
        String wache = Quellen.ohneKommentare(Quellen.text(Quellen.ordner()
                .resolve("Faehigkeitswache.java")));
        assertTrue(wache.contains("faehigkeiten.wirktOderHaengt(wer, art)"), "Auswerfen");
    }
}
