package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was jede Ablage der Kosmetik einhalten muss - im Speicher wie in MariaDB.
 *
 * <p>Gleiche Bauart wie {@link FreischaltVertrag}. Hier stehen die sechs Zusagen aus dem
 * Klassenkopf von {@link Kosmetikablage}, jede in beide Richtungen: was die Regel
 * abweist, UND was sie durchlaesst. Eine Probe, die nur das Abweisen prueft, waere auch
 * gruen, wenn die Ablage gar nichts mehr tut.
 *
 * <p><b>In MariaDB pruefen diese Faelle die Tabellen selbst</b> - Primaerschluessel,
 * Fremdschluessel und {@code ON DELETE CASCADE}. Im Arbeitsspeicher pruefen sie die
 * Nachbildung von Hand. Laeuft eine Fassung von der anderen weg, wird sie hier rot.
 *
 * <p>Jeder Zustand, den eine Zusage braucht, laesst sich ueber den Vertrag selbst
 * herstellen - ein abstrakter Haken je Umsetzung ist darum nicht noetig.
 */
public abstract class KosmetikVertrag {

    /** Ein fester Zeitpunkt - eine Ablage hat keine eigene Uhr. */
    protected static final Instant MITTAGS = Instant.parse("2026-12-01T12:00:00Z");

    /** Eine Stunde spaeter - wann ein zweiter Versuch kommt. */
    protected static final Instant SPAETER = MITTAGS.plusSeconds(3600L);

    /** Die Posten in der Form der Einstellungsdatei. */
    protected static final String BAUMEISTER = "titel-baumeister";

    protected static final String WANDERER = "titel-wanderer";

    protected static final String GOLD = "namensfarbe-gold";

    protected static final String HIMMEL = "chatfarbe-himmel";

    protected static final String KREUZ = "stadtbanner-kreuz";

    protected static final String FORST = "kartenfarbe-forst";

    /** Eine frische, leere Ablage. */
    protected abstract Kosmetikablage ablage();

    /** Ein Stueck, das der Traeger selbst bezahlt hat - Spielerkosmetik. */
    protected static Kosmetikstueck stueck(UUID traeger, Kosmetikart art, String posten,
                                           long preis) {
        return new Kosmetikstueck(traeger, art, posten, traeger, preis, MITTAGS);
    }

