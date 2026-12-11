// Monitoring der Server-Detailansicht: Graphen (SVG, ohne Bibliothek), Lag-Berichte,
// Einstellungen und Absturzanalyse. Alle Texte gehen ueber textContent - nichts aus
// Crash-Reports oder Berichten wird als HTML eingesetzt.
(function () {
    "use strict";
    const karte = document.getElementById("monitoring");
    if (!karte) return;
    const serverId = karte.dataset.serverId;
    const SVG = "http://www.w3.org/2000/svg";
    const HOEHE = 140;
    const RAND = { links: 38, rechts: 8, oben: 8, unten: 18 };
    let zeitraum = "24h";
    try { zeitraum = localStorage.getItem("mon-zeitraum") || "24h"; } catch (e) { /* egal */ }
    let daten = null;

    function el(tag, attrs, kinder) {
        const knoten = document.createElement(tag);
        Object.entries(attrs || {}).forEach(([k, v]) => {
            if (k === "text") knoten.textContent = v;
            else if (k === "class") knoten.className = v;
            else knoten.setAttribute(k, v);
        });
        (kinder || []).forEach((k) => k && knoten.appendChild(k));
        return knoten;
    }
    function svgEl(tag, attrs) {
        const knoten = document.createElementNS(SVG, tag);
        Object.entries(attrs || {}).forEach(([k, v]) => knoten.setAttribute(k, v));
        return knoten;
    }
    function zahl(wert, stellen) {
        if (wert === null || wert === undefined) return "-";
        return Number(wert).toLocaleString("de-DE", {
            minimumFractionDigits: stellen, maximumFractionDigits: stellen,
        });
    }
    function zeit(ts, lang) {
        const d = new Date(ts * 1000);
        if (lang) {
            return d.toLocaleString("de-DE", { day: "2-digit", month: "2-digit",
                hour: "2-digit", minute: "2-digit" });
        }
        return d.toLocaleTimeString("de-DE", { hour: "2-digit", minute: "2-digit" });
    }
    function dauer(sekunden) {
        const min = Math.max(1, Math.round(sekunden / 60));
        if (min < 90) return min + " Min.";
        return zahl(min / 60, 1) + " Std.";
    }

    const REIHEN = {
        cpu: { wert: (p) => p.cpu, einheit: "%", stellen: 0,
               oben: (max) => Math.max(100, Math.ceil(max / 50) * 50) },
        ram: { wert: (p) => p.ram, einheit: "MB", stellen: 0,
               oben: (max) => Math.max(daten.ram_max_mb || 0, max * 1.1, 256) },
        spieler: { wert: (p) => p.spieler, einheit: "", stellen: 0,
                   oben: (max) => Math.max(4, Math.ceil(max * 1.2)) },
        tps: { wert: (p) => p.tps, einheit: "", stellen: 1, oben: () => 20,
               min: (p) => p.tps_min },
    };

    function zeichne(graph) {
        const name = graph.dataset.reihe;
        const reihe = REIHEN[name];
        const flaeche = graph.querySelector("[data-flaeche]");
        const aktuell = graph.querySelector("[data-aktuell]");
        flaeche.textContent = "";
        aktuell.textContent = "";
        if (!daten) return;
        if (name === "tps" && !daten.tps_moeglich) {
            flaeche.appendChild(el("div", { class: "mon-leer",
                text: "Dieser Servertyp meldet keine TPS (nur Paper, Purpur und Spigot)." }));
            return;
        }
        if (name === "tps" && !daten.einstellungen.tps_an) {
            flaeche.appendChild(el("div", { class: "mon-leer",
                text: "TPS-Abfrage ist ausgeschaltet." }));
            return;
        }
        const punkte = daten.punkte.filter((p) => reihe.wert(p) !== null && reihe.wert(p) !== undefined);
        if (!punkte.length) {
            flaeche.appendChild(el("div", { class: "mon-leer", text: "Noch keine Messwerte in diesem Zeitraum." }));
            return;
        }
        const letzter = punkte[punkte.length - 1];
        aktuell.textContent = zahl(reihe.wert(letzter), reihe.stellen) + (reihe.einheit ? " " + reihe.einheit : "");

        const breite = Math.max(200, flaeche.clientWidth || 300);
        const innenB = breite - RAND.links - RAND.rechts;
        const innenH = HOEHE - RAND.oben - RAND.unten;
        const maxWert = Math.max.apply(null, punkte.map(reihe.wert));
        const yOben = reihe.oben(maxWert);
        const x = (t) => RAND.links + (t - daten.von) / Math.max(1, daten.bis - daten.von) * innenB;
        const y = (v) => RAND.oben + innenH - Math.min(1, Math.max(0, v / yOben)) * innenH;
        const svg = svgEl("svg", { viewBox: `0 0 ${breite} ${HOEHE}`, role: "img",
            "aria-label": graph.querySelector("h3").firstChild.textContent.trim() });

        [0, 0.5, 1].forEach((anteil) => {
            const wy = RAND.oben + innenH * (1 - anteil);
            svg.appendChild(svgEl("line", { x1: RAND.links, x2: breite - RAND.rechts, y1: wy, y2: wy, class: "mon-gitter" }));
            const t = svgEl("text", { x: RAND.links - 4, y: wy + 3, "text-anchor": "end", class: "mon-achse" });
            t.textContent = zahl(yOben * anteil, yOben * anteil < 10 && name === "tps" ? 0 : 0);
            svg.appendChild(t);
        });
        const lang = daten.bis - daten.von > 86400;
        for (let i = 0; i <= 3; i += 1) {
            const ts = daten.von + (daten.bis - daten.von) * i / 3;
            const t = svgEl("text", { x: x(ts), y: HOEHE - 4, class: "mon-achse",
                "text-anchor": i === 0 ? "start" : (i === 3 ? "end" : "middle") });
            t.textContent = zeit(ts, lang);
            svg.appendChild(t);
        }
        if (name === "tps") {
            const sy = y(daten.einstellungen.schwelle);
            svg.appendChild(svgEl("line", { x1: RAND.links, x2: breite - RAND.rechts, y1: sy, y2: sy, class: "mon-schwelle" }));
        }

        // Luecken (Server aus, Messung fehlt) unterbrechen die Linie.
        let luecke = Math.max(3 * daten.eimer, 180);
        if (name === "tps") luecke = Math.max(luecke, daten.einstellungen.tps_minuten * 60 * 2.5);
        if (lang) luecke = Math.max(luecke, 3 * 3600);
        const stuecke = [];
        let stueck = [];
        punkte.forEach((p, i) => {
            if (i > 0 && p.t - punkte[i - 1].t > luecke) { stuecke.push(stueck); stueck = []; }
            stueck.push(p);
        });
        stuecke.push(stueck);
        const basis = RAND.oben + innenH;
        stuecke.forEach((s) => {
            if (s.length === 1) {
                svg.appendChild(svgEl("circle", { cx: x(s[0].t), cy: y(reihe.wert(s[0])), r: 2, class: "mon-punkt" }));
                return;
            }
            const linie = s.map((p) => `${x(p.t).toFixed(1)},${y(reihe.wert(p)).toFixed(1)}`).join(" ");
            svg.appendChild(svgEl("polygon", { class: "mon-flaeche",
                points: `${x(s[0].t).toFixed(1)},${basis} ${linie} ${x(s[s.length - 1].t).toFixed(1)},${basis}` }));
            svg.appendChild(svgEl("polyline", { class: "mon-linie", points: linie }));
            if (reihe.min) {
                const tief = s.filter((p) => reihe.min(p) !== null && reihe.min(p) < reihe.wert(p) - 0.05);
                if (tief.length > 1) {
                    svg.appendChild(svgEl("polyline", { class: "mon-linie-min",
                        points: s.map((p) => `${x(p.t).toFixed(1)},${y(reihe.min(p) ?? reihe.wert(p)).toFixed(1)}`).join(" ") }));
                }
            }
        });

        const zeiger = svgEl("line", { y1: RAND.oben, y2: basis, class: "mon-zeiger", visibility: "hidden" });
        svg.appendChild(zeiger);
        const tip = el("div", { class: "mon-tip", hidden: "" });
        svg.addEventListener("mousemove", (ereignis) => {
            const box = svg.getBoundingClientRect();
            const mx = (ereignis.clientX - box.left) * breite / box.width;
            let naechster = punkte[0];
            punkte.forEach((p) => { if (Math.abs(x(p.t) - mx) < Math.abs(x(naechster.t) - mx)) naechster = p; });
            const px = x(naechster.t);
            zeiger.setAttribute("x1", px);
            zeiger.setAttribute("x2", px);
            zeiger.setAttribute("visibility", "visible");
            let text = `${zeit(naechster.t, lang)}: ${zahl(reihe.wert(naechster), reihe.stellen)}${reihe.einheit ? " " + reihe.einheit : ""}`;
            if (name === "tps" && naechster.mspt !== null && naechster.mspt !== undefined) text += ` · ${zahl(naechster.mspt, 1)} ms/Tick`;
            if (name === "tps" && reihe.min(naechster) !== null && reihe.min(naechster) < naechster.tps - 0.05) text += ` · min ${zahl(reihe.min(naechster), 1)}`;
            tip.textContent = text;
            tip.hidden = false;
            // Rechts neben dem Zeiger, aber nie ueber den Rand der Kachel hinaus.
            const links = Math.min(px * box.width / breite + 18, graph.clientWidth - tip.offsetWidth - 4);
            tip.style.left = Math.max(0, links) + "px";
            tip.style.top = "2rem";
        });
        svg.addEventListener("mouseleave", () => { zeiger.setAttribute("visibility", "hidden"); tip.hidden = true; });
        flaeche.appendChild(svg);
        graph.appendChild(tip);
        graph.querySelectorAll(".mon-tip").forEach((alt) => { if (alt !== tip) alt.remove(); });
    }

    function zeigeWarnung() {
        const feld = document.getElementById("mon-warnung");
        if (!daten || !daten.lag || !daten.lag.aktiv) { feld.hidden = true; return; }
        feld.textContent = `Lag seit ${zeit(daten.lag.seit, true)}: ${daten.lag.text || ""}`;
        feld.hidden = false;
    }

    function zeigeBerichte() {
        const liste = document.getElementById("mon-berichte-liste");
        liste.textContent = "";
        const berichte = (daten && daten.berichte) || [];
        if (!berichte.length) {
            liste.appendChild(el("p", { class: "muted", text: daten && daten.tps_moeglich
                ? "Keine Lag-Phasen in den letzten 90 Tagen."
                : "Lag-Berichte gibt es nur für Server, die TPS melden (Paper, Purpur, Spigot)." }));
            return;
        }
        berichte.forEach((b) => {
            const ende = b.ende || Math.floor(Date.now() / 1000);
            const kopf = `${zeit(b.beginn, true)} - ${b.ende ? dauer(ende - b.beginn) : "läuft noch"}`
                + ` - TPS bis ${zahl(b.tps_min, 1)}`;
            liste.appendChild(el("details", {}, [
                el("summary", { text: kopf }),
                el("p", { text: b.text || "" }),
            ]));
        });
    }

    function fuelleEinstellungen() {
        const form = document.getElementById("mon-einst-form");
        if (!form || !daten) return;
        const e = daten.einstellungen;
        document.getElementById("mon-tps-an").checked = !!e.tps_an;
        document.getElementById("mon-tps-minuten").value = e.tps_minuten;
        document.getElementById("mon-schwelle").value = e.schwelle;
        document.getElementById("mon-lag-minuten").value = e.lag_minuten;
    }

    function allesZeichnen() {
        karte.querySelectorAll(".mon-graph").forEach(zeichne);
        zeigeWarnung();
        zeigeBerichte();
    }

    async function lade() {
        try {
            const antwort = await fetch(`/api/servers/${serverId}/monitoring?zeitraum=${encodeURIComponent(zeitraum)}`,
                { credentials: "same-origin" });
            if (!antwort.ok) throw new Error("HTTP " + antwort.status);
            const neu = await antwort.json();
            const ersteLadung = daten === null;
            daten = neu;
            if (ersteLadung) fuelleEinstellungen();
            allesZeichnen();
        } catch (fehler) {
            document.getElementById("mon-berichte-liste").textContent = "Verlauf konnte nicht geladen werden.";
        }
    }

    karte.querySelectorAll("[data-zeitraum]").forEach((knopf) => {
        knopf.classList.toggle("active", knopf.dataset.zeitraum === zeitraum);
        knopf.addEventListener("click", () => {
            zeitraum = knopf.dataset.zeitraum;
            try { localStorage.setItem("mon-zeitraum", zeitraum); } catch (e) { /* egal */ }
            karte.querySelectorAll("[data-zeitraum]").forEach((k) => k.classList.toggle("active", k === knopf));
            lade();
        });
    });
    let groesse = null;
    window.addEventListener("resize", () => {
        clearTimeout(groesse);
        groesse = setTimeout(() => { if (daten) karte.querySelectorAll(".mon-graph").forEach(zeichne); }, 150);
    });
    lade();
    setInterval(() => { if (!document.hidden) lade(); }, 60000);

    // ---------------------------------------------------------------- Absturzanalyse
    const crashInhalt = document.getElementById("mon-crash-inhalt");

    function liste(paare) {
        const dl = el("dl");
        paare.forEach(([name, wert]) => {
            if (!wert) return;
            dl.appendChild(el("dt", { text: name }));
            dl.appendChild(el("dd", { text: wert }));
        });
        return dl;
    }

    function crashBlock(b, neuester) {
        const titel = el("strong", { text: (neuester ? "Neuester Crash-Report: " : "") + b.datei });
        const link = el("a", { href: `/servers/${serverId}/logs?file=${encodeURIComponent("crash:" + b.datei)}`,
            text: "Volltext / KI-Analyse" });
        const verursacher = b.verursacher
            ? b.verursacher + (b.verursacher_sicher ? " (laut Report)" : " (vermutlich, aus dem Stacktrace)")
            : null;
        const kopf = el("p", { style: "margin:0;" }, [titel, document.createTextNode(" - " + zeit(Date.parse(b.geaendert) / 1000, true) + " - "), link]);
        if (!neuester) {
            return el("div", { class: "mon-crash" }, [kopf,
                el("p", { class: "muted", style: "margin:0.2rem 0 0;", text: [b.beschreibung, b.ausnahme].filter(Boolean).join(" - ") || "Kein Kernfehler gefunden." })]);
        }
        return el("div", { class: "mon-crash" }, [kopf, liste([
            ["Beschreibung", b.beschreibung],
            ["Fehler", b.ausnahme],
            ["Ursache", b.ursache],
            ["Verursacher", verursacher],
            ["Minecraft", b.minecraft],
            ["Java", b.java],
        ])]);
    }

    function hsErrBlock(h) {
        const kopf = el("p", { style: "margin:0;" }, [el("strong", { text: "JVM-Absturz: " + h.datei }),
            document.createTextNode(" - " + zeit(Date.parse(h.geaendert) / 1000, true))]);
        return el("div", { class: "mon-crash" }, [kopf, liste([
            ["Art", h.art],
            ["Fehler", h.fehler],
            ["Rahmen", h.rahmen],
            ["Java", h.java],
            ["Hinweis", h.hinweis],
        ])]);
    }

    async function ladeAbsturz() {
        crashInhalt.textContent = "Wird geladen ...";
        try {
            const antwort = await fetch(`/api/servers/${serverId}/monitoring/absturz`, { credentials: "same-origin" });
            if (!antwort.ok) throw new Error("HTTP " + antwort.status);
            const d = await antwort.json();
            crashInhalt.textContent = "";
            if (!d.crash_reports.length && !d.hs_err.length) {
                crashInhalt.appendChild(el("p", { class: "muted", text: "Keine Crash-Reports und keine JVM-Absturzdateien gefunden." }));
                return;
            }
            d.crash_reports.forEach((b, i) => crashInhalt.appendChild(crashBlock(b, i === 0)));
            if (d.crash_gesamt > d.crash_reports.length) {
                crashInhalt.appendChild(el("p", { class: "muted", text: `Insgesamt ${d.crash_gesamt} Crash-Reports; gezeigt werden die ${d.crash_reports.length} neuesten.` }));
            }
            d.hs_err.forEach((h) => crashInhalt.appendChild(hsErrBlock(h)));
        } catch (fehler) {
            crashInhalt.textContent = "Absturzanalyse konnte nicht geladen werden.";
        }
    }
    const neuKnopf = document.getElementById("mon-crash-neu");
    if (neuKnopf) neuKnopf.addEventListener("click", ladeAbsturz);
    ladeAbsturz();
})();
