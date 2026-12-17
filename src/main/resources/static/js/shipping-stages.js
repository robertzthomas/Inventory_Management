function mountStages({request, url, lanes, escape, number, shipped}) {
  const grid = document.getElementById("stageGrid");
  const dialog = document.getElementById("stageDialog");
  const create = document.getElementById("stageLoad");
  const find = selector => dialog.querySelector(selector);
  const post = (action, body) => request("/api/inventory/scanner/" + action, "POST", body);
  const title = stage => /^\d+$/.test(stage.name) ? "Staging area #" + stage.name : stage.name || "Legacy load";
  const total = (stage, key) => number(stage.pallets.reduce((sum, p) => sum + Number(p[key]), 0));
  const count = stage => stage.pallets.length + (stage.pallets.length === 1 ? " pallet" : " pallets");
  const summary = stage => `${count(stage)} · ${total(stage, "gross")} lb gross · ${total(stage, "net")} lb net`;
  let generation = 0;

  async function refresh() {
    const version = ++generation;
    try {
      const stages = await request(url);
      if (!grid.isConnected || version !== generation) return;
      const expanded = new Set([...grid.querySelectorAll("details[open]")].map(d => d.dataset.id));
      grid.replaceChildren();
      if (!stages.length) grid.textContent = "No loads are staged.";
      for (const stage of stages.sort((a, b) => title(a).localeCompare(title(b), undefined, {numeric: true}))) {
        const card = document.createElement("article");
        card.className = "card inventory-location-card";
        const writable = create && lanes.some(l => l.id === stage.locationId);
        card.innerHTML = `<h3>${escape(title(stage))}</h3>
          <p>${escape(stage.warehouse)} · ${escape(stage.location)}</p>
          <div class="inventory-location-metrics">
            <b>${count(stage)}</b><span>Gross <b>${total(stage,"gross")} lb</b></span>
            <span>Net <b>${total(stage,"net")} lb</b></span>
          </div>
          ${stage.pallets.length ? `<details data-id="${escape(stage.id)}" ${expanded.has(stage.id) ? "open" : ""}>
            <summary>View pallets</summary>
            <table><thead><tr><th>Pallet</th><th>Product</th><th>Gross (lb)</th><th>Net (lb)</th></tr></thead>
            <tbody>${stage.pallets.map(p => `<tr><td>${escape(p.number)}</td><td>${escape(p.product)}</td>
              <td>${number(p.gross)}</td><td>${number(p.net)}</td></tr>`).join("")}</tbody></table>
          </details>` : "<p>Ready for the first scan.</p>"}
          ${writable ? '<div class="inventory-row-actions"><button class="btn primary" data-add>Add pallets</button>'
            + (stage.pallets.length ? '<button class="btn" data-ship>Ship load</button>' : '') + '<button class="btn" data-cancel>Cancel stage</button></div>' : ''}`;
        if (writable) {
          card.querySelector("[data-add]").onclick = () => addPallets(stage);
          async function closeStage(action) {
            const cancel = action === "cancel";
            const question = cancel
              ? `Cancel ${title(stage)} at ${stage.location}?\n${summary(stage)}\nAll pallets will return to their original inventory locations and become available again.`
              : `Ship all pallets in ${title(stage)} at ${stage.location}?\n${summary(stage)}\nThis removes the load from inventory.`;
            if (stage.pallets.length && !window.confirm(question)) return;
            card.querySelectorAll("button").forEach(button => button.disabled = true);
            try {
              await post(action, {locationId: stage.locationId, loadId: stage.id, expectedCount: stage.pallets.length});
              if (!grid.isConnected) return;
              if (cancel) await refresh();
              else shipped();
            } catch (error) {
              alert(error.message);
              refresh();
            }
          }
          card.querySelector("[data-cancel]").onclick = () => closeStage("cancel");
          const ship = card.querySelector("[data-ship]");
          if (ship) ship.onclick = () => closeStage("finish");
        }
        grid.append(card);
      }
      return stages;
    } catch (error) {
      if (version === generation) grid.textContent = error.message;
    }
  }

  function show(heading, content) {
    dialog.innerHTML = `<div class="card-head"><h3 id="stageTitle">${escape(heading)}</h3>
      <button type="button" class="btn" data-close>Done</button></div>
      ${content}<p role="status"></p><div role="alert"></div>`;
    find("[data-close]").onclick = () => dialog.close();
    dialog.oncancel = event => { if (find("[data-close]").disabled) event.preventDefault(); };
    if (!dialog.open) dialog.showModal();
  }

  async function createStage(locationId) {
    if (create.disabled) return;
    create.disabled = true;
    if (dialog.open) find("[data-close]").disabled = find("form button").disabled = true;
    try {
      const stage = await post("loads", {locationId});
      if (!grid.isConnected) return;
      addPallets({...stage, pallets: []});
      refresh();
    } catch (error) {
      if (!grid.isConnected) return;
      show("Could not add stage", "");
      find("[role=alert]").textContent = error.message;
    } finally {
      create.disabled = false;
    }
  }

  if (create) create.onclick = () => {
    if (!lanes.length) {
      show("Add stage", "<p>Set up an outbound staging location in Catalog first. One location can hold multiple numbered stages.</p>");
      return;
    }
    if (lanes.length === 1) return createStage(lanes[0].id);
    show("Add stage", `<form>
      <label class="field">Outbound location<select>${lanes.map(l =>
        `<option value="${l.id}">${escape(l.code)} · ${escape(l.name)}</option>`).join("")}</select></label>
      <button class="btn primary">Add stage</button></form>`);
    find("form").onsubmit = event => {
      event.preventDefault();
      createStage(Number(find("select").value));
    };
  };

  function addPallets(stage) {
    const target = {locationId: stage.locationId, loadId: stage.id};
    const lane = lanes.find(l => l.id === stage.locationId);
    show(title(stage), `<p>${escape(lane.code)} · <span data-summary>${summary(stage)}</span></p>
      <form data-scan><label class="field">Scan pallet label<input autocomplete="off" autofocus></label>
        <button class="btn primary">Add pallet</button></form>
      <details><summary>Add from inventory</summary>
        <form data-search><label class="field">Find available inventory<input type="search" placeholder="Pallet or product"></label>
          <button class="btn">Search</button></form>
        <div data-results></div><div class="inventory-row-actions">
          <button class="btn" data-prev>Previous</button><button class="btn" data-next>Next</button></div>
      </details>`);
    const input = find("[data-scan] input");
    const results = find("[data-results]");
    const status = find("[role=status]");
    const errors = find("[role=alert]");
    input.focus();
    let queue = Promise.resolve(), pending = 0, page = 0, searchVersion = 0;
    function enqueue(action, payload, label) {
      pending++;
      find("[data-close]").disabled = true;
      queue = queue.then(async () => {
        try {
          const result = await post(action, {...target, ...payload});
          status.textContent = result.message;
        } catch (error) {
          const line = document.createElement("p");
          line.textContent = label + " · " + error.message;
          errors.prepend(line);
        } finally {
          if (--pending === 0) {
            find("[data-close]").disabled = false;
            if (find("details").open) search();
            const stages = await refresh();
            const updated = stages?.find(s => s.id === stage.id);
            if (updated && input.isConnected) find("[data-summary]").textContent = summary(updated);
          }
        }
      });
    }
    find("[data-scan]").onsubmit = event => {
      event.preventDefault();
      const labelCode = input.value.trim();
      input.value = "";
      input.focus();
      if (labelCode) enqueue("stage", {labelCode}, labelCode);
    };
    async function search() {
      if (!results.isConnected) return;
      const version = ++searchVersion;
      const params = new URLSearchParams({warehouseId: lane.warehouseId, status: "AVAILABLE",
        search: find("[data-search] input").value.trim(), page, size: 20});
      results.textContent = "Loading…";
      find("[data-prev]").disabled = find("[data-next]").disabled = true;
      try {
        const data = await request("/api/inventory/units?" + params);
        if (!results.isConnected || version !== searchVersion) return;
        if (!data.rows.length && page) { page--; return search(); }
        results.textContent = data.rows.length ? "" : "No available pallets found.";
        for (const unit of data.rows) {
          const button = document.createElement("button");
          button.className = "btn";
          button.textContent = `+ ${unit.id} · ${unit.product} · ${unit.position} · ${number(unit.weight)} lb net`;
          button.onclick = () => {
            button.disabled = true;
            enqueue("stage-unit", {unitId: unit.inventoryUnitId}, unit.id);
          };
          results.append(button);
        }
        find("[data-prev]").disabled = !page;
        find("[data-next]").disabled = page + 1 >= data.totalPages;
      } catch (error) {
        results.textContent = error.message;
      }
    }
    find("details").ontoggle = event => {
      if (event.target.open) search();
      else input.focus();
    };
    find("[data-search]").onsubmit = event => { event.preventDefault(); page = 0; search(); };
    find("[data-prev]").onclick = () => { page--; search(); };
    find("[data-next]").onclick = () => { page++; search(); };
  }
  document.getElementById("refreshStages").onclick = refresh;
  refresh();
}
