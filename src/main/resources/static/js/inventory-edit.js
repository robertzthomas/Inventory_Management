function createInventoryEditor({dialog, getCatalog, canMove, request, onSaved}) {
  const form = dialog.querySelector("form");
  const fields = form.querySelector("fieldset");
  const message = dialog.querySelector("[role=alert]");
  let currentUnit = null;
  let pending = false;
  let loadId = 0;

  function setOptions(control, options, label, currentValue) {
    control.replaceChildren(...options.map(option => new Option(label(option), String(option.id))));
    control.value = currentValue == null ? "" : String(currentValue);
  }

  async function open(id) {
    if (pending || dialog.open || id == null) return;
    const sequence = ++loadId;
    form.reset();
    currentUnit = null;
    fields.disabled = true;
    message.textContent = "Loading inventory unit…";
    dialog.showModal();
    try {
      const unit = await request("/api/inventory/units/" + encodeURIComponent(id) + "/edit");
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
      message.textContent = "";
      fields.disabled = false;
      form.elements.locationId.disabled = !canMove;
    } catch (error) {
      if (sequence === loadId && dialog.open) message.textContent = error.message;
    }
  }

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
    message.textContent = "";
    try {
      await request("/api/inventory/units/" + encodeURIComponent(currentUnit.id), "PUT", body);
      dialog.close();
      onSaved();
    } catch (error) {
      message.textContent = error.message;
      fields.disabled = false;
    } finally {
      pending = false;
    }
  };
  return {open};
}
