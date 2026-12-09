package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gravurbuch;
import de.freimarken.kern.Gravurwerte;
import de.freimarken.kern.Schmiedebuch;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.ClickType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Ortsmenue-Geruest, die Figuren und das Schmiedmenue [07.12.2026, O1] - ohne Server. */
class OrtsmenueTest {

    private static final Schmiedebuch.Stueck SCHWERT = new Schmiedebuch.Stueck(
            "diamond_sword", 1561, 300, false, false, false, 4, 0);
    private static final Schmiedebuch.Ergebnis GUT_600 =
            new Schmiedebuch.Ergebnis(Schmiedebuch.Bescheid.GUT, 600L);
    private static final Schmiedebuch.Ergebnis GUT_5000 =
            new Schmiedebuch.Ergebnis(Schmiedebuch.Bescheid.GUT, 5000L);

    private static Figurenliste.Figur figur(String id, String menue, String name) {
        return new Figurenliste.Figur(id, "altfurt", 10, -60, 20, 90.0F, "weaponsmith",
                "plains", name, menue, List.of());
    }

    private static Schmiedmenue.Lage lage(String gruppe, String verweis) {
        return new Schmiedmenue.Lage(gruppe, "Waffenschmied Heinrich", SCHWERT, verweis,
                GUT_600, GUT_5000, true, true, true, "*_sword");
    }

    /** Jeder Satz, den eine Seite des Schmiedmenues in irgendeiner Lage holt - fuer 10j. */
    static Set<Satz> alleSaetze() {
        Set<Satz> saetze = new LinkedHashSet<>();
        List<Schmiedmenue.Lage> lagen = new ArrayList<>();
        for (String gruppe : List.of("werkzeug", "waffen", "ruestung")) {
            lagen.add(lage(gruppe, null));
            lagen.add(lage(gruppe, ""));
            lagen.add(lage(gruppe, "Ruestungsschmied Gerhard"));
            lagen.add(new Schmiedmenue.Lage(gruppe, "X", Schmiedebuch.Stueck.leer(0), null,
                    null, null, false, false, false, ""));
            Schmiedebuch.Ergebnis heil = new Schmiedebuch.Ergebnis(
                    Schmiedebuch.Bescheid.UNBESCHAEDIGT, 0L);
            lagen.add(new Schmiedmenue.Lage(gruppe, "X", SCHWERT, null, heil, heil, false,
                    false, false, ""));
            Schmiedebuch.Ergebnis spezial = new Schmiedebuch.Ergebnis(
                    Schmiedebuch.Bescheid.SPEZIALWERKZEUG, 0L);
            lagen.add(new Schmiedmenue.Lage(gruppe, "X", new Schmiedebuch.Stueck("paper", 0, 0,
                    false, false, true, 0, 0), null, spezial, spezial, false, false, false,
                    ""));
        }
        // Die Seiten aus O1b: jeder Musterstand, zwei Musterseiten, Material mit und ohne.
        List<Schmiedmenue.Muster> muster = new ArrayList<>();
        for (Schmiedmenue.Musterstand stand : Schmiedmenue.Musterstand.values()) {
            muster.add(new Schmiedmenue.Muster("m" + stand.ordinal(), stand, "5", "paper"));
        }
        for (int i = 0; i < 30; i++) {
            muster.add(new Schmiedmenue.Muster("x" + i, Schmiedmenue.Musterstand.FREI, "",
                    "paper"));
        }
        List<Schmiedmenue.Material> stoffe = List.of(
                new Schmiedmenue.Material("iron", "iron_ingot", "0", 3),
                new Schmiedmenue.Material("gold", "gold_ingot", "0", 0));
        for (Schmiedmenue.Lage l : lagen) {
            List<Menuetafel> tafeln = new ArrayList<>();
            for (String seite : List.of(Schmiedmenue.START, Schmiedmenue.JA_REPARATUR,
                    Schmiedmenue.JA_ZAEHLER)) {
                tafeln.add(Schmiedmenue.seite(l, seite, Long::toString));
            }
            tafeln.add(Schmiedmenue.farben(l, List.of(new Schmiedmenue.Farbe("gold", "1"))));
            tafeln.add(Schmiedmenue.muster(l, muster, 0));
            tafeln.add(Schmiedmenue.muster(l, muster, 1));
            tafeln.add(Schmiedmenue.materialien(l, "m0", stoffe));
            tafeln.add(Schmiedmenue.materialien(l, "m0", List.of()));
            for (Menuetafel.Eintrag vorschau : List.of(
                    Schmiedmenue.gravurVorschau(l, "gold", "Text", "Anna"),
                    Schmiedmenue.zierVorschau(l, "wild", "iron"),
                    Schmiedmenue.freiVorschau("wild", "paper"),
                    Schmiedmenue.wegVorschau(l, true), Schmiedmenue.wegVorschau(l, false))) {
                tafeln.add(Schmiedmenue.bestaetige(l, vorschau, Schmiedmenue.wegBefehl(true),
                        "1", Schmiedmenue.START));
            }
            // Die Spezialwerkzeuge [J5a]: nicht gekauft, gekauft heil, gekauft abgenutzt.
            List<Schmiedmenue.Werkzeug> wz = List.of(
                    new Schmiedmenue.Werkzeug("laterne", "L", "t", "lantern", false, "1", "2",
                            "", 0, 9),
                    new Schmiedmenue.Werkzeug("wuenschelrute", "W", "t", "stick", true, "1",
                            "2", "", 0, 9),
                    new Schmiedmenue.Werkzeug("sammelbeutel", "S", "t", "bundle", true, "1",
                            "2", "3", 4, 9));
            tafeln.add(Schmiedmenue.werkzeuge(l, wz));
            tafeln.add(Schmiedmenue.bestaetige(l, Schmiedmenue.werkzeugVorschau(wz.get(2)),
                    Schmiedmenue.werkzeugBefehl("kaufen", "laterne"), "1",
                    Schmiedmenue.WERKZEUGE));
            for (Menuetafel t : tafeln) {
                saetze.add(t.titel());
                for (Menuetafel.Eintrag e : t.eintraege()) {
                    saetze.add(e.name());
                    saetze.add(e.erklaerung());
                }
            }
        }
        // Titel und Feld der Texteingabe laufen ueber die Variable der Dialogeingabe.
        Texteingabe eingabe = SchmiedBefehle.gravurEingabe(Gravurwerte.VORGABE, "gold");
        saetze.add(eingabe.titel());
        saetze.add(eingabe.beschriftung());
        return saetze;
    }

