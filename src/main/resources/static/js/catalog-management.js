function createCatalogManagement({ permissions, getCatalog, getWarehouseScope, canWriteInScope, refreshCatalog, notify }) {
  const catalogs = {
    items: {
      label: "Products", singular: "product", permission: "MANAGE_ITEMS",
      fields: [
        ["sku", "SKU", 100, true], ["name", "Name", 150, true],
        ["unitOfMeasure", "Unit of measure", 30, true, "LB"],
        ["description", "Description", 500]
      ],
      columns: [["sku", "SKU"], ["name", "Name"], ["unitOfMeasure", "Unit of measure"]]
    },
    "packaging-types": {
      label: "Packaging types", singular: "packaging type", permission: "MANAGE_PACKAGING_TYPES",
      fields: [["name", "Name", 100, true], ["description", "Description", 255]],
      columns: [["name", "Name"], ["description", "Description"]]
    },
    warehouses: {
      label: "Warehouses", singular: "warehouse", permission: "MANAGE_WAREHOUSES",
      fields: [
        ["code", "Code", 50, true], ["name", "Name", 100, true],
        ["addressLine1", "Address line 1", 255], ["addressLine2", "Address line 2", 255],
        ["city", "City", 100], ["state", "State or province", 100],
        ["postalCode", "Postal code", 20], ["country", "Country", 100, false, "USA"],
        ["timeZone", "Timezone (e.g. America/Chicago)", 64, true, "UTC"]
      ],
      columns: [["code", "Code"], ["name", "Name"], ["city", "City"], ["country", "Country"]]
    },
    locations: {
      label: "Locations", singular: "location", permission: "MANAGE_LOCATIONS",
      fields: [
        ["code", "Code", 50, true], ["name", "Name", 100, true],
        ["locationType", "Location type", 30, false, "STORAGE"]
      ],
      columns: [["code", "Code"], ["name", "Name"], ["warehouseName", "Warehouse"],
        ["parentLocationId", "Parent"], ["locationType", "Location type"]]
    }
  };

  const allowed = Object.keys(catalogs).filter(key => permissions.includes(catalogs[key].permission));
  let selected = allowed[0];
  const filters = new Map();
  const escape = value => String(value ?? "").replace(/[&<>"']/g, character => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
  })[character]);

  async function request(path, method = "GET", body) {
    const headers = { Accept: "application/json" };
    if (method !== "GET") {
      if (!canWriteInScope()) throw new Error("Select your home warehouse to make changes.");
      headers["X-Warehouse-Scope"] = getWarehouseScope();
      const token = document.querySelector('meta[name="_csrf"]')?.content;
      const header = document.querySelector('meta[name="_csrf_header"]')?.content;
      if (!token || !header) throw new Error("Reload the dashboard before making changes.");
      headers[header] = token;
    }
    if (body !== undefined) headers["Content-Type"] = "application/json";

    const response = await fetch(path, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body), cache: "no-store"
    });
    if (response.redirected || response.status === 401) {
      throw new Error("Your session has expired. Reload the dashboard to sign in.");
    }
    if (response.status === 204) return;
    const result = await response.json().catch(() => null);
    if (!response.ok) {
      const details = Object.values(result?.errors || {});
      throw new Error([result?.message || `Request failed (${response.status}).`, ...details].join("\n"));
    }
    if (result === null) throw new Error("The server returned an unreadable response.");
    return result;
  }

  function mount(root, section) {
    if (!selected) return;
    root.innerHTML = `
      <div class="page-head"><div><h1>Catalog</h1></div></div>
      <nav class="catalog-toolbar" aria-label="Catalog sections">
        ${allowed.map(key => `<button class="btn" type="button" data-catalog="${key}">
          ${catalogs[key].label}</button>`).join("")}
      </nav>
      <section data-catalog-panel></section>`;

    for (const tab of root.querySelectorAll("[data-catalog]")) {
      tab.addEventListener("click", () => openSection(tab.dataset.catalog));
    }
    openSection(allowed.includes(section) ? section : selected);

    function openSection(key) {
      selected = key;
      for (const tab of root.querySelectorAll("[data-catalog]")) {
        const active = tab.dataset.catalog === key;
        tab.classList.toggle("primary", active);
        tab.setAttribute("aria-pressed", String(active));
      }
      const panel = document.createElement("section");
      panel.dataset.catalogPanel = "";
      root.querySelector("[data-catalog-panel]").replaceWith(panel);
      showSection(panel, key);
    }
  }

  function showSection(panel, key) {
    const config = catalogs[key];
    const endpoint = "/api/" + key;
    const isLocation = key === "locations";
    const recordWarehouse = record => isLocation ? record.warehouseId : key === "warehouses" ? record.id : null;
    const writable = canWriteInScope();
    const inScope = id => !getWarehouseScope() || String(id) === getWarehouseScope();
    let records = [];
    const sort = {};
    let ready = false;
    let busy = false;

    panel.innerHTML = `
      <div class="catalog-toolbar">
        <h2 style="margin-right:auto">${config.label}</h2>
        <div class="filters"><select aria-label="Status">
          <option value="all">All statuses</option><option value="active">Active</option>
          <option value="inactive">Inactive</option>
        </select></div>
        <button type="button" class="btn" data-refresh>Refresh</button>
        <button type="button" class="btn primary" data-new disabled>Add ${config.singular}</button>
      </div>
      <p class="negative catalog-error" role="alert" hidden></p>
      <div data-editor hidden></div>
      <div class="card" data-records aria-live="polite"></div>`;

    const status = panel.querySelector("select");
    const alert = panel.querySelector('[role="alert"]');
    const editor = panel.querySelector("[data-editor]");
    const list = panel.querySelector("[data-records]");
    const add = panel.querySelector("[data-new]");
    const refresh = panel.querySelector("[data-refresh]");
    add.hidden = !writable || (isLocation && !getCatalog().warehouses.some(warehouse => inScope(warehouse.id)));

    status.value = filters.get(key) || "all";
    status.addEventListener("change", () => {
      filters.set(key, status.value);
      renderRows();
    });
    add.addEventListener("click", () => openEditor());
    refresh.addEventListener("click", load);
    list.addEventListener("click", handleRowAction);
    load();

    function showError(message = "") {
      alert.textContent = message;
      alert.hidden = !message;
    }

    function setBusy(value) {
      busy = value;
      refresh.disabled = value;
      status.disabled = value;
      add.disabled = value || !ready;
      for (const control of panel.querySelectorAll("[data-records] button, [data-editor] fieldset")) {
        control.disabled = value;
      }
      for (const tab of panel.parentElement?.querySelectorAll("[data-catalog]") || []) {
        tab.disabled = value;
      }
    }

    async function load() {
      if (busy) return;
      showError();
      setBusy(true);
      if (!ready) list.textContent = "Loading…";
      try {
        const warehouseId = getWarehouseScope();
        const query = warehouseId && (isLocation || key === "warehouses")
          ? "?" + new URLSearchParams({warehouseId}) : "";
        records = await request(endpoint + query);
        ready = true;
        renderRows();
      } catch (error) {
        if (!ready) list.textContent = "";
        showError(error.message);
      } finally {
        setBusy(false);
      }
    }

    function renderRows() {
      if (!ready) return;
      const visible = records.filter(record =>
        (recordWarehouse(record) == null || inScope(recordWarehouse(record))) &&
        (status.value === "all" || record.active === (status.value === "active")));
      if (!visible.length) {
        list.textContent = "No records match this filter.";
        return;
      }
      const byId = new Map(records.map(record => [record.id, record]));
      const home = getCatalog().homeWarehouseId;
      const rows = visible.map(record => {
        const warehouseId = recordWarehouse(record);
        const readOnly = !writable || (warehouseId != null && warehouseId !== home);
        const cells = config.columns.map(([field]) => {
          const value = field === "parentLocationId"
            ? byId.get(record.parentLocationId)?.code : record[field];
          return `<td>${escape(value || "—")}</td>`;
        }).join("");
        return `<tr>${cells}<td>${record.active ? "Active" : "Inactive"}</td>
          <td>${readOnly ? "Read only" : `<div class="catalog-toolbar" style="margin-bottom:0">
            <button type="button" class="btn" data-edit="${escape(record.id)}">Edit</button>
            <button type="button" class="btn" data-toggle="${escape(record.id)}">
              ${record.active ? "Deactivate" : "Activate"}
            </button>
          </div>`}</td></tr>`;
      }).join("");
      list.innerHTML = `<div class="table-wrap"><table aria-label="${config.label}">
        <thead><tr>${config.columns.map(([, label]) => `<th scope="col">${label}</th>`).join("")}
        <th scope="col">Status</th><th scope="col">Actions</th></tr></thead>
        <tbody>${rows}</tbody></table></div>`;
      sortableTable(list.querySelector("table"), sort);
    }

    async function handleRowAction(event) {
      const button = event.target.closest("button");
      if (!button || busy) return;
      const id = button.dataset.edit || button.dataset.toggle;
      const record = records.find(entry => String(entry.id) === id);
      if (!record) return;
      if (button.dataset.edit) {
        openEditor(record);
        return;
      }
      if (!editor.hidden) {
        editor.querySelector("input, select")?.focus();
        showError("Save or cancel the open form before changing a status.");
        return;
      }
      const action = record.active ? "deactivate" : "activate";
      await mutate(`${endpoint}/${record.id}/${action}`, "PATCH", undefined,
        record.active ? "Record deactivated." : "Record activated.");
      list.querySelector(`[data-toggle="${record.id}"]`)?.focus();
    }

    function openEditor(record) {
      if (busy) return;
      showError();
      editor.hidden = false;
      editor.innerHTML = `<form class="card catalog-editor">
        <h3>${record ? "Edit" : "Add"} ${config.singular}</h3>
        <fieldset style="border:0;padding:0;min-width:0">
          <div class="form-grid">
            ${isLocation ? locationFields(record) : ""}
            ${config.fields.map(([name, label, length, required, fallback]) =>
              `<label class="field"><span>${label}</span>
                <input name="${name}" maxlength="${length}" ${required ? "required" : ""}
                  ${isLocation && name === "locationType" ? 'list="catalog-location-types"' : ""}
                  value="${escape(record ? record[name] : fallback)}">
              </label>`).join("")}
          </div>
          ${isLocation ? `<datalist id="catalog-location-types">
            <option value="STORAGE">Storage</option>
            <option value="STAGING">Inbound staging</option>
            <option value="OUTBOUND_SCAN">Outbound staging</option>
            <option value="SHIPPING">Shipping dock</option>
          </datalist>` : ""}
          <p class="negative catalog-error" data-form-error role="alert" hidden></p>
          <div class="form-actions">
            <button type="button" class="btn" data-cancel>Cancel</button>
            <button type="submit" class="btn primary">Save ${config.singular}</button>
          </div>
        </fieldset>
      </form>`;

      const form = editor.querySelector("form");
      const warehouse = form.elements.namedItem("warehouseId");
      const parent = form.elements.namedItem("parentLocationId");
      if (isLocation) {
        const syncParents = () => fillParents(parent, record?.warehouseId ?? Number(warehouse.value), record);
        warehouse?.addEventListener("change", syncParents);
        syncParents();
      }
      form.querySelector("[data-cancel]").onclick = () => closeEditor(record);
      form.addEventListener("submit", async event => {
        event.preventDefault();
        if (busy) return;
        const body = Object.fromEntries(new FormData(form));
        if (isLocation) {
          if (!record) body.warehouseId = Number(body.warehouseId);
          body.parentLocationId = body.parentLocationId ? Number(body.parentLocationId) : null;
        }
        const saved = await mutate(record ? `${endpoint}/${record.id}` : endpoint,
          record ? "PUT" : "POST", body, record ? "Changes saved." : "Record added.",
          form.querySelector("[data-form-error]"));
        if (saved) closeEditor(record);
      });
      form.querySelector("select, input")?.focus();
    }

    function closeEditor(record) {
      editor.hidden = true;
      editor.replaceChildren();
      const edit = record && list.querySelector(`[data-edit="${record.id}"]`);
      (edit || add).focus();
    }

    function locationFields(record) {
      const warehouse = record
        ? `<label class="field"><span>Warehouse</span><input readonly value="${escape(record.warehouseName)}"></label>`
        : `<label class="field"><span>Warehouse</span><select name="warehouseId" required>
            <option value="">Select a warehouse</option>
            ${getCatalog().warehouses.filter(option =>
              inScope(option.id) && option.id === getCatalog().homeWarehouseId
            ).map(option =>
              `<option value="${escape(option.id)}">${escape(option.code)} — ${escape(option.name)}</option>`).join("")}
          </select></label>`;
      return warehouse + `<label class="field"><span>Parent location</span>
        <select name="parentLocationId"></select></label>`;
    }

    function fillParents(select, warehouseId, record) {
      const excluded = new Set();
      if (record) {
        excluded.add(record.id);
        const children = new Map();
        for (const entry of records) {
          if (!children.has(entry.parentLocationId)) children.set(entry.parentLocationId, []);
          children.get(entry.parentLocationId).push(entry.id);
        }
        const pending = [record.id];
        while (pending.length) {
          for (const id of children.get(pending.pop()) || []) {
            if (!excluded.has(id)) {
              excluded.add(id);
              pending.push(id);
            }
          }
        }
      }
      select.replaceChildren(new Option("No parent", ""));
      for (const entry of records) {
        if (entry.warehouseId !== warehouseId || excluded.has(entry.id)) continue;
        if ((!record || record.active) && !entry.active && entry.id !== record?.parentLocationId) continue;
        const label = `${entry.code} — ${entry.name}${entry.active ? "" : " (Inactive)"}`;
        select.add(new Option(label, String(entry.id)));
      }
      if (record?.parentLocationId) select.value = String(record.parentLocationId);
    }

    async function mutate(path, method, body, message, errorTarget = alert) {
      showError();
      errorTarget.hidden = true;
      errorTarget.textContent = "";
      setBusy(true);
      try {
        const updated = await request(path, method, body);
        records = [...records.filter(record => record.id !== updated.id), updated]
          .sort((first, second) => {
            if (isLocation && first.warehouseId !== second.warehouseId) {
              return first.warehouseId - second.warehouseId;
            }
            const field = isLocation ? "code" : "name";
            return first[field].localeCompare(second[field]) || first.id - second.id;
          });
        renderRows();
        setBusy(true);
        try {
          await refreshCatalog();
          notify(message);
        } catch {
          notify(message);
          showError("Changes were saved. Reload the dashboard to refresh inventory options.");
        }
        return true;
      } catch (error) {
        errorTarget.textContent = error.message;
        errorTarget.hidden = false;
        return false;
      } finally {
        setBusy(false);
      }
    }
  }

  return { available: allowed.length > 0, mount, request };
}
