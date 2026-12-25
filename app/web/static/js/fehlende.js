/* Fehlende Mods hochladen: auswaehlen oder hineinziehen, eine nach der anderen. */
(function () {
    const karte = document.getElementById("fehlende-mods");
    const wahl = document.getElementById("fehlende-dateien");
    const knopf = document.getElementById("fehlende-waehlen");
    const meldungen = document.getElementById("fehlende-meldungen");
    if (!karte || !wahl || !knopf) return;
    const ziel = `/api/servers/${karte.dataset.serverId}/fehlende/datei`;
    const reihe = [];
    let laeuft = false;
    let geschafft = 0;
    let offen = 0;

    function zeile(text) {
        const li = document.createElement("li");
        const satz = document.createElement("span");
        satz.textContent = text;
        li.append(satz);
        meldungen.append(li);
        return { li: li, satz: satz };
    }

    function sende(datei, trotzdem, z) {
        return new Promise(function (fertig) {
            const x = new XMLHttpRequest();
            x.open("PUT", `${ziel}?name=${encodeURIComponent(datei.name)}${trotzdem ? "&trotzdem=true" : ""}`);
            x.upload.addEventListener("progress", function (e) {
                if (!e.lengthComputable) return;
                const p = Math.round(e.loaded * 100 / e.total);
                z.satz.textContent = p < 100 ? `${datei.name}: ${p} %` : `${datei.name}: wird geprüft …`;
            });
            x.addEventListener("load", function () {
                let d = {};
                try { d = JSON.parse(x.responseText); } catch (_) {}
                fertig({ code: x.status, daten: d });
            });
            x.addEventListener("error", function () { fertig({ code: 0, daten: {} }); });
            x.send(datei);
        });
    }

    async function eine(datei, trotzdem, z) {
        z.li.className = "";
        z.satz.textContent = `${datei.name}: 0 %`;
        const a = await sende(datei, trotzdem, z);
        if (a.code === 200) {
            z.li.className = "gut";
            z.satz.textContent = `${a.daten.name} ist da.`;
            const reiheTr = karte.querySelector(`[data-fehlt="${a.daten.id}"]`);
            if (reiheTr) {
                reiheTr.classList.add("erledigt");
                reiheTr.querySelector(".fehlende-stand").textContent = "ist da";
            }
            geschafft += 1;
            return;
        }
        offen += 1;
        z.li.className = "schlecht";
        z.satz.textContent = a.code === 0
            ? `${datei.name}: Verbindung verloren. Bitte noch einmal hinzufügen.`
            : (a.daten.detail || `${datei.name}: Hochladen hat nicht geklappt.`);
        if (a.daten.andere_fassung) {
            const nehmen = document.createElement("button");
            nehmen.type = "button";
            nehmen.className = "ghost";
            nehmen.textContent = "Trotzdem nehmen";
            nehmen.addEventListener("click", function () { nehmen.remove(); nimm([datei], true, z); });
            z.li.append(nehmen);
        }
    }

    async function nimm(dateien, trotzdem, z) {
        Array.from(dateien).forEach(function (d) {
            reihe.push([d, Boolean(trotzdem), z || zeile(`${d.name}: wartet`)]);
        });
        if (laeuft) return;
        laeuft = true;
        while (reihe.length) { await eine(...reihe.shift()); }
        laeuft = false;
        // Ging alles durch, gilt eine neue Ansicht; sonst bleiben die Saetze stehen.
        if (geschafft && !offen) window.location.reload();
        geschafft = 0;
        offen = 0;
    }

    knopf.addEventListener("click", function () { wahl.click(); });
    wahl.addEventListener("change", function () { nimm(wahl.files); wahl.value = ""; });
    let tiefe = 0;
    const mitDateien = function (e) { return e.dataTransfer && Array.from(e.dataTransfer.types).includes("Files"); };
    karte.addEventListener("dragenter", function (e) { if (mitDateien(e)) { tiefe += 1; karte.classList.add("ziel"); e.preventDefault(); } });
    karte.addEventListener("dragover", function (e) { if (mitDateien(e)) e.preventDefault(); });
    karte.addEventListener("dragleave", function () { tiefe -= 1; if (tiefe <= 0) { tiefe = 0; karte.classList.remove("ziel"); } });
    karte.addEventListener("drop", function (e) {
        if (!mitDateien(e)) return;
        e.preventDefault();
        tiefe = 0;
        karte.classList.remove("ziel");
        nimm(e.dataTransfer.files);
    });
    // Daneben losgelassen oeffnete der Browser die Datei und verliesse die Seite.
    ["dragover", "drop"].forEach(function (art) {
        window.addEventListener(art, function (e) { if (mitDateien(e)) e.preventDefault(); });
    });
    window.addEventListener("beforeunload", function (e) { if (laeuft) e.preventDefault(); });
})();
