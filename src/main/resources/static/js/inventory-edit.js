function createInventoryEditor({dialog, getCatalog, getWarehouseScope, canMove, request, onSaved}) {
  const form = dialog.querySelector("form");
  const select = form.elements.unitId;
  const fields = form.querySelector("fieldset");
  const message = dialog.querySelector("[role=alert]");
  let currentUnit = null;
  let pending = false;
  let loadId = 0;
  let searchId = 0;
  let timer;

  function setOptions(control, options, label, currentValue) {
    control.replaceChildren(...options.map(option => new Option(label(option), String(option.id))));
    control.value = currentValue == null ? "" : String(currentValue);
  }

  function open(id) {
    if (pending) return;
    form.reset();
    clearTimeout(timer);
    ++searchId;
    currentUnit = null;
    fields.disabled = true;
    message.textContent = "";
    dialog.showModal();
    if (id) {
      setOptions(select, [{id, label: "Selected inventory unit"}], option => option.label, id);
      load();
    } else {
      search();
      form.elements.unitSearch.focus();
    }
  }

  async function search() {
    const seq = ++searchId;
    ++loadId;
    currentUnit = null;
    fields.disabled = true;
    const params = new URLSearchParams({
      status: "AVAILABLE", size: "25", search: form.elements.unitSearch.value.trim()
    });
    const warehouseId = getWarehouseScope() || getCatalog().adminHomeWarehouseId;
    if (warehouseId) params.set("warehouseId", String(warehouseId));
    try {
      const result = await request("/api/inventory/units?" + params);
      if (seq !== searchId || !dialog.open) return;
      const candidates = result.rows.map(unit => ({id: unit.inventoryUnitId, label: `${unit.id} — ${unit.product}`}));
      setOptions(select, [{id: "", label: candidates.length ? "Select an inventory unit" : "No matching units"}, ...candidates],
        option => option.label, null);
      message.textContent = result.total > 25 ? "Refine your search to find more specific matches." : "";
    } catch (error) {
      if (seq === searchId && dialog.open) message.textContent = error.message;
    }
  }

  form.elements.unitSearch.oninput = () => {
    clearTimeout(timer);
    timer = setTimeout(search, 180);
  };

  async function load() {
    const sequence = ++loadId;
    currentUnit = null;
    fields.disabled = true;
    message.textContent = "";
    if (!select.value) return;
    try {
      const unit = await request("/api/inventory/units/" + encodeURIComponent(select.value) + "/edit");
      if (sequence !== loadId || !dialog.open) return;
      const catalog = getCatalog();
      const choice = (options, id, label) => options.some(option => option.id === id)
        ? options : [...options, {id, name: label}];
      setOptions(form.elements.itemId, choice(catalog.items, unit.itemId, unit.item),
        item => item.sku ? `${item.sku} — ${item.name}` : item.name, unit.itemId);
      setOptions(form.elements.packagingTypeId, choice(catalog.packagingTypes, unit.packagingTypeId, unit.packagingType),
        option => option.name, unit.packagingTypeId);
      setOptions(form.elements.locationId, [{id: "", name: "Unassigned"},
        ...choice(catalog.locations.filter(location => location.warehouseId === unit.warehouseId && location.locationType !== "OUTBOUND_SCAN"),
          unit.locationId, unit.location).filter(location => location.id != null)],
      option => option.code ? `${option.code} — ${option.name}` : option.name, unit.locationId);
      for (const name of ["unitNumber", "labelCode", "warehouse", "grossWeight", "tareWeight", "quantity", "packageCount"]) {
        form.elements[name].value = unit[name];
      }
      form.elements.reason.value = "";
      currentUnit = unit;
      fields.disabled = false;
      form.elements.locationId.disabled = !canMove;
    } catch (error) {
      if (sequence === loadId) message.textContent = error.message;
    }
  }

  select.onchange = load;
  dialog.querySelector("[data-close]").onclick = () => { if (!pending) dialog.close(); };
  dialog.addEventListener("cancel", event => { if (pending) event.preventDefault(); });
  form.onsubmit = async event => {
    event.preventDefault();
    if (pending || !currentUnit || !form.reportValidity()) return;
    const values = form.elements;
    const locationId = values.locationId.value;
    const body = {
      updatedAt: currentUnit.updatedAt,
      unitNumber: values.unitNumber.value.trim(),
      labelCode: values.labelCode.value.trim(),
      itemId: Number(values.itemId.value),
      packagingTypeId: Number(values.packagingTypeId.value),
      locationId: locationId ? Number(locationId) : null,
      grossWeight: Number(values.grossWeight.value),
      tareWeight: Number(values.tareWeight.value),
      quantity: Number(values.quantity.value),
      packageCount: Number(values.packageCount.value),
      reason: values.reason.value.trim()
    };
    pending = true;
    fields.disabled = true;
    select.disabled = true;
    form.elements.unitSearch.disabled = true;
    message.textContent = "";
    try {
      await request("/api/inventory/units/" + encodeURIComponent(currentUnit.id), "PUT", body);
      dialog.close();
      onSaved();
    } catch (error) {
      message.textContent = error.message;
      fields.disabled = false;
    } finally {
      select.disabled = false;
      form.elements.unitSearch.disabled = false;
      pending = false;
    }
  };
  return {open};
}
