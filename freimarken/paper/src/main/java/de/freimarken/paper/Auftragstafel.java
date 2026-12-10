package de.freimarken.paper;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Zug;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * Die Auftragstafel am Kontorschreiber [10.12.2026, A27] - eine schwebende Tafel
 * ({@link TextDisplay}) wie {@link Stiftertafel}: nicht dauerhaft gespeichert, mit dem
 * Merkzeichen {@link #MERKZEICHEN}, die neuesten offenen Auftraege (Ware: Menge x Ware,
 * Belohnung; Dienst: Text gekuerzt, Belohnung), neueste zuerst.
 *
 * <p>Ort {@code auftraege.tafel: [x, y, z, blick]} vom Installer in der Welt
 * {@code auftraege.welt}; ohne beides keine Tafel (still). {@code auftraege.tafel-zeilen}
 * (Vorgabe 5, 0 = keine Tafel) - beim Start und beim Neuladen gelesen.
 *
 * <p>Gelesen wird gebremst: der Zeitgeber (alle 60 s) liest hoechstens alle
 * {@link #ERNEUERN_MS}, eine Tat am Brett ({@link #mitAnstoss}) sofort - aber nie oefter als
 * alle {@link #BEFEHL_MS}, sonst nur "faellig" fuer den naechsten Schlag. Nur bei geladenem
 * Chunk; geladen wird nie.
 */
final class Auftragstafel implements Listener {

    static final String PFAD_ORT = "auftraege.tafel";
    static final String PFAD_ZEILEN = "auftraege.tafel-zeilen";
    static final int ZEILEN_VORGABE = 5;
    static final int ZEILEN_HOECHSTENS = 10;
    static final String MERKZEICHEN = "freimarken-auftragstafel";
    static final long ERNEUERN_MS = 5L * 60_000L;
    static final long BEFEHL_MS = 10_000L;
    /** So viele Zeichen eines Dienst-Textes stehen auf der Tafel. */
    static final int TEXT_KURZ = 24;
    static final int BREITE = 200;

    /**
     * {@code auftraege.tafel-zeilen} - fehlt er, die Vorgabe; keine ganze Zahl oder
     * ausserhalb 0 bis {@link #ZEILEN_HOECHSTENS}: Klage, es gilt die Vorgabe.
     */
    static int zeilenzahl(ConfigurationSection datei, List<String> klagen) {
        if (datei == null || !datei.contains(PFAD_ZEILEN, true)) {
            return ZEILEN_VORGABE;
        }
        if (!datei.isInt(PFAD_ZEILEN)) {
            klagen.add(PFAD_ZEILEN + " ist keine ganze Zahl - es gilt " + ZEILEN_VORGABE + ".");
            return ZEILEN_VORGABE;
        }
        int zahl = datei.getInt(PFAD_ZEILEN);
        if (zahl < 0 || zahl > ZEILEN_HOECHSTENS) {
            klagen.add(PFAD_ZEILEN + " ist " + zahl + " - erlaubt 0 bis " + ZEILEN_HOECHSTENS
                    + ", es gilt " + ZEILEN_VORGABE + ".");
            return ZEILEN_VORGABE;
        }
        return zahl;
    }

    /** Die Neuladezeile, wenn sich die Zeilenzahl aendert - sonst leer. */
    static List<String> neuladezeilen(int alt, int neu) {
        return alt == neu ? List.of() : List.of(PFAD_ZEILEN + ": " + alt + " -> " + neu);
    }

    /**
     * Die Auftraege auf der Tafel: die neuesten {@code zahl} offenen, neueste zuerst
     * ({@code offene} kommt aelteste zuerst). Ein Dienst faellt weg, wenn sein GANZER Text
     * die Pruefung {@link Auftragsbuch#dienstTextBrauchbar} nicht besteht - oder wenn der
     * Teil, der auf der Tafel steht ({@link #schnitt}), sie nicht besteht [A28, Pruefer 26]:
     * 30 Fuellbuchstaben und dahinter "Zaun" bestehen als Ganzes, auf der Tafel stuende aber
     * nur ein leeres "Dienst: ". Zwei Fragen, zwei Faelle - der Schnitt sieht einen
     * unsichtbaren Rest hinter der Schnittstelle nicht.
     */
    static List<Auftrag> auswahl(List<Auftrag> offene, int zahl) {
        List<Auftrag> drauf = new ArrayList<>();
        for (int i = offene.size() - 1; i >= 0 && drauf.size() < zahl; i--) {
            Auftrag a = offene.get(i);
            if (!Auftragmenue.istDienst(a) || Auftragsbuch.dienstTextBrauchbar(a.text())
                    && Auftragsbuch.dienstTextBrauchbar(schnitt(a.text()))) {
                drauf.add(a);
            }
        }
        return List.copyOf(drauf);
    }

    /**
     * Der Teil eines Dienst-Textes, der auf der Tafel steht [A28]: ohne Rand, bei mehr als
     * {@link #TEXT_KURZ} Zeichen die ersten {@code TEXT_KURZ - 3} - OHNE das "...", das
     * {@link #kurz} anhaengt (die Punkte sind sichtbar und machten jeden Schnitt brauchbar).
     */
    static String schnitt(String text) {
        String t = text.strip();
        if (t.codePointCount(0, t.length()) <= TEXT_KURZ) {
            return t;
        }
        return t.substring(0, t.offsetByCodePoints(0, TEXT_KURZ - 3)).strip();
    }

    /** Ein Dienst-Text, auf {@link #TEXT_KURZ} Zeichen gekuerzt (dann mit "..."). */
    static String kurz(String text) {
        String t = text.strip();
        String s = schnitt(text);
        return s.length() == t.length() ? s : s + "...";
    }

    /** Die Zeilen der Tafel: Kopf, dann je Auftrag eine Zeile - oder die Leerzeile. */
    static List<Component> zeilen(Sprache sprache, List<Auftrag> auftraege,
                                  Function<String, Auftragmenue.Bild> bild,
                                  LongFunction<String> mark) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(AuftragSatz.TAFEL_KOPF, Einsatz.keine()));
        if (auftraege.isEmpty()) {
            zeilen.add(sprache.eineZeile(AuftragSatz.TAFEL_LEER, Einsatz.keine()));
        }
        for (Auftrag a : auftraege) {
            Einsatz belohnung = Einsatz.von("belohnung", mark.apply(a.belohnung()));
            zeilen.add(Auftragmenue.istDienst(a)
                    ? sprache.eineZeile(AuftragSatz.TAFEL_DIENST, belohnung.mit("text",
                            kurz(a.text())))
                    : sprache.eineZeile(AuftragSatz.TAFEL_WARE, belohnung.mit("menge",
                            a.menge()).mit("ware", bild.apply(a.muster()).name())));
        }
        return zeilen;
    }

    /**
     * Der Zug des Auftragsbuchs mit dem Anstoss [A27] - JEDE Tat des Buchs (Menue, /auftrag,
     * Takt) laeuft durch {@link Zug#fuehreAus}; danach, auch bei ungewissem Ausgang, stoesst
     * er die Tafel an. Ein Wurf des Anstosses geht ins Protokoll, nie an die Tat.
     */
    static Zug mitAnstoss(Zug zug, Runnable anstoss, Logger protokoll) {
        return new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                try {
                    return zug.fuehreAus(tat);
                } finally {
                    try {
                        anstoss.run();
                    } catch (RuntimeException fehler) {
                        if (protokoll != null) {
                            protokoll.warning("Auftragstafel: Anstoss gestoert - "
                                    + fehler.getClass().getSimpleName());
                        }
                    }
                }
            }
        };
    }

    private final World welt;
    private final Rennstrecke.Punkt ort;
    private final Supplier<List<Auftrag>> offene;
    private final IntSupplier zahl;
    private final Function<String, Auftragmenue.Bild> bild;
    private final LongFunction<String> mark;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Clock uhr;
    private TextDisplay tafel;
    private Component text;
    private long zuletztMs;
    private boolean faellig = true;
    private org.bukkit.scheduler.BukkitTask lauf;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Auftragstafel(World welt, Rennstrecke.Punkt ort, Supplier<List<Auftrag>> offene,
                  IntSupplier zahl, Function<String, Auftragmenue.Bild> bild,
                  LongFunction<String> mark, Sprache sprache, Logger protokoll, Clock uhr) {
        this.welt = welt;
        this.ort = ort;
        this.offene = offene;
        this.zahl = zahl;
        this.bild = bild;
        this.mark = mark;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.uhr = uhr;
    }

    boolean hatTafel() {
        return welt != null && ort != null;
    }

    /** Der Zeitgeber der Tafel - {@link #beende} haelt ihn an. */
    void gibLauf(org.bukkit.scheduler.BukkitTask lauf) {
        this.lauf = lauf;
    }

    /** Beim Abschalten: Zeitgeber aus, die Anzeige weg. */
    void beende() {
        if (lauf != null) {
            lauf.cancel();
            lauf = null;
        }
        weg();
    }

    private void weg() {
        if (tafel != null && tafel.isValid()) {
            tafel.remove();
        }
        tafel = null;
    }

    /**
     * Nach einer Tat am Brett - gebremst: liegt das letzte Lesen keine {@link #BEFEHL_MS}
     * zurueck, kein Zugriff, nur "faellig"; der naechste Schlag liest.
     */
    void anstoss() {
        if (!hatTafel()) {
            return;
        }
        if (uhr.millis() - zuletztMs < BEFEHL_MS) {
            faellig = true;
            return;
        }
        erneuereJetzt();
    }

    /** Ein Schlag des Zeitgebers - hoechstens alle {@link #ERNEUERN_MS}, oder wenn faellig. */
    void schlag() {
        if (!hatTafel() || (!faellig && uhr.millis() - zuletztMs < ERNEUERN_MS)) {
            return;
        }
        erneuereJetzt();
    }

    /**
     * Sofort lesen und stellen, ungebremst - nach dem Neuladen; die EINE Stelle, die liest.
     * Ungeladener Chunk: kein Lesen, es bleibt faellig (geladen wird nie). Zeilenzahl 0: die
     * Anzeige geht weg.
     */
    void erneuereJetzt() {
        if (!hatTafel()) {
            return;
        }
        if (zahl.getAsInt() <= 0) {
            faellig = false;
            text = null;
            weg();
            return;
        }
        if (!welt.isChunkLoaded(ort.x() >> 4, ort.z() >> 4)) {
            faellig = true;
            return;
        }
        zuletztMs = uhr.millis();
        faellig = false;
        lies();
        setze();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        if (!hatTafel() || !welt.equals(ereignis.getWorld())) {
            return;
        }
        for (Entity wesen : ereignis.getEntities()) {
            if (wesen.getScoreboardTags().contains(MERKZEICHEN) && wesen != tafel) {
                wesen.remove();
            }
        }
        if ((ort.x() >> 4) == ereignis.getChunk().getX()
                && (ort.z() >> 4) == ereignis.getChunk().getZ()) {
            setze();
        }
    }

    private void lies() {
        try {
            text = Component.join(JoinConfiguration.newlines(), zeilen(sprache,
                    auswahl(offene.get(), zahl.getAsInt()), bild, mark));
        } catch (RuntimeException fehler) {
            // Die alte Tafel bleibt stehen; der Zeitgeber versucht es nach ERNEUERN_MS erneut.
            if (protokoll != null) {
                protokoll.warning("Auftragstafel nicht lesbar - "
                        + fehler.getClass().getSimpleName());
            }
        }
    }

    private void setze() {
        if (text == null || zahl.getAsInt() <= 0
                || !welt.isChunkLoaded(ort.x() >> 4, ort.z() >> 4)) {
            return;
        }
        if (tafel == null || !tafel.isValid()) {
            Location stelle = new Location(welt, ort.x() + 0.5, ort.y() + 0.5, ort.z() + 0.5,
                    ort.blick(), 0.0F);
            tafel = welt.spawn(stelle, TextDisplay.class);
            tafel.setPersistent(false);
            tafel.addScoreboardTag(MERKZEICHEN);
            tafel.setBillboard(Display.Billboard.FIXED);
            tafel.setLineWidth(BREITE);
            tafel.setRotation(ort.blick(), 0.0F);
        }
        tafel.text(text);
    }
}
