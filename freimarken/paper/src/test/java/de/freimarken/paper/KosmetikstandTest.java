package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikstueck;
import de.freimarken.kern.Kosmetikwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Kosmetikstand - wann ein Spieler angefasst wird, was im Schnappschuss steht und was
 * der Bericht ueber verwaiste Auswahlen sagt.
 *
 * <p>Die wichtigste Zusage ist eine Abwesenheit: Wer nichts traegt, wird nicht angefasst.
 * Sie ist nur an der MITSCHRIFT zu sehen - ein Setzen auf null sieht im Zustand danach
 * genauso aus wie gar nichts.
 */
@DisplayName("Der Kosmetikstand")
class KosmetikstandTest {

    private static final Instant AM = Instant.parse("2026-12-02T10:00:00Z");

    private final Brettprobe brett = new Brettprobe();
    private final List<LogRecord> protokolliert = new ArrayList<>();
    private final Kosmetikattrappe ablage = new Kosmetikattrappe();
    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1601));
    private final Map<UUID, Player> da = new LinkedHashMap<>();
    private final Kosmetikwerte[] werte = {Kosmetikwerte.VORGABE};
    private final Kosmetikstand stand = new Kosmetikstand(ablage, () -> werte[0],
            Sprachprobe.spracheAusDemJar(),
            new Namensschild(brett::brett, NamensschildTest.faenger(protokolliert)),
            da::get, da::values, NamensschildTest.faenger(protokolliert));

    /** Kauft und legt an - direkt in der echten Ablage unter der Attrappe. */
    private void traegt(Spielerprobe wer, Kosmetikart art, String posten) {
        ablage.echte().erwirb(new Kosmetikstueck(wer.kennung(), art, posten, wer.kennung(),
                3L, AM));
        ablage.echte().waehle(wer.kennung(), art, posten);
    }

    private Kosmetikstand.Schnappschuss bild(Spielerprobe wer) {
        return stand.bild(wer.kennung()).orElseThrow(
                () -> new AssertionError(wer.kennung() + " hat keinen Schnappschuss"));
    }

    @Test
    @DisplayName("1 - wer nichts traegt, wird nicht angefasst")
    void werNichtsTraegtWirdNichtAngefasst() {
        da.put(anna.kennung(), anna.spieler());

        stand.erneuere(anna.spieler());
        // VOR dem Verlassen gefragt: Das Verlassen vergisst ohnehin, und danach saehe
        // ein ueberfluessiger Schnappschuss genauso aus wie keiner.
        assertEquals(Optional.empty(), stand.bild(anna.kennung()), "kein Schnappschuss -"
                + " dann bekommt er auch keinen Renderer");
        assertEquals(0, stand.alleErneuern(), "niemand traegt etwas");
        stand.verlasse(anna.spieler());

        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
        assertEquals(List.of(), anna.amNamen(), "kein Anzeigename, keine Tabliste - auch"
                + " kein Zuruecksetzen auf null");
        assertEquals(List.of(), brett.mitschrift(), "kein Team");
    }

    @Test
    @DisplayName("2 - nur eine Chatfarbe: im Chat, aber nichts am Namen")
    void nurChatfarbe() {
        traegt(anna, Kosmetikart.CHATFARBE, "chatfarbe-himmel");

        stand.erneuere(anna.spieler());

        Kosmetikstand.Schnappschuss bild = bild(anna);
        assertTrue(bild.imChat());
        assertFalse(bild.amNamen());
        assertEquals(Optional.of(0x9fd3ff), bild.chatfarbe()
                .map(stil -> stil.color().value()));
        assertEquals("Anna", Sprachprobe.bild(bild.name()), "der Name ohne Farbe");
        assertEquals(List.of(), anna.amNamen());
        assertEquals(List.of(), brett.mitschrift());

        // Und wenn er geht, gibt es am Namen nichts zurueckzusetzen - ein Setzen auf null
        // ueberschriebe, was ein anderes Plugin dort gesetzt hat.
        stand.verlasse(anna.spieler());
        assertEquals(java.util.Optional.empty(), stand.bild(anna.kennung()));
        assertEquals(List.of(), anna.amNamen());
        assertEquals(List.of(), brett.mitschrift());
    }

    @Test
    @DisplayName("3 - Titel und Namensfarbe: das Titelwort aus der Sprachdatei, an jedem Ort")
    void titelUndNamensfarbe() {
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");
        traegt(anna, Kosmetikart.NAMENSFARBE, "namensfarbe-gold");

        stand.erneuere(anna.spieler());

        Kosmetikstand.Schnappschuss bild = bild(anna);
        assertEquals("&#6e7a82[&#edf1f3Wanderer&#6e7a82] ", Sprachprobe.bild(bild.titel()));
        assertEquals("&6Anna", Sprachprobe.bild(bild.name()));
        assertEquals("Anna", bild.name().insertion(), "Einfuegen per Klick");
        assertNotNull(bild.name().hoverEvent(), "der Hinweis beim Ueberfahren");
        assertEquals(Optional.of("&6Anna"), bild.anzeigename().map(Sprachprobe::bild));
        assertEquals(Optional.of("gold"), bild.kopffarbe());
        assertEquals(List.of("displayName <- &6Anna",
                "playerListName <- &#6e7a82[&#edf1f3Wanderer&#6e7a82] &6Anna"),
                anna.amNamen());
        assertEquals(List.of("neu fmk_anna",
                "praefix fmk_anna <- &#6e7a82[&#edf1f3Wanderer&#6e7a82] ",
                "farbe fmk_anna <- gold", "eintrag fmk_anna <- Anna"), brett.mitschrift());
    }

    @Test
    @DisplayName("4 - wer ablegt, wird einmal zurueckgesetzt und danach nicht mehr")
    void ablegenSetztEinmalZurueck() {
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");
        stand.erneuere(anna.spieler());
        anna.vergessen();

        ablage.echte().legeAb(anna.kennung(), Kosmetikart.TITEL, "titel-wanderer");
        stand.erneuere(anna.spieler());
        stand.erneuere(anna.spieler());

        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
        // Nur die Tabliste: Den Anzeigenamen hat bei einem Titel ohne Namensfarbe nie
        // jemand von uns gesetzt [R2, K5-G3].
        assertEquals(List.of("playerListName <- null"),
                anna.amNamen(), "genau EIN Zuruecksetzen");
        assertEquals(List.of(), brett.teamnamen());
    }

    @Test
    @DisplayName("5 - nach dem Neuladen: ein abgeschalteter Ort und ein verschwundener Posten")
    void neuladenSetztZurueck() {
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");
        da.put(anna.kennung(), anna.spieler());
        stand.alleErneuern();
        anna.vergessen();

        werte[0] = new Kosmetikwerte(Kosmetikwerte.VORGABE.posten(),
                new Kosmetikwerte.Anzeige(true, false, false), Kosmetikwerte.VORGABE.spur(),
                Kosmetikwerte.VORGABE.feuerwerk(), Kosmetikwerte.VORGABE.karte());
        assertEquals(1, stand.alleErneuern(), "einer traegt etwas");
        assertEquals(List.of("playerListName <- null"), anna.amNamen(),
                "die abgeschaltete Tabliste - den Anzeigenamen setzt ein Titel nie");
        assertEquals(List.of(), brett.teamnamen(), "kopf: false loest das Team auf");

        // Der Posten verschwindet aus der Datei: unsichtbar, und der Stand vergisst ihn.
        // Am Namen ist nichts mehr von uns - also wird auch nichts mehr angefasst.
        anna.vergessen();
        werte[0] = Kosmetikwerte.VORGABE.mitPosten(List.of());
        assertEquals(0, stand.alleErneuern());
        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
        assertEquals(List.of(), anna.amNamen());
        assertEquals(List.of(Kosmetikart.TITEL), List.copyOf(
                ablage.echte().auswahl(anna.kennung()).keySet()),
                "angelegt bleibt er - nur zu sehen ist er nicht");
    }

    @Test
    @DisplayName("6 - ein Lesefehler laesst stehen, was zu sehen war, und nennt den Typ")
    void lesefehlerLaesstStehen() {
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");
        stand.erneuere(anna.spieler());
        Kosmetikstand.Schnappschuss vorher = bild(anna);
        anna.vergessen();

        ablage.wirft(Kosmetikattrappe.Methode.AUSWAHL,
                new NullPointerException("auswahl ohne Zeile"));
        stand.erneuere(anna.spieler());

        assertEquals(vorher, bild(anna), "der alte Stand bleibt");
        assertEquals(List.of(), anna.amNamen(), "nichts zurueckgesetzt");
        assertTrue(protokolliert.stream().anyMatch(satz -> satz.getLevel() == Level.WARNING
                        && satz.getMessage().contains("NullPointerException")
                        && satz.getMessage().contains("Anna")),
                "ein Programmfehler sieht sonst aus wie eine schweigende Datenbank");
    }

    @Test
    @DisplayName("6b - wirft das Scoreboard, gilt der Schmuck im Chat trotzdem, mit Typname")
    void scoreboardWirft() {
        // Ein Beitritt, bei dem das Setzen am Namen wirft, darf weder den Beitritt
        // abbrechen noch den Chat ohne Schmuck lassen: Der Schnappschuss steht schon.
        Brettprobe kaputt = new Brettprobe().gestoert();
        Kosmetikstand mitKaputtem = new Kosmetikstand(ablage, () -> werte[0],
                Sprachprobe.spracheAusDemJar(),
                new Namensschild(kaputt::brett, NamensschildTest.faenger(protokolliert)),
                da::get, da::values, NamensschildTest.faenger(protokolliert));
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");

        mitKaputtem.erneuere(anna.spieler());

        assertTrue(mitKaputtem.bild(anna.kennung()).isPresent(), "der Chat zeigt ihn");
        assertTrue(protokolliert.stream().anyMatch(satz -> satz.getLevel() == Level.WARNING
                        && satz.getMessage().contains("IllegalStateException")
                        && satz.getMessage().contains("Anna")),
                "bekommen: " + protokolliert.stream().map(LogRecord::getMessage).toList());
    }

    @Test
    @DisplayName("7 - ein Abwesender wird nur vergessen, und wer geht, wird zurueckgesetzt")
    void abwesendUndVerlassen() {
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");
        stand.erneuere(anna.spieler());
        anna.vergessen();

        // Nach einem Kauf ueber den Kosmetikwandel, aber er ist nicht mehr da.
        stand.erneuere(anna.kennung());
        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
        assertEquals(List.of(), anna.amNamen());

        // Wieder da, und dann geht er.
        stand.erneuere(anna.spieler());
        anna.vergessen();
        new Kosmetikwache(stand).beimVerlassen(new PlayerQuitEvent(anna.spieler(),
                Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
        assertEquals(List.of("playerListName <- null"), anna.amNamen());
        assertEquals(List.of(), brett.teamnamen(), "das Team geht mit ihm");
    }

    @Test
    @DisplayName("7b - Abmelden und Neuladen lassen einen FREMDEN Namen stehen, unseren nicht")
    void fremderNameBleibtBeimAbmeldenUndNeuladen() {
        // [R2, K5-G3] Ein Nick-Plugin setzt Anzeige- und Tablistennamen NACH uns (etwa auf
        // MONITOR eines spaeteren Ereignisses). Bis R2 setzte jedes Abmelden und jedes
        // Neuladen, das den Schmuck abnahm, beide auf null - und nahm dem Nick-Plugin
        // seinen Wert. Beide Wege, je mit der Gegenrichtung (Bert: noch unser Wert).
        Component nick = Component.text("Nick");
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(1602));
        for (Spielerprobe wer : List.of(anna, bert)) {
            traegt(wer, Kosmetikart.TITEL, "titel-wanderer");
            traegt(wer, Kosmetikart.NAMENSFARBE, "namensfarbe-gold");
            da.put(wer.kennung(), wer.spieler());
        }
        stand.alleErneuern();
        anna.spieler().displayName(nick);
        anna.spieler().playerListName(nick);
        anna.vergessen();
        bert.vergessen();

        // 1. NEULADEN: Die Posten verschwinden aus der Datei.
        werte[0] = Kosmetikwerte.VORGABE.mitPosten(List.of());
        stand.alleErneuern();
        assertEquals(List.of(), anna.amNamen(), "der fremde Name bleibt");
        assertEquals(nick, anna.anzeigename());
        assertEquals(nick, anna.tablistenname());
        assertEquals(List.of("displayName <- null", "playerListName <- null"),
                bert.amNamen(), "unser Wert wird zurueckgesetzt");

        // 2. ABMELDEN: Die Posten sind wieder da, das Nick-Plugin setzt erneut.
        werte[0] = Kosmetikwerte.VORGABE;
        stand.alleErneuern();
        anna.spieler().displayName(nick);
        anna.spieler().playerListName(nick);
        anna.vergessen();
        bert.vergessen();
        Kosmetikwache wache = new Kosmetikwache(stand);
        for (Spielerprobe wer : List.of(anna, bert)) {
            wache.beimVerlassen(new PlayerQuitEvent(wer.spieler(), Component.empty(),
                    PlayerQuitEvent.QuitReason.DISCONNECTED));
        }
        assertEquals(List.of(), anna.amNamen(), "der fremde Name bleibt");
        assertEquals(nick, anna.anzeigename());
        assertEquals(List.of("displayName <- null", "playerListName <- null"),
                bert.amNamen(), "unser Wert wird zurueckgesetzt");
    }

    @Test
    @DisplayName("8 - der Beitritt liest und setzt, ueber die Wache")
    void beitrittUeberDieWache() {
        traegt(anna, Kosmetikart.NAMENSFARBE, "namensfarbe-aqua");

        new Kosmetikwache(stand).beimBeitritt(new PlayerJoinEvent(anna.spieler(),
                Component.empty()));

        assertEquals(Optional.of("aqua"), bild(anna).kopffarbe());
        assertEquals(List.of("fmk_anna"), brett.teamnamen());
    }

    @Test
    @DisplayName("9 - beim Abschalten: jeder Geschmueckte zurueck, jedes unserer Teams weg")
    void beendeRaeumtAlles() {
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(1602));
        Spielerprobe cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1603));
        traegt(anna, Kosmetikart.TITEL, "titel-wanderer");
        // Cara traegt nur eine Chatfarbe: Sie hat einen Schnappschuss, aber nichts am
        // Namen - beim Abschalten gibt es bei ihr nichts zurueckzusetzen.
        traegt(cara, Kosmetikart.CHATFARBE, "chatfarbe-gold");
        da.put(anna.kennung(), anna.spieler());
        da.put(bert.kennung(), bert.spieler());
        da.put(cara.kennung(), cara.spieler());
        assertEquals(2, stand.alleErneuern(), "Anna und Cara tragen etwas");
        brett.mitTeam("fmk_rest").mitTeam("rot", "Cara");
        anna.vergessen();

        assertEquals(1, stand.beende(), "fmk_anna ist schon mit Anna gegangen - der Rest"
                + " eines Absturzes bleibt fuer das Fegen");

        // Nur die Tabliste: Ein Titel ohne Namensfarbe setzt keinen Anzeigenamen, also
        // wird auch keiner zurueckgesetzt [R2, K5-G3].
        assertEquals(List.of("playerListName <- null"), anna.amNamen());
        assertEquals(List.of(), bert.amNamen(), "wer nichts trug, wird nicht angefasst");
        assertEquals(List.of(), cara.amNamen(), "wer nur eine Chatfarbe trug, auch nicht");
        assertEquals(List.of("rot"), brett.teamnamen());
        assertEquals(List.of("Cara"), brett.eintraege("rot"));
        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
        assertEquals(Optional.empty(), stand.bild(cara.kennung()), "vergessen ist jeder");
    }

    @Test
    @DisplayName("10 - der Bericht nennt einen verschwundenen Posten und eine geaenderte Art")
    void verwaisteZeilen() {
        Map<Kosmetikart, Map<String, Integer>> angelegt = new EnumMap<>(Kosmetikart.class);
        angelegt.put(Kosmetikart.TITEL, new TreeMap<>(Map.of("glanz", 1, "titel-ritter", 2,
                "titel-wanderer", 5)));
        angelegt.put(Kosmetikart.NAMENSFARBE, Map.of("namensfarbe-gold", 3));
        Kosmetikwerte heute = Kosmetikwerte.VORGABE.mitPosten(List.of(
                Kosmetikwerte.VORGABE.posten("titel-wanderer").orElseThrow(),
                Kosmetikwerte.VORGABE.posten("namensfarbe-gold").orElseThrow(),
                new Kosmetikposten("glanz", Kosmetikart.NAMENSFARBE, 4L, Map.of(),
                        new Kosmetikposten.Namensfarbe("gold"))));

        assertEquals(List.of(
                "Kosmetik: glanz ist bei 1 als titel angelegt, die Datei fuehrt ihn jetzt"
                        + " als namensfarbe. Er ist unsichtbar und laesst sich unter der"
                        + " neuen Art nicht anlegen - stell die alte Art wieder ein und lege"
                        + " fuer die neue einen neuen Schluessel an.",
                "Kosmetik: titel-ritter (titel) ist bei 2 angelegt, die Datei kennt ihn"
                        + " nicht mehr. Er bleibt gekauft und angelegt, ist aber unsichtbar,"
                        + " bis er wieder unter muenzhaus.kosmetik.posten steht."),
                Kosmetikstand.verwaisteZeilen(angelegt, heute));

        // DIE GEGENRICHTUNG: Was die Datei so kennt, wie es angelegt ist, nennt er nicht.
        assertEquals(List.of(), Kosmetikstand.verwaisteZeilen(Map.of(Kosmetikart.TITEL,
                Map.of("titel-wanderer", 5)), heute));
        assertEquals(List.of(), Kosmetikstand.verwaisteZeilen(Map.of(), heute));
    }

    @Test
    @DisplayName("11 - Laufspur und Feuerwerk stehen im Schnappschuss, am Namen bleibt alles")
    void spurUndFeuerwerkImSchnappschuss() {
        // [K6] Die Spurwache fragt bei jedem Schritt, die Feuerwerkswache beim Zuenden -
        // und beide NUR diesen Schnappschuss. Die Erwartung steht als Literal da: Ein
        // Schnappschuss, der die Spur als Feuerwerk truege, faellt nur so auf.
        traegt(anna, Kosmetikart.LAUFSPUR, "laufspur-glut");
        traegt(anna, Kosmetikart.FEUERWERK, "feuerwerk-goldstern");

        stand.erneuere(anna.spieler());

        Kosmetikstand.Schnappschuss bild = bild(anna);
        assertEquals(Optional.of(new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a"))),
                bild.laufspur());
        assertEquals(Optional.of(new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"),
                List.of("#ffffff"), true, false)), bild.beitrittsfeuerwerk());
        assertFalse(bild.amNamen(), "eine Spur steht nicht am Namen");
        assertFalse(bild.imChat(), "und nicht im Chat");
        assertEquals(List.of(), anna.amNamen(), "kein Anzeigename, keine Tabliste");
        assertEquals(List.of(), brett.mitschrift(), "kein Team");

        // DIE GEGENRICHTUNG: Wer beides ablegt, hat keinen Schnappschuss mehr - die Wachen
        // finden dann nichts zu zeichnen.
        ablage.echte().legeAb(anna.kennung(), Kosmetikart.LAUFSPUR, "laufspur-glut");
        ablage.echte().legeAb(anna.kennung(), Kosmetikart.FEUERWERK, "feuerwerk-goldstern");
        stand.erneuere(anna.spieler());
        assertEquals(Optional.empty(), stand.bild(anna.kennung()));
    }
}
