package de.freimarken.paper;

import de.freimarken.kern.Einheit;
import de.freimarken.kern.Hochwaldbuch;
import de.freimarken.kern.Sicherung;
import de.freimarken.kern.Tat;
import de.freimarken.kern.Zustaendigkeit;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Der Schutz der Hochwald-Sicherungen [13.12.2026, V45] - eine
 * {@link Schutzwache.Ortsregel} und keine eigene Wache: Die fuenfzehn Zugaenge der
 * Schutzwache (Bloecke, Eimer, Feuer, Rahmen, Wesen, Behaelter ...) gelten damit auch
 * hier, an EINER Stelle.
 *
 * <p>Der Hochwald ist Freibau: Ohne Sicherung an der Stelle sagt diese Regel
 * {@code NICHT_ZUSTAENDIG}, und die Schutzwache laesst in einer fremden Welt alles zu. In
 * einem gesicherten Feld baut nur der Eigentuemer.
 *
 * <p>Gefragt wird der SPEICHER des Buches, nie die Datenbank. Konnte das Buch beim Start
 * nicht laden ({@code buch == null}), ist im ganzen Hochwald alles VERBOTEN - die sichere
 * Richtung: Ein stilles Ja liesse jeden in jeder Sicherung abbauen.
 */
final class Hochwaldwache implements Schutzwache.Ortsregel {

    private final Hochwaldbuch buch;
    private final String weltschluessel;
    private final Sprache sprache;

    Hochwaldwache(Hochwaldbuch buch, String weltschluessel, Sprache sprache) {
        if (weltschluessel == null || weltschluessel.isBlank()) {
            throw new IllegalArgumentException("Ohne Welt sucht die Hochwaldwache in JEDER"
                    + " Welt nach Sicherungen");
        }
        this.buch = buch;
        this.weltschluessel = weltschluessel;
        this.sprache = sprache;
    }

    @Override
    public Urteil pruefe(Player spieler, Tat tat, Location ort) {
        if (!zustaendig(ort)) {
            return Urteil.NICHT_ZUSTAENDIG;
        }
        if (buch == null) {
            return Urteil.VERBOTEN;
        }
        Optional<Sicherung> hier = buch.an(weltschluessel, ort.getBlockX(), ort.getBlockZ());
        if (hier.isEmpty()) {
            return Urteil.NICHT_ZUSTAENDIG;
        }
        return spieler != null && hier.get().darfBauen(spieler.getUniqueId())
                ? Urteil.ERLAUBT
                : Urteil.VERBOTEN;
    }

    @Override
    public Component grund(Player spieler, Tat tat, Location ort) {
        if (buch == null) {
            return sprache.eineZeile(WacheSatz.SCHUTZ_HOCHWALD_GESTOERT, Einsatz.keine());
        }
        String wem = zustaendig(ort)
                ? buch.an(weltschluessel, ort.getBlockX(), ort.getBlockZ())
                        .map(s -> Spielername.von(s.eigentuemer())).orElse("-")
                : "-";
        return sprache.eineZeile(WacheSatz.SCHUTZ_HOCHWALD_FREMD,
                Einsatz.von("eigentuemer", wem));
    }

    // === Die Sicherung als BESITZ ohne Spieler [13.12.2026, R49 Bahn B] ==========
    //
    // Die Schutzwache fragt "darf DIESER SPIELER hier bauen". Die Weltwache (Creeper, TNT,
    // Verwuester, Feuer, Sculk) und die Ortsregel der Gegner fragen "gehoert dieser Block
    // jemandem" - ohne Spieler. Beide Antworten kommen aus DEMSELBEN Buch.

    /** Die Art der Einheit einer Hochwald-Sicherung - neben parzelle, insel, wolke ... */
    static final String ART = "sicherung";

    /** Der Weltschluessel des Hochwalds (namensraum:name). */
    String weltschluessel() {
        return weltschluessel;
    }

    /**
     * Die Sicherung an dieser Stelle als {@link Einheit} - leer in jeder anderen Welt und
     * auf Freibau. WIRFT, wenn das Buch beim Start nicht laden konnte: Der Aufrufer faengt
     * und waehlt die strenge Richtung (Muster {@link Zustaendigkeit}).
     */
    Optional<Einheit> einheitAn(String welt, int x, int z) {
        if (!weltschluessel.equals(welt)) {
            return Optional.empty();
        }
        if (buch == null) {
            throw new IllegalStateException("Die Hochwald-Sicherungen sind nicht geladen");
        }
        return buch.an(welt, x, z).map(s -> new Einheit(ART, s.id()));
    }

    /**
     * Dieselbe Frage als Zustaendigkeit - fuer die Weltwache. [R50 G50] EIN Objekt: Die
     * Weltwache fragt es bei jedem Fliess- und Kolbenereignis im Hochwald, und ein
     * frisches Lambda je Frage waere Muell auf dem heissesten Weg.
     *
     * <p>Die Einheit ist hier der EIGENTUEMER, nicht das Feld: Das 32er-Raster des Hochwalds
     * hat keine Luecke, und wer zwei Felder nebeneinander sichert, baut eine Wasserfarm oder
     * Kolbentuer ueber die innere Grenze - fuer ihn bleibt alles erlaubt. Die Nummer ist der
     * Eigentuemer-Schluessel (64 Bit aus der UUID, ohne Suche im Buch), die Art eine eigene,
     * damit sie nie mit einer Feldnummer verwechselt wird.
     */
    Zustaendigkeit alsZustaendigkeit() {
        return zustaendigkeit;
    }

    private final Zustaendigkeit zustaendigkeit = this::eigentuemerAn;

    /** Art der Eigentuemer-Einheit fuer die Weltwache [R50 G50]. */
    static final String ART_EIGENTUEMER = "sicherung-eigentuemer";

    /** Wie {@link #einheitAn}, nur je Eigentuemer statt je Feld. Wirft wie jene. */
    Optional<Einheit> eigentuemerAn(String welt, int x, int z) {
        if (!weltschluessel.equals(welt)) {
            return Optional.empty();
        }
        if (buch == null) {
            throw new IllegalStateException("Die Hochwald-Sicherungen sind nicht geladen");
        }
        return buch.an(welt, x, z).map(s -> new Einheit(ART_EIGENTUEMER,
                s.eigentuemer().getMostSignificantBits()
                        ^ s.eigentuemer().getLeastSignificantBits()));
    }

    /** Ob dieser Spieler an dieser Stelle Eigentuemer der Sicherung ist (ohne Buch: nein). */
    boolean istEigen(UUID spieler, String welt, int x, int z) {
        return spieler != null && buch != null && weltschluessel.equals(welt)
                && buch.an(welt, x, z).map(s -> s.darfBauen(spieler)).orElse(false);
    }

    /** Die Kante eines Feldes - der Abtastschritt fuer Rechteckfragen (ohne Buch: 1). */
    int feldgroesse() {
        return buch == null ? 1 : buch.feldgroesse();
    }

    /** Die WELT entscheidet - ob dort eine Sicherung liegt, sagt erst {@link #pruefe}. */
    @Override
    public boolean zustaendig(Location ort) {
        return ort != null && ort.getWorld() != null
                && weltschluessel.equals(ort.getWorld().key().asString());
    }
}