    @Test
    @DisplayName("Ohne Kauf ist nichts da - und das ist kein Fehler")
    void leerIstLeer() {
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertEquals(List.of(), ablage.besitz(anna));
        assertEquals(Map.of(), ablage.auswahl(anna));
        assertEquals(Map.of(), ablage.auswahlAller(EnumSet.allOf(Kosmetikart.class)));
        assertEquals(Map.of(), ablage.angelegtJePosten());
        assertFalse(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertFalse(ablage.legeAb(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertFalse(ablage.nimmZurueck(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertEquals(0, ablage.beendeStadt(anna));
    }

    @Test
    @DisplayName("Ein erworbenes Stueck steht im Besitz - mit Zahler, Preis und Zeitpunkt, aber nicht angelegt")
    void erworbenIstZuFinden() {
        Kosmetikablage ablage = ablage();
        UUID kasse = UUID.randomUUID();
        UUID anna = UUID.randomUUID();
        // Ein Stadtstueck: Traeger und Zahler sind VERSCHIEDEN, und beide muessen so
        // zurueckkommen, wie sie hineingingen.
        Kosmetikstueck banner = new Kosmetikstueck(kasse, Kosmetikart.STADTBANNER, KREUZ,
                anna, 5L, MITTAGS);

        assertTrue(ablage.erwirb(banner));

        assertEquals(List.of(banner), ablage.besitz(kasse));
        assertEquals(List.of(), ablage.besitz(anna), "der Zahler besitzt es nicht");
        assertEquals(Map.of(), ablage.auswahl(kasse), "gekauft ist noch nicht angelegt");
    }

    @Test
    @DisplayName("Derselbe Posten ein zweites Mal: false, und das erste Stueck bleibt mit seinem Preis")
    void zweitesErwerbenAendertNichts() {
        // DIE ERSTE ZUSAGE - der Riegel gegen den Doppelkauf. Der zweite Griff traegt
        // einen anderen Preis, einen anderen Zahler und eine andere Zeit; nichts davon
        // darf das erste Stueck ueberschreiben.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Kosmetikstueck erstes = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        assertTrue(ablage.erwirb(erstes));

        assertFalse(ablage.erwirb(new Kosmetikstueck(anna, Kosmetikart.TITEL, BAUMEISTER,
                UUID.randomUUID(), 5L, SPAETER)));

        assertEquals(List.of(erstes), ablage.besitz(anna));
    }

    @Test
    @DisplayName("Ein anderer Traeger mit demselben Posten kauft fuer sich - und laesst den ersten stehen")
    void andererTraegerIstEigenerKauf() {
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        Kosmetikstueck annas = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        Kosmetikstueck berts = stueck(bert, Kosmetikart.TITEL, BAUMEISTER, 4L);
        assertTrue(ablage.erwirb(annas));

        assertTrue(ablage.erwirb(berts), "Annas Kauf sperrt Bert nicht");

        assertEquals(List.of(annas), ablage.besitz(anna));
        assertEquals(List.of(berts), ablage.besitz(bert));
    }

    @Test
    @DisplayName("Derselbe Schluessel unter einer anderen Art ist ein eigenes Stueck")
    void andereArtIstEigenesStueck() {
        // Der Schluessel des Besitzes ist Traeger, Art UND Posten - wie der
        // Primaerschluessel der Tabelle. Aendert der Betreiber die Art eines Postens,
        // ist der alte Besitz nicht der neue.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Kosmetikstueck alsTitel = stueck(anna, Kosmetikart.TITEL, "glanz", 2L);
        Kosmetikstueck alsFarbe = stueck(anna, Kosmetikart.NAMENSFARBE, "glanz", 4L);
        assertTrue(ablage.erwirb(alsTitel));

        assertTrue(ablage.erwirb(alsFarbe));

        assertEquals(List.of(alsTitel, alsFarbe), ablage.besitz(anna));
    }

    @Test
    @DisplayName("Der Besitz kommt nach Art und Posten geordnet - nicht in der Reihenfolge des Kaufs")
    void besitzIstGeordnet() {
        // Gekauft in einer Reihenfolge, die weder die der Arten noch die der Woerter
        // ist. Die Arten zaehlen in der Folge der Aufzaehlung (Titel vor Namensfarbe vor
        // Chatfarbe) und nicht alphabetisch - alphabetisch kaeme die Chatfarbe zuerst.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Kosmetikstueck himmel = stueck(anna, Kosmetikart.CHATFARBE, HIMMEL, 3L);
        Kosmetikstueck wanderer = stueck(anna, Kosmetikart.TITEL, WANDERER, 2L);
        Kosmetikstueck baumeister = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        Kosmetikstueck gold = stueck(anna, Kosmetikart.NAMENSFARBE, GOLD, 4L);
        for (Kosmetikstueck s : List.of(himmel, wanderer, baumeister, gold)) {
            assertTrue(ablage.erwirb(s));
        }

        assertEquals(List.of(baumeister, wanderer, gold, himmel), ablage.besitz(anna));
    }

    @Test
    @DisplayName("Anlegen ohne Besitz: false, und die vorhandene Auswahl bleibt")
    void anlegenOhneBesitz() {
        // DIE ZWEITE ZUSAGE. Erst die Gegenrichtung: Was besessen wird, laesst sich
        // anlegen - sonst waere die Absage unten auch gruen, wenn waehle nie etwas
        // tut.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L)));
        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(anna));

        assertFalse(ablage.waehle(anna, Kosmetikart.TITEL, WANDERER),
                "den Wanderer besitzt Anna nicht");

        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(anna),
                "der Baumeister bleibt angelegt");
    }

    @Test
    @DisplayName("Anlegen unter einer Art, unter der der Posten nicht gekauft ist: false")
    void anlegenUnterFremderArt() {
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L)));

        assertFalse(ablage.waehle(anna, Kosmetikart.NAMENSFARBE, BAUMEISTER));
        assertEquals(Map.of(), ablage.auswahl(anna));

        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER),
                "unter der eigenen Art geht es");
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(anna));
    }

    @Test
    @DisplayName("Ein zweites Anlegen derselben Art ersetzt das erste - die anderen Arten bleiben")
    void zweitesAnlegenErsetzt() {
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L)));
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, WANDERER, 2L)));
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.NAMENSFARBE, GOLD, 4L)));
        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertTrue(ablage.waehle(anna, Kosmetikart.NAMENSFARBE, GOLD));

        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, WANDERER));

        assertEquals(Map.of(Kosmetikart.TITEL, WANDERER, Kosmetikart.NAMENSFARBE, GOLD),
                ablage.auswahl(anna));
        // Nochmal derselbe: Das ist kein Fehler, er ist und bleibt angelegt.
        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, WANDERER));
        assertEquals(Map.of(Kosmetikart.TITEL, WANDERER, Kosmetikart.NAMENSFARBE, GOLD),
                ablage.auswahl(anna));
    }

    @Test
    @DisplayName("Die Ruecknahme nimmt die Auswahl mit - und laesst den fremden Traeger stehen")
    void ruecknahmeNimmtAuswahlMit() {
        // DIE DRITTE ZUSAGE. Bert besitzt und traegt DENSELBEN Posten - eine Loeschung
        // ohne den Traeger in der Bedingung naehme ihm beides.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        Kosmetikstueck berts = stueck(bert, Kosmetikart.TITEL, BAUMEISTER, 3L);
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L)));
        assertTrue(ablage.erwirb(berts));
        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertTrue(ablage.waehle(bert, Kosmetikart.TITEL, BAUMEISTER));

        assertTrue(ablage.nimmZurueck(anna, Kosmetikart.TITEL, BAUMEISTER));

        assertEquals(List.of(), ablage.besitz(anna));
        assertEquals(Map.of(), ablage.auswahl(anna), "die Auswahl ist mitgegangen");
        assertEquals(List.of(berts), ablage.besitz(bert));
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(bert));
        assertFalse(ablage.nimmZurueck(anna, Kosmetikart.TITEL, BAUMEISTER),
                "was nicht mehr da ist, laesst sich nicht noch einmal zuruecknehmen");
    }

    @Test
    @DisplayName("Zurueckgenommen wird ein NICHT angelegter Posten: die Auswahl derselben Art bleibt")
    void ruecknahmeLaesstAnderenAngelegt() {
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Kosmetikstueck baumeister = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        assertTrue(ablage.erwirb(baumeister));
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, WANDERER, 2L)));
        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER));

        assertTrue(ablage.nimmZurueck(anna, Kosmetikart.TITEL, WANDERER));

        assertEquals(List.of(baumeister), ablage.besitz(anna));
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(anna),
                "der angelegte Baumeister war nicht gemeint");
    }

    @Test
    @DisplayName("Ablegen mit einem anderen als dem angelegten Posten: false, und nichts aendert sich")
    void ablegenNurGenauDiesen() {
        // DIE VIERTE ZUSAGE. Die Gegenrichtung steht am Ende: Der angelegte laesst sich
        // ablegen, und der Besitz bleibt dabei.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        Kosmetikstueck baumeister = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        Kosmetikstueck wanderer = stueck(anna, Kosmetikart.TITEL, WANDERER, 2L);
        Kosmetikstueck gold = stueck(anna, Kosmetikart.NAMENSFARBE, GOLD, 4L);
        for (Kosmetikstueck s : List.of(baumeister, wanderer, gold)) {
            assertTrue(ablage.erwirb(s));
        }
        assertTrue(ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertTrue(ablage.waehle(anna, Kosmetikart.NAMENSFARBE, GOLD));

        assertFalse(ablage.legeAb(anna, Kosmetikart.TITEL, WANDERER));
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER, Kosmetikart.NAMENSFARBE, GOLD),
                ablage.auswahl(anna));

        assertTrue(ablage.legeAb(anna, Kosmetikart.TITEL, BAUMEISTER));
        assertEquals(Map.of(Kosmetikart.NAMENSFARBE, GOLD), ablage.auswahl(anna),
                "abgelegt ist nur der Titel");
        assertEquals(List.of(baumeister, wanderer, gold), ablage.besitz(anna),
                "abgelegt ist nicht verloren");
        assertFalse(ablage.legeAb(anna, Kosmetikart.TITEL, BAUMEISTER),
                "ein zweites Ablegen findet nichts mehr");
    }

    @Test
    @DisplayName("Das Ende der Stadt raeumt ihre Stadtarten - Spielerarten desselben Traegers und andere Staedte bleiben")
    void endeDerStadtNurStadtarten() {
        // DIE FUENFTE ZUSAGE. Der Titel an der Kasse ist kuenstlich - eine Kasse traegt
        // keinen Titel -, aber genau darum zeigt er, dass die Ablage nach der ART raeumt
        // und nicht nach dem Traeger allein.
        Kosmetikablage ablage = ablage();
        UUID kasse = UUID.randomUUID();
        UUID nachbarin = UUID.randomUUID();
        UUID anna = UUID.randomUUID();
        Kosmetikstueck titel = new Kosmetikstueck(kasse, Kosmetikart.TITEL, BAUMEISTER,
                anna, 3L, MITTAGS);
        Kosmetikstueck ihreFarbe = new Kosmetikstueck(nachbarin, Kosmetikart.KARTENFARBE,
                FORST, anna, 4L, MITTAGS);
        assertTrue(ablage.erwirb(new Kosmetikstueck(kasse, Kosmetikart.STADTBANNER, KREUZ,
                anna, 5L, MITTAGS)));
        assertTrue(ablage.erwirb(new Kosmetikstueck(kasse, Kosmetikart.KARTENFARBE, FORST,
                anna, 4L, MITTAGS)));
        assertTrue(ablage.erwirb(titel));
        assertTrue(ablage.erwirb(ihreFarbe));
        assertTrue(ablage.waehle(kasse, Kosmetikart.STADTBANNER, KREUZ));
        assertTrue(ablage.waehle(kasse, Kosmetikart.KARTENFARBE, FORST));
        assertTrue(ablage.waehle(kasse, Kosmetikart.TITEL, BAUMEISTER));
        assertTrue(ablage.waehle(nachbarin, Kosmetikart.KARTENFARBE, FORST));

        assertEquals(2, ablage.beendeStadt(kasse));

        assertEquals(List.of(titel), ablage.besitz(kasse));
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(kasse));
        assertEquals(List.of(ihreFarbe), ablage.besitz(nachbarin));
        assertEquals(Map.of(Kosmetikart.KARTENFARBE, FORST), ablage.auswahl(nachbarin));
        assertEquals(0, ablage.beendeStadt(kasse), "ein zweites Ende findet nichts mehr");
    }

    @Test
    @DisplayName("Die Auswahl aller filtert nach Arten - wer nur andere angelegt hat, kommt nicht vor")
    void auswahlAllerFiltert() {
        Kosmetikablage ablage = ablage();
        UUID erste = UUID.randomUUID();
        UUID zweite = UUID.randomUUID();
        UUID anna = UUID.randomUUID();
        lege(ablage, erste, Kosmetikart.STADTBANNER, KREUZ);
        lege(ablage, erste, Kosmetikart.KARTENFARBE, FORST);
        lege(ablage, zweite, Kosmetikart.KARTENFARBE, "kartenfarbe-sand");
        lege(ablage, anna, Kosmetikart.TITEL, BAUMEISTER);
        // Besessen, aber nicht angelegt: gehoert nicht in die Auswahl.
        assertTrue(ablage.erwirb(stueck(zweite, Kosmetikart.STADTBANNER, KREUZ, 5L)));

        assertEquals(Map.of(
                        erste, Map.of(Kosmetikart.STADTBANNER, KREUZ,
                                Kosmetikart.KARTENFARBE, FORST),
                        zweite, Map.of(Kosmetikart.KARTENFARBE, "kartenfarbe-sand")),
                ablage.auswahlAller(EnumSet.of(Kosmetikart.STADTBANNER,
                        Kosmetikart.KARTENFARBE)));
        assertEquals(Map.of(anna, Map.of(Kosmetikart.TITEL, BAUMEISTER)),
                ablage.auswahlAller(Set.of(Kosmetikart.TITEL)));
        assertEquals(Map.of(), ablage.auswahlAller(Set.of()),
                "ohne Arten gibt es nichts - und keinen Wurf");
    }

    @Test
    @DisplayName("Je Art und Posten zaehlt, bei wie vielen er angelegt ist - geordnet, und Besitz allein zaehlt nicht")
    void angelegtJePostenZaehlt() {
        Kosmetikablage ablage = ablage();
        // Die Arten angelegt in einer Folge, die weder die der Aufzaehlung noch die des
        // Alphabets ist, und beim Titel fuenf Woerter in umgekehrter Folge des Alphabets.
        // Bei so vielen kommt eine ungeordnete Karte kaum zufaellig geordnet heraus - bei
        // zweien waere es jedes zweite Mal so, und die Probe hielte die Ordnung nicht.
        lege(ablage, UUID.randomUUID(), Kosmetikart.KARTENFARBE, FORST);
        lege(ablage, UUID.randomUUID(), Kosmetikart.CHATFARBE, HIMMEL);
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, WANDERER);
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, WANDERER);
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, "titel-ritter");
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, "titel-gratis");
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, "titel-erbauer");
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, BAUMEISTER);
        lege(ablage, UUID.randomUUID(), Kosmetikart.NAMENSFARBE, GOLD);
        lege(ablage, UUID.randomUUID(), Kosmetikart.STADTBANNER, KREUZ);
        // Besessen, aber nicht angelegt: zaehlt nicht.
        assertTrue(ablage.erwirb(stueck(UUID.randomUUID(), Kosmetikart.TITEL, "titel-koenig",
                4L)));

        Map<Kosmetikart, Map<String, Integer>> gezaehlt = ablage.angelegtJePosten();

        assertEquals(Map.of(
                        Kosmetikart.TITEL, Map.of(BAUMEISTER, 1, "titel-erbauer", 1,
                                "titel-gratis", 1, "titel-ritter", 1, WANDERER, 2),
                        Kosmetikart.NAMENSFARBE, Map.of(GOLD, 1),
                        Kosmetikart.CHATFARBE, Map.of(HIMMEL, 1),
                        Kosmetikart.STADTBANNER, Map.of(KREUZ, 1),
                        Kosmetikart.KARTENFARBE, Map.of(FORST, 1)),
                gezaehlt);
        assertEquals(List.of(Kosmetikart.TITEL, Kosmetikart.NAMENSFARBE, Kosmetikart.CHATFARBE,
                        Kosmetikart.STADTBANNER, Kosmetikart.KARTENFARBE),
                new ArrayList<>(gezaehlt.keySet()),
                "die Arten in der Folge der Aufzaehlung - alphabetisch kaeme chatfarbe zuerst");
        assertEquals(List.of(BAUMEISTER, "titel-erbauer", "titel-gratis", "titel-ritter",
                WANDERER), new ArrayList<>(gezaehlt.get(Kosmetikart.TITEL).keySet()),
                "je Art die Posten alphabetisch");
        assertThrows(UnsupportedOperationException.class,
                () -> gezaehlt.remove(Kosmetikart.TITEL));
        assertThrows(UnsupportedOperationException.class,
                () -> gezaehlt.get(Kosmetikart.TITEL).remove(WANDERER));
    }

    @Test
    @DisplayName("Derselbe Name unter zwei Arten: zwei Zaehlungen - die Art geht nicht verloren")
    void angelegtJePostenTrenntDieArten() {
        // Der Betreiber hat die Art von glanz geaendert: Zwei haben ihn als Titel, einer
        // als Namensfarbe. Nur nach dem Namen gezaehlt, waeren es drei "glanz" - und der
        // Bericht saehe nicht, dass zwei davon unter einer Art liegen, die die Datei nicht
        // mehr fuehrt.
        Kosmetikablage ablage = ablage();
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, "glanz");
        lege(ablage, UUID.randomUUID(), Kosmetikart.TITEL, "glanz");
        lege(ablage, UUID.randomUUID(), Kosmetikart.NAMENSFARBE, "glanz");

        assertEquals(Map.of(Kosmetikart.TITEL, Map.of("glanz", 2),
                Kosmetikart.NAMENSFARBE, Map.of("glanz", 1)), ablage.angelegtJePosten());
    }

    @Test
    @DisplayName("37d-h - bezahltVon findet, was ER bezahlt hat - unter jedem Traeger, und nicht, was ein anderer fuer ihn zahlte")
    void bezahltVonFindetUeberAlleTraeger() {
        // Die Frage hinter "ein Name wird nie zweimal bezahlt" ueber einen Artwechsel
        // zwischen Spieler und Stadt [37d]: Das Stadtstueck liegt bei der KASSE, bezahlt
        // hat Anna. Das Gegenbeispiel ist Berts Stueck unter derselben Kasse.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        UUID kasse = UUID.randomUUID();
        Kosmetikstueck titel = stueck(anna, Kosmetikart.TITEL, WANDERER, 2L);
        Kosmetikstueck banner = new Kosmetikstueck(kasse, Kosmetikart.STADTBANNER, KREUZ,
                anna, 5L, MITTAGS);
        Kosmetikstueck berts = new Kosmetikstueck(kasse, Kosmetikart.KARTENFARBE, FORST,
                bert, 4L, MITTAGS);
        assertTrue(ablage.erwirb(banner));
        assertTrue(ablage.erwirb(titel));
        assertTrue(ablage.erwirb(berts));

        assertEquals(List.of(titel, banner), ablage.bezahltVon(anna),
                "beide Traeger, geordnet nach Art wie der Besitz");
        assertEquals(List.of(berts), ablage.bezahltVon(bert));
        assertEquals(List.of(), ablage.bezahltVon(kasse), "die Kasse hat nichts bezahlt");
        assertEquals(List.of(), ablage.bezahltVon(UUID.randomUUID()));
    }

    @Test
    @DisplayName("Ohne Traeger, ohne Art oder mit einem Wort, das kein Posten sein kann: Wurf - in beiden Fassungen")
    void pflichtenWerfen() {
        // Das Wort mit Grossbuchstaben ist der Fall, um den es geht: Die Spalte
        // vergleicht ohne Ruecksicht auf die Schreibung und faende "titel-baumeister",
        // der Arbeitsspeicher nicht. Beide Fassungen muessen es gleich beantworten -
        // mit einem Wurf, und ohne etwas anzulegen.
        Kosmetikablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        assertTrue(ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L)));

        assertThrows(IllegalArgumentException.class,
                () -> ablage.waehle(anna, Kosmetikart.TITEL, "Titel-Baumeister"));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.legeAb(anna, Kosmetikart.TITEL, BAUMEISTER + " "));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.nimmZurueck(anna, Kosmetikart.TITEL, null));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.waehle(null, Kosmetikart.TITEL, BAUMEISTER));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.waehle(anna, null, BAUMEISTER));
        assertThrows(IllegalArgumentException.class, () -> ablage.besitz(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.bezahltVon(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.auswahl(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.beendeStadt(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.erwirb(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.auswahlAller(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.auswahlAller(
                new HashSet<>(Arrays.asList(Kosmetikart.TITEL, null))));

        assertEquals(Map.of(), ablage.auswahl(anna), "angelegt ist nichts");
        assertEquals(List.of(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L)),
                ablage.besitz(anna), "und der Besitz ist unberuehrt");
    }

    /** Erwirbt den Posten fuer den Traeger und legt ihn an. */
    private static void lege(Kosmetikablage ablage, UUID traeger, Kosmetikart art,
                             String posten) {
        assertTrue(ablage.erwirb(stueck(traeger, art, posten, 1L)), "die Vorbereitung");
        assertTrue(ablage.waehle(traeger, art, posten), "die Vorbereitung");
    }
}
