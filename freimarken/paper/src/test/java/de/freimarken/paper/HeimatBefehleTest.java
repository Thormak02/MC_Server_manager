package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Heimatbuch;
import de.freimarken.kern.Heimatwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherHeimat;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Wolkenbuch;
import de.freimarken.kern.Wolkengrenze;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** /zuhause und die eigenen Warps - der Freistadt-Riegel und die Grenze [07.12.2026]. */
class HeimatBefehleTest {

    private static final String FREISTAEDTE = "freimarken:freistaedte";
    private static final UUID BESITZERIN = Spielerprobe.kennungAus(90);
    private static final UUID BESUCHER = Spielerprobe.kennungAus(93);

    private final Freistadtbuch stadtbuch = new Freistadtbuch(Feldgrenze.freistaedte(),
            new SpeicherLager(), new SpeicherKasse(1_000_000L),
            new Stadtkasse(new SpeicherKasse(0L)), Warpverzeichnis.ausWelten(List.of("nether")),
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new SpeicherKosmetik(),
            new Speicherzug());

    private HeimatBefehle befehle(Freistadtbuch buch, String welt) {
        return befehle(buch, welt, null, null);
    }

    private HeimatBefehle befehle(Freistadtbuch buch, String welt, Wolkenbuch wolken,
                                  String wolkenwelt) {
        Heimatwerte werte = Heimatwerte.VORGABE;
        return new HeimatBefehle(new Heimatbuch(new SpeicherHeimat(), () -> werte,
                new SpeicherKasse(0L), new Speicherzug(), Warpverzeichnis.ausWelten(
                List.of("nether"))), () -> werte, null, Sprachprobe.spracheAusDemJar(),
                buch, welt, wolken, wolkenwelt);
    }

    /** Eine Stadt OHNE Auflage: Ablage da und leer, kein Regeltext. */
    private Parzelle stadtOhneAuflage() {
        stadtbuch.gibGrundstuecke(new SpeicherGrundstuecke());
        stadtbuch.gruende(FREISTAEDTE, BESITZERIN, "neustadt", 9);
        return stadtbuch.staedte(FREISTAEDTE).get(0);
    }

    private double mitte(int feld) {
        return stadtbuch.plan().feldMitte(feld) + 0.5;
    }

    @Test
    @DisplayName("Ein Punkt in einer Freistadt ohne Teleporter: der Besucher wird abgewiesen")
    void freistadtRiegel() {
        Parzelle stadt = stadtOhneAuflage();
        HeimatBefehle h = befehle(stadtbuch, FREISTAEDTE);
        List<Component> absage = h.freistadtAbsage(BESUCHER, FREISTAEDTE,
                mitte(stadt.x()), mitte(stadt.z()));
        assertEquals(2, absage.size(), absage.toString());
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(absage.get(0));
        assertTrue(text.contains("noch keinen Teleporter"), text);
        // Dieselbe Entscheidung wie /warp freistadt - die Besitzerin darf immer.
        assertEquals(List.of(), h.freistadtAbsage(BESITZERIN, FREISTAEDTE,
                mitte(stadt.x()), mitte(stadt.z())));
        // Eine andere Welt an denselben Koordinaten fragt die Stadt nicht.
        assertEquals(List.of(), h.freistadtAbsage(BESUCHER, "freimarken:altfurt",
                mitte(stadt.x()), mitte(stadt.z())));
    }