    @Test
    @DisplayName("1 - das Recht haengt an der Wurzel des Befehls")
    void wurzelrecht() {
        var e = new Menuetafel.Eintrag(0, MenueSatz.ORT_JA_NAME, MenueSatz.ORT_JA_ERKLAERUNG,
                "lime_concrete", new Menuetafel.Ziel.Befehl("schmied reparieren bestaetigen"),
                Einsatz.keine());
        assertEquals(SchmiedBefehle.RECHT, e.recht());
        assertEquals("schmied reparieren bestaetigen", e.befehl());
        var seite = new Menuetafel.Eintrag(0, MenueSatz.ORT_NEIN_NAME,
                MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete", new Menuetafel.Ziel.Seite("start"),
                Einsatz.keine());
        assertEquals(Hilfeplan.JEDER, seite.recht());
        assertEquals("", seite.befehl());
        assertTrue(seite.tut());
        assertThrows(IllegalArgumentException.class, () -> new Menuetafel.Eintrag(0,
                MenueSatz.ORT_JA_NAME, MenueSatz.ORT_JA_ERKLAERUNG, "stone",
                new Menuetafel.Ziel.Befehl("gibtsnicht reparieren"), Einsatz.keine()));
        assertThrows(IllegalArgumentException.class, () -> new Menuetafel.Eintrag(0,
                MenueSatz.ORT_JA_NAME, MenueSatz.ORT_JA_ERKLAERUNG, "stone",
                new Menuetafel.Ziel.Vorschlag("gibtsnicht"), Einsatz.keine()));
        assertEquals("schmied", Menuetafel.wurzel(" schmied gravur rot "));
    }

    @Test
    @DisplayName("2 - Seitenschnitt bei 0, 1, 28, 29 und 56 Eintraegen")
    void seitenschnitt() {
        List<Integer> neunundzwanzig = new ArrayList<>();
        for (int i = 0; i < 29; i++) {
            neunundzwanzig.add(i);
        }
        var leer = Menuetafel.seite(List.of(), 0, 28);
        assertEquals(1, leer.seiten());
        assertFalse(leer.vor());
        assertFalse(leer.zurueck());
        assertEquals(1, Menuetafel.seite(List.of(1), 0, 28).stuecke().size());
        assertEquals(1, Menuetafel.seite(neunundzwanzig.subList(0, 28), 0, 28).seiten());
        var erste = Menuetafel.seite(neunundzwanzig, 0, 28);
        assertEquals(2, erste.seiten());
        assertTrue(erste.vor());
        var zweite = Menuetafel.seite(neunundzwanzig, 5, 28);
        assertEquals(1, zweite.nr());
        assertEquals(List.of(28), zweite.stuecke());
        assertTrue(zweite.zurueck());
        assertFalse(zweite.vor());
        List<Integer> sechsundfuenfzig = new ArrayList<>(neunundzwanzig);
        sechsundfuenfzig.addAll(neunundzwanzig.subList(0, 27));
        assertEquals(2, Menuetafel.seite(sechsundfuenfzig, 1, 28).seiten());
    }

    @Test
    @DisplayName("3 - nur Links/Rechts/Umschalt-Klicks tun etwas (Dupe-Schutz)")
    void klickarten() {
        for (ClickType art : ClickType.values()) {
            boolean erwartet = art == ClickType.LEFT || art == ClickType.RIGHT
                    || art == ClickType.SHIFT_LEFT || art == ClickType.SHIFT_RIGHT;
            assertEquals(erwartet, Menuewache.erlaubt(art), art.name());
        }
    }

    @Test
    @DisplayName("4 - der Halter kennt seinen Besitzer")
    void besitzer() {
        var ich = java.util.UUID.randomUUID();
        var halter = new Menuehalter(Menuetafel.HAUPT, ich, "schmied-waffen", "waffen");
        assertTrue(halter.gehoert(ich));
        assertFalse(halter.gehoert(java.util.UUID.randomUUID()));
        assertTrue(new Menuehalter(Menuetafel.HAUPT).gehoert(java.util.UUID.randomUUID()));
    }

