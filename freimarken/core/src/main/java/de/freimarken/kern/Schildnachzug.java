package de.freimarken.kern;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Die Schildstellen, deren Shopschild noch nachgezogen werden muss [B43] - ueber einen
 * Neustart hinweg, in einer Datei (je Zeile {@code welt x y z}).
 *
 * <p>Eingetragen wird, wenn ein Schild sich aendern soll, sein Chunk aber nicht geladen
 * ist (Besitzwechsel) oder der Abbau nur in der Ablage geschah (Tagesgebuehr).
 * Abgearbeitet wird beim Laden des Chunks, beim Start und sofort, wenn der Chunk schon
 * geladen ist. Es gilt EINE Regel ({@link #tat}): Die Zeile kennt keine Art - was zu tun
 * ist, sagt allein die Ablage zum Zeitpunkt des Abarbeitens.
 *
 * <p>Die Zeilen tragen den Weltschluessel. Wird eine Welt umbenannt, muss diese Datei
 * mitziehen (oder ihre Zeilen verfallen beim Start, weil die Welt fehlt - sie bleiben
 * dann stehen und schaden nicht).
 */
public final class Schildnachzug {

    /** Eine Schildstelle. */
    public record Stelle(String welt, int x, int y, int z) {

        /** Der Chunk in X. */
        public int chunkX() {
            return x >> 4;
        }

        /** Der Chunk in Z. */
        public int chunkZ() {
            return z >> 4;
        }

        String zeile() {
            return welt + " " + x + " " + y + " " + z;
        }

        static Stelle aus(String zeile) {
            String[] teile = zeile.trim().split(" ");
            if (teile.length != 4 || teile[0].isEmpty()) {
                return null;
            }
            try {
                return new Stelle(teile[0], Integer.parseInt(teile[1]),
                        Integer.parseInt(teile[2]), Integer.parseInt(teile[3]));
            } catch (NumberFormatException fehler) {
                return null;
            }
        }
    }

    /** Was mit einer Stelle geschieht. */
    public enum Tat {
        /** Eintrag da, Schild da: Schild aus der Ablage neu schreiben. */
        SCHREIBEN,
        /** Kein Eintrag, Schild da: Schild weg. */
        WEG,
        /** Kein Schild: nur die Zeile streichen. */
        STREICHEN
    }

    /** Die EINE Regel. In jedem Fall wird die Zeile danach gestrichen. */
    public static Tat tat(boolean eintragDa, boolean schildDa) {
        if (!schildDa) {
            return Tat.STREICHEN;
        }
        return eintragDa ? Tat.SCHREIBEN : Tat.WEG;
    }

    private final Path datei;
    private final Set<Stelle> offen = new LinkedHashSet<>();

    /**
     * Liest die Datei, wenn es sie gibt. Unlesbare Zeilen werden uebergangen. Ohne Datei
     * ({@code null}) nur im Arbeitsspeicher.
     */
    public Schildnachzug(Path datei) {
        this.datei = datei;
        if (datei != null && Files.isRegularFile(datei)) {
            try {
                for (String zeile : Files.readAllLines(datei, StandardCharsets.UTF_8)) {
                    Stelle s = Stelle.aus(zeile);
                    if (s != null) {
                        offen.add(s);
                    }
                }
            } catch (IOException fehler) {
                throw new UncheckedIOException(fehler);
            }
        }
    }

    /** Traegt eine Stelle ein und schreibt die Datei. Doppelt eingetragen bleibt einmal. */
    public synchronized void merke(Stelle stelle) {
        if (offen.add(stelle)) {
            speichere();
        }
    }

    /** Die offenen Stellen in einem Chunk. */
    public synchronized List<Stelle> imChunk(String welt, int chunkX, int chunkZ) {
        List<Stelle> dort = new ArrayList<>();
        for (Stelle s : offen) {
            if (s.welt().equals(welt) && s.chunkX() == chunkX && s.chunkZ() == chunkZ) {
                dort.add(s);
            }
        }
        return dort;
    }

    /** Ob nichts offen ist - der schnelle Weg beim Chunkladen. */
    public synchronized boolean leer() {
        return offen.isEmpty();
    }

    /** Alle offenen Stellen. */
    public synchronized List<Stelle> alle() {
        return List.copyOf(offen);
    }

    /** Streicht eine abgearbeitete Stelle und schreibt die Datei. */
    public synchronized void streiche(Stelle stelle) {
        if (offen.remove(stelle)) {
            speichere();
        }
    }

    private void speichere() {
        if (datei == null) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (Stelle s : offen) {
            text.append(s.zeile()).append('\n');
        }
        try {
            Path ordner = datei.toAbsolutePath().getParent();
            if (ordner != null) {
                Files.createDirectories(ordner);
            }
            Path neu = datei.resolveSibling(datei.getFileName() + ".neu");
            Files.writeString(neu, text.toString(), StandardCharsets.UTF_8);
            Files.move(neu, datei, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException fehler) {
            throw new UncheckedIOException(fehler);
        }
    }
}
