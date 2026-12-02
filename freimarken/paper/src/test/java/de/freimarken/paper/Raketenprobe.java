package de.freimarken.paper;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.FireworkEffect;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Firework;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Eine Rakete, die mitschreibt, was mit ihr geschieht - fuer die Feuerwerksnaht und die
 * Schadensfrage der Feuerwerkswache (Plan 15 Zeile 18a, K6).
 *
 * <p>Alles hier ist eine Schnittstelle ({@code Firework}, {@code FireworkMeta},
 * {@code PersistentDataContainer}), also ein Stellvertreter. Die Mitschrift schreibt VOR
 * der Tat: Ein Aufruf, der wirft, ist auch ein Aufruf.
 *
 * <p>Der Datenbehaelter haelt, was gesetzt wird, und beantwortet {@code has} daraus - so
 * prueft eine Probe, dass die Marke der Hand dieselbe ist, nach der die Wache fragt.
 * {@link Serverprobe} hat einen Behaelter nur fuer Bytefelder; dieser hier kennt die Typen,
 * die die Marke braucht, und wirft bei jedem anderen.
 */
final class Raketenprobe {

    private final List<String> mitschrift = new ArrayList<>();
    private final Map<NamespacedKey, Object> daten = new HashMap<>();
    private final Map<NamespacedKey, PersistentDataType<?, ?>> typen = new HashMap<>();
    private Firework rakete;

    /** Was geschehen ist, in der Reihenfolge. */
    List<String> mitschrift() {
        return List.copyOf(mitschrift);
    }

    /** Setzt eine Marke, als haette eine Hand sie geschrieben - gibt sich selbst zurueck. */
    Raketenprobe mitMarke(NamespacedKey marke, PersistentDataType<?, ?> typ, Object wert) {
        daten.put(marke, wert);
        typen.put(marke, typ);
        return this;
    }

    /** Die Rakete - einmal gebaut, damit sie mit sich selbst gleich ist. */
    Firework rakete() {
        if (rakete != null) {
            return rakete;
        }
        rakete = (Firework) Proxy.newProxyInstance(Raketenprobe.class.getClassLoader(),
                new Class<?>[] {Firework.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getFireworkMeta" -> {
                        mitschrift.add("meta holen");
                        yield meta();
                    }
                    case "setFireworkMeta" -> {
                        mitschrift.add("meta setzen");
                        yield null;
                    }
                    case "getPersistentDataContainer" -> behaelter();
                    case "setPersistent" -> {
                        mitschrift.add("gespeichert " + werte[0]);
                        yield null;
                    }
                    case "detonate" -> {
                        mitschrift.add("gezuendet");
                        yield null;
                    }
                    case "toString" -> "Raketenprobe";
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Raketenprobe beantwortet Firework." + methode.getName()
                                    + " nicht");
                });
        return rakete;
    }

    private FireworkMeta meta() {
        return (FireworkMeta) Proxy.newProxyInstance(Raketenprobe.class.getClassLoader(),
                new Class<?>[] {FireworkMeta.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "addEffect" -> {
                        mitschrift.add("effekt " + bild((FireworkEffect) werte[0]));
                        yield null;
                    }
                    case "setPower" -> {
                        mitschrift.add("kraft " + werte[0]);
                        yield null;
                    }
                    case "toString" -> "Metaprobe";
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Raketenprobe beantwortet FireworkMeta." + methode.getName()
                                    + " nicht");
                });
    }

    private PersistentDataContainer behaelter() {
        return (PersistentDataContainer) Proxy.newProxyInstance(
                Raketenprobe.class.getClassLoader(),
                new Class<?>[] {PersistentDataContainer.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "set" -> {
                        mitschrift.add("marke " + werte[0] + " = " + werte[2]);
                        daten.put((NamespacedKey) werte[0], werte[2]);
                        typen.put((NamespacedKey) werte[0], (PersistentDataType<?, ?>) werte[1]);
                        yield null;
                    }
                    // Nur die Form MIT Typ: Gefragt wird, ob die Marke als dieser Typ dasteht.
                    case "has" -> {
                        if (werte.length != 2) {
                            throw new UnsupportedOperationException("has ohne Typ - die"
                                    + " Wache fragt mit dem Typ der Marke");
                        }
                        yield daten.containsKey((NamespacedKey) werte[0])
                                && typen.get((NamespacedKey) werte[0]) == werte[1];
                    }
                    case "toString" -> "Behaelterprobe " + daten.keySet();
                    case "hashCode" -> System.identityHashCode(eigen);
                    case "equals" -> eigen == (werte == null ? null : werte[0]);
                    default -> throw new UnsupportedOperationException(
                            "Raketenprobe beantwortet PersistentDataContainer."
                                    + methode.getName() + " nicht");
                });
    }

    /** Ein Effekt als Zeile - jede Angabe einzeln, damit ein Vertauschen auffaellt. */
    static String bild(FireworkEffect effekt) {
        List<String> farben = new ArrayList<>();
        effekt.getColors().forEach(farbe -> farben.add(hex(farbe.asRGB())));
        List<String> verblassen = new ArrayList<>();
        effekt.getFadeColors().forEach(farbe -> verblassen.add(hex(farbe.asRGB())));
        return effekt.getType() + " farben=" + farben + " verblassen=" + verblassen
                + " funkeln=" + effekt.hasFlicker() + " schweif=" + effekt.hasTrail();
    }

    private static String hex(int rgb) {
        return String.format("#%06x", rgb);
    }
}
