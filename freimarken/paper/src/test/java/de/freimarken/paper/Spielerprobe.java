package de.freimarken.paper;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachmentInfo;

/**
 * Ein Spieler-Stellvertreter, der mitschreibt, was bei ihm ankommt.
 *
 * <p>Das Gegenstueck zu {@link Serverprobe}: Jener macht das LADEN einer Wache moeglich,
 * dieser macht ihr Ergebnis lesbar. Zusammen koennen die Proben einen Ereigniszweig
 * durchlaufen, statt seinen Quelltext zu lesen.
 *
 * <p><b>Getrennte Listen fuer Handbalken und Chat, und das ist kein Ordnungssinn.</b>
 * {@code sendActionBar} und {@code sendMessage} gehen an denselben Menschen, aber an zwei
 * verschiedene Stellen seines Bildschirms: Der Handbalken steht ueber dem Gegenstandsgurt
 * und ueberschreibt sich selbst, eine Chatzeile bleibt stehen. Eine gemeinsame Liste
 * liesse eine Wache, die ihren Handbalken als Chatzeile schickt, gruen durchlaufen - und
 * im Spiel waere das ein vollgeschriebener Chat statt eines stillen Hinweises.
 *
 * <p><b>Die UUID kommt von aussen und wird nicht gewuerfelt.</b> Eine Probe, die die
 * Drossel prueft, braucht zwei Spieler, die sich unterscheiden, und einen Lauf, der
 * morgen dasselbe tut.
 */
final class Spielerprobe {

    private final UUID kennung;
    private final String name;
    private final Set<String> rechte;
    private final List<Component> handbalken = new ArrayList<>();
    private final List<Component> chat = new ArrayList<>();

    /**
     * Der Rucksack - sechsunddreissig Plaetze, von der Probe selbst gehalten.
     *
     * <p>EIN Feld und nicht je Frage ein frisches Array: Ein Zweig, der etwas hineinlegt
     * und es danach wieder herausnimmt, braucht zweimal denselben Rucksack. Ein jedes Mal
     * neuer waere immer leer - also immer gruen, ohne etwas gesehen zu haben.
     */
    private final ItemStack[] rucksack = new ItemStack[36];

    /**
     * In welcher Welt er steht - und zwar als OBJEKT, einmal gebaut.
     *
     * <p>Das ist nicht Sparsamkeit: {@code ParzellenBefehle.inDerMarktstadt}
     * vergleicht die Welt des Spielers mit {@code equals} gegen die Welt, die der
     * Befehl im Konstruktor bekam. Ein Stellvertreter antwortet darauf mit
     * Identitaet - gaebe {@code getWorld()} bei jedem Aufruf ein neues Exemplar,
     * stuende der Spieler nie in der Marktstadt, und der Zweig kehrte stumm um.
     */
    private World welt;

    /** Wo er steht. Ein Zweig, der danach fragt, braucht ihn gesetzt. */
    private Location ort;

    /**
     * Was er in der Haupthand haelt - oder {@code null}.
     *
     * <p>Gebraucht seit dem Bundesmarkt: {@code /markt verkaufen} liest die Hand und
     * nimmt Stuecke daraus. Ein {@code null} heisst LEERE Hand, und der Stellvertreter
     * gibt dann einen Stapel Luft zurueck - so wie Bukkit es tut.
     */
    private ItemStack inDerHand;

    /** Sein Spielmodus. {@code setGameMode} aendert ihn UND schreibt mit. */
    private GameMode modus = GameMode.SURVIVAL;

    private final List<GameMode> moduswechsel = new ArrayList<>();

    /**
     * Eine zweite Liste, in die die Chatzeilen AUCH geschrieben werden.
     *
     * <p>Fuer Proben, die mehrere Spieler in EINE Mitschrift lesen -
     * {@code AufrufstelleTest} tut das, weil es die REIHENFOLGE ueber zwei
     * Empfaenger hinweg prueft. Die eigene Liste bleibt daneben gefuellt; eine
     * geteilte Mitschrift ist eine Ergaenzung und kein Ersatz.
     */
    private List<Component> geteilt;

