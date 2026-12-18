package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kasse;
import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Runde 53, Bahn R [18.12.2026] - das eigene Stallpferd reist mit (Plan 4.3).
 *
 * <p>Drei Lagen, und jede mit eigenen Attrappen: die reine Tafel {@link Reise#mitreise(
 * boolean, boolean, boolean, boolean)}; die Wache mit dem Erscheinen als Naht (dieselbe Form
 * wie {@code PferdBahnCRufTest}) - einstallen, ohne Preis wiederkommen, die Riegel; und die
 * Reise mit einem mitschreibenden {@link Reise.Stallpferd} vor und nach dem Sprung. Der
 * Sprung selbst liegt hinter {@code Reise.pruefe} (Bodenfrage, ohne Server nicht
 * erreichbar) - seine Reihenfolge haelt die Quelltextprobe 53r-12 fest. Kennungen 53r-.
 */
@DisplayName("R53: das Stallpferd reist mit")
class ReittierBahnR53Test {

    private static final UUID ANNA = UUID.randomUUID();
    private static final long PREIS = 50L;
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    // --- Lage 1: die Tafel ---------------------------------------------------------------

    @Test
    @DisplayName("53r-1 Tafel: sitzt / eigenes Pferd / Ziel Ruf-Welt / Rennen ->"
            + " ZU_FUSS, ABLEHNEN, MITNEHMEN, EINSTALLEN")
    void tafel() {
        StringBuilder gefunden = new StringBuilder();
        boolean[] beide = {false, true};
        for (boolean sitzt : beide) {
            for (boolean eigenes : beide) {
                for (boolean stallwelt : beide) {
                    for (boolean rennen : beide) {
                        gefunden.append(sitzt ? "S" : "-").append(eigenes ? "E" : "-")
                                .append(stallwelt ? "W" : "-").append(rennen ? "R" : "-")
                                .append(" -> ")
                                .append(Reise.mitreise(sitzt, eigenes, stallwelt, rennen))
                                .append('\n');
                    }
                }
            }
        }
        assertEquals("""
                ---- -> ZU_FUSS
                ---R -> ZU_FUSS
                --W- -> ZU_FUSS
                --WR -> ZU_FUSS
                -E-- -> ZU_FUSS
                -E-R -> ZU_FUSS
                -EW- -> ZU_FUSS
                -EWR -> ZU_FUSS
                S--- -> ABLEHNEN
                S--R -> ABLEHNEN
                S-W- -> ABLEHNEN
                S-WR -> ABLEHNEN
                SE-- -> EINSTALLEN
                SE-R -> EINSTALLEN
                SEW- -> MITNEHMEN
                SEWR -> EINSTALLEN
                """, gefunden.toString(), "Nur das eigene Pferd in eine Ruf-Welt ohne Rennen"
                + " kommt mit; ein fremdes Reittier bleibt eine Absage; zu Fuss geschieht nichts");
    }

    // --- Lage 2: die Wache ---------------------------------------------------------------

    private Instant jetzt = Instant.parse("2026-12-18T12:00:00Z");
    private final Begleiterwache wache = new Begleiterwache(() -> jetzt, () -> 120,
            Logger.getLogger("probe"));
    private final List<String> mitschrift = new ArrayList<>();
    private final List<Pferd> erschienen = new ArrayList<>();
    private final Set<UUID> imRennen = new HashSet<>();
    private final Begleiterwache.Rufwerte rufwerte = new Begleiterwache.Rufwerte(PREIS, 120L,
            List.of("altfurt", "kornmark"));
    private boolean aufsitzenKlappt = true;
    private boolean keinPlatz;
    private Optional<Pferdestand> stand = Optional.of(Pferdestand.neu(ANNA, "white", "none",
            jetzt));
    private final SpeicherKasse speicher = new SpeicherKasse(1000L);