    @Test
    @DisplayName("Ein Punkt auf einer fremden Wolkeninsel: nur Eigentuemer und Mitbauer reisen"
            + " hin, ausser der Eigentuemer hat ihn selbst gesetzt")
    void wolkenRiegel() {
        // Gutachten W1 [07.12.2026]: Ein Heimatpunkt oder Spielerwarp auf einer fremden
        // Insel war eine dauerhafte Tuer - nach dem Austragen als Mitbauer, nach der
        // Neuvergabe und als Warp fuer jeden.
        String wolkenwelt = "freimarken:wolkenwerder";
        UUID mitbauer = Spielerprobe.kennungAus(94);
        Wolkenbuch wolken = new Wolkenbuch(Wolkengrenze.wolkenwerder(), new SpeicherLager(),
                new SpeicherKasse(10_000_000L), new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                new Speicherzug());
        Parzelle insel = wolken.nehmen(wolkenwelt, BESITZERIN, 9).insel().orElseThrow();
        int x = wolken.plan().feldMitte(insel.x());
        int z = wolken.plan().feldMitte(insel.z());
        assertTrue(wolken.mitbauerHinzufuegen(wolkenwelt, BESITZERIN, x, z, mitbauer)
                .erteilt());
        HeimatBefehle h = befehle(null, null, wolken, wolkenwelt);
        double px = x + 0.5;
        double pz = z + 0.5;

        // Der Warp des MITBAUERS: ein Fremder wird abgewiesen, mit eigenem Satz.
        List<Component> absage = h.wolkenAbsage(BESUCHER, mitbauer, wolkenwelt, px, pz,
                "insel");
        assertEquals(1, absage.size(), absage.toString());
        String text = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(absage.get(0));
        assertTrue(text.contains("insel liegt auf einer fremden Wolkeninsel"), text);
        // Mitbauer und Eigentuemerin selbst duerfen hin.
        assertEquals(List.of(), h.wolkenAbsage(mitbauer, mitbauer, wolkenwelt, px, pz, "i"));
        assertEquals(List.of(), h.wolkenAbsage(BESITZERIN, mitbauer, wolkenwelt, px, pz,
                "i"));
        // Der Warp der EIGENTUEMERIN bleibt ein Angebot an alle.
        assertEquals(List.of(), h.wolkenAbsage(BESUCHER, BESITZERIN, wolkenwelt, px, pz,
                "i"));
        // Eine andere Welt an denselben Koordinaten und die Leere fragen keine Insel.
        assertEquals(List.of(), h.wolkenAbsage(BESUCHER, mitbauer, "freimarken:altfurt",
                px, pz, "i"));
        int leere = wolken.plan().feldKante() + 5;
        assertEquals(List.of(), h.wolkenAbsage(BESUCHER, mitbauer, wolkenwelt, leere + 0.5,
                leere + 0.5, "i"));

        // Ausgetragen: Der eigene Punkt des fruehreren Mitbauers fuehrt nicht mehr hin.
        assertTrue(wolken.mitbauerEntfernen(wolkenwelt, BESITZERIN, x, z, mitbauer)
                .erteilt());
        assertEquals(1, h.wolkenAbsage(mitbauer, mitbauer, wolkenwelt, px, pz, "i").size());
        // Ohne Wolkenwelt kein Riegel und kein Wurf.
        assertEquals(List.of(), befehle(null, null).wolkenAbsage(BESUCHER, mitbauer,
                wolkenwelt, px, pz, "i"));
    }

    @Test
    @DisplayName("Ohne Freistaedtewelt gibt es keinen Riegel und keinen Wurf")
    void ohneStadtwelt() {
        Parzelle stadt = stadtOhneAuflage();
        assertEquals(List.of(), befehle(null, null).freistadtAbsage(BESUCHER, FREISTAEDTE,
                mitte(stadt.x()), mitte(stadt.z())));
    }

    @Test
    @DisplayName("/warp kaufen nennt den Preis, erst bestaetigen kauft - und nur EINMAL")
    void warpKaufGetippt() throws Exception {
        SpeicherHeimat ablage = new SpeicherHeimat();
        SpeicherKasse kasse = new SpeicherKasse(100_000L);
        Heimatwerte werte = Heimatwerte.VORGABE;
        HeimatBefehle heimat = new HeimatBefehle(new Heimatbuch(ablage, () -> werte, kasse,
                new Speicherzug(), Warpverzeichnis.ausWelten(List.of("nether"))),
                () -> werte, null, Sprachprobe.spracheAusDemJar(), null, null, null, null);
        // Der ECHTE /warp-Baum mit den angehaengten Zweigen - faellt der Anschluss in
        // WarpBefehle weg, gibt es "warp kaufen" nicht, und diese Probe wirft.
        WarpBefehle warp = new WarpBefehle(Warpverzeichnis.ausWelten(List.of("nether")),
                java.util.Map.of(), null, Sprachprobe.spracheAusDemJar(), null, null, heimat);
        Befehlsprobe baum = new Befehlsprobe(List.of(warp.warp(), heimat.zuhause()));
        Spielerprobe anna = new Spielerprobe("Anna", BESUCHER, WarpBefehle.RECHT_REISEN,
                HeimatBefehle.RECHT);

        // Ohne vorheriges Angebot kauft bestaetigen NICHT - es nennt erst den Preis.
        baum.tippe("warp kaufen bestaetigen", anna);
        assertEquals(0, ablage.gekauft(BESUCHER, Heimatwerte.Art.WARP));
        assertEquals(100_000L, kasse.guthaben(BESUCHER));
        assertTrue(String.join("|", anna.chatBild()).contains("25.000"),
                anna.chatBild().toString());

        baum.tippe("warp kaufen", anna);
        baum.tippe("warp kaufen bestaetigen", anna);
        assertEquals(1, ablage.gekauft(BESUCHER, Heimatwerte.Art.WARP));
        assertEquals(75_000L, kasse.guthaben(BESUCHER));
        // Zweimal bestaetigt: das Angebot ist verbraucht, kein zweiter Platz.
        baum.tippe("warp kaufen bestaetigen", anna);
        assertEquals(1, ablage.gekauft(BESUCHER, Heimatwerte.Art.WARP));
        assertEquals(75_000L, kasse.guthaben(BESUCHER));

        baum.tippe("zuhause liste", anna);
        assertTrue(String.join("|", anna.chatBild()).contains("Noch kein Heimatpunkt"),
                anna.chatBild().toString());
    }

