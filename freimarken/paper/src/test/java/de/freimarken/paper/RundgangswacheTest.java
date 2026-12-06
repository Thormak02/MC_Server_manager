package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Quader;
import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsstation;
import de.freimarken.kern.Rundgangsverzeichnis;
import de.freimarken.kern.SpeicherRundgang;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was ein Spieler beim Betreten einer Station liest.
 *
 * <p><b>Geprueft wird {@code zeilen} und nicht das Bewegungsereignis.</b>
 * {@code PlayerMoveEvent} braucht zwei {@code Location} mit echten Welten, und was es
 * ausloest, ist Bukkit-Arbeit; die Entscheidung dahinter - ob eine Station neu ist, ob
 * sie die letzte war - liegt in {@link Rundgang} und laeuft ohne Server
 * ({@code RundgangTest}). Was hier geprueft wird, ist das DAZWISCHEN: welche Zeilen aus
 * einem Bescheid werden, mit welchen Zahlen und in welcher Reihenfolge.
 *
 * <p>Dass die Wache am Schritt haengt und nur bei vorhandenen Stationen angemeldet wird,
 * haelt eine Quelltexttafel in {@code GrenzeTest} (31dk) - dieselbe Teilung wie bei der
 * Torwache.
 */
@DisplayName("Die Rundgangswache")
class RundgangswacheTest {

    private static final Clock UHR = Clock.fixed(
            Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC);

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static Rundgangsstation station(String name, int x) {
        return new Rundgangsstation(name, new Quader(x, -60, 0, x + 2, -58, 2));
    }

    private static Rundgang rundgang(Rundgangsstation... stationen) {
        return new Rundgang(new SpeicherRundgang(),
                Rundgangsverzeichnis.ausStationen(List.of(stationen)), UHR);
    }

    /**
     * Die Fuehrung, die jede Wache seit dem 05.12.2026 braucht - mit laufender Spur, aber
     * niemandem in Altfurt: So sagt der Weiter-Hinweis "folge der Spur".
     */
    private static Rundgangsfuehrung fuehrung(Rundgang rundgang, Sprache sprache) {
        return new Rundgangsfuehrung(rundgang, Map.of(), Fuehrungswerte.VORGABE,
                () -> List.<org.bukkit.entity.Player>of(),
                sprache, new Rundgangsprobe.Hand(), java.util.logging.Logger.getLogger(
                        "RundgangswacheTest"));
    }

    private static Rundgangswache wache(Rundgang rundgang, Sprache sprache) {
        return new Rundgangswache(rundgang, null, sprache, fuehrung(rundgang, sprache));
    }

    /**
     * Die Sprache mit zwei Stationszeilen - ueber den ECHTEN Weg.
     *
     * <p>Die Zeilen stehen NICHT in der ausgelieferten Vorlage: Welche Stationen es gibt,
     * bestimmt der Betreiber. Darum geht diese Probe durch {@code Sprachliste.ausQuelle}
     * und tippt eine Betreiberdatei - und prueft damit gleich mit, dass ein Betreiber
     * diese Zeilen ueberhaupt SETZEN kann. Mit {@code Sprachprobe.mitZeilen} ginge es
     * nicht: Jene weist einen Pfad ab, den die Vorlage nicht kennt, und das ist richtig -
     * eine Probe, die einen erfundenen Pfad ueberschreibt, prueft nichts.
     */
    private static Sprache spracheMitStationen() {
        // EIN TEXTBLOCK und keine Zeichenkette mit Escapes: Die Anfuehrungszeichen der
        // YAML-Werte stehen hier woertlich, und die Datei liest sich wie die, die ein
        // Betreiber tippt.
        //
        // DIE NAMEN TRAGEN KEINEN FARBTAG, und das hat der Lader dieser Probe gesagt:
        // Ein Art.WORT wird in einen anderen Satz EINGESETZT und ist dort ein Blatt - ein
        // Farbtag darin stuende dem Spieler woertlich im Chat. Die Farbe kommt aus der
        // Zeile, die ihn einsetzt (rundgang.station-entdeckt traegt <kopf>).
        var gelesen = Sprachliste.ausQuelle("""
                rundgang:
                  station:
                    zunfthaus:
                      name: "Das Zunfthaus"
                      text: "<fliesstext>Hier waehlst du einen Beruf mit /beruf.</fliesstext>"
                    muenzhaus:
                      name: "Das Muenzhaus"
                      text: "<fliesstext>Hier gibt es Ware fuer Goldmark.</fliesstext>"
                """, Sprachprobe.ausDemJar());
        assertEquals(List.of(), gelesen.klagen(),
                "ein Betreiber MUSS diese Zeilen setzen koennen: " + gelesen.klagen());
        return new Sprache(new Sprachstand(gelesen.buch()));
    }

