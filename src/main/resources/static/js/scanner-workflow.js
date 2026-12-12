const outboundLoadLabel = /^NL:(LOAD|DONE):([1-9]\d{0,15}):([a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})$/;

function listenForScannerStart(openScanner, {canShip, paused}) {
  let code = "";
  let lastKeyAt = 0;

  document.addEventListener("keydown", event => {
    if (paused() || event.defaultPrevented || event.isComposing || event.repeat
        || event.ctrlKey || event.altKey || event.metaKey
        || event.target.isContentEditable || event.target.closest?.("input, textarea, select, [role=textbox]")) {
      code = "";
      return;
    }

    if (event.timeStamp - lastKeyAt > 300) code = "";
    lastKeyAt = event.timeStamp;
    if (event.key === "Enter") {
      const start = code === "NL:INBOUND" || (canShip && (/^NL:OUTBOUND:[1-9]\d{0,15}$/.test(code) || outboundLoadLabel.exec(code)?.[1] === "LOAD"));
      const scanned = code;
      code = "";
      if (start) {
        event.preventDefault();
        event.stopPropagation();
        openScanner(scanned);
      }
      return;
    }

    if (event.key === "Shift") return;
    if (event.key.length !== 1) code = "";
    else if (code.length < 70) code += event.key;
  }, {capture: true});
}

