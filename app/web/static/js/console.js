/*
 * Server-Konsole als Kommandofenster (console.html).
 *
 * - Ausgabe kommt ueber den Websocket /ws/servers/<id>/console. Beim Verbinden
 *   schickt der Server die letzten Zeilen noch einmal; darum wird die Ausgabe dann
 *   geleert und neu aufgebaut (sonst stuende alles doppelt da). Reisst die Verbindung
 *   ab, wird mit wachsender Pause neu verbunden - ausser der Server hat sie wegen
 *   fehlender Anmeldung/Rechte geschlossen (1008).
 * - Gesendet wird ueber denselben POST wie das alte Formular, per fetch mit
 *   "Accept: application/json". Rechte, Befehlspruefung und Audit-Log bleiben damit
 *   im Server (send_console_command). Was der Server antwortet, kommt ohnehin ueber
 *   den Websocket; eine Meldung wird nur bei einer Absage gezeigt (oder wenn der
 *   Websocket gerade nicht steht).
 * - Verlauf mit Pfeil hoch/runter, je Nutzer und Server im Browser gemerkt
 *   (localStorage, darf fehlen).
 * - Mitlaufen: Wer nach oben scrollt, haelt es an; ein Knopf springt zurueck.
 * - Tab ergaenzt nur aus echten Quellen: Spieler, die laut Manager gerade online sind
 *   (/api/servers/<id>/players), und am Zeilenanfang Befehle aus dem eigenen Verlauf.
 *   Gibt es keinen Treffer, bleibt Tab die normale Taste (Fokus weiter).
 */
