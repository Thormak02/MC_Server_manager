(function () {
    function init() {
        const root = document.documentElement;
        const body = document.body;
        const themeToggle = document.getElementById("theme-toggle");
        const sidebarToggle = document.getElementById("sidebar-toggle");
        const hasSidebar = body.classList.contains("layout-authenticated");
        const mediaMobile = window.matchMedia("(max-width: 980px)");

        function updateThemeToggle(theme) {
            if (!themeToggle) return;
            themeToggle.textContent = theme === "dark" ? "Hell" : "Dunkel";
            themeToggle.setAttribute("aria-pressed", theme === "dark" ? "true" : "false");
        }

        function applyTheme(theme) {
            const value = theme === "dark" ? "dark" : "light";
            root.setAttribute("data-theme", value);
            updateThemeToggle(value);
            try {
                localStorage.setItem("mcsm.theme", value);
            } catch (_) {}
        }

        function applySidebarState(collapsed, persist = true) {
            if (!hasSidebar) return;
            if (mediaMobile.matches) {
                body.classList.toggle("sidebar-open", !collapsed);
                body.classList.remove("sidebar-collapsed");
            } else {
                body.classList.remove("sidebar-open");
                body.classList.toggle("sidebar-collapsed", collapsed);
            }
            if (persist) {
                try {
                    localStorage.setItem("mcsm.sidebar.collapsed", collapsed ? "1" : "0");
                } catch (_) {}
            }
        }

        let preferredTheme = "light";
        try {
            preferredTheme = localStorage.getItem("mcsm.theme") || "light";
        } catch (_) {}
        applyTheme(preferredTheme);

        if (themeToggle) {
            themeToggle.addEventListener("click", function () {
                const current = root.getAttribute("data-theme");
                applyTheme(current === "dark" ? "light" : "dark");
            });
        }

        if (hasSidebar) {
            let collapsed = false;
            try {
                collapsed = localStorage.getItem("mcsm.sidebar.collapsed") === "1";
            } catch (_) {}
            if (mediaMobile.matches) {
                applySidebarState(true, false);
            } else {
                applySidebarState(collapsed);
            }

            if (sidebarToggle) {
                sidebarToggle.addEventListener("click", function () {
                    if (mediaMobile.matches) {
                        zeigeMenue(!body.classList.contains("sidebar-open"));
                        return;
                    }
                    const next = !body.classList.contains("sidebar-collapsed");
                    applySidebarState(next);
                });
            }

            // Am Handy liegt das Menue ueber der Seite: Klick daneben und Esc schliessen es.
            function zeigeMenue(offen) {
                body.classList.toggle("sidebar-open", offen);
                if (sidebarToggle) sidebarToggle.setAttribute("aria-expanded", offen ? "true" : "false");
            }
            const schatten = document.getElementById("side-schatten");
            if (schatten) schatten.addEventListener("click", function () { zeigeMenue(false); });
            document.addEventListener("keydown", function (event) {
                if (event.key !== "Escape" || !body.classList.contains("sidebar-open")) return;
                zeigeMenue(false);
                if (sidebarToggle) sidebarToggle.focus();
            });

            const sideNav = document.querySelector(".side-nav");
            if (sideNav) {
                sideNav.addEventListener("click", function (event) {
                    const target = event.target;
                    if (!(target instanceof HTMLElement)) return;
                    if (!target.closest("a")) return;
                    if (mediaMobile.matches) {
                        body.classList.remove("sidebar-open");
                    }
                });
            }

            if (typeof mediaMobile.addEventListener === "function") {
                mediaMobile.addEventListener("change", function () {
                    if (mediaMobile.matches) {
                        applySidebarState(true, false);
                    } else {
                        const stored = body.classList.contains("sidebar-collapsed");
                        applySidebarState(stored);
                    }
                });
            } else if (typeof mediaMobile.addListener === "function") {
                mediaMobile.addListener(function () {
                    if (mediaMobile.matches) {
                        applySidebarState(true, false);
                    } else {
                        const stored = body.classList.contains("sidebar-collapsed");
                        applySidebarState(stored);
                    }
                });
            }
        }

        function initResourcesLive() {
            const container = document.getElementById("resources-live");
            if (!container) return;
            const endpoint = container.dataset.endpoint || "/api/resources";
            const interval = parseInt(container.dataset.interval || "5000", 10);
            const hostCpu = document.getElementById("host-cpu");
            const hostRam = document.getElementById("host-ram");
            const hostCpuLogical = document.getElementById("host-cpu-logical");
            const tbody = document.getElementById("resources-body");

            function escapeHtml(value) {
                return String(value)
                    .replace(/&/g, "&amp;")
                    .replace(/</g, "&lt;")
                    .replace(/>/g, "&gt;")
                    .replace(/\"/g, "&quot;")
                    .replace(/'/g, "&#39;");
            }

            function formatNumber(value, digits) {
                if (value === null || value === undefined || Number.isNaN(value)) {
                    return "-";
                }
                return Number(value).toFixed(digits);
            }

            function updateHost(host) {
                if (hostCpu) {
                    hostCpu.textContent =
                        host.cpu_percent === null || host.cpu_percent === undefined
                            ? "-"
                            : `${formatNumber(host.cpu_percent, 1)}%`;
                }
                if (hostRam) {
                    if (
                        host.memory_used_mb === null ||
                        host.memory_used_mb === undefined ||
                        host.memory_total_mb === null ||
                        host.memory_total_mb === undefined
                    ) {
                        hostRam.textContent = "-";
                    } else {
                        hostRam.textContent = `${formatNumber(host.memory_used_mb, 0)}/${formatNumber(
                            host.memory_total_mb,
                            0
                        )} MB`;
                    }
                }
                if (hostCpuLogical) {
                    hostCpuLogical.textContent =
                        host.cpu_logical === null || host.cpu_logical === undefined
                            ? "-"
                            : String(host.cpu_logical);
                }
            }

            function updateEntries(entries) {
                if (!tbody) return;
                if (!entries || entries.length === 0) {
                    tbody.innerHTML = "<tr><td colspan=\"8\">Keine Server sichtbar.</td></tr>";
                    return;
                }

                const rows = entries
                    .map((entry) => {
                        const server = entry.server || {};
                        const usage = entry.usage || {};
                        const playersCurrent =
                            entry.players_current === null || entry.players_current === undefined
                                ? 0
                                : entry.players_current;
                        const playersMax =
                            entry.players_max === null || entry.players_max === undefined
                                ? "?"
                                : entry.players_max;
                        const uptime =
                            usage.uptime_seconds === null || usage.uptime_seconds === undefined
                                ? "-"
                                : `${formatNumber(usage.uptime_seconds, 0)}s`;

                        return `
<tr>
    <td><a href="/servers/${server.id}">${escapeHtml(server.name || "-")}</a></td>
    <td>${escapeHtml(server.status || "-")}</td>
    <td>${playersCurrent}/${playersMax}</td>
    <td>${formatNumber(usage.cpu_percent || 0, 1)}</td>
    <td>${formatNumber(usage.memory_mb || 0, 1)}</td>
    <td>${formatNumber(entry.memory_share_percent || 0, 1)}%</td>
    <td>${usage.pid || "-"}</td>
    <td>${uptime}</td>
</tr>`;
                    })
                    .join("");

                tbody.innerHTML = rows;
            }

            async function refresh() {
                try {
                    const response = await fetch(endpoint, {
                        headers: { "Accept": "application/json" },
                        cache: "no-store",
                    });
                    if (!response.ok) return;
                    const data = await response.json();
                    updateHost(data.host || {});
                    updateEntries(data.entries || []);
                } catch (_) {}
            }

            refresh();
            const intervalId = window.setInterval(refresh, Number.isFinite(interval) ? interval : 5000);
            window.addEventListener("beforeunload", function () {
                window.clearInterval(intervalId);
            });
        }

        function initDashboardLive() {
            const container = document.getElementById("dashboard-live");
            if (!container) return;

            const endpoint = container.dataset.endpoint || "/api/resources";
            const interval = parseInt(container.dataset.interval || "5000", 10);
            const hostCpu = document.getElementById("dashboard-host-cpu");
            const hostRam = document.getElementById("dashboard-host-ram");
            const totalServers = document.getElementById("dashboard-total-servers");
            const runningServers = document.getElementById("dashboard-running-servers");

            function escapeHtml(value) {
                return String(value)
                    .replace(/&/g, "&amp;")
                    .replace(/</g, "&lt;")
                    .replace(/>/g, "&gt;")
                    .replace(/\"/g, "&quot;")
                    .replace(/'/g, "&#39;");
            }

            function formatNumber(value, digits) {
                if (value === null || value === undefined || Number.isNaN(value)) {
                    return "-";
                }
                return Number(value).toFixed(digits);
            }

            function updateHost(host) {
                if (hostCpu) {
                    hostCpu.textContent =
                        host.cpu_percent === null || host.cpu_percent === undefined
                            ? "-"
                            : `${formatNumber(host.cpu_percent, 0)} %`;
                }
                if (hostRam) {
                    hostRam.textContent =
                        host.memory_percent === null || host.memory_percent === undefined
                            ? "-"
                            : `${formatNumber(host.memory_percent, 0)} %`;
                }
            }

            function updateServers(entries) {
                if (!Array.isArray(entries)) return;

                if (totalServers) {
                    totalServers.textContent = String(entries.length);
                }

                let runningCount = 0;
                entries.forEach((entry) => {
                    const server = entry.server || {};
                    const usage = entry.usage || {};
                    const serverId = server.id;
                    if (!serverId) return;

                    const status = String(server.status || "-");
                    const displayStatus = String(server.status_text || server.display_status || status);
                    const statusColor = String(
                        server.status_color || (status === "running" ? "online" : "offline")
                    );
                    const isOnline = status === "running" || usage.running === true;
                    if (isOnline) {
                        runningCount += 1;
                    }

                    const statusEl = document.getElementById(`dashboard-status-${serverId}`);
                    const playersEl = document.getElementById(`dashboard-players-${serverId}`);
                    const cpuEl = document.getElementById(`dashboard-cpu-${serverId}`);
                    const ramEl = document.getElementById(`dashboard-ram-${serverId}`);

                    if (statusEl) {
                        const zeile = statusEl.closest("tr");
                        if (zeile) zeile.dataset.farbe = statusColor;
                        statusEl.innerHTML = `
<span class="status-dot status-dot-${escapeHtml(statusColor)}" aria-hidden="true"></span>
<span class="dashboard-status-label">${escapeHtml(displayStatus)}</span>
`;
                    }
                    if (playersEl) {
                        const playersCurrent =
                            entry.players_current === null || entry.players_current === undefined
                                ? 0
                                : entry.players_current;
                        const playersMax =
                            entry.players_max === null || entry.players_max === undefined
                                ? "?"
                                : entry.players_max;
                        playersEl.textContent = `${playersCurrent}/${playersMax}`;
                        const onlinePlayers = Array.isArray(entry.online_players)
                            ? entry.online_players.map((name) => String(name).trim()).filter((name) => name.length > 0)
                            : [];
                        if (onlinePlayers.length > 0) {
                            playersEl.setAttribute("title", onlinePlayers.join(", "));
                        } else {
                            playersEl.removeAttribute("title");
                        }
                    }
                    if (cpuEl) {
                        cpuEl.textContent = `${formatNumber(usage.cpu_percent || 0, 0)} %`;
                    }
                    if (ramEl) {
                        ramEl.textContent = `${formatNumber((usage.memory_mb || 0) / 1024, 1).replace(".", ",")} GB`;
                    }
                    setzeAktionen(serverId, server.kann, entry.players_current, entry.online_players);
                });
                if (window.mcsmFiltere) window.mcsmFiltere();

                if (runningServers) {
                    runningServers.textContent = String(runningCount);
                }
            }

            async function refresh() {
                try {
                    const response = await fetch(endpoint, {
                        headers: { Accept: "application/json" },
                        cache: "no-store",
                    });
                    if (!response.ok) return;
                    const data = await response.json();
                    updateHost(data.host || {});
                    updateServers(data.entries || []);
                } catch (_) {}
            }

            refresh();
            const intervalId = window.setInterval(refresh, Number.isFinite(interval) ? interval : 5000);
            window.addEventListener("beforeunload", function () {
                window.clearInterval(intervalId);
            });
        }

        function initSystemStatusLive() {
            const container = document.getElementById("system-status-live");
            if (!container) return;

            const summaryEndpoint = container.dataset.summaryEndpoint || "/api/system/summary";
            const processesEndpoint = container.dataset.processEndpoint || "/api/system/processes";
            const interval = parseInt(container.dataset.interval || "5000", 10);
            const limit = parseInt(container.dataset.limit || "50", 10);

            const hostCpu = document.getElementById("system-host-cpu");
            const hostRam = document.getElementById("system-host-ram");
            const managedRunning = document.getElementById("system-managed-running");
            const managedTotal = document.getElementById("system-managed-total");
            const generatedAt = document.getElementById("system-generated-at");
            const disksBody = document.getElementById("system-disks-body");
            const managedBody = document.getElementById("system-managed-body");
            const hostBody = document.getElementById("system-host-body");

            function escapeHtml(value) {
                return String(value)
                    .replace(/&/g, "&amp;")
                    .replace(/</g, "&lt;")
                    .replace(/>/g, "&gt;")
                    .replace(/\"/g, "&quot;")
                    .replace(/'/g, "&#39;");
            }

            function formatNumber(value, digits) {
                if (value === null || value === undefined || Number.isNaN(value)) {
                    return "-";
                }
                return Number(value).toFixed(digits);
            }

            function updateSummary(summary) {
                if (!summary) return;
                const host = summary.host || {};
                if (hostCpu) {
                    hostCpu.textContent =
                        host.cpu_percent === null || host.cpu_percent === undefined
                            ? "-"
                            : `${formatNumber(host.cpu_percent, 1)}%`;
                }
                if (hostRam) {
                    hostRam.textContent =
                        host.memory_percent === null || host.memory_percent === undefined
                            ? "-"
                            : `${formatNumber(host.memory_percent, 1)}%`;
                }
                if (managedRunning) managedRunning.textContent = String(summary.managed_running ?? 0);
                if (managedTotal) managedTotal.textContent = String(summary.managed_total ?? 0);
                if (generatedAt) generatedAt.textContent = summary.generated_at || "-";

                if (disksBody) {
                    const disks = Array.isArray(summary.disks) ? summary.disks : [];
                    if (disks.length === 0) {
                        disksBody.innerHTML = '<tr><td colspan="7">Keine Datenträgerinfos verfügbar.</td></tr>';
                    } else {
                        disksBody.innerHTML = disks
                            .map((disk) => {
                                return `
<tr>
    <td>${escapeHtml(disk.device || "-")}</td>
    <td>${escapeHtml(disk.mountpoint || "-")}</td>
    <td>${escapeHtml(disk.fstype || "-")}</td>
    <td>${formatNumber(disk.total_gb, 2)} GB</td>
    <td>${formatNumber(disk.used_gb, 2)} GB</td>
    <td>${formatNumber(disk.free_gb, 2)} GB</td>
    <td>${formatNumber(disk.percent, 1)}%</td>
</tr>`;
                            })
                            .join("");
                    }
                }
            }

            function formatUptime(seconds) {
                if (seconds === null || seconds === undefined || Number.isNaN(seconds)) {
                    return "-";
                }
                const mins = Math.floor(Number(seconds) / 60);
                return `${mins} min`;
            }

            function updateProcesses(data) {
                if (!data) return;

                if (managedBody) {
                    const managed = Array.isArray(data.managed) ? data.managed : [];
                    if (managed.length === 0) {
                        managedBody.innerHTML = '<tr><td colspan="6">Kein Server läuft.</td></tr>';
                    } else {
                        managedBody.innerHTML = managed
                            .map((row) => {
                                return `
<tr>
    <td><a href="/servers/${row.server_id}">${escapeHtml(row.server_name || "-")}</a></td>
    <td>${escapeHtml(row.status || "-")}</td>
    <td>${row.pid || "-"}</td>
    <td>${formatNumber(row.cpu_percent || 0, 1)}%</td>
    <td>${formatNumber(row.memory_mb || 0, 1)} MB</td>
    <td>${formatUptime(row.uptime_seconds)}</td>
</tr>`;
                            })
                            .join("");
                    }
                }

                if (hostBody) {
                    const host = Array.isArray(data.host) ? data.host : [];
                    if (host.length === 0) {
                        hostBody.innerHTML = '<tr><td colspan="5">Keine Prozessdaten verfügbar.</td></tr>';
                    } else {
                        hostBody.innerHTML = host
                            .map((proc) => {
                                return `
<tr>
    <td>${proc.pid || "-"}</td>
    <td>${escapeHtml(proc.name || "-")}</td>
    <td>${escapeHtml(proc.username || "-")}</td>
    <td>${formatNumber(proc.cpu_percent || 0, 1)}%</td>
    <td>${formatNumber(proc.memory_mb || 0, 1)} MB</td>
</tr>`;
                            })
                            .join("");
                    }
                }
            }

            async function refresh() {
                try {
                    const [summaryResp, processResp] = await Promise.all([
                        fetch(summaryEndpoint, {
                            headers: { Accept: "application/json" },
                            cache: "no-store",
                        }),
                        fetch(`${processesEndpoint}?limit=${encodeURIComponent(Number.isFinite(limit) ? limit : 50)}`, {
                            headers: { Accept: "application/json" },
                            cache: "no-store",
                        }),
                    ]);
                    if (summaryResp.ok) {
                        const summary = await summaryResp.json();
                        updateSummary(summary);
                    }
                    if (processResp.ok) {
                        const processes = await processResp.json();
                        updateProcesses(processes);
                    }
                } catch (_) {}
            }

            refresh();
            const intervalId = window.setInterval(refresh, Number.isFinite(interval) ? interval : 5000);
            window.addEventListener("beforeunload", function () {
                window.clearInterval(intervalId);
            });
        }

        // Welche Knoepfe ein Server gerade hat (siehe _server_aktionen.html). ``kann`` kommt
        // vom Server; die Spielerzahl braucht die Rueckfrage.
        function setzeAktionen(id, kann, spieler, namen) {
            if (!Array.isArray(kann)) return;
            document.querySelectorAll(`[data-server-aktionen="${id}"]`).forEach(function (kasten) {
                kasten.dataset.spieler = spieler === null || spieler === undefined ? "" : String(spieler);
                kasten.dataset.spielerNamen = Array.isArray(namen) ? namen.join(", ") : "";
                kasten.querySelectorAll("form[data-aktion]").forEach(function (form) {
                    form.hidden = !kann.includes(form.dataset.aktion);
                });
                const mehr = kasten.querySelector("details.mehr");
                if (mehr) mehr.hidden = !mehr.querySelector(".mehr-liste > a, .mehr-liste > form:not([hidden])");
            });
        }

        // Kopf der Serverseiten: Zustand, Spieler und Knoepfe alle 5 Sekunden.
        function initServerKopf() {
            const kopf = document.querySelector("[data-server-live]");
            if (!kopf) return;
            const id = kopf.dataset.serverLive;
            async function frage() {
                if (document.hidden) return;
                try {
                    const antwort = await fetch(`/api/servers/${id}/zustand`, { cache: "no-store" });
                    if (!antwort.ok) return;
                    const d = await antwort.json();
                    const punkt = kopf.querySelector(".status-dot");
                    if (punkt) punkt.className = "status-dot status-dot-" + d.farbe;
                    kopf.querySelector("[data-server-wort]").textContent = d.text;
                    const laeuft = d.status === "running";
                    kopf.querySelector("[data-server-spieler]").textContent = laeuft
                        ? `${d.spieler ?? "?"} von ${d.hoechstens ?? "?"} Spielern` : "";
                    setzeAktionen(id, d.kann, d.spieler, d.namen);
                } catch (_) {}
            }
            frage();
            window.setInterval(frage, 5000);
            document.addEventListener("visibilitychange", frage);
        }

        // Rueckfrage vor Aktionen mit Folgen.
        //   data-frage="Backup loeschen? Es laesst sich nicht zurueckholen." - bis zum ersten
        //     Fragezeichen der Titel, danach die Folge; der Knopf traegt das Wort des Knopfes.
        //   data-frage-spieler="stop|restart|sleep" - nur, wenn jemand online ist (oder die
        //     Zahl unbekannt ist); die Folge nennt die Spieler.
        // Dazu fuer JEDES Formular: Ein zweites Absenden, waehrend das erste laeuft, faellt weg -
        // beim Anmelden meldete der zweite Klick sonst gleich wieder ab (der Code ist verbraucht).
        // Ausnahme: ein Knopf mit data-mehrfach, der nur eine Datei liefert - die Seite bleibt.
        function initRueckfrage() {
            const dialog = document.getElementById("rueckfrage");
            const titel = document.getElementById("rueckfrage-titel");
            const text = document.getElementById("rueckfrage-text");
            const ja = document.getElementById("rueckfrage-ja");
            const nein = document.getElementById("rueckfrage-nein");
            let beiJa = null;

            function frage(satz, wort, gefahr, weiter) {
                if (!dialog || typeof dialog.showModal !== "function") {
                    if (window.confirm(satz)) weiter();
                    return;
                }
                const stelle = satz.indexOf("?");
                titel.textContent = stelle < 0 ? satz : satz.slice(0, stelle + 1);
                text.textContent = stelle < 0 ? "" : satz.slice(stelle + 1).trim();
                text.hidden = !text.textContent;
                ja.textContent = wort || "Ja";
                ja.className = gefahr ? "danger" : "";
                beiJa = weiter;
                dialog.showModal();
                nein.focus();
            }
            if (dialog) {
                nein.addEventListener("click", function () { dialog.close(); });
                ja.addEventListener("click", function () {
                    const weiter = beiJa;
                    dialog.close();
                    if (weiter) weiter();
                });
                dialog.addEventListener("close", function () { beiJa = null; });
                dialog.addEventListener("click", function (event) {
                    if (event.target === dialog) dialog.close();
                });
            }
            window.mcsmFrage = frage;

            function satzZuSpielern(form) {
                const kasten = form.closest("[data-server-aktionen]");
                const name = kasten ? kasten.dataset.serverName : "Server";
                const roh = kasten ? kasten.dataset.spieler : "";
                const zahl = roh === "" ? null : Number(roh);
                if (zahl === 0) return "";
                const tat = { stop: "stoppen", restart: "neu starten", sleep: "schlafen legen" }[form.dataset.frageSpieler];
                const namen = kasten && kasten.dataset.spielerNamen ? ": " + kasten.dataset.spielerNamen : "";
                const folge = zahl === null
                    ? "Wer gerade spielt, wird getrennt."
                    : (zahl === 1 ? "1 Spieler wird getrennt" : `${zahl} Spieler werden getrennt`) + namen + ".";
                return `${name} ${tat}? ${folge}`;
            }

            document.addEventListener("submit", function (event) {
                const form = event.target;
                if (!(form instanceof HTMLFormElement) || event.defaultPrevented) return;
                const knopf = event.submitter;
                if (form.dataset.bejaht !== "1") {
                    const satz = (knopf && knopf.dataset.frage) || form.dataset.frage
                        || (form.dataset.frageSpieler ? satzZuSpielern(form) : "");
                    if (satz) {
                        event.preventDefault();
                        const wort = (knopf && (knopf.dataset.wort || knopf.textContent.trim())) || "Ja";
                        const gefahr = Boolean(knopf && /danger|gefahr/.test(knopf.className));
                        frage(satz, wort, gefahr, function () {
                            form.dataset.bejaht = "1";
                            if (knopf && knopf.isConnected) form.requestSubmit(knopf); else form.requestSubmit();
                            delete form.dataset.bejaht;
                        });
                        return;
                    }
                }
                if ((form.getAttribute("method") || "").toLowerCase() !== "post" || form.target === "_blank") return;
                if (knopf && knopf.hasAttribute("data-mehrfach")) return;
                if (form.dataset.unterwegs === "1") {
                    event.preventDefault();
                    return;
                }
                form.dataset.unterwegs = "1";
                if (knopf) knopf.setAttribute("aria-busy", "true");
                window.setTimeout(function () { frei(form); }, 8000);
            });

            function frei(form) {
                delete form.dataset.unterwegs;
                form.querySelectorAll('[aria-busy="true"]').forEach(function (k) { k.removeAttribute("aria-busy"); });
            }
            window.addEventListener("pageshow", function () {
                document.querySelectorAll("form[data-unterwegs]").forEach(frei);
            });
        }

        // Tabellen am Handy: Jede Zeile wird ein Block, jede Zelle traegt den Namen ihrer
        // Spalte (app.css, .als-liste). Der Name kommt aus dem Tabellenkopf - auch fuer Zeilen,
        // die ein Skript nachtraegt. Ausnahme: class="kein-umbau".
        function initTabellen() {
            function beschrifte(tabelle) {
                const koepfe = Array.from(tabelle.querySelectorAll("thead tr:last-child th"));
                if (!koepfe.length) return;
                const namen = koepfe.map(function (th) {
                    return th.querySelector(".nur-vorlesen") ? "" : th.textContent.trim();
                });
                tabelle.querySelectorAll("tbody tr").forEach(function (zeile) {
                    const zellen = Array.from(zeile.children);
                    zellen.forEach(function (zelle, i) {
                        if (zelle.colSpan > 1 || zellen.length === 1 || /\bzelle-/.test(zelle.className)) return;
                        if (zelle.dataset.spalte === undefined) zelle.dataset.spalte = namen[i] || "";
                    });
                });
            }
            document.querySelectorAll("main table:not(.kein-umbau)").forEach(function (tabelle) {
                if (!tabelle.querySelector("thead th")) return;
                tabelle.classList.add("als-liste");
                beschrifte(tabelle);
                tabelle.querySelectorAll("tbody").forEach(function (koerper) {
                    new MutationObserver(function () { beschrifte(tabelle); }).observe(koerper, { childList: true });
                });
            });
        }

        // Unterseiten und Reiter: am Handy ein Knopf mit der aktuellen Seite statt vier Reihen.
        function initReiter() {
            document.querySelectorAll("[data-reiter]").forEach(function (kasten) {
                const knopf = kasten.querySelector(".reiter-knopf");
                if (!knopf) return;
                function benenne() {
                    const aktiv = kasten.querySelector(".active");
                    knopf.textContent = aktiv ? aktiv.textContent.trim() : "Seiten";
                }
                function offen(an) {
                    kasten.classList.toggle("offen", an);
                    knopf.setAttribute("aria-expanded", an ? "true" : "false");
                }
                benenne();
                knopf.addEventListener("click", function () { offen(!kasten.classList.contains("offen")); });
                kasten.addEventListener("click", function (event) {
                    if (event.target.closest(".server-nav button, .server-nav a")) { offen(false); window.setTimeout(benenne, 0); }
                });
            });
        }

        // "Mehr"-Menues: eines zur Zeit, Klick daneben und Esc schliessen.
        function initMehr() {
            document.addEventListener("click", function (event) {
                document.querySelectorAll("details.mehr[open]").forEach(function (d) {
                    if (!d.contains(event.target)) d.open = false;
                });
            });
            document.addEventListener("keydown", function (event) {
                if (event.key !== "Escape") return;
                document.querySelectorAll("details.mehr[open]").forEach(function (d) {
                    d.open = false;
                    d.querySelector("summary").focus();
                });
            });
        }

        // Dashboard: suchen und nach Zustand filtern. Bleibt fuer die Dauer des Tabs stehen.
        function initServerFilter() {
            const kasten = document.getElementById("server-filter");
            const liste = document.getElementById("server-liste");
            if (!kasten || !liste || liste.rows.length < 2) return;
            const feld = document.getElementById("server-suche");
            const leer = document.getElementById("server-filter-leer");
            const knoepfe = Array.from(kasten.querySelectorAll("[data-zustand]"));
            let zustand = "alle";
            try {
                const alt = JSON.parse(sessionStorage.getItem("mcsm.serverfilter") || "{}");
                feld.value = alt.suche || "";
                if (knoepfe.some(function (k) { return k.dataset.zustand === alt.zustand; })) zustand = alt.zustand;
            } catch (_) {}
            const passt = {
                alle: function () { return true; },
                an: function (f) { return f === "online" || f === "pending"; },
                aus: function (f) { return f === "offline" || f === "sleeping"; },
                fehler: function (f) { return f === "fehler"; },
            };

            function filtere() {
                const worte = feld.value.toLocaleLowerCase("de").split(/\s+/).filter(Boolean);
                let sichtbar = 0;
                Array.from(liste.rows).forEach(function (zeile) {
                    const spieler = zeile.querySelector(".dashboard-players-cell");
                    const heu = (zeile.dataset.suche + " " + (spieler ? spieler.title : "")).toLocaleLowerCase("de");
                    const an = passt[zustand](zeile.dataset.farbe)
                        && worte.every(function (w) { return heu.includes(w); });
                    zeile.hidden = !an;
                    if (an) sichtbar += 1;
                });
                knoepfe.forEach(function (k) { k.setAttribute("aria-pressed", k.dataset.zustand === zustand ? "true" : "false"); });
                leer.hidden = sichtbar > 0;
                leer.textContent = sichtbar > 0 ? "" : "Kein Server passt zu Suche und Filter.";
                try {
                    sessionStorage.setItem("mcsm.serverfilter", JSON.stringify({ suche: feld.value, zustand: zustand }));
                } catch (_) {}
            }
            feld.addEventListener("input", filtere);
            knoepfe.forEach(function (k) {
                k.addEventListener("click", function () { zustand = k.dataset.zustand; filtere(); });
            });
            window.mcsmFiltere = filtere;
            kasten.hidden = false;
            filtere();
        }

        // Leiste des Freimarken-Bereichs. Auf- und zuklappen kann <details> selbst; hier
        // nur, was der Browser nicht mitbringt: Schliessen bei Esc, bei einem Klick
        // daneben und beim Weitertabben, dazu "nur eine offen" fuer aeltere Browser.
        function initFreimarkenLeiste() {
            const leiste = document.getElementById("freimarken-leiste");
            if (!leiste) return;
            const gruppen = Array.from(leiste.querySelectorAll("details"));

            function schliesse(ausser) {
                gruppen.forEach(function (gruppe) {
                    if (gruppe !== ausser) gruppe.open = false;
                });
            }

            gruppen.forEach(function (gruppe) {
                gruppe.addEventListener("toggle", function () {
                    if (gruppe.open) schliesse(gruppe);
                });
            });
            document.addEventListener("click", function (event) {
                if (!event.target.closest("#freimarken-leiste details")) schliesse(null);
            });
            leiste.addEventListener("focusout", function (event) {
                if (event.relatedTarget && !leiste.contains(event.relatedTarget)) schliesse(null);
            });
            document.addEventListener("keydown", function (event) {
                if (event.key !== "Escape") return;
                const offen = gruppen.find(function (gruppe) { return gruppe.open; });
                if (!offen) return;
                const fokusDrin = offen.contains(document.activeElement);
                schliesse(null);
                if (fokusDrin) offen.querySelector("summary").focus();
            });
        }

        initRueckfrage();
        initTabellen();
        initReiter();
        initMehr();
        initServerFilter();
        initServerKopf();
        initFreimarkenLeiste();
        initDashboardLive();
        initResourcesLive();
        initSystemStatusLive();
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", init);
    } else {
        init();
    }
})();
