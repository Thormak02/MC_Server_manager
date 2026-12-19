package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Art;
import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Bedingungsart;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Rangregel;
import de.freimarken.kern.Zustand;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Zeilen der Kosmetik - die WAHL des Satzes, die Gruppen der Tafel und die Stadt im
 * Befehl [Plan 15 Zeile 18a].
 *
 * <p>Welche Worte dastehen, prueft {@code BildGleichTest} zeichengleich gegen die
 * ausgelieferte Vorlage. Hier stehen die Fragen, die das Programm entscheidet: welcher Satz
 * zu welchem Bescheid gehoert, in welcher Reihenfolge die Tafel gruppiert, welche Gestalt
 * eine Zeile hat - und dass kein Satz verspricht, was nicht sicher ist.
 */
@DisplayName("Die Zeilen der Kosmetik")
class KosmetiktextTest {

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private static final UUID CARA = UUID.nameUUIDFromBytes("cara".getBytes());

    private static final UUID KASSE = UUID.nameUUIDFromBytes("kasse".getBytes());

    private static Kosmetikposten wanderer() {
        return Kosmetikwerte.VORGABE.posten("titel-wanderer").orElseThrow();
    }

    private static Kosmetikposten banner() {
        return new Kosmetikposten("stadtbanner-kreuz", Kosmetikart.STADTBANNER, 5L, Map.of(),
                new Kosmetikposten.Stadtbanner("#8c3431", List.of(
                        new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"))));
    }

    private static Parzelle carastadt() {
        return new Parzelle(7L, "freimarken:freistaedte", 3, 4, CARA, Set.of(), 400_000L,
                Instant.EPOCH, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV,
                "carastadt", Parzelle.KEINE_RECHTE, KASSE, Parzelle.KEINE_REGELN,
                Parzelle.NIE_BESUCHT);
    }

    private static Kosmetikhaus.Entscheid entscheid(Kosmetikhaus.Bescheid bescheid,
                                                    Kosmetikposten posten, long stand,
                                                    Optional<Parzelle> stadt) {
        List<Rangregel.Bedingungsstand> fehlend =
                bescheid == Kosmetikhaus.Bescheid.BEDINGUNG_FEHLT
                        ? List.of(new Rangregel.Bedingungsstand(
                                Bedingungsart.TAETIGE_STUNDEN, 36_000L, 0L))
                        : List.of();
        return new Kosmetikhaus.Entscheid(bescheid, Optional.of(posten), posten.preis(),
                stand, fehlend, stadt, Optional.empty());
    }

    private static String bild(Kosmetikhaus.Entscheid entscheid) {
        return Sprachprobe.bild(Kosmetiktext.entscheidZeilen(SPRACHE, "getippt", entscheid));
    }

    @Test
    @DisplayName("Jede Art geht durch die echte Zeile der Vorlage - und unter ihrem eigenen Pfad")
    void jedeArtHatIhrWort() {
        // Die Erwartung kommt aus dem SCHLUESSEL der Art und nicht aus artwort selbst
        // (Notiz erwartung-aus-dem-gepruefen): Zwei vertauschte Faelle im Schalter liessen
        // eine Probe gruen, die ihre Erwartung ueber dieselbe Funktion holt.
        Map<Kosmetikart, String> worte = new LinkedHashMap<>();
        worte.put(Kosmetikart.TITEL, "Titel");
        worte.put(Kosmetikart.NAMENSFARBE, "Namensfarbe");
        worte.put(Kosmetikart.CHATFARBE, "Chatfarbe");
        worte.put(Kosmetikart.LAUFSPUR, "Laufspur");
        worte.put(Kosmetikart.FEUERWERK, "Beitrittsfeuerwerk");
        worte.put(Kosmetikart.STADTBANNER, "Stadtbanner (Karte)");
        worte.put(Kosmetikart.KARTENFARBE, "Kartenfarbe der Stadt");
        worte.put(Kosmetikart.PFEILSPUR, "Pfeilspur");
        worte.put(Kosmetikart.FLUGSPUR, "Flugspur");
        worte.put(Kosmetikart.REITSPUR, "Reitspur");
        worte.put(Kosmetikart.PFERDEDECKE, "Pferdedecke (nur auf Leder)");
        worte.put(Kosmetikart.PFERDENAMENSFARBE, "Namensfarbe des Pferdes");
        worte.put(Kosmetikart.HAUSTIER, "Haustier");
        worte.put(Kosmetikart.HEIMATPLATZ, "Weiterer Heimatpunkt (wirkt ab Kauf)");
        worte.put(Kosmetikart.AURA, "Aura (im Stand)");
        assertEquals(Kosmetikart.values().length, worte.size(), "jede Art steht hier");
        for (Kosmetikart art : Kosmetikart.values()) {
            assertEquals("kosmetik.art." + art.schluessel(),
                    KosmetikSatz.artwort(art).pfad(), art.name());
            assertEquals(worte.get(art), Kosmetiktext.artwort(SPRACHE, art), art.name());
        }
    }

    @Test
    @DisplayName("Jeder Bescheid bekommt seine EIGENE Zeile")
    void jederBescheidEigeneZeile() {
        // Die Probe gegen das Vertauschen, das ein Schalter ohne default NICHT faengt:
        // achtzehn Bescheide, achtzehn verschiedene Bilder.
        Set<String> bilder = new LinkedHashSet<>();
        for (Kosmetikhaus.Bescheid bescheid : Kosmetikhaus.Bescheid.values()) {
            String eines = bild(entscheid(bescheid, wanderer(), 5L, Optional.empty()));
            assertFalse(eines.isBlank(), bescheid.name());
            bilder.add(eines);
        }
        assertEquals(Kosmetikhaus.Bescheid.values().length, bilder.size(),
                "zwei Bescheide teilen sich einen Satz: " + bilder);
    }

    @Test
    @DisplayName("Die Stoerung verspricht nicht, es sei nichts passiert")
    void stoerungVersprichtNichts() {
        // [K1-F2] Wirft der Griff beim Kauf, kann der Posten schon angelegt sein. Sicher
        // ist nur, dass nichts abgebucht ist - und genau das sagt der Satz.
        String bild = bild(entscheid(Kosmetikhaus.Bescheid.GESTOERT, wanderer(), 0L,
                Optional.empty()));

        assertFalse(bild.contains("nichts passiert"), bild);
        assertFalse(bild.contains("nichts geschehen"), bild);
        assertTrue(bild.contains("Abgebucht ist nichts"), bild);
        assertEquals(bild, Sprachprobe.bild(Kosmetiktext.gestoertZeilen(SPRACHE)),
                "der Fang im Befehl sagt dasselbe");
    }

    @Test
    @DisplayName("Zwei Stoerungen nach dem Griff, zwei Saetze - nur einer sagt 'ungewiss'")
    void zahlungOffenUndOhneZahlung() {
        String offen = bild(entscheid(Kosmetikhaus.Bescheid.ZAHLUNG_UNGEWISS, wanderer(),
                5L, Optional.empty()));
        String ohne = bild(entscheid(Kosmetikhaus.Bescheid.OHNE_ZAHLUNG, wanderer(), 5L,
                Optional.empty()));

        assertTrue(offen.contains("/mark muenzhaus verlauf"),
                "wo der Spieler selbst nachsieht: " + offen);
        assertFalse(offen.contains("Team"), "kein Versprechen, das Team sehe nach: " + offen);
        assertTrue(ohne.contains("abgebucht wurde nichts"), ohne);
    }

    @Test
    @DisplayName("Stadtschmuck: die Rueckfrage schreibt die Stadt in den Befehl, der Kauf nennt sie")
    void stadtImBefehl() {
        String frage = bild(entscheid(Kosmetikhaus.Bescheid.BEREIT, banner(), 10L,
                Optional.of(carastadt())));
        String gekauft = bild(entscheid(Kosmetikhaus.Bescheid.GEKAUFT, banner(), 5L,
                Optional.of(carastadt())));
        String spielerfrage = bild(entscheid(Kosmetikhaus.Bescheid.BEREIT, wanderer(), 10L,
                Optional.empty()));

        assertTrue(frage.endsWith(
                        "/mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt"),
                frage);
        assertTrue(frage.contains("endet mit ihr"), "wem es gehoert: " + frage);
        assertTrue(gekauft.contains("gehoert jetzt carastadt"), gekauft);
        assertTrue(spielerfrage.endsWith("/mark muenzhaus kaufen titel-wanderer bestaetigen"),
                "Spielerschmuck OHNE Stadtwort: " + spielerfrage);
    }

    @Test
    @DisplayName("Die Tafel gruppiert nach Art in der Reihenfolge der DATEI")
    void tafelGruppiertNachDatei() {
        // Chatfarbe vor Titel, weil die Datei es so will - und nicht Titel zuerst, wie die
        // Aufzaehlung der Arten. Der zweite Chatposten steht in SEINER Gruppe, nicht
        // hinter dem Titel.
        Kosmetikposten chat1 = Kosmetikwerte.VORGABE.posten("chatfarbe-gold").orElseThrow();
        Kosmetikposten chat2 = Kosmetikwerte.VORGABE.posten("chatfarbe-himmel").orElseThrow();
        List<Kosmetikhaus.Zeile> zeilen = List.of(
                new Kosmetikhaus.Zeile(chat1, false, false, false, true, true),
                new Kosmetikhaus.Zeile(wanderer(), false, false, false, true, true),
                new Kosmetikhaus.Zeile(chat2, false, false, false, true, true));

        List<String> bild = new ArrayList<>();
        Kosmetiktext.tafelZeilen(SPRACHE, new Kosmetikhaus.Kosmetiktafel(9L, zeilen,
                Optional.empty()), true).forEach(zeile -> bild.add(Sprachprobe.bild(zeile)));

        assertEquals(7, bild.size(), "Kopf, zwei Gruppen, drei Posten, Hilfe: " + bild);
        assertTrue(bild.get(1).contains("Chatfarbe"), bild.toString());
        assertTrue(bild.get(2).contains("Goldene Schrift"), bild.toString());
        assertTrue(bild.get(3).contains("Himmelblau"), bild.toString());
        assertTrue(bild.get(4).contains("Titel"), bild.toString());
        assertTrue(bild.get(5).contains("Wanderer"), bild.toString());
    }

    @Test
    @DisplayName("Sechs Gestalten einer Zeile - angelegt vor gekauft vor frueherem Angebot vor Bedingung vor Geld")
    void sechsGestalten() {
        // [R2] Die sechste: gekauft, aber nur unter einer FRUEHEREN Art - besessen und
        // nicht anlegbar. Sie darf nicht wie "(gekauft)" aussehen, denn die Hilfe darunter
        // boete dann ein Anlegen an, das "noch nicht gekauft" antwortet.
        List<Kosmetikhaus.Zeile> zustaende = List.of(
                new Kosmetikhaus.Zeile(wanderer(), true, true, true, false, false),
                new Kosmetikhaus.Zeile(wanderer(), true, true, false, false, false),
                new Kosmetikhaus.Zeile(wanderer(), true, false, false, true, true),
                new Kosmetikhaus.Zeile(wanderer(), false, false, false, false, false),
                new Kosmetikhaus.Zeile(wanderer(), false, false, false, true, false),
                new Kosmetikhaus.Zeile(wanderer(), false, false, false, true, true));
        List<String> bilder = new ArrayList<>();
        for (Kosmetikhaus.Zeile zeile : zustaende) {
            List<String> tafel = new ArrayList<>();
            Kosmetiktext.tafelZeilen(SPRACHE, new Kosmetikhaus.Kosmetiktafel(1L,
                            List.of(zeile), Optional.empty()), true)
                    .forEach(eine -> tafel.add(Sprachprobe.bild(eine)));
            bilder.add(tafel.get(2));
        }

        assertEquals(6, new LinkedHashSet<>(bilder).size(), "sechs Zustaende: " + bilder);
        assertTrue(bilder.get(0).contains("(angelegt)"), "angelegt schlaegt alles: "
                + bilder.get(0));
        assertTrue(bilder.get(1).contains("(gekauft)"), "gekauft schlaegt Bedingung und"
                + " Geld: " + bilder.get(1));
        assertEquals("&#6e7a82  - Wanderer (aus einem frueheren Angebot - nicht anlegbar)",
                bilder.get(2), "besessen, aber nicht anlegbar - und kein \"(gekauft)\", auch"
                        + " wenn Bedingung und Geld reichen");
        assertTrue(bilder.get(3).contains("noch nicht frei"), "die Bedingung vor dem Geld: "
                + bilder.get(3));
    }

    @Test
    @DisplayName("Die Absage am Ort schlaegt jede andere Gestalt - zwei Saetze fuer drei Absagen")
    void ortsabsageVorAllem() {
        // [K7] Eine Stadtzeile ausserhalb der eigenen Stadt bot einen Kauf an, den die
        // Rueckfrage gleich abwies. Selbst ANGELEGT (etwa nach einem gescheiterten Raeumen
        // beim Verfall) zeigt sie nur, wo und wann es geht.
        List<String> bilder = new ArrayList<>();
        for (Optional<Kosmetikhaus.Bescheid> absage : List.of(
                Optional.of(Kosmetikhaus.Bescheid.KEINE_STADT),
                Optional.of(Kosmetikhaus.Bescheid.FREMDE_STADT),
                Optional.of(Kosmetikhaus.Bescheid.STADT_VERFALLEN),
                Optional.<Kosmetikhaus.Bescheid>empty())) {
            bilder.add(Sprachprobe.bild(Kosmetiktext.tafelZeilen(SPRACHE,
                    new Kosmetikhaus.Kosmetiktafel(1L, List.of(new Kosmetikhaus.Zeile(
                            banner(), true, true, true, true, true, absage)),
                            Optional.empty()), true).get(2)));
        }

        assertEquals(List.of(
                "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (nur in deiner eigenen Freistadt)",
                "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (nur in deiner eigenen Freistadt)",
                "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (erst, wenn deine Stadt wieder wach"
                        + " ist)",
                "&#a5b4bf  - &#edf1f3Rotes Kreuz&#a5b4bf &#73bf96(angelegt)"), bilder,
                "keine und fremde Stadt: ein Satz; verfallen: der andere; ohne Absage wie"
                        + " jede Zeile");
    }

    @Test
    @DisplayName("Ohne Karte zeigt eine Stadtzeile statt des Preises, dass sie hier nicht zu kaufen ist - vor dem Ort; Gekauftes bleibt gekauft")
    void ohneKarteVorDemOrt() {
        // [R3, K7-Fund 4] Ohne Karte nimmt das Haus fuer Stadtschmuck keine Goldmark. Die
        // Tafel darf ihn darum nicht mit Preis anbieten - auch nicht ausserhalb der Stadt
        // ("nur in deiner eigenen Freistadt" versprache einen Kauf, den es dort nicht
        // gibt). Gekauftes laesst sich anlegen und steht weiter so da.
        List<String> bilder = new ArrayList<>();
        for (Kosmetikhaus.Zeile zeile : List.of(
                new Kosmetikhaus.Zeile(banner(), false, false, false, true, true,
                        Optional.empty(), true),
                new Kosmetikhaus.Zeile(banner(), false, false, false, true, true,
                        Optional.of(Kosmetikhaus.Bescheid.KEINE_STADT), true),
                new Kosmetikhaus.Zeile(banner(), true, true, false, true, true,
                        Optional.empty(), true),
                new Kosmetikhaus.Zeile(banner(), false, false, false, true, true,
                        Optional.empty(), false))) {
            bilder.add(Sprachprobe.bild(Kosmetiktext.tafelZeilen(SPRACHE,
                    new Kosmetikhaus.Kosmetiktafel(1L, List.of(zeile), Optional.empty()),
                    true).get(2)));
        }

        assertEquals(List.of(
                "&#6e7a82  - Rotes Kreuz (gerade zeigt keine Karte die Freistaedte - nicht zu"
                        + " kaufen)",
                "&#6e7a82  - Rotes Kreuz (gerade zeigt keine Karte die Freistaedte - nicht zu"
                        + " kaufen)",
                "&#a5b4bf  - &#edf1f3Rotes Kreuz&#a5b4bf &#6e7a82(gekauft)",
                "&#a5b4bf  - &#edf1f3Rotes Kreuz&#a5b4bf fuer &#c6a15b5 Goldmark"), bilder,
                "ohne Karte und ungekauft: die eigene Zeile, auch vor dem Ort; gekauft: wie"
                        + " immer; mit Karte: der Preis");
    }

    @Test
    @DisplayName("OHNE_KARTE hat einen eigenen Satz - mit dem Namen und dem Versprechen, dass nichts abgebucht ist")
    void ohneKarteSatz() {
        Kosmetikhaus.Entscheid entscheid = new Kosmetikhaus.Entscheid(
                Kosmetikhaus.Bescheid.OHNE_KARTE, Optional.of(banner()), 5L, 0L, List.of(),
                Optional.empty(), Optional.empty());

        assertEquals(List.of("&#d9564dRotes Kreuz ist Schmuck fuer die Karte, und gerade"
                        + " zeigt keine Karte die Freistaedte - darum ist er jetzt nicht zu"
                        + " kaufen. Abgebucht ist nichts."),
                Kosmetiktext.entscheidZeilen(SPRACHE, "stadtbanner-kreuz", entscheid).stream()
                        .map(Sprachprobe::bild).toList());
    }

    @Test
    @DisplayName("Ist das Muenzhaus zu, sagt die Tafel es - und zeigt trotzdem, was gekauft ist")
    void ausAberTafel() {
        String offen = Sprachprobe.bild(Kosmetiktext.tafelZeilen(SPRACHE,
                new Kosmetikhaus.Kosmetiktafel(1L, List.of(new Kosmetikhaus.Zeile(wanderer(),
                        true, true, true, true, true)), Optional.empty()), true));
        String zu = Sprachprobe.bild(Kosmetiktext.tafelZeilen(SPRACHE,
                new Kosmetikhaus.Kosmetiktafel(1L, List.of(new Kosmetikhaus.Zeile(wanderer(),
                        true, true, true, true, true)), Optional.empty()), false));

        assertFalse(offen.contains("nichts verkauft"), offen);
        assertTrue(zu.contains("nichts verkauft"), zu);
        assertTrue(zu.contains("(angelegt)"), "Gekauftes bleibt zu sehen: " + zu);
    }

    @Test
    @DisplayName("Eine gescheiterte Tafel ist ein Blick - dort ist wirklich nichts passiert")
    void tafelGestoert() {
        String bild = Sprachprobe.bild(ParzellenBefehle.kosmetiktafelZeilen(SPRACHE,
                Optional.empty(), true));

        assertTrue(bild.contains("nichts passiert"), bild);
        assertFalse(bild.contains("Abgebucht"), bild);
    }

    @Test
    @DisplayName("Die Bestaetigung passt nur in der Form, die die Rueckfrage vorschreibt")
    void bestaetigungPasst() {
        // [K3-F6] Stadtschmuck nur mit dem Namen der Stadt, in der er steht; alles andere
        // nur OHNE Stadtwort.
        Optional<Kosmetikposten> stadtschmuck = Optional.of(banner());
        Optional<Kosmetikposten> spielerschmuck = Optional.of(wanderer());
        Optional<Parzelle> hier = Optional.of(carastadt());

        assertTrue(ParzellenBefehle.bestaetigungPasst(stadtschmuck, hier,
                Optional.of("carastadt")));
        assertTrue(ParzellenBefehle.bestaetigungPasst(stadtschmuck, hier,
                Optional.of("CaraStadt")), "gross getippt ist derselbe Name");
        assertFalse(ParzellenBefehle.bestaetigungPasst(stadtschmuck, hier,
                Optional.of("caraheim")), "eine andere Stadt");
        assertFalse(ParzellenBefehle.bestaetigungPasst(stadtschmuck, hier,
                Optional.empty()), "ohne Stadtwort");
        assertFalse(ParzellenBefehle.bestaetigungPasst(stadtschmuck, Optional.empty(),
                Optional.of("carastadt")), "er steht in keiner Stadt");
        assertTrue(ParzellenBefehle.bestaetigungPasst(spielerschmuck, hier,
                Optional.empty()));
        assertFalse(ParzellenBefehle.bestaetigungPasst(spielerschmuck, hier,
                Optional.of("carastadt")), "Spielerschmuck mit Stadtwort");
        assertTrue(ParzellenBefehle.bestaetigungPasst(Optional.empty(), Optional.empty(),
                Optional.empty()), "ein Katalogposten ohne Stadtwort");
        assertFalse(ParzellenBefehle.bestaetigungPasst(Optional.empty(), Optional.empty(),
                Optional.of("carastadt")), "ein Katalogposten mit Stadtwort");
    }

    @Test
    @DisplayName("37d-e - Zu wenig mit einem Stand, der reicht: der Satz ohne Fehlbetrag, nie 'fehlen 0'")
    void zuWenigOhneFehlbetrag() {
        // Der Stand im Entscheid reicht fuer den Preis - die Kasse sagte trotzdem nein,
        // und frisch war nichts Kleineres zu lesen. "Dir fehlen 0 Goldmark" ist keine
        // Auskunft [37d]; dafuer steht ein eigener Satz.
        Kosmetikposten posten = wanderer();
        String reicht = bild(entscheid(Kosmetikhaus.Bescheid.ZU_WENIG_GOLDMARK, posten,
                posten.preis(), Optional.empty()));
        String fehlt = bild(entscheid(Kosmetikhaus.Bescheid.ZU_WENIG_GOLDMARK, posten,
                posten.preis() - 1L, Optional.empty()));

        assertFalse(reicht.contains("fehlen"), reicht);
        assertTrue(reicht.contains("hat sich eben geaendert"), reicht);
        assertTrue(fehlt.contains("dir fehlen 1 Goldmark"), fehlt);
    }
}
