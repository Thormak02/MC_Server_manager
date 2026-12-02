package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Naht zu Bukkit fuer die Anzeige am Namen - was am Spieler und auf dem Scoreboard
 * ankommt.
 *
 * <p>Gelesen wird die MITSCHRIFT von Spieler und Brett, nicht nur der Zustand danach: Ein
 * Zuruecksetzen auf null und ein Team, das angelegt und gleich wieder aufgeloest wird,
 * sehen am Ende aus wie "nichts geschehen" - fuer einen Spieler mit einem fremden Team
 * aber nicht.
 */
@DisplayName("Das Namensschild")
class NamensschildTest {

    private static final Kosmetikwerte.Anzeige ALLES = new Kosmetikwerte.Anzeige(true, true,
            true);

    private final Brettprobe brett = new Brettprobe();
    private final List<LogRecord> protokolliert = new ArrayList<>();
    private final Namensschild schild = new Namensschild(brett::brett,
            faenger(protokolliert));
    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1501));

    static Logger faenger(List<LogRecord> hinein) {
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.setLevel(Level.ALL);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                hinein.add(satz);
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

    /** Ein Schnappschuss mit erkennbaren Teilen - Farbe nur, wenn eine genannt ist. */
    private static Kosmetikstand.Schnappschuss bild(boolean mitTitel, String namensfarbe) {
        Component titel = mitTitel ? Component.text("[Wanderer] ") : Component.empty();
        Optional<Style> stil = Optional.ofNullable(namensfarbe).map(Farbtafel::farbstil);
        Component name = Component.text("Anna").style(stil.orElse(Style.empty()));
        return new Kosmetikstand.Schnappschuss(titel, name, Optional.empty(),
                stil.map(s -> Component.text("Anna").style(s)),
                Optional.of(titel.append(name)), Optional.of(titel),
                Optional.ofNullable(namensfarbe), Optional.empty(), Optional.empty());
    }

    @Test
    @DisplayName("1 - Titel und Namensfarbe: Anzeigename nur mit Farbe, Tabliste, Team")
    void titelUndFarbe() {
        schild.zeige(anna.spieler(), bild(true, "gold"), ALLES);

        assertEquals(List.of("displayName <- &6Anna", "playerListName <- [Wanderer] &6Anna"),
                anna.amNamen(), "der Anzeigename traegt KEINEN Titel - sonst stuende er"
                        + " in Todes- und Beitrittszeilen doppelt");
        assertEquals(List.of("neu fmk_anna", "praefix fmk_anna <- [Wanderer] ",
                "farbe fmk_anna <- gold", "eintrag fmk_anna <- Anna"), brett.mitschrift());
        assertEquals(List.of("Anna"), brett.eintraege("fmk_anna"));
        assertEquals(NamedTextColor.GOLD, brett.farbe("fmk_anna"));
    }

    @Test
    @DisplayName("2 - nur ein Titel: der Anzeigename bleibt unberuehrt, ein Team ohne Farbe")
    void nurTitel() {
        schild.zeige(anna.spieler(), bild(true, null), ALLES);

        // [R2, K5-G3] KEIN "displayName <- null": Ohne Namensfarbe gibt es keinen
        // Anzeigenamen von uns - und was dort steht, hat ein anderes Plugin gesetzt oder
        // niemand.
        assertEquals(List.of("playerListName <- [Wanderer] Anna"), anna.amNamen());
        assertEquals(List.of("neu fmk_anna", "praefix fmk_anna <- [Wanderer] ",
                "farbe fmk_anna <- null", "eintrag fmk_anna <- Anna"), brett.mitschrift());
        // Ein zweites Zeigen legt kein zweites Team an und traegt ihn nicht zweimal ein.
        schild.zeige(anna.spieler(), bild(true, "aqua"), ALLES);
        assertEquals(List.of("neu fmk_anna", "praefix fmk_anna <- [Wanderer] ",
                "farbe fmk_anna <- null", "eintrag fmk_anna <- Anna",
                "praefix fmk_anna <- [Wanderer] ", "farbe fmk_anna <- aqua"),
                brett.mitschrift());
    }

    @Test
    @DisplayName("3 - ein abgeschalteter Ort wird zurueckgesetzt, der andere bleibt")
    void abgeschalteterOrt() {
        schild.zeige(anna.spieler(), bild(true, "gold"), ALLES);
        anna.vergessen();

        schild.zeige(anna.spieler(), bild(true, "gold"),
                new Kosmetikwerte.Anzeige(true, false, true));
        assertEquals(List.of("displayName <- &6Anna", "playerListName <- null"),
                anna.amNamen(), "tabliste: false setzt die Tabliste zurueck");
        assertEquals(List.of("fmk_anna"), brett.teamnamen(), "der Kopf bleibt");

        schild.zeige(anna.spieler(), bild(true, "gold"),
                new Kosmetikwerte.Anzeige(true, true, false));
        assertEquals(List.of(), brett.teamnamen(), "kopf: false loest das Team auf");
        assertEquals("weg fmk_anna", brett.mitschrift().get(brett.mitschrift().size() - 1));
        assertNull(brett.praefix("fmk_anna"));
    }

    @Test
    @DisplayName("4 - ein fremdes Team wird nicht angefasst, eines mit unserem Muster schon")
    void fremdesTeam() {
        brett.mitTeam("rot", "Anna");

        schild.zeige(anna.spieler(), bild(true, "gold"), ALLES);

        assertEquals(List.of("rot"), brett.teamnamen(), "kein eigenes Team daneben");
        assertEquals(List.of("Anna"), brett.eintraege("rot"), "nicht umgehaengt");
        assertEquals(List.of(), brett.mitschrift());
        assertTrue(protokolliert.stream().anyMatch(satz -> satz.getLevel() == Level.FINE
                        && satz.getMessage().contains("Anna")
                        && satz.getMessage().contains("rot")),
                "die FINE-Zeile fehlt");

        // DIE GEGENRICHTUNG: Ein Rest unseres eigenen Musters (etwa nach einem Absturz)
        // ist kein fremdes Team - der Spieler wird in sein eigenes eingetragen.
        Brettprobe rest = new Brettprobe().mitTeam("fmk_alt", "Anna");
        new Namensschild(rest::brett, faenger(new ArrayList<>()))
                .zeige(anna.spieler(), bild(true, "gold"), ALLES);
        assertEquals(List.of("Anna"), rest.eintraege("fmk_anna"));
        assertEquals(List.of(), rest.eintraege("fmk_alt"));
    }

    @Test
    @DisplayName("5 - ein Name, der nicht ins Muster passt, bekommt kein Team")
    void nameAusserhalbDesMusters() {
        assertEquals(Optional.of("fmk_anna"), Namensschild.teamname("Anna"));
        assertEquals(Optional.of("fmk_a_b1234567890123"),
                Namensschild.teamname("A_b1234567890123"), "16 Zeichen gehen");
        assertEquals(Optional.empty(), Namensschild.teamname("A_b12345678901234"),
                "17 Zeichen nicht");
        assertEquals(Optional.empty(), Namensschild.teamname("Ab"), "2 Zeichen nicht");
        assertEquals(Optional.empty(), Namensschild.teamname(".Bedrock"));
        assertEquals(Optional.empty(), Namensschild.teamname(null));

        Spielerprobe punkt = new Spielerprobe(".Bedrock", Spielerprobe.kennungAus(1502));
        schild.zeige(punkt.spieler(), bild(true, null), ALLES);

        assertEquals(List.of(), brett.mitschrift(), "ein Team, das das Fegen nicht"
                + " erkennt, bliebe nach einem Absturz in der scoreboard.dat");
        assertTrue(protokolliert.stream().anyMatch(satz -> satz.getLevel() == Level.FINE
                && satz.getMessage().contains(".Bedrock")));
    }

    @Test
    @DisplayName("6 - raeume nimmt alles zurueck")
    void raeumeNimmtAllesZurueck() {
        schild.zeige(anna.spieler(), bild(true, "gold"), ALLES);
        anna.vergessen();

        schild.raeume(anna.spieler());

        assertEquals(List.of("displayName <- null", "playerListName <- null"),
                anna.amNamen());
        assertEquals(List.of(), brett.teamnamen());
        assertNull(anna.anzeigename());
        assertNull(anna.tablistenname());
    }

    @Test
    @DisplayName("6b - zurueckgesetzt wird nur, was WIR gesetzt haben - ein fremder Name bleibt")
    void fremderWertBleibt() {
        // [R2, K5-G3] Ein Nick- oder Tablisten-Plugin setzt seinen Wert, NACHDEM wir
        // unseren gesetzt haben. Ein abgeschalteter Ort, ein abgelegter Titel und das
        // Verlassen setzten bis R2 auf null - und nahmen dem anderen Plugin seinen Wert.
        // Je Ort beide Richtungen: der fremde Wert bleibt, unserer wird zurueckgesetzt.
        Component nick = Component.text("Nick");
        Component liste = Component.text("[Admin] Nick");

        // 1. Ein abgeschalteter Ort (tabliste: false) und ein Bild ohne Namensfarbe.
        schild.zeige(anna.spieler(), bild(true, "gold"), ALLES);
        anna.spieler().displayName(nick);
        anna.spieler().playerListName(liste);
        anna.vergessen();
        schild.zeige(anna.spieler(), bild(true, null),
                new Kosmetikwerte.Anzeige(true, false, true));
        assertEquals(List.of(), anna.amNamen(), "beide Orte tragen einen fremden Wert");
        assertEquals(nick, anna.anzeigename());
        assertEquals(liste, anna.tablistenname());

        // 2. raeume - beim Verlassen, beim Ablegen und beim Abschalten.
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(1503));
        schild.zeige(bert.spieler(), bild(true, "gold"), ALLES);
        bert.spieler().displayName(nick);
        bert.vergessen();
        schild.raeume(bert.spieler());
        assertEquals(List.of("playerListName <- null"), bert.amNamen(),
                "die Tabliste war noch unsere, der Anzeigename nicht mehr");
        assertEquals(nick, bert.anzeigename());

        // 3. Die Gegenrichtung: Steht noch unser Wert da, wird er zurueckgesetzt - an
        // beiden Orten. Ohne sie waere diese Probe auch gruen, wenn nie zurueckgesetzt wuerde.
        Spielerprobe cara = new Spielerprobe("Cara", Spielerprobe.kennungAus(1504));
        schild.zeige(cara.spieler(), bild(true, "gold"), ALLES);
        cara.vergessen();
        schild.zeige(cara.spieler(), bild(true, null),
                new Kosmetikwerte.Anzeige(true, false, true));
        assertEquals(List.of("displayName <- null", "playerListName <- null"),
                cara.amNamen());
        // Und danach ist nichts mehr unseres: Ein zweites Zuruecksetzen fasst nichts an.
        cara.vergessen();
        schild.raeume(cara.spieler());
        assertEquals(List.of(), cara.amNamen());
    }

    @Test
    @DisplayName("7 - gefegt wird genau unser Muster und nichts Aehnliches")
    void fegenNurUnserMuster() {
        brett.mitTeam("fmk_anna", "Anna")
                .mitTeam("fmk_bert_77", "Bert_77")
                .mitTeam("rot", "Cara")
                .mitTeam("fmkx_anna")
                .mitTeam("FMK_dora")
                .mitTeam("fmk_ab")
                .mitTeam("fmk_a_b12345678901234")
                .mitTeam("xfmk_emil")
                .mitTeam("fmk_Emil");

        assertEquals(2, schild.fegeReste());

        assertEquals(List.of("rot", "fmkx_anna", "FMK_dora", "fmk_ab",
                "fmk_a_b12345678901234", "xfmk_emil", "fmk_Emil"), brett.teamnamen());
        assertEquals(List.of("weg fmk_anna", "weg fmk_bert_77"), brett.mitschrift());
    }

    @Test
    @DisplayName("8 - beide Dateien warnen: tabliste: false macht die Liste nur mit kopf: false frei - solange der Kopf ein Team ist")
    void tablisteNurMitKopfFrei() throws Exception {
        // [R2, K5-G2] HALB IN KRAFT, in BEIDEN Richtungen: Der Titel ueber dem Kopf steht
        // als Praefix eines Teams, und ohne eigenen Listennamen formatiert der Client den
        // Eintrag der Tabliste ueber dieses Team - Titel und Farbe stehen dort also weiter,
        // obwohl tabliste: false gilt. Solange das Namensschild den Kopf ueber ein Team
        // setzt, muessen config.yml und sprache-vorlage.yml das sagen; setzt es ihn nicht
        // mehr so, muss der Satz heraus, sonst warnt die Datei vor etwas, das es nicht
        // mehr gibt.
        String config = ausDemJar("/config.yml");
        int anfang = config.indexOf("    # WO TITEL UND NAMENSFARBE ERSCHEINEN");
        int ende = config.indexOf("    anzeige:", anfang);
        assertTrue(anfang >= 0 && ende > anfang, "der Kopf von muenzhaus.kosmetik.anzeige"
                + " ist nicht zu finden - dann prueft diese Probe nichts");
        String konfig = String.join(" ", config.substring(anfang, ende).replace("#", " ")
                .split("\\s+"));
        String vorlage = ausDemJar("/sprache-vorlage.yml");
        int vAnfang = vorlage.indexOf("  # DIE ANZEIGE AM NAMEN");
        int vEnde = vorlage.indexOf("  anzeige:", vAnfang);
        assertTrue(vAnfang >= 0 && vEnde > vAnfang, "der Kopf von kosmetik.anzeige in der"
                + " Sprachvorlage ist nicht zu finden - dann prueft diese Probe nichts");
        String sprache = String.join(" ", vorlage.substring(vAnfang, vEnde).replace("#", " ")
                .split("\\s+"));

        boolean konfigWarnt = konfig.contains("FALSE ALLEIN MACHT DIE LISTE NICHT FREI")
                && konfig.contains("tabliste UND kopf auf false");
        boolean spracheWarnt = sprache.contains("tabliste: false macht die Liste NUR ZUSAMMEN"
                + " MIT kopf: false frei");
        int team = Quellen.zaehle(Quellen.text(Quellen.ordner().resolve("Namensschild.java")),
                "team.prefix(");
        if (team > 0) {
            assertTrue(konfigWarnt, "Der Kopf steht als Team-Praefix - die config.yml muss bei"
                    + " tabliste sagen, dass es nur mit kopf: false frei wird: " + konfig);
            assertTrue(spracheWarnt, "dasselbe in der Sprachvorlage: " + sprache);
        } else {
            assertFalse(konfigWarnt || spracheWarnt, "Der Kopf ist kein Team mehr - der Satz"
                    + " ueber tabliste und kopf muss aus beiden Dateien heraus");
        }
    }

    @Test
    @DisplayName("8b - die config.yml sagt, wo ein fremder Nick dem Spielernamen weicht: Chatzeile, Tabliste, mit Namensfarbe der Anzeigename und nach dem Ablegen; und was das Team ueber dem Kopf tut - solange der Code es so baut")
    void namensfarbeErsetztFremdenNick() throws Exception {
        // [R3, R2-Fund 2] Bis R3 versprach die Datei ohne Einschraenkung, einen Namen, den
        // ein anderes Plugin gesetzt hat, lasse dieses Plugin stehen. Mit angelegter
        // Namensfarbe stimmt das nicht: Beim Beitritt, Neuladen und Kauf setzt das
        // Namensschild den Anzeigenamen selbst, und ein Nick ist weg.
        //
        // [R4, Gutachten R3 Fund 1] Und nicht nur dort: Die Chatwache baut ihre Zeile mit
        // dem Spielernamen (bild.name() ist Component.text(spieler.getName())), schon mit
        // einem Titel oder einer Chatfarbe; die Tabliste steht mit Titel oder Namensfarbe
        // auf "{titel}{name}" mit demselben Namen. R3 schrieb "nur wer keine Namensfarbe
        // traegt, behaelt einen fremden Nick" - mit Titel oder Chatfarbe war er trotzdem
        // weg. HALB IN KRAFT in beiden Richtungen, je Ort: Solange der Code dort den
        // Spielernamen einsetzt, muss die Datei es sagen - tut er es nicht mehr, muss der
        // Satz heraus.
        String config = ausDemJar("/config.yml");
        int anfang = config.indexOf("    # WO TITEL UND NAMENSFARBE ERSCHEINEN");
        int ende = config.indexOf("    anzeige:", anfang);
        assertTrue(anfang >= 0 && ende > anfang, "der Kopf von muenzhaus.kosmetik.anzeige"
                + " ist nicht zu finden - dann prueft diese Probe nichts");
        String konfig = String.join(" ", config.substring(anfang, ende).replace("#", " ")
                .split("\\s+"));
        assertFalse(konfig.contains("einen Namen, den ein anderes Plugin inzwischen gesetzt"
                + " hat, laesst es stehen"), "das alte, uneingeschraenkte Versprechen: "
                + konfig);
        assertFalse(konfig.contains("Nur wer keine Namensfarbe traegt, behaelt einen"
                + " fremden Nick"), "das Versprechen aus R3 - mit Titel oder Chatfarbe ist"
                + " der Nick in Chat und Tabliste trotzdem weg: " + konfig);

        String stand = String.join(" ", Quellen.text(Quellen.ordner()
                .resolve("Kosmetikstand.java")).split("\\s+"));
        boolean spielername = stand.contains("String spielername = spieler.getName();")
                && stand.contains("Component name = Component.text(spielername)");

        // 1. DIE CHATZEILE mit dem Namen aus dem Schnappschuss - nicht mit dem Anzeigenamen,
        // den der Renderer hereinreicht.
        String chat = String.join(" ", Quellen.text(Quellen.ordner()
                .resolve("Chatwache.java")).split("\\s+"));
        boolean chatMitSpielername = spielername && chat.contains("\"name\", bild.name(),");
        boolean chatSagt = konfig.contains("Mit Titel, Namens- oder Chatfarbe baut die"
                + " Chatzeile den Spielernamen ein und nicht den Nick - abschaltbar mit chat:"
                + " false.");
        assertEquals(chatMitSpielername, chatSagt, chatMitSpielername
                ? "Die Chatzeile setzt den Spielernamen ein - die config.yml muss es sagen: "
                        + konfig
                : "Die Chatzeile setzt den Spielernamen nicht mehr ein - der Satz muss heraus");

        // 2. DIE TABLISTE, "{titel}{name}" mit demselben Namen.
        boolean tablisteMitSpielername = spielername
                && stand.contains("sprache.zeileMitTeilen(KosmetikSatz.ANZEIGE_TABLISTE,"
                        + " Map.of(\"titel\", titel, \"name\", name))");
        boolean tablisteSagt = konfig.contains("Mit Titel oder Namensfarbe zeigt die Tabliste"
                + " den Spielernamen - abschaltbar mit tabliste: false.");
        assertEquals(tablisteMitSpielername, tablisteSagt, tablisteMitSpielername
                ? "Die Tabliste zeigt den Spielernamen - die config.yml muss es sagen: "
                        + konfig
                : "Die Tabliste zeigt den Spielernamen nicht mehr - der Satz muss heraus");

        // 3. DER ANZEIGENAME, nur mit Namensfarbe, ohne Schalter.
        String schild = String.join(" ", Quellen.text(Quellen.ordner()
                .resolve("Namensschild.java")).split("\\s+"));
        boolean setztAnzeigenamen = schild.contains("setze(spieler, bild.anzeigename(),"
                + " unsereAnzeigenamen, spieler::displayName, spieler::displayName);");
        boolean warnt = konfig.contains("EINE ANGELEGTE NAMENSFARBE SETZT ZUSAETZLICH DEN"
                        + " ANZEIGENAMEN SELBST")
                && konfig.contains("und ersetzt damit den Nick auch dort; dafuer gibt es"
                        + " keinen Schalter.");
        if (setztAnzeigenamen) {
            assertTrue(warnt, "Das Namensschild setzt den Anzeigenamen mit der Namensfarbe -"
                    + " die config.yml muss sagen, dass das einen fremden Nick ersetzt: "
                    + konfig);
        } else {
            assertFalse(warnt, "Das Namensschild setzt den Anzeigenamen nicht mehr - der"
                    + " Satz ueber den Nick muss heraus");
        }

        // [R5, Gutachten R4] 4. DER KOPF: Das Team setzt den Titel als Praefix UND faerbt
        // den Namen in der Namensfarbe (Teamfarbe). R4 schrieb "nur Titel und Farbe vor den
        // Namen" - die Farbe steht aber nicht davor, sie faerbt den Namen selbst.
        assertFalse(konfig.contains("Ueber dem Kopf setzt das Team nur Titel und Farbe vor"
                + " den Namen"), "der R4-Satz - das Team faerbt den Namen: " + konfig);
        boolean kopfFaerbt = schild.contains("team.prefix(bild.kopf().get());")
                && schild.contains("team.color(bild.kopffarbe().map(Farbtafel::teamfarbe)"
                        + ".orElse(null));");
        boolean kopfSagt = konfig.contains("Ueber dem Kopf setzt das Team den Titel vor den"
                + " Namen und faerbt den Namen in der Namensfarbe; den Namen selbst tauscht es"
                + " nicht aus.");
        assertEquals(kopfFaerbt, kopfSagt, kopfFaerbt
                ? "Das Team setzt den Titel davor und faerbt den Namen - die config.yml muss"
                        + " es sagen: " + konfig
                : "Das Team tut ueber dem Kopf etwas anderes - der Satz muss heraus");

        // [R5, Gutachten R4 Fund 4] 5. NACH DEM ABLEGEN: Frei gemacht wird ein Ort mit null,
        // also auf den Spielernamen und nicht auf den Nick von vorher. R4 versprach
        // ohne Einschraenkung "behaelt seinen Nick an jedem Ort".
        assertFalse(konfig.contains("behaelt seinen Nick an jedem Ort: Zurueckgesetzt wird"
                + " nur, was dieses Plugin selbst gesetzt hat."), "der R4-Satz ohne die Luecke"
                + " nach dem Ablegen: " + konfig);
        boolean aufSpielername = schild.contains("setzen.accept(null);")
                && setztAnzeigenamen
                && schild.contains("unsereTablisten, spieler::playerListName,"
                        + " spieler::playerListName);");
        boolean ablegenSagt = konfig.contains("Zurueckgesetzt wird nur, was dieses Plugin"
                + " selbst gesetzt hat, und zwar auf den Spielernamen. Nach dem Ablegen der"
                + " Namensfarbe steht darum im Anzeigenamen, nach dem Ablegen von Titel und"
                + " Namensfarbe oder nach tabliste: false und /freimarken neuladen in der"
                + " Tabliste der Spielername, bis das andere Plugin den Nick neu setzt - meist"
                + " erst beim naechsten Beitritt.");
        assertEquals(aufSpielername, ablegenSagt, aufSpielername
                ? "Abgelegtes wird auf den Spielernamen zurueckgesetzt - die config.yml muss"
                        + " die Luecke bis zum naechsten Nick sagen: " + konfig
                : "Das Namensschild setzt nicht mehr auf den Spielernamen zurueck - der Satz"
                        + " muss heraus");
    }

    private String ausDemJar(String name) throws java.io.IOException {
        try (var strom = getClass().getResourceAsStream(name)) {
            assertNotNull(strom, name + " liegt nicht im Klassenpfad");
            return new String(strom.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }
}
