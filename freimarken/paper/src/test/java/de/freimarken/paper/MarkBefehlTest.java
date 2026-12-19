package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtgrenze;
import de.freimarken.kern.Wechselbuch;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import de.freimarken.kern.Bedingungsart;
import de.freimarken.kern.Muenzhaus;
import java.util.Map;
import de.freimarken.kern.Vorrat;
import de.freimarken.kern.Art;
import de.freimarken.kern.Buchung;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwandel;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Zustand;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

/**
 * {@code /mark} GETIPPT - durch den echten Befehlsbaum.
 *
 * <p><b>Was hier geprueft wird, ist nicht der Wortlaut, sondern die WEICHE.</b> Die
 * Zeilen selbst haelt {@code AufrufstelleTest} schon fest: Es ruft {@code zeigeVerlauf}
 * unmittelbar auf und schreibt mit einer Audience mit - darum sind die Zweige in
 * {@code ParzellenBefehle} paketweit sichtbar. Was dort nicht geprueft werden kann, ist
 * der Weg dorthin: ob der getippte Befehl den Zweig ueberhaupt erreicht, ob
 * {@code /mark verlauf} beim Verlauf landet und nicht beim Stand, und ob
 * {@code requires} den Richtigen durchlaesst.
 *
 * <p>Eine Zahltafel kann das nicht: Sie zaehlt im Quelltext, dass {@code zeigeVerlauf}
 * einmal gerufen wird. Haengt der Aufruf am falschen Unterbefehl, bleibt die Zahl eine
 * Eins - und ein Spieler, der {@code /mark} tippt, liest seinen Verlauf statt seines
 * Standes.
 *
 * <p><b>Die Konsole bekommt hier eine eigene Probe</b>, und sie haelt eine bekannte
 * Unschoenheit fest statt sie zu verschweigen: Brigadier unterscheidet nicht zwischen
 * "den Befehl gibt es nicht" und "{@code requires} laesst dich nicht". Der Betreiber liest
 * auf der Konsole bei {@code /mark} dasselbe wie bei einem Tippfehler. Dass
 * {@code FreimarkenPlugin} darum eine eigene Bereitmeldung schreibt, steht dort im
 * Kommentar - jetzt steht das Verhalten auch in einer Probe.
 */
class MarkBefehlTest {

    private static final String WELT = "minecraft:markstadt";

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    /**
     * Befehlsbaum und Kasse zusammen - die Kasse braucht die Probe zum Fuellen.
     *
     * <p>Dazu die Kosmetik [Plan 15 Zeile 18a]: ihre Ablage als Attrappe (sie schreibt VOR
     * dem Aufruf mit und kann werfen), die Kasse unter der Goldkasse als Schalter (das
     * Abbuchen kann werfen oder nein sagen) und der STANDORT - die Freistadt, in der der
     * Spieler gerade steht.
     */
    private record Stand(Befehlsprobe baum, SpeicherKasse kasse, Goldkasse gold,
                         Rucksack rucksack, Kosmetikattrappe ablage, Schaltkasse goldbuch,
                         AtomicReference<Optional<Parzelle>> ort,
                         java.util.concurrent.atomic.AtomicBoolean karte,
                         Wirtschaftsstand wirtschaft,
                         java.util.concurrent.atomic.AtomicInteger karteGefragt) { }

    /**
     * Die Uhr der Kasse steht FEST, und das ist die Sache selbst.
     *
     * <p>Eine Verlaufszeile traegt den Zeitpunkt der Buchung. Mit der Wanduhr
     * waere ihr Bild in jeder Minute ein anderes und darum nicht nagelbar - die
     * Probe koennte nur Zeilen ZAEHLEN, und eine verschobene Spalte faellt beim
     * Zaehlen nicht auf. Gewaehlt ist ein Nachmittag: Zur Mittagszeit sind
     * Ortszeit und UTC am Tag vor der Zeitumstellung zwei verschiedene Stunden,
     * also faellt eine falsche Zone im Bild auf.
     */
    private static final Clock UHR = Clock.fixed(
            Instant.parse("2026-11-06T13:37:00Z"), ZoneOffset.UTC);

    private static Stand stand() {
        return stand(Map.of());
    }

    /**
     * Derselbe Stand mit MESSWERTEN fuer die Bedingungen des Muenzhauses.
     *
     * <p>Hereingegeben und nicht gesetzt: Die Messung ist im Spiel eine
     * Datenbankabfrage, und hier ist sie eine Karte. Ohne Werte misst jede Bedingung 0 -
     * das ist der Spieler am ersten Tag.
     */
    private static Stand stand(Map<Bedingungsart, Long> gemessen) {
        return stand(gemessen, Muenzwerte.VORGABE);
    }