    @Test
    @DisplayName("1 - die erste Station: Kopfzeile mit Fortschritt, ihr Text und wohin es"
            + " weitergeht")
    void ersteStationDreiZeilen() {
        var rundgang = rundgang(station("zunfthaus", 10), station("muenzhaus", 20));
        var wache = wache(rundgang, spracheMitStationen());
        var station = rundgang.verzeichnis().mitNamen("zunfthaus");

        List<String> gelesen = wache.zeilen(station, 1, null,
                rundgang.verzeichnis().mitNamen("muenzhaus"), true).stream()
                .map(Sprachprobe::bild).toList();

        // DIE REIHENFOLGE: erst wo er ist, dann was man dort tut, dann wohin es geht.
        // Umgekehrt stuende die Erklaerung vor ihrer Ueberschrift. Die dritte Zeile ist
        // die Fuehrung [05.12.2026]: Ein Neuling soll nach jeder Station wissen, wohin.
        assertEquals(List.of(
                        "&#c6a15bDas Zunfthaus&#6e7a82 - Station 1 von 2",
                        "&#a5b4bfHier waehlst du einen Beruf mit /beruf.",
                        "&#a5b4bfWeiter zur naechsten Station: &#edf1f3Das Muenzhaus"
                                + "&#6e7a82 - folge der Spur."),
                gelesen);
    }

    @Test
    @DisplayName("2 - die LETZTE Station bekommt den Abschluss dazu")
    void letzteStationMitAbschluss() {
        var rundgang = rundgang(station("zunfthaus", 10), station("muenzhaus", 20));
        var wache = wache(rundgang, spracheMitStationen());
        var station = rundgang.verzeichnis().mitNamen("muenzhaus");

        // KEIN WEITER-HINWEIS an der letzten Station - es gibt kein Weiter mehr.
        List<String> gelesen = wache.zeilen(station, 2, RundgangSatz.ABGESCHLOSSEN, null,
                true).stream()
                .map(Sprachprobe::bild).toList();

        assertEquals(4, gelesen.size(), gelesen.toString());
        assertEquals("&#c6a15bDas Muenzhaus&#6e7a82 - Station 2 von 2", gelesen.get(0));
        assertEquals("&#73bf96Rundgang geschafft - du kennst Altfurt!", gelesen.get(2));
        // DIE VIERTE ZEILE ist die zweite des mehrzeiligen Abschlusssatzes - das
        // "naechste Ziel" aus Plan 10. Ohne sie waere der Abschluss ein Lob ohne Weg.
        assertTrue(gelesen.get(3).contains("/parzelle nehmen"), gelesen.get(3));
    }

    @Test
    @DisplayName("3 - fehlt die Sprachzeile, steht der PFAD da - und die Station bleibt")
    void ohneSprachzeileStehtDerPfad() {
        // Eine weggefallene Station waere ein Rundgang, den niemand abschliessen kann,
        // und der Spieler suchte den Fehler bei sich. Der Start nennt sie
        // (nenneStationenOhneWort); hier steht, was der Spieler bis dahin sieht.
        var rundgang = rundgang(station("kirche", 30));
        var wache = wache(rundgang, Sprachprobe.spracheAusDemJar());

        List<String> gelesen = wache.zeilen(
                rundgang.verzeichnis().mitNamen("kirche"), 1, RundgangSatz.ABGESCHLOSSEN,
                null, true).stream()
                .map(Sprachprobe::bild).toList();

        assertFalse(gelesen.isEmpty());
        assertTrue(gelesen.get(0).contains("rundgang.station.kirche.name"),
                "die Kopfzeile muss den Pfad nennen: " + gelesen.get(0));
    }

