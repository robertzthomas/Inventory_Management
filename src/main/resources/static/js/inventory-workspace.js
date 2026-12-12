function createInventoryWorkspace({getCatalog, getWarehouseScope, canWriteInScope, permissions, request, escapeHtml, labelUrl, edit, receive, scan, scanner, showCompanyScope, notify}) {
  const allowed = permission => permissions.includes(permission);
  const canMove = allowed("MOVE_INVENTORY");
  const canShip = allowed("SHIP_INVENTORY");
  const canAdjust = allowed("ADJUST_INVENTORY");
  const format = new Intl.NumberFormat(undefined, {maximumFractionDigits: 3});
  const filters = {locationId: "", itemId: "", status: "AVAILABLE", search: ""};
  let api;
  const sort = {key: "received", direction: "descending"};
  let unassignedWarehouse = "";

  function mount(root) {
    const warehouseId = getWarehouseScope();
    const canWrite = canWriteInScope();
    const showEdit = canWrite && canAdjust;
    if (!showEdit && sort.key === "actions") Object.assign(sort, {key: "received", direction: "descending"});
    root.innerHTML = `
      <div class="page-head inventory-heading">
        <div><h1>Inventory</h1></div><div class="head-actions">
        ${canWrite && allowed("RECEIVE_INVENTORY") ? '<button class="btn primary" data-receive>Receive inventory</button>' : ""}
        ${canWrite && (canMove || canShip) ? '<button class="btn" data-bulk aria-pressed="false">Bulk edit inventory</button>' : ""}
        ${canWrite && canMove ? '<button class="btn" data-scanner>Scanner mode</button>' : ""}
        <button class="btn" data-scan>Find by label</button></div>
      </div>
      <div class="inventory-view-switcher" role="group" aria-label="Inventory view">
        <button type="button" class="btn" data-units-view aria-pressed="true">Units</button>
        <button type="button" class="btn" data-locations-view aria-pressed="false">Locations</button>
      </div>
      <div class="inventory-view" data-units-panel>
      <section class="card inventory-scope" aria-label="Inventory filters">
        <div class="filters inventory-filters">
          <label>Location<select name="locationId"></select></label>
          <label>Product<select name="itemId"></select></label>
          <label>Status<select name="status"><option value="AVAILABLE">Available</option>
            <option value="STAGED">Staged</option><option value="SHIPPED">Shipped</option><option value="">All statuses</option></select></label>
          <label>Search inventory<input name="search" type="search" maxlength="150" placeholder="Unit ID, SKU, label or location"></label>
        </div>
        <div class="inventory-metrics" data-metrics></div>
      </section>
      <section class="card table-card">
        <div class="table-head"><div><h3>Inventory units</h3><p class="subtle" data-count role="status"></p></div>
          <div class="head-actions" data-bulk-actions hidden>
            <span data-selection role="status">0 selected</span><button class="btn" data-clear>Clear</button>
            <button class="btn primary" data-review>Review selection</button>
          </div>
        </div>
        <p class="negative" data-error role="alert"></p>
        <div class="table-wrap"><table aria-label="Inventory units"><thead><tr data-columns></tr></thead><tbody data-rows></tbody></table></div>
        <div class="table-foot inventory-pages"><button class="btn" data-prev>Previous</button><button class="btn" data-next>Next</button></div>
      </section>
      </div>
      <section class="inventory-view" aria-label="Inventory locations" data-locations-panel hidden>
        <div class="card-head"><h2>Locations</h2></div>
        <p class="subtle" data-location-status role="status"></p>
        <div class="inventory-location-grid" data-location-cards></div>
      </section>
      <dialog class="edit-dialog inventory-review" data-detail aria-labelledby="inventoryDetailTitle">
        <div class="modal-head"><h2 id="inventoryDetailTitle"></h2><button type="button" class="icon-btn" data-close aria-label="Close">×</button></div>
        <p data-description></p>
        <div class="head-actions" data-detail-actions></div>
        <form data-action-form hidden>
          <div class="filters inventory-filters">
            <label>Action<select name="action"></select></label>
            <label data-destination>Location<select name="destinationLocationId"></select></label>
            <label>Reference<input name="referenceNumber" maxlength="100"></label>
            <label>Notes<input name="notes" maxlength="500"></label>
          </div>
          <p class="subtle" data-action-hint></p>
          <p class="negative" role="alert" data-action-error></p>
          <button class="btn primary" data-apply type="submit"></button>
        </form>
      </dialog>`;

    const get = name => root.querySelector(`[data-${name}]`);
    const control = name => root.querySelector(`[name="${name}"]`);
    const catalog = getCatalog();
    let filterOptions = catalog;
    const selected = new Map();
    const dialog = get("detail");
    const form = get("action-form");
    let result = {rows: [], page: 0, totalPages: 0, total: 0, stock: {}};
    let page = 0;
    let bulk = false;
    let busy = false;
    let loading = false;
    let searchTimer;
    let generation = 0;
    let reviewUnits = [];
    let view = "units";
    let locationGeneration = 0;

    function options(field, choices, placeholder, label = item => item.name) {
      field.replaceChildren(new Option(placeholder, ""), ...choices.map(item => new Option(label(item), String(item.id))));
    }
    function locationOptions() {
      const locations = filterOptions.locations.filter(location => !warehouseId || String(location.warehouseId) === warehouseId);
      options(control("locationId"), [{id: 0, name: "Unassigned"}, ...locations], "All locations",
        item => [item.code, item.name].filter(Boolean).join(" — "));
      control("locationId").value = filters.locationId;
    }
    function populateFilters() {
      options(control("itemId"), filterOptions.items, "All products", item => `${item.sku} — ${item.name}`);
      control("itemId").value = filters.itemId;
      locationOptions();
    }
    populateFilters();
    request("/api/inventory/filters").then(options => {
      if (!root.isConnected) return;
      filterOptions = options;
      populateFilters();
    }).catch(() => {});

    for (const key of Object.keys(filters)) {
      const field = control(key);
      field.value = filters[key];
      field.addEventListener(key === "search" ? "input" : "change", () => {
        filters[key] = field.value;
        if (key === "locationId") unassignedWarehouse = "";
        selected.clear();
        page = 0;
        clearTimeout(searchTimer);
        if (key === "search") searchTimer = setTimeout(load, 200);
        else load();
      });
    }

    get("units-view").onclick = () => switchView("units");
    get("locations-view").onclick = () => switchView("locations");
    get("location-cards").onclick = event => {
      const button = event.target.closest("[data-open-location]");
      if (!button) return;
      unassignedWarehouse = button.dataset.openLocation === "0" ? button.dataset.warehouseId : "";
      Object.assign(filters, {locationId: button.dataset.openLocation,
        itemId: "", status: button.dataset.inventoryStatus, search: ""});
      for (const key of ["itemId", "status", "search"]) control(key).value = filters[key];
      populateFilters();
      selected.clear();
      page = 0;
      switchView("units");
      control("locationId").focus();
    };

    if (get("receive")) get("receive").onclick = () => {
      const location = catalog.locations.find(location => String(location.id) === filters.locationId);
      receive(warehouseId || String(location?.warehouseId ?? ""), filters.locationId);
    };
    if (get("scanner")) get("scanner").onclick = scanner;
    get("scan").onclick = event => scan(event.currentTarget);
    if (get("bulk")) get("bulk").onclick = () => {
      if (view === "locations") switchView("units");
      bulk = !bulk;
      selected.clear();
      get("bulk").setAttribute("aria-pressed", String(bulk));
      draw();
    };
    get("clear").onclick = () => { selected.clear(); draw(); };
    get("review").onclick = () => open([...selected.values()], true);
    get("prev").onclick = () => { if (page > 0) { page--; load(); } };
    get("next").onclick = () => { if (page + 1 < result.totalPages) { page++; load(); } };
    get("close").onclick = () => { if (!busy) dialog.close(); };
    dialog.addEventListener("cancel", event => { if (busy) event.preventDefault(); });
    form.elements.action.onchange = updateAction;
    form.onsubmit = submit;

    get("rows").onclick = event => {
      if (event.target.closest("[data-search-company]")) {
        showCompanyScope();
        return;
      }
      const button = event.target.closest("[data-open-unit], [data-edit-unit]");
      const id = button?.dataset.editUnit ?? button?.dataset.openUnit;
      const unit = result.rows.find(unit => String(unit.inventoryUnitId) === id);
      if (!unit || loading) return;
      if (button.dataset.editUnit && showEdit && canSelect(unit)) edit(unit.inventoryUnitId);
      else if (button.dataset.openUnit) open([unit], false);
    };
    root.addEventListener("change", event => {
      const target = event.target;
      if (loading) return;
      if (target.matches("[data-page-select]")) {
        for (const unit of result.rows.filter(canSelect)) {
          if (!target.checked) selected.delete(unit.inventoryUnitId);
          else if (selected.size < 100) selected.set(unit.inventoryUnitId, unit);
        }
        draw();
        get("page-select")?.focus();
      } else if (target.matches("[data-unit-select]")) {
        const unit = result.rows.find(row => String(row.inventoryUnitId) === target.value);
        if (!unit) return;
        if (!target.checked) selected.delete(unit.inventoryUnitId);
        else if (selected.size < 100) selected.set(unit.inventoryUnitId, unit);
        draw();
        get("rows").querySelector(`input[value="${target.value}"]`)?.focus();
      }
    });

    api = {
      load: () => { if (root.isConnected) return view === "locations" ? loadLocations() : load(); },
      search(value) {
        if (!root.isConnected) return;
        control("search").value = value;
        if (view === "locations") switchView("units");
        control("search").dispatchEvent(new Event("input"));
      },
      open(unit) { if (root.isConnected) open([unit], false); }
    };
    load();

    function switchView(next) {
      if (view === next) return;
      view = next;
      const locations = view === "locations";
      get("units-view").setAttribute("aria-pressed", String(!locations));
      get("locations-view").setAttribute("aria-pressed", String(locations));
      get("units-panel").hidden = locations;
      get("locations-panel").hidden = !locations;
      if (locations) {
        loadLocations();
      } else {
        load();
      }
    }

    async function loadLocations() {
      const seq = ++locationGeneration;
      const cards = get("location-cards");
      const status = get("location-status");
      status.textContent = "Loading location inventory…";
      try {
        const query = warehouseId ? "?" + new URLSearchParams({warehouseId}) : "";
        const rows = await request("/api/inventory/locations/stock" + query);
        if (seq !== locationGeneration || view !== "locations" || !root.isConnected) return;
        const counts = new Map(rows.map(row => [`${row.warehouseId}/${row.locationId ?? 0}`, row]));
        const choices = [...catalog.locations];
        for (const row of rows) {
          if (row.locationId === null && row.available) {
            choices.push({id: 0, warehouseId: row.warehouseId, name: "Unassigned"});
          }
        }
        const scoped = choices.filter(location =>
          !warehouseId || String(location.warehouseId) === warehouseId);
        cards.innerHTML = scoped.map(location => {
          const count = counts.get(`${location.warehouseId}/${location.id}`);
          const warehouse = filterOptions.warehouses.find(option => option.id === location.warehouseId);
          return `<article class="card inventory-location-card">
            <div><p class="subtle">${escapeHtml(warehouse?.name || "Warehouse")}</p>
            <h3>${escapeHtml([location.code, location.name].filter(Boolean).join(" — "))}</h3></div>
            <div class="inventory-location-metrics">
              <span><strong>${format.format(count?.available || 0)}</strong> available</span>
              <span><strong>${format.format(count?.availableWeight || 0)} lb</strong></span>
            </div>
            <button class="btn" type="button" data-open-location="${escapeHtml(location.id)}"
              data-warehouse-id="${escapeHtml(location.warehouseId)}"
              data-inventory-status="${location.locationType === "OUTBOUND_SCAN" ? "STAGED" : "AVAILABLE"}"
              aria-label="View units at ${escapeHtml(location.name)}">View units</button></article>`;
        }).join("");
        status.textContent = scoped.length ? "" : "No locations are available for this warehouse.";
      } catch (error) {
        if (seq === locationGeneration && view === "locations") {
          cards.replaceChildren();
          status.textContent = error.message;
        }
      }
    }

    async function load() {
      const seq = ++generation;
      loading = true;
      get("review").disabled = true;
      get("rows").inert = true;
      get("error").textContent = "";
      get("count").textContent = "Loading inventory…";
      get("prev").disabled = true;
      get("next").disabled = true;
      const params = new URLSearchParams({page: String(page), sortBy: sort.key,
        direction: sort.direction === "ascending" ? "ASC" : "DESC"});
      const unitsWarehouse = warehouseId || unassignedWarehouse;
      if (unitsWarehouse) params.set("warehouseId", unitsWarehouse);
      for (const [name, value] of Object.entries(filters)) if (value.trim()) params.set(name, value.trim());
      try {
        const next = await request("/api/inventory/units?" + params);
        if (seq !== generation || !root.isConnected) return;
        if (page > 0 && page >= next.totalPages) {
          page = Math.max(0, next.totalPages - 1);
          return load();
        }
        result = next;
        draw();
      } catch (error) {
        if (seq !== generation || !root.isConnected) return;
        get("error").textContent = error.message;
        get("count").textContent = "Inventory could not be refreshed.";
      } finally {
        if (seq === generation) {
          loading = false;
          get("rows").inert = false;
          get("review").disabled = !selected.size;
        }
      }
    }

    function available(unit) {
      return unit.status === "In warehouse";
    }

    function writable(unit) {
      const home = getCatalog().homeWarehouseId;
      return canWrite && unit.warehouseId === home;
    }

    function canSelect(unit) {
      return available(unit) && writable(unit);
    }

    function draw() {
      const {rows, total, totalPages, stock} = result;
      const {available: availableCount = 0, availableWeight = 0, availableProducts = 0} = stock;
      get("metrics").innerHTML = filters.status === "STAGED" || filters.status === "SHIPPED" ? "" :
        `<span><strong>${format.format(availableCount)}</strong> available</span>
        <span><strong>${format.format(availableWeight)} lb</strong> available</span>
        <span><strong>${format.format(availableProducts)}</strong> available products</span>`;
      get("count").textContent = `${format.format(total)} matching units · Page ${page + 1} of ${Math.max(1, totalPages)}`;
      get("prev").disabled = page === 0;
      get("next").disabled = page + 1 >= totalPages;
      get("bulk-actions").hidden = !bulk;
      get("selection").textContent = `${selected.size} selected${selected.size === 100 ? " · Batch limit reached" : ""}`;
      get("review").disabled = !selected.size;
      get("clear").disabled = !selected.size;
      const possible = rows.filter(canSelect);
      const headings = (bulk ? '<th data-no-sort><input type="checkbox" data-page-select aria-label="Select available units on this page"></th>' : "")
        + `<th data-sort-key="pallet">Unit ID</th><th data-sort-key="product">Product</th>
          <th data-sort-key="location">Warehouse / location</th><th data-sort-key="weight">Weight (lb)</th>
          <th data-sort-key="status">Status</th><th data-sort-key="received">Received</th>
          ${showEdit ? '<th data-sort-key="actions">Actions</th>' : ""}`;
      const columns = get("columns");
      // Keep the header buttons in place while paging and sorting.
      if (columns.dataset.layout !== String(bulk)) {
        columns.innerHTML = headings;
        columns.dataset.layout = String(bulk);
      }
      sortableTable(columns.closest("table"), sort, () => {
        page = 0;
        load();
      });
      if (bulk) {
        const selector = get("page-select");
        const count = possible.filter(unit => selected.has(unit.inventoryUnitId)).length;
        selector.disabled = !possible.length;
        selector.checked = count > 0 && count === possible.length;
        selector.indeterminate = count > 0 && count !== possible.length;
      }
      get("rows").innerHTML = rows.map(unit => {
        const id = escapeHtml(unit.inventoryUnitId);
        const picked = selected.has(unit.inventoryUnitId);
        return `<tr>${bulk ? `<td>${canSelect(unit) ? `<input type="checkbox" data-unit-select value="${id}"
          aria-label="Select ${escapeHtml(unit.id)}" ${picked ? "checked" : selected.size === 100 ? "disabled" : ""}>` : "—"}</td>` : ""}
          <td><button type="button" class="btn inventory-unit-link" data-open-unit="${id}">${escapeHtml(unit.id)}</button></td>
          <td>${escapeHtml(unit.product)}<br><small class="subtle">${escapeHtml(unit.sku)}</small></td>
          <td>${escapeHtml(unit.warehouse)}<br><small class="subtle">${escapeHtml(unit.position || unit.section)}</small></td>
          <td>${format.format(unit.weight)}</td><td>${escapeHtml(available(unit) ? "Available" : unit.status)}</td><td>${escapeHtml(unit.date)}</td>
          ${showEdit ? `<td>${canSelect(unit) ? `<button class="btn" type="button" data-edit-unit="${id}"
            aria-label="Edit ${escapeHtml(unit.id)}">Edit</button>` : "—"}</td>` : ""}</tr>`;
      }).join("") || `<tr><td colspan="${6 + Number(bulk) + Number(showEdit)}" class="empty">
        ${warehouseId && filters.search.trim()
          ? 'No units match this search in the selected warehouse. <button type="button" class="btn" data-search-company>Search company-wide</button>'
          : 'No units match these filters.'}</td></tr>`;
    }

    function open(units, batch) {
      reviewUnits = units;
      const unit = units[0];
      const ready = units.every(canSelect);
      dialog.querySelector("h2").textContent = batch ? `Review ${units.length} selected units` : unit.id;
      get("description").textContent = batch
        ? units.map(unit => unit.id).join(", ")
        : `${unit.product} · ${unit.warehouse} · ${unit.position || unit.section} · ${format.format(unit.weight)} lb · ${unit.status}${writable(unit) ? "" : " · Read only"}`;
      const actions = get("detail-actions");
      actions.replaceChildren();
      form.reset();
      get("action-error").textContent = "";
      form.hidden = !batch;
      const actionsList = form.elements.action;
      actionsList.replaceChildren();
      if (ready && canMove) actionsList.add(new Option("Move", "MOVE"));
      if (ready && canShip) actionsList.add(new Option("Ship", "SHIP"));
      if (!batch) {
        function button(label, handler) {
          const element = document.createElement("button");
          element.className = "btn";
          element.type = "button";
          element.textContent = label;
          element.onclick = handler;
          actions.append(element);
        }
        for (const action of actionsList.options) {
          button(action.textContent, () => {
            actionsList.value = action.value;
            form.hidden = false;
            updateAction();
            get("apply").focus();
          });
        }
        const print = document.createElement("a");
        print.className = "btn";
        print.href = labelUrl(unit.inventoryUnitId);
        print.target = "_blank";
        print.rel = "noopener";
        print.textContent = "Print label";
        actions.append(print);
      }
      updateAction();
      dialog.showModal();
    }

    function updateAction() {
      const moving = form.elements.action.value === "MOVE";
      const sameWarehouse = new Set(reviewUnits.map(unit => unit.warehouseId)).size === 1;
      const currentLocations = new Set(reviewUnits.map(unit => unit.locationId));
      const destinations = sameWarehouse ? catalog.locations.filter(location => location.locationType !== "OUTBOUND_SCAN" &&
        location.warehouseId === reviewUnits[0].warehouseId && !currentLocations.has(location.id)) : [];
      get("destination").hidden = !moving;
      form.elements.destinationLocationId.required = moving;
      options(form.elements.destinationLocationId, destinations, sameWarehouse
        ? "Choose location" : "Select units from one warehouse");
      get("apply").textContent = `Confirm ${moving ? "move" : "shipment"}`;
      get("apply").disabled = !form.elements.action.value || (moving && !destinations.length);
      get("action-hint").textContent = moving ? "" : "Shipping removes these units from inventory.";
    }

    async function submit(event) {
      event.preventDefault();
      if (busy || !form.reportValidity()) return;
      const action = form.elements.action.value;
      const payload = Object.fromEntries(new FormData(form));
      delete payload.action;
      const moving = action === "MOVE";
      payload.destinationLocationId = moving ? Number(payload.destinationLocationId) : null;
      const count = reviewUnits.length;
      busy = true;
      get("apply").disabled = true;
      get("action-error").textContent = "";
      try {
        if (count === 1) {
          if (!moving) delete payload.destinationLocationId;
          await request(moving ? "/api/inventory/move" : "/api/inventory/ship", "POST",
            {...payload, inventoryUnitId: reviewUnits[0].inventoryUnitId});
        } else {
          await request("/api/inventory/bulk", "POST", {...payload, action,
            inventoryUnitIds: reviewUnits.map(unit => unit.inventoryUnitId)});
        }
        selected.clear();
        dialog.close();
        notify(`${count} ${count === 1 ? "unit" : "units"} ${moving ? "moved" : "shipped"}.`);
        load();
      } catch (error) {
        get("action-error").textContent = error.message;
      } finally {
        busy = false;
        get("apply").disabled = false;
      }
    }
  }

  return {
    mount,
    refresh: () => api?.load(),
    open: unit => api?.open(unit),
    setSearch(value) {
      filters.search = value;
      api?.search(value);
    },
    setStatus(status) { filters.status = status; },
    setWarehouseScope() {
      filters.locationId = "";
      unassignedWarehouse = "";
    },
    showUnassigned() {
      unassignedWarehouse = "";
      Object.assign(filters, {locationId: "0", itemId: "", status: "AVAILABLE", search: ""});
    }
  };
}
