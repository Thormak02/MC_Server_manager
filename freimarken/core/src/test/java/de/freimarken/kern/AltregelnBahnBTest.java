package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Stadtregeln, die VOR der zentralen Regel gespeichert wurden [10.12.2026, B31]: Ein Text mit
 * Umkehr- oder Formatzeichen NEBEN sichtbarem Text ist beim Zeigen und fuer die Auflage wie
 * keiner - {@link Parzelle#hatRegeln} fragt {@link Klartext#eingabeBrauchbar}, dieselbe Regel
 * wie {@code setzeRegeln}. Geschrieben wird am Buch VORBEI ({@code lager.regelnSetzen}), so
 * wie ein alter Eintrag in der Ablage stuende. Aufbau wie FreistadtbuchTest.
 */
class AltregelnBahnBTest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Warpverzeichnis WARPS =
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte"));

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private SpeicherLager lager;
    private Freistadtbuch buch;

    /** Alte Regeltexte, die heute abgewiesen wuerden, obwohl sie Sichtbares tragen. */
    private static List<String> alte() {
        return List.of(
                "Kein PvP" + (char) 0x202E + ".",
                (char) 0x200F + "Hausordnung",
                "Kein" + (char) 0x2066 + " Lava",
                "Bitte" + (char) 0x200B + " gruessen",
                (char) 0x00A7 + "cRot");
    }

    @BeforeEach
    void aufbauen() {
        lager = new SpeicherLager();
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)), WARPS,
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(),
                new Speicherzug());
    }

    /** Annas Stadt mit Bert als Stadtbuerger - die zweite Haelfte der Auflage steht. */
    private Parzelle stadtMitBuerger() {
        buch.gruende(WELT, anna, "annastadt", 99);
        Parzelle stadt = buch.staedte(WELT).get(0);
        SpeicherGrundstuecke grundstuecke = new SpeicherGrundstuecke();
        buch.gibGrundstuecke(grundstuecke);
        Stadtfeldplan plan = buch.plan();
        grundstuecke.anlegen(WELT, stadt.id(), Zellquader.eineZelle(
                plan.ersteZelle(stadt.x()), plan.ersteZelle(stadt.z())), bert, 5_000L);
        return stadt;
    }

    private Parzelle gelesen(Parzelle stadt) {
        return lager.finde(WELT, stadt.x(), stadt.z()).orElseThrow();
    }

    @Test
    @DisplayName("31uh-1 - ein alter Regeltext mit Umkehr-, Format- oder Abschnittszeichen neben"
            + " Text ist keine Regel: hatRegeln NEIN, Auflage OHNE_REGELN, Loeschen GELOESCHT")
    void alteRegelIstKeine() {
        Parzelle stadt = stadtMitBuerger();
        int mitteX = buch.plan().feldMitte(stadt.x());
        int mitteZ = buch.plan().feldMitte(stadt.z());
        for (String alt : alte()) {
            assertTrue(Klartext.hatSichtbares(alt), "der Fall traegt Sichtbares: " + alt);
            lager.regelnSetzen(stadt.id(), alt);
            Parzelle jetzt = gelesen(stadt);
            assertEquals(alt, jetzt.regeln(), "die Ablage traegt ihn wirklich");
            assertFalse(jetzt.hatRegeln(), alt);
            assertEquals(Freistadtbuch.Auflage.OHNE_REGELN, buch.auflage(jetzt),
                    "die Auflage gilt NICHT als erfuellt: " + alt);
            assertEquals(Freistadtbuch.Regelbescheid.GELOESCHT,
                    buch.setzeRegeln(WELT, anna, mitteX, mitteZ, null).bescheid(),
                    "der Besitzer wird ihn los");
            assertNull(gelesen(stadt).regeln());
        }
    }

    @Test
    @DisplayName("31uh-2 - Gegenprobe: ein gewoehnlicher alter Text, auch mit geschuetztem"
            + " Leerzeichen am Rand, bleibt eine Regel und erfuellt die Auflage")
    void gewoehnlicherTextBleibt() {
        Parzelle stadt = stadtMitBuerger();
        for (String gut : List.of("Kein PvP.", (char) 0x00A0 + "Hausordnung" + (char) 0x00A0,
                "M" + (char) 0x00FC + "ll in die Tonne", "x".repeat(Parzelle.REGELN_GROESSTENS))) {
            lager.regelnSetzen(stadt.id(), gut);
            Parzelle jetzt = gelesen(stadt);
            assertTrue(jetzt.hatRegeln(), gut);
            assertEquals(Freistadtbuch.Auflage.ERFUELLT, buch.auflage(jetzt), gut);
        }
    }
}
