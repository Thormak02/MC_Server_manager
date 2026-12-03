package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Was eine Ware in den Kistenshops der Spieler kostet - ein ANGEBOTSPREIS.
 *
 * @param ware        ihr Name aus dem Warenkorb
 * @param hundertstel der Preis je Stueck in hundertstel Mark
 * @param haendler    wie viele Spieler sie anbieten
 */
public record Warenpreis(String ware, long hundertstel, int haendler) {

    public Warenpreis {
        if (ware == null || hundertstel < 0L || haendler < 1) {
            throw new IllegalArgumentException("Kein Preis: " + ware + " " + hundertstel + " von "
                    + haendler + " Haendlern");
        }
    }

    /**
     * Die Preise des Warenkorbs: je Haendler sein guenstigstes Stueck, daraus der Median. Eine
     * Ware mit weniger als {@link Berichtswerte#mindestensKonten} Haendlern fehlt.
     *
     * @param art der Gegenstand einer Ware ({@code iron_ingot}); leer, wenn sie eine
     *            Besonderheit hat oder nicht lesbar ist
     */
    public static List<Warenpreis> aus(Collection<Kistenshop> shops,
                                       Function<Warenprobe, Optional<String>> art,
                                       Berichtswerte werte) {
        Map<String, Map<UUID, Long>> jeWare = new HashMap<>();
        for (Kistenshop shop : shops) {
            if (!shop.demBund() && shop.verkauftWare()) {
                art.apply(shop.ware()).ifPresent(gegenstand -> jeWare
                        .computeIfAbsent(gegenstand, neu -> new HashMap<>())
                        .merge(shop.besitzer(), jeStueck(shop), Math::min));
            }
        }
        List<Warenpreis> preise = new ArrayList<>();
        werte.warenkorb().forEach((gegenstand, name) -> {
            List<Long> angebote = jeWare.getOrDefault(gegenstand, Map.of()).values().stream()
                    .sorted().toList();
            if (angebote.size() >= werte.mindestensKonten()) {
                preise.add(new Warenpreis(name, median(angebote), angebote.size()));
            }
        });
        return preise;
    }

    /** Kaufmaennisch gerundet. */
    private static long jeStueck(Kistenshop shop) {
        return (shop.kaufpreis() * 100L + shop.menge() / 2L) / shop.menge();
    }

    /** Bei gerader Zahl die Mitte der zwei mittleren, abgerundet. */
    private static long median(List<Long> sortiert) {
        int mitte = sortiert.size() / 2;
        return sortiert.size() % 2 == 1 ? sortiert.get(mitte)
                : (sortiert.get(mitte - 1) + sortiert.get(mitte)) / 2L;
    }
}
