function mountActivityReport(root, warehouseId, request) {
  const tableSort = {};
  root.innerHTML = `
    <div class="card flow-report">
      <div class="card-head"><h2>Product movement</h2></div>
      <p class="subtle" role="status"></p>
      <div data-report hidden>
        <div class="flow-summary-head"><h3>Week to date</h3><span>Inventory units · Compared with the same time last week</span></div>
        <div class="flow-summary" data-comparison></div>
        <div class="filters flow-controls">
          <label>Series<select data-series><option value="total">All product totals</option><option value="products">Selected products</option></select></label>
          <label>Chart type<select data-chart-type><option value="bar">Bar graph</option><option value="line">Line graph</option></select></label>
          <label>View<select data-line-period><option value="daily">Daily</option><option value="weekly">Weekly</option></select></label>
          <label data-line-week-label>Week of<input type="date" data-line-week></label>
          <label>Direction<select data-line-direction><option value="INBOUND">Inbound</option><option value="OUTBOUND">Outbound</option><option value="both" selected>Inbound and outbound</option></select></label>
          <label>Measure<select data-metric><option value="units">Inventory units</option><option value="quantity">Product quantity</option><option value="weight">Weight (lb)</option></select></label>
        </div>
        <details class="flow-products" data-product-controls hidden>
          <summary>Products <span data-selected></span></summary>
          <div class="filters flow-controls">
            <input type="search" data-product-search aria-label="Filter product list" placeholder="Find product or SKU">
            <button type="button" class="btn" data-all>Select all</button>
            <button type="button" class="btn" data-none>Clear</button>
          </div>
          <div class="flow-product-list" data-products></div>
        </details>
        <div class="flow-plot">
          <div class="flow-plot-heading">
            <p data-line-caption></p>
            <ul class="flow-key" data-chart-key aria-label="Chart legend"></ul>
          </div>
          <div data-line class="flow-line"></div>
          <div class="flow-inspector" data-inspector hidden>
            <div class="flow-inspector-controls">
              <strong data-point-date></strong>
              <label data-point-label>Inspect period<select data-point aria-label="Inspect chart period"></select></label>
            </div>
            <div data-values class="flow-values"></div>
          </div>
        </div>
        <details class="flow-products"><summary>View data</summary><div class="table-wrap" data-exact-table></div></details>
      </div>
    </div>
    <section class="card flow-report flow-mix" data-mix-card hidden>
      <div class="card-head"><h2>Product mix</h2></div>
      <div class="filters flow-controls">
        <label>Chart<select data-mix-chart><option value="rank">Ranked bars</option><option value="donut">Donut</option></select></label>
        <label>View<select data-mix-period><option value="daily">Daily</option><option value="weekly">Weekly</option></select></label>
        <label data-mix-week-label>Week of<input type="date" data-mix-week></label>
        <label data-mix-date-label>Day<select data-mix-date aria-label="Product mix period"></select></label>
        <label>Direction<select data-mix-direction><option value="INBOUND">Inbound</option><option value="OUTBOUND">Outbound</option></select></label>
      </div>
      <p class="subtle">Share of total weight by product for the selected period.</p>
      <div data-mix></div>
    </section>`;

  const get = name => root.querySelector(`[data-${name}]`);
  const status = root.querySelector('[role="status"]');
  const format = new Intl.NumberFormat(undefined, { maximumFractionDigits: 3 });
  const dateFormat = new Intl.DateTimeFormat(undefined, {month: "short", day: "numeric", timeZone: "UTC"});
  const inspectDateFormat = new Intl.DateTimeFormat(undefined, {
    year: "numeric", month: "short", day: "numeric", timeZone: "UTC"
  });
  const colors = ["#d98719", "#4c8ee7", "#299d72", "#9560d4", "#d9627d", "#1297a4", "#b85239", "#768f27"];
  let sequence = 0;
  let report = null;
  let products = [];
  let selected = new Set();
  let buckets = {};
  let chartState = null;
  let selectedWeek = "";
  let dailyBuckets = [];
  let weekSequence = 0;

  get("product-search").oninput = renderProducts;
  get("all").onclick = () => {
    for (const product of matchingProducts()) selected.add(productKey(product));
    renderProducts();
    renderChart();
  };
  get("none").onclick = () => {
    selected.clear();
    renderProducts();
    renderChart();
  };
  for (const key of ["chart-type", "line-period", "line-direction", "metric"]) get(key).onchange = renderChart;
  get("series").onchange = () => {
    if (get("series").value === "products") get("product-controls").open = true;
    renderChart();
  };
  get("point").onchange = () => inspect(Number(get("point").value), true);
  get("mix-period").onchange = () => {
    fillMixDates();
    renderMix();
  };
  for (const control of [get("line-week"), get("mix-week")]) {
    control.onchange = () => {
      if (control.value && control.validity.valid) void selectWeek(control.value);
      else control.value = selectedWeek;
    };
  }
  get("mix-date").onchange = renderMix;
  get("mix-direction").onchange = renderMix;
  get("mix-chart").onchange = renderMix;
  let chartWidth;
  const resize = new ResizeObserver(([entry]) => {
    const width = Math.round(entry.contentRect.width);
    if (width > 0 && width !== chartWidth) {
      chartWidth = width;
      if (report && !get("report").hidden) renderChart();
    }
  });
  resize.observe(get("line"));
  load();
  return () => {
    ++sequence;
    ++weekSequence;
    resize.disconnect();
  };

  function activityUrl(weekOf) {
    const params = new URLSearchParams();
    if (warehouseId) params.set("warehouseId", warehouseId);
    if (weekOf) params.set("weekOf", weekOf);
    return "/api/inventory/analytics/activity" + (params.size ? "?" + params : "");
  }

  async function load() {
    const attempt = ++sequence;
    ++weekSequence;
    get("report").hidden = true;
    get("mix-card").hidden = true;
    status.textContent = "Loading product movement…";
    try {
      const response = await request(activityUrl());
      if (attempt !== sequence) return;
      report = response;
      prepareData();
      selectedWeek = buckets.weekly.at(-1).date;
      dailyBuckets = weekBuckets(report.days.filter(day => day.date >= selectedWeek));
      syncWeekInputs();
      renderComparison();
      status.textContent = `${report.timeZone} · Weeks start Monday · Data through ${dateLabel(report.today)}`;
      get("report").hidden = false;
      get("mix-card").hidden = false;
      get("product-search").value = "";
      renderProducts();
      renderChart();
      fillMixDates();
      renderMix();
    } catch (error) {
      if (attempt === sequence) status.textContent = error.message;
    }
  }

  function prepareData() {
    const found = new Map();
    const weekly = [];
    for (const [index, day] of report.days.entries()) {
      if (index % 7 === 0) {
        weekly.push({date: day.date, end: day.date, flows: new Map()});
      }
      const week = weekly.at(-1);
      week.end = day.date;
      for (const flow of day.productFlows) {
        found.set(productKey(flow), flow);
        addFlow(week, flow);
      }
    }
    buckets = {weekly};
    products = [];
    setProducts(found);
    selected = new Set(products.slice(0, 3).map(productKey));
  }

  function setProducts(found) {
    const previous = new Map(products.map(product => [productKey(product), product.color]));
    let nextColorIndex = previous.size;
    products = [...found.values()].sort((first, second) =>
      first.product.localeCompare(second.product) || first.sku.localeCompare(second.sku))
      .map((product, index) => {
        const existing = previous.get(productKey(product));
        const colorIndex = existing || !previous.size ? index : nextColorIndex++;
        return {...product, color: existing || colors[colorIndex]
          || `hsl(${Math.round(colorIndex * 137.508 % 360)} 65% 52%)`};
      });
  }

  function weekBuckets(days) {
    return Array.from({length: 7}, (_, offset) => {
      const date = new Date(selectedWeek + "T00:00:00Z");
      date.setUTCDate(date.getUTCDate() + offset);
      const key = date.toISOString().slice(0, 10);
      const bucket = {date: key, end: key, flows: new Map()};
      for (const flow of days[offset]?.productFlows || []) addFlow(bucket, flow);
      return bucket;
    });
  }

  function syncWeekInputs() {
    for (const control of [get("line-week"), get("mix-week")]) {
      control.max = report.today;
      control.min = "1001-01-01";
      control.value = selectedWeek;
    }
  }

  async function selectWeek(date) {
    const attempt = ++weekSequence;
    status.textContent = "Loading selected week…";
    try {
      const week = await request(activityUrl(date));
      if (attempt !== weekSequence) return;
      selectedWeek = week.days[0].date;
      dailyBuckets = weekBuckets(week.days);
      const found = new Map(products.map(product => [productKey(product), product]));
      for (const day of week.days) for (const flow of day.productFlows) found.set(productKey(flow), flow);
      setProducts(found);
      syncWeekInputs();
      renderProducts();
      renderChart();
      if (get("mix-period").value === "daily") fillMixDates();
      renderMix();
      status.textContent = `${report.timeZone} · Weeks start Monday · Data through ${dateLabel(report.today)}`;
    } catch (error) {
      if (attempt === weekSequence) {
        syncWeekInputs();
        status.textContent = error.message || "Unable to load the selected week.";
      }
    }
  }

  function productKey(product) {
    return JSON.stringify([product.itemId, product.unitOfMeasure]);
  }

  function addFlow(bucket, flow) {
    const key = `${productKey(flow)}/${flow.direction}`;
    const total = bucket.flows.get(key) || {quantity: 0, weight: 0, units: 0};
    total.quantity += Number(flow.quantity);
    total.weight += Number(flow.weight);
    total.units += Number(flow.units);
    bucket.flows.set(key, total);
  }

  function dateLabel(date) {
    return dateFormat.format(new Date(date + "T00:00:00Z"));
  }

  function periodLabel(bucket, view, index) {
    if (view === "daily") return dateLabel(bucket.date) + (bucket.date > report.today ? " (upcoming)" : "");
    const partial = index === buckets.weekly.length - 1;
    const range = bucket.date === bucket.end
      ? dateLabel(bucket.date) : `${dateLabel(bucket.date)} – ${dateLabel(bucket.end)}`;
    return partial ? `${range} (to date)` : range;
  }

  function matchingProducts() {
    const search = get("product-search").value.trim().toLowerCase();
    return products.filter(product => `${product.product} ${product.sku}`.toLowerCase().includes(search));
  }

  function renderProducts() {
    const list = get("products");
    list.replaceChildren();
    const matches = matchingProducts();
    get("selected").textContent = `· ${selected.size} selected`;
    get("all").disabled = !matches.length;
    get("none").disabled = !selected.size;
    get("all").textContent = get("product-search").value.trim() ? "Select matching" : "Select all";
    if (!matches.length) list.textContent = products.length ? "No products match." : "No product movement in this range.";
    for (const product of matches) {
      const label = document.createElement("label");
      const checkbox = document.createElement("input");
      checkbox.type = "checkbox";
      checkbox.checked = selected.has(productKey(product));
      checkbox.onchange = () => {
        if (checkbox.checked) selected.add(productKey(product));
        else selected.delete(productKey(product));
        get("selected").textContent = `· ${selected.size} selected`;
        get("none").disabled = !selected.size;
        renderChart();
      };
      const swatch = document.createElement("span");
      swatch.className = "flow-swatch";
      swatch.style.backgroundColor = product.color;
      const text = document.createElement("span");
      text.textContent = `${product.product} · ${product.sku}`;
      label.append(checkbox, swatch, text);
      list.append(label);
    }
  }

  function renderChart() {
    const chart = get("line");
    const bars = get("chart-type").value === "bar";
    const view = get("line-period").value;
    const direction = get("line-direction").value;
    const total = get("series").value === "total";
    get("product-controls").hidden = total;
    const visible = products.filter(product => selected.has(productKey(product)));
    const compatibleQuantities = !total && visible.length > 0 && new Set(visible.map(product => product.unitOfMeasure)).size === 1;
    const metricControl = get("metric");
    metricControl.querySelector('[value="quantity"]').disabled = !compatibleQuantities;
    if (!compatibleQuantities && metricControl.value === "quantity") metricControl.value = "units";
    const metric = metricControl.value;
    const periods = (view === "daily" ? dailyBuckets : buckets.weekly)
      .filter(period => period.date <= report.today);
    get("line-week-label").hidden = view !== "daily";
    const previousPeriod = chartState?.periods[Number(get("point").value)]?.date;
    const directions = direction === "both" ? ["INBOUND", "OUTBOUND"] : [direction];
    const totals = directions.map(kind => ({
      color: kind === "INBOUND" ? "var(--flow-inbound)" : "var(--flow-outbound)", name: "All products", sku: "",
      direction: kind, unit: metric === "weight" ? "lb" : "units",
      values: periods.map(period => products.reduce((sum, product) =>
        sum + (period.flows.get(`${productKey(product)}/${kind}`)?.[metric] || 0), 0))
    }));
    const series = total ? totals : visible.flatMap(product => directions.map(kind => ({
      color: product.color,
      name: product.product,
      sku: product.sku,
      direction: kind,
      unit: metric === "weight" ? "lb" : metric === "units" ? "units" : product.unitOfMeasure,
      values: periods.map(period => period.flows.get(`${productKey(product)}/${kind}`)?.[metric] || 0)
    })));
    const measure = metric === "weight" ? "Net weight (lb)" : metric === "units" ? "Inventory units" : "Product quantity";
    const range = periods.length ? inspectDateFormat.formatRange(
      new Date(periods[0].date + "T00:00:00Z"), new Date(periods.at(-1).end + "T00:00:00Z")) : "";
    get("line-caption").textContent = [measure, range].filter(Boolean).join(" · ");
    const key = get("chart-key");
    key.replaceChildren(...directions.map(kind => {
      const entry = document.createElement("li");
      const mark = document.createElement("span");
      mark.className = kind === "OUTBOUND" ? "flow-key-mark outbound" : "flow-key-mark";
      mark.style.setProperty("--key-color", total
        ? (kind === "INBOUND" ? "var(--flow-inbound)" : "var(--flow-outbound)") : "var(--muted)");
      entry.append(mark, kind === "INBOUND" ? "Inbound" : "Outbound");
      return entry;
    }));
    chart.replaceChildren();
    get("values").replaceChildren();
    get("exact-table").replaceChildren();
    get("inspector").hidden = !series.length || !periods.length;
    chartState = null;
    if (!periods.length || !series.length) {
      const empty = document.createElement("p");
      empty.className = "flow-empty";
      empty.textContent = periods.length && products.length
        ? "Select a product to see its movement." : "No movement to display for this period.";
      chart.append(empty);
      return;
    }

    const groups = bars ? periods.map((_, index) =>
      series.filter(line => line.values[index] > 0)) : [];
    const widestGroup = Math.max(0, ...groups.map(group => group.length));
    const availableWidth = chartWidth || chart.clientWidth || 640;
    const periodGap = availableWidth < 500 ? 12 : 22;
    const ceiling = series.reduce((peak, line) =>
      line.values.reduce((max, value) => Math.max(max, value), peak), 0);
    const ticks = axisTicks(ceiling, metric === "units");
    const left = Math.max(43, ...ticks.map(value => 15 + format.format(value).length * 8));
    const right = 26;
    const plotWidth = Math.max(180, availableWidth - left - right,
      bars ? periods.length * (Math.max(14, widestGroup * 9 + 4) + periodGap) : 0);
    const plot = {left, top: 19, width: plotWidth, height: availableWidth < 500 ? 179 : 242};
    const imageWidth = plotWidth + left + right;
    const band = plot.width / periods.length;
    const groupBand = band - periodGap;
    const x = index => {
      if (bars) return plot.left + (index + 0.5) * band;
      return periods.length === 1 ? plot.left + plot.width / 2
        : plot.left + index * plot.width / (periods.length - 1);
    };
    const y = value => plot.top + plot.height * (1 - value / (ceiling || 1));
    const baseline = y(0);
    const image = svg("svg", {viewBox: `0 0 ${imageWidth} ${baseline + 29}`, role: "img",
      "data-axis-maximum": ceiling,
      "aria-label": `${view} movement ${bars ? "bar" : "line"} chart, maximum ${format.format(ceiling)}. Exact values follow the chart.`});
    if (imageWidth > availableWidth) image.style.minWidth = `${imageWidth}px`;
    let highlight = null;
    if (bars) {
      highlight = svg("rect", {y: plot.top, width: groupBand, height: plot.height,
        rx: 4, class: "flow-period-highlight"});
      image.append(highlight);
    }

    for (const tick of ticks) {
      const top = y(tick);
      image.append(svg("line", {x1: plot.left, x2: plot.left + plot.width, y1: top, y2: top,
        class: tick === 0 ? "flow-grid flow-baseline" : "flow-grid"}));
      image.append(svg("text", {x: plot.left - 9, y: top + 4, "text-anchor": "end"}, format.format(tick)));
    }
    const spacing = bars ? band : plot.width / Math.max(1, periods.length - 1);
    const every = Math.max(1, Math.ceil(48 / spacing));
    periods.forEach((period, index) => {
      const last = periods.length - 1;
      if (index === last || (index % every === 0 && last - index >= every)) {
        const anchor = !bars && index === 0 && last > 0 ? "start"
          : !bars && index === last && last > 0 ? "end" : "middle";
        image.append(svg("text", {x: x(index), y: baseline + 20, "text-anchor": anchor}, dateLabel(period.date)));
      }
    });
    if (!ceiling) {
      image.append(svg("text", {x: plot.left + plot.width / 2, y: plot.top + plot.height / 2,
        "text-anchor": "middle", class: "flow-empty-chart"}, "No movement in this period"));
    }
    const guide = svg("line", {y1: plot.top, y2: plot.top + plot.height, class: "flow-guide"});
    image.append(guide);

    if (bars) {
      drawBars(image, groups, groupBand, x, y);
    } else {
      for (const line of series) {
        const points = line.values.map((value, index) => `${x(index)},${y(value)}`).join(" ");
        if (series.length === 1 && ceiling > 0 && periods.length > 1) {
          image.append(svg("polygon", {
            points: `${x(0)},${baseline} ${points} ${x(periods.length - 1)},${baseline}`,
            fill: line.color, "fill-opacity": 0.09
          }));
        }
        image.append(svg("polyline", {
          points, stroke: line.color, "stroke-dasharray": line.direction === "OUTBOUND" ? "6 5" : "",
          fill: "none", "stroke-width": 2.5, "stroke-linecap": "round", "stroke-linejoin": "round",
          "vector-effect": "non-scaling-stroke"
        }));
      }
    }
    const markers = svg("g");
    image.append(markers);
    chart.append(image);
    const point = get("point");
    point.replaceChildren(...periods.map((period, index) => new Option(periodLabel(period, view, index), String(index))));
    renderExactTable(series, periods, view);
    chartState = {series, x, y, guide, markers, periods, view, bars, imageWidth, image, highlight, groupBand};
    const previousIndex = periods.findIndex(period => period.date === previousPeriod);
    inspect(previousIndex < 0 ? periods.length - 1 : previousIndex, true);

    image.addEventListener("pointermove", event => {
      const bounds = image.getBoundingClientRect();
      const plotX = (event.clientX - bounds.left) * imageWidth / bounds.width;
      if (plotX < plot.left || plotX > plot.left + plot.width) return;
      const index = bars ? Math.min(periods.length - 1, Math.floor((plotX - plot.left) / band))
        : Math.round((plotX - plot.left) / plot.width * (periods.length - 1));
      if (index >= 0 && index < periods.length && Number(point.value) !== index) inspect(index);
    });
  }

  function axisTicks(maximum, wholeUnits) {
    if (!maximum) return [0];
    const targetStep = maximum / 4;
    const magnitude = 10 ** Math.floor(Math.log10(targetStep));
    const niceStep = magnitude * ([1, 2, 2.5, 5, 10].find(value => value * magnitude >= targetStep) ?? 10);
    const step = wholeUnits ? Math.max(1, Math.ceil(niceStep)) : Math.max(0.001, niceStep);
    const ticks = [0];
    for (let value = step; value <= maximum - step * 0.35; value += step) ticks.push(value);
    ticks.push(maximum);
    return ticks;
  }

  function drawBars(image, groups, band, x, y) {
    const gap = 2;
    const baseline = y(0);
    groups.forEach((group, index) => {
      if (!group.length) return;
      const width = Math.min(32, (band - 4 + gap) / group.length - gap);
      const groupWidth = group.length * (width + gap) - gap;
      group.forEach((line, column) => {
        const value = line.values[index];
        const top = y(value);
        const outbound = line.direction === "OUTBOUND";
        const bar = svg("rect", {
          x: x(index) - groupWidth / 2 + column * (width + gap),
          y: top, width, height: baseline - top, rx: 3, class: "flow-bar",
          fill: line.color, "fill-opacity": outbound ? 0.28 : 1,
          stroke: outbound ? line.color : "none", "stroke-width": 1.5
        });
        bar.append(svg("title", {}, `${line.name} · ${outbound ? "Outbound" : "Inbound"} · ${format.format(value)} ${line.unit}`));
        image.append(bar);
      });
    });
  }

  function svg(tag, attributes = {}, text) {
    const node = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [name, value] of Object.entries(attributes)) node.setAttribute(name, String(value));
    if (text !== undefined) node.textContent = text;
    return node;
  }

  function inspect(index, reveal = false) {
    if (!chartState) return;
    const {series, x, y, guide, markers, periods, view, bars, imageWidth, image, highlight, groupBand} = chartState;
    get("point").value = String(index);
    guide.setAttribute("x1", x(index));
    guide.setAttribute("x2", x(index));
    if (highlight) highlight.setAttribute("x", x(index) - groupBand / 2);
    const period = periods[index];
    const first = new Date(period.date + "T00:00:00Z");
    const last = new Date(period.end + "T00:00:00Z");
    const suffix = view === "weekly" && index === periods.length - 1 ? " · To date" : "";
    get("point-date").textContent = inspectDateFormat.formatRange(first, last) + suffix;
    if (reveal && bars) {
      const container = get("line");
      container.scrollLeft = x(index) / imageWidth * image.clientWidth - container.clientWidth / 2;
    }
    markers.replaceChildren();
    const cards = [];
    for (const line of series) {
      if (!bars) {
        markers.append(svg("circle", {cx: x(index), cy: y(line.values[index]), r: 4,
          fill: line.color, class: "flow-marker"}));
      }
      const value = document.createElement("div");
      value.style.setProperty("--series-color", line.color);
      const name = document.createElement("span");
      const direction = line.direction === "INBOUND" ? "Inbound" : "Outbound";
      name.textContent = line.sku ? `${line.name} · ${direction}` : direction;
      name.title = line.sku;
      const amount = document.createElement("strong");
      amount.textContent = `${format.format(line.values[index])} ${line.unit}`;
      value.append(name, amount);
      cards.push(value);
    }
    get("values").replaceChildren(...cards);
  }

  function renderComparison() {
    const panel = get("comparison");
    panel.replaceChildren();
    const {current, previous} = report.comparison;
    for (const [name, count, prior] of [
      ["Inbound", current.inbound, previous.inbound],
      ["Outbound", current.outbound, previous.outbound],
      ["Net movement", current.inbound - current.outbound, previous.inbound - previous.outbound]
    ]) {
      const card = document.createElement("div");
      card.className = "flow-summary-item";
      const title = document.createElement("div");
      title.className = "stat-top";
      title.textContent = name;
      const value = document.createElement("strong");
      value.className = "stat-value";
      value.textContent = format.format(count);
      const foot = document.createElement("div");
      foot.className = "stat-foot";
      foot.textContent = `${format.format(prior)} last week`;
      card.append(title, value, foot);
      panel.append(card);
    }
  }

  function renderExactTable(series, periods, view) {
    const table = document.createElement("table");
    table.setAttribute("aria-label", "Product movement values");
    const head = table.createTHead().insertRow();
    for (const title of ["Period", "Product", "Direction", "Value"]) {
      const heading = document.createElement("th");
      heading.scope = "col";
      if (title === "Value") heading.dataset.sortType = "number";
      heading.textContent = title;
      head.append(heading);
    }
    const body = table.createTBody();
    periods.forEach((period, index) => series.forEach(line => {
      const row = body.insertRow();
      const date = row.insertCell();
      date.textContent = periodLabel(period, view, index);
      date.dataset.sortValue = period.date;
      row.insertCell().textContent = line.name;
      row.insertCell().textContent = line.direction === "INBOUND" ? "Inbound" : "Outbound";
      const value = row.insertCell();
      value.textContent = `${format.format(line.values[index])} ${line.unit}`;
      value.dataset.sortValue = line.values[index];
    }));
    get("exact-table").append(table);
    sortableTable(table, tableSort);
  }

  function fillMixDates() {
    const view = get("mix-period").value;
    const control = get("mix-date");
    get("mix-date-label").firstChild.textContent = view === "daily" ? "Day" : "Week";
    get("mix-week-label").hidden = view !== "daily";
    const periods = view === "daily" ? dailyBuckets : buckets.weekly;
    control.replaceChildren(...periods.map((bucket, index) => {
      const option = new Option(periodLabel(bucket, view, index), String(index));
      option.disabled = bucket.date > report.today;
      return option;
    }));
    control.selectedIndex = view === "daily"
      ? periods.findLastIndex(bucket => bucket.date <= report.today)
      : control.options.length - 1;
  }

  function renderMix() {
    const chart = get("mix");
    const periods = get("mix-period").value === "daily" ? dailyBuckets : buckets.weekly;
    const period = periods[Number(get("mix-date").value)];
    const direction = get("mix-direction").value;
    const rows = products.map(product => ({
      ...product, weight: period?.flows.get(`${productKey(product)}/${direction}`)?.weight || 0
    })).filter(product => product.weight > 0).sort((first, second) => second.weight - first.weight);
    chart.replaceChildren();
    if (!rows.length) {
      chart.textContent = "No product weight was recorded for this selection.";
      return;
    }
    const total = rows.reduce((sum, row) => sum + row.weight, 0);
    if (get("mix-chart").value === "rank") {
      const list = document.createElement("div");
      list.className = "bar-list";
      for (const row of rows) {
        const entry = document.createElement("div");
        entry.className = "bar-row";
        const name = document.createElement("span");
        name.textContent = [row.product, row.sku].filter(Boolean).join(" · ");
        const track = document.createElement("div");
        track.className = "bar-track";
        const fill = document.createElement("div");
        fill.className = "bar-fill";
        fill.style.width = `${row.weight / rows[0].weight * 100}%`;
        fill.style.background = row.color;
        track.append(fill);
        const value = document.createElement("strong");
        value.textContent = `${format.format(row.weight)} lb · ${format.format(row.weight / total * 100)}%`;
        entry.append(name, track, value);
        list.append(entry);
      }
      chart.append(list);
      return;
    }
    if (rows.length > 5) {
      const otherWeight = rows.splice(4).reduce((sum, row) => sum + row.weight, 0);
      rows.push({product: "Other", sku: "", color: "#88919b", weight: otherWeight});
    }
    let cursor = 0;
    const stops = rows.map(row => {
      const start = cursor;
      cursor += row.weight / total * 100;
      return `${row.color} ${start}% ${cursor}%`;
    });
    const layout = document.createElement("div");
    layout.className = "donut-wrap";
    const donut = document.createElement("div");
    donut.className = "donut";
    donut.style.background = `conic-gradient(${stops.join(",")})`;
    const center = document.createElement("div");
    center.className = "donut-center";
    const weight = document.createElement("b");
    weight.textContent = format.format(total);
    const unit = document.createElement("small");
    unit.textContent = "total lb";
    center.append(weight, unit);
    donut.append(center);

    const legend = document.createElement("div");
    legend.className = "legend";
    for (const row of rows) {
      const entry = document.createElement("div");
      const name = document.createElement("span");
      name.style.setProperty("--dot", row.color);
      name.textContent = [row.product, row.sku].filter(Boolean).join(" · ");
      const value = document.createElement("b");
      value.textContent = `${format.format(row.weight)} lb · ${format.format(row.weight / total * 100)}%`;
      entry.append(name, value);
      legend.append(entry);
    }
    layout.append(donut, legend);
    chart.append(layout);
  }
}
