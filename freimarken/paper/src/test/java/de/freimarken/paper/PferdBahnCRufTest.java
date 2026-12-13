package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Zug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Rufen [09.12.2026, C8]: die Reihenfolge Pruefen - Erscheinen - Eintragen - Aufsitzen -
 * Buchen ohne Server, ueber die Naht {@link Begleiterwache.Erscheinen} und eine mitschreibende
 * Kasse. Kennungen ab 31og.
 */
@DisplayName("C8: das Pferd rufen und heimschicken")
class PferdBahnCRufTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final long PREIS = 50L;

    private Instant jetzt = Instant.parse("2026-12-09T12:00:00Z");
    private final Begleiterwache wache = new Begleiterwache(() -> jetzt, () -> 120,
            Logger.getLogger("probe"));
    private final List<String> mitschrift = new ArrayList<>();
    private final List<Pferd> erschienen = new ArrayList<>();
    private final Set<UUID> imRennen = new HashSet<>();
    private Begleiterwache.Rufwerte rufwerte = new Begleiterwache.Rufwerte(PREIS, 120L,
            List.of("altfurt", "kornmark"));
    private boolean aufsitzenKlappt = true;
    private boolean keinPlatz;
    private boolean ungewiss;
    private Optional<Pferdestand> stand = Optional.of(Pferdestand.neu(ANNA, "white", "none",
            jetzt));
    private final SpeicherKasse speicher = new SpeicherKasse(1000L);

    /** Die Kasse schreibt VOR dem Aufruf mit - auch ein werfender Aufruf ist sichtbar. */
    private final Kasse kasse = (Kasse) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {Kasse.class}, (eigen, m, a) -> {
                if (m.getName().equals("abbuchen")) {
                    mitschrift.add("abbuchen " + a[1] + " " + a[2]);
                    if (ungewiss) {
                        throw new Zug.Ungewiss(new RuntimeException("Netz"));
                    }
                }
                try {
                    return m.invoke(speicher, a);
                } catch (java.lang.reflect.InvocationTargetException w) {
                    throw w.getCause();
                }
            });

    /** Ein erschienenes Pferd - zaehlt remove, schreibt addPassenger mit. */
    final class Pferd {
        final String marke;
        int entfernt;
        final Entity wesen;

        Pferd(String marke) {
            this.marke = marke;
            UUID kennung = UUID.randomUUID();
            PersistentDataContainer daten = (PersistentDataContainer) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {PersistentDataContainer.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "has" -> Begleiterwache.MARKE.equals(a[0]);
                        case "get" -> Begleiterwache.MARKE.equals(a[0]) ? marke : null;
                        case "hashCode" -> 7;
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException("PDC." + m.getName());
                    });
            Entity[] selbst = new Entity[1];
            selbst[0] = (Entity) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {org.bukkit.entity.Horse.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getUniqueId" -> kennung;
                        case "getPersistentDataContainer" -> daten;
                        case "remove" -> {
                            entfernt++;
                            mitschrift.add("remove");
                            yield null;
                        }
                        case "addPassenger" -> {
                            mitschrift.add("addPassenger aktiv=" + wache.istAktiv(selbst[0]));
                            yield aufsitzenKlappt;
                        }
                        case "hashCode" -> kennung.hashCode();
                        case "equals" -> eigen == a[0];
                        case "toString" -> "Pferd " + marke;
                        default -> throw new UnsupportedOperationException(
                                "Horse." + m.getName());
                    });
            wesen = selbst[0];
        }
    }

    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(PferdBahnCRufTest.class.getClassLoader(),
                new Class<?>[] {art}, wer));
    }

    private static World welt(String name) {
        NamespacedKey schluessel = new NamespacedKey("freimarken", name);
        return attrappe(World.class, (eigen, m, a) -> switch (m.getName()) {
            case "getKey" -> schluessel;
            case "hashCode" -> 5;
            case "equals" -> eigen == a[0];
            default -> throw new UnsupportedOperationException("World." + m.getName());
        });
    }

    /** Anna in einer Welt, im Wasser oder nicht, in einem Fahrzeug oder nicht. */
    private static Player anna(String weltname, boolean wasser, Entity fahrzeug) {
        World w = welt(weltname);
        return attrappe(Player.class, (eigen, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> ANNA;
            case "getWorld" -> w;
            case "isInWater" -> wasser;
            case "getVehicle" -> fahrzeug;
            case "getName" -> "Anna";
            case "hashCode" -> ANNA.hashCode();
            case "equals" -> eigen == a[0];
            case "toString" -> "Anna";
            default -> throw new UnsupportedOperationException("Player." + m.getName());
        });
    }

    private Player anna() {
        return anna("altfurt", false, null);
    }

    {
        speicher.eroeffne(ANNA);
        markiertAnschliessen();
    }

    private Begleiterwache.Rufantwort rufe(Player wer) {
        return wache.rufe(wer);
    }

    /** Die Naht: ein Pferd mit genau der Marke, die rufe in der Ausstattung setzt. */
    private void markiertAnschliessen() {
        wache.gibRuf(new Begleiterwache.Rufanschluss(wer -> stand,
                () -> Pferdewerte.VORGABE, () -> rufwerte, n -> "freimarken:" + n,
                imRennen::contains, kasse, new Speicherzug(), (spieler, ausstattung) -> {
                    mitschrift.add("erscheine");
                    if (keinPlatz) {
                        return null;
                    }
                    String marke = ausstattungsMarke(ausstattung);
                    Pferd p = new Pferd(marke);
                    erschienen.add(p);
                    return p.wesen;
                }));
    }

    /** Liest die Marke, die die Ausstattung setzen wuerde - ueber ein mitschreibendes Pferd. */
    private static String ausstattungsMarke(java.util.function.Consumer<org.bukkit.entity.Horse>
                                                    ausstattung) {
        String[] marke = new String[1];
        PersistentDataContainer daten = attrappe(PersistentDataContainer.class,
                (eigen, m, a) -> {
                    if (m.getName().equals("set")) {
                        marke[0] = (String) a[2];
                        throw new Abbruch();
                    }
                    throw new UnsupportedOperationException("PDC." + m.getName());
                });
        org.bukkit.entity.Horse roh = attrappe(org.bukkit.entity.Horse.class,
                (eigen, m, a) -> switch (m.getName()) {
                    case "setPersistent" -> null;
                    case "getPersistentDataContainer" -> daten;
                    default -> throw new UnsupportedOperationException("Horse." + m.getName());
                });
        try {
            ausstattung.accept(roh);
        } catch (Abbruch fertig) {
            return marke[0];
        }
        throw new AssertionError("Die Ausstattung setzt keine Marke");
    }

    /** Bricht die Ausstattung nach dem Markieren ab - mehr braucht die Probe nicht. */
    private static final class Abbruch extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    // --- Block 1 ------------------------------------------------------------------------

    @Test
    @DisplayName("31og - Reihenfolge: erscheinen, eintragen VOR dem Aufsitzen, erst dann buchen")
    void reihenfolge() {
        var a = rufe(anna());
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, a.bescheid());
        assertEquals(List.of("erscheine", "addPassenger aktiv=true",
                "abbuchen 50 " + Buchungsgrund.PFERD_RUFEN), mitschrift);
        assertEquals(950L, speicher.guthaben(ANNA));
        assertEquals(1, wache.anzahlAktiv());
        assertTrue(wache.wartezeit(ANNA).isPresent(), "nach dem Ruf gilt die Abklingzeit");
    }

    @Test
    @DisplayName("31oh - Aufsitzen scheitert: das Pferd geht heim, nichts gebucht, keine Abklingzeit")
    void aufsitzenScheitert() {
        aufsitzenKlappt = false;
        var a = rufe(anna());
        assertEquals(Begleiterwache.Rufbescheid.AUFSITZEN_GESCHEITERT, a.bescheid());
        assertEquals(List.of("erscheine", "addPassenger aktiv=true", "remove"), mitschrift);
        assertEquals(1000L, speicher.guthaben(ANNA));
        assertEquals(0, wache.anzahlAktiv());
        assertTrue(wache.wartezeit(ANNA).isEmpty());
    }

    @Test
    @DisplayName("31oi - Abklingzeit: zweiter Ruf sofort -> Absage mit Restzeit, kein Erscheinen")
    void abklingzeit() {
        rufe(anna());
        mitschrift.clear();
        jetzt = jetzt.plusSeconds(30);
        var a = rufe(anna());
        assertEquals(Begleiterwache.Rufbescheid.WARTEN, a.bescheid());
        assertEquals(90L, a.warten().toSeconds());
        assertEquals(List.of(), mitschrift);
    }

    @Test
    @DisplayName("31oj - falsche Welt, Wasser, Rennen, fremdes Fahrzeug, kein Pferd: Absage, nichts erscheint")
    void absagen() {
        assertEquals(Begleiterwache.Rufbescheid.FALSCHE_WELT,
                rufe(anna("hochwald", false, null)).bescheid());
        assertEquals(Begleiterwache.Rufbescheid.WASSER,
                rufe(anna("altfurt", true, null)).bescheid());
        assertEquals(Begleiterwache.Rufbescheid.FAHRZEUG,
                rufe(anna("altfurt", false, new Pferd(null).wesen)).bescheid());
        imRennen.add(ANNA);
        assertEquals(Begleiterwache.Rufbescheid.RENNEN, rufe(anna()).bescheid());
        imRennen.clear();
        stand = Optional.empty();
        assertEquals(Begleiterwache.Rufbescheid.KEIN_PFERD, rufe(anna()).bescheid());
        assertEquals(List.of(), mitschrift);
        assertEquals(1000L, speicher.guthaben(ANNA));
        // Gegenbeispiel: dieselbe Anna in kornmark (zweite Ruf-Welt) darf.
        stand = Optional.of(Pferdestand.neu(ANNA, "white", "none", jetzt));
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN,
                rufe(anna("kornmark", false, null)).bescheid());
    }

    @Test
    @DisplayName("31ok - zweiter Ruf auf dem eigenen Begleiter: genau ein Wesen, die alte Generation geht heim")
    void zweitesRufen() {
        rufe(anna());
        Pferd erstes = erschienen.get(0);
        jetzt = jetzt.plusSeconds(121);
        var a = rufe(anna("altfurt", false, erstes.wesen));
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, a.bescheid());
        assertEquals(1, erstes.entfernt);
        assertEquals(1, wache.anzahlAktiv());
        assertTrue(wache.istAktiv(erschienen.get(1).wesen));
        assertEquals(900L, speicher.guthaben(ANNA));
    }

    @Test
    @DisplayName("31ol - Preis 0 bucht nicht; zu wenig Geld laesst nichts erscheinen; kein Platz bucht nicht")
    void preisNullUndGeld() {
        rufwerte = new Begleiterwache.Rufwerte(0L, 120L, List.of("altfurt"));
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, rufe(anna()).bescheid());
        assertFalse(mitschrift.stream().anyMatch(z -> z.startsWith("abbuchen")));
        assertEquals(1000L, speicher.guthaben(ANNA));
        wache.heim(ANNA, Begleiterwache.Grund.BEFEHL);
        jetzt = jetzt.plusSeconds(121);
        mitschrift.clear();
        rufwerte = new Begleiterwache.Rufwerte(5000L, 120L, List.of("altfurt"));
        assertEquals(Begleiterwache.Rufbescheid.ZU_WENIG_GELD, rufe(anna()).bescheid());
        assertEquals(List.of(), mitschrift);
        rufwerte = new Begleiterwache.Rufwerte(PREIS, 120L, List.of("altfurt"));
        keinPlatz = true;
        assertEquals(Begleiterwache.Rufbescheid.KEIN_PLATZ, rufe(anna()).bescheid());
        assertEquals(List.of("erscheine"), mitschrift);
        assertEquals(1000L, speicher.guthaben(ANNA));
    }

    @Test
    @DisplayName("31om - Buchung ungewiss: das Pferd bleibt, Abklingzeit gilt, Satz sagt vielleicht gebucht")
    void ungewiss() {
        ungewiss = true;
        var a = rufe(anna());
        assertEquals(Begleiterwache.Rufbescheid.UNGEWISS, a.bescheid());
        assertEquals(1, wache.anzahlAktiv());
        assertTrue(wache.wartezeit(ANNA).isPresent());
        PferdBefehle befehle = new PferdBefehle(wache, () -> rufwerte,
                Sprachprobe.spracheAusDemJar());
        assertTrue(text(befehle.antwort(a)).contains("vielleicht gebucht"));
    }

    @Test
    @DisplayName("31on - Steuerschuld sperrt das Rufen nicht: rufe fragt keine Steuersperre")
    void steuerschuldSperrtNicht() throws Exception {
        String text = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        int start = text.indexOf("Rufantwort rufe(Player spieler)");
        int ende = text.indexOf("\n    }\n", start);
        assertTrue(start > 0 && ende > start);
        String rufe = text.substring(start, ende);
        assertFalse(rufe.toLowerCase(java.util.Locale.ROOT).contains("steuer"));
        assertTrue(rufe.contains("Buchungsgrund.PFERD_RUFEN"));
    }

    @Test
    @DisplayName("31oo - /pferd heim ohne Pferd: Absage; mit Pferd: heim; ohne Zusatz eine Zeile mit beiden")
    void heimBefehl() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        PferdBefehle befehle = new PferdBefehle(wache, () -> rufwerte, sprache);
        assertEquals("Du hast gerade kein Pferd draussen.|", text(befehle.heim(anna())));
        rufe(anna());
        assertEquals("Dein Pferd ist zurueck im Stall.|", text(befehle.heim(anna())));
        assertEquals(1, erschienen.get(0).entfernt);
        assertEquals(0, wache.anzahlAktiv());
        String zeile = text(befehle.ueberblick());
        assertTrue(zeile.contains("/pferd rufen") && zeile.contains("/pferd heim")
                && zeile.contains(sprache.betrag(PREIS)), zeile);
        assertEquals(1, befehle.ueberblick().size());
    }

    @Test
    @DisplayName("31op - der Ruf ist angeschlossen: richteBahnCEin gibt ihn, /pferd ist gemeldet")
    void angeschlossen() throws Exception {
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int ein = plugin.indexOf("private void richteBahnCEin()");
        String bau = plugin.substring(ein, plugin.indexOf("\n    }\n", ein));
        assertTrue(bau.contains("begleiterwache.gibRuf(") && bau.contains("leitung.faehrt(wer)")
                && bau.contains("Begleiterwache::erscheineNeben"), "Ruf angeschlossen");
        assertTrue(plugin.contains("verzeichnis.register(pferdBefehle.pferd(),"),
                "/pferd gemeldet");
    }

    // --- Block 2: stall.rufen und stall.ruf-welten -------------------------------------

    private static org.bukkit.configuration.file.YamlConfiguration yaml(String text) {
        var datei = new org.bukkit.configuration.file.YamlConfiguration();
        try {
            datei.loadFromString(text);
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new AssertionError(kaputt);
        }
        return datei;
    }

    @Test
    @DisplayName("31oq - die ausgelieferte config.yml traegt genau die Rufvorgabe, ohne Klage")
    void ausgeliefert() {
        var datei = Sprachprobe.class.getResourceAsStream("/config.yml");
        var jar = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(datei, java.nio.charset.StandardCharsets.UTF_8));
        Stallliste.Ergebnis e = Stallliste.ausKonfiguration(jar);
        assertEquals(List.of(), e.klagen());
        assertEquals(Begleiterwache.Rufwerte.VORGABE, e.ruf());
        assertEquals(new Begleiterwache.Rufwerte(50L, 120L, List.of("altfurt", "grundstuecke",
                "freistaedte", "kornmark", "vogtei", "stollenberg")), e.ruf());
        assertTrue(e.bericht().contains("Stall rufen: 50 Mark, Abklingzeit 120 s, Welten"
                + " altfurt, grundstuecke, freistaedte, kornmark, vogtei, stollenberg"),
                e.bericht().toString());
    }

    @Test
    @DisplayName("31or - 0 gilt (frei, keine Abklingzeit); -1 und x klagen, es gilt die Vorgabe")
    void nullMinusEinsX() {
        Stallliste.Ergebnis frei = Stallliste.ausKonfiguration(yaml("""
                stall:
                  rufen: { preis: 0, abklingzeit-sekunden: 0 }
                  ruf-welten: [kornmark]
                """));
        assertEquals(new Begleiterwache.Rufwerte(0L, 0L, List.of("kornmark")), frei.ruf());
        assertFalse(String.join("\n", frei.klagen()).contains("rufen"), frei.klagen().toString());
        for (String falsch : List.of("-1", "x")) {
            Stallliste.Ergebnis e = Stallliste.ausKonfiguration(yaml("""
                    stall:
                      rufen: { preis: %s, abklingzeit-sekunden: %s }
                      ruf-welten: [kornmark]
                    """.formatted(falsch, falsch)));
            assertEquals(50L, e.ruf().preis(), falsch);
            assertEquals(120L, e.ruf().abklingzeitSekunden(), falsch);
            String alle = String.join("\n", e.klagen());
            assertTrue(alle.contains("stall.rufen.preis ")
                    && alle.contains("stall.rufen.abklingzeit-sekunden "), alle);
        }
    }

    @Test
    @DisplayName("31os - leere oder kaputte ruf-welten: Klage, es gilt die Vorgabe")
    void leereWelten() {
        for (String welten : List.of("[]", "[\"Alt Furt\"]", "keine-liste")) {
            Stallliste.Ergebnis e = Stallliste.ausKonfiguration(yaml("""
                    stall:
                      ruf-welten: %s
                    """.formatted(welten)));
            assertEquals(Begleiterwache.Rufwerte.VORGABE.welten(), e.ruf().welten(), welten);
            assertTrue(String.join("\n", e.klagen()).contains("stall.ruf-welten"),
                    welten + ": " + e.klagen());
        }
    }

    @Test
    @DisplayName("31ot - Neuladen: je geaendertem Rufpfad eine Zeile, uebernimmStall setzt Werte und Abklingzeit")
    void neuladezeilen() throws Exception {
        Begleiterwache.Rufwerte v = Begleiterwache.Rufwerte.VORGABE;
        assertEquals(List.of(), Stallliste.aenderungen(v, v));
        assertEquals(List.of("Neu geladen: stall.rufen.preis 50 -> 70.",
                "Neu geladen: stall.rufen.abklingzeit-sekunden 120 -> 0.",
                "Neu geladen: stall.ruf-welten " + v.welten() + " -> [kornmark]."),
                Stallliste.aenderungen(v, new Begleiterwache.Rufwerte(70L, 0L,
                        List.of("kornmark"))));
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int start = plugin.indexOf("private List<String> uebernimmStall(");
        String rumpf = plugin.substring(start, plugin.indexOf("\n    }\n", start));
        // [C10] Die Zeilen gehen ueber Stallliste.neuladezeilen in die Antwort.
        assertTrue(rumpf.contains("Stallliste.neuladezeilen(pferdewerte, liste.werte(),"
                + " rufwerte,")
                && rumpf.contains("rufwerte = liste.ruf();")
                && rumpf.contains("rufAbklingzeitSekunden = liste.ruf().abklingzeitSekunden();"),
                rumpf);
    }

    @Test
    @DisplayName("31qd - verletzt: Absage VOR dem Erscheinen, nichts gebucht, Satz nennt den Tierarzt")
    void verletztSagtAb() {
        stand = Optional.of(Pferdestand.neu(ANNA, "white", "none", jetzt).mitVerletzung(jetzt));
        var a = rufe(anna());
        assertEquals(Begleiterwache.Rufbescheid.VERLETZT, a.bescheid());
        assertEquals(List.of(), mitschrift);
        assertEquals(1000L, speicher.guthaben(ANNA));
        assertEquals(0, wache.anzahlAktiv());
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "eine Absage sperrt nicht");
        PferdBefehle befehle = new PferdBefehle(wache, () -> rufwerte,
                Sprachprobe.spracheAusDemJar());
        assertTrue(text(befehle.antwort(a)).contains("Bring es zum Tierarzt im Gestuet."),
                text(befehle.antwort(a)));
        assertTrue(text(befehle.verletzt()).contains("Bring es zum Tierarzt im Gestuet."));
        // Nach dem Tod gelten Abklingzeit UND verletzt - der Tierarzt kommt zuerst.
        wache.sperre(ANNA);
        assertEquals(Begleiterwache.Rufbescheid.VERLETZT, rufe(anna()).bescheid());
        // /pferd zeigt den Zustand: ohne Anschluss eine Zeile, verletzt zwei, gesund eine.
        assertEquals(1, befehle.ueberblick(ANNA).size());
        befehle.gibStand(wer -> stand);
        assertEquals(2, befehle.ueberblick(ANNA).size());
        assertTrue(text(befehle.ueberblick(ANNA)).contains("Dein Pferd ist verletzt."));
        stand = Optional.of(Pferdestand.neu(ANNA, "white", "none", jetzt));
        assertEquals(1, befehle.ueberblick(ANNA).size());
    }

    private static String text(List<Component> zeilen) {
        StringBuilder s = new StringBuilder();
        zeilen.forEach(z -> s.append(Sprachprobe.nurText(z)).append('|'));
        return s.toString();
    }

    // --- Hof-Stall [13.12.2026, O44n] ----------------------------------------------------

    @Test
    @DisplayName("44o-n5 - Hof-Stall: am eigenen Stall kein WARTEN, jeder Ruf bucht genau einmal")
    void hofstallOhneAbklingzeit() {
        boolean[] amStall = {false};
        wache.gibHofstall(wer -> amStall[0]);
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, rufe(anna()).bescheid());
        jetzt = jetzt.plusSeconds(30);
        // Abseits des Stalls: die Abklingzeit gilt wie immer, nichts erscheint, nichts gebucht.
        mitschrift.clear();
        assertEquals(Begleiterwache.Rufbescheid.WARTEN, rufe(anna()).bescheid());
        assertEquals(List.of(), mitschrift);
        // Am eigenen Stall: gerufen, das alte Pferd geht heim (nie zwei), EINE Buchung.
        amStall[0] = true;
        mitschrift.clear();
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, rufe(anna()).bescheid());
        assertEquals(List.of("erscheine", "remove", "addPassenger aktiv=true",
                "abbuchen 50 " + Buchungsgrund.PFERD_RUFEN), mitschrift);
        assertEquals(900L, speicher.guthaben(ANNA));
        assertEquals(1, wache.anzahlAktiv());
        assertTrue(wache.wartezeit(ANNA).isPresent(), "die Abklingzeit laeuft weiter");
        // Zurueck abseits des Stalls: WARTEN wie zuvor.
        amStall[0] = false;
        assertEquals(Begleiterwache.Rufbescheid.WARTEN, rufe(anna()).bescheid());
        assertEquals(900L, speicher.guthaben(ANNA));
    }

    @Test
    @DisplayName("44o-n6 - Hof-Stall: eine werfende Frage heisst kein Stall, verletzt bleibt verletzt")
    void hofstallFehlerUndVerletzt() {
        wache.gibHofstall(wer -> {
            throw new IllegalStateException("kalter Speicher");
        });
        rufe(anna());
        jetzt = jetzt.plusSeconds(30);
        mitschrift.clear();
        assertEquals(Begleiterwache.Rufbescheid.WARTEN, rufe(anna()).bescheid());
        assertEquals(List.of(), mitschrift);
        // Der Stall hebt nur die Abklingzeit auf - nie den Tierarzt.
        wache.gibHofstall(wer -> true);
        stand = Optional.of(Pferdestand.neu(ANNA, "white", "none", jetzt).mitVerletzung(jetzt));
        assertEquals(Begleiterwache.Rufbescheid.VERLETZT, rufe(anna()).bescheid());
        assertEquals(950L, speicher.guthaben(ANNA));
    }
}