    @Test
    @DisplayName("5 - Figurenliste: gueltig, verbotener Name, falscher Ort, Antwort")
    void figurenliste() {
        YamlConfiguration d = new YamlConfiguration();
        d.set("figuren.waffen.welt", "altfurt");
        d.set("figuren.waffen.ort", List.of(10, -60, 20, 90));
        d.set("figuren.waffen.beruf", "weaponsmith");
        d.set("figuren.waffen.typ", "plains");
        d.set("figuren.waffen.name", "Waffenschmied Heinrich");
        d.set("figuren.waffen.menue", "schmied-waffen");
        d.set("figuren.statue.welt", "altfurt");
        d.set("figuren.statue.ort", List.of(1, 2, 3, 0));
        d.set("figuren.statue.name", "Buerger Wilhelm");
        d.set("figuren.ohne-ort.welt", "altfurt");
        d.set("figuren.ohne-ort.name", "Fischer Kuno");
        d.set("figuren.bote.welt", "altfurt");
        d.set("figuren.bote.ort", List.of(1, 2, 3, 0));
        d.set("figuren.bote.name", "Bote Kuno");
        d.set("figuren.bote.menue", "keins");
        d.set("figuren.bote.plausch", "Guten Tag!|Schoenes Wetter.");
        d.set("ortsmenue.klang.blaettern", "Kein Klang!");
        var e = Figurenliste.ausKonfiguration(d);
        assertEquals(List.of("waffen", "bote"), e.figuren().stream()
                .map(Figurenliste.Figur::id).toList());
        assertEquals(3, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains("wilhelm")), e.klagen().toString());
        assertEquals("ui.button.click", e.klaenge().blaettern());
        var waffen = e.figuren().get(0);
        assertEquals("waffen", waffen.schmiedgruppe());
        assertEquals(90.0F, waffen.blick());
        assertEquals(Figurenliste.Antwort.MENUE, Figurenliste.antwort(waffen));
        assertEquals(Figurenliste.Antwort.PLAUSCH, Figurenliste.antwort(e.figuren().get(1)));
        assertEquals(List.of("Guten Tag!", "Schoenes Wetter."), e.figuren().get(1).plausch());
        assertEquals(Figurenliste.Antwort.BALD,
                Figurenliste.antwort(figur("g", "gestuet", "Stallmeister Ulrich")));
        assertEquals(Figurenliste.Antwort.NICHTS,
                Figurenliste.antwort(figur("d", "keins", "Buerger Ulrich")));
        assertTrue(Figurenliste.ausKonfiguration(new YamlConfiguration()).figuren().isEmpty());
    }

    @Test
    @DisplayName("6 - Schmiedarten: jede Gruppe ihre Stuecke")
    void schmiedarten() {
        Schmiedarten a = Schmiedarten.vorgabe();
        assertEquals("werkzeug", a.gruppeVon("netherite_pickaxe"));
        assertEquals("werkzeug", a.gruppeVon("iron_axe"));
        assertEquals("waffen", a.gruppeVon("diamond_sword"));
        assertEquals("waffen", a.gruppeVon("crossbow"));
        assertEquals("waffen", a.gruppeVon("mace"));
        assertEquals("ruestung", a.gruppeVon("elytra"));
        assertEquals("ruestung", a.gruppeVon("wolf_armor"));
        assertEquals("ruestung", a.gruppeVon("turtle_helmet"));
        assertNull(a.gruppeVon("stick"));
        YamlConfiguration d = new YamlConfiguration();
        d.set("schmied.arten.waffen", List.of("netherite_*"));
        List<String> klagen = new ArrayList<>();
        Schmiedarten eigen = Schmiedarten.ausKonfiguration(d, klagen);
        assertEquals("waffen", eigen.gruppeVon("netherite_boots"));
        assertNull(eigen.gruppeVon("diamond_sword"));
    }

    @Test
    @DisplayName("7 - Verweis: Theke repariert alles, eine Figur nur ihre Gruppe")
    void verweis() {
        var waffen = figur("w", "schmied-waffen", "Waffenschmied Heinrich");
        var ruestung = figur("r", "schmied-ruestung", "Ruestungsschmied Gerhard");
        Schmiedarten a = Schmiedarten.vorgabe();
        List<Figurenliste.Figur> alle = List.of(waffen, ruestung);
        assertNull(SchmiedBefehle.verweis(true, List.of(), alle, a, "elytra"));
        assertNull(SchmiedBefehle.verweis(false, List.of(waffen), alle, a, "diamond_sword"));
        assertEquals("Ruestungsschmied Gerhard",
                SchmiedBefehle.verweis(false, List.of(waffen), alle, a, "elytra"));
        assertEquals("", SchmiedBefehle.verweis(false, List.of(waffen), alle, a, "stick"));
        assertEquals("", SchmiedBefehle.verweis(false, List.of(waffen), alle, a, "iron_pickaxe"));
    }

    @Test
    @DisplayName("8 - Reichweite um die Figur")
    void reichweite() {
        var w = figur("w", "schmied-waffen", "Waffenschmied Heinrich");
        org.bukkit.World welt = Serverprobe.welt("altfurt");
        org.bukkit.World andere = Serverprobe.welt("andere");
        assertTrue(SchmiedBefehle.beiFigur(new SchmiedBefehle.Ort(welt, 10.5, -60, 26.5), w,
                welt, 6));
        assertFalse(SchmiedBefehle.beiFigur(new SchmiedBefehle.Ort(welt, 10.5, -60, 26.6), w,
                welt, 6));
        assertFalse(SchmiedBefehle.beiFigur(new SchmiedBefehle.Ort(andere, 10.5, -60, 20.5), w,
                welt, 6));
        assertFalse(SchmiedBefehle.beiFigur(new SchmiedBefehle.Ort(welt, 10.5, -60, 20.5), w,
                null, 6));
    }

    @Test
    @DisplayName("9 - Schmiedmenue: Startseite, Bestaetigung mit Betrag, Verweis grau")
    void schmiedmenue() {
        Menuetafel start = Schmiedmenue.seite(lage("waffen", null), Schmiedmenue.START,
                b -> b + " Mark");
        var rep = start.imFach(Schmiedmenue.FACH_REPARIEREN).orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_REPARATUR), rep.ziel());
        assertEquals("600 Mark", rep.einsatz().werte().get("preis"));
        var zae = start.imFach(Schmiedmenue.FACH_ZAEHLER).orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_ZAEHLER), zae.ziel());
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.GRAVUR_FARBE),
                start.imFach(Schmiedmenue.FACH_EXTRA).orElseThrow().ziel());
        assertEquals(new Menuetafel.Ziel.Schliessen(),
                start.imFach(Schmiedmenue.FACH_SCHLIESSEN).orElseThrow().ziel());

        Menuetafel ja = Schmiedmenue.seite(lage("waffen", null), Schmiedmenue.JA_REPARATUR,
                b -> b + " Mark");
        var knopf = ja.imFach(Schmiedmenue.FACH_JA).orElseThrow();
        assertEquals("schmied reparieren bestaetigen", knopf.befehl());
        assertEquals("600 Mark", knopf.einsatz().werte().get("preis"));
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.START),
                ja.imFach(Schmiedmenue.FACH_NEIN).orElseThrow().ziel());
        Menuetafel jaZ = Schmiedmenue.seite(lage("ruestung", null), Schmiedmenue.JA_ZAEHLER,
                b -> b + " Mark");
        assertEquals("schmied zaehler bestaetigen",
                jaZ.imFach(Schmiedmenue.FACH_JA).orElseThrow().befehl());
        assertEquals("5000 Mark",
                jaZ.imFach(Schmiedmenue.FACH_JA).orElseThrow().einsatz().werte().get("preis"));

        // Falsche Art: grau, ohne Ziel - und die Bestaetigung faellt auf die Startseite.
        Menuetafel falsch = Schmiedmenue.seite(lage("werkzeug", "Waffenschmied Heinrich"),
                Schmiedmenue.JA_REPARATUR, b -> b + " Mark");
        var grau = falsch.imFach(Schmiedmenue.FACH_REPARIEREN).orElseThrow();
        assertFalse(grau.tut());
        assertEquals(SchmiedSatz.MENUE_VERWEIS_NAME, grau.name());
        assertTrue(falsch.imFach(Schmiedmenue.FACH_JA).isEmpty());
        // Zaehler zuruecksetzen geht bei jedem Schmied.
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_ZAEHLER),
                falsch.imFach(Schmiedmenue.FACH_ZAEHLER).orElseThrow().ziel());
        // Nur der Waffenschmied graviert, nur der Ruestungsschmied verziert - beim
        // Werkzeugschmied steht dort die Seite der Spezialwerkzeuge [J5a].
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.WERKZEUGE),
                falsch.imFach(Schmiedmenue.FACH_EXTRA).orElseThrow().ziel());
        Menuetafel ruest = Schmiedmenue.seite(lage("ruestung", null), Schmiedmenue.START,
                b -> b + " Mark");
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.MUSTER + "0"),
                ruest.imFach(Schmiedmenue.FACH_EXTRA).orElseThrow().ziel());
        // Jeder Befehl im Menue ist einer, den der Hilfeplan kennt - Fuer-Rechte laesst
        // ohne freimarken.schmied keinen Befehl uebrig.
        Menuetafel ohne = ja.fuerRechte(recht -> false);
        assertTrue(ohne.imFach(Schmiedmenue.FACH_JA).isEmpty());
        assertTrue(ohne.imFach(Schmiedmenue.FACH_NEIN).isPresent());
    }

    @Test
    @DisplayName("10 - Texteingabe: genormt, leer = Abbruch, zu lang, Zeichen - die Regel der"
            + " Gravur")
    void texteingabe() {
        Texteingabe t = SchmiedBefehle.gravurEingabe(new Gravurwerte(1_000L, 200L, 12,
                java.util.Map.of("gold", 0L)), "gold");
        assertEquals(12, t.hoechstlaenge());
        assertEquals(new Texteingabe.Antwort(Texteingabe.Bescheid.GUT, "Die Klinge"),
                t.pruefe("  Die   Klinge "));
        assertEquals(Texteingabe.Bescheid.LEER, t.pruefe("   ").bescheid());
        assertEquals(Texteingabe.Bescheid.LEER, t.pruefe(null).bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, t.pruefe("abcdefghijkl").bescheid());
        assertEquals(Texteingabe.Bescheid.ZU_LANG, t.pruefe("abcdefghijklm").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, t.pruefe("<red>Blut").bescheid());
        assertEquals(Texteingabe.Bescheid.FALSCHE_ZEICHEN, t.pruefe("a:b").bescheid());
        assertEquals(Texteingabe.Bescheid.GUT, t.pruefe("Tom's Axt!").bescheid());
        // Dieselbe Zeichenregel wie der Befehl - in beiden Richtungen.
        for (String probe : List.of("Hallo!", "Gr\u00fc\u00dfe", "a<b", "x\u00a7y", "a/b",
                "Nr. 7?")) {
            boolean befehl = Gravurbuch.pruefeText(probe, 12) == Gravurbuch.Bescheid.GUT;
            assertEquals(befehl, t.pruefe(probe).bescheid() == Texteingabe.Bescheid.GUT,
                    probe);
        }
        // Die Vorbelegung nach einer Absage: genormt und auf die Laenge gekuerzt.
        assertEquals("abcdefghijkl", t.mitVorbelegung("  abcdefghijklmnop").vorbelegung());
        assertThrows(IllegalArgumentException.class, () -> new Texteingabe(
                SchmiedSatz.MENUE_GRAVUR_TITEL, SchmiedSatz.MENUE_GRAVUR_FELD, null, 0,
                x -> true, ""));
        assertThrows(IllegalArgumentException.class, () -> new Texteingabe(
                SchmiedSatz.MENUE_GRAVUR_TITEL, SchmiedSatz.MENUE_GRAVUR_FELD, null, 5,
                null, ""));
    }

    @Test
    @DisplayName("11 - Gravur und Verzierungen: Farben, Musterstaende, Blaettern, nur"
            + " Material dabei, Bestaetigung mit Befehl und Betrag")
    void gravurUndZier() {
        Schmiedmenue.Lage waffe = lage("waffen", null);
        Schmiedmenue.Lage ruest = lage("ruestung", null);
        Menuetafel start = Schmiedmenue.seite(waffe, Schmiedmenue.START, b -> b + " Mark");
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_GRAVUR_WEG),
                start.imFach(Schmiedmenue.FACH_EXTRA2).orElseThrow().ziel());
        Menuetafel rs = Schmiedmenue.seite(ruest, Schmiedmenue.START, b -> b + " Mark");
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_ZIER_WEG),
                rs.imFach(Schmiedmenue.FACH_EXTRA2).orElseThrow().ziel());

        // Farben: je Farbe ein Knopf, der Name gefaerbt, Klick fuehrt zur Texteingabe.
        Menuetafel farben = Schmiedmenue.farben(waffe, List.of(
                new Schmiedmenue.Farbe("gold", "1.300 Mark"),
                new Schmiedmenue.Farbe("white", "1.000 Mark")));
        var gold = farben.imFach(Schmiedmenue.INNEN.get(0)).orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.GRAVUR_TEXT + "gold"), gold.ziel());
        assertEquals("orange_dye", gold.gegenstand());
        assertEquals("gold", gold.einsatz().werte().get(Menuetafel.GEFAERBT));
        assertEquals("1.300 Mark", gold.einsatz().werte().get("preis"));
        assertEquals("white_dye", farben.imFach(Schmiedmenue.INNEN.get(1)).orElseThrow()
                .gegenstand());

        // Muster: jeder Stand sein Ziel; ein gesperrtes tut nichts.
        Menuetafel muster = Schmiedmenue.muster(ruest, List.of(
                new Schmiedmenue.Muster("coast", Schmiedmenue.Musterstand.FREI, "", "paper"),
                new Schmiedmenue.Muster("wild", Schmiedmenue.Musterstand.KAUFBAR,
                        "6 Goldmark", "paper"),
                new Schmiedmenue.Muster("eye", Schmiedmenue.Musterstand.MITGLIED, "", "paper"),
                new Schmiedmenue.Muster("silence", Schmiedmenue.Musterstand.GESPERRT, "",
                        "paper")), 0);
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.MATERIAL + "coast"),
                muster.imFach(Schmiedmenue.INNEN.get(0)).orElseThrow().ziel());
        var wild = muster.imFach(Schmiedmenue.INNEN.get(1)).orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_FREI + "wild"), wild.ziel());
        assertEquals("6 Goldmark", wild.einsatz().werte().get("preis"));
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.MATERIAL + "eye"),
                muster.imFach(Schmiedmenue.INNEN.get(2)).orElseThrow().ziel());
        assertFalse(muster.imFach(Schmiedmenue.INNEN.get(3)).orElseThrow().tut());
        assertTrue(muster.imFach(Schmiedmenue.FACH_VOR).isEmpty());
        assertTrue(muster.imFach(Schmiedmenue.FACH_ZURUECK).isEmpty());

        // Blaettern: 29 Muster sind zwei Seiten; ueber das Ende = letzte Seite.
        List<Schmiedmenue.Muster> viele = new ArrayList<>();
        for (int i = 0; i < 29; i++) {
            viele.add(new Schmiedmenue.Muster("x" + i, Schmiedmenue.Musterstand.FREI, "",
                    "paper"));
        }
        Menuetafel erste = Schmiedmenue.muster(ruest, viele, 0);
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.MUSTER + "1"),
                erste.imFach(Schmiedmenue.FACH_VOR).orElseThrow().ziel());
        assertTrue(erste.imFach(Schmiedmenue.FACH_ZURUECK).isEmpty());
        Menuetafel zweite = Schmiedmenue.muster(ruest, viele, 1);
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.MUSTER + "0"),
                zweite.imFach(Schmiedmenue.FACH_ZURUECK).orElseThrow().ziel());
        assertTrue(zweite.imFach(Schmiedmenue.FACH_VOR).isEmpty());
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.MATERIAL + "x28"),
                zweite.imFach(Schmiedmenue.INNEN.get(0)).orElseThrow().ziel());
        assertEquals(zweite, Schmiedmenue.muster(ruest, viele, 7));
        assertEquals(0, Schmiedmenue.seitenNummer("-1"));
        assertEquals(0, Schmiedmenue.seitenNummer("x"));
        assertEquals(1, Schmiedmenue.seitenNummer("1"));

        // Material: nur was er dabei hat, die Menge in der Erklaerung.
        Menuetafel stoffe = Schmiedmenue.materialien(ruest, "coast", List.of(
                new Schmiedmenue.Material("iron", "iron_ingot", "0 Mark", 3),
                new Schmiedmenue.Material("gold", "gold_ingot", "0 Mark", 0),
                new Schmiedmenue.Material("diamond", "diamond", "250 Mark", 1)));
        var eisen = stoffe.imFach(Schmiedmenue.INNEN.get(0)).orElseThrow();
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_ZIER + "coast:iron"),
                eisen.ziel());
        assertEquals("3", eisen.einsatz().werte().get("anzahl"));
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_ZIER + "coast:diamond"),
                stoffe.imFach(Schmiedmenue.INNEN.get(1)).orElseThrow().ziel());
        assertEquals(5, stoffe.eintraege().size(), "Stueck, zwei Materialien, zwei Wege");
        Menuetafel ohne = Schmiedmenue.materialien(ruest, "coast", List.of(
                new Schmiedmenue.Material("gold", "gold_ingot", "0 Mark", 0)));
        assertFalse(ohne.imFach(Schmiedmenue.INNEN.get(3)).orElseThrow().tut());

        // Bestaetigung: Ja tippt den Befehl des Chats, mit dem Betrag des Angebots.
        Menuetafel ja = Schmiedmenue.bestaetige(waffe, Schmiedmenue.gravurVorschau(waffe,
                        "gold", "Die Klinge", "Anna"), Schmiedmenue.gravurBefehl("gold",
                        "Die Klinge"), "1.300 Mark", Schmiedmenue.GRAVUR_FARBE);
        var knopf = ja.imFach(Schmiedmenue.FACH_JA).orElseThrow();
        assertEquals("schmied gravur gold Die Klinge bestaetigen", knopf.befehl());
        assertEquals("1.300 Mark", knopf.einsatz().werte().get("preis"));
        assertEquals(new Menuetafel.Ziel.Seite(Schmiedmenue.GRAVUR_FARBE),
                ja.imFach(Schmiedmenue.FACH_NEIN).orElseThrow().ziel());
        var vorschau = ja.imFach(Schmiedmenue.FACH_STUECK).orElseThrow();
        assertEquals("Die Klinge", vorschau.einsatz().werte().get(Menuetafel.GEFAERBT_TEXT));
        assertEquals("gold", vorschau.einsatz().werte().get(Menuetafel.GEFAERBT));
        assertEquals(SchmiedSatz.GRAVUR_ZEILE, vorschau.erklaerung());
        assertEquals("Anna", vorschau.einsatz().werte().get("spieler"));
        assertEquals("diamond_sword", vorschau.gegenstand());
        assertEquals("schmied verzieren coast iron bestaetigen",
                Schmiedmenue.zierBefehl("coast", "iron"));
        assertEquals("schmied muster freischalten wild bestaetigen",
                Schmiedmenue.freiBefehl("wild"));
        assertEquals("schmied gravur entfernen bestaetigen", Schmiedmenue.wegBefehl(true));
        assertEquals("schmied verzieren entfernen bestaetigen", Schmiedmenue.wegBefehl(false));
    }

    @Test
    @DisplayName("12 - O2: jedes gebaute Ortsmenue erbt das Recht seines Ortes (Figur wie Theke)")
    void rechtDesOrtes() {
        java.util.Map<String, String> erwartet = new java.util.LinkedHashMap<>();
        erwartet.put("schmied-werkzeug", "freimarken.schmied");
        erwartet.put("schmied-waffen", "freimarken.schmied");
        erwartet.put("schmied-ruestung", "freimarken.schmied");
        erwartet.put("spenden", "freimarken.spenden");
        erwartet.put("jagd", "freimarken.jagd");
        erwartet.put("rundgang", "freimarken.rundgang");
        erwartet.put("bankfach", "freimarken.bankfach");
        erwartet.put("werbung", "freimarken.werbung");
        erwartet.put("meisterbuch", "freimarken.beruf.stufe");
        erwartet.put("rennen-koppel", "freimarken.rennen");
        // Jedes gebaute Menue steht in der Erwartung - ein neues ohne Recht wird hier rot.
        for (String m : Figurenliste.GEBAUT) {
            assertTrue(erwartet.containsKey(m), m + " hat keine Rechtezeile");
        }
        for (java.util.Map.Entry<String, String> e : erwartet.entrySet()) {
            Figurenliste.Figur f = figur("x", e.getKey(), "Meister Ulrich");
            assertEquals(e.getValue(), Figurenliste.recht(e.getKey()));
            assertEquals(Figurenliste.Antwort.MENUE, Figurenliste.antwort(f,
                    r -> r.equals(e.getValue())), e.getKey());
            assertEquals(Figurenliste.Antwort.NICHTS, Figurenliste.antwort(f, r -> false),
                    e.getKey());
        }
        assertEquals(Figurenliste.Antwort.BALD, Figurenliste.antwort(
                figur("g", "gestuet", "Stallmeister Ulrich"), r -> true));
    }

    @Test
    @DisplayName("13 - O2: Seitenwechsel-Sperre je Spieler - einer offen, nach dem Lauf frei")
    void seitenwechselSperre() {
        List<Runnable> geplant = new ArrayList<>();
        Ortsmenues o = new Ortsmenues(null, null, id -> null, Figurenliste.Klaenge::vorgabe,
                null, (ticks, was) -> {
                    geplant.add(was);
                    return () -> { };
                }, null);
        java.util.UUID a = new java.util.UUID(1L, 1L);
        java.util.UUID b = new java.util.UUID(2L, 2L);
        int[] gelaufen = {0};
        assertTrue(o.plane(a, () -> gelaufen[0]++));
        assertFalse(o.plane(a, () -> gelaufen[0]++));
        assertTrue(o.plane(b, () -> gelaufen[0]++));
        assertEquals(2, geplant.size());
        geplant.get(0).run();
        assertEquals(1, gelaufen[0]);
        assertTrue(o.plane(a, () -> gelaufen[0]++), "nach dem Lauf ist die Sperre frei");
        assertEquals(3, geplant.size());
    }

    /** Die getippten Befehle einer Tafel - Seiten und Schliessen tippen nichts. */
    private static List<String> getippt(Menuetafel t) {
        return t.befehle().stream().filter(b -> !b.isEmpty()).toList();
    }

    private static Figurmenue.Projekt brunnen() {
        return new Figurmenue.Projekt("brunnen", "Brunnen", "1.200 Mark", "5.000 Mark", 24L,
                "300 Mark");
    }

    @Test
    @DisplayName("14 - O2 Spenden: unter bestaetigen-ab bucht der Knopf, darueber erst Ja")
    void spendenSeiten() {
        Figurmenue.Spendenlage lage = new Figurmenue.Spendenlage("Spendenverwalter Albrecht",
                List.of(brunnen()), "10 Mark", "10.000 Mark");
        Menuetafel start = Figurmenue.spenden(lage);
        assertEquals(new Menuetafel.Ziel.Seite("sp-projekt:brunnen"),
                start.imFach(Schmiedmenue.INNEN.get(0)).orElseThrow().ziel());
        assertEquals(List.of(), getippt(start));
        Menuetafel seite = Figurmenue.projekt(lage, brunnen(), List.of(
                new Figurmenue.Betrag(100L, "100 Mark", false),
                new Figurmenue.Betrag(50000L, "50.000 Mark", true)), List.of(
                new Figurmenue.Spender("Ulrich", "900 Mark")));
        assertEquals(new Menuetafel.Ziel.Befehl("spenden 100 brunnen"),
                seite.imFach(19).orElseThrow().ziel());
        assertEquals(new Menuetafel.Ziel.Seite("ja-spende:brunnen:50000"),
                seite.imFach(20).orElseThrow().ziel());
        assertEquals(new Menuetafel.Ziel.Seite("sp-eigen:brunnen"),
                seite.imFach(31).orElseThrow().ziel());
        assertEquals(List.of("spenden 100 brunnen"), getippt(seite));
        assertEquals(List.of("spenden 50000 brunnen bestaetigen"),
                getippt(Figurmenue.spendeJa(lage, brunnen(), 50000L, "50.000 Mark", true)));
        assertEquals(List.of("spenden 700 brunnen"),
                getippt(Figurmenue.spendeJa(lage, brunnen(), 700L, "700 Mark", false)));
        assertEquals("||", Figurmenue.balken(24L)[0]);
        assertEquals("||||||||", Figurmenue.balken(24L)[1]);
        assertEquals("||||||||||", Figurmenue.balken(140L)[0]);
        assertEquals("", Figurmenue.balken(140L)[1]);
    }

    @Test
    @DisplayName("15 - O2 Rennleiter: Training/Wertung je ein Befehl, Stop nur waehrend des Laufs")
    void rennSeiten() {
        Figurmenue.Rennlage ruht = new Figurmenue.Rennlage("Rennleiter Dietrich", "koppel",
                "Koppelrennen", "100 Mark", null, List.of(new Figurmenue.Platz("Ulrich",
                "1:02.300")), null, false);
        assertEquals(List.of("rennen nochmal", "rennen zurueck"),
                getippt(Figurmenue.rennen(ruht)));
        assertEquals(new Menuetafel.Ziel.Seite("ja-wertung"),
                Figurmenue.rennen(ruht).imFach(21).orElseThrow().ziel());
        Figurmenue.Rennlage faehrt = new Figurmenue.Rennlage("Rennleiter Dietrich", "koppel",
                "Koppelrennen", "100 Mark", "1:00.000", List.of(), null, true);
        assertEquals(List.of("rennen nochmal", "rennen zurueck", "rennen stop"),
                getippt(Figurmenue.rennen(faehrt)));
        assertEquals(List.of("rennen training koppel"), getippt(Figurmenue.trainingJa(ruht)));
        assertEquals(List.of("rennen wertung koppel"), getippt(Figurmenue.wertungJa(ruht)));
    }

    @Test
    @DisplayName("16 - O2 Jagdmeister und Stadtfuehrerin: vorhandene Befehle, Start als Seite")
    void jagdUndRundgang() {
        Menuetafel jagd = Figurmenue.jagd(new Figurmenue.Jagdlage("Jagdmeister Gottfried", 2, 5,
                null, null));
        assertEquals(List.of("jagd", "jagd tipp"), getippt(jagd));
        assertEquals(new Menuetafel.Ziel.Seite("jagd-start"),
                jagd.imFach(12).orElseThrow().ziel());
        assertEquals(List.of("rundgang", "rundgang an", "rundgang aus"),
                getippt(Figurmenue.rundgang("Stadtfuehrerin Gertrud")));
        assertEquals(new Menuetafel.Ziel.Seite("ja-neu"),
                Figurmenue.rundgang("Stadtfuehrerin Gertrud").imFach(16).orElseThrow().ziel());
        assertEquals(List.of("rundgang neu"),
                getippt(Figurmenue.rundgangJa("Stadtfuehrerin Gertrud")));
    }

    @Test
    @DisplayName("Spezialwerkzeuge [J5a]: Knopf nur beim Werkzeugschmied, Seite kauft, ersetzt, repariert")
    void werkzeugseite() {
        Menuetafel start = Schmiedmenue.seite(new Schmiedmenue.Lage("werkzeug", "X",
                Schmiedebuch.Stueck.leer(0), null, null, null, false, false, false, ""),
                Schmiedmenue.START, Long::toString);
        assertTrue(start.eintraege().stream().anyMatch(e -> e.ziel()
                .equals(new Menuetafel.Ziel.Seite(Schmiedmenue.WERKZEUGE))));
        Menuetafel waffen = Schmiedmenue.seite(new Schmiedmenue.Lage("waffen", "X",
                Schmiedebuch.Stueck.leer(0), null, null, null, false, false, false, ""),
                Schmiedmenue.START, Long::toString);
        assertFalse(waffen.eintraege().stream().anyMatch(e -> e.ziel()
                .equals(new Menuetafel.Ziel.Seite(Schmiedmenue.WERKZEUGE))));
        Menuetafel seite = Schmiedmenue.werkzeuge(lage("werkzeug", null), List.of(
                new Schmiedmenue.Werkzeug("laterne", "L", "t", "lantern", false, "1", "2", "",
                        0, 9),
                new Schmiedmenue.Werkzeug("sammelbeutel", "S", "t", "bundle", true, "1", "2",
                        "", 0, 9),
                new Schmiedmenue.Werkzeug("wuenschelrute", "W", "t", "stick", true, "1", "2",
                        "3", 4, 9)));
        List<Menuetafel.Ziel> ziele = seite.eintraege().stream().map(Menuetafel.Eintrag::ziel)
                .toList();
        assertTrue(ziele.contains(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_WKAUF + "laterne")));
        assertFalse(ziele.contains(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_WKAUF
                + "sammelbeutel")), "gekauft heisst: kein zweiter Kauf");
        assertTrue(ziele.contains(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_WERSATZ
                + "sammelbeutel")));
        assertFalse(ziele.contains(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_WREP
                + "sammelbeutel")), "heil: keine Reparatur");
        assertTrue(ziele.contains(new Menuetafel.Ziel.Seite(Schmiedmenue.JA_WREP
                + "wuenschelrute")));
        assertEquals("schmied werkzeug ersatz laterne bestaetigen",
                Schmiedmenue.werkzeugBefehl("ersatz", "laterne"));
    }

    @Test
    @DisplayName("R0 - Register: die alten Orte gemeldet, ein neuer Ort nur mit seinem Recht")
    void registerDerOrte() {
        Ortsmenues o = new Ortsmenues(null, null, id -> null, Figurenliste.Klaenge::vorgabe,
                null, (ticks, was) -> () -> { }, null);
        // Die alten Orte stehen im Register, je mit dem Recht aus Figurenliste - und es
        // sind GENAU die gebauten ohne die Schmiede (die haben ihren eigenen Weg).
        java.util.Map<String, String> erwartet = new java.util.TreeMap<>();
        for (String m : Figurenliste.GEBAUT) {
            if (!m.startsWith(Figurenliste.SCHMIED)) {
                erwartet.put(m, Figurenliste.recht(m));
            }
        }
        java.util.Map<String, String> gemeldet = new java.util.TreeMap<>();
        o.gemeldet().forEach((m, e) -> gemeldet.put(m, e.recht()));
        assertEquals(erwartet, gemeldet);
        // Dieselbe Antwort wie die feste Entscheidung - fuer jedes Recht und ohne.
        for (String m : erwartet.keySet()) {
            Figurenliste.Figur f = figur("x", m, "Meister Ulrich");
            for (Rechtefrage darf : List.<Rechtefrage>of(r -> true, r -> false,
                    r -> r.equals(erwartet.get(m)))) {
                assertEquals(Figurenliste.antwort(f, darf), o.antwort(f, darf), m);
            }
        }
        // Ein neuer Ort: vorher "kommt bald", gemeldet ein Menue nur mit SEINEM Recht.
        Figurenliste.Figur rolle = figur("w", "wappenrolle", "Herold Ulrich");
        assertEquals(Figurenliste.Antwort.BALD, o.antwort(rolle, r -> true));
        o.melde("wappenrolle", (wer, figur, seite) -> null, "freimarken.probe");
        assertEquals(Figurenliste.Antwort.MENUE,
                o.antwort(rolle, r -> r.equals("freimarken.probe")));
        assertEquals(Figurenliste.Antwort.NICHTS, o.antwort(rolle, r -> false));
        assertEquals(Figurenliste.Antwort.NICHTS,
                o.antwort(rolle, r -> r.equals("freimarken.schmied")));
        // Doppelt, ohne Recht, Schmied/Rennen/keins: Programmfehler beim Start.
        assertThrows(IllegalArgumentException.class,
                () -> o.melde("wappenrolle", (wer, figur, seite) -> null, "freimarken.x"));
        assertThrows(IllegalArgumentException.class,
                () -> o.melde("spenden", (wer, figur, seite) -> null, "freimarken.x"));
        assertThrows(IllegalArgumentException.class,
                () -> o.melde("auftragsbrett", (wer, figur, seite) -> null, " "));
        for (String vergeben : List.of("schmied-werkzeug", "rennen-koppel", "keins",
                "Gross")) {
            assertThrows(IllegalArgumentException.class,
                    () -> o.melde(vergeben, (wer, figur, seite) -> null, "freimarken.x"),
                    vergeben);
        }
        assertTrue(o.gemeldet().containsKey("wappenrolle"));
        assertFalse(o.gemeldet().containsKey("auftragsbrett"));
    }
}
