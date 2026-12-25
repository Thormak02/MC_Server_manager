/* Datei-Explorer: Auswahl, Zeilenmenue, Dialoge, Hochladen in Stuecken. Routen: explorer.py. */
(function () {
    const wurzel = document.getElementById("explorer");
    if (!wurzel) return;
    const server = wurzel.dataset.server;
    const hier = wurzel.dataset.ordner || "";
    const seite = `/servers/${server}/files`;
    const api = `/api/servers/${server}/explorer`;
    const id = function (name) { return document.getElementById(name); };
    const letzter = function (pfad) { return pfad.slice(pfad.lastIndexOf("/") + 1); };
    const zahlwort = function (n, eins, viele) { return n === 1 ? eins : `${n} ${viele}`; };

    document.querySelectorAll("[data-nur-skript]").forEach(function (e) { e.hidden = false; });

    function groesse(b) {
        const n = ["Bytes", "KB", "MB", "GB"];
        let i = 0;
        while (b >= 1024 && i < 3) { b /= 1024; i += 1; }
        return `${b.toFixed(i < 2 ? 0 : 1).replace(".", ",")} ${n[i]}`;
    }

    /* ---------------------------------------------------------------- Meldung und Anfragen */

    const meldung = id("explorer-meldung");

    function sage(satz, gut, papierkorb) {
        if (!meldung) return;
        meldung.className = "flash explorer-meldung " + (gut ? "flash-success" : "flash-error");
        meldung.setAttribute("role", gut ? "status" : "alert");
        meldung.textContent = satz;
        if (papierkorb) {
            const zurueck = document.createElement("button");
            zurueck.type = "button";
            zurueck.className = "ghost";
            zurueck.textContent = "Rückgängig";
            zurueck.addEventListener("click", function () { holeZurueck(papierkorb); });
            meldung.append(" ", zurueck);
        }
        meldung.hidden = false;
        if (!gut) meldung.scrollIntoView({ block: "nearest" });
    }

    // Nach jeder Aenderung gilt der Stand des Servers: neu laden, der Satz kommt mit.
    function neu(satz, papierkorb, ziel) {
        try { sessionStorage.setItem("mcsm.dateien", JSON.stringify([satz, papierkorb || ""])); } catch (_) {}
        if (ziel) window.location.href = ziel; else window.location.reload();
    }
    try {
        const alt = JSON.parse(sessionStorage.getItem("mcsm.dateien") || "null");
        sessionStorage.removeItem("mcsm.dateien");
        if (alt) sage(alt[0], true, alt[1]);
    } catch (_) {}

    async function frage(weg, was) {
        let a;
        try {
            a = await fetch(api + weg, was === undefined ? { cache: "no-store" } : {
                method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(was),
            });
        } catch (_) {
            return { code: 0, daten: { detail: "Der Manager antwortet nicht. Prüfe die Verbindung und versuch es noch einmal." } };
        }
        let daten = {};
        try { daten = await a.json(); } catch (_) {}
        if (typeof daten.detail !== "string" && !a.ok) daten.detail = "Das hat nicht geklappt. Bitte versuch es noch einmal.";
        return { code: a.status, daten: daten };
    }

    // 409 mit "vorhanden": nachfragen und dieselbe Anfrage mit ersetzen noch einmal schicken.
    async function mitErsetzen(weg, was) {
        const a = await frage(weg, was);
        if (a.code !== 409 || !a.daten.vorhanden) return a;
        const antwort = await konflikt(a.daten.vorhanden, a.daten.zahl, false);
        if (antwort !== "ersetzen") return null;
        return frage(weg, Object.assign({}, was, { ersetzen: true }));
    }

    function satzZu(daten, tat, spaeter) {
        if (daten.fehler) return daten.fehler;
        const jetzt = daten.geaendert.length;
        const dann = daten.vorgemerkt.length;
        if (jetzt && dann) return `${tat} Bei ${zahlwort(dann, "einer Datei", "Dateien")} geschieht es beim nächsten Start.`;
        return dann ? spaeter : tat;
    }

    // Kein "Rückgängig" nach dem Verschieben: Es brächte nur die ersetzte Datei zurück.
    function ersetzt(daten) { return daten.papierkorb ? " Die alte Fassung liegt im Papierkorb." : ""; }

    /* ---------------------------------------------------------------- Dialoge */

    document.querySelectorAll("dialog [data-zu]").forEach(function (k) {
        k.addEventListener("click", function () { k.closest("dialog").close(); });
    });

    function konflikt(namen, zahl, mitBehalten) {
        const d = id("konflikt-dialog");
        id("konflikt-titel").textContent = zahl === 1 ? "Diese Datei gibt es hier schon" : `${zahl} Dateien gibt es hier schon`;
        id("konflikt-text").textContent = "Beim Ersetzen kommt die alte Fassung für sieben Tage in den Papierkorb.";
        const liste = id("konflikt-liste");
        liste.replaceChildren();
        namen.slice(0, 5).forEach(function (n) {
            const li = document.createElement("li");
            li.textContent = n;
            liste.append(li);
        });
        if (zahl > 5) {
            const li = document.createElement("li");
            li.textContent = `und ${zahl - 5} weitere`;
            liste.append(li);
        }
        d.querySelector('[data-antwort="lassen"]').hidden = !mitBehalten;
        return new Promise(function (fertig) {
            let wert = "";
            d.querySelectorAll("[data-antwort]").forEach(function (k) {
                k.onclick = function () { wert = k.dataset.antwort; d.close(); };
            });
            d.addEventListener("close", function () { fertig(wert); }, { once: true });
            d.showModal();
        });
    }

    // tue(name) gibt einen Fehlersatz zurueck oder "" - dann schliesst der Dialog.
    function frageName(titel, knopf, vorgabe, tue) {
        const d = id("name-dialog");
        const feld = id("name-feld");
        const fehler = id("name-fehler");
        id("name-titel").textContent = titel;
        id("name-ok").textContent = knopf;
        fehler.textContent = "";
        feld.value = vorgabe;
        id("name-form").onsubmit = async function (e) {
            e.preventDefault();
            const ok = id("name-ok");
            if (ok.disabled) return;
            ok.disabled = true;
            const satz = await tue(feld.value.trim());
            ok.disabled = false;
            fehler.textContent = satz;
            if (satz) feld.focus(); else d.close();
        };
        d.showModal();
        const punkt = vorgabe.lastIndexOf(".");
        feld.setSelectionRange(0, punkt > 0 ? punkt : vorgabe.length);
        feld.focus();
    }

    // Ordner aussuchen: hineinklicken, der Knopf nimmt den, in dem man steht.
    function frageOrdner(titel, knopf, start, tue) {
        const d = id("ziel-dialog");
        const weg = id("ziel-weg");
        const liste = id("ziel-ordner");
        const fehler = id("ziel-fehler");
        const ok = id("ziel-ok");
        let jetzt = start;
        id("ziel-titel").textContent = titel;
        fehler.textContent = "";

        function link(name, pfad) {
            const k = document.createElement("button");
            k.type = "button";
            k.className = "ghost";
            k.textContent = name;
            k.addEventListener("click", function () { zeige(pfad); });
            return k;
        }
        async function zeige(pfad) {
            const a = await frage("/ordner?pfad=" + encodeURIComponent(pfad));
            if (a.code !== 200) { fehler.textContent = a.daten.detail; return; }
            jetzt = pfad;
            fehler.textContent = "";
            weg.replaceChildren(link("Serverordner", ""));
            let bis = "";
            pfad.split("/").filter(Boolean).forEach(function (t) {
                bis += (bis ? "/" : "") + t;
                weg.append(" / ", link(t, bis));
            });
            liste.replaceChildren();
            a.daten.ordner.forEach(function (o) {
                const li = document.createElement("li");
                li.append(link(o.name, o.pfad));
                liste.append(li);
            });
            if (!a.daten.ordner.length) {
                const li = document.createElement("li");
                li.className = "muted";
                li.textContent = "Keine Unterordner";
                liste.append(li);
            }
            ok.textContent = `${knopf} „${letzter(pfad) || "Serverordner"}“`;
        }
        ok.onclick = async function () {
            if (ok.disabled) return;
            ok.disabled = true;
            const satz = await tue(jetzt);
            ok.disabled = false;
            fehler.textContent = satz;
            if (!satz) d.close();
        };
        zeige(start);
        d.showModal();
    }

    /* ---------------------------------------------------------------- Aktionen */

    async function loesche(zeilen) {
        const pfade = zeilen.map(function (z) { return z.dataset.pfad; });
        const was = pfade.length === 1 ? letzter(pfade[0]) : `${pfade.length} Einträge`;
        async function los() {
            const a = await frage("/loeschen", { pfade: pfade });
            if (a.code !== 200) { sage(a.daten.detail, false); return; }
            const offen = new URLSearchParams(window.location.search).get("file");
            const weg = offen && pfade.some(function (p) { return offen === p || offen.startsWith(p + "/"); });
            neu(satzZu(a.daten, `${was} liegt im Papierkorb.`.replace(/Einträge liegt/, "Einträge liegen"),
                `${was} ${pfade.length === 1 ? "wird" : "werden"} beim nächsten Start entfernt.`), a.daten.papierkorb,
                weg ? `${seite}?pfad=${encodeURIComponent(hier)}` : "");
        }
        // Eine Datei laesst sich zurueckholen, dafuer braucht es keine Frage. Bei Ordnern schon:
        // Man sieht ihnen nicht an, was darin liegt.
        if (!zeilen.some(function (z) { return z.dataset.ordner; })) { los(); return; }
        const a = await frage("/groesse", { pfade: pfade });
        if (a.code !== 200) { sage(a.daten.detail, false); return; }
        const d = a.daten;
        const inhalt = `${d.genau ? "" : "mehr als "}${zahlwort(d.dateien, "eine Datei", "Dateien")}, ${groesse(d.bytes)}`;
        window.mcsmFrage(`${was} löschen? ${d.welt ? "Darin liegt eine ganze Welt" : "Darin liegt"}${d.welt ? " (" + inhalt + ")" : " " + inhalt}.`
            + " Sieben Tage lang lässt sich alles aus dem Papierkorb zurückholen, so lange belegt es weiter Platz.",
            "Löschen", true, los);
    }

    async function holeZurueck(kennung) {
        const a = await mitErsetzen(`/papierkorb/${kennung}/zurueck`, { ersetzen: false });
        if (a === null) return;
        if (a.code !== 200) { sage(a.daten.detail, false); return; }
        neu(satzZu(a.daten, "Wieder an seinem Platz.", "Kommt beim nächsten Start zurück."));
    }

    function verschiebe(zeilen) {
        const pfade = zeilen.map(function (z) { return z.dataset.pfad; });
        const was = pfade.length === 1 ? letzter(pfade[0]) : `${pfade.length} Einträge`;
        frageOrdner(`${was} verschieben`, "Verschieben nach", hier, async function (ordner) {
            const a = await mitErsetzen("/verschieben", { pfade: pfade, ordner: ordner });
            if (a === null) return "";
            if (a.code !== 200) return a.daten.detail;
            neu(satzZu(a.daten, "Verschoben." + ersetzt(a.daten), "Wird beim nächsten Start verschoben."));
            return "";
        });
    }

    function benenneUm(zeile) {
        const alt = letzter(zeile.dataset.pfad);
        frageName(`${alt} umbenennen`, "Umbenennen", alt, async function (name) {
            if (name === alt) return "";
            const a = await mitErsetzen("/umbenennen", { pfad: zeile.dataset.pfad, name: name });
            if (a === null) return "";
            if (a.code !== 200) return a.daten.detail;
            neu(satzZu(a.daten, `Heißt jetzt ${name}.${ersetzt(a.daten)}`, `Heißt nach dem nächsten Start ${name}.`), "",
                `${seite}?pfad=${encodeURIComponent(hier)}`);
            return "";
        });
    }

    function lade(zeilen) {
        const pfade = zeilen.map(function (z) { return z.dataset.pfad; });
        if (zeilen.length === 1 && !zeilen[0].dataset.ordner) {
            window.location.href = `${seite}/download?path=${encodeURIComponent(pfade[0])}`;
            return;
        }
        const f = document.createElement("form");
        f.method = "post";
        f.action = `${seite}/zip`;
        f.hidden = true;
        pfade.concat([null]).forEach(function (p) {
            const i = document.createElement("input");
            i.name = p === null ? "name" : "pfad";
            i.value = p === null ? (pfade.length === 1 ? letzter(pfade[0]) : letzter(hier) || "") : p;
            f.append(i);
        });
        document.body.append(f);
        HTMLFormElement.prototype.submit.call(f);
        f.remove();
        if (wurzel.dataset.laeuft && zeilen.some(function (z) { return z.dataset.welt; })) {
            sage("Der Server läuft und schreibt gerade in diese Welt. Für einen sauberen Stand stoppe ihn vorher oder nimm ein Backup.", true);
        }
    }

    function entpacke(zeile) {
        const name = letzter(zeile.dataset.pfad);
        const oben = zeile.dataset.pfad.slice(0, -name.length).replace(/\/$/, "");
        frageOrdner(`${name} entpacken`, "Entpacken in", oben, async function (ordner) {
            const a = await mitErsetzen("/entpacken", { pfad: zeile.dataset.pfad, ordner: ordner });
            if (a === null) return "";
            if (a.code !== 200) return a.daten.detail;
            begleite(a.daten.auftrag, name, ordner);
            return "";
        });
    }

    function begleite(auftrag, name, ordner) {
        zeigeHoch(`${name} wird entpackt`, 0, "", false);
        async function sieh() {
            const a = await frage("/auftrag/" + auftrag);
            if (a.code === 0) { window.setTimeout(sieh, 3000); return; }
            if (a.code !== 200 || a.daten.stand === "fehler") {
                kasten.hidden = true;
                sage(a.daten.satz || a.daten.detail, false);
                return;
            }
            if (a.daten.stand === "fertig") {
                neu(a.daten.satz, "", `${seite}?pfad=${encodeURIComponent(ordner)}`);
                return;
            }
            zeigeHoch(`${name} wird entpackt`, a.daten.prozent, `${a.daten.satz}. So lange startet der Server nicht.`, false);
            window.setTimeout(sieh, 700);
        }
        sieh();
    }

    /* ---------------------------------------------------------------- Zeilen und Auswahl */

    const tabelle = id("file-list");
    const leiste = id("auswahl");
    const alle = id("alle-waehlen");

    function gewaehlt() {
        return tabelle ? Array.from(tabelle.querySelectorAll(".zeile-waehlen:checked")).map(function (h) { return h.closest("tr"); }) : [];
    }
    function zeigeAuswahl() {
        if (!leiste) return;
        const n = gewaehlt().length;
        const sichtbar = tabelle.querySelectorAll("tbody tr:not([hidden]) .zeile-waehlen").length;
        leiste.hidden = !n;
        id("auswahl-zahl").textContent = n ? `${n} ausgewählt` : "";
        if (alle) {
            alle.checked = n > 0 && n >= sichtbar;
            alle.indeterminate = n > 0 && n < sichtbar;
        }
    }
    if (tabelle && leiste) {
        let zuletzt = null;
        tabelle.addEventListener("click", function (e) {
            const haken = e.target.closest(".zeile-waehlen");
            if (!haken) return;
            // Umschalt: alles bis zum vorigen Haken.
            if (e.shiftKey && zuletzt && zuletzt !== haken) {
                const reihe = Array.from(tabelle.querySelectorAll("tbody tr:not([hidden]) .zeile-waehlen"));
                const a = reihe.indexOf(zuletzt);
                const b = reihe.indexOf(haken);
                if (a >= 0) reihe.slice(Math.min(a, b), Math.max(a, b) + 1).forEach(function (h) { h.checked = haken.checked; });
            }
            zuletzt = haken;
            zeigeAuswahl();
        });
        alle.addEventListener("change", function () {
            tabelle.querySelectorAll("tbody tr:not([hidden]) .zeile-waehlen").forEach(function (h) { h.checked = alle.checked; });
            zeigeAuswahl();
        });
        leiste.addEventListener("click", function (e) {
            const tat = e.target.closest("[data-tat]");
            if (!tat) return;
            const z = gewaehlt();
            if (tat.dataset.tat === "laden") lade(z);
            if (tat.dataset.tat === "verschieben") verschiebe(z);
            if (tat.dataset.tat === "loeschen") loesche(z);
            if (tat.dataset.tat === "keine") {
                tabelle.querySelectorAll(".zeile-waehlen:checked").forEach(function (h) { h.checked = false; });
                zeigeAuswahl();
            }
        });
        zeigeAuswahl();
    }

    const menue = id("zeilen-menue");
    if (tabelle && menue) {
        let zeile = null;
        tabelle.addEventListener("click", function (e) {
            const knopf = e.target.closest("[data-menue]");
            if (!knopf) return;
            zeile = knopf.closest("tr");
            id("zeilen-name").textContent = letzter(zeile.dataset.pfad);
            const auf = menue.querySelector('[data-tat="oeffnen"]');
            const link = zeile.querySelector(".sp-name a");
            auf.hidden = !zeile.dataset.text && !zeile.dataset.ordner;
            auf.href = link.href;
            menue.querySelector('[data-tat="laden"]').textContent = zeile.dataset.ordner ? "Als ZIP herunterladen" : "Herunterladen";
            menue.querySelector('[data-tat="entpacken"]').hidden = !zeile.dataset.zip;
            menue.style.cssText = "";
            menue.showModal();
            if (window.innerWidth > 760) {
                const r = knopf.getBoundingClientRect();
                const m = menue.getBoundingClientRect();
                menue.style.margin = "0";
                menue.style.left = `${Math.max(8, r.right - m.width)}px`;
                menue.style.top = `${Math.max(8, Math.min(r.bottom + 4, window.innerHeight - m.height - 8))}px`;
            }
        });
        menue.addEventListener("click", function (e) {
            const tat = e.target.closest("[data-tat]");
            if (!tat && e.target !== menue) return;
            menue.close();
            if (!tat) return;
            if (tat.dataset.tat === "laden") lade([zeile]);
            if (tat.dataset.tat === "entpacken") entpacke(zeile);
            if (tat.dataset.tat === "umbenennen") benenneUm(zeile);
            if (tat.dataset.tat === "verschieben") verschiebe([zeile]);
            if (tat.dataset.tat === "loeschen") loesche([zeile]);
        });
    }

    document.querySelectorAll("[data-zurueck]").forEach(function (k) {
        k.addEventListener("click", function () { holeZurueck(k.dataset.zurueck); });
    });

    /* ---------------------------------------------------------------- Neu anlegen */

    if (id("neuer-ordner")) {
        id("neuer-ordner").addEventListener("click", function () {
            frageName("Neuer Ordner", "Ordner anlegen", "", async function (name) {
                const a = await frage("/ordner", { ordner: hier, name: name });
                if (a.code !== 200) return a.daten.detail;
                neu(`Ordner ${name} angelegt.`);
                return "";
            });
        });
        id("neue-datei").addEventListener("click", function () { id("text-dialog").showModal(); id("text-name").focus(); });
        id("text-form").addEventListener("submit", function () {
            id("text-pfad").value = (hier ? hier + "/" : "") + id("text-name").value.trim();
        });
    }

    /* ---------------------------------------------------------------- Hochladen */

    const kasten = id("hoch");
    const STUECK = 16 * 1024 * 1024;
    let laeuft = false;
    let abbruch = false;
    const offeneAnfragen = new Set();

    function zeigeHoch(titel, prozent, stand, mitAbbruch) {
        kasten.hidden = false;
        if (id("hoch-titel").textContent !== titel) id("hoch-titel").textContent = titel;
        id("hoch-balken").value = prozent;
        id("hoch-stand").textContent = stand;
        id("hoch-abbrechen").hidden = !mitAbbruch;
    }

    function sende(adresse, stueck, beiFortschritt) {
        return new Promise(function (fertig) {
            const x = new XMLHttpRequest();
            offeneAnfragen.add(x);
            x.open("PUT", adresse);
            x.upload.addEventListener("progress", function (e) { beiFortschritt(e.loaded); });
            x.addEventListener("loadend", function () {
                offeneAnfragen.delete(x);
                let d = {};
                try { d = JSON.parse(x.responseText); } catch (_) {}
                fertig({ code: x.status, daten: d });
            });
            x.send(stueck);
        });
    }

    const warte = function (ms) { return new Promise(function (f) { window.setTimeout(f, ms); }); };

    // Eine Datei, in Stuecken. Reisst die Verbindung, fragt sie nach, wie viel ankam, und macht
    // dort weiter - auch wenn jemand dieselbe Datei spaeter noch einmal waehlt.
    async function schicke(eintrag, ersetzen, vorgang, melde) {
        const d = eintrag.datei;
        const grund = `${api}/datei?ordner=${encodeURIComponent(hier)}&name=${encodeURIComponent(eintrag.name)}&groesse=${d.size}&geaendert=${d.lastModified || 0}`;
        let ab = 0;
        if (d.size > STUECK) {
            const a = await frage(grund.slice(api.length));
            if (a.code === 200) ab = a.daten.ab;
        }
        let versuche = 0;
        for (;;) {
            if (abbruch) return "";
            melde(ab);
            const a = await sende(`${grund}&ab=${ab}&ersetzen=${ersetzen}&vorgang=${vorgang}`, d.slice(ab, ab + STUECK),
                function (n) { melde(Math.min(d.size, ab + n)); });
            if (abbruch) return "";
            if (a.code === 200 && a.daten.fertig) { melde(d.size); eintrag.spaeter = a.daten.vorgemerkt; return ""; }
            if (a.code === 200) { ab = a.daten.ab; versuche = 0; continue; }
            if (a.code === 409 && a.daten.ab !== undefined) { ab = a.daten.ab; versuche += 1; if (versuche < 6) continue; }
            // 423 nach einem Abriss: Die alte Verbindung hält das Stück noch einen Moment.
            if ((a.code === 0 || a.code >= 502 || (a.code === 423 && versuche)) && versuche < 6) {
                versuche += 1;
                await warte(1000 * versuche);
                const s = await frage(grund.slice(api.length));
                if (s.code === 200) ab = s.daten.ab;
                continue;
            }
            return a.daten.detail || "Die Verbindung ist abgerissen. Wähle die Datei noch einmal, dann geht es dort weiter.";
        }
    }

    async function hochladen(liste) {
        if (!liste.length || !kasten) return;
        if (laeuft) { sage("Es wird gerade schon etwas hochgeladen. Warte, bis das fertig ist.", false); return; }
        laeuft = true;
        abbruch = false;
        id("hoch-fehler").replaceChildren();
        if (liste.length > 50000) { ende(); sage("Das sind zu viele Dateien auf einmal. Pack sie in ein ZIP, lade das hoch und entpacke es hier.", false); return; }
        zeigeHoch("Wird geprüft", 0, "", false);
        // Solange der Vorgang läuft, startet ein stehender Server nicht.
        const vorgang = Array.from(crypto.getRandomValues(new Uint8Array(6))).map(function (b) { return b.toString(16).padStart(2, "0"); }).join("");
        const frei = function () { return frage("/hochladen-ende/" + vorgang, {}); };
        const p = await frage("/pruefen", { ordner: hier, vorgang: vorgang, dateien: liste.map(function (e) { return { name: e.name, groesse: e.datei.size }; }) });
        if (p.code !== 200) { frei(); ende(); kasten.hidden = true; sage(p.daten.detail, false); return; }
        const zu = new Map(p.daten.geht_nicht.map(function (g) { return [g.name, g.grund]; }));
        let dran = liste.filter(function (e) { return !zu.has(e.name); });
        const da = new Set(p.daten.vorhanden);
        let ersetzen = false;
        if (da.size) {
            const antwort = await konflikt(p.daten.vorhanden, da.size, dran.length > da.size);
            if (!antwort) { frei(); ende(); kasten.hidden = true; return; }
            ersetzen = antwort === "ersetzen";
            if (!ersetzen) dran = dran.filter(function (e) { return !da.has(e.name); });
        }
        const gesamt = dran.reduce(function (s, e) { return s + e.datei.size; }, 0) || 1;
        const stand = new Map();
        const fehler = Array.from(zu, function (g) { return `${g[0]}: ${g[1]}`; });
        const anfang = Date.now();
        let fertig = 0;
        let schonDa = 0;

        function male() {
            let summe = 0;
            stand.forEach(function (n) { summe += n; });
            const sek = (Date.now() - anfang) / 1000;
            const tempo = Math.max(0, summe - schonDa) / Math.max(sek, 0.1);
            const rest = sek > 5 && tempo > 0 ? (gesamt - summe) / tempo : 0;
            const text = rest > 90 ? `, noch etwa ${Math.round(rest / 60)} Minuten` : (rest > 5 ? `, noch etwa ${Math.round(rest / 5) * 5} Sekunden` : "");
            zeigeHoch(dran.length === 1 ? `${letzter(dran[0].name)} wird hochgeladen` : `${dran.length} Dateien werden hochgeladen`,
                summe * 100 / gesamt, `${dran.length > 1 ? `${fertig} von ${dran.length}, ` : ""}${groesse(summe)} von ${groesse(gesamt)}${text}`, true);
        }
        const istWelt = function (e) { return letzter(e.name) === "level.dat"; };
        async function arbeite(reihe) {
            while (reihe.length && !abbruch) {
                const e = reihe.shift();
                let erstes = true;
                const satz = await schicke(e, ersetzen, vorgang, function (n) {
                    if (erstes) { schonDa += n; erstes = false; }
                    stand.set(e, n);
                    male();
                });
                if (satz) fehler.push(`${e.name}: ${satz}`);
                fertig += 1;
            }
        }
        if (dran.length) {
            male();
            const zuerst = dran.filter(function (e) { return !istWelt(e); });
            await Promise.all([arbeite(zuerst), arbeite(zuerst), arbeite(zuerst)]);
            // Mit level.dat wird ein Ordner zur Welt, und die ist bei laufendem Server zu.
            await arbeite(dran.filter(istWelt));
        }
        const spaeter = dran.filter(function (e) { return e.spaeter; }).length;
        const gut = dran.filter(function (e) { return e.spaeter !== undefined; }).length;
        const abgebrochen = abbruch;
        await frei();
        ende();
        let satz = gut ? `${zahlwort(gut, letzter((dran.find(function (e) { return e.spaeter !== undefined; }) || dran[0]).name), "Dateien")} hochgeladen.` : "";
        if (spaeter) satz += spaeter === gut ? " Kommt beim nächsten Start dazu." : ` ${spaeter} davon kommen beim nächsten Start dazu.`;
        if (abgebrochen) satz += " Abgebrochen. Wählst du dieselben Dateien noch einmal, geht es dort weiter.";
        if (!fehler.length) {
            if (gut) neu(satz.trim()); else { kasten.hidden = true; if (satz) sage(satz.trim(), true); }
            return;
        }
        zeigeHoch(satz.trim() || "Nichts hochgeladen", 100, `${zahlwort(fehler.length, "Eine Datei", "Dateien")} ${fehler.length === 1 ? "ging" : "gingen"} nicht:`, false);
        fehler.slice(0, 20).forEach(function (f) {
            const li = document.createElement("li");
            li.className = "schlecht";
            li.textContent = f;
            id("hoch-fehler").append(li);
        });
        if (gut) {
            const li = document.createElement("li");
            const k = document.createElement("button");
            k.type = "button";
            k.className = "ghost";
            k.textContent = "Ordner neu anzeigen";
            k.addEventListener("click", function () { window.location.reload(); });
            li.append(k);
            id("hoch-fehler").append(li);
        }
    }

    function ende() { laeuft = false; }

    // Ein hineingezogener Ordner kommt als Baum; der Browser gibt ihn nur haeppchenweise her.
    async function ausZug(dt) {
        const wurzeln = Array.from(dt.items || []).map(function (i) { return i.webkitGetAsEntry && i.webkitGetAsEntry(); }).filter(Boolean);
        if (!wurzeln.length) return Array.from(dt.files).map(function (d) { return { datei: d, name: d.name }; });
        const raus = [];
        async function geh(e, vor) {
            if (e.isFile) {
                const d = await new Promise(function (ja, nein) { e.file(ja, nein); });
                raus.push({ datei: d, name: vor + d.name });
                return;
            }
            const leser = e.createReader();
            for (;;) {
                const teil = await new Promise(function (ja, nein) { leser.readEntries(ja, nein); });
                if (!teil.length) return;
                for (const kind of teil) await geh(kind, vor + e.name + "/");
            }
        }
        for (const w of wurzeln) await geh(w, "");
        return raus;
    }

    if (id("hochladen-dateien")) {
        const dateien = id("wahl-dateien");
        const ordner = id("wahl-ordner");
        id("hochladen-dateien").addEventListener("click", function () { dateien.click(); });
        id("hochladen-ordner").addEventListener("click", function () { ordner.click(); });
        dateien.addEventListener("change", function () {
            hochladen(Array.from(dateien.files).map(function (d) { return { datei: d, name: d.name }; }));
            dateien.value = "";
        });
        ordner.addEventListener("change", function () {
            hochladen(Array.from(ordner.files).map(function (d) { return { datei: d, name: d.webkitRelativePath || d.name }; }));
            ordner.value = "";
        });
        id("hoch-abbrechen").addEventListener("click", function () {
            abbruch = true;
            offeneAnfragen.forEach(function (x) { x.abort(); });
        });
        const ziel = id("explorer-liste");
        const mitDateien = function (e) { return e.dataTransfer && Array.from(e.dataTransfer.types).includes("Files"); };
        let tiefe = 0;
        ziel.addEventListener("dragenter", function (e) { if (mitDateien(e)) { tiefe += 1; ziel.classList.add("ablage-ziel"); e.preventDefault(); } });
        ziel.addEventListener("dragleave", function () { tiefe -= 1; if (tiefe <= 0) { tiefe = 0; ziel.classList.remove("ablage-ziel"); } });
        ziel.addEventListener("drop", async function (e) {
            if (!mitDateien(e)) return;
            e.preventDefault();
            tiefe = 0;
            ziel.classList.remove("ablage-ziel");
            try {
                hochladen(await ausZug(e.dataTransfer));
            } catch (_) {
                sage("Der Browser konnte den Ordner nicht lesen. Nimm „Ordner hochladen“.", false);
            }
        });
        // Daneben losgelassen oeffnete der Browser die Datei und verliesse die Seite.
        ["dragover", "drop"].forEach(function (art) {
            window.addEventListener(art, function (e) { if (mitDateien(e)) e.preventDefault(); });
        });
    }

    /* ---------------------------------------------------------------- Suchen und Sortieren */

    // Tippen filtert, was schon da ist. Enter sucht auch in den Unterordnern.
    const suche = id("file-search");
    const hinweis = id("file-filter-hinweis");
    if (suche && tabelle) {
        suche.addEventListener("input", function () {
            const begriff = suche.value.trim().toLowerCase();
            let sichtbar = 0;
            tabelle.querySelectorAll("tbody tr").forEach(function (zeile) {
                const passt = !begriff || zeile.querySelector(".sp-name").textContent.toLowerCase().includes(begriff);
                zeile.hidden = !passt;
                if (passt) sichtbar += 1; else if (zeile.querySelector(".zeile-waehlen")) zeile.querySelector(".zeile-waehlen").checked = false;
            });
            tabelle.hidden = !sichtbar;
            hinweis.textContent = begriff && !sichtbar ? "In dieser Liste nicht dabei. Enter sucht auch in allen Unterordnern." : "";
            hinweis.hidden = !hinweis.textContent;
            zeigeAuswahl();
        });
    }
    const richtung = id("file-dir");
    const wahl = id("file-sort-select");
    if (richtung && wahl) {
        id("file-dir-toggle").addEventListener("click", function () {
            richtung.value = richtung.value === "ab" ? "auf" : "ab";
            richtung.form.submit();
        });
        wahl.addEventListener("change", function () {
            // Namen von A bis Z, Zeiten und Zahlen das Neueste und Groesste zuerst.
            richtung.value = ["empfohlen", "name"].includes(wahl.value) ? "auf" : "ab";
            richtung.form.submit();
        });
    }

    /* ---------------------------------------------------------------- Bearbeiten */

    const editor = document.querySelector("form[data-editor]");
    let ungespeichert = false;
    if (editor) {
        editor.addEventListener("input", function () { ungespeichert = true; });
        editor.addEventListener("submit", function () { ungespeichert = false; });
        document.addEventListener("keydown", function (e) {
            const knopf = editor.querySelector('button[type="submit"]');
            if (!(e.ctrlKey || e.metaKey) || e.key.toLowerCase() !== "s" || !knopf) return;
            e.preventDefault();
            editor.requestSubmit(knopf);
        });
        const ki = id("ki-klappe");
        const auf = id("ki-oeffnen");
        if (ki && auf) auf.addEventListener("click", function () { ki.open = true; });
        if (ki && window.location.hash === "#ki-vorschlag") ki.open = true;
    }
    window.addEventListener("beforeunload", function (e) { if (laeuft || ungespeichert) e.preventDefault(); });
})();
