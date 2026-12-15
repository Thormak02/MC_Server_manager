package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Freistadtbuch;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Kanten aus Bahn B43: verlorene Auflage, stehende Shops bei der Kuendigung. */
class KantenB43Test {

    @Test
    @DisplayName("43b-6 Verlorene Auflage: jede Art (Teleporter, Ladenrecht, beides) durch die"
            + " echte Zeile der Vorlage, drei verschiedene Bilder, Mangel genannt")
    void jedeFolgeDurchDieEchteZeile() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Set<String> bilder = new HashSet<>();
        for (Freistadtbuch.Gattert gattert : Freistadtbuch.Gattert.values()) {
            String bild = Sprachprobe.bild(Freistadttext.auflageVerlorenZeilen(sprache,
                    "annastadt", Freistadtbuch.Auflage.OHNE_BUERGER, gattert));
            assertTrue(bild.contains("annastadt erfuellt die Auflage nicht mehr"), bild);
            assertTrue(bild.contains("Es fehlt: ein vergebenes Grundstueck."), bild);
            bilder.add(bild);
        }
        assertEquals(3, bilder.size(), "jede Art sagt etwas anderes");
    }

    @Test
    @DisplayName("43b-7 Kuendigung an Shops gescheitert: die Absage nennt Laden und Orte;"
            + " ohne Orte bleibt die allgemeine Stoerung")
    void kuendigungNenntDieShops() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        String mit = Sprachprobe.bild(Miettext.kuendigenZeilen(sprache,
                new Mietbuch.Kuendigung(Mietbuch.Bescheid.GESTOERT, "halle-1", 0L, "3/71/5")));
        assertTrue(mit.contains("halle-1 ist noch nicht gekuendigt"), mit);
        assertTrue(mit.contains("3/71/5"), mit);
        String ohne = Sprachprobe.bild(Miettext.kuendigenZeilen(sprache,
                new Mietbuch.Kuendigung(Mietbuch.Bescheid.GESTOERT, null, 0L)));
        assertEquals(Sprachprobe.bild(sprache.bau(MietSatz.ABSAGE_GESTOERT, 1L,
                Einsatz.keine())), ohne);
    }

    private static int zaehle(String text, String muster) {
        int n = 0;
        for (int i = text.indexOf(muster); i >= 0; i = text.indexOf(muster, i + 1)) {
            n++;
        }
        return n;
    }

    @Test
    @DisplayName("43b-8 Verdrahtung: Takt der Einladungen im Plugin, Meldung der verlorenen"
            + " Auflage nach Kauf UND Aufloesen, Stand davor an beiden Stellen")
    void verdrahtung() {
        java.nio.file.Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        String plugin = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("FreimarkenPlugin.java")));
        assertEquals(1, zaehle(plugin, "neu.raeumeAbgelaufeneAb()"), "Takt der Einladungen");
        int stelle = plugin.indexOf("neu.raeumeAbgelaufeneAb()");
        assertTrue(plugin.substring(Math.max(0, stelle - 120), stelle)
                .contains("runTaskTimer(this, () -> {"), "im runTaskTimer");
        // [N48] Die verlorene Auflage erkennt seit dem 13.12.2026 das Freistadtbuch an EINER
        // Stelle: Grundstuecksbuch.kaufe und loeseAuf fragen seine Wache vor und nach der Tat
        // (Proben in StadthinweisBahnN48Test), das Plugin haengt sie ein. Die Befehle haben
        // keinen eigenen Weg mehr dazu.
        String freistadt = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("FreistadtBefehle.java")));
        assertEquals(0, zaehle(freistadt, "meldeAuflageVerloren("), "kein zweiter Weg");
        assertEquals(0, zaehle(freistadt, "auflageVorher("), "kein zweiter Weg");
        assertEquals(1, zaehle(plugin,
                "grundstuecksbuch.gibAuflagenwache(freistadtbuch.auflagenwache())"),
                "die Wache haengt am Grundstuecksbuch");
        String buendnis = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("BuendnisBefehle.java")));
        assertEquals(1, zaehle(buendnis, "b.besitzerNachziehen(staedte, wer)"));
    }

    @Test
    @DisplayName("43b-10 Schildnachzug verdrahtet: Datei im Plugin, Start-Abarbeitung nach"
            + " der Anmeldung, Tagesgebuehr-Lauf angeschlossen, kein Merker im Speicher")
    void schildnachzugVerdrahtet() {
        java.nio.file.Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        String plugin = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("FreimarkenPlugin.java")));
        assertEquals(1, zaehle(plugin, "resolve(\"schild-nachzug.txt\")"), "Datei");
        int anmeldung = plugin.indexOf("registerEvents(shopfolge, this)");
        int fuellen = plugin.indexOf("gefunden = shopablage.fuellen();");
        int start = plugin.indexOf("shopfolge.beimStart()");
        assertEquals(1, zaehle(plugin, "shopfolge.beimStart()"));
        assertTrue(anmeldung > 0 && start > anmeldung, "Start nach der Anmeldung");
        assertTrue(fuellen > 0 && start > fuellen, "Start erst nach dem Fuellen der Ablage");
        assertEquals(1, zaehle(plugin, "ladengebuehrlauf.mitSchildnachzug("
                + "shopfolge::nachziehen)"), "Tagesgebuehr-Lauf angeschlossen");
        String folge = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("Shopfolge.java")));
        assertEquals(1, zaehle(folge, "nachzug.imChunk("), "beim Chunkladen aus der Datei");
        assertTrue(!folge.contains("HashMap"), "kein Merker nur im Arbeitsspeicher");
        String lauf = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("Ladengebuehrlauf.java")));
        assertEquals(1, zaehle(lauf, "schildnachzug.accept(shop)"), "Abbau meldet das Schild");
    }

    @Test
    @DisplayName("43b-n5 Stadtende und Aufloesen an Shops gescheitert: der Satz nennt die Orte;"
            + " ohne Orte bleibt der allgemeine")
    void endeUndAufloesenNennenDieShops() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Freistadtbuch.Endeentscheid gestoert = new Freistadtbuch.Endeentscheid(
                Freistadtbuch.Endebescheid.GESTOERT, java.util.Optional.empty(), 0L, 0L);
        String mit = Sprachprobe.bild(Freistadttext.endeZeilen(sprache, gestoert, "",
                "3/71/5, 6/71/5"));
        assertTrue(mit.contains("3/71/5, 6/71/5"), mit);
        assertTrue(mit.contains("Kistenshops"), mit);
        assertEquals(Sprachprobe.bild(sprache.bau(FreistadtSatz.AUFGABE_GING_NICHT, 1L,
                Einsatz.keine())), Sprachprobe.bild(Freistadttext.endeZeilen(sprache,
                gestoert, "", "")));
        assertEquals(Sprachprobe.bild(Freistadttext.endeZeilen(sprache, gestoert, "")),
                Sprachprobe.bild(Freistadttext.endeZeilen(sprache, gestoert, "", "")));
        de.freimarken.kern.Grundstuecksbuch.Entscheid auf =
                new de.freimarken.kern.Grundstuecksbuch.Entscheid(
                        de.freimarken.kern.Grundstuecksbuch.Bescheid.GESTOERT,
                        java.util.Optional.empty(), 4, 0L, 0L);
        String g = Sprachprobe.bild(Freistadttext.aufgeloestZeilen(sprache, auf, 64, 0L,
                "3/71/5"));
        assertEquals(mit.replace("3/71/5, 6/71/5", "3/71/5"), g);
        assertEquals(Sprachprobe.bild(Freistadttext.aufgeloestZeilen(sprache, auf, 64, 0L)),
                Sprachprobe.bild(Freistadttext.aufgeloestZeilen(sprache, auf, 64, 0L, "")));
        // Kein GESTOERT: Orte aendern nichts (sie kommen dort nie an).
        Freistadtbuch.Endeentscheid fremd = new Freistadtbuch.Endeentscheid(
                Freistadtbuch.Endebescheid.FREMDE_STADT, java.util.Optional.empty(), 0L, 0L);
        assertEquals(Sprachprobe.bild(Freistadttext.endeZeilen(sprache, fremd, "")),
                Sprachprobe.bild(Freistadttext.endeZeilen(sprache, fremd, "", "1/2/3")));
    }

    private static de.freimarken.kern.Shopabbau.Welt keineKiste(java.util.List<String> weg) {
        return new de.freimarken.kern.Shopabbau.Welt() {
            @Override
            public de.freimarken.kern.Shopabbau.Kiste kiste(String w, int x, int y, int z) {
                return null;
            }

            @Override
            public void schildWeg(String w, int x, int y, int z) {
                weg.add(x + "/" + y + "/" + z);
            }
        };
    }

    @Test
    @DisplayName("43b-n6 Ladenshops als Anschluss: stehend nennt die Shops im Raum; /shop"
            + " loesen loescht bei fehlender Kiste genau diese Eintraege ohne Fach")
    void ladenshopsStehendUndLoesen() {
        de.freimarken.kern.Ladenverzeichnis verzeichnis =
                de.freimarken.kern.Ladenverzeichnis.ausEinheiten(java.util.List.of(
                        new de.freimarken.kern.Ladeneinheit("A1",
                                new de.freimarken.kern.Quader(0, 70, 0, 9, 75, 9), 1, 70, 1)));
        de.freimarken.kern.SpeicherShops ablage = new de.freimarken.kern.SpeicherShops();
        java.util.UUID wem = java.util.UUID.randomUUID();
        ablage.schreibe(new de.freimarken.kern.Kistenshop("w", 3, 71, 5, 4, 71, 5, wem,
                16, 100L, 80L, new de.freimarken.kern.Warenprobe("Stein", "x"),
                java.util.Set.of()));
        ablage.schreibe(new de.freimarken.kern.Kistenshop("w", 20, 71, 5, 21, 71, 5, wem,
                16, 100L, 80L, new de.freimarken.kern.Warenprobe("Stein", "x"),
                java.util.Set.of()));
        de.freimarken.kern.SpeicherAbholfach fach = new de.freimarken.kern.SpeicherAbholfach();
        java.util.List<String> schilderWeg = new java.util.ArrayList<>();
        Ladenshops laden = new Ladenshops(verzeichnis, "w", () -> ablage, fach,
                new de.freimarken.kern.Speicherzug(), keineKiste(schilderWeg),
                java.time.Clock.systemUTC(), java.util.logging.Logger.getLogger("43b-n6"));
        de.freimarken.kern.Shopabbau.Anschluss anschluss = laden;
        assertEquals("3/71/5", Ladenshops.orte(anschluss.stehend(
                (w, x, y, z) -> "w".equals(w) && x < 10)));
        de.freimarken.kern.Shopabbau.Loesung l = laden.loese("w", 4, 71, 5, "Team");
        assertEquals(new de.freimarken.kern.Shopabbau.Loesung(0, 1, 0, l.shops()), l);
        assertEquals(1, l.shops().size());
        assertEquals(null, ablage.anDemSchild("w", 3, 71, 5));
        assertTrue(ablage.anDemSchild("w", 20, 71, 5) != null, "der andere bleibt");
        assertEquals(java.util.List.of("3/71/5"), schilderWeg);
        assertEquals(0, fach.anzahlFuer(wem), "kein Inhalt nachweisbar - nichts ins Fach");
        // Ungelesen: null (Stoerungssatz), nichts geschieht.
        Ladenshops ungelesen = new Ladenshops(verzeichnis, "w", () -> null, fach,
                new de.freimarken.kern.Speicherzug(), keineKiste(schilderWeg),
                java.time.Clock.systemUTC(), java.util.logging.Logger.getLogger("43b-n6"));
        assertEquals(null, ungelesen.loese("w", 21, 71, 5, "Team"));
        assertTrue(ungelesen.stehend((w, x, y, z) -> true).isEmpty());
    }

    @Test
    @DisplayName("43b-n7 Verdrahtung: Orte bei Stadtende (aufgeben UND raeumen), Aufloesen und"
            + " Parzelle; Ladenshops als Anschluss an allen drei Buechern; /shop loesen")
    void verdrahtungNacharbeit() {
        java.nio.file.Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        String freistadt = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("FreistadtBefehle.java")));
        assertEquals(2, zaehle(freistadt, "stehendeOrte(entscheid)"), "aufgeben + raeumen");
        assertEquals(1, zaehle(freistadt, "private String stehendeOrte("), "Definition");
        assertEquals(1, zaehle(freistadt, "grundstuecksbuch.stehendeShops("), "Aufloesen");
        String parzelle = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("ParzellenBefehle.java")));
        assertEquals(1, zaehle(parzelle, "buch.stehendeShops("), "Parzelle aufgeben");
        String plugin = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("FreimarkenPlugin.java")));
        assertEquals(3, zaehle(plugin, ".gibShopabbau(ladenshops);"), "drei Buecher");
        assertEquals(0, zaehle(plugin, "ladenshops::raeume"),
                "Methodenreferenz verloere stehend()");
        assertEquals(1, zaehle(plugin, "ladenshopsTeam = ladenshops;"));
        assertEquals(1, zaehle(plugin, ".mitLoeser("));
        String shop = Quellen.ohneKommentare(Quellen.text(
                ordner.resolve("ShopBefehle.java")));
        assertEquals(2, zaehle(shop, "-> loesen("), "Frage + bestaetigen");
        assertTrue(shop.contains("hasPermission(BundBefehle.RECHT_VERWALTEN)"), "Teamrecht");
    }
}
