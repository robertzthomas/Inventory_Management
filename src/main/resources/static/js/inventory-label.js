(() => {
  const form = document.getElementById("labelSettings");
  const preset = document.getElementById("labelPreset");
  const custom = document.getElementById("customDimensions");
  const widthInput = document.getElementById("labelWidth");
  const heightInput = document.getElementById("labelHeight");
  const error = document.getElementById("labelError");
  const print = document.getElementById("printLabel");
  const qr = document.getElementById("labelQr");
  const label = document.getElementById("printableLabel");
  const pageSize = document.getElementById("labelPageSize");
  const printer = document.getElementById("labelPrinter");
  const resolution = document.getElementById("labelResolution");
  const resolutionField = document.getElementById("labelResolutionField");

  function updatePreview() {
    const zebra = printer.value === "zebra";
    const minWidth = zebra ? 51 : 25.4;
    const maxWidth = zebra ? 168 : 115;
    widthInput.min = String(minWidth);
    widthInput.max = String(maxWidth);
    resolutionField.hidden = !zebra;
    const millimetersPerDot = zebra ? 1 / (resolution.value === "300" ? 12 : 8) : 25.4 / 203;
    for (const option of preset.options) {
      if (option.value === "custom") continue;
      const [width] = option.value.split(",").map(Number);
      option.hidden = option.disabled = width < minWidth || width > maxWidth;
    }
    if (preset.selectedOptions[0]?.disabled) preset.value = "101.6,152.4";
    custom.hidden = preset.value !== "custom";
    if (custom.hidden) {
      [widthInput.value, heightInput.value] = preset.value.split(",");
    }
    const width = widthInput.valueAsNumber;
    const height = heightInput.valueAsNumber;
    const dimensionsValid = widthInput.validity.valid && heightInput.validity.valid;
    const modules = Number(qr.dataset.modules);
    const maxQrSize = Math.min(width - 4, height - 11, 72);
    const dotsPerModule = Math.floor(maxQrSize / (modules * millimetersPerDot));
    const fits = dimensionsValid && dotsPerModule >= (zebra && resolution.value === "300" ? 5 : 3);

    const imageReady = qr.complete && qr.naturalWidth > 0;
    print.disabled = !fits || !imageReady;
    label.hidden = !fits;
    error.hidden = fits && (!qr.complete || imageReady);
    if (!fits) {
      error.textContent = dimensionsValid
        ? "This code needs a larger label to print clearly."
        : `Enter a width of ${minWidth}–${maxWidth} mm and a height of 25.4–300 mm.`;
      return false;
    }

    const qrSize = dotsPerModule * modules * millimetersPerDot;
    label.style.setProperty("--label-width", width + "mm");
    label.style.setProperty("--label-height", height + "mm");
    label.style.setProperty("--qr-size", qrSize + "mm");
    pageSize.textContent = `@page { size: ${width}mm ${height}mm; margin: 0; }`;
    if (qr.complete && !imageReady) {
      error.textContent = "Could not load the QR image. Reload the label preview.";
    }
    return imageReady;
  }

  form.addEventListener("input", updatePreview);
  form.addEventListener("submit", event => {
    event.preventDefault();
    if (updatePreview()) window.print();
  });
  qr.addEventListener("load", updatePreview);
  qr.addEventListener("error", updatePreview);
  updatePreview();
})();