(function () {
    "use strict";

    var serverId = window.MCSM_CONSOLE_SERVER_ID;
    if (!serverId) {
        return;
    }

    var output = document.getElementById("console-output");
    if (!output) {
        return;
    }

    var fenster = document.getElementById("konsole-fenster") || output.parentNode;
    var pausiertKnopf = document.getElementById("konsole-pausiert");
    var form = document.getElementById("konsole-zeile");
    var input = document.getElementById("console-command");

    var MAX_ZEILEN = 1200;
    var UNTEN_SPIELRAUM = 24;

    // ---------------------------------------------------------------- Ausgabe

    var folgt = true;

    function istUnten() {
        return output.scrollHeight - output.scrollTop - output.clientHeight <= UNTEN_SPIELRAUM;
    }

    function zeigePause(an) {
        if (pausiertKnopf) {
            pausiertKnopf.hidden = !an;
        }
    }

    function nachUnten() {
        output.scrollTop = output.scrollHeight;
        folgt = true;
        zeigePause(false);
    }

    output.addEventListener("scroll", function () {
        folgt = istUnten();
        if (folgt) {
            zeigePause(false);
        }
    });

    if (pausiertKnopf) {
        pausiertKnopf.addEventListener("click", function (event) {
            event.stopPropagation();
            nachUnten();
            if (input) {
                input.focus({ preventScroll: true });
            }
        });
    }

    function zeileAnhaengen(text, klasse) {
        var warUnten = folgt;
        var row = document.createElement("div");
        row.textContent = text;
        if (klasse) {
            row.className = klasse;
        }
        output.appendChild(row);

        // Oben kuerzen, ohne dass eine hochgescrollte Ansicht springt.
        var weg = 0;
        while (output.childElementCount > MAX_ZEILEN) {
            weg += output.firstElementChild.offsetHeight;
            output.removeChild(output.firstElementChild);
        }
        if (warUnten) {
            nachUnten();
        } else {
            if (weg) {
                output.scrollTop = Math.max(0, output.scrollTop - weg);
            }
            zeigePause(true);
        }
    }

    function systemZeile(text, fehler) {
        zeileAnhaengen("[SYSTEM] " + text, fehler ? "konsole-fehler" : "konsole-system");
    }

    nachUnten();

    // -------------------------------------------------------------- Websocket

    var socket = null;
    var socketOffen = false;
    var wiederPause = 1000;
    // Gescheiterte Versuche seit der letzten offenen Verbindung: Ab dem zweiten steht
    // einmal eine Zeile da - sonst haelt man die gerenderte Vorgeschichte fuer live.
    var fehlVersuche = 0;
    // Geleert wird erst, wenn die Vorgeschichte wirklich kommt (erste Nachricht), nicht
    // schon in onopen: Der Server nimmt die Verbindung vor der Rechtepruefung an und
    // schliesst bei abgelaufener Sitzung gleich wieder mit 1008 - dann bleibt die Seite.
    var leerenAusstehend = false;
    var protocol = window.location.protocol === "https:" ? "wss" : "ws";
    var wsUrl = protocol + "://" + window.location.host + "/ws/servers/" + serverId + "/console";

    function verbinden() {
        try {
            socket = new WebSocket(wsUrl);
        } catch (err) {
            systemZeile("WebSocket konnte nicht geoeffnet werden.", true);
            return;
        }
        socket.onopen = function () {
            socketOffen = true;
            wiederPause = 1000;
            fehlVersuche = 0;
            leerenAusstehend = true;
        };
        socket.onmessage = function (event) {
            if (leerenAusstehend) {
                // Der Server schickt zuerst die Vorgeschichte - die Seite hat sie schon.
                leerenAusstehend = false;
                while (output.firstChild) {
                    output.removeChild(output.firstChild);
                }
                folgt = true;
                zeigePause(false);
            }
            zeileAnhaengen(String(event.data || ""));
        };
        socket.onerror = function () {
            // onclose folgt und meldet.
        };
        socket.onclose = function (event) {
            var warOffen = socketOffen;
            socketOffen = false;
            leerenAusstehend = false;
            if (event && event.code === 1008) {
                systemZeile("Keine Live-Ausgabe mehr: abgemeldet oder ohne Berechtigung. Lade die Seite neu.", true);
                return;
            }
            if (warOffen) {
                systemZeile("WebSocket Verbindung beendet - neuer Versuch ...");
            } else {
                fehlVersuche += 1;
                if (fehlVersuche === 2) {
                    systemZeile("Live-Ausgabe nicht verbunden - die Zeilen oben sind nicht live. Neuer Versuch ...", true);
                }
            }
            window.setTimeout(verbinden, wiederPause);
            wiederPause = Math.min(wiederPause * 2, 30000);
        };
    }

    verbinden();

    if (!form || !input) {
        return;
    }

    // ---------------------------------------------------------------- Verlauf

    // Je Nutzer UND Server: Meldet sich im selben Browser jemand anderes an, holt er
    // die Befehle des Vorgaengers (etwa mit Passwort) nicht mit Pfeil hoch oder Tab
    // zurueck. Ohne bekannte Nutzer-ID wird nichts gemerkt.
    var nutzerId = window.MCSM_CONSOLE_USER_ID;
    var VERLAUF_SCHLUESSEL = nutzerId ? "mcsm-konsole-verlauf-u" + nutzerId + "-s" + serverId : null;
    var VERLAUF_MAX = 100;
    var verlauf = [];
    try {
        // Fassung davor: Schluessel nur je Server - fuer jeden Nutzer lesbar, also weg.
        window.localStorage.removeItem("mcsm-konsole-verlauf-" + serverId);
    } catch (err) {
        // ohne Speicher gibt es auch nichts aufzuraeumen
    }
    try {
        var gemerkt = VERLAUF_SCHLUESSEL
            ? JSON.parse(window.localStorage.getItem(VERLAUF_SCHLUESSEL) || "[]") : [];
        if (Array.isArray(gemerkt)) {
            verlauf = gemerkt.filter(function (e) { return typeof e === "string" && e; })
                .slice(-VERLAUF_MAX);
        }
    } catch (err) {
        verlauf = [];
    }
    var verlaufPos = verlauf.length;
    var entwurf = "";

    function verlaufMerken(befehl) {
        if (verlauf[verlauf.length - 1] !== befehl) {
            verlauf.push(befehl);
            if (verlauf.length > VERLAUF_MAX) {
                verlauf = verlauf.slice(-VERLAUF_MAX);
            }
            try {
                if (VERLAUF_SCHLUESSEL) {
                    window.localStorage.setItem(VERLAUF_SCHLUESSEL, JSON.stringify(verlauf));
                }
            } catch (err) {
                // Ohne Speicher gilt der Verlauf eben nur bis zum Neuladen.
            }
        }
        verlaufPos = verlauf.length;
        entwurf = "";
    }

    function setzeEingabe(text) {
        input.value = text;
        var ende = text.length;
        try {
            input.setSelectionRange(ende, ende);
        } catch (err) {
            // aeltere Browser: egal
        }
    }

    function verlaufBlaettern(richtung) {
        if (!verlauf.length) {
            return false;
        }
        if (richtung < 0) {
            if (verlaufPos === verlauf.length) {
                entwurf = input.value;
            }
            if (verlaufPos > 0) {
                verlaufPos -= 1;
                setzeEingabe(verlauf[verlaufPos]);
            }
            return true;
        }
        if (verlaufPos >= verlauf.length) {
            return false;
        }
        verlaufPos += 1;
        setzeEingabe(verlaufPos === verlauf.length ? entwurf : verlauf[verlaufPos]);
        return true;
    }

    // ----------------------------------------------------------------- Senden

    form.noValidate = true;
    var kette = Promise.resolve();
    var offen = 0;

    function sendeStatus(delta) {
        offen += delta;
        form.classList.toggle("konsole-sendet", offen > 0);
    }

    function senden(befehl) {
        sendeStatus(1);
        kette = kette.then(function () {
            var daten = new URLSearchParams();
            daten.set("command", befehl);
            return fetch(form.getAttribute("action"), {
                method: "POST",
                credentials: "same-origin",
                headers: {
                    "Accept": "application/json",
                    "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8"
                },
                body: daten.toString()
            }).then(function (antwort) {
                if (antwort.status === 401) {
                    systemZeile("Nicht mehr angemeldet - Seite neu laden.", true);
                    return;
                }
                if (antwort.status === 403) {
                    systemZeile("Keine Berechtigung, Befehle an diesen Server zu senden.", true);
                    return;
                }
                if (!antwort.ok) {
                    systemZeile("Senden fehlgeschlagen (HTTP " + antwort.status + ").", true);
                    return;
                }
                return antwort.json().then(function (daten) {
                    if (!daten || !daten.ok) {
                        systemZeile((daten && daten.meldung) || "Befehl wurde nicht gesendet.", true);
                    } else if (!socketOffen && daten.meldung) {
                        systemZeile(daten.meldung);
                    }
                });
            }).catch(function () {
                systemZeile("Senden fehlgeschlagen - keine Verbindung zum Manager.", true);
            });
        }).then(function () {
            sendeStatus(-1);
        });
    }

    function absenden() {
        var befehl = input.value.trim();
        tabZustand = null;
        if (!befehl) {
            return;
        }
        verlaufMerken(befehl);
        input.value = "";
        nachUnten();
        senden(befehl);
    }

    form.addEventListener("submit", function (event) {
        event.preventDefault();
        absenden();
    });

    // --------------------------------------------------------- Tab-Ergaenzung

    var spieler = [];
    var spielerStand = 0;
    var spielerLaedt = false;
    var tabZustand = null;

    function spielerLaden() {
        if (spielerLaedt || Date.now() - spielerStand < 10000) {
            return;
        }
        spielerLaedt = true;
        fetch("/api/servers/" + serverId + "/players", {
            credentials: "same-origin",
            headers: { "Accept": "application/json" }
        }).then(function (antwort) {
            return antwort.ok ? antwort.json() : null;
        }).then(function (daten) {
            if (daten && Array.isArray(daten.online_players)) {
                spieler = daten.online_players.filter(function (n) { return typeof n === "string" && n; });
            }
            spielerStand = Date.now();
        }).catch(function () {
            // keine Quelle - Tab bleibt dann die normale Taste
        }).then(function () {
            spielerLaedt = false;
        });
    }

    function verlaufsBefehle() {
        var gesehen = {};
        var liste = [];
        for (var i = verlauf.length - 1; i >= 0; i -= 1) {
            var wort = verlauf[i].split(/\s+/)[0];
            var schluessel = wort.toLowerCase();
            if (wort && !gesehen[schluessel]) {
                gesehen[schluessel] = true;
                liste.push(wort);
            }
        }
        return liste;
    }

    function ergaenzen() {
        var wert = input.value;
        var cursor = typeof input.selectionStart === "number" ? input.selectionStart : wert.length;

        // Erneuter Tab direkt nach einer Ergaenzung: zum naechsten Treffer.
        if (tabZustand && tabZustand.ergebnis === wert && tabZustand.cursor === cursor) {
            tabZustand.index = (tabZustand.index + 1) % tabZustand.kandidaten.length;
        } else {
            var vorne = wert.slice(0, cursor);
            if (!vorne.trim()) {
                return false;
            }
            var hinten = wert.slice(cursor);
            var wortStart = vorne.search(/\S*$/);
            var wort = vorne.slice(wortStart);
            var amAnfang = !vorne.slice(0, wortStart).trim();
            var quelle = amAnfang ? verlaufsBefehle() : spieler;
            var klein = wort.toLowerCase();
            var kandidaten = quelle.filter(function (k) {
                return k.toLowerCase().indexOf(klein) === 0 && k !== wort;
            });
            if (!kandidaten.length) {
                return false;
            }
            tabZustand = {
                basis: vorne.slice(0, wortStart),
                hinten: hinten,
                kandidaten: kandidaten,
                index: 0
            };
        }
        var gewaehlt = tabZustand.kandidaten[tabZustand.index];
        if (tabZustand.kandidaten.length === 1 && !/^\s/.test(tabZustand.hinten)) {
            gewaehlt += " ";
        }
        var neu = tabZustand.basis + gewaehlt + tabZustand.hinten;
        var neuCursor = (tabZustand.basis + gewaehlt).length;
        input.value = neu;
        try {
            input.setSelectionRange(neuCursor, neuCursor);
        } catch (err) {
            // egal
        }
        tabZustand.ergebnis = neu;
        tabZustand.cursor = neuCursor;
        return true;
    }

    // ---------------------------------------------------------------- Tasten

    input.addEventListener("keydown", function (event) {
        if (event.isComposing) {
            return;
        }
        var mod = event.altKey || event.ctrlKey || event.metaKey;
        if (event.key === "Enter" && !mod && !event.shiftKey) {
            event.preventDefault();
            absenden();
            return;
        }
        if (event.key === "Tab" && !mod && !event.shiftKey) {
            if (ergaenzen()) {
                event.preventDefault();
            }
            spielerLaden();
            return;
        }
        tabZustand = null;
        if (event.key === "ArrowUp" && !mod) {
            if (verlaufBlaettern(-1)) {
                event.preventDefault();
            }
            return;
        }
        if (event.key === "ArrowDown" && !mod) {
            if (verlaufBlaettern(1)) {
                event.preventDefault();
            }
            return;
        }
        if (event.key === "Escape") {
            input.value = "";
            verlaufPos = verlauf.length;
            entwurf = "";
        }
    });

    input.addEventListener("focus", spielerLaden);

    // Klick irgendwo in die Konsole setzt den Cursor in die Eingabezeile - aber nicht,
    // wenn gerade Text markiert wird, sonst liesse sich aus dem Log nichts kopieren.
    fenster.addEventListener("click", function (event) {
        var ziel = event.target;
        if (ziel === input || (ziel.closest && ziel.closest("button, a, input, select, textarea"))) {
            return;
        }
        var auswahl = window.getSelection ? String(window.getSelection()) : "";
        if (auswahl) {
            return;
        }
        input.focus({ preventScroll: true });
    });

    // Am Rechner gleich tippbereit; auf dem Handy nicht, sonst springt die Tastatur auf.
    if (window.matchMedia && window.matchMedia("(pointer: fine)").matches) {
        input.focus({ preventScroll: true });
    }
})();