    @Test
    @DisplayName("4 - ohne Stationen meldet die Wache sich nicht an")
    void ohneStationenKeineAnmeldung() {
        // Der ausgelieferte Zustand. Ab Werk hoert hier niemand zu, und kein Schritt
        // kostet etwas - dieselbe Entscheidung wie bei der Torwache (if hatTore()).
        var leer = new Rundgang(new SpeicherRundgang(),
                Rundgangsverzeichnis.ohneStationen(), UHR);

        assertFalse(wache(leer, Sprachprobe.spracheAusDemJar()).hatStationen());
        // UND die Gegenrichtung braucht eine WELT: Ohne sie weiss die Wache nicht, wo
        // die Bereiche liegen, und darf nicht zuhoeren.
        assertFalse(wache(rundgang(station("zunfthaus", 10)),
                Sprachprobe.spracheAusDemJar()).hatStationen(),
                "ohne Welt darf sie nicht zuhoeren - sie koennte die Bereiche nicht"
                        + " zuordnen");
    }

    @Test
    @DisplayName("5 - ohne Rundgang oder Sprache wird abgewiesen")
    void pflichtenWerdenGeprueft() {
        var rundgang = rundgang(station("zunfthaus", 10));

        var fuehrung = fuehrung(rundgang, Sprachprobe.spracheAusDemJar());
        assertThrows(IllegalArgumentException.class, () -> new Rundgangswache(null, null,
                Sprachprobe.spracheAusDemJar(), fuehrung));
        assertThrows(IllegalArgumentException.class,
                () -> new Rundgangswache(rundgang, null, null, fuehrung));
        // OHNE FUEHRUNG zeigte die Spur nach dem Betreten weiter auf die erreichte
        // Station - darum ist sie Pflicht und nicht null-erlaubt.
        assertThrows(IllegalArgumentException.class, () -> new Rundgangswache(rundgang,
                null, Sprachprobe.spracheAusDemJar(), null));
    }

    @Test
    @DisplayName("7 - die Naht: jeder Schritt erreicht die Fuehrung, und eine neue Runde"
            + " erzaehlt noch einmal")
    void nahtZurFuehrung() {
        // DURCH melde UND NICHT DURCH zeilen: Die Probe ueber zeilen waehlt ihre Argumente
        // selbst und sieht darum nicht, ob die Wache die Fuehrung ueberhaupt ruft. Ohne
        // diesen Aufruf zeigte die Spur nach dem Betreten weiter auf die erreichte Station.
        var rundgang = Rundgangsprobe.rundgang(new SpeicherRundgang());
        var sprache = Rundgangsprobe.sprache();
        var fuehrung = fuehrung(rundgang, sprache);
        var wache = new Rundgangswache(rundgang, null, sprache, fuehrung);
        List<net.kyori.adventure.text.Component> las = new java.util.ArrayList<>();
        var anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).schreibtNach(las);
        var spieler = anna.spieler();
        var buergeramt = rundgang.verzeichnis().mitNamen("buergeramt");
        var muenzhaus = rundgang.verzeichnis().mitNamen("muenzhaus");
        var osttor = rundgang.verzeichnis().mitNamen("osttor");
        // Der Takt hat seinen Stand schon geholt, bevor er die Station betritt - so wie
        // im Spiel. Ab hier kennt die Fuehrung ihn aus dem Speicher und nicht aus der Ablage.
        assertEquals("buergeramt", fuehrung.naechste(spieler).schluessel());

        wache.melde(spieler, buergeramt);

        assertEquals(List.of(
                        "Das Buergeramt - Station 1 von 3",
                        "Hier bekommst du deine erste Parzelle.",
                        "Weiter zur naechsten Station: Das Muenzhaus - folge der Spur."),
                las.stream().map(Sprachprobe::nurText).toList());
        assertEquals("muenzhaus", fuehrung.naechste(spieler).schluessel(),
                "die Fuehrung muss den Schritt erfahren haben");

        // Derselbe Raum noch einmal: nichts.
        las.clear();
        wache.melde(spieler, buergeramt);
        assertEquals(List.of(), las);

        // Alles gesehen, dann eine neue Runde: Die Stationen erzaehlen noch einmal.
        wache.melde(spieler, muenzhaus);
        wache.melde(spieler, osttor);
        assertTrue(rundgang.abgeschlossen(anna.kennung()));
        fuehrung.neu(spieler);
        las.clear();