function mountScannerWorkflow(root, {catalog, canShip, request, back, board = false, onLoadsChanged = () => {}, focusOnMount = true}) {
  root.innerHTML = `
    ${board ? "" : `<div class="page-head"><div><h1>Scanner mode</h1></div>
      <button type="button" class="btn" data-back>Back to inventory</button></div>`}
    <section class="card" style="padding: 20px" aria-label="Scanner station">
      <h2 data-mode>Ready</h2>
      <p data-next>Scan the Inbound QR or an outbound load QR to begin.</p>
      <form class="filters"><label>Scanner input
        <input autocomplete="off" autocapitalize="off" spellcheck="false" maxlength="150">
      </label><button class="btn" type="submit">Submit scan</button></form>
      <p data-result role="status" aria-atomic="true"></p>
    </section>
    <section class="card" style="padding: 20px; margin-top: 16px" data-outbound hidden>
      <h2>Outbound loads</h2>
      <form class="filters" data-new-load>
        <label>Outbound stage <select required></select></label>
        <label>Load name <input name="name" placeholder="e.g. Outbound 2" maxlength="80" required></label>
        <button class="btn primary" type="submit">Create load</button>
      </form>
      <p role="status" data-load-status></p>
      <ul data-loads></ul>
    </section>
    <details class="card" style="margin-top: 16px; padding: 20px" ${board ? "hidden" : ""}>
      <summary>Print scanner QR labels</summary>
      <p>Open a label to select the printer and label size, then return here and focus Scanner input.</p>
      <ul data-labels></ul>
    </details>`;
  const input = root.querySelector("input");
  const mode = root.querySelector("[data-mode]");
  const next = root.querySelector("[data-next]");
  const result = root.querySelector("[data-result]");
  const labels = root.querySelector("[data-labels]");
  const ready = canShip ? "Scan the Inbound QR or an outbound load QR to begin." : "Scan the Inbound QR to begin.";
  next.textContent = ready;
  let inbound = false;
  let unit = "";
  let load = null;
  let busy = false;
  let audio;

  function acknowledge(success) {
    if (audio?.state !== "running") return;
    const tone = audio.createOscillator();
    const volume = audio.createGain();
    const start = audio.currentTime;
    tone.frequency.value = success ? 880 : 220;
    volume.gain.setValueAtTime(0.14, start);
    volume.gain.exponentialRampToValueAtTime(0.001, start + 0.18);
    tone.connect(volume).connect(audio.destination);
    tone.start(start);
    tone.stop(start + 0.18);
  }

  function addLabel(kind, label, locationId) {
    const item = document.createElement("li");
    const link = document.createElement("a");
    link.href = "/inventory/scanner-labels/" + kind + (locationId ? "?locationId=" + locationId : "");
    link.target = "_blank";
    link.rel = "noopener";
    link.textContent = label;
    item.append(link);
    labels.append(item);
  }

  addLabel("INBOUND", "Inbound mode");
  addLabel("CANCEL", "Cancel scan mode");
  for (const location of catalog.locations) {
    const warehouse = catalog.warehouses.find(entry => entry.id === location.warehouseId);
    const label = `${warehouse?.name || "Warehouse"} · ${location.code}`;
    if (location.locationType !== "OUTBOUND_SCAN") {
      addLabel("LOCATION", "Location · " + label, location.id);
    }
  }

  function updatePrompt() {
    mode.textContent = load ? "Outbound · " + load.location : inbound ? "Inbound" : "Ready";
    next.textContent = load ? "Scan a unit to stage it, or scan this load’s Finish QR after loading the truck."
      : inbound ? (unit ? "Scan the destination for " + unit + "." : "Scan the next unit.") : ready;
  }

  function send(action, payload) {
    return request("/api/inventory/scanner/" + action, "POST", payload);
  }

  async function processScan(code) {
    if (code === "NL:CANCEL" || code === "NL:INBOUND") {
      inbound = code === "NL:INBOUND";
      unit = "";
      load = null;
      return inbound ? "Inbound mode selected." : "Scan mode cleared.";
    }

    const named = outboundLoadLabel.exec(code);
    if (named) {
      if (!canShip) throw new Error("Shipping permission is required");
      const [, action, id, loadId] = named;
      const locationId = Number(id);
      if (!catalog.locations.some(location => location.id === locationId)) {
        throw new Error("This location is outside the writable warehouse scope");
      }
      if (action === "LOAD") return selectLoad(locationId, loadId);
      if (load?.locationId !== locationId || load.loadId !== loadId) {
        throw new Error("Scan the outbound QR for this load before finishing it");
      }
      return finishLoad(locationId, loadId);
    }

    const command = /^NL:(LOCATION|OUTBOUND|FINISH):([1-9]\d*)$/.exec(code);
    if (command) {
      const [, action, id] = command;
      const locationId = Number(id);
      if (!catalog.locations.some(location => location.id === locationId)) {
        throw new Error("This location is outside the writable warehouse scope");
      }
      if (action === "OUTBOUND") {
        if (!canShip) throw new Error("Shipping permission is required");
        return selectLoad(locationId);
      }
      if (action === "FINISH") {
        if (load?.locationId !== locationId || load.explicit) throw new Error("Scan the Finish QR for the selected load");
        return finishLoad(locationId, load.loadId);
      }
      if (!inbound || !unit) throw new Error("Scan Inbound, then a unit, before scanning its location");
      const moved = await send("putaway", {locationId, labelCode: unit});
      unit = "";
      return moved.message;
    }

    if (/^NL:/i.test(code)) throw new Error("Unrecognized Northline scanner label");
    if (load) {
      const staged = await send("stage", {locationId: load.locationId, loadId: load.loadId, labelCode: code});
      void refreshLoads();
      return staged.message;
    }
    if (!inbound) throw new Error("Scan a mode QR first");
    unit = code;
    return "Unit scanned.";
  }

  async function selectLoad(locationId, loadId) {
    const opened = await send("open", {locationId, loadId});
    load = {...opened, locationId, explicit: Boolean(loadId)};
    inbound = false;
    unit = "";
    return opened.message;
  }

  async function finishLoad(locationId, loadId) {
    const finished = await send("finish", {locationId, loadId});
    if (load?.loadId === loadId) load = null;
    void refreshLoads();
    onLoadsChanged();
    return finished.message;
  }

  const outbound = root.querySelector("[data-outbound]");
  const loadForm = root.querySelector("[data-new-load]");
  const stage = loadForm.querySelector("select");
  const status = root.querySelector("[data-load-status]");
  const list = root.querySelector("[data-loads]");
  let loadRequest = 0;

  async function refreshLoads() {
    if (outbound.hidden || !stage.value) return;
    const locationId = Number(stage.value);
    const sequence = ++loadRequest;
    try {
      const loads = await request("/api/inventory/scanner/loads?locationId=" + locationId);
      if (sequence !== loadRequest || !root.isConnected) return;
      list.replaceChildren();
      for (const entry of loads) {
        const row = document.createElement("li");
        row.append(document.createTextNode(`${entry.name} · ${entry.units} staged `));
        for (const [kind, text] of [["LOAD", "Print outbound QR"], ["DONE", "Print finish QR"]]) {
          const link = document.createElement("a");
          link.href = `/inventory/scanner-labels/${kind}?locationId=${locationId}&loadId=${entry.id}`;
          link.target = "_blank";
          link.rel = "noopener";
          link.textContent = text;
          row.append(link, document.createTextNode(" · "));
        }
        const finish = document.createElement("button");
        finish.className = "btn";
        finish.type = "button";
        finish.disabled = entry.units === 0;
        finish.textContent = "Mark shipped";
        finish.onclick = async () => {
          if (!window.confirm(`Mark all staged units in ${entry.name} as shipped?`)) return;
          finish.disabled = true;
          try {
            status.textContent = await finishLoad(locationId, entry.id);
            updatePrompt();
          } catch (error) {
            status.textContent = error.message;
            finish.disabled = false;
          }
        };
        row.append(finish);
        list.append(row);
      }
      if (!loads.length) {
        const empty = document.createElement("li");
        empty.textContent = "No open loads at this stage.";
        list.append(empty);
      }
    } catch (error) {
      if (sequence === loadRequest) status.textContent = error.message;
    }
  }

  if (canShip && !board) {
    for (const location of catalog.locations.filter(entry => entry.locationType === "OUTBOUND_SCAN")) {
      const warehouse = catalog.warehouses.find(entry => entry.id === location.warehouseId);
      stage.add(new Option(`${warehouse?.name || "Warehouse"} · ${location.code}`, location.id));
    }
    outbound.hidden = stage.options.length === 0;
    stage.onchange = () => {
      list.replaceChildren();
      status.textContent = "";
      void refreshLoads();
    };
    loadForm.onsubmit = async event => {
      event.preventDefault();
      const button = loadForm.querySelector("button");
      if (button.disabled) return;
      button.disabled = true;
      try {
        const entry = await send("loads", {locationId: Number(stage.value), name: loadForm.elements.namedItem("name").value});
        loadForm.elements.namedItem("name").value = "";
        status.textContent = entry.name + " created.";
        await refreshLoads();
      } catch (error) {
        status.textContent = error.message;
      } finally {
        button.disabled = false;
      }
    };
    void refreshLoads();
  }

  async function submitScan(code) {
    if (!code) return;
    if (busy) {
      input.value = "";
      acknowledge(false);
      return;
    }
    if (window.AudioContext) {
      try {
        audio ??= new AudioContext();
        if (audio.state === "suspended") void audio.resume().catch(() => {});
      } catch {
        // Visual scan feedback remains available when device audio is disabled.
      }
    }
    input.value = "";
    busy = true;
    result.classList.remove("negative");
    result.textContent = "Processing scan…";
    try {
      result.textContent = await processScan(code);
      updatePrompt();
      acknowledge(true);
    } catch (error) {
      acknowledge(false);
      result.classList.add("negative");
      result.textContent = error.message || "Scan failed. Scan again.";
    } finally {
      busy = false;
      if (root.isConnected) input.focus();
    }
  }

  root.querySelector("form.filters").onsubmit = event => {
    event.preventDefault();
    void submitScan(input.value.trim());
  };
  if (!board) root.querySelector("[data-back]").onclick = back;
  if (focusOnMount) input.focus({preventScroll: true});

  return {
    submitScan,
    focus: () => input.focus(),
    dispose() {
      if (audio) void audio.close().catch(() => {});
    }
  };
}
