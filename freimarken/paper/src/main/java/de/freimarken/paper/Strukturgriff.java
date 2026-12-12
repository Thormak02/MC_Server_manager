package de.freimarken.paper;

import de.freimarken.kern.Bauplan;
import de.freimarken.kern.Quader;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.structure.Structure;
import org.bukkit.structure.StructureManager;
import org.bukkit.util.BoundingBox;

/**
 * Gespeicherte Bauwerke laden, setzen und sichern - die dritte Bukkit-Naht Altfurts.
 *
 * <p><b>Warum es diese Naht gibt</b> [23.11.2026]: Der gerechnete Bauplan hat genau das
 * erzeugt, was ein gerechneter Bauplan erzeugt - neun gleichfoermige Haeuser. Schoene
 * mittelalterliche Haeuser werden von HAND gebaut. Was dabei bisher fehlte, war die
 * Haltbarkeit: Ein von Hand gesetztes Haus ueberlebt keinen Weltverlust. Diese Naht
 * schliesst beides zusammen - was von Hand steht, wird in eine Datei gesichert, und die
 * Datei wird beim naechsten Start wieder gesetzt.
 *
 * <p><b>Kein eigener NBT-Leser</b>: Paper hat die Schnittstelle schon
 * ({@link StructureManager}), und sie liest genau das Format, in das auch der
 * Strukturblock des Spiels und WorldEdit ({@code //schem save structure}) schreiben. Ein
 * zweiter Leser waere eine zweite Wahrheit ueber ein Dateiformat, das Mojang pflegt.
 *
 * <p><b>Die Naht ist noetig, weil nichts davon ohne Server geht</b>: {@code loadStructure}
 * liest eine Datei ueber den Server, {@code place} setzt Bloecke und Blockwesen. Dieselbe
 * Lage wie beim {@code Truhengriff} der Wolkeninsel und beim {@code Feingriff} fuer Tuer
 * und Schild.
 *
 * <p><b>Hereingegeben werden NAMEN, ein Quader und GRADE</b> - keine Datei, keine
 * {@code Location} und keine {@code StructureRotation}. Alles andere zoege Bukkit in die
 * Geometrie des Kerns.
 */
interface Strukturgriff {

    /** Der Ordner unter dem Serververzeichnis, in dem die Bauwerke liegen. */
    String ORDNER = "bauten";

    /**
     * Die Groesse der gespeicherten Struktur - oder {@code null}, wenn es sie nicht gibt.
     *
     * <p>{@code null} und kein Wurf: Keine Datei zu haben ist der Normalfall. Dann baut
     * der gerechnete Bauplan.
     *
     * @return drei Zahlen - Breite (X), Hoehe (Y), Tiefe (Z), ungedreht
     */
    int[] groesse(String name);

    /**
     * Setzt die Struktur in diesen Quader, um {@code grad} im Uhrzeigersinn gedreht.
     *
     * @return wie viele Bloecke die Struktur umfasst, oder 0 wenn nichts gesetzt wurde
     */
    int setze(String name, Quader bereich, int grad);

    /**
     * Sichert diesen Quader als Struktur unter diesem Namen.
     *
     * @return eine Klage als Text, oder {@code null} bei Erfolg
     */
    String sichere(String name, Quader bereich);

    /**
     * Weicht dieses Wesen im Quader, bevor die Struktur neu gesetzt wird?
     *
     * <p>Die Struktur bringt ihre Wesen mit (Rahmen, Ruestungsstaender, Bilder). Steht das
     * Haus noch halb und wird neu gesetzt, standen die alten Wesen daneben - doppelt. Es
     * weicht darum, was dieselbe ART hat wie ein mitgebrachtes Wesen; nie ein Spieler und
     * nie ein Wesen, das das Plugin selbst fuehrt (Figur, Tafel, Statue).
     *
     * @param typ         der Name der Wesensart ({@code EntityType.name()})
     * @param vomPlugin   ob das Wesen ein Merkzeichen des Plugins traegt ({@link #vomPlugin})
     * @param mitgebracht die Arten, die die Struktur mitbringt
     */
    static boolean weicht(String typ, boolean spieler, boolean vomPlugin,
            Set<String> mitgebracht) {
        return typ != null && !spieler && !vomPlugin && mitgebracht.contains(typ);
    }

