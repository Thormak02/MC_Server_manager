package de.freimarken.paper;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.persistence.PersistentDataType;

/**
 * EIN SPAWNER, wie ihn die Farmwesenwache sieht [13.12.2026, R49 Bahn D]: der Zaehler der
 * erzeugten Wesen, der Ursprungswert der Reichweite und die Reichweite selbst. Eine Naht -
 * im Betrieb steht der Block dahinter ({@link #vonBlock}), in der Probe eine Tafel.
 *
 * <p>Der Zaehler zaehlt VERBRAUCHTE Wesen und nicht den Rest: Wer {@code vorrat} anhebt,
 * hat damit von selbst wieder Vorrat. Stillgelegt wird mit Reichweite 0 (nie negativ -
 * negativ hiesse "immer aktiv"); der Ursprungswert steht daneben, damit jede Aenderung
 * der Regel den Spawner zurueckholen kann.
 */
interface Spawnerzelle {

    NamespacedKey VERBRAUCHT = new NamespacedKey("farmschutz", "spawner-verbraucht");
    NamespacedKey URSPRUNG = new NamespacedKey("farmschutz", "spawner-ursprung");

    int verbraucht();

    void setzeVerbraucht(int anzahl);

    /** Die Reichweite vor dem Stilllegen - oder {@code null}, wenn der Spawner nie still war. */
    Integer ursprung();

    void setzeUrsprung(int reichweite);

    void loescheUrsprung();

    int reichweite();

    void setzeReichweite(int reichweite);

    /** Schreibt den Stand in den Block. */
    void speichere();

    Location ort();

    /** Die Zelle eines echten Blocks. */
    static Spawnerzelle vonBlock(CreatureSpawner spawner) {
        return new Spawnerzelle() {
            @Override
            public int verbraucht() {
                return spawner.getPersistentDataContainer().getOrDefault(VERBRAUCHT,
                        PersistentDataType.INTEGER, 0);
            }

            @Override
            public void setzeVerbraucht(int anzahl) {
                spawner.getPersistentDataContainer().set(VERBRAUCHT,
                        PersistentDataType.INTEGER, anzahl);
            }

            @Override
            public Integer ursprung() {
                return spawner.getPersistentDataContainer().get(URSPRUNG,
                        PersistentDataType.INTEGER);
            }

            @Override
            public void setzeUrsprung(int reichweite) {
                spawner.getPersistentDataContainer().set(URSPRUNG,
                        PersistentDataType.INTEGER, reichweite);
            }

            @Override
            public void loescheUrsprung() {
                spawner.getPersistentDataContainer().remove(URSPRUNG);
            }

            @Override
            public int reichweite() {
                return spawner.getRequiredPlayerRange();
            }

            @Override
            public void setzeReichweite(int reichweite) {
                spawner.setRequiredPlayerRange(Math.max(0, reichweite));
            }

            @Override
            public void speichere() {
                spawner.update(true, false);
            }

            @Override
            public Location ort() {
                return spawner.getLocation();
            }
        };
    }
}