    /**
     * Der Stellvertreter, EINMAL gebaut.
     *
     * <p>Nicht Sparsamkeit: Ein neues Exemplar je Aufruf waere mit
     * {@code equals} nicht mit sich selbst gleich, und mehrere Zweige dieses
     * Projekts vergleichen Spieler so - {@code angefragter.equals(fragender)}
     * in {@code AnfragenBefehle} zum Beispiel. Dort wuerde eine Selbstanfrage
     * sonst nicht erkannt.
     */
    private Player stellvertreter;

    Spielerprobe(String name, UUID kennung, String... rechte) {
        this.name = name;
        this.kennung = kennung;
        this.rechte = Set.of(rechte);
    }

    /** Eine UUID, die nur von der Zahl abhaengt - damit zwei Laeufe dieselbe ergeben. */
    static UUID kennungAus(int zahl) {
        return new UUID(0L, zahl);
    }

    /** Stellt ihn in eine Welt ohne Bloecke - gibt sich selbst zurueck. */
    Spielerprobe inWelt(String schluessel) {
        return inWelt(Serverprobe.welt(schluessel));
    }

    /**
     * Stellt ihn in DIESE Welt - fuer jeden Zweig, der sie mit {@code equals}
     * gegen seine eigene prueft.
     */
    Spielerprobe inWelt(World wo) {
        this.welt = wo;
        return this;
    }

    /** Schreibt seine Chatzeilen AUCH in diese Liste - gibt sich selbst zurueck. */
    Spielerprobe schreibtNach(List<Component> mitschrift) {
        this.geteilt = mitschrift;
        return this;
    }

    /**
     * Gibt ihm etwas in die Hand - gibt sich selbst zurueck, fuer die Kette.
     *
     * <p>Ein {@link Wesenprobe.Probestapel} und kein echter {@code ItemStack}: Jener
     * laesst sich ohne laufenden Server nicht bauen, und seine Menge nicht setzen -
     * gemessen gegen das echte Jar.
     */
    Spielerprobe mitInDerHand(Material art, int menge) {
        this.inDerHand = new Wesenprobe.Probestapel(art, menge);
        return this;
    }

    /** Was er jetzt noch in der Hand haelt - fuer die Probe NACH dem Verkauf. */
    int mengeInDerHand() {
        return inDerHand == null ? 0 : inDerHand.getAmount();
    }

    /** Stellt ihn an einen Ort - gibt sich selbst zurueck, fuer die Kette. */
    Spielerprobe anOrt(Location wo) {
        this.ort = wo;
        return this;
    }

    /** Setzt seinen Spielmodus OHNE Mitschrift - das ist der Ausgangsstand. */
    Spielerprobe imModus(GameMode anfang) {
        this.modus = anfang;
        return this;
    }

    /** Jeder Spielmodus, in den ihn ein Zweig gesetzt hat, in der Reihenfolge. */
    List<GameMode> moduswechsel() {
        return List.copyOf(moduswechsel);
    }

    UUID kennung() {
        return kennung;
    }

