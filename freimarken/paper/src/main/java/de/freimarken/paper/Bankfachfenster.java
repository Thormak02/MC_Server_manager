package de.freimarken.paper;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Bankfach;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Bankfachinhalt;
import de.freimarken.kern.Fachschreiber;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Das Fenster eines Bankfachs [07.12.2026, J5] - ein echtes Lagerfenster beim Kaemmerer.
 *
 * <p><b>Bewusst GEGEN die Entscheidung im Kopf von {@link Abholbuch}</b> ("ein Befehl und
 * kein Fenster" wegen Verdopplung): Ein Schliessfach ohne Fenster ist keins. Darum gelten
 * hier Regeln, die im Zweifel VERLUST statt VERDOPPLUNG waehlen:
 * <ul>
 *   <li><b>Ein Betrachter zur Zeit</b> - je Fach eine Sitzung, je Spieler eine; ein zweites
 *       Oeffnen wird abgewiesen, auch durch denselben Spieler.</li>
 *   <li><b>Zurueckschreiben einen Tick nach der ersten Aenderung, danach hoechstens alle
 *       {@link #TAKT} Ticks</b> ({@link Drossel}) und beim Schliessen, in der
 *       Reihenfolge von {@link Fachschreiber} (Datenbank ohne Herausgenommenes, dann
 *       {@code saveData()}, dann Datenbank mit Hineingelegtem), jede Schreibung bedingt auf
 *       die Version. Scheitert sie, schliesst das Fenster sofort und nichts wird
 *       ueberschrieben; das Protokoll nennt jeden Platz mit seinem vollen Text (SEVERE), und
 *       was sicher nirgends sonst liegt, geht an den Spieler zurueck
 *       ({@link Fachschreiber#rueckgabe}).</li>
 *   <li><b>Schliessen an jeder Tuer:</b> Schliessen, Weglaufen (mehr als {@link #REICHWEITE}
 *       Bloecke von der Figur - beim Gehen UND im Takt {@link #pruefeReichweite}, denn wer in
 *       Lore, Boot oder Sattel sitzt, loest kein PlayerMoveEvent aus), Aufsitzen, Abmelden und
 *       Rauswurf, Tod, Teleport und Weltwechsel, Abschalten des Plugins
 *       ({@link #schliesseAlle}, in onDisable vor allem anderen Abbau).</li>
 *   <li><b>Sperre, Raeumung und Kuendigung</b> schliessen das Fenster VORHER - ueber den
 *       {@link Bankfachbuch.Fachriegel}, den der Start setzt ({@link #schliesse(Bankfach)}).
 *       Scheitert dabei das Zurueckschreiben, antwortet er GESCHEITERT, und nichts wandert
 *       ins Abholfach.</li>
 *   <li><b>Ein Stapel, der sich nicht als Text schreiben laesst,</b> geht sofort an den
 *       Spieler zurueck, der Rest wird normal geschrieben.</li>
 *   <li><b>Unlesbarer Inhalt oeffnet nie</b> - das Zurueckschreiben liesse den Platz sonst
 *       still verschwinden.</li>
 * </ul>
 *
 * <p><b>Restrisiko</b>, benannt statt geloest: Wirft die Datenbank, BEVOR das
 * Herausgenommene aus der Zeile ist (Verbindung weg), hat der Spieler es schon im Inventar,
 * und die Zeile traegt es noch; Hineingelegtes kommt dann nur zurueck, wenn die frisch
 * gelesene Zeile das sicher erlaubt. Das Protokoll nennt beides mit vollem Text, das Team
 * gleicht von Hand ab. Ebenso ein harter Absturz
 * im Bruchteil eines Ticks zwischen Klick und Zurueckschreiben, wenn genau dann das
 * Spielerspeichern des Servers lief. Mit der {@link Drossel} [08.12.2026, Gutachten last]
 * waechst dieses Fenster bei schnellem Hin- und Herschieben auf hoechstens {@link #TAKT}
 * Ticks - bewusst: dafuer fuehrt eine Klickflut nicht mehr 20 Mal je Sekunde zwei
 * Datenbankzuege und ein saveData im Tick aus. Jede Tuer (Schliessen, Abmelden, Tod,
 * Teleport, Weltwechsel, Riegel, Abschalten) schreibt weiter sofort.
 *
 * <p><b>Was hinein darf:</b> alles, was in eine Truhe darf, auch Shulkerkisten und Buendel
 * (der Entwurf sperrt sie nicht). Leihgaben der Rennleitung kommen nicht hinein - die Wache
 * {@link Leihgaben#beimKlick} weist jeden Klick mit ihnen in JEDER Ansicht ab; ein zweiter
 * Riegel hier wuerde sie nur verdecken. Spezialwerkzeuge duerfen hinein (Entscheidung des
 * Nutzers, 08.12.2026) - {@link Werkzeugschutz#erlaubt(Inventory)} kennt diesen
 * {@link Halter}; Fundstuecke sind keine Gegenstaende.
 *
 * <p>Alles laeuft auf dem Hauptfaden - Ereignisse, Takt und Befehle.
 */
final class Bankfachfenster implements Listener, Bankfachbuch.Fachriegel {

    /** Wie weit man sich von der Figur entfernen darf, bevor das Fenster schliesst. */
    static final double REICHWEITE = 8.0;

    /**
     * So viele Ticks liegen hoechstens zwischen zwei Schreibzuegen eines offenen Fensters
     * [08.12.2026, Gutachten last] - die erste Aenderung schreibt nach einem Tick.
     */
    static final long TAKT = 10L;

    /**
     * Die Drossel eines Fensters, ohne Bukkit pruefbar: der erste Zug einen Tick nach der
     * ersten Aenderung, danach eine Ruhe von {@link #TAKT} Ticks; was in der Ruhe dazukommt,
     * schreibt EIN Zug an ihrem Ende. Der Zug meldet, ob er geschrieben hat - sonst (Fenster
     * zu oder gescheitert) endet die Kette.
     */
    static final class Drossel {
        private boolean geplant;
        private boolean ruhe;

        void plane(Spaeter spaeter, BooleanSupplier zug) {
            if (geplant) {
                return;
            }
            geplant = true;
            if (ruhe) {
                return;
            }
            spaeter.in(1L, () -> ziehe(spaeter, zug));
        }

        private void ziehe(Spaeter spaeter, BooleanSupplier zug) {
            geplant = false;
            if (!zug.getAsBoolean()) {
                return;
            }
            ruhe = true;
            spaeter.in(TAKT, () -> {
                ruhe = false;
                if (geplant) {
                    ziehe(spaeter, zug);
                }
            });
        }
    }

    /** Woran das Plugin ein Fachfenster erkennt - siehe {@link Menuehalter}. */
    static final class Halter implements InventoryHolder {
        private final long fach;
        private Inventory inventar;

        Halter(long fach) {
            this.fach = fach;
        }

        long fach() {
            return fach;
        }

        @Override
        public Inventory getInventory() {
            return inventar;
        }
    }

    /** Eine offene Sitzung. */
    private static final class Sitzung {
        final Player spieler;
        final Halter halter;
        final Location ort;
        Bankfach stand;
        /** Die Plaetze, wie sie zuletzt geschrieben sind - Stapel und Text. */
        Map<Integer, ItemStack> bild = new HashMap<>();
        Map<Integer, Abholgut> texte = new TreeMap<>();
        final Drossel drossel = new Drossel();

        Sitzung(Player spieler, Halter halter, Location ort, Bankfach stand) {
            this.spieler = spieler;
            this.halter = halter;
            this.ort = ort;
            this.stand = stand;
        }
    }

    private final Bankfachbuch buch;
    private final Sprache sprache;
    private final Spaeter spaeter;
    private final Logger protokoll;
    private final Map<Long, Sitzung> offen = new HashMap<>();
    private final Map<UUID, Long> betrachter = new HashMap<>();

    Bankfachfenster(Bankfachbuch buch, Sprache sprache, Spaeter spaeter, Logger protokoll) {
        if (buch == null || sprache == null || spaeter == null || protokoll == null) {
            throw new IllegalArgumentException("Das Fachfenster braucht Buch, Sprache,"
                    + " Spaeter und Protokoll");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.spaeter = spaeter;
        this.protokoll = protokoll;
    }

    /** Wie viele Fenster offen sind - fuer den Bericht beim Abschalten. */
    int offene() {
        return offen.size();
    }

    // --- Oeffnen -------------------------------------------------------------------------

    /**
     * Oeffnet Fach {@code nr} - leer heisst offen, sonst die Absage.
     *
     * @param ort wo die Figur steht - {@code null} heisst: nicht erreichbar
     */
    List<Component> oeffne(Player wer, int nr, Location ort) {
        if (ort == null || !nahGenug(wer.getLocation(), ort)) {
            return sprache.bau(MarkSatz.BANKFACH_FENSTER_FERN, 1L, Einsatz.keine());
        }
        UUID id = wer.getUniqueId();
        if (betrachter.containsKey(id)) {
            return sprache.bau(MarkSatz.BANKFACH_FENSTER_BELEGT, 1L, Einsatz.von("nr", nr));
        }
        Bankfachbuch.Ergebnis e;
        try {
            e = buch.zumOeffnen(id, nr);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Bankfach: Oeffnen gescheitert ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
            return sprache.bau(MarkSatz.BANKFACH_STOERUNG, 1L, Einsatz.keine());
        }
        switch (e.bescheid()) {
            case GUT -> {
            }
            case GESPERRT -> {
                return sprache.bau(MarkSatz.BANKFACH_FACH_GESPERRT, 1L, Einsatz.von("nr", nr)
                        .mit("groesse", e.fach().groesse())
                        .mit("schuld", sprache.betrag(e.betrag())));
            }
            case UNLESBAR -> {
                protokoll.severe("Bankfach " + nr + " von " + id + ": Inhalt nicht lesbar -"
                        + " Fenster nicht geoeffnet, nichts veraendert.");
                return sprache.bau(MarkSatz.BANKFACH_UNLESBAR, 1L, Einsatz.von("nr", nr));
            }
            default -> {
                return sprache.bau(MarkSatz.BANKFACH_KEIN_FACH, 1L, Einsatz.von("nr", nr));
            }
        }
        Bankfach f = e.fach();
        if (offen.containsKey(f.id())) {
            return sprache.bau(MarkSatz.BANKFACH_FENSTER_BELEGT, 1L, Einsatz.von("nr", nr));
        }
        SortedMap<Integer, Abholgut> plaetze = Bankfachinhalt.lies(f.inhalt());
        Map<Integer, ItemStack> bild = new HashMap<>();
        for (Map.Entry<Integer, Abholgut> p : plaetze.entrySet()) {
            ItemStack stapel = Ladenware.ausText(p.getValue().inhalt());
            if (stapel == null) {
                protokoll.severe("Bankfach " + nr + " von " + id + ": Platz " + p.getKey()
                        + " (" + p.getValue().beschriftung() + ") nicht lesbar - Fenster nicht"
                        + " geoeffnet, nichts veraendert.");
                return sprache.bau(MarkSatz.BANKFACH_UNLESBAR, 1L, Einsatz.von("nr", nr));
            }
            bild.put(p.getKey(), stapel);
        }
        Halter halter = new Halter(f.id());
        Component titel = sprache.eineZeile(MenueSatz.KF_FACH_NAME, Einsatz.von("nr", nr)
                .mit("groesse", f.groesse()));
        Inventory inventar = Bukkit.createInventory(halter, f.plaetze(), titel);
        halter.inventar = inventar;
        bild.forEach((platz, stapel) -> inventar.setItem(platz, stapel.clone()));
        Sitzung s = new Sitzung(wer, halter, ort.clone(), f);
        s.bild = bild;
        s.texte = new TreeMap<>(plaetze);
        offen.put(f.id(), s);
        betrachter.put(id, f.id());
        if (wer.openInventory(inventar) == null) {
            offen.remove(f.id());
            betrachter.remove(id);
        }
        return List.of();
    }

    /** Ob {@code hier} hoechstens {@link #REICHWEITE} von {@code ort} ist, in derselben Welt. */
    static boolean nahGenug(Location hier, Location ort) {
        return hier != null && ort != null && hier.getWorld() != null
                && hier.getWorld().equals(ort.getWorld())
                && hier.distanceSquared(ort) <= REICHWEITE * REICHWEITE;
    }

    // --- Zurueckschreiben ----------------------------------------------------------------

    /** Plant das Zurueckschreiben - gedrosselt, siehe {@link Drossel}. */
    private void plane(Sitzung s) {
        s.drossel.plane(spaeter, () -> offen.get(s.halter.fach()) == s && schreibe(s));
    }

    /** Schreibt zurueck; scheitert es, schliesst das Fenster. @return ob es geklappt hat */
    private boolean schreibe(Sitzung s) {
        Map<Integer, Abholgut> neu = new TreeMap<>();
        Map<Integer, ItemStack> bild = new HashMap<>();
        Inventory inventar = s.halter.getInventory();
        for (int platz = 0; platz < inventar.getSize(); platz++) {
            ItemStack stapel = inventar.getItem(platz);
            if (stapel == null || stapel.isEmpty()) {
                continue;
            }
            ItemStack vorher = s.bild.get(platz);
            // Ein unveraenderter Stapel behaelt seinen alten Text - der Fachschreiber
            // erkennt "unveraendert" am gleichen Text.
            if (vorher != null && vorher.equals(stapel)) {
                neu.put(platz, s.texte.get(platz));
            } else {
                Abholgut gut;
                try {
                    gut = new Abholgut(Ladenware.beschriftung(stapel), Ladenware.alsText(stapel));
                } catch (RuntimeException fehler) {
                    // Nicht schreibbar [Gutachten J5]: Er kam aus dem Inventar und geht dorthin
                    // zurueck, BEVOR saveData sichert; der Rest wird normal geschrieben.
                    protokoll.log(Level.SEVERE, "Bankfach " + s.stand.nr() + " von "
                            + s.stand.spieler() + ": Platz " + platz + " ("
                            + stapel.getType() + " x" + stapel.getAmount() + ") nicht als Text"
                            + " schreibbar (" + fehler.getClass().getSimpleName()
                            + ") - zurueck an den Spieler.", fehler);
                    inventar.setItem(platz, null);
                    gibZurueck(s.spieler, stapel);
                    continue;
                }
                neu.put(platz, gut);
            }
            bild.put(platz, stapel.clone());
        }
        Fachschreiber.Schritt schritt = Fachschreiber.schreibe(buch.ablage(), s.stand, neu,
                s.spieler::saveData);
        s.stand = schritt.fach();
        switch (schritt.ausgang()) {
            case UNVERAENDERT -> {
                return true;
            }
            case GESCHRIEBEN -> {
                s.bild = bild;
                s.texte = new TreeMap<>(neu);
                return true;
            }
            default -> {
                SortedSet<Integer> zurueck = rueckgabe(s, neu, bild);
                protokoll.severe("Bankfach " + s.stand.nr() + " von " + s.stand.spieler()
                        + ": Zurueckschreiben " + schritt.ausgang() + " (" + schritt.grund()
                        + ") - Fenster geschlossen, nichts ueberschrieben. Herausgenommen: "
                        + plaetze(s.texte, neu) + " Hineingelegt: " + plaetze(neu, s.texte)
                        + " Zurueck an den Spieler: Plaetze " + zurueck);
                beende(s);
                s.spieler.closeInventory();
                sprache.bau(MarkSatz.BANKFACH_STOERUNG, 1L, Einsatz.keine())
                        .forEach(s.spieler::sendMessage);
                return false;
            }
        }
    }

    /**
     * Nach dem Scheitern [Gutachten J5]: die Zeile FRISCH lesen und zurueckgeben, was sie
     * sicher nicht traegt ({@link Fachschreiber#rueckgabe}). Wirft das Lesen oder ist die
     * Zeile weg oder unlesbar, geht nichts zurueck - Verlust statt Verdopplung.
     *
     * @return die zurueckgegebenen Plaetze
     */
    private SortedSet<Integer> rueckgabe(Sitzung s, Map<Integer, Abholgut> neu,
                                         Map<Integer, ItemStack> bild) {
        SortedSet<Integer> zurueck;
        try {
            Bankfach zeile = null;
            for (Bankfach f : buch.ablage().vonSpieler(s.stand.spieler())) {
                if (f.id() == s.stand.id() && f.aktiv()) {
                    zeile = f;
                }
            }
            if (zeile == null) {
                return new java.util.TreeSet<>();
            }
            zurueck = Fachschreiber.rueckgabe(Bankfachinhalt.lies(zeile.inhalt()), neu);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Bankfach " + s.stand.nr() + ": Zeile nach dem"
                    + " Scheitern nicht lesbar (" + fehler.getClass().getSimpleName()
                    + ") - nichts zurueckgegeben.", fehler);
            return new java.util.TreeSet<>();
        }
        Inventory inventar = s.halter.getInventory();
        for (int platz : zurueck) {
            ItemStack stapel = bild.get(platz);
            if (stapel != null) {
                inventar.setItem(platz, null);
                gibZurueck(s.spieler, stapel);
            }
        }
        return zurueck;
    }

    /** Ins Inventar, der Rest vor die Fuesse - bei einem Toten gleich vor die Fuesse. */
    private static void gibZurueck(Player wer, ItemStack stapel) {
        Location da = wer.getLocation();
        if (wer.isDead()) {
            da.getWorld().dropItemNaturally(da, stapel);
            return;
        }
        wer.getInventory().addItem(stapel).values()
                .forEach(rest -> da.getWorld().dropItemNaturally(da, rest));
    }

    /** Die Plaetze aus {@code a}, die in {@code b} nicht gleich stehen - mit vollem Text. */
    private static List<String> plaetze(Map<Integer, Abholgut> a, Map<Integer, Abholgut> b) {
        List<String> l = new ArrayList<>();
        a.forEach((platz, gut) -> {
            if (!gut.equals(b.get(platz))) {
                l.add(platz + "=" + gut.beschriftung() + "|" + gut.inhalt());
            }
        });
        return l;
    }

    /** Traegt die Sitzung aus - VOR jedem closeInventory, sonst schreibt der Handler zweimal. */
    private void beende(Sitzung s) {
        offen.remove(s.halter.fach(), s);
        betrachter.remove(s.spieler.getUniqueId(), s.halter.fach());
    }

    /**
     * Schliesst eine Sitzung: zurueckschreiben, austragen, Fenster zu. Ausgetragen wird VOR
     * dem closeInventory - dessen Ereignis findet dann keine Sitzung mehr und schreibt nicht
     * ein zweites Mal.
     */
    private boolean schliesse(Sitzung s, boolean fensterZu) {
        if (offen.get(s.halter.fach()) != s) {
            return true;
        }
        boolean geschrieben = false;
        try {
            geschrieben = schreibe(s);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Bankfach: Schliessen gescheitert ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        } finally {
            beende(s);
        }
        if (fensterZu) {
            s.spieler.closeInventory();
        }
        return geschrieben;
    }

    /**
     * Der Riegel des Buchs: ein offenes Fenster dieses Fachs schliessen. Scheiterte das
     * Zurueckschreiben, ist die Zeile unsicher - GESCHEITERT, und das Buch bricht ab.
     */
    @Override
    public Bankfachbuch.Fachriegel.Antwort schliesse(Bankfach fach) {
        Sitzung s = offen.get(fach.id());
        if (s == null) {
            return Bankfachbuch.Fachriegel.Antwort.KEIN_FENSTER;
        }
        return schliesse(s, true) ? Bankfachbuch.Fachriegel.Antwort.GESCHLOSSEN
                : Bankfachbuch.Fachriegel.Antwort.GESCHEITERT;
    }

    /**
     * Der Takt [Gutachten J5]: Wer zu weit von der Figur ist, dessen Fenster schliesst -
     * auch ohne PlayerMoveEvent (Lore, Boot, Reittier). Der Start ruft es alle 20 Ticks.
     */
    void pruefeReichweite() {
        for (Sitzung s : new ArrayList<>(offen.values())) {
            if (!s.spieler.isOnline() || !nahGenug(s.spieler.getLocation(), s.ort)) {
                schliesse(s, s.spieler.isOnline());
            }
        }
    }

    /** Beim Abschalten: jedes offene Fenster zurueckschreiben und schliessen. */
    void schliesseAlle() {
        for (Sitzung s : new ArrayList<>(offen.values())) {
            schliesse(s, true);
        }
    }

    private void schliesseFuer(Player wer) {
        Long fach = betrachter.get(wer.getUniqueId());
        Sitzung s = fach == null ? null : offen.get(fach);
        if (s != null) {
            schliesse(s, true);
        }
    }

    // --- Die Tueren ----------------------------------------------------------------------

    private Sitzung sitzung(Inventory oben) {
        if (oben != null && oben.getHolder(false) instanceof Halter h) {
            Sitzung s = offen.get(h.fach());
            return s != null && s.halter == h ? s : null;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimKlick(InventoryClickEvent ereignis) {
        Sitzung s = sitzung(ereignis.getView().getTopInventory());
        if (s != null) {
            plane(s);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimZiehen(InventoryDragEvent ereignis) {
        Sitzung s = sitzung(ereignis.getView().getTopInventory());
        if (s != null) {
            plane(s);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimSchliessen(InventoryCloseEvent ereignis) {
        Sitzung s = sitzung(ereignis.getInventory());
        if (s != null) {
            schliesse(s, false);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        schliesseFuer(ereignis.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void beimTod(PlayerDeathEvent ereignis) {
        schliesseFuer(ereignis.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTeleport(PlayerTeleportEvent ereignis) {
        schliesseFuer(ereignis.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        schliesseFuer(ereignis.getPlayer());
    }

    /** Aufsitzen schliesst - wer reitet oder faehrt, ist bald woanders [Gutachten J5]. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAufsitzen(EntityMountEvent ereignis) {
        if (!betrachter.isEmpty() && ereignis.getEntity() instanceof Player wer) {
            schliesseFuer(wer);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimGehen(PlayerMoveEvent ereignis) {
        if (betrachter.isEmpty() || !ereignis.hasChangedBlock()) {
            return;
        }
        Long fach = betrachter.get(ereignis.getPlayer().getUniqueId());
        Sitzung s = fach == null ? null : offen.get(fach);
        if (s != null && !nahGenug(ereignis.getTo(), s.ort)) {
            schliesse(s, true);
        }
    }
}
