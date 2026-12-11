package de.freimarken.paper;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.ArrayList;
import java.util.List;

/**
 * Prueft, dass ein getippter Befehl genau den benannten Zweig des Befehlsbaums nimmt.
 *
 * <p>Jede {@link Befehlsprobe} meldet hier den Pfad jedes gelungenen {@code tippe}-Aufrufs
 * (den Pfad, den Brigadier gewaehlt hat; Argumente als {@code <name>}).
 * {@link #jederZweig} vergleicht ihn mit dem erwarteten. Das sichert nur zu: der Zweig ist
 * erreichbar, Brigadier nimmt ihn, und er wirft keinen {@code CommandSyntaxException}. WAS
 * der Zweig tut, prueft diese Klasse nicht - das bleibt Sache der fachlichen Proben.
 */
final class Befehlsdeckung {

    private static final ThreadLocal<String> LETZTER = new ThreadLocal<>();

    private Befehlsdeckung() {}

    /** Ein getippter Befehl; die Probe uebergibt, wie sie ihn tippt. */
    @FunctionalInterface
    interface Tipper {
        int tippe(String befehl) throws com.mojang.brigadier.exceptions.CommandSyntaxException;
    }

    /**
     * Tippt jeden Befehl durch den echten Baum und prueft, dass genau der benannte
     * Zweig lief und nicht warf.
     *
     * <p>Paare aus Pfad und Befehl. Der Pfad ist der, den Brigadier gewaehlt hat,
     * Argumente als {@code <name>}. Gemessen wird am zuletzt gelungenen Befehl DIESES
     * Fadens: Hat eine andere Probe den Zweig schon getippt, darf das diese nicht gruen
     * machen.
     */
    static void jederZweig(Tipper tipper, String... pfadUndBefehl) throws Exception {
        org.junit.jupiter.api.Assertions.assertEquals(0, pfadUndBefehl.length % 2);
        for (int i = 0; i < pfadUndBefehl.length; i += 2) {
            LETZTER.remove();
            try {
                tipper.tippe(pfadUndBefehl[i + 1]);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                org.junit.jupiter.api.Assertions.fail("Zweig '" + pfadUndBefehl[i]
                        + "' nicht erreichbar mit '" + pfadUndBefehl[i + 1] + "': "
                        + e.getMessage());
            }
            org.junit.jupiter.api.Assertions.assertEquals(pfadUndBefehl[i], LETZTER.get(),
                    "Befehl '" + pfadUndBefehl[i + 1] + "' lief einen anderen Zweig");
        }
    }

    /** Meldet den Pfad, den ein gelungener Befehl genommen hat. */
    static void getippt(ParseResults<CommandSourceStack> geparst) {
        CommandContextBuilder<CommandSourceStack> c = geparst.getContext();
        List<String> teile = new ArrayList<>();
        while (c != null) {
            for (var n : c.getNodes()) {
                teile.add(n.getNode() instanceof LiteralCommandNode
                        ? n.getNode().getName() : "<" + n.getNode().getName() + ">");
            }
            c = c.getChild();
        }
        LETZTER.set(String.join(" ", teile));
    }
}