    /**
     * Das Inventar, wie ein Zweig es sieht - Haupthand und Rucksack.
     *
     * <p>Derselbe Grundsatz wie beim Spieler selbst: Was gemessen gebraucht wird, wird
     * beantwortet; alles andere wirft mit seinem eigenen Namen. Ein stilles null waere
     * schlimmer - dann liefe die Probe durch einen anderen Zweig und waere gruen, ohne
     * etwas gesehen zu haben.
     */
    private PlayerInventory inventar() {
        return (PlayerInventory) Proxy.newProxyInstance(
                Spielerprobe.class.getClassLoader(),
                new Class<?>[] {PlayerInventory.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    // Eine LEERE Hand ist ein Stapel Luft - so gibt Bukkit es zurueck,
                    // und der Zweig prueft darauf.
                    case "getItemInMainHand" -> inDerHand == null
                            ? new Wesenprobe.Probestapel(Material.AIR, 0)
                            : inDerHand;
                    // 36 Plaetze [Teil C]: Ladenware zaehlt damit die freien Plaetze
                    // fuer /laden abholfach. 36 ist die Zahl des Spielerinventars ohne
                    // Ruestung und zweite Hand - genau das, was getStorageContents in
                    // Bukkit liefert. DIESELBE Reihe wie getContents, denn es ist
                    // derselbe Rucksack: Zwei Reihen waeren zwei Wahrheiten darueber,
                    // was der Spieler bei sich hat.
                    case "getStorageContents", "getContents" -> rucksack;
                    case "setItem" -> {
                        rucksack[(Integer) werte[0]] = (ItemStack) werte[1];
                        yield null;
                    }
                    case "addItem" -> hinein((ItemStack[]) werte[0]);
                    case "toString" -> "Inventarprobe " + name;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Spielerprobe beantwortet PlayerInventory."
                                    + methode.getName() + " nicht. Der Zweig, den du"
                                    + " gerade durchlaeufst, braucht sie - also gehoert"
                                    + " sie hierher, mit einer Antwort, die die Probe"
                                    + " selbst mitgibt.");
                });
    }

    /**
     * Legt Stapel in den Rucksack und gibt zurueck, was nicht hineinpasste - genau die
     * Form, in der Bukkit antwortet. {@code addItem} nimmt Stapel und keine Zahl.
     *
     * <p>Zusammengelegt wird NICHT: Jeder Stapel bekommt einen eigenen Platz. Das ist
     * groeber als das Spiel, aber in die vorsichtige Richtung - hier ist der Rucksack
     * eher voll als dort.
     */
    private Map<Integer, ItemStack> hinein(ItemStack[] stapel) {
        Map<Integer, ItemStack> blieben = new HashMap<>();
        for (int i = 0; i < stapel.length; i++) {
            int platz = freierPlatz();
            if (platz < 0) {
                blieben.put(i, stapel[i]);
                continue;
            }
            rucksack[platz] = stapel[i];
        }
        return blieben;
    }

    /** Legt der Probe etwas in den Rucksack - er hat es schon in der Hand. */
    Spielerprobe mitImRucksack(ItemStack stapel) {
        int platz = freierPlatz();
        if (platz < 0) {
            throw new IllegalStateException("der Rucksack dieser Probe ist voll");
        }
        rucksack[platz] = stapel;
        return this;
    }

    /** Wie viele STUECK dieses Materials im Rucksack liegen. */
    int imRucksack(Material art) {
        int stueck = 0;
        for (ItemStack stapel : rucksack) {
            if (stapel != null && stapel.getType() == art) {
                stueck += stapel.getAmount();
            }
        }
        return stueck;
    }

    private int freierPlatz() {
        for (int i = 0; i < rucksack.length; i++) {
            if (rucksack[i] == null) {
                return i;
            }
        }
        return -1;
    }


    /**
     * Was mit diesem Spieler GESCHEHEN ist, in der Reihenfolge [21.11.2026].
     *
     * <p>EINE Liste fuer zwei Dinge - das Schliessen seines Inventars und jeden Befehl,
     * den etwas FUER ihn getippt hat -, und das ist der ganze Zweck: Die
     * {@code Menuewache} verspricht "erst schliessen, dann tippen" (ein Befehl, der
     * selbst ein Menue oeffnet, liefe sonst gegen ein offenes, und Bukkit schickt dafuer
     * ein Schliessereignis mitten in die Ausfuehrung). Zwei getrennte Mitschriften
     * koennten diese REIHENFOLGE nicht halten.
     */
    private final List<String> gefuehrt = new ArrayList<>();

    private Map<String, Function<Object[], Object>> antworten = Map.of();

    /** Eigene Antworten einer Probe, je Methodenname. Sie gehen den eingebauten vor. */
    Spielerprobe mitAntworten(Map<String, Function<Object[], Object>> eigene) {
        this.antworten = eigene;
        return this;
    }

    /** Der Eintrag, den das Schliessen des Inventars hinterlaesst. */
    static final String INVENTAR_ZU = "inventar zu";

    /**
     * Der Spieler, wie die Wache ihn sieht.
     *
     * <p>Beantwortet wird NUR, was gemessen gebraucht wird; alles andere wirft mit seinem
     * eigenen Namen. Dieselbe Entscheidung und derselbe Grund wie in {@link Serverprobe}.
     */
    Player spieler() {
        if (stellvertreter != null) {
            return stellvertreter;
        }
        stellvertreter = (Player) Proxy.newProxyInstance(
                Spielerprobe.class.getClassLoader(),
                new Class<?>[] {Player.class},
                (eigen, methode, werte) -> antworten.containsKey(methode.getName())
                        ? antworten.get(methode.getName()).apply(werte)
                        : switch (methode.getName()) {
                    case "getUniqueId" -> kennung;
                    // DREI ANTWORTEN FUER EINE REISE [Teil E3]: Reise.pruefe und
                    // Reise.springe fragen danach, und bis Teil E hat keine Probe
                    // diesen Weg je durchlaufen - alle pruefen eine ABSAGE.
                    //
                    // Ein Probenspieler sitzt auf nichts und hat niemanden an der
                    // Leine; beides als festes null bzw. leere Liste und nicht
                    // einstellbar, denn keine Probe braucht heute das Gegenteil. Wer
                    // es braucht, gibt es dann mit - so wie der Ort.
                    case "getVehicle" -> null;
                    case "getNearbyEntities" -> java.util.List.of();
                    // Der Teleport GILT und wird mitgeschrieben: Der Ort wandert
                    // wirklich, damit eine Probe nachsehen kann, WO der Spieler danach
                    // steht. Ein stilles true waere eine Reise, die nichts bewegt.
                    case "teleportAsync" -> {
                        anOrt((org.bukkit.Location) werte[0]);
                        yield java.util.concurrent.CompletableFuture
                                .completedFuture(Boolean.TRUE);
                    }
                    case "getWorld" -> welt();
                    case "getLocation" -> ortOderKlage();
                    case "getGameMode" -> modus;
                    case "setGameMode" -> setzeModus(werte[0]);
                    case "getName" -> name;
                    case "hasPermission" -> rechte.contains(String.valueOf(werte[0]));
                    case "getEffectivePermissions" -> wirksameRechte();
                    // Sichtbar ist jeder: Unsichtbarkeit kommt im Spiel von
                    // einem anderen Plugin, und keine Probe stellt sie bisher
                    // her. Wer sie braucht, macht daraus eine Menge.
                    case "canSee" -> true;
                    case "sendActionBar" -> merke(handbalken, werte[0]);
                    case "sendMessage" -> merke(chat, werte[0]);
                    case "getInventory" -> inventar();
                    // ZWEI ANTWORTEN FUER DAS MENUE [21.11.2026]: Die Menuewache
                    // schliesst das Fenster und tippt dann einen Befehl fuer den
                    // Spieler. Beides wird mitgeschrieben, und zwar in EINER Liste -
                    // die Reihenfolge ist die Zusage.
                    case "closeInventory" -> {
                        gefuehrt.add(INVENTAR_ZU);
                        yield null;
                    }
                    case "performCommand" -> {
                        gefuehrt.add("/" + werte[0]);
                        yield Boolean.TRUE;
                    }
                    // IMMER angemeldet: Die Rettung der Ankunftswache laeuft einen
                    // Tick nach dem Beitritt und fragt, ob er noch da ist. In einer
                    // Probe gibt es diesen Tick nicht, also ist er es.
                    case "isOnline" -> Boolean.TRUE;
                    // DIE ANZEIGE AM NAMEN [Plan 15 Zeile 18a]: Anzeigename und
                    // Tablistenname werden gesetzt UND mitgeschrieben - auch ein
                    // Zuruecksetzen auf null ist ein Anfassen, und "wer nichts traegt,
                    // wird nicht angefasst" ist nur an der Mitschrift zu sehen. Ohne
                    // Wert gefragt, antworten sie mit dem, was zuletzt gesetzt wurde.
                    case "displayName" -> werte == null ? anzeigename
                            : setzeAmNamen("displayName", werte[0]);
                    case "playerListName" -> werte == null ? tablistenname
                            : setzeAmNamen("playerListName", werte[0]);
                    // Der Hinweis beim Ueberfahren des Namens im Chat - wie im Spiel das
                    // Wesen mit Art, Kennung und Namen.
                    case "asHoverEvent" -> hinweis(werte);
                    // LAUFSPUR UND FEUERWERK [Plan 15 Zeile 18a, K6]: Unsichtbar und
                    // versteckt stellt die Probe her; ohne Angabe ist er beides nicht.
                    // Ein Metadatum, das nie gesetzt wurde, ist eine LEERE Liste - so
                    // antwortet Bukkit.
                    case "isInvisible" -> unsichtbar;
                    // [08.12.2026, A2] die Spurwache fragt, ob er gleitet oder sitzt
                    case "isGliding", "isInsideVehicle" -> Boolean.FALSE;
                    case "getMetadata" -> metadaten.getOrDefault(String.valueOf(werte[0]),
                            List.of());
                    case "toString" -> "Spielerprobe " + name;
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Spielerprobe beantwortet Player." + methode.getName()
                                    + " nicht. Der Zweig, den du durchlaeufst, braucht"
                                    + " sie - also gehoert sie hierher, mit einer"
                                    + " Antwort, die die Probe mitgibt.");
                });
        return stellvertreter;
    }

    /** Was mit diesem Spieler geschehen ist - in der Reihenfolge. */
    List<String> gefuehrt() {
        return List.copyOf(gefuehrt);
    }

    private World welt() {
        if (welt == null) {
            throw new UnsupportedOperationException("Dieser Spieler steht in keiner"
                    + " Welt. Der Zweig, den du durchlaeufst, fragt danach - also"
                    + " gehoert inWelt(...) in die Probe. Eine erfundene Welt waere"
                    + " schlimmer: Dann haengt das Ergebnis an einem Namen, den die"
                    + " Probe nie genannt hat.");
        }
        return welt;
    }

    /**
     * Die gesetzten Rechte als Eintraege - fuer jeden Zweig, der sie DURCHSUCHT.
     *
     * <p>{@code hasPermission} genuegt nicht ueberall: Die Zuschlaege auf die
     * Hoechstzahl stehen als {@code freimarken.extra.parzellen.3} im Recht selbst,
     * und {@code Rangzahl.hoechsteAus} liest die ZAHL aus dem Namen. Dazu
     * muss es die Rechte aufzaehlen koennen.
     *
     * <p>{@code PermissionAttachmentInfo} ist eine Klasse und keine Schnittstelle,
     * also kein Stellvertreter: Sie wird gebaut. Der TRAEGER ist der Spieler selbst,
     * und das ist seit dem 18.11.2026 nicht mehr nur richtig, sondern notwendig: Hier
     * stand {@code null}, mit der Begruendung, gelesen wuerden nur Name und Wert.
     * Bukkit prueft es inzwischen im Konstruktor und wirft "Permissible may not be
     * null" - also WARF jeder Zweig, der die Rechte durchsucht.
     *
     * <p><b>Aufgefallen ist das erst mit {@code WerderBefehlTest}</b>, und daran sieht
     * man, was hier wirklich fehlte: Die Hoechstzahl aus einem Recht
     * ({@code freimarken.parzellen.8}) hatte in keinem getippten Befehl eine Probe.
     * Gezaehlt wurde sie nur in {@code RangzahlTest}, und der rechnet mit zwei Zahlen,
     * ohne je einen Spieler zu fragen.
     *
     * <p>Der ANHANG bleibt {@code null} - den liest niemand, und ein erfundener waere
     * eine zweite Wahrheit ueber die Herkunft des Rechts.
     */
    private Set<PermissionAttachmentInfo> wirksameRechte() {
        Set<PermissionAttachmentInfo> eintraege = new LinkedHashSet<>();
        for (String recht : rechte) {
            eintraege.add(new PermissionAttachmentInfo(spieler(), recht, null, true));
        }
        return eintraege;
    }

    private Location ortOderKlage() {
        if (ort == null) {
            throw new UnsupportedOperationException("Dieser Spieler steht nirgends."
                    + " Der Zweig fragt nach seinem Ort - also gehoert anOrt(...) in"
                    + " die Probe. Ein erfundener Ort waere schlimmer: Dann haengt"
                    + " das Ergebnis an einer Koordinate, die die Probe nie genannt"
                    + " hat.");
        }
        // Wie im Spiel eine Kopie: Ein Zweig, der den Ort veraendert, soll den
        // des Spielers nicht mit veraendern.
        return ort.clone();
    }

    private Object setzeModus(Object neuer) {
        modus = (GameMode) neuer;
        moduswechsel.add(modus);
        return null;
    }

    private Object merke(List<Component> liste, Object gesendet) {
        if (!(gesendet instanceof Component zeile)) {
            throw new UnsupportedOperationException("Gesendet wurde kein Component,"
                    + " sondern " + (gesendet == null ? "null" : gesendet.getClass())
                    + ". Der eine Ausgang nach Adventure ist Sprache, und der gibt"
                    + " Components - eine Zeichenkette hier heisst, dass jemand daneben"
                    + " gebaut hat.");
        }
        liste.add(zeile);
        if (geteilt != null && liste == chat) {
            // NUR der Chat, nicht der Handbalken: Eine geteilte Mitschrift
            // dient der Reihenfolge von CHATzeilen; ein Handbalken darin stuende
            // in einer Reihe, in die er nicht gehoert.
            geteilt.add(zeile);
        }
        return null;
    }

    /** Die Handbalken in der Reihenfolge, in der sie ankamen - als {@code &}-Bild. */
    List<String> handbalkenBild() {
        return handbalken.stream().map(Sprachprobe::bild).toList();
    }

    /** Die Chatzeilen in der Reihenfolge, in der sie ankamen - als {@code &}-Bild. */
    List<String> chatBild() {
        return chat.stream().map(Sprachprobe::bild).toList();
    }

    /**
     * Vergisst alles Angekommene - fuer den naechsten Fall derselben Probe.
     *
     * <p>ALLE drei Mitschriften, auch {@link #gefuehrt()} [21.11.2026]. Blieb jene
     * stehen, bekaeme die erste Probe, die einen Spieler ueber zwei Faelle
     * wiederverwendet, die Eintraege des ersten mitgeliefert - und waere gruen, auch wenn
     * der zweite Klick gar nichts mehr tut.
     */
    void vergessen() {
        handbalken.clear();
        chat.clear();
        gefuehrt.clear();
        amNamen.clear();
    }

    /** Der zuletzt gesetzte Anzeigename - {@code null}, wenn keiner gesetzt ist. */
    private Component anzeigename;

    /** Der zuletzt gesetzte Tablistenname - {@code null}, wenn keiner gesetzt ist. */
    private Component tablistenname;

    /**
     * Jedes Setzen am Namen, in der Reihenfolge: {@code "displayName <- &6Anna"} oder
     * {@code "playerListName <- null"}.
     */
    private final List<String> amNamen = new ArrayList<>();

    private Object setzeAmNamen(String was, Object wert) {
        Component bild = (Component) wert;
        amNamen.add(was + " <- " + (bild == null ? "null" : Sprachprobe.bild(bild)));
        if (was.equals("displayName")) {
            anzeigename = bild;
        } else {
            tablistenname = bild;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Object hinweis(Object[] werte) {
        HoverEvent.ShowEntity wesen = HoverEvent.ShowEntity.showEntity(
                Key.key("minecraft", "player"), kennung, Component.text(name));
        if (werte != null && werte.length == 1 && werte[0] instanceof UnaryOperator<?> op) {
            wesen = ((UnaryOperator<HoverEvent.ShowEntity>) op).apply(wesen);
        }
        return HoverEvent.showEntity(wesen);
    }

    /** Ob er unsichtbar ist - durch einen Trank oder einen Befehl. */
    private boolean unsichtbar;

    /** Die Metadaten, die ein anderes Plugin an ihn gehaengt hat - je Schluessel eine Liste. */
    private final Map<String, List<Object>> metadaten = new HashMap<>();

    /** Macht ihn unsichtbar - gibt sich selbst zurueck. */
    Spielerprobe unsichtbar() {
        this.unsichtbar = true;
        return this;
    }

    /**
     * Haengt ein Metadatum an, wie es ein Sichtbarkeits-Plugin tut - gibt sich selbst
     * zurueck.
     *
     * <p>Ein Stellvertreter fuer {@code MetadataValue}, denn ein echter Wert braucht ein
     * Plugin als Besitzer. Beantwortet wird nur {@code asBoolean}.
     */
    @SuppressWarnings("deprecation")
    Spielerprobe mitMetadatum(String schluessel, boolean wert) {
        Object eintrag = Proxy.newProxyInstance(Spielerprobe.class.getClassLoader(),
                new Class<?>[] {org.bukkit.metadata.MetadataValue.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "asBoolean" -> wert;
                    case "toString" -> "Metadatenprobe " + schluessel + "=" + wert;
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Spielerprobe beantwortet MetadataValue." + methode.getName()
                                    + " nicht");
                });
        metadaten.computeIfAbsent(schluessel, neu -> new ArrayList<>()).add(eintrag);
        return this;
    }

    /** Was am Namen gesetzt wurde, in der Reihenfolge - leer heisst: nicht angefasst. */
    List<String> amNamen() {
        return List.copyOf(amNamen);
    }

    /** Der Anzeigename, wie er jetzt gilt - oder {@code null}. */
    Component anzeigename() {
        return anzeigename;
    }

    /** Der Tablistenname, wie er jetzt gilt - oder {@code null}. */
    Component tablistenname() {
        return tablistenname;
    }
}