    @Test
    @DisplayName("Die Grenze: Rang hebt das Maximum, der Zuschlag kommt obendrauf, 0 bleibt 0")
    void grenze() {
        Heimatwerte werte = new Heimatwerte(1, 100L, 1, 100L, 1);
        Spielerprobe ohne = new Spielerprobe("Anna", Spielerprobe.kennungAus(1));
        assertEquals(1, HeimatBefehle.grenze(ohne.spieler(), werte, Heimatwerte.Art.HEIM));
        Spielerprobe buerger = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                "freimarken.heimatpunkte.5", "freimarken.warps.3",
                "freimarken.extra.heimatpunkte.2");
        assertEquals(7, HeimatBefehle.grenze(buerger.spieler(), werte,
                Heimatwerte.Art.HEIM));
        assertEquals(3, HeimatBefehle.grenze(buerger.spieler(), werte,
                Heimatwerte.Art.WARP));
        // 0 in der Datei heisst unbegrenzt - ein Rang macht daraus keine Grenze.
        Heimatwerte offen = new Heimatwerte(1, 100L, 0, 100L, 0);
        assertEquals(0, HeimatBefehle.grenze(buerger.spieler(), offen,
                Heimatwerte.Art.HEIM));
    }

    /**
     * /zuhause und /warp setzen, liste, entfernen, spieler, kaufen
     *
     * <p>Echter Dispatch (39f): jeder Zweig, den bisher keine Probe durch den Baum
     * getippt hatte, wird getippt - und es wird der Pfad geprueft, den Brigadier
     * gewaehlt hat. Zugesichert ist nur: Zweig erreichbar und wirft nicht.
     */
    @Test
    @DisplayName("39f-heimat - /zuhause und /warp setzen, liste, entfernen, spieler, kaufen")
    void zweige39fheimat() throws Exception {
        Serverprobe.einmalSetzen();
        SpeicherHeimat ablage = new SpeicherHeimat();
        SpeicherKasse kasse = new SpeicherKasse(100_000L);
        Heimatwerte werte = Heimatwerte.VORGABE;
        HeimatBefehle heimat = new HeimatBefehle(new Heimatbuch(ablage, () -> werte, kasse,
                new Speicherzug(), Warpverzeichnis.ausWelten(List.of("nether"))),
                () -> werte, null, Sprachprobe.spracheAusDemJar(), null, null, null, null);
        WarpBefehle warp = new WarpBefehle(Warpverzeichnis.ausWelten(List.of("nether")),
                java.util.Map.of(), null, Sprachprobe.spracheAusDemJar(), null, null, heimat);
        Befehlsprobe baum = new Befehlsprobe(List.of(warp.warp(), heimat.zuhause()));
        Spielerprobe anna = new Spielerprobe("Anna", BESUCHER, WarpBefehle.RECHT_REISEN,
                HeimatBefehle.RECHT);
        org.bukkit.World welt = Serverprobe.welt(FREISTAEDTE);
        anna.inWelt(welt);
        anna.anOrt(new org.bukkit.Location(welt, 3, 64, 3));
        Befehlsdeckung.jederZweig(b -> baum.tippe(b, anna),
                "zuhause", "zuhause",
                "zuhause <name>", "zuhause daheim",
                "zuhause entfernen", "zuhause entfernen",
                "zuhause entfernen <name>", "zuhause entfernen daheim",
                "zuhause kaufen", "zuhause kaufen",
                "zuhause kaufen bestaetigen", "zuhause kaufen bestaetigen",
                "zuhause setzen", "zuhause setzen",
                "zuhause setzen <name>", "zuhause setzen daheim",
                "warp liste", "warp liste",
                "warp liste <spieler>", "warp liste Anna",
                "warp setzen", "warp setzen",
                "warp setzen <name>", "warp setzen Hafen",
                "warp entfernen", "warp entfernen",
                "warp entfernen <name>", "warp entfernen Hafen",
                "warp spieler", "warp spieler",
                "warp spieler <spieler>", "warp spieler Anna",
                "warp spieler <spieler> <warp>", "warp spieler Anna Hafen");
    }
}