    /**
     * Traegt ein Wesen ein Merkzeichen des Plugins? Jede Tafel und Figur hat ein
     * {@code freimarken-...}-Etikett oder einen Datenschluessel im Raum {@code freimarken}.
     *
     * <p>Solche Wesen fuehrt das Plugin selbst. Eine Struktur, die eines beim Sichern
     * mitgenommen hat, bringt beim Setzen eine ZWEITE Fassung - die wird gleich danach
     * entfernt; das Original bleibt.
     */
    static boolean vomPlugin(Set<String> etiketten, Set<String> schluesselraeume) {
        for (String etikett : etiketten) {
            if (etikett.startsWith(MERKVORSILBE)) {
                return true;
            }
        }
        return schluesselraeume.contains(SCHLUESSELRAUM);
    }

    /**
     * Ein Wesen im Kasten, wie die Bauhand es vergleicht: Kennung, Art, Blockstelle und die
     * Merkzeichen des Plugins (Etiketten {@code freimarken...} und Datenschluessel im Raum
     * {@code freimarken}, als Text). Leere Merkzeichen = kein Plugin-Wesen.
     */
    record Wesenbild(java.util.UUID id, String typ, int x, int y, int z, Set<String> merk) {
        public Wesenbild {
            merk = Set.copyOf(merk);
        }
    }

    /**
     * Die zweiten Fassungen nach dem Setzen [F40-Behebung, 12.12.2026]: ein Plugin-Wesen,
     * das VORHER nicht da war UND einen Zwilling von vorher hat - gleiche Art, gleiche
     * Blockstelle, gleiche Merkzeichen. Nur das ist sicher eine Kopie aus der Datei.
     *
     * <p>Frueher hiess es "neu und vom Plugin". Waren die Wesen eines Chunks beim Zaehlen
     * noch nicht geladen, kam das ORIGINAL erst nach dem Setzen dazu und galt als neu - es
     * wurde mit entfernt. Ohne Zwilling bleibt ein Wesen jetzt stehen: Lieber eine Figur
     * doppelt als eine weg.
     */
    static Set<java.util.UUID> zweitfassungen(Collection<Wesenbild> vorher,
            Collection<Wesenbild> nachher) {
        Set<java.util.UUID> alt = new HashSet<>();
        Set<List<Object>> zwillinge = new HashSet<>();
        for (Wesenbild w : vorher) {
            alt.add(w.id());
            if (!w.merk().isEmpty()) {
                zwillinge.add(List.of(w.typ(), w.x(), w.y(), w.z(), w.merk()));
            }
        }
        Set<java.util.UUID> weg = new HashSet<>();
        for (Wesenbild w : nachher) {
            if (!alt.contains(w.id()) && !w.merk().isEmpty()
                    && zwillinge.contains(List.of(w.typ(), w.x(), w.y(), w.z(), w.merk()))) {
                weg.add(w.id());
            }
        }
        return weg;
    }

    /** Die Chunknummern (von, bis einschliesslich) zu Blockstellen von, bis einschliesslich. */
    static int[] chunkspanne(int vonBlock, int bisBlock) {
        return new int[]{Math.floorDiv(Math.min(vonBlock, bisBlock), 16),
                Math.floorDiv(Math.max(vonBlock, bisBlock), 16)};
    }

    /** Die Vorsilbe aller Etiketten des Plugins ({@code freimarken-figur} u.a.). */
    String MERKVORSILBE = "freimarken";

    /** Der Raum der Datenschluessel des Plugins. */
    String SCHLUESSELRAUM = "freimarken";

