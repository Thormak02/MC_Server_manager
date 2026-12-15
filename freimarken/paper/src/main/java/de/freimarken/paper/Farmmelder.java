package de.freimarken.paper;

import de.freimarken.kern.Farmregel;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Wohin eine Wache des Farmschutzes meldet, dass sie etwas angehalten hat [13.12.2026,
 * R49 Bahn D] - dieselbe Unterschrift wie {@link Farmschutz#melde}. Eine Naht: Im Betrieb
 * ist es {@code farmschutz::melde}, in der Probe ein Schreiber.
 */
@FunctionalInterface
interface Farmmelder {

    void melde(Farmregel regel, Satz satz, Einsatz einsatz, Location ort, Player taeter);
}
