function mountConnect(root, {catalog, stationCatalog, warehouseId, canShip, request, setup, manageLoads, focusOnMount}) {
  const canOperate = stationCatalog.warehouses.length > 0;
  root.innerHTML = `
    <div class="page-head">
      <div><h1>Connect</h1><p>Scan a QR directly from this screen or open it to print a label.</p></div>
      <div class="head-actions">
        <button type="button" class="btn" data-setup>Scanner setup guide</button>
        ${canShip && canOperate ? '<button type="button" class="btn" data-manage-loads>Manage outbound loads</button>' : ""}
      </div>
    </div>
    <div data-station></div>
    <section class="card connect-section" ${canOperate ? "" : "hidden"}>
      <h2>Scanner commands</h2><div class="connect-grid" data-commands></div>
    </section>
    <section class="card connect-section">
      <div class="card-head"><h2>Location labels</h2></div>
      <div class="connect-grid" data-locations></div>
    </section>
    <section class="card connect-section" data-outbound hidden>
      <div class="card-head"><h2>Outbound loads</h2>
        <button type="button" class="btn" data-refresh>Refresh loads</button></div>
      <p role="status" data-load-status></p>
      <div data-loads></div>
    </section>
    <section class="card connect-section">
      <h2>Inventory unit labels</h2>
      <form class="filters" data-search>
        <label class="field">Unit ID, label, product, or SKU
          <input type="search" maxlength="150" required>
        </label>
        <button class="btn" type="submit">Find labels</button>
      </form>
      <p role="status" data-search-status></p>
      <div class="connect-grid" data-units></div>
    </section>`;

  const get = name => root.querySelector(`[data-${name}]`);
  const loadStatus = get("load-status");
  const searchStatus = get("search-status");
  let loadRequest = 0;
  let searchRequest = 0;

  get("setup").onclick = setup;
  get("outbound").hidden = !canShip;
  if (canShip) {
    if (canOperate) get("manage-loads").onclick = manageLoads;
    get("refresh").onclick = () => {
      if (focusOnMount) station?.focus();
      void showLoads();
    };
  }

  function qrCard(title, printPath, imagePath, priority = false) {
    const link = document.createElement("a");
    link.className = "connect-qr";
    link.href = printPath;
    link.target = "_blank";
    link.rel = "noopener";
    link.setAttribute("aria-label", "Open printable QR for " + title);

    const image = document.createElement("img");
    image.src = imagePath;
    image.alt = "";
    image.width = 144;
    image.height = 144;
    image.loading = priority ? "eager" : "lazy";

    const name = document.createElement("strong");
    name.textContent = title;
    link.append(image, name);
    return link;
  }

  function scannerCard(title, kind, params = {}, priority = false) {
    const query = new URLSearchParams(params).toString();
    const base = "/inventory/scanner-labels/" + kind;
    const suffix = query ? "?" + query : "";
    return qrCard(title, base + suffix, base + "/image" + suffix, priority);
  }

  get("commands").append(
    scannerCard("Inbound · Put away inventory", "INBOUND", {}, true),
    scannerCard("Cancel scan mode", "CANCEL", {}, true)
  );

  function showLocations() {
    const grid = get("locations");
    const locations = catalog.locations.filter(location => location.locationType !== "OUTBOUND_SCAN");
    grid.replaceChildren(...locations.map(location => {
      const name = location.code === location.name ? location.code : `${location.code} · ${location.name}`;
      const warehouse = catalog.warehouses.find(option => option.id === location.warehouseId);
      return scannerCard(warehouseId ? name : `${warehouse.name} · ${name}`,
        "LOCATION", {locationId: location.id});
    }));
    if (!locations.length) grid.textContent = "No active location labels in this scope.";
  }

  async function showLoads() {
    if (!canShip) return;
    const attempt = ++loadRequest;
    const results = get("loads");
    const stages = catalog.locations.filter(location => location.locationType === "OUTBOUND_SCAN");
    loadStatus.textContent = "Loading open loads…";
    try {
      const groups = await Promise.all(stages.map(async stage => ({
        stage, loads: await request("/api/inventory/scanner/loads?" + new URLSearchParams({locationId: stage.id}))
      })));
      if (attempt !== loadRequest || !root.isConnected) return;
      results.replaceChildren();
      for (const {stage, loads} of groups) {
        for (const load of loads) {
          const section = document.createElement("section");
          const name = document.createElement("h3");
          name.textContent = load.name;
          const detail = document.createElement("p");
          detail.className = "subtle";
          const warehouse = catalog.warehouses.find(option => option.id === stage.warehouseId);
          detail.textContent = `${warehouse.name} · ${stage.code} · ${load.units} staged`;
          const grid = document.createElement("div");
          grid.className = "connect-grid";
          const params = {locationId: stage.id, loadId: load.id};
          grid.append(scannerCard("Outbound · " + load.name, "LOAD", params),
            scannerCard("Finish · " + load.name, "DONE", params));
          section.append(name, detail, grid);
          results.append(section);
        }
      }
      loadStatus.textContent = results.childElementCount ? ""
        : stages.length ? "No open loads. Create a load under Manage outbound loads." : "This warehouse has no outbound stage.";
    } catch (error) {
      if (attempt === loadRequest && root.isConnected) loadStatus.textContent = error.message;
    }
  }

  const search = get("search");
  search.onsubmit = async event => {
    event.preventDefault();
    const value = search.querySelector("input").value.trim();
    if (!value) return;
    const attempt = ++searchRequest;
    const results = get("units");
    searchStatus.textContent = "Looking for matching units…";
    results.replaceChildren();
    if (focusOnMount) station?.focus();
    try {
      const params = new URLSearchParams({status: "ON_HAND", search: value, size: "12"});
      if (warehouseId) params.set("warehouseId", warehouseId);
      const page = await request("/api/inventory/units?" + params);
      if (attempt !== searchRequest || !root.isConnected) return;
      for (const unit of page.rows) {
        const base = "/inventory/labels/" + unit.inventoryUnitId;
        results.append(qrCard(`${unit.id} · ${unit.product}`, base, base + "/image"));
      }
      searchStatus.textContent = page.total > page.rows.length
        ? `Showing ${page.rows.length} of ${page.total}. Search by unit ID to narrow results.`
        : page.total ? "" : "No units match this search.";
    } catch (error) {
      if (attempt === searchRequest && root.isConnected) searchStatus.textContent = error.message;
    }
  };

  showLocations();
  void showLoads();
  const station = canOperate ? mountScannerWorkflow(get("station"), {
    catalog: stationCatalog, canShip, request, board: true, onLoadsChanged: showLoads, focusOnMount
  }) : null;
  return station;
}
