(() => {
  const form = document.getElementById("labelSettings");
  const preset = document.getElementById("labelPreset");
  const custom = document.getElementById("customDimensions");
  const widthInput = document.getElementById("labelWidth");
  const heightInput = document.getElementById("labelHeight");
  const error = document.getElementById("labelError");
  const print = document.getElementById("printLabel");
  const labels = Array.from(document.querySelectorAll("#labelPreview .label"));
  const images = labels.map(label => label.querySelector("img"));
  const copies = document.getElementById("labelCopies");
  const printCount = document.getElementById("labelPrintCount");
  const batch = document.getElementById("printBatch");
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
    const maxQrSize = Math.min(width - 4, height - 11, 72);
    const minDots = zebra && resolution.value === "300" ? 5 : 3;
    let fits = dimensionsValid;
    images.forEach((image, index) => {
      const modules = Number(image.dataset.modules);
      const label = labels[index];
      const qrLimit = label.classList.contains("product-label")
        ? Math.min(maxQrSize, height * .54, width * .65) : maxQrSize;
      const dotsPerModule = Math.floor(qrLimit / (modules * millimetersPerDot));
      const labelFits = dimensionsValid && dotsPerModule >= minDots;
      fits = fits && labelFits;
      label.hidden = !labelFits;
      if (labelFits) {
        label.style.setProperty("--label-width", width + "mm");
        label.style.setProperty("--label-height", height + "mm");
        label.style.setProperty("--qr-size", dotsPerModule * modules * millimetersPerDot + "mm");
      }
    });

    const copiesValid = !copies || copies.validity.valid;
    if (copiesValid && copies) {
      labels.forEach(label => setCopyNumber(label, 1));
    }
    const imagesReady = images.every(image => image.complete && image.naturalWidth > 0);
    const imageFailed = images.some(image => image.complete && image.naturalWidth === 0);
    const message = !dimensionsValid
      ? `Enter a width of ${minWidth}–${maxWidth} mm and a height of 25.4–300 mm.`
      : !fits ? "Choose a larger label so every code prints clearly."
      : imageFailed ? "Could not load a QR image. Reload the label preview."
      : !copiesValid ? "Enter between 1 and 100 copies per label." : "";
    error.textContent = message;
    error.hidden = !message;
    print.disabled = !fits || !imagesReady || !copiesValid;
    if (printCount) printCount.textContent = copiesValid ? `${labels.length * copies.valueAsNumber} labels to print` : "";
    if (fits) pageSize.textContent = `@page { size: ${width}mm ${height}mm; margin: 0; }`;
    return !print.disabled;
  }

  function setCopyNumber(label, copy) {
    const number = label.querySelector("[data-copy-number]");
    if (number) number.textContent = `(Label ${copy} of ${copies.valueAsNumber})`;
  }

  function prepareBatch() {
    if (!batch) return;
    batch.replaceChildren();
    if (!updatePreview()) return;
    const pages = document.createDocumentFragment();
    for (const label of labels) {
      for (let copy = 1; copy <= copies.valueAsNumber; copy++) {
        const page = label.cloneNode(true);
        setCopyNumber(page, copy);
        pages.append(page);
      }
    }
    batch.append(pages);
  }

  form.addEventListener("input", updatePreview);
  form.addEventListener("submit", event => {
    event.preventDefault();
    if (!updatePreview()) return;
    prepareBatch();
    window.print();
  });
  if (batch) window.addEventListener("beforeprint", prepareBatch);
  images.forEach(image => {
    image.addEventListener("load", updatePreview);
    image.addEventListener("error", updatePreview);
  });
  updatePreview();
})();