    /** Der Griff auf die echte Welt. */
    record AufDerWelt(World welt, StructureManager verwaltung, File ordner)
            implements Strukturgriff {

        /**
         * Die Datei zu einem Namen - und KEIN Pfad aus dem Namen.
         *
         * <p>Der Name kommt aus der {@code config.yml}, also von einem Menschen. Ein
         * {@code ../} darin fuehrte sonst aus dem Ordner heraus - dieselbe Falle wie beim
         * Weltnamen, der einmal ein {@code shutil.rmtree} in den Nachbarordner geschickt
         * hat. {@link de.freimarken.kern.Platzhalterbau} laesst nur Kleinbuchstaben,
         * Ziffern, Bindestrich und Unterstrich zu; hier wird es ein zweites Mal
         * sichergestellt, weil diese Klasse eine DATEI anfasst.
         */
        private File datei(String name) {
            String sauber = name.trim().toLowerCase(Locale.ROOT);
            if (!sauber.matches(de.freimarken.kern.Platzhalterbau.MUSTER)) {
                return null;
            }
            return new File(ordner, sauber + ".nbt");
        }

        @Override
        public int[] groesse(String name) {
            Structure struktur = lade(name);
            if (struktur == null) {
                return null;
            }
            var masse = struktur.getSize();
            return new int[]{masse.getBlockX(), masse.getBlockY(), masse.getBlockZ()};
        }

        private Structure lade(String name) {
            File datei = datei(name);
            if (datei == null || !datei.isFile()) {
                return null;
            }
            try {
                return verwaltung.loadStructure(datei);
            } catch (IOException | IllegalArgumentException nichtLesbar) {
                // Kein Wurf: Eine kaputte Datei ist eine Fehleingabe des Betreibers, und
                // der gerechnete Bauplan springt dafuer ein. Gemeldet wird es vom
                // Aufrufer, der den Betreiber kennt.
                return null;
            }
        }

        @Override
        public int setze(String name, Quader bereich, int grad) {
            Structure struktur = lade(name);
            if (struktur == null) {
                return 0;
            }
            var masse = struktur.getSize();
            // DIE ECKE WANDERT MIT DER DREHUNG: Minecraft dreht um die gesetzte
            // Stelle, und die Struktur waechst danach in eine andere Richtung. Ohne
            // Ausgleich stuende ein gedrehtes Haus neben seinem Quader.
            //
            // Gerechnet wird der Ausgleich im KERN, wo Proben die vier gemessenen
            // Faelle halten; hier wird nur die Groesse der Datei hereingegeben.
            int breite = masse.getBlockX();
            int tiefe = masse.getBlockZ();
            int x = Bauplan.setzstelleX(bereich, grad, breite, tiefe);
            int z = Bauplan.setzstelleZ(bereich, grad, breite, tiefe);
            Location stelle = new Location(welt, x, bereich.vonY(), z);
            BoundingBox kasten = new BoundingBox(bereich.vonX(), bereich.vonY(),
                    bereich.vonZ(), bereich.bisX() + 1, bereich.bisY() + 1,
                    bereich.bisZ() + 1);
            // ERST LADEN, DANN RAEUMEN [F40-Behebung, 12.12.2026]: Gesetzt wird beim Start,
            // wenn die Chunks Altfurts samt ihrer Wesen meist noch nicht geladen sind.
            // Die Umkreisabfrage laedt nichts - sie sah dann keine alten Rahmen, und nach dem
            // Setzen standen sie doppelt. getChunkAt laedt den Chunk, getEntities seine
            // Wesen. Sind sie danach trotzdem nicht da (nicht am Server gemessen), wird
            // gar nicht geraeumt: lieber ein Rahmen doppelt als eine Figur weg.
            List<Entity> vorher = wesenImKasten(bereich, kasten);
            if (vorher != null) {
                vorher = raeumeWesen(struktur, vorher);
            }
            struktur.place(stelle, true, drehung(grad), Mirror.NONE, 0, 1.0f,
                    new Random());
            if (vorher != null) {
                entferneZweitfassungen(bereich, kasten, vorher);
            }
            return masse.getBlockX() * masse.getBlockY() * masse.getBlockZ();
        }

        /**
         * Alle Wesen im Kasten - jeder Chunk des Bereichs wird dafuer geladen, samt Wesen.
         *
         * @return {@code null}, wenn die Wesen eines Chunks trotzdem nicht geladen sind
         */
        private List<Entity> wesenImKasten(Quader bereich, BoundingBox kasten) {
            int[] xs = chunkspanne(bereich.vonX(), bereich.bisX());
            int[] zs = chunkspanne(bereich.vonZ(), bereich.bisZ());
            List<Entity> raus = new ArrayList<>();
            for (int cx = xs[0]; cx <= xs[1]; cx++) {
                for (int cz = zs[0]; cz <= zs[1]; cz++) {
                    Chunk chunk = welt.getChunkAt(cx, cz);
                    Entity[] da = chunk.getEntities();
                    if (!chunk.isEntitiesLoaded()) {
                        return null;
                    }
                    for (Entity wesen : da) {
                        if (kasten.contains(wesen.getLocation().toVector())) {
                            raus.add(wesen);
                        }
                    }
                }
            }
            return raus;
        }

        /**
         * Entfernt aus den Wesen im Kasten die, die die Struktur gleich noch einmal bringt.
         *
         * @return die Wesen, die danach noch im Kasten stehen
         */
        private List<Entity> raeumeWesen(Structure struktur, List<Entity> imKasten) {
            Set<String> mitgebracht = new HashSet<>();
            for (Entity wesen : struktur.getEntities()) {
                mitgebracht.add(wesen.getType().name());
            }
            List<Entity> bleiben = new ArrayList<>();
            for (Entity alt : imKasten) {
                if (weicht(alt.getType().name(), alt instanceof Player, vomPlugin(alt),
                        mitgebracht)) {
                    alt.remove();
                } else {
                    bleiben.add(alt);
                }
            }
            return bleiben;
        }

        /** Entfernt die zweiten Fassungen ({@link Strukturgriff#zweitfassungen}). */
        private void entferneZweitfassungen(Quader bereich, BoundingBox kasten,
                List<Entity> vorher) {
            List<Entity> nachher = wesenImKasten(bereich, kasten);
            if (nachher == null) {
                return;
            }
            List<Wesenbild> alt = new ArrayList<>();
            for (Entity w : vorher) {
                alt.add(bild(w));
            }
            List<Wesenbild> neu = new ArrayList<>();
            for (Entity w : nachher) {
                neu.add(bild(w));
            }
            Set<java.util.UUID> weg = zweitfassungen(alt, neu);
            for (Entity w : nachher) {
                if (weg.contains(w.getUniqueId())) {
                    w.remove();
                }
            }
        }

        private static Wesenbild bild(Entity wesen) {
            Set<String> merk = new HashSet<>();
            for (String etikett : wesen.getScoreboardTags()) {
                if (etikett.startsWith(MERKVORSILBE)) {
                    merk.add(etikett);
                }
            }
            for (org.bukkit.NamespacedKey k : wesen.getPersistentDataContainer().getKeys()) {
                if (SCHLUESSELRAUM.equals(k.getNamespace())) {
                    merk.add(k.asString());
                }
            }
            Location ort = wesen.getLocation();
            return new Wesenbild(wesen.getUniqueId(), wesen.getType().name(),
                    ort.getBlockX(), ort.getBlockY(), ort.getBlockZ(), merk);
        }

        private static boolean vomPlugin(Entity wesen) {
            Set<String> raeume = new HashSet<>();
            for (org.bukkit.NamespacedKey schluessel
                    : wesen.getPersistentDataContainer().getKeys()) {
                raeume.add(schluessel.getNamespace());
            }
            return Strukturgriff.vomPlugin(wesen.getScoreboardTags(), raeume);
        }

        @Override
        public String sichere(String name, Quader bereich) {
            File datei = datei(name);
            if (datei == null) {
                return "\"" + name + "\" ist kein Name, aus dem eine Datei werden darf.";
            }
            try {
                if (!ordner.isDirectory() && !ordner.mkdirs()) {
                    return "Der Ordner " + ordner + " liess sich nicht anlegen.";
                }
                Structure struktur = verwaltung.createStructure();
                // DIE ZWEITE ECKE IST AUSSCHLIESSEND - am laufenden Server GEMESSEN
                // [23.11.2026]: Ohne das +1 kam ein Quader von 11x14x7 als Struktur von
                // 10x13x6 heraus, bei jeder Groesse genau eine Ebene zu wenig je Achse.
                // Nicht Luft war der Grund (die Datei enthielt 525 Luftbloecke von 780),
                // sondern dass fill die Groesse als DIFFERENZ der beiden Stellen nimmt.
                // Eine fehlende Ebene ist die halbe Wand eines Hauses.
                struktur.fill(new Location(welt, bereich.vonX(), bereich.vonY(),
                                bereich.vonZ()),
                        new Location(welt, bereich.bisX() + 1, bereich.bisY() + 1,
                                bereich.bisZ() + 1), true);
                verwaltung.saveStructure(datei, struktur);
                return null;
            } catch (IOException | IllegalArgumentException nichtSchreibbar) {
                return "\"" + name + "\" liess sich nicht sichern: "
                        + nichtSchreibbar.getMessage();
            }
        }

        /** Die Bukkit-Drehung zu einer Gradzahl - die EINE Stelle dieser Zuordnung. */
        private static StructureRotation drehung(int grad) {
            return switch (grad) {
                case 90 -> StructureRotation.CLOCKWISE_90;
                case 180 -> StructureRotation.CLOCKWISE_180;
                case 270 -> StructureRotation.COUNTERCLOCKWISE_90;
                default -> StructureRotation.NONE;
            };
        }
    }
}