    /** Die Kasse schreibt jede Abbuchung mit. */
    private final Kasse kasse = (Kasse) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {Kasse.class}, (eigen, m, a) -> {
                if (m.getName().equals("abbuchen")) {
                    mitschrift.add("abbuchen " + a[1]);
                }
                try {
                    return m.invoke(speicher, a);
                } catch (java.lang.reflect.InvocationTargetException w) {
                    throw w.getCause();
                }
            });

    /** Anna - Welt, Wasser, Fahrzeug und Anwesenheit veraenderlich. */
    private World annasWelt = welt("altfurt");
    private boolean imWasser;
    private Entity fahrzeug;
    private boolean online = true;
    /** Meldet das Absteigen ein Ereignis an die Wache (wie im Spiel)? */
    private boolean absteigenMeldet;
    private final List<String> gelesen = new ArrayList<>();

    private final Player anna = attrappe(Player.class, (eigen, m, a) -> switch (m.getName()) {
        case "getUniqueId" -> ANNA;
        case "getWorld" -> annasWelt;
        case "isInWater" -> imWasser;
        case "getVehicle" -> fahrzeug;
        case "leaveVehicle" -> {
            mitschrift.add("leaveVehicle");
            Entity war = fahrzeug;
            fahrzeug = null;
            if (absteigenMeldet && war != null) {
                wache.beimAbsteigen(absteigen((Player) eigen, war));
            }
            yield war != null;
        }
        case "isOnline" -> online;
        case "hasPermission" -> false;
        case "getName" -> "Anna";
        case "sendMessage" -> {
            gelesen.add(Sprachprobe.bild((Component) a[0]));
            yield null;
        }
        case "hashCode" -> ANNA.hashCode();
        case "equals" -> eigen == a[0];
        case "toString" -> "Anna";
        default -> throw new UnsupportedOperationException("Player." + m.getName());
    });

    @SuppressWarnings({"deprecation", "removal"})
    private static EntityDismountEvent absteigen(Player wer, Entity pferd) {
        return new EntityDismountEvent(wer, pferd);
    }

    /** Ein erschienenes Pferd - zaehlt remove, schreibt addPassenger mit, traegt Leben. */
    final class Pferd {
        int entfernt;
        double leben = 20.0;
        final Entity wesen;

        Pferd(String marke) {
            UUID kennung = UUID.randomUUID();
            PersistentDataContainer daten = attrappe(PersistentDataContainer.class,
                    (eigen, m, a) -> switch (m.getName()) {
                        case "has" -> marke != null && Begleiterwache.MARKE.equals(a[0]);
                        case "get" -> Begleiterwache.MARKE.equals(a[0]) ? marke : null;
                        case "hashCode" -> 7;
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException("PDC." + m.getName());
                    });
            Entity[] selbst = new Entity[1];
            selbst[0] = attrappe(Horse.class, (eigen, m, a) -> switch (m.getName()) {
                case "getUniqueId" -> kennung;
                case "getPersistentDataContainer" -> daten;
                case "getHealth" -> leben;
                case "remove" -> {
                    entfernt++;
                    mitschrift.add("remove");
                    yield null;
                }
                case "addPassenger" -> {
                    mitschrift.add("addPassenger aktiv=" + wache.istAktiv(selbst[0]));
                    if (aufsitzenKlappt) {
                        fahrzeug = selbst[0];
                    }
                    yield aufsitzenKlappt;
                }
                case "hashCode" -> kennung.hashCode();
                case "equals" -> eigen == a[0];
                case "toString" -> "Pferd " + marke;
                default -> throw new UnsupportedOperationException("Horse." + m.getName());
            });
            wesen = selbst[0];
        }
    }

    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(ReittierBahnR53Test.class.getClassLoader(),
                new Class<?>[] {art}, wer));
    }

    private static World welt(String name) {
        NamespacedKey schluessel = new NamespacedKey("freimarken", name);
        return attrappe(World.class, (eigen, m, a) -> switch (m.getName()) {
            case "getKey", "key" -> schluessel;
            case "hashCode" -> name.hashCode();
            case "equals" -> eigen == a[0];
            case "toString" -> "Welt " + name;
            default -> throw new UnsupportedOperationException("World." + m.getName());
        });
    }

    {
        speicher.eroeffne(ANNA);
        wache.gibRuf(new Begleiterwache.Rufanschluss(wer -> stand,
                () -> Pferdewerte.VORGABE, () -> rufwerte, n -> "freimarken:" + n,
                imRennen::contains, kasse, new Speicherzug(), (spieler, ausstattung) -> {
                    mitschrift.add("erscheine");
                    if (keinPlatz) {
                        return null;
                    }
                    Pferd p = new Pferd(ausstattungsMarke(ausstattung));
                    erschienen.add(p);
                    return p.wesen;
                }));
    }

    /** Liest die Marke, die die Ausstattung setzt - ueber ein mitschreibendes Roh-Pferd. */
    private static String ausstattungsMarke(Consumer<Horse> ausstattung) {
        String[] marke = new String[1];
        PersistentDataContainer daten = attrappe(PersistentDataContainer.class,
                (eigen, m, a) -> {
                    if (m.getName().equals("set")) {
                        marke[0] = (String) a[2];
                        throw new Abbruch();
                    }
                    throw new UnsupportedOperationException("PDC." + m.getName());
                });
        Horse roh = attrappe(Horse.class, (eigen, m, a) -> switch (m.getName()) {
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

    /** Anna ruft ihr Pferd (50 Mark, Abklingzeit) und sitzt darauf - der Ausgangszustand. */
    private Pferd gerufenUndImSattel() {
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, wache.rufe(anna).bescheid());
        Pferd p = erschienen.get(erschienen.size() - 1);
        assertEquals(p.wesen, fahrzeug, "sie sitzt auf");
        mitschrift.clear();
        return p;
    }

    @Test
    @DisplayName("53r-2 reitetEigenes nur auf dem eigenen gerufenen Pferd - nicht zu Fuss, nicht"
            + " auf einem fremden markierten, nicht auf einem wilden; Ruf-Welten und Rennen")
    void reitetEigenes() {
        assertFalse(wache.reitetEigenes(anna), "zu Fuss");
        gerufenUndImSattel();
        assertTrue(wache.reitetEigenes(anna));
        fahrzeug = new Pferd(Begleiterwache.marke(UUID.randomUUID(), "x-1")).wesen;
        assertFalse(wache.reitetEigenes(anna), "fremdes markiertes Pferd");
        fahrzeug = new Pferd(null).wesen;
        assertFalse(wache.reitetEigenes(anna), "wildes / echtes gezaehmtes Pferd");
        assertTrue(wache.stallwelt(welt("kornmark")));
        assertFalse(wache.stallwelt(welt("hochwald")));
        assertFalse(wache.stallwelt(null));
        assertFalse(wache.imRennen(anna));
        imRennen.add(ANNA);
        assertTrue(wache.imRennen(anna));
    }

    @Test
    @DisplayName("53r-3 einstallen: absteigen, dann heim - genau EIN remove, das Leben zurueck,"
            + " nichts gebucht, die Abklingzeit des Rufs laeuft unveraendert weiter")
    void einstallen() {
        Pferd p = gerufenUndImSattel();
        long nachRuf = wache.wartezeit(ANNA).orElseThrow().toSeconds();
        p.leben = 7.5;
        assertEquals(7.5, wache.stalleEin(anna));
        assertEquals(List.of("leaveVehicle", "remove"), mitschrift);
        assertEquals(0, wache.anzahlAktiv());
        assertEquals(950L, speicher.guthaben(ANNA), "nur der Ruf selbst kostete");
        assertEquals(nachRuf, wache.wartezeit(ANNA).orElseThrow().toSeconds());
        // Wie im Spiel: Das Absteigen meldet Riegel 16, der stallt ein - das heim der Reise
        // danach ist leer. Kein zweites remove, keine Verdopplung.
        mitschrift.clear();
        Pferd q = gerufenNachAblauf();
        absteigenMeldet = true;
        assertEquals(20.0, wache.stalleEin(anna));
        assertEquals(List.of("leaveVehicle", "remove"), mitschrift);
        assertEquals(1, q.entfernt);
        assertEquals(0, wache.anzahlAktiv());
    }

    /** Ein zweiter Ruf nach Ablauf der Abklingzeit - Anna sitzt wieder auf. */
    private Pferd gerufenNachAblauf() {
        jetzt = jetzt.plusSeconds(121);
        return gerufenUndImSattel();
    }

    @Test
    @DisplayName("53r-4 wiederkommen: dieselbe Reihenfolge wie der Ruf (erscheinen, eintragen,"
            + " aufsitzen), aber KEIN Preis, keine neue Abklingzeit, keine Kampfsperre")
    void wiederkommenOhnePreis() {
        gerufenUndImSattel();
        wache.stalleEin(anna);
        jetzt = jetzt.plusSeconds(10);
        Kampfmerker merker = new Kampfmerker(() -> jetzt, () -> 15);
        wache.gibKampf(merker);
        merker.merke(ANNA, jetzt);
        annasWelt = welt("kornmark");
        mitschrift.clear();
        assertEquals(Begleiterwache.Rufbescheid.GERUFEN, wache.begleite(anna, 7.5));
        assertEquals(List.of("erscheine", "addPassenger aktiv=true"), mitschrift,
                "kein abbuchen");
        assertEquals(950L, speicher.guthaben(ANNA));
        assertEquals(110L, wache.wartezeit(ANNA).orElseThrow().toSeconds(),
                "die Abklingzeit des Rufs laeuft weiter - nicht neu gesetzt");
        assertEquals(1, wache.anzahlAktiv());
        assertTrue(wache.reitetEigenes(anna), "sie sitzt wieder auf dem eigenen Pferd");
        // Gegenbeispiel: Ein NEUER Ruf waere im Kampf abgesagt.
        assertEquals(Begleiterwache.Rufbescheid.KAMPF, wache.rufe(anna).bescheid());
    }

    @Test
    @DisplayName("53r-5 wiederkommen sagt ab wie der Ruf: falsche Welt, Wasser, Rennen, verletzt,"
            + " kein Pferd, kein Platz, Aufsitzen scheitert - nie gebucht, nie zwei Pferde")
    void wiederkommenAbsagen() {
        gerufenUndImSattel();
        wache.stalleEin(anna);
        mitschrift.clear();
        annasWelt = welt("hochwald");
        assertEquals(Begleiterwache.Rufbescheid.FALSCHE_WELT, wache.begleite(anna, 7.5));
        annasWelt = welt("kornmark");
        imWasser = true;
        assertEquals(Begleiterwache.Rufbescheid.WASSER, wache.begleite(anna, 7.5));
        imWasser = false;
        imRennen.add(ANNA);
        assertEquals(Begleiterwache.Rufbescheid.RENNEN, wache.begleite(anna, 7.5));
        imRennen.clear();
        Optional<Pferdestand> gesund = stand;
        stand = Optional.of(gesund.orElseThrow().mitVerletzung(jetzt));
        assertEquals(Begleiterwache.Rufbescheid.VERLETZT, wache.begleite(anna, 7.5));
        stand = Optional.empty();
        assertEquals(Begleiterwache.Rufbescheid.KEIN_PFERD, wache.begleite(anna, 7.5));
        stand = gesund;
        assertEquals(List.of(), mitschrift, "keine Absage laesst etwas erscheinen");
        keinPlatz = true;
        assertEquals(Begleiterwache.Rufbescheid.KEIN_PLATZ, wache.begleite(anna, 7.5));
        assertFalse(wache.holeHervor(anna, 7.5));
        keinPlatz = false;
        mitschrift.clear();
        aufsitzenKlappt = false;
        assertEquals(Begleiterwache.Rufbescheid.AUFSITZEN_GESCHEITERT,
                wache.begleite(anna, 7.5));
        assertEquals(List.of("erscheine", "addPassenger aktiv=true", "remove"), mitschrift);
        assertEquals(0, wache.anzahlAktiv(), "es ging wieder heim");
        assertEquals(950L, speicher.guthaben(ANNA));
        // Ohne Rufanschluss: nichts.
        Begleiterwache ohne = new Begleiterwache(() -> jetzt, () -> 0, Logger.getLogger("p"));
        assertEquals(Begleiterwache.Rufbescheid.AUS, ohne.begleite(anna, 1.0));
        assertFalse(ohne.stallwelt(welt("altfurt")));
    }

    @Test
    @DisplayName("53r-6 das Leben von vorher: kleiner als voll -> gesetzt; NaN (Ruf), 0 oder"
            + " voll -> nichts, es bleibt das volle aus statte")
    void lebenNachReise() {
        List<Double> gesetzt = new ArrayList<>();
        Horse pferd = attrappe(Horse.class, (eigen, m, a) -> {
            if (m.getName().equals("setHealth")) {
                gesetzt.add((Double) a[0]);
                return null;
            }
            throw new UnsupportedOperationException("Horse." + m.getName());
        });
        Begleiterwache.lebenNachReise(pferd, 7.5, 20.0);
        Begleiterwache.lebenNachReise(pferd, Double.NaN, 20.0);
        Begleiterwache.lebenNachReise(pferd, 0.0, 20.0);
        Begleiterwache.lebenNachReise(pferd, 20.0, 20.0);
        Begleiterwache.lebenNachReise(pferd, 25.0, 20.0);
        assertEquals(List.of(7.5), gesetzt);
    }

    // --- Lage 3: die Reise mit einem mitschreibenden Stallpferd ---------------------------

    private boolean eigenesPferd = true;
    private boolean rennen;
    private boolean kommtWieder = true;
    private boolean hervorWirft;
    private final Set<World> rufwelten = new HashSet<>();

    private final Reise.Stallpferd stallpferd = new Reise.Stallpferd() {
        @Override
        public boolean reitetEigenes(Player spieler) {
            return eigenesPferd;
        }

        @Override
        public boolean stallwelt(World w) {
            return rufwelten.contains(w);
        }

        @Override
        public boolean imRennen(Player spieler) {
            return rennen;
        }

        @Override
        public double stalleEin(Player spieler) {
            mitschrift.add("stalleEin");
            return 7.5;
        }

        @Override
        public boolean holeHervor(Player spieler, double leben) {
            mitschrift.add("holeHervor " + leben);
            if (hervorWirft) {
                throw new IllegalStateException("Chunk");
            }
            return kommtWieder;
        }
    };

    private static final String IM_STALL =
            "&#e3c57eDein Pferd ist im Stall - rufe es mit /pferd rufen.";

    private Reise reise() {
        Reise r = new Reise(Logger.getLogger("ReittierBahnR53Test"), new Rueckweg(),
                new Aufwaermzeit(null, SPRACHE), SPRACHE, (wer, w) -> Optional.empty(), null,
                () -> Reisekostenwerte.FREI, "altfurt");
        r.mitFaden(new Reise.Faden() {
            @Override
            public boolean imHauptfaden() {
                return true;
            }

            @Override
            public void reiheEin(Runnable auftrag) {
                throw new AssertionError("im Hauptfaden wird nichts eingereiht");
            }
        });
        r.gibStallpferd(stallpferd);
        return r;
    }

    private final World kornmark = welt("kornmark");
    private final World hochwald = welt("hochwald");

    {
        rufwelten.add(kornmark);
    }

    private void imSattel() {
        fahrzeug = new Pferd(Begleiterwache.marke(ANNA, "x-1")).wesen;
    }

    @Test
    @DisplayName("53r-7 Sprung in eine Ruf-Welt: einstallen VOR, wiederkommen NACH dem Sprung,"
            + " mit dem Leben von vorher; der Rueckruf der Reise kommt danach, genau einmal")
    void mitnehmen() {
        Reise r = reise();
        imSattel();
        assertEquals(Reise.Mitreise.MITNEHMEN, r.vorDemSprung(anna, kornmark));
        assertEquals(List.of("stalleEin"), mitschrift);
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of(),
                geklappt -> mitschrift.add("nachher " + geklappt));
        assertEquals(List.of("stalleEin", "holeHervor 7.5", "nachher true"), mitschrift);
        assertEquals(List.of(), gelesen, "es kam - kein Satz");
        // Ein zweites nachDemSprung (eine spaetere Reise zu Fuss) holt nichts mehr.
        mitschrift.clear();
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of());
        assertEquals(List.of(), mitschrift);
    }

    @Test
    @DisplayName("53r-8 kam nicht wieder (kein Platz, Wasser ...) oder warf: es steht im Stall,"
            + " und sie liest, wie sie es ruft - keine Ausnahme nach aussen")
    void kamNichtWieder() {
        Reise r = reise();
        imSattel();
        kommtWieder = false;
        r.vorDemSprung(anna, kornmark);
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of());
        assertEquals(List.of(IM_STALL), gelesen);
        gelesen.clear();
        hervorWirft = true;
        r.vorDemSprung(anna, kornmark);
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of());
        assertEquals(List.of(IM_STALL), gelesen);
    }

    @Test
    @DisplayName("53r-9 Ziel ohne Pferderuf oder Rennen: eingestallt, es kommt am Ziel NICHT;"
            + " scheitert der Teleport, kommt es am Start wieder (nach der Absage)")
    void einstallenOhneWiederkommen() {
        Reise r = reise();
        imSattel();
        assertEquals(Reise.Mitreise.EINSTALLEN, r.vorDemSprung(anna, hochwald));
        r.nachDemSprung(true, anna, "Hochwald", "freimarken:hochwald", List.of());
        assertEquals(List.of("stalleEin"), mitschrift, "kein holeHervor am Ziel");
        assertEquals(List.of(), gelesen, "gesagt wurde es vor der Wartezeit");
        mitschrift.clear();
        rennen = true;
        assertEquals(Reise.Mitreise.EINSTALLEN, r.vorDemSprung(anna, kornmark));
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of());
        assertEquals(List.of("stalleEin"), mitschrift, "im Rennen kommt es nicht");
        // Der Server lehnt ab: Anna steht noch am Start - das Pferd kommt dort wieder, und
        // zwar NACH der Absage. Kommt es nicht, folgt der Satz.
        rennen = false;
        mitschrift.clear();
        kommtWieder = false;
        r.vorDemSprung(anna, hochwald);
        r.nachDemSprung(false, anna, "Hochwald", "freimarken:hochwald", List.of());
        assertEquals(List.of("stalleEin", "holeHervor 7.5"), mitschrift);
        assertEquals(2, gelesen.size(), String.valueOf(gelesen));
        assertTrue(gelesen.get(0).contains("nicht geklappt"), gelesen.get(0));
        assertEquals(IM_STALL, gelesen.get(1));
    }

    @Test
    @DisplayName("53r-10 zu Fuss, fremdes Reittier, abgemeldet: nichts eingestallt, nichts"
            + " gerufen; ein alter Eintrag gilt nie fuer eine spaetere Reise zu Fuss")
    void nichtsZuTun() {
        Reise r = reise();
        assertEquals(Reise.Mitreise.ZU_FUSS, r.vorDemSprung(anna, kornmark));
        imSattel();
        eigenesPferd = false;
        assertEquals(Reise.Mitreise.ABLEHNEN, r.vorDemSprung(anna, kornmark));
        assertEquals(List.of(), mitschrift);
        // Ein Sprung stallt ein, sein Rueckruf kommt nie (Wurf vor werteAus) ...
        eigenesPferd = true;
        r.vorDemSprung(anna, kornmark);
        // ... und die naechste Reise geht zu Fuss: Ihr Sprung raeumt den alten Eintrag.
        fahrzeug = null;
        assertEquals(Reise.Mitreise.ZU_FUSS, r.vorDemSprung(anna, kornmark));
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of());
        assertEquals(List.of("stalleEin"), mitschrift, "kein holeHervor");
        // Abgemeldet, waehrend der Teleport lief: Das Pferd bleibt im Stall, niemand liest.
        mitschrift.clear();
        imSattel();
        r.vorDemSprung(anna, kornmark);
        online = false;
        r.nachDemSprung(true, anna, "Kornmark", "freimarken:kornmark", List.of());
        assertEquals(List.of("stalleEin"), mitschrift);
        assertEquals(List.of(), gelesen);
    }

    @Test
    @DisplayName("53r-11 Absage im Spiel: ein fremdes Reittier bekommt ZU_PFERD - mit der Wache"
            + " als Naht und ohne Stall; die Saetze vor der Wartezeit je Plan")
    void zuPferdUndSaetze() {
        World altfurt = Serverprobe.welt("freimarken:altfurt");
        Location ziel = new Location(altfurt, 0.5, 64, 0.5);
        fahrzeug = new Pferd(Begleiterwache.marke(UUID.randomUUID(), "x-1")).wesen;
        String absage = Sprachprobe.bild(Reise.hindernisZeilen(SPRACHE,
                Reise.Hindernis.ZU_PFERD));
        Reise mitWache = reise();
        mitWache.gibStallpferd(wache);
        mitWache.fuehre(anna, ziel, "Altfurt");
        assertEquals(List.of(absage), gelesen);
        gelesen.clear();
        Reise ohneStall = reise();
        ohneStall.gibStallpferd(null);
        ohneStall.fuehre(anna, ziel, "Altfurt");
        assertEquals(List.of(absage), gelesen);
        assertEquals("&#d9564dSteig erst ab - mitreisen kann nur dein eigenes Pferd aus dem"
                + " Stall.", absage);
        // Die Saetze vor der Wartezeit: je Plan einer, zu Fuss und abgelehnt keiner.
        assertEquals("&#a5b4bfDein Pferd kommt mit.", Sprachprobe.bild(Reise.pferdZeilen(
                SPRACHE, Reise.Mitreise.MITNEHMEN, "Kornmark")));
        assertEquals("&#e3c57eDein Pferd bleibt im Stall - in Hochwald kannst du es nicht"
                + " rufen.", Sprachprobe.bild(Reise.pferdZeilen(SPRACHE,
                Reise.Mitreise.EINSTALLEN, "Hochwald")));
        assertTrue(Reise.pferdZeilen(SPRACHE, Reise.Mitreise.ZU_FUSS, "x").isEmpty());
        assertTrue(Reise.pferdZeilen(SPRACHE, Reise.Mitreise.ABLEHNEN, "x").isEmpty());
        assertEquals(IM_STALL, Sprachprobe.bild(Reise.pferdImStallZeilen(SPRACHE)));
    }

    // --- Verdrahtung ---------------------------------------------------------------------

    private static String quelle(String datei) {
        return Quellen.text(Path.of("src/main/java/de/freimarken/paper/" + datei));
    }

    private static String rumpf(String text, String kopf) {
        int von = text.indexOf(kopf);
        assertTrue(von >= 0, "nicht gefunden: " + kopf);
        return text.substring(von, text.indexOf("\n    }\n", von));
    }

    private static void reihenfolge(String text, String... stellen) {
        int vorher = -1;
        for (String stelle : stellen) {
            int hier = text.indexOf(stelle, vorher + 1);
            assertTrue(hier > vorher, "nicht in Reihenfolge: " + stelle + "\n" + text);
            vorher = hier;
        }
    }

    @Test
    @DisplayName("53r-12 Quelltext: Reise fragt die Tafel in pruefe und vor der Wartezeit; im"
            + " Sprung bezahlen -> einstallen -> Rueckweg -> Teleport; danach Quittung, dann"
            + " das Pferd; die Wache steigt ab, dann heim; wiederkommen ohne Kasse/Sperre/Kampf")
    void verdrahtung() {
        String reise = quelle("Reise.java");
        assertTrue(rumpf(reise, "private Optional<Hindernis> pruefe(").contains(
                "spieler.getVehicle() != null && mitreise(spieler, welt) == Mitreise.ABLEHNEN"));
        reihenfolge(rumpf(reise, "private void reise(Player spieler, Location ziel,"),
                "Optional<Hindernis> klage = pruefe(spieler, ziel);",
                "leineReisstZeilen(sprache)", "Mitreise plan = mitreise(spieler, welt);",
                "pferdZeilen(sprache, plan,", "aufwaermzeit.beginne(");
        reihenfolge(rumpf(reise, "private void springe("), "pruefe(spieler, ziel)",
                "bezahle(anteile, name)", "vorDemSprung(spieler, ziel.getWorld());",
                "rueckweg.merken(", "werteAus(sprung.springe(spieler, ziel),");
        String einzug = " ".repeat(23);
        reihenfolge(rumpf(reise, "void nachDemSprung(Boolean geklappt, Player spieler,"
                        + " String name, String weltschluessel,\n" + einzug
                        + "List<Anteil> anteile) {"),
                "try {", "quittiere(geklappt, spieler, name, weltschluessel, anteile);",
                "} finally {", "pferdNachDemSprung(Boolean.TRUE.equals(geklappt), spieler);");
        assertEquals(1, Quellen.zaehle(reise, "stallpferd.stalleEin("));
        assertEquals(1, Quellen.zaehle(reise, "stallpferd.holeHervor("));

        String wache = quelle("Begleiterwache.java");
        reihenfolge(rumpf(wache, "public double stalleEin(Player spieler) {"),
                "spieler.leaveVehicle();", "heim(wer, Grund.REISE);");
        String begleite = rumpf(wache, "Rufbescheid begleite(Player spieler, double leben) {");
        reihenfolge(begleite, "vorpruefe(a, spieler)",
                "erscheineUndSitzeAuf(a, spieler, vor.stand(), leben)");
        for (String nie : List.of("a.kasse()", "sperre(", "wartezeit(", "merker.rest(",
                "Buchungsgrund")) {
            assertFalse(begleite.contains(nie), "wiederkommen ohne " + nie);
        }
        reihenfolge(rumpf(wache, "Rufantwort rufe(Player spieler) {"), "vorpruefe(a, spieler)",
                "merker.rest(", "wartezeit(wer)", "a.kasse()",
                "erscheineUndSitzeAuf(a, spieler, vor.stand(), VOLLES_LEBEN)",
                "Buchungsgrund.PFERD_RUFEN", "sperre(wer);");
        reihenfolge(rumpf(wache, "private Rufbescheid erscheineUndSitzeAuf("),
                "Pferdekosmetik.trageAuf(neu, schmuck);",
                "lebenNachReise(neu, leben, wirkung.leben());", "trageEin(wer, pferd, marke);",
                "pferd.addPassenger(spieler)", "heim(wer, Grund.RUF_GESCHEITERT);");

        String plugin = quelle("FreimarkenPlugin.java");
        reihenfolge(plugin, "        richteReisenEin(", "        richteBahnCEin();");
        reihenfolge(rumpf(plugin, "private void richteBahnCEin() {"),
                "begleiterwache = new Begleiterwache(", "begleiterwache.gibRuf(",
                "reise.gibStallpferd(begleiterwache);");

        String warten = quelle("Aufwaermzeit.java");
        reihenfolge(rumpf(warten, "public void beimReiten(VehicleMoveEvent ereignis) {"),
                "ereignis.getVehicle().getPassengers()", "laufende.get(spieler.getUniqueId())",
                "lauf.bleibeIn().enthaelt(zu.getBlockX(), zu.getBlockY(),",
                "brichAb(spieler, Abbruchgrund.BEWEGT);");
    }
}