    /** Derselbe Stand mit eigenen Werten des Muenzhauses - etwa mit Stadtschmuck. */
    private static Stand stand(Map<Bedingungsart, Long> gemessen, Muenzwerte muenzwerte) {
        SpeicherKasse kasse = new SpeicherKasse(Wirtschaftswerte.VORGABE_STARTGUTHABEN, UHR);
        Besitzbuch buch = new Besitzbuch(Stadtgrenze.alt(), new SpeicherLager(),
                kasse, new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Speicherzug());
        Schaltkasse goldbuch = new Schaltkasse();
        Goldkasse gold = new Goldkasse(goldbuch);
        var stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(muenzwerte));
        Rucksack rucksack = new Rucksack();
        // Das Muenzhaus auf DERSELBEN Goldkasse wie die Wechselstube - zwei waeren zwei
        // Konten in einer Waehrung, und keine Probe saehe es.
        Muenzhaus muenzhaus = new Muenzhaus(gold, stand, (wer, gebraucht) -> gemessen, new Speicherzug());
        Kosmetikattrappe ablage = new Kosmetikattrappe();
        AtomicReference<Optional<Parzelle>> ort = new AtomicReference<>(Optional.empty());
        // Ob eine Karte angemeldet ist - ab Werk ja, wie auf dem Server mit BlueMap [R3].
        java.util.concurrent.atomic.AtomicBoolean karte =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        // [R4] Das Haus bekommt DIESELBE Frage wie im Plugin (GrenzeTest 31ew): den
        // Schalter karte.an aus den GELTENDEN Werten und das Ziel der Karte. Das Ziel ist
        // eine Attrappe, die zaehlt, wie oft BlueMap gefragt wurde.
        java.util.concurrent.atomic.AtomicInteger karteGefragt =
                new java.util.concurrent.atomic.AtomicInteger();
        Kartenziel ziel = new Kartenziel() {
            @Override
            public void zeige(Kartenziel.Stand bild, Runnable gescheitert) {
            }

            @Override
            public void beende() {
            }

            @Override
            public boolean angemeldet() {
                karteGefragt.incrementAndGet();
                return karte.get();
            }
        };
        ParzellenBefehle befehle = new ParzellenBefehle(buch, Serverprobe.welt(WELT),
                stand,
                Logger.getLogger("MarkBefehlTest"), Sprachprobe.spracheAusDemJar(),
                // Keine Bonuszeile: Diese Proben halten /mark ohne Teil H.
                // Dass die Zeile dazukommt, prueft BonusBefehlTest.
                wer -> null,
                // DIESELBE UHR wie die Kasse: Der Wechseldeckel zaehlt die Buchungen
                // seit dem Tagesbeginn, und mit zwei Uhren lagen die Buchungen und die
                // Grenze an verschiedenen Tagen.
                new Wechselbuch(kasse, gold, stand, UHR, new Speicherzug()),
                muenzhaus,
                // Der Rucksack als Karte - Vorratshand braucht einen laufenden Server
                // (Material.getMaxStackSize greift in Minecrafts Verzeichnis).
                spieler -> rucksack,
                // Die Kosmetik aus DEMSELBEN Muenzhaus, mit der Uhr der Kassen.
                new Kosmetikhaus(muenzhaus, ablage, Kosmetikwandel.NICHTS, UHR::instant,
                        () -> Kartenziel.stadtschmuckSichtbar(
                                stand.werte().muenzhaus().kosmetik().karte(), ziel)),
                // Der Standort als Karte: Wo der Spieler steht, setzt die Probe.
                spieler -> ort.get());
        return new Stand(new Befehlsprobe(List.of(befehle.mark())), kasse, gold,
                rucksack, ablage, goldbuch, ort, karte, stand, karteGefragt);
    }

    private static Spielerprobe spieler(int zahl, SpeicherKasse kasse) {
        Spielerprobe spieler = new Spielerprobe("Cara", Spielerprobe.kennungAus(zahl));
        kasse.eroeffne(spieler.kennung());
        return spieler;
    }

    @Test
    @DisplayName("39 - /mark zeigt den Stand und den Hinweis, nicht den Verlauf")
    void markZeigtDenStand() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(61, stand.kasse());

        assertEquals(1, stand.baum().tippe("mark", spieler),
                "ein ausgefuehrter Zweig gibt SINGLE_SUCCESS");

        assertEquals(List.of("&#a5b4bfDu hast &#c6a15b50.000 Mark&#a5b4bf.",
                "&#6e7a82/mark verlauf zeigt die letzten Buchungen."),
                spieler.chatBild(), "der Stand und der Hinweis darunter -"
                        + " nicht der Verlauf");
    }

    @Test
    @DisplayName("39b - /mark verlauf landet beim Verlauf und nicht beim Stand")
    void markVerlaufLandetBeimVerlauf() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(62, stand.kasse());

        assertEquals(1, stand.baum().tippe("mark verlauf", spieler));

        // DIE WEICHE: Haengt zeigeVerlauf am falschen Unterbefehl, kommt hier der Stand -
        // und die Zahl in AUFRUFE_IN_PARZELLENBEFEHLE bleibt dabei eine Eins.
        assertEquals(List.of("&#c6a15bDeine letzten Buchungen",
                "&#a5b4bf  06.11. 14:37  +50.000 Mark  Startguthaben  (Stand 50.000 Mark)"),
                spieler.chatBild(), "der Kopf und die EINE Buchung, die das Eroeffnen"
                        + " des Kontos erzeugt hat - 14:37 Ortszeit aus 13:37 UTC,"
                        + " also die eingestellte Zone und nicht die des Rechners");
    }

    @Test
    @DisplayName("39c - mit Buchungen zeigt /mark verlauf Kopf und Zeilen")
    void markVerlaufMitBuchungen() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(63, stand.kasse());
        stand.kasse().abbuchen(spieler.kennung(), 25_000L,
                Buchungsgrund.PARZELLE_GEKAUFT);

        assertEquals(1, stand.baum().tippe("mark verlauf", spieler));

        // Die NEUESTE Buchung zuerst - ein Verlauf, der von hinten liest, zeigt
        // dem Spieler sein Startguthaben ueber dem Kauf von gestern.
        assertEquals(List.of("&#c6a15bDeine letzten Buchungen",
                "&#a5b4bf  06.11. 14:37  -25.000 Mark  Parzelle genommen  (Stand 25.000 Mark)",
                "&#a5b4bf  06.11. 14:37  +50.000 Mark  Startguthaben  (Stand 50.000 Mark)"),
                spieler.chatBild(), "der Kauf steht UEBER dem Startguthaben: Ein"
                        + " Verlauf, der von hinten liest, zeigt dem Spieler die"
                        + " aelteste Buchung zuerst");
    }

    @Test
    @DisplayName("39d - auf der Konsole ist /mark wortgleich mit einem Tippfehler")
    void aufDerKonsoleWieEinTippfehler() {
        Stand stand = stand();

        // Die bekannte Unschoenheit, hier festgehalten statt verschwiegen: requires
        // versteckt den Befehl, und Brigadier meldet dasselbe wie bei einem Befehl, den
        // es nicht gibt. Darum schreibt FreimarkenPlugin eine eigene Bereitmeldung -
        // ohne sie liesse sich von aussen nicht feststellen, ob die Anmeldung geklappt
        // hat.
        var versteckt = assertThrows(CommandSyntaxException.class,
                () -> stand.baum().tippeAufDerKonsole("mark"));
        var gibtEsNicht = assertThrows(CommandSyntaxException.class,
                () -> stand.baum().tippeAufDerKonsole("markx"));

        assertEquals(gibtEsNicht.getMessage(), versteckt.getMessage(),
                "WORTGLEICH - genau das ist die Unschoenheit. Aendert Paper das eines"
                        + " Tages, wird diese Probe rot, und dann gehoert die"
                        + " Bereitmeldung in FreimarkenPlugin neu bedacht.");
    }

    @Test
    @DisplayName("39f - /mark tauschen zeigt die Tafel der Wechselstube")
    void tauschenZeigtDieTafel() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(66, stand.kasse());

        assertEquals(1, stand.baum().tippe("mark tauschen", spieler));

        // FUENF ZEILEN, und die vierte ist die, die Plan 2.1 "Wechseldeckel sichtbar"
        // nennt. Sie nennt die ZAHL DES DECKELS und nicht den Goldmarkstand des
        // Spielers: Was heute noch geht, haengt am Deckel und nicht daran, wie viel
        // einer hat.
        assertEquals(List.of("&#c6a15bWechselstube",
                        "&#a5b4bfDu hast &#c6a15b0 Goldmark&#a5b4bf.",
                        "&#a5b4bfEine Goldmark kostet &#c6a15b1.000 Mark&#a5b4bf und bringt &#c6a15b800 Mark&#a5b4bf"
                                + " zurueck.",
                        "&#a5b4bfHeute kannst du noch &#c6a15b12 Goldmark&#a5b4bf zurueckwechseln"
                                + " (10.000 Mark).",
                        "&#6e7a82/mark tauschen kaufen 5 oder /mark tauschen verkaufen 5"),
                spieler.chatBild());
    }

    @Test
    @DisplayName("39g - /mark tauschen kaufen bewegt BEIDE Kassen")
    void tauschenKaufen() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(67, stand.kasse());

        assertEquals(1, stand.baum().tippe("mark tauschen kaufen 3", spieler));

        assertEquals(List.of("&#73bf963 Goldmark fuer 3.000 Mark gekauft. Du hast jetzt"
                + " 3 Goldmark."), spieler.chatBild());
        // UND DAS GELD IST WIRKLICH GEFLOSSEN. Ohne diese zwei Zeilen prueefte die Probe
        // nur den Satz - und ein Zweig, der die Antwort baut und nichts bucht, waere
        // gruen.
        assertEquals(47_000L, stand.kasse().guthaben(spieler.kennung()));
        assertEquals(3L, stand.gold().guthaben(spieler.kennung()));
    }

    @Test
    @DisplayName("39h - /mark tauschen verkaufen holt Mark zurueck")
    void tauschenVerkaufen() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(68, stand.kasse());
        stand.baum().tippe("mark tauschen kaufen 5", spieler);
        spieler.vergessen();

        assertEquals(1, stand.baum().tippe("mark tauschen verkaufen 5", spieler));

        // 5.000 Mark hinein, 4.000 heraus: Der Rundlauf KOSTET, und das ist der Zweck
        // des schlechteren Rueckwegkurses.
        assertEquals(49_000L, stand.kasse().guthaben(spieler.kennung()));
        assertEquals(0L, stand.gold().guthaben(spieler.kennung()));
    }

    @Test
    @DisplayName("39i - ueber dem Wechseldeckel sagt der Befehl ab, ohne zu kuerzen")
    void tauschenUeberDemDeckel() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(69, stand.kasse());
        stand.baum().tippe("mark tauschen kaufen 20", spieler);
        spieler.vergessen();

        assertEquals(1, stand.baum().tippe("mark tauschen verkaufen 20", spieler));

        assertEquals(List.of("&#d9564dHeute gehen nur noch 12 Goldmark (9.600 Mark) -"
                + " der Wechseldeckel."), spieler.chatBild());
        // NICHTS GEKUERZT: Die zwanzig Goldmark liegen noch beim Spieler. Wer hier
        // kuerzt, nimmt ihm zwoelf, ohne dass er es gesagt hat.
        assertEquals(20L, stand.gold().guthaben(spieler.kennung()));
    }

    @Test
    @DisplayName("39j - eine 0 kommt nicht durch den Befehlsbaum")
    void nullKommtNichtDurch() {
        // Die Grenzen stehen im BEFEHLSBAUM: Der Client markiert eine 0 rot, bevor sie
        // den Server erreicht. Genau darum darf das Wechselbuch bei einer unmoeglichen
        // Anzahl werfen - sie kann von hier nicht kommen.
        Stand stand = stand();
        Spielerprobe spieler = spieler(70, stand.kasse());

        assertThrows(CommandSyntaxException.class,
                () -> stand.baum().tippe("mark tauschen kaufen 0", spieler));
        assertThrows(CommandSyntaxException.class,
                () -> stand.baum().tippe("mark tauschen verkaufen -1", spieler));
        assertEquals(List.of(), spieler.chatBild());
        assertEquals(50_000L, stand.kasse().guthaben(spieler.kennung()));
    }

    @Test
    @DisplayName("39k - tauschen ohne Zahl tauscht nichts und antwortet DEUTSCH")
    void tauschenOhneZahl() throws CommandSyntaxException {
        // GEAENDERT AM 20.11.2026, und zwar als FUND dieses Bauschrittes: Bis dahin
        // verlangte diese Probe einen Wurf - und der war Brigadiers englisches "Unknown
        // or incomplete command". Ein passendes Literal verdeckt in Brigadier jedes
        // Geschwister vollstaendig; ohne eigenes .executes fuehrte "kaufen" also
        // nirgendwohin. Jetzt zeigt es die TAFEL, auf der steht, was als naechstes Wort
        // gefragt ist - wie "/wolke abgeben" ohne Namen.
        //
        // Dass dabei kein Geld fliesst, bleibt die tragende Haelfte dieser Probe.
        Stand stand = stand();
        Spielerprobe spieler = spieler(71, stand.kasse());

        stand.baum().tippe("mark tauschen kaufen", spieler);

        assertTrue(spieler.chatBild().contains("&#c6a15bWechselstube"),
                "statt einer englischen Fehlerzeile die Tafel: " + spieler.chatBild());
        assertEquals(50_000L, stand.kasse().guthaben(spieler.kennung()));
        assertEquals(0L, stand.gold().guthaben(spieler.kennung()));
    }

    @Test
    @DisplayName("39m - /mark muenzhaus zeigt Stand, Deckel UND den Katalog")
    void muenzhausZeigtDieTafel() throws CommandSyntaxException {
        // DER ORT, den Plan 2.1 nennt: Kontostand, Wechseldeckel sichtbar, Katalog. Die
        // ganze Liste und nicht ein contains - eine verschobene Zeile faellt sonst nicht
        // auf.
        Stand stand = stand();
        Spielerprobe spieler = spieler(73, stand.kasse());

        assertEquals(1, stand.baum().tippe("mark muenzhaus", spieler));

        assertEquals(List.of("&#c6a15bMuenzhaus",
                        "&#a5b4bfDu hast &#c6a15b0 Goldmark&#a5b4bf.",
                        "&#a5b4bfEine Goldmark kostet &#c6a15b1.000 Mark&#a5b4bf und bringt &#c6a15b800 Mark&#a5b4bf"
                                + " zurueck.",
                        "&#a5b4bfHeute kannst du noch &#c6a15b12 Goldmark&#a5b4bf zurueckwechseln"
                                + " (10.000 Mark).",
                        "&#6e7a82- Kuerbishut fuer 2 Goldmark: 1x carved_pumpkin",
                        "&#6e7a82- Blumenkiste fuer 2 Goldmark: 16x rose_bush, 16x peony,"
                                + " 16x lilac (noch nicht frei)",
                        "&#6e7a82- Musikscheibe fuer 5 Goldmark: 1x music_disc_cat",
                        "&#6e7a82- Rathausglocke fuer 5 Goldmark: 1x bell (noch nicht frei)",
                        // DER WEG ZUR KOSMETIK - die eine neue Zeile, weil die Vorgabe
                        // Kosmetikposten hat. Ohne sie fehlt sie (Probe 39u2).
                        "&#6e7a82Titel, Farben und mehr: /mark muenzhaus kosmetik",
                        "&#6e7a82/mark muenzhaus kaufen [posten] - Verlauf:"
                                + " /mark muenzhaus verlauf"),
                spieler.chatBild());
    }

    @Test
    @DisplayName("39n - /mark muenzhaus kaufen ohne Posten zeigt die Tafel")
    void muenzhausKaufenOhnePosten() throws CommandSyntaxException {
        // Das Literal traegt sein eigenes .executes - ohne es endete der Ruf in
        // Brigadiers englischem "Unknown or incomplete command", und der Spieler laese
        // nicht, welche Posten es gibt.
        Stand stand = stand();
        Spielerprobe spieler = spieler(74, stand.kasse());

        stand.baum().tippe("mark muenzhaus kaufen", spieler);

        assertTrue(spieler.chatBild().contains("&#c6a15bMuenzhaus"),
                spieler.chatBild().toString());
    }

    @Test
    @DisplayName("39o - ein Tippfehler im Posten bekommt einen DEUTSCHEN Satz")
    void muenzhausTippfehler() throws CommandSyntaxException {
        // Das Argument ist ein freies Wort, damit der Tippfehler den Zweig erreicht. Ein
        // Argumenttyp, der das Muster prueft, machte den Bescheid UNBEKANNT unerreichbar
        // - und eine Probe, die kaufe() unmittelbar ruft, waere trotzdem gruen.
        Stand stand = stand();
        Spielerprobe spieler = spieler(75, stand.kasse());

        stand.baum().tippe("mark muenzhaus kaufen kuerbishu", spieler);

        assertEquals(List.of("&#d9564dDen Posten \"kuerbishu\" gibt es im Katalog nicht."),
                spieler.chatBild());
    }

    @Test
    @DisplayName("39p - kaufen fragt ZURUECK, bestaetigen bucht")
    void muenzhausZweiStufen() throws CommandSyntaxException {
        // Dieselbe Sicherung wie /beruf verlassen und /freistadt gruenden: Der Posten
        // wird getippt, er kostet Goldmark, und verkauft wird hier nichts.
        Stand stand = stand();
        Spielerprobe spieler = spieler(76, stand.kasse());
        stand.baum().tippe("mark tauschen kaufen 5", spieler);
        spieler.vergessen();

        stand.baum().tippe("mark muenzhaus kaufen kuerbishut", spieler);

        assertEquals(5L, stand.gold().guthaben(spieler.kennung()),
                "die Rueckfrage bucht nichts");
        assertEquals(0, stand.rucksack().hat("carved_pumpkin"),
                "und sie liefert nichts");
        assertTrue(spieler.chatBild().stream().anyMatch(zeile -> zeile.contains(
                        "/mark muenzhaus kaufen kuerbishut bestaetigen")),
                spieler.chatBild().toString());

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen kuerbishut bestaetigen", spieler);

        assertEquals(3L, stand.gold().guthaben(spieler.kennung()),
                "jetzt sind zwei Goldmark weg");
        assertEquals(1, stand.rucksack().hat("carved_pumpkin"), "und der Hut ist da");
        assertEquals(List.of("&#73bf96Kuerbishut gekauft fuer 2 Goldmark: 1x carved_pumpkin."
                        + " Du hast jetzt 3 Goldmark."), spieler.chatBild());
    }

    @Test
    @DisplayName("39t - ein voller Rucksack sagt ab, BEVOR etwas gebucht ist")
    void muenzhausOhnePlatz() throws CommandSyntaxException {
        // DIE REIHENFOLGE DIESES BAUSCHRITTES, durch den echten Befehlsbaum: erst der
        // Platz, dann das Geld. Andersherum stuenden im Goldverlauf zwei Zeilen fuer
        // einen Kauf, der nie stattgefunden hat.
        Stand stand = stand();
        Spielerprobe spieler = spieler(80, stand.kasse());
        stand.baum().tippe("mark tauschen kaufen 5", spieler);
        stand.rucksack().platzFuer(0);
        spieler.vergessen();

        stand.baum().tippe("mark muenzhaus kaufen kuerbishut bestaetigen", spieler);

        assertEquals(5L, stand.gold().guthaben(spieler.kennung()), "nichts abgebucht");
        assertEquals(List.of("&#d9564dIn deinem Rucksack fehlt Platz fuer 1 Stueck - es ist"
                + " nichts passiert."), spieler.chatBild());
    }

    @Test
    @DisplayName("39q - /mark muenzhaus verlauf zeigt das GOLDbuch")
    void muenzhausVerlauf() throws CommandSyntaxException {
        // Der Verlauf, den der Auftrag verlangt - und er zeigt Goldmark an beiden Zahlen.
        // /mark verlauf zeigt weiter das Markbuch; dass beide dasselbe Buch zeigen, waere
        // der Fehler, den niemand bemerkt.
        Stand stand = stand();
        Spielerprobe spieler = spieler(77, stand.kasse());
        stand.baum().tippe("mark tauschen kaufen 3", spieler);
        spieler.vergessen();

        stand.baum().tippe("mark muenzhaus verlauf", spieler);

        // DREI Zeilen, und die dritte ist die EROEFFNUNG des Goldkontos: Die schreibt
        // die Kasse selbst, sobald die erste Goldmark ankommt - mit 0, denn die Goldmark
        // hat kein Startguthaben (Plan 8.1 nennt genau zwei Quellen). Sie gehoert in
        // JEDES Buch, und darum steht sie hier in Goldmark da.
        assertEquals(List.of("&#c6a15bGoldmark: 3 Goldmark",
                        "&#a5b4bf  06.11. 14:37  +3 Goldmark  Aus Mark gewechselt"
                                + "  (Stand 3 Goldmark)",
                        "&#a5b4bf  06.11. 14:37  0 Goldmark  Startguthaben"
                                + "  (Stand 0 Goldmark)"),
                spieler.chatBild());
    }

    @Test
    @DisplayName("39r - ein leeres Goldbuch sagt es, statt nichts zu zeigen")
    void muenzhausVerlaufLeer() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(78, stand.kasse());

        stand.baum().tippe("mark muenzhaus verlauf", spieler);

        assertEquals(List.of("&#c6a15bGoldmark: 0 Goldmark",
                        "&#a5b4bfNoch keine Goldmark bewegt. Mit /mark tauschen kaufen 5 geht"
                                + " es los."),
                spieler.chatBild());
    }

    @Test
    @DisplayName("39s - der Vorschlag nennt JEDEN Posten des Katalogs UND der Kosmetik")
    void muenzhausVorschlag() {
        // Alle und nicht nur die erreichbaren: Brigadier fragt die Vorschlaege bei JEDEM
        // Tastendruck, und eine Goldmark- oder Bedingungsmessung je Buchstabe waere ein
        // Datenbankzugriff je Buchstabe. Gekauft wird beides mit demselben Befehl - also
        // schlaegt er beides vor.
        Stand stand = stand();
        Spielerprobe spieler = spieler(79, stand.kasse());

        // [08.12.2026] mit den neuen Posten und den Saisonposten (A4/E9)
        // [R55 A55] mit der Aura im Stand
        assertEquals(List.of("aura-funken", "blumenkiste", "chatfarbe-gold", "chatfarbe-himmel",
                        "chatfarbe-moos",
                        "chatfarbe-rose", "feuerwerk-blaukugel", "feuerwerk-goldstern",
                        "feuerwerk-rotgold", "feuerwerk-silvester", "flugspur-wolke",
                        "haustier-ferkel", "haustier-fuchswelpe", "haustier-hase",
                        "haustier-kueken", "haustier-lamm", "heimatplatz-eins",
                        "heimatplatz-zwei", "kartenfarbe-forst",
                        "kartenfarbe-meer", "kuerbishut", "laufspur-bluete", "laufspur-glut",
                        "laufspur-herzen", "laufspur-irrlicht", "laufspur-noten",
                        "laufspur-schnee", "laufspur-zauber", "musikscheibe",
                        "namensfarbe-aqua", "namensfarbe-gold", "namensfarbe-gruen",
                        "namensfarbe-purpur", "namensfarbe-rot", "pfeilspur-funken",
                        "pfeilspur-sternschnuppe", "pferdedecke-weinrot", "pferdename-gold",
                        "rathausglocke", "reitspur-staub",
                        "stadtbanner-kreuz", "stadtbanner-schraegkreuz", "titel-baumeister",
                        "titel-erntedank", "titel-kaufherr", "titel-maienkoenig",
                        "titel-seefahrer", "titel-wanderer", "titel-weltenbummler",
                        "titel-winterwanderer", "titel-zunftbruder"),
                stand.baum().vorschlaege("mark muenzhaus kaufen ", spieler),
                "ohne die zwei Titel NUR ALS BELOHNUNG - sie werden nicht verkauft");
        // Zum Anlegen und Ablegen NUR die Kosmetik - einen Hut legt man nicht an. Und es
        // wird keine Ablage gefragt: Was einer besitzt, steht in der Datenbank.
        List<String> kosmetik = List.of("aura-funken", "chatfarbe-gold", "chatfarbe-himmel",
                "chatfarbe-moos", "chatfarbe-rose",
                "feuerwerk-blaukugel", "feuerwerk-goldstern", "feuerwerk-rotgold",
                "feuerwerk-silvester", "flugspur-wolke", "haustier-ferkel",
                "haustier-fuchswelpe", "haustier-hase", "haustier-kueken", "haustier-lamm",
                "heimatplatz-eins", "heimatplatz-zwei",
                "kartenfarbe-forst", "kartenfarbe-meer",
                "laufspur-bluete", "laufspur-glut", "laufspur-herzen", "laufspur-irrlicht",
                "laufspur-noten", "laufspur-schnee", "laufspur-zauber", "namensfarbe-aqua",
                "namensfarbe-gold", "namensfarbe-gruen", "namensfarbe-purpur",
                "namensfarbe-rot", "pfeilspur-funken", "pfeilspur-sternschnuppe",
                "pferdedecke-weinrot", "pferdename-gold", "reitspur-staub",
                "stadtbanner-kreuz", "stadtbanner-schraegkreuz",
                "titel-baumeister",
                // [Q45 G3] die Titel der Minibosse
                "titel-bezwinger-der-woche",
                "titel-bezwinger-end", "titel-bezwinger-hafenwerder", "titel-bezwinger-hochwald",
                "titel-bezwinger-kornmark", "titel-bezwinger-nether",
                "titel-bezwinger-stollenberg", "titel-bezwinger-wolkenwerder",
                // [R49 A] die Titelleitern der Vanilla-Bosse und der Dorfretter
                "titel-dorfretter", "titel-drachenbann", "titel-drachentoeter",
                "titel-entdecker", "titel-erntedank",
                "titel-faehrtenleser", "titel-goenner", "titel-hafenkapitaen",
                // [B48] die Stufen 10 (Held) und 50 (Legende)
                "titel-held-end", "titel-held-hafenwerder", "titel-held-hochwald",
                "titel-held-kornmark", "titel-held-nether", "titel-held-stollenberg",
                "titel-held-wolkenwerder", "titel-herr-des-endes",
                "titel-himmelsstuermer", "titel-kaufherr",
                "titel-legende-end", "titel-legende-hafenwerder", "titel-legende-hochwald",
                "titel-legende-kornmark", "titel-legende-nether",
                "titel-legende-stollenberg", "titel-legende-wolkenwerder",
                "titel-maezen", "titel-maienkoenig",
                "titel-meisterschuetze", "titel-reiter", "titel-seefahrer",
                "titel-seelenfuerst", "titel-spurensucher", "titel-stadtvater",
                "titel-stille-der-tiefe", "titel-tiefenlegende", "titel-turmlaeufer",
                "titel-waerterbezwinger", "titel-wanderer", "titel-weltenbummler",
                "titel-winterwanderer", "titel-witherbezwinger", "titel-witherlegende",
                "titel-zunftbruder");
        assertEquals(kosmetik, stand.baum().vorschlaege("mark muenzhaus tragen ", spieler));
        assertEquals(kosmetik, stand.baum().vorschlaege("mark muenzhaus ablegen ", spieler));
        assertEquals(List.of(), stand.ablage().mitschrift(), "ein Vorschlag fragt die"
                + " Ablage nie");
    }

    @Test
    @DisplayName("39l - die Tafel zeigt nach einem Rueckwechsel weniger")
    void tafelZeigtDenVerbrauchtenDeckel() throws CommandSyntaxException {
        // DIE PROBE AUF DEN ZEUGEN DES DECKELS: Die Tafel rechnet ihre Zahl aus dem
        // Buchungsbuch, nicht aus einem Zaehler. Steht die Buchung mit dem falschen
        // Grund im Buch, bleibt diese Zahl auf zwoelf.
        Stand stand = stand();
        Spielerprobe spieler = spieler(72, stand.kasse());
        stand.baum().tippe("mark tauschen kaufen 10", spieler);
        stand.baum().tippe("mark tauschen verkaufen 10", spieler);
        spieler.vergessen();

        stand.baum().tippe("mark tauschen", spieler);

        // Die GANZE Zeile und nicht ihre Teile: Ein Index in die Chatliste waere die
        // naechste Probe, die nach einer zusaetzlichen Zeile das Falsche prueft.
        assertTrue(spieler.chatBild().contains(
                        "&#a5b4bfHeute kannst du noch &#c6a15b2 Goldmark&#a5b4bf zurueckwechseln"
                                + " (2.000 Mark)."),
                "8.000 Mark sind durch, 2.000 frei - das sind zwei Goldmark: "
                        + spieler.chatBild());
    }

    // ------------------------------------------------ Die Kosmetik [Plan 15 Zeile 18a]

    /** Kassen fuer zwei Freistaedte desselben Besitzers - Zufalls-UUIDs wie im Spiel. */
    private static final UUID KASSE_A = UUID.fromString("0000000a-0000-4000-8000-00000000000a");

    private static final UUID KASSE_B = UUID.fromString("0000000b-0000-4000-8000-00000000000b");

    /** Goldmark kaufen und den Chat leeren - die Vorbereitung jeder Kosmetikprobe. */
    private static void goldmark(Stand stand, Spielerprobe spieler, int anzahl)
            throws CommandSyntaxException {
        stand.baum().tippe("mark tauschen kaufen " + anzahl, spieler);
        spieler.vergessen();
    }

    /** Eine Freistadt - die Probe stellt den Spieler hinein, indem sie den Ort setzt. */
    private static Parzelle stadt(String name, UUID besitzer, UUID kasse) {
        return new Parzelle(7L, "freimarken:freistaedte", 3, 4, besitzer, Set.of(),
                400_000L, Instant.EPOCH, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL,
                Zustand.AKTIV, name, Parzelle.KEINE_RECHTE, kasse, Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
    }

    /**
     * Die Vorgabe des Muenzhauses - sie traegt seit K7 ein Stadtbanner. Vorher baute diese
     * Stelle es selbst dazu; die Zusicherung haelt, dass die Stadtproben weiter eines haben.
     */
    private static Muenzwerte mitStadtschmuck() {
        assertEquals(Kosmetikart.STADTBANNER, Muenzwerte.VORGABE.kosmetik()
                .posten("stadtbanner-kreuz").orElseThrow().art(), "die Vorbereitung");
        return Muenzwerte.VORGABE;
    }

    /** Was waehrend {@code tat} ins Protokoll der Befehle geschrieben wurde. */
    private static List<LogRecord> protokolliert(Befehl tat) throws CommandSyntaxException {
        List<LogRecord> zeilen = new ArrayList<>();
        Handler faenger = new Handler() {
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
        };
        Logger protokoll = Logger.getLogger("MarkBefehlTest");
        protokoll.addHandler(faenger);
        try {
            tat.tippe();
        } finally {
            protokoll.removeHandler(faenger);
        }
        return zeilen;
    }

    /** Ein getippter Befehl, der werfen darf - fuer {@link #protokolliert}. */
    @FunctionalInterface
    private interface Befehl {
        void tippe() throws CommandSyntaxException;
    }

    /** Nur die Zeilen einer Stufe. */
    private static List<String> stufe(List<LogRecord> zeilen, Level stufe) {
        return zeilen.stream().filter(satz -> satz.getLevel() == stufe)
                .map(LogRecord::getMessage).toList();
    }

    @Test
    @DisplayName("39u - /mark muenzhaus kosmetik zeigt die Kosmetik nach Art, und wie sie steht")
    void kosmetikZeigtDieTafel() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(81, stand.kasse());
        goldmark(stand, spieler, 3);

        assertEquals(1, stand.baum().tippe("mark muenzhaus kosmetik", spieler));

        // DIE GANZE TAFEL und kein contains: Je Art eine Gruppe in der Reihenfolge der
        // Datei, und jede Zeile in der Gestalt, die zu ihr gehoert - frei (2 und 3 bei 3
        // Goldmark), zu teuer (4), gesperrt durch die Bedingung (der Baumeister).
        assertEquals(List.of("&#c6a15bKosmetik &#6e7a82- du hast 3 Goldmark",
                        "&#a5b4bfTitel:",
                        "&#6e7a82  - Baumeister fuer 3 Goldmark (noch nicht frei)",
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf fuer &#c6a15b2 Goldmark",
                        "&#a5b4bf  - &#edf1f3Zunftbruder&#a5b4bf fuer &#c6a15b2 Goldmark",
                        "&#a5b4bf  - &#edf1f3Kaufherr&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Seefahrer&#a5b4bf fuer &#c6a15b2 Goldmark",
                        "&#a5b4bf  - &#edf1f3Weltenbummler&#a5b4bf fuer &#c6a15b3 Goldmark",
                        // [08.12.2026, E9] Saisonposten ausser ihrer Monate: grau, mit
                        // Monaten und Wiederkehr - die Uhr dieser Probe steht nicht im Winter.
                        "&#6e7a82  - Winterwanderer fuer 5 Goldmark (nur im Dezember -"
                                + " wieder ab 1. Dezember)",
                        "&#6e7a82  - Maienkoenig fuer 5 Goldmark (nur im Mai - wieder ab"
                                + " 1. Mai)",
                        "&#6e7a82  - Erntedank fuer 5 Goldmark (nur im September und"
                                + " Oktober - wieder ab 1. September)",
                        // Die zwei Titel der Fundstuecke [05.12.2026] stehen hier NICHT:
                        // Eine Belohnung erscheint erst mit dem Besitz.
                        "&#a5b4bfNamensfarbe:",
                        "&#6e7a82  - Gold fuer 4 Goldmark",
                        "&#6e7a82  - Aqua fuer 4 Goldmark",
                        "&#6e7a82  - Gruen fuer 4 Goldmark",
                        "&#6e7a82  - Purpur fuer 4 Goldmark",
                        "&#6e7a82  - Rot fuer 4 Goldmark",
                        "&#a5b4bfChatfarbe:",
                        "&#a5b4bf  - &#edf1f3Himmelblau&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Goldene Schrift&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Moosgruene Schrift&#a5b4bf fuer &#c6a15b3"
                                + " Goldmark",
                        "&#a5b4bf  - &#edf1f3Rosenschrift&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bfLaufspur:",
                        "&#6e7a82  - Herzspur fuer 5 Goldmark",
                        "&#6e7a82  - Glutspur fuer 5 Goldmark",
                        "&#6e7a82  - Notenspur fuer 5 Goldmark",
                        "&#6e7a82  - Zauberspur fuer 5 Goldmark",
                        "&#6e7a82  - Schneespur fuer 6 Goldmark (nur im Dezember und Januar"
                                + " - wieder ab 1. Dezember)",
                        "&#6e7a82  - Bluetenspur fuer 6 Goldmark (nur im April und Mai -"
                                + " wieder ab 1. April)",
                        "&#6e7a82  - Irrlicht fuer 6 Goldmark (nur im Oktober - wieder ab 1."
                                + " Oktober)",
                        "&#a5b4bfBeitrittsfeuerwerk:",
                        "&#6e7a82  - Goldstern fuer 5 Goldmark",
                        "&#6e7a82  - Rotgoldener Funkenregen fuer 5 Goldmark",
                        "&#6e7a82  - Blaue Kugel fuer 5 Goldmark",
                        "&#6e7a82  - Silvesterstern fuer 6 Goldmark (nur im Dezember und"
                                + " Januar - wieder ab 1. Dezember)",
                        // [K7] Stadtschmuck AUSSERHALB der eigenen Stadt: nur der Preis
                        // und wo es geht - die Rueckfrage saehe es genauso.
                        "&#a5b4bfStadtbanner (Karte):",
                        "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (nur in deiner eigenen"
                                + " Freistadt)",
                        "&#6e7a82  - Rotes Schraegkreuz fuer 5 Goldmark (nur in deiner"
                                + " eigenen Freistadt)",
                        "&#a5b4bfKartenfarbe der Stadt:",
                        "&#6e7a82  - Forstgruen fuer 4 Goldmark (nur in deiner eigenen"
                                + " Freistadt)",
                        "&#6e7a82  - Meeresblau fuer 4 Goldmark (nur in deiner eigenen"
                                + " Freistadt)",
                        // [09.12.2026, C14] die Pferdekosmetik (vor den Spuren in der Datei)
                        "&#a5b4bfPferdedecke (nur auf Leder):",
                        "&#6e7a82  - Weinrote Lederdecke fuer 5 Goldmark",
                        "&#a5b4bfNamensfarbe des Pferdes:",
                        "&#6e7a82  - Goldener Pferdename fuer 4 Goldmark",
                        "&#a5b4bfHaustier:",
                        "&#a5b4bf  - &#edf1f3Ferkel&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Kueken&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Lamm&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Fuchswelpe&#a5b4bf fuer &#c6a15b3 Goldmark",
                        "&#a5b4bf  - &#edf1f3Hase&#a5b4bf fuer &#c6a15b3 Goldmark",
                        // [12.12.2026, I44] weitere Heimatpunkte - zu teuer bei 3 Goldmark
                        "&#a5b4bfWeiterer Heimatpunkt (wirkt ab Kauf):",
                        "&#6e7a82  - Heimatplatz I fuer 5 Goldmark",
                        "&#6e7a82  - Heimatplatz II fuer 8 Goldmark",
                        // [08.12.2026, A2/E7] die Spuren fuer Pfeil, Flug und Ritt
                        "&#a5b4bfPfeilspur:",
                        "&#6e7a82  - Funkenpfeil fuer 5 Goldmark",
                        "&#6e7a82  - Sternschnuppe fuer 6 Goldmark (nur im August - wieder ab"
                                + " 1. August)",
                        "&#a5b4bfFlugspur:",
                        "&#6e7a82  - Wolkenflug fuer 6 Goldmark",
                        "&#a5b4bfReitspur:",
                        "&#6e7a82  - Staubfahne fuer 5 Goldmark",
                        // [R55 A55] die Aura im Stand - zu teuer bei 3 Goldmark
                        "&#a5b4bfAura (im Stand):",
                        "&#6e7a82  - Funkenkranz fuer 5 Goldmark",
                        "&#6e7a82Kaufen: /mark muenzhaus kaufen [name] - anlegen: /mark"
                                + " muenzhaus tragen [name] - ablegen: /mark muenzhaus"
                                + " ablegen [name]"),
                spieler.chatBild());

        stand.baum().tippe("mark muenzhaus kaufen titel-wanderer bestaetigen", spieler);
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertTrue(spieler.chatBild().contains(
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf &#73bf96(angelegt)"),
                spieler.chatBild().toString());

        stand.baum().tippe("mark muenzhaus ablegen titel-wanderer", spieler);
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertTrue(spieler.chatBild().contains(
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf &#6e7a82(gekauft)"),
                spieler.chatBild().toString());
    }

    @Test
    @DisplayName("39u2 - ohne Kosmetik bleibt die Tafel des Muenzhauses wie vorher")
    void ohneKosmetikKeinHinweis() throws CommandSyntaxException {
        // DIE GEGENRICHTUNG zu 39m: Die neue Zeile kommt NUR mit Kosmetik. Wer keine
        // verkauft, liest dasselbe Bild wie vor diesem Bauschritt.
        Stand stand = stand(Map.of(), Muenzwerte.VORGABE.mitKosmetik(
                Kosmetikwerte.VORGABE.mitPosten(List.of())));
        Spielerprobe spieler = spieler(82, stand.kasse());

        stand.baum().tippe("mark muenzhaus", spieler);
        assertFalse(spieler.chatBild().stream().anyMatch(zeile -> zeile.contains("kosmetik")),
                spieler.chatBild().toString());
        assertEquals(9, spieler.chatBild().size(), "Kopf, Stand, Kurse, Deckel, vier"
                + " Posten, Hilfe - wie vorher: " + spieler.chatBild());

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertEquals(List.of("&#c6a15bKosmetik &#6e7a82- du hast 0 Goldmark",
                "&#a5b4bfIm Muenzhaus gibt es gerade keine Kosmetik."), spieler.chatBild());
    }

    @Test
    @DisplayName("39v - tragen und ablegen ohne Namen zeigen die Tafel und antworten DEUTSCH")
    void tragenOhneNamen() throws CommandSyntaxException {
        // Jedes Literal mit Untersaetzen traegt ein eigenes .executes - ohne es endete der
        // Ruf in Brigadiers englischem "Unknown or incomplete command".
        Stand stand = stand();
        Spielerprobe spieler = spieler(83, stand.kasse());

        stand.baum().tippe("mark muenzhaus tragen", spieler);
        assertTrue(spieler.chatBild().get(0).contains("Kosmetik"), spieler.chatBild().toString());
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus ablegen", spieler);
        assertTrue(spieler.chatBild().get(0).contains("Kosmetik"), spieler.chatBild().toString());
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "angesehen, nichts geaendert");
    }

    @Test
    @DisplayName("39w2 - eine Belohnung: kaufen sagt nein, mit Besitz steht sie da und laesst sich tragen")
    void belohnungImMuenzhaus() throws CommandSyntaxException {
        // [05.12.2026] Die zwei Titel der Fundstuecke gibt es NUR ALS BELOHNUNG. Weder die
        // Rueckfrage noch das Bestaetigen verkauft sie - auch nicht fuer 0 Goldmark.
        Stand stand = stand();
        Spielerprobe spieler = spieler(85, stand.kasse());
        goldmark(stand, spieler, 5);
        UUID wer = spieler.kennung();

        stand.baum().tippe("mark muenzhaus kaufen titel-entdecker", spieler);
        stand.baum().tippe("mark muenzhaus kaufen titel-entdecker bestaetigen", spieler);

        assertEquals(List.of(
                "&#e3c57eEntdecker von Altfurt gibt es nur als Belohnung, etwa fuer Fundstuecke.",
                "&#e3c57eEntdecker von Altfurt gibt es nur als Belohnung, etwa fuer Fundstuecke."),
                spieler.chatBild());
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "nichts gegriffen");
        assertEquals(5L, stand.gold().guthaben(wer), "nichts gebucht");

        // MIT BESITZ - etwa aus einem Fundstueck: Die Tafel zeigt ihn als Belohnung, und
        // tragen geht wie bei jedem anderen Posten.
        stand.ablage().echte().erwirb(new Kosmetikstueck(wer, Kosmetikart.TITEL,
                "titel-entdecker", wer, 0L, Instant.EPOCH));
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertTrue(spieler.chatBild().contains(
                        "&#a5b4bf  - &#edf1f3Entdecker von Altfurt&#a5b4bf &#6e7a82(Belohnung)"),
                spieler.chatBild().toString());
        assertFalse(spieler.chatBild().stream().anyMatch(zeile -> zeile.contains(
                "Spurensucher")), "die andere Belohnung hat er nicht - sie steht nicht da");
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus tragen titel-entdecker", spieler);
        assertEquals(List.of("&#73bf96Entdecker von Altfurt ist angelegt."), spieler.chatBild());
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-entdecker"),
                stand.ablage().echte().auswahl(wer));
    }

    @Test
    @DisplayName("39w - die Weiche: Kosmetik fragt zurueck und kauft, der Katalog bleibt beim alten Weg")
    void kosmetikKaufenUndWeiche() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(84, stand.kasse());
        goldmark(stand, spieler, 5);
        UUID wer = spieler.kennung();

        stand.baum().tippe("mark muenzhaus kaufen titel-wanderer", spieler);

        assertEquals(List.of("&#e3c57eWanderer (Titel) kostet 2 Goldmark. Danach haettest"
                        + " du 3 Goldmark.",
                "&#a5b4bfZum Kaufen: /mark muenzhaus kaufen titel-wanderer bestaetigen"),
                spieler.chatBild());
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "die Rueckfrage greift nichts");
        assertEquals(5L, stand.gold().guthaben(wer), "und bucht nichts");

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen titel-wanderer bestaetigen", spieler);

        assertEquals(List.of("&#73bf96Wanderer gehoert jetzt dir und ist angelegt. Du hast"
                + " noch 3 Goldmark."), spieler.chatBild());
        assertEquals(3L, stand.gold().guthaben(wer), "zwei Goldmark sind weg");
        assertEquals(List.of("erwirb " + wer + " titel titel-wanderer " + wer + " 2",
                        "waehle " + wer + " titel titel-wanderer"),
                stand.ablage().schreibzugriffe(), "erst gegriffen, dann angelegt");

        // DIE WEICHE ANDERSHERUM: Ein Katalogposten nimmt den alten Weg und fragt die
        // Kosmetik nicht. Ohne Weiche liefe er ins Kosmetikhaus und laese "gibt es nicht".
        int vorher = stand.ablage().mitschrift().size();
        // Ein Stadtwort hinter dem Katalogposten hat keine Rueckfrage vorgeschrieben - es
        // wird neu gefragt und nichts gekauft.
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen kuerbishut bestaetigen carastadt",
                spieler);
        assertEquals(0, stand.rucksack().hat("carved_pumpkin"), spieler.chatBild().toString());
        assertTrue(spieler.chatBild().stream().anyMatch(zeile -> zeile.endsWith(
                "/mark muenzhaus kaufen kuerbishut bestaetigen")), spieler.chatBild().toString());
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen kuerbishut bestaetigen", spieler);
        assertEquals(1, stand.rucksack().hat("carved_pumpkin"), spieler.chatBild().toString());
        assertEquals(1L, stand.gold().guthaben(wer));
        assertEquals(vorher, stand.ablage().mitschrift().size(),
                "der Katalog fragt die Kosmetikablage nicht");
    }

    @Test
    @DisplayName("39x - tragen und ablegen: nur Gekauftes, nur Angelegtes")
    void tragenUndAblegen() throws CommandSyntaxException {
        Stand stand = stand();
        Spielerprobe spieler = spieler(85, stand.kasse());
        goldmark(stand, spieler, 5);
        UUID wer = spieler.kennung();
        stand.baum().tippe("mark muenzhaus kaufen titel-wanderer bestaetigen", spieler);
        spieler.vergessen();

        stand.baum().tippe("mark muenzhaus ablegen titel-wanderer", spieler);
        assertEquals(List.of("&#a5b4bfWanderer ist abgelegt - gekauft bleibt er trotzdem."),
                spieler.chatBild());
        assertEquals(Map.of(), stand.ablage().echte().auswahl(wer));

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus ablegen titel-wanderer", spieler);
        assertEquals(List.of("&#e3c57eWanderer ist gerade nicht angelegt."),
                spieler.chatBild());

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus tragen titel-wanderer", spieler);
        assertEquals(List.of("&#73bf96Wanderer ist angelegt."), spieler.chatBild());
        assertEquals(Map.of(Kosmetikart.TITEL, "titel-wanderer"),
                stand.ablage().echte().auswahl(wer));

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus tragen chatfarbe-gold", spieler);
        assertEquals(List.of("&#d9564dGoldene Schrift ist noch nicht gekauft. Kaufen:"
                + " /mark muenzhaus kaufen chatfarbe-gold"), spieler.chatBild());

        // [R2, K4-G3] EIN NAME, DER KEINE KOSMETIK IST - ein ECHTER Katalogposten und ein
        // Tippfehler, beim Anlegen UND beim Ablegen. Der Satz des Katalogs ("gibt es im
        // Katalog nicht") waere fuer den Kuerbishut falsch: Den gibt es dort.
        for (String getippt : List.of("tragen kuerbishut", "ablegen kuerbishut",
                "tragen hut")) {
            spieler.vergessen();
            stand.baum().tippe("mark muenzhaus " + getippt, spieler);
            String name = getippt.substring(getippt.indexOf(' ') + 1);
            assertEquals(List.of("&#d9564d\"" + name + "\" ist keine Kosmetik - /mark"
                    + " muenzhaus kosmetik zeigt sie."), spieler.chatBild(), getippt);
        }
        // Die Gegenrichtung: Der Kuerbishut ist wirklich ein Katalogposten - gekauft wird er
        // ueber den Katalog, mit dessen Rueckfrage.
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen kuerbishut", spieler);
        assertTrue(spieler.chatBild().stream().anyMatch(zeile -> zeile.endsWith(
                "/mark muenzhaus kaufen kuerbishut bestaetigen")), spieler.chatBild().toString());
        assertEquals(3L, stand.gold().guthaben(wer), "anlegen und ablegen kosten nichts");
    }

    @Test
    @DisplayName("39ac - ist das Muenzhaus zu, sagt die Kosmetiktafel es - und anlegen geht trotzdem")
    void kosmetikBeiGeschlossenemHaus() throws CommandSyntaxException {
        // Gekauft ist gekauft: muenzhaus.an schliesst den VERKAUF, nicht den Besitz. Die
        // Tafel sagt, dass nichts verkauft wird, und zeigt trotzdem, was der Spieler hat.
        Stand stand = stand(Map.of(), Muenzwerte.VORGABE.mitAn(false));
        Spielerprobe spieler = spieler(95, stand.kasse());
        UUID wer = spieler.kennung();
        assertTrue(stand.ablage().echte().erwirb(new de.freimarken.kern.Kosmetikstueck(wer,
                Kosmetikart.TITEL, "titel-wanderer", wer, 2L, Instant.EPOCH)),
                "die Vorbereitung: gekauft, als das Haus offen war");

        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertTrue(spieler.chatBild().contains(
                        "&#a5b4bfIm Muenzhaus wird gerade nichts verkauft."),
                spieler.chatBild().toString());
        assertTrue(spieler.chatBild().contains(
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf &#6e7a82(gekauft)"),
                spieler.chatBild().toString());

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus tragen titel-wanderer", spieler);
        assertEquals(List.of("&#73bf96Wanderer ist angelegt."), spieler.chatBild());

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen titel-baumeister", spieler);
        assertEquals(List.of("&#a5b4bfIm Muenzhaus wird gerade nichts verkauft."),
                spieler.chatBild(), "gekauft wird nichts");
    }

    @Test
    @DisplayName("39y - Stadtschmuck am Standort: keine Stadt, fremde Stadt, eigene Stadt")
    void stadtschmuckAmStandort() throws CommandSyntaxException {
        Stand stand = stand(Map.of(), mitStadtschmuck());
        Spielerprobe spieler = spieler(86, stand.kasse());
        goldmark(stand, spieler, 10);
        UUID wer = spieler.kennung();

        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen", spieler);
        assertTrue(spieler.chatBild().get(0).contains("stell dich dafuer in deine Stadt"),
                spieler.chatBild().toString());

        spieler.vergessen();
        stand.ort().set(Optional.of(stadt("bertstadt", Spielerprobe.kennungAus(99),
                KASSE_B)));
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen bertstadt",
                spieler);
        assertTrue(spieler.chatBild().get(0).contains("nur ihr Besitzer"),
                spieler.chatBild().toString());
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "nichts gegriffen");

        spieler.vergessen();
        stand.ort().set(Optional.of(stadt("carastadt", wer, KASSE_A)));
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz", spieler);
        assertTrue(spieler.chatBild().get(1).endsWith(
                        "/mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt"),
                "die Rueckfrage schreibt die Stadt in den Befehl: " + spieler.chatBild());

        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt",
                spieler);
        assertTrue(spieler.chatBild().get(0).contains("gehoert jetzt carastadt"),
                spieler.chatBild().toString());
        assertEquals(5L, stand.gold().guthaben(wer), "gezahlt hat der Besitzer");
        assertEquals(List.of("erwirb " + KASSE_A + " stadtbanner stadtbanner-kreuz " + wer
                        + " 5", "waehle " + KASSE_A + " stadtbanner stadtbanner-kreuz"),
                stand.ablage().schreibzugriffe(), "Traeger ist die KASSE der Stadt");
    }

    @Test
    @DisplayName("39z - Rueckfrage in Stadt A, Bestaetigung in Stadt B: keine Zahlung fuer B")
    void bestaetigungTraegtDieStadt() throws CommandSyntaxException {
        // [K3-F6] Ein Besitzer zweier Staedte fragt in A und bestaetigt in B. Ohne die
        // Stadt im Befehl kaufte er fuer B, ohne dass ihm je B genannt wurde - und der
        // Schmuck gehoert der Stadt, er kommt nie zurueck.
        Stand stand = stand(Map.of(), mitStadtschmuck());
        Spielerprobe spieler = spieler(87, stand.kasse());
        goldmark(stand, spieler, 10);
        UUID wer = spieler.kennung();
        stand.ort().set(Optional.of(stadt("carastadt", wer, KASSE_A)));
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz", spieler);
        spieler.vergessen();

        stand.ort().set(Optional.of(stadt("caraheim", wer, KASSE_B)));
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt",
                spieler);

        assertEquals(10L, stand.gold().guthaben(wer), "keine Zahlung fuer B");
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "nichts gegriffen");
        assertTrue(spieler.chatBild().get(1).endsWith("bestaetigen caraheim"),
                "NEU GEFRAGT, fuer die Stadt, in der er steht: " + spieler.chatBild());

        // Die alte Gewohnheit - bestaetigen ohne Stadt - fragt ebenfalls neu.
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen", spieler);
        assertEquals(10L, stand.gold().guthaben(wer));
        assertEquals(List.of(), stand.ablage().schreibzugriffe());
        assertTrue(spieler.chatBild().get(1).endsWith("bestaetigen caraheim"),
                spieler.chatBild().toString());

        // Und Spielerschmuck mit einem Stadtwort: Das hat keine Rueckfrage vorgeschrieben.
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen titel-wanderer bestaetigen caraheim",
                spieler);
        assertEquals(10L, stand.gold().guthaben(wer));
        assertEquals(List.of(), stand.ablage().schreibzugriffe());

        // DIE GEGENRICHTUNG: Mit dem Namen der Stadt, in der er steht, wird gekauft - fuer B.
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen caraheim",
                spieler);
        assertEquals(5L, stand.gold().guthaben(wer), spieler.chatBild().toString());
        assertEquals("erwirb " + KASSE_B + " stadtbanner stadtbanner-kreuz " + wer + " 5",
                stand.ablage().schreibzugriffe().get(0));
    }

    @Test
    @DisplayName("39aa - wirft der Griff einen LinkageError, faengt ihn der Befehl - SEVERE mit Typ")
    void griffWirftLinkageError() throws CommandSyntaxException {
        // [K3-Fangregel] Das Haus faengt vor dem Griff nur RuntimeException; ein
        // LinkageError aus erwirb verlaesst es. Ohne den Fang ginge er aus dem Befehl
        // heraus - ohne Antwort an den Spieler und ohne Zeile mit dem Posten.
        Stand stand = stand();
        Spielerprobe spieler = spieler(88, stand.kasse());
        goldmark(stand, spieler, 5);
        stand.ablage().wirft(Kosmetikattrappe.Methode.ERWIRB, new NoClassDefFoundError("Probe"));

        List<LogRecord> zeilen = protokolliert(() -> stand.baum().tippe(
                "mark muenzhaus kaufen titel-wanderer bestaetigen", spieler));

        assertEquals(List.of("&#d9564dDas Muenzhaus hat nicht geantwortet. Abgebucht ist"
                + " nichts - was du besitzt und traegst, zeigt /mark muenzhaus kosmetik."),
                spieler.chatBild());
        assertEquals(5L, stand.gold().guthaben(spieler.kennung()), "abgebucht ist nichts");
        List<String> schwer = stufe(zeilen, Level.SEVERE);
        assertEquals(1, schwer.size(), schwer.toString());
        assertTrue(schwer.get(0).contains("NoClassDefFoundError: Probe"), schwer.get(0));
        assertTrue(schwer.get(0).contains("titel-wanderer"), schwer.get(0));
        assertTrue(schwer.get(0).contains(spieler.kennung().toString()), schwer.get(0));
    }

    @Test
    @DisplayName("39ab - Geld oder Besitz ungewiss: eine SEVERE-Zeile mit Spieler, Posten, Preis und Fehlertyp")
    void ungewissesInsProtokoll() throws CommandSyntaxException {
        // Je Fall ein frischer Stand, und je Fall die Stufe, die er braucht. Die zwei
        // letzten sind die Gegenrichtung: Ohne Wurf gibt es keine Zeile.
        //
        // [R2, K4-G2] "griff-wirft": Der Griff wirft eine RuntimeException - das Haus faengt
        // sie und sagt GESTOERT, aber die Zeile kann festgeschrieben sein. Das ist derselbe
        // Zustand wie beim LinkageError (39aa): SEVERE, und die Folge sagt "ungewiss".
        // "fragen-wirft" und "tragen-wirft" sind die Gegenrichtung: GESTOERT ausserhalb des
        // Kaufs bleibt eine WARNING ohne "ungewiss". Die vierte Spalte sagt, ob die Zeile
        // "ungewiss" tragen muss.
        String[][] faelle = {
                {"zahlung-wirft", "SEVERE", "ZAHLUNG_UNGEWISS", ""},
                {"ruecknahme-wirft", "SEVERE", "OHNE_ZAHLUNG", ""},
                {"anlegen-wirft", "SEVERE", "GEKAUFT_NICHT_ANGELEGT", ""},
                {"griff-wirft", "SEVERE", "GESTOERT", "ungewiss"},
                {"fragen-wirft", "WARNING", "GESTOERT", "nein"},
                {"tragen-wirft", "WARNING", "GESTOERT", "nein"},
                {"anlegen-nein", "", "", ""},
                {"gekauft", "", "", ""}};
        int zahl = 89;
        for (String[] fall : faelle) {
            Stand stand = stand();
            Spielerprobe spieler = spieler(zahl++, stand.kasse());
            goldmark(stand, spieler, 5);
            String befehl = "mark muenzhaus kaufen titel-wanderer bestaetigen";
            switch (fall[0]) {
                case "zahlung-wirft" -> stand.goldbuch().abbuchenWirft =
                        new IllegalStateException("Netz weg");
                case "ruecknahme-wirft" -> {
                    stand.goldbuch().abbuchenSagtNein = true;
                    stand.ablage().wirft(Kosmetikattrappe.Methode.NIMM_ZURUECK,
                            new IllegalStateException("Netz weg"));
                }
                case "anlegen-wirft" -> stand.ablage().wirft(Kosmetikattrappe.Methode.WAEHLE,
                        new IllegalStateException("Netz weg"));
                case "griff-wirft" -> stand.ablage().wirft(Kosmetikattrappe.Methode.ERWIRB,
                        new IllegalStateException("Netz weg"));
                case "fragen-wirft" -> {
                    stand.ablage().wirft(Kosmetikattrappe.Methode.BESITZ,
                            new IllegalStateException("Netz weg"));
                    befehl = "mark muenzhaus kaufen titel-wanderer";
                }
                case "tragen-wirft" -> {
                    stand.baum().tippe(befehl, spieler);
                    stand.ablage().wirft(Kosmetikattrappe.Methode.WAEHLE,
                            new IllegalStateException("Netz weg"));
                    befehl = "mark muenzhaus tragen titel-wanderer";
                }
                case "anlegen-nein" -> stand.ablage().antwortet(
                        Kosmetikattrappe.Methode.WAEHLE, false);
                default -> {
                }
            }
            String getippt = befehl;
            List<LogRecord> zeilen = protokolliert(() -> stand.baum().tippe(getippt, spieler));

            List<String> schwer = stufe(zeilen, Level.SEVERE);
            List<String> warn = stufe(zeilen, Level.WARNING);
            if (fall[1].isEmpty()) {
                assertEquals(List.of(), schwer, fall[0]);
                assertEquals(List.of(), warn, fall[0]);
                continue;
            }
            List<String> gemeint = fall[1].equals("SEVERE") ? schwer : warn;
            assertEquals(1, gemeint.size(), fall[0] + ": " + zeilen.size());
            assertEquals(1, zeilen.size(), fall[0] + ": genau eine Zeile");
            String zeile = gemeint.get(0);
            assertTrue(zeile.contains(fall[2]), fall[0] + ": " + zeile);
            assertTrue(zeile.contains("IllegalStateException: Netz weg"),
                    fall[0] + ", der Fehlertyp: " + zeile);
            assertTrue(zeile.contains("titel-wanderer"), fall[0] + ": " + zeile);
            assertTrue(zeile.contains("Preis 2 Goldmark"), fall[0] + ": " + zeile);
            assertTrue(zeile.contains("Cara (" + spieler.kennung() + ")"),
                    fall[0] + ": " + zeile);
            if (fall[3].equals("ungewiss")) {
                assertTrue(zeile.contains("Ob der Posten schon gehoert, ist ungewiss"),
                        fall[0] + ", die Folge: " + zeile);
            } else if (fall[3].equals("nein")) {
                assertFalse(zeile.contains("ungewiss"), fall[0] + ": " + zeile);
            }
        }
    }

    @Test
    @DisplayName("39ad - im Fang haengt die Stufe am KAUF: ein bestaetigen, das nur neu fragt, ist eine WARNING")
    void fangStufeHaengtAmKauf() throws CommandSyntaxException {
        // [R2, K4-G1] Ein Stadtwort hinter einem Spielerposten fragt nur neu - es greift
        // nichts. Wirft dabei die Rueckfrage (ein LinkageError verlaesst das Haus), ist
        // nichts geschehen; eine SEVERE-Zeile "ob der Posten schon gehoert, ist ungewiss"
        // waere eine falsche Spur. Bis R2 hing die Stufe am getippten "bestaetigen".
        Stand stand = stand();
        Spielerprobe spieler = spieler(97, stand.kasse());
        goldmark(stand, spieler, 5);
        stand.ablage().wirft(Kosmetikattrappe.Methode.BESITZ, new NoClassDefFoundError("Probe"));

        List<LogRecord> zeilen = protokolliert(() -> stand.baum().tippe(
                "mark muenzhaus kaufen titel-wanderer bestaetigen caraheim", spieler));

        assertEquals(List.of(), stufe(zeilen, Level.SEVERE), "nur gefragt - keine SEVERE");
        List<String> warn = stufe(zeilen, Level.WARNING);
        assertEquals(1, warn.size(), warn.toString());
        assertTrue(warn.get(0).contains("[Kosmetik] fragen ohne Antwort"), warn.get(0));
        assertTrue(warn.get(0).contains("NoClassDefFoundError: Probe"), warn.get(0));
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "nichts gegriffen");

        // DIE GEGENRICHTUNG: Dasselbe ohne Stadtwort ist ein KAUF - wirft er, ist es SEVERE.
        List<LogRecord> gekauft = protokolliert(() -> stand.baum().tippe(
                "mark muenzhaus kaufen titel-wanderer bestaetigen", spieler));
        List<String> schwer = stufe(gekauft, Level.SEVERE);
        assertEquals(1, schwer.size(), schwer.toString());
        assertTrue(schwer.get(0).contains("[Kosmetik] kaufen ohne Antwort"), schwer.get(0));
        assertTrue(schwer.get(0).contains("ungewiss"), schwer.get(0));
    }

    @Test
    @DisplayName("39ae - gekauft unter einer FRUEHEREN Art: die Tafel sagt es, kaufen sagt es, und nichts wird gebucht")
    void besitzAusFruehererArt() throws CommandSyntaxException {
        // [R2, R1-G2] Anna hat titel-wanderer als NAMENSFARBE gekauft, heute ist es ein
        // TITEL. Bis R2 zeigte die Tafel "(gekauft)", die Rueckfrage bot "Anlegen" an -
        // und tragen antwortete "noch nicht gekauft". Keine der drei Zeilen sagte ihr,
        // dass nur das Team helfen kann.
        Stand stand = stand();
        Spielerprobe spieler = spieler(98, stand.kasse());
        goldmark(stand, spieler, 5);
        UUID wer = spieler.kennung();
        assertTrue(stand.ablage().echte().erwirb(new de.freimarken.kern.Kosmetikstueck(wer,
                Kosmetikart.NAMENSFARBE, "titel-wanderer", wer, 2L, Instant.EPOCH)),
                "die Vorbereitung: gekauft unter der alten Art");
        String satz = "&#e3c57eWanderer ist schon gekauft - aus einem frueheren Angebot, und"
                + " so laesst er sich nicht anlegen. Wende dich an das Team.";

        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertTrue(spieler.chatBild().contains(
                        "&#6e7a82  - Wanderer (aus einem frueheren Angebot - nicht anlegbar)"),
                spieler.chatBild().toString());
        assertFalse(spieler.chatBild().stream().anyMatch(zeile -> zeile.contains("Wanderer")
                && zeile.contains("(gekauft)")), "kein (gekauft), das ein Anlegen verspricht: "
                + spieler.chatBild());

        for (String befehl : List.of("mark muenzhaus kaufen titel-wanderer",
                "mark muenzhaus kaufen titel-wanderer bestaetigen",
                "mark muenzhaus tragen titel-wanderer")) {
            spieler.vergessen();
            stand.baum().tippe(befehl, spieler);
            assertEquals(List.of(satz), spieler.chatBild(), befehl);
        }
        assertEquals(5L, stand.gold().guthaben(wer), "nichts gebucht");
        assertEquals(List.of("waehle " + wer + " titel titel-wanderer"),
                stand.ablage().schreibzugriffe(), "nur der Versuch des Anlegens - kein Griff");
        assertEquals(Map.of(), stand.ablage().echte().auswahl(wer));

        // DIE GEGENRICHTUNG: Ein Posten, den er nicht besitzt, bekommt die Rueckfrage.
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen chatfarbe-gold", spieler);
        assertTrue(spieler.chatBild().get(0).contains("kostet"), spieler.chatBild().toString());
    }

    @Test
    @DisplayName("39af - ohne Karte sagen Tafel, Rueckfrage und Bestaetigen es beim Stadtschmuck, und nichts wird gebucht; mit Karte wird gekauft")
    void stadtschmuckOhneKarte() throws CommandSyntaxException {
        // [R3, K7-Fund 4, Entscheidung] Bis R3 liess sich Stadtschmuck auch auf einem Server
        // ohne BlueMap kaufen - Goldmark fuer etwas, das niemand sieht. Der Zustand, in dem
        // der Riegel greift: der Besitzer in seiner EIGENEN Stadt, genug Goldmark - nur die
        // Karte fehlt.
        Stand stand = stand(Map.of(), mitStadtschmuck());
        Spielerprobe spieler = spieler(88, stand.kasse());
        goldmark(stand, spieler, 10);
        UUID wer = spieler.kennung();
        stand.ort().set(Optional.of(stadt("carastadt", wer, KASSE_A)));
        stand.karte().set(false);
        String satz = "&#d9564dRotes Kreuz ist Schmuck fuer die Karte, und gerade zeigt"
                + " keine Karte die Freistaedte - darum ist er jetzt nicht zu kaufen. Abgebucht"
                + " ist nichts.";

        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        assertTrue(spieler.chatBild().contains("&#6e7a82  - Rotes Kreuz (gerade zeigt keine"
                        + " Karte die Freistaedte - nicht zu kaufen)"),
                "die Tafel zeigt statt des Preises, dass es hier nichts zu kaufen gibt: "
                        + spieler.chatBild());
        for (String befehl : List.of("mark muenzhaus kaufen stadtbanner-kreuz",
                "mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt")) {
            spieler.vergessen();
            stand.baum().tippe(befehl, spieler);
            assertEquals(List.of(satz), spieler.chatBild(), befehl);
        }
        assertEquals(10L, stand.gold().guthaben(wer), "nichts gebucht");
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "nichts gegriffen");

        // DIE GEGENRICHTUNG: Kommt die Karte, kauft derselbe Befehl - die Frage ist live.
        stand.karte().set(true);
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt",
                spieler);
        assertEquals(5L, stand.gold().guthaben(wer), spieler.chatBild().toString());
        assertEquals("erwirb " + KASSE_A + " stadtbanner stadtbanner-kreuz " + wer + " 5",
                stand.ablage().schreibzugriffe().get(0));
    }

    @Test
    @DisplayName("39ag - karte.an: false sperrt den Kauf von Stadtschmuck, live nach dem Neuladen: aus -> nicht zu kaufen (BlueMap nicht gefragt), wieder an -> gekauft")
    void stadtschmuckNurMitEingeschalteterKarte() throws CommandSyntaxException {
        // [R4, Entscheidung des Orchestrators] Mit karte.an: false nimmt der Lauf die Ebene
        // von der Karte - bis R4 liess sich Stadtschmuck trotzdem kaufen: Goldmark fuer
        // Unsichtbares. Der Riegel bleibt der EINE im Haus; sein Zustand fragt jetzt den
        // Schalter dazu. Der Zustand, in dem es greift: der Besitzer in seiner EIGENEN
        // Stadt, genug Goldmark, BlueMap angemeldet - nur der Schalter ist aus, und zwar
        // erst durch das NEULADEN (der Stand startet mit an: true).
        Stand stand = stand(Map.of(), mitStadtschmuck());
        Spielerprobe spieler = spieler(89, stand.kasse());
        goldmark(stand, spieler, 10);
        UUID wer = spieler.kennung();
        stand.ort().set(Optional.of(stadt("carastadt", wer, KASSE_A)));
        Kosmetikwerte k = Muenzwerte.VORGABE.kosmetik();
        Muenzwerte aus = Muenzwerte.VORGABE.mitKosmetik(new Kosmetikwerte(k.posten(),
                k.anzeige(), k.spur(), k.feuerwerk(), new Kosmetikwerte.Kartenwerte(false,
                        "#9aa5ab", 35, 80, 2)));

        assertEquals(List.of("muenzhaus.kosmetik.karte.an: true -> false"),
                stand.wirtschaft().uebernimm(Wirtschaftswerte.VORGABE.mitMuenzhaus(aus))
                        .geaendert(), "das Neuladen nennt den Schalter");
        stand.baum().tippe("mark muenzhaus kosmetik", spieler);
        // [R5, Gutachten R4 Fund 3] BlueMap laeuft hier - also nicht "keine Karte",
        // sondern dass keine Karte die Freistaedte zeigt.
        assertTrue(spieler.chatBild().contains("&#6e7a82  - Rotes Kreuz (gerade zeigt keine"
                        + " Karte die Freistaedte - nicht zu kaufen)"),
                "die Tafel zeigt statt des Preises, dass es nichts zu kaufen gibt: "
                        + spieler.chatBild());
        for (String befehl : List.of("mark muenzhaus kaufen stadtbanner-kreuz",
                "mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt")) {
            spieler.vergessen();
            stand.baum().tippe(befehl, spieler);
            assertEquals(List.of("&#d9564dRotes Kreuz ist Schmuck fuer die Karte, und gerade"
                    + " zeigt keine Karte die Freistaedte - darum ist er jetzt nicht zu kaufen."
                    + " Abgebucht ist nichts."), spieler.chatBild(), befehl);
        }
        assertEquals(10L, stand.gold().guthaben(wer), "nichts gebucht");
        assertEquals(List.of(), stand.ablage().schreibzugriffe(), "nichts gegriffen");
        assertEquals(0, stand.karteGefragt().get(), "mit dem Schalter aus wird BlueMap gar"
                + " nicht erst gefragt");

        // DIE GEGENRICHTUNG: Schalter wieder an, neu geladen - derselbe Befehl kauft.
        assertEquals(List.of("muenzhaus.kosmetik.karte.an: false -> true"),
                stand.wirtschaft().uebernimm(Wirtschaftswerte.VORGABE.mitMuenzhaus(
                        mitStadtschmuck())).geaendert(), "das Neuladen nennt den Schalter");
        spieler.vergessen();
        stand.baum().tippe("mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt",
                spieler);
        assertEquals(5L, stand.gold().guthaben(wer), spieler.chatBild().toString());
        assertEquals("erwirb " + KASSE_A + " stadtbanner stadtbanner-kreuz " + wer + " 5",
                stand.ablage().schreibzugriffe().get(0));
        assertEquals(1, stand.karteGefragt().get(), "mit dem Schalter an wird BlueMap"
                + " gefragt - einmal fuer den einen Kauf");
    }

    @Test
    @DisplayName("39e - ein Unterbefehl, den es nicht gibt, fuehrt nirgendwohin")
    void unbekannterUnterbefehlFuehrtNirgendwohin() {
        Stand stand = stand();
        Spielerprobe spieler = spieler(65, stand.kasse());

        assertThrows(CommandSyntaxException.class,
                () -> stand.baum().tippe("mark verlaufx", spieler));
        assertEquals(List.of(), spieler.chatBild(),
                "ein Tippfehler darf keinen Zweig ausloesen - sonst zeigte /mark"
                        + " verlaufx den Stand, weil Brigadier auf den Elternknoten"
                        + " zurueckfaellt");
    }
    /**
     * Ein Rucksack als Karte, mit Platzbudget und Mitschrift.
     *
     * <p>Die Naht, die im Spiel {@code Vorratshand} ausfuellt - und sie ist hier Pflicht,
     * nicht Bequemlichkeit: {@code Material.getMaxStackSize} greift in Minecrafts
     * Verzeichnis und wirft ohne laufenden Server ("No RegistryAccess implementation
     * found", gemessen am 20.11.2026). Mit dieser Attrappe laeuft der ganze Kaufzweig
     * durch den ECHTEN Befehlsbaum, auch der volle Rucksack.
     */
    static final class Rucksack implements Vorrat {

        private final java.util.Map<String, Integer> inhalt = new java.util.LinkedHashMap<>();
        private int platz = 1_000;

        void platzFuer(int stueck) {
            platz = stueck;
        }

        int hat(String gegenstand) {
            return inhalt.getOrDefault(gegenstand, 0);
        }

        @Override
        public int zaehle(String gegenstand) {
            return hat(gegenstand);
        }

        @Override
        public int nimm(String gegenstand, int stueck) {
            int weg = Math.min(hat(gegenstand), stueck);
            inhalt.put(gegenstand, hat(gegenstand) - weg);
            return weg;
        }

        @Override
        public int lege(String gegenstand, int stueck) {
            inhalt.merge(gegenstand, stueck, Integer::sum);
            return stueck;
        }

        @Override
        public int fehlenderPlatz(java.util.Map<String, Integer> gegenstaende) {
            int summe = 0;
            for (int stueck : gegenstaende.values()) {
                summe += stueck;
            }
            return Math.max(0, summe - platz);
        }
    }

    /**
     * Die Kasse unter der Goldkasse - mit der Uhr der Probe, und das ABBUCHEN laesst sich
     * schalten: Es wirft oder sagt nein, waehrend Lesen und Gutschreiben echt bleiben.
     *
     * <p>Gebraucht fuer die zwei Kosmetikfaelle, in denen nach dem Griff das Geld
     * ungewiss ist (Probe 39ab) - beide sind mit einer echten Kasse nicht herzustellen.
     */
    static final class Schaltkasse implements Kasse {

        private final SpeicherKasse echte = new SpeicherKasse(0L, UHR);
        private RuntimeException abbuchenWirft;
        private boolean abbuchenSagtNein;

        @Override
        public long guthaben(UUID spieler) {
            return echte.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return echte.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            if (abbuchenWirft != null) {
                throw abbuchenWirft;
            }
            if (abbuchenSagtNein) {
                return false;
            }
            return echte.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            echte.gutschreiben(spieler, betrag, grund);
        }

        @Override
        public List<Buchung> verlauf(UUID spieler, int hoechstens) {
            return echte.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, Instant ab, Buchungsgrund grund) {
            return echte.summeSeit(spieler, ab, grund);
        }
    }

    /**
     * /mark tauschen verkaufen
     *
     * <p>Echter Dispatch (39f): jeder Zweig, den bisher keine Probe durch den Baum
     * getippt hatte, wird getippt - und es wird der Pfad geprueft, den Brigadier
     * gewaehlt hat. Zugesichert ist nur: Zweig erreichbar und wirft nicht.
     */
    @Test
    @DisplayName("39f-mark - /mark tauschen verkaufen")
    void zweige39fmark() throws Exception {
        Stand stand = stand();
        Spielerprobe spieler = spieler(92, stand.kasse());
        Befehlsdeckung.jederZweig(b -> stand.baum().tippe(b, spieler),
                "mark tauschen verkaufen", "mark tauschen verkaufen");
    }
}
