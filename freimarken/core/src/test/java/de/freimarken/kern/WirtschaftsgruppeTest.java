package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WirtschaftsgruppeTest {

    /** Wie es der Entwurf festlegt - aufgeschrieben und nicht aus dem Programm geholt. */
    private static final Map<String, String> TAFEL = Map.ofEntries(
            Map.entry("arbeit", "beruf_verlassen beruf_erstattet beruf_verdienst berufsstufe"),
            Map.entry("bonus", "tagesbonus fundstueck rennen_belohnung jagd_belohnung"
                    // [Q45] der Topf der Minibosse
                    + " gegner_beute"
                    // [B48] der Wochenbeste Bezwinger
                    + " gegner_wochenbester"),
            Map.entry("bundesmarkt", "bundesmarkt_verkauf"),
            Map.entry("handel", "bundshop_gekauft bundshop_erstattet shop_gebuehr"
                    + " handel_gebuehr reisekosten reisekosten_erstattet"
                    + " heimatplatz warpplatz schmied_reparatur schmied_zaehler"
                    + " schmied_muster schmied_zier schmied_gravur umbenennung"
                    + " werkzeug_kauf werkzeug_ersatz"
                    + " pferd_kauf pferd_stufe pferd_ruestung pferd_name pferd_rufen"
                    + " pferd_tierarzt"
                    + " auftrag_gebuehr buendnis_gruendung buendnis_umbenennung"
                    // [B39] die Gebuehren der Heirat
                    + " trauung scheidung"
                    // [H44] die Gebuehren der Auktion - Senken
                    + " auktion_einstellgebuehr auktion_gebuehr"
                    // [Q45] Lockmittel und seine Erstattung
                    + " gegner_lockmittel gegner_erstattet"),
            Map.entry("spenden", "spende spende_erstattet gedenken gedenken_erstattet"),
            // Genau die, deren Gegenseite auch ein Konto ist.
            Map.entry("umlauf", "shop_gekauft shop_verkauft shop_erstattet handel_gezahlt"
                    + " handel_erhalten handel_erstattet handel_zurueck grundstueck_gekauft"
                    + " grundstueck_verkauft grundstueck_erstattet grundstueck_gebuehr"
                    + " freistadt_ladengebuehr stadtkasse_ausgezahlt"
                    + " auftrag_hinterlegt auftrag_belohnung auftrag_erstattet"
                    + " buendnis_spende"
                    // [H44] Gebot, Rueckgabe beim Ueberbieten, Erloes - Gegenseite Treuhand/Konto
                    + " auktion_gebot auktion_ueberboten auktion_erloes"),
            Map.entry("boden", "parzelle_gekauft parzelle_erstattet zusammenlegung"
                    + " zusammenlegung_erstattet freistadt_gegruendet freistadt_erstattet"
                    + " freistadt_aufgegeben werder_gekauft werder_erstattet wolke_genommen"
                    + " wolke_erstattet wolke_aufgabe wolke_biom wolke_biom_erstattet grundsteuer"
                    // [V45] die Hochwald-Sicherung - eine Senke wie der Grundstueckskauf.
                    + " hochwald_sicherung"),
            Map.entry("kaution", "laden_kaution laden_kaution_zurueck laden_erstattet"
                    + " haus_kaution haus_kaution_zurueck"),
            Map.entry("laeden", "laden_lizenz laden_miete bankfach_miete werbung haus_miete"),
            Map.entry("lotterie", "los_gezogen los_erstattet lotterie_gewinn"),
            Map.entry("wettbewerb", "wettbewerb_start wettbewerb_preis wettbewerb_erstattet"
                    + " rennen_start rennen_preis rennen_erstattet rennen_wertung"
                    + " rennen_wertung_erstattet"),
            Map.entry("termine", "termin_preis"),
            Map.entry("wechsel", "wechsel_mark_weg wechsel_mark_her wechsel_mark_zurueck"),
            Map.entry("bund", "betreiber_gutschrift betreiber_abzug"),
            Map.entry("anfang", "eroeffnung bestand"),
            // Dieselben sechs wie STADTKONTO_GRUENDE im Manager.
            Map.entry("stadtkassen", "stadtkasse_gebuehr stadtkasse_ladengebuehr"
                    + " stadtkasse_zurueck stadtkasse_abgehoben stadtrecht stadtkasse_grundsteuer"
                    + " freistadt_ausbau stadtkasse_fest stadtkasse_fest_zurueck"
                    + " stadtkasse_an_buendnis stadtkasse_von_buendnis"),
            Map.entry("treuhand", "treuhand_eingang treuhand_ausgang"
                    + " buendniskasse_eingang buendniskasse_ausgang"),
            // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
            // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
            Map.entry("goldmark", "wechsel_goldmark_her wechsel_goldmark_weg"
                    + " wechsel_goldmark_zurueck muenzhaus_kauf muenzhaus_erstattet"
                    + " lotterie_goldgewinn betreiber_goldgutschrift betreiber_goldabzug goldkauf"
                    + " gutschein_eingeloest wappen"));

    @Test
    @DisplayName("Jeder Grund steht in genau der Gruppe, die der Bericht ihm zusagt")
    void jederGrundInSeinerGruppe() {
        Map<String, Set<String>> erwartet = new HashMap<>();
        TAFEL.forEach((gruppe, gruende) ->
                erwartet.put(gruppe, new TreeSet<>(List.of(gruende.split(" ")))));
        assertEquals(erwartet, Arrays.stream(Buchungsgrund.values()).collect(Collectors.groupingBy(
                grund -> grund.gruppe().schluessel(), Collectors.mapping(
                        Buchungsgrund::schluessel, Collectors.toCollection(TreeSet::new)))));
    }

    @Test
    @DisplayName("Eine Umbuchung zwischen Spielern steht in einer Gruppe und verdeckt niemanden")
    void beideSeitenInEinerGruppe() {
        for (List<Buchungsgrund> paar : List.of(
                List.of(Buchungsgrund.SHOP_GEKAUFT, Buchungsgrund.SHOP_VERKAUFT),
                List.of(Buchungsgrund.GRUNDSTUECK_GEKAUFT, Buchungsgrund.GRUNDSTUECK_VERKAUFT),
                List.of(Buchungsgrund.HANDEL_GEZAHLT, Buchungsgrund.HANDEL_ERHALTEN),
                List.of(Buchungsgrund.HANDEL_ZURUECK, Buchungsgrund.HANDEL_ERSTATTET),
                List.of(Buchungsgrund.WETTBEWERB_START, Buchungsgrund.WETTBEWERB_PREIS))) {
            assertEquals(paar.getFirst().gruppe(), paar.getLast().gruppe(), paar.toString());
            assertTrue(paar.getFirst().istAusgabe() != paar.getLast().istAusgabe(),
                    "keine Umbuchung: " + paar);
            assertFalse(paar.getFirst().gruppe().schuetzt(), paar.toString());
        }
    }

    @Test
    @DisplayName("Goldmark ist die Gruppe genau der Gruende, die nur im Goldbuch stehen")
    void goldmarkWieDasBuch() {
        for (Buchungsgrund grund : Buchungsgrund.values()) {
            assertEquals(grund.buch() == Buchungsgrund.Buch.GOLDMARK,
                    grund.gruppe() == Wirtschaftsgruppe.GOLDMARK, grund.toString());
        }
    }

    @Test
    @DisplayName("Jeder Schluessel ist eindeutig und passt in die Spalte")
    void schluessel() {
        Set<String> alle = new TreeSet<>();
        for (Wirtschaftsgruppe gruppe : Wirtschaftsgruppe.values()) {
            assertTrue(gruppe.schluessel().matches("[a-z]{1,16}"), gruppe.schluessel());
            assertTrue(alle.add(gruppe.schluessel()), gruppe.schluessel());
        }
    }

    @Test
    @DisplayName("Andere verdeckt nur, was sonst niemand kennt")
    void schuetzt() {
        assertEquals(EnumSet.of(Wirtschaftsgruppe.ARBEIT, Wirtschaftsgruppe.BUNDESMARKT,
                        Wirtschaftsgruppe.HANDEL, Wirtschaftsgruppe.LOTTERIE,
                        Wirtschaftsgruppe.WECHSEL),
                Arrays.stream(Wirtschaftsgruppe.values()).filter(Wirtschaftsgruppe::schuetzt)
                        .collect(Collectors.toSet()));
    }
}