        wache.melde(spieler, buergeramt);
        assertEquals("Das Buergeramt - Station 1 von 3",
                Sprachprobe.nurText(las.get(0)));
        assertEquals(3, las.size(), las.toString());
        las.clear();
        wache.melde(spieler, buergeramt);
        assertEquals(List.of(), las, "in der Runde nur beim ersten Betreten");

        wache.melde(spieler, muenzhaus);
        las.clear();
        wache.melde(spieler, osttor);
        List<String> ende = las.stream().map(Sprachprobe::nurText).toList();
        assertEquals("Das Osttor - Station 3 von 3", ende.get(0));
        assertEquals("Rundgang noch einmal geschafft - die Spur ruht.", ende.get(2),
                "das Ende der Runde ist nicht der Abschluss: " + ende);
        assertEquals(3, ende.size(), ende.toString());
    }

    @Test
    @DisplayName("6 - das Ende einer neuen Runde ist nicht der Abschluss")
    void rundeEndetOhneAbschluss() {
        var rundgang = rundgang(station("zunfthaus", 10), station("muenzhaus", 20));
        var wache = wache(rundgang, spracheMitStationen());

        List<String> gelesen = wache.zeilen(rundgang.verzeichnis().mitNamen("muenzhaus"),
                2, RundgangSatz.RUNDE_FERTIG, null, true).stream().map(Sprachprobe::bild)
                .toList();

        // Der Abschluss sagt, was ein Neuling als Naechstes tun soll, und kommt genau
        // einmal - wer die Runde wiederholt, liest ihn nicht noch einmal.
        assertEquals(3, gelesen.size(), gelesen.toString());
        assertEquals("&#73bf96Rundgang noch einmal geschafft - die Spur ruht.",
                gelesen.get(2));
    }

    /** Eine Wache mit eigener Hand und Fuehrung - fuer die Proben durch melde. */
    private record Aufbau(Rundgang rundgang, Rundgangsfuehrung fuehrung,
                          Rundgangswache wache, Rundgangsprobe.Hand hand) {
    }

    private static Aufbau aufbau(Fuehrungswerte werte,
            java.util.function.Supplier<List<org.bukkit.entity.Player>> anwesende) {
        var rundgang = Rundgangsprobe.rundgang(new SpeicherRundgang());
        var sprache = Rundgangsprobe.sprache();
        var hand = new Rundgangsprobe.Hand();
        var fuehrung = new Rundgangsfuehrung(rundgang, Map.of(), werte, anwesende, sprache,
                hand, java.util.logging.Logger.getLogger("RundgangswacheTest"));
        return new Aufbau(rundgang, fuehrung,
                new Rundgangswache(rundgang, null, sprache, fuehrung), hand);
    }

    @Test
    @DisplayName("8 - eine Runde VOR dem Abschluss: die Zahl der Runde, der Abschluss"
            + " mitten darin mit Weiter-Hinweis, und am Ende kein 'noch einmal'")
    void rundeVorDemAbschluss() {
        var a = aufbau(Fuehrungswerte.VORGABE, () -> List.of());
        List<net.kyori.adventure.text.Component> las = new java.util.ArrayList<>();
        var anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).schreibtNach(las);
        var spieler = anna.spieler();
        var buergeramt = a.rundgang().verzeichnis().mitNamen("buergeramt");
        var muenzhaus = a.rundgang().verzeichnis().mitNamen("muenzhaus");
        var osttor = a.rundgang().verzeichnis().mitNamen("osttor");
        // Gesehen hat sie nur das Osttor, dann verlaeuft sie sich und beginnt neu.
        a.wache().melde(spieler, osttor);
        a.fuehrung().neu(spieler);
        las.clear();

        // Das Buergeramt ist in der Ablage NEU - gezaehlt wird trotzdem die Runde (1),
        // nicht die Ablage (2). Sonst sprang die Zahl von Station zu Station.
        a.wache().melde(spieler, buergeramt);
        assertEquals(List.of(
                        "Das Buergeramt - Station 1 von 3",
                        "Hier bekommst du deine erste Parzelle.",
                        "Weiter zur naechsten Station: Das Muenzhaus - folge der Spur."),
                las.stream().map(Sprachprobe::nurText).toList());
        las.clear();

        // Das Muenzhaus schliesst den Rundgang ab - MITTEN in der Runde. Der Abschluss
        // kommt, und danach der Weg weiter, denn die Spur fuehrt noch zum Osttor.
        a.wache().melde(spieler, muenzhaus);
        List<String> mitte = las.stream().map(Sprachprobe::nurText).toList();
        assertEquals(5, mitte.size(), mitte.toString());
        assertEquals("Das Muenzhaus - Station 2 von 3", mitte.get(0));
        assertEquals("Rundgang geschafft - du kennst Altfurt!", mitte.get(2));
        assertEquals("Weiter zur naechsten Station: Das Osttor - folge der Spur.",
                mitte.get(4));
        assertTrue(a.rundgang().abgeschlossen(anna.kennung()));
        las.clear();

        // Das Ende der Runde: Es war das ERSTE Mal - kein "noch einmal geschafft".
        a.wache().melde(spieler, osttor);
        assertEquals(List.of(
                        "Das Osttor - Station 3 von 3",
                        "Hier geht es in den Nether und ins Ende.",
                        "Ende der Runde - die Spur ruht."),
                las.stream().map(Sprachprobe::nurText).toList());
        assertTrue(a.hand().vorAbschluss.isEmpty(), "mit der Runde endet ihr Merker");
        assertTrue(a.hand().runden.isEmpty());
    }

    @Test
    @DisplayName("9 - faellt der Abschluss auf die LETZTE Station der Runde, kommt nur er")
    void abschlussAmEndeDerRunde() {
        var a = aufbau(Fuehrungswerte.VORGABE, () -> List.of());
        List<net.kyori.adventure.text.Component> las = new java.util.ArrayList<>();
        var anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).schreibtNach(las);
        var spieler = anna.spieler();
        var v = a.rundgang().verzeichnis();
        a.wache().melde(spieler, v.mitNamen("buergeramt"));
        a.wache().melde(spieler, v.mitNamen("muenzhaus"));
        a.fuehrung().neu(spieler);
        a.wache().melde(spieler, v.mitNamen("buergeramt"));
        a.wache().melde(spieler, v.mitNamen("muenzhaus"));
        las.clear();

        a.wache().melde(spieler, v.mitNamen("osttor"));

        List<String> ende = las.stream().map(Sprachprobe::nurText).toList();
        assertEquals(4, ende.size(), "Kopf, Text und der zweizeilige Abschluss: " + ende);
        assertEquals("Das Osttor - Station 3 von 3", ende.get(0));
        assertEquals("Rundgang geschafft - du kennst Altfurt!", ende.get(2));
        assertTrue(ende.get(3).contains("/parzelle nehmen"), ende.get(3));
    }

    @Test
    @DisplayName("10 - ohne Spur verspricht der Weiter-Hinweis keine: aus, an: false, ohne"
            + " Welt")
    void weiterOhneSpur() {
        String ohneSpur = "Weiter zur naechsten Station: Das Muenzhaus";

        // /rundgang aus
        var aus = aufbau(Fuehrungswerte.VORGABE, () -> List.of());
        List<net.kyori.adventure.text.Component> las = new java.util.ArrayList<>();
        var spieler = new Spielerprobe("Anna", Spielerprobe.kennungAus(1))
                .schreibtNach(las).spieler();
        aus.fuehrung().schalte(spieler, false);
        aus.wache().melde(spieler, aus.rundgang().verzeichnis().mitNamen("buergeramt"));
        assertEquals(ohneSpur, Sprachprobe.nurText(las.get(2)));

        // an: false
        las.clear();
        var abgeschaltet = aufbau(new Fuehrungswerte(false, Fuehrungswerte.VORGABE.spur(),
                10, 8, 0.3, 24), () -> List.of());
        abgeschaltet.wache().melde(spieler,
                abgeschaltet.rundgang().verzeichnis().mitNamen("buergeramt"));
        assertEquals(ohneSpur, Sprachprobe.nurText(las.get(2)));

        // Die Welt ist nicht geladen
        las.clear();
        var ohneWelt = aufbau(Fuehrungswerte.VORGABE, null);
        ohneWelt.wache().melde(spieler,
                ohneWelt.rundgang().verzeichnis().mitNamen("buergeramt"));
        assertEquals(ohneSpur, Sprachprobe.nurText(las.get(2)));
        assertEquals(3, las.size(), las.toString());
    }
}
