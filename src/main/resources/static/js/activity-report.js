function mountActivityReport(root, warehouseId, request) {
  const tableSort = {};
  root.innerHTML = `
    <div class="card flow-report">
      <div class="card-head"><h2>Product movement</h2></div>
      <p class="subtle" role="status"></p>
      <div data-report hidden>
        <div class="grid stats" data-comparison></div>
        <p class="subtle">This week so far versus the same local time last week. Net is receipts minus shipments.</p>
        <div class="filters flow-controls">
          <label>Series<select data-series><option value="total">All product totals</option><option value="products">Selected products</option></select></label>
          <label>Chart type<select data-chart-type><option value="bar">Bar graph</option><option value="line">Line graph</option></select></label>
          <label>View<select data-line-period><option value="daily">Daily</option><option value="weekly">Weekly</option></select></label>
          <label data-line-week-label>Daily week (pick any date)<input type="date" data-line-week></label>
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
        <p class="subtle" data-line-caption></p>
        <div data-line class="flow-line"></div>
        <div class="filters flow-controls">
          <label data-point-label hidden>Inspect period<select data-point aria-label="Inspect chart period"></select></label>
        </div>
        <div data-values class="flow-values"></div>
        <details class="flow-products"><summary>View data</summary><div class="table-wrap" data-exact-table></div></details>
      </div>
    </div>
    <section class="card flow-report flow-mix" data-mix-card hidden>
      <div class="card-head"><h2>Product mix</h2></div>
      <div class="filters flow-controls">
        <label>Chart<select data-mix-chart><option value="rank">Ranked bars</option><option value="donut">Donut</option></select></label>
        <label>View<select data-mix-period><option value="daily">Daily</option><option value="weekly">Weekly</option></select></label>
        <label data-mix-week-label>Daily week (pick any date)<input type="date" data-mix-week></label>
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
  load();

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
    const periods = view === "daily" ? dailyBuckets : buckets.weekly;
    const latest = periods.findLastIndex(period => period.date <= report.today);
    get("line-week-label").hidden = view !== "daily";
    const previousPeriod = chartState?.periods[Number(get("point").value)]?.date;
    const directions = direction === "both" ? ["INBOUND", "OUTBOUND"] : [direction];
    const totals = directions.map((kind, index) => ({
      color: kind === "INBOUND" ? "#299d72" : "#4c8ee7", name: "All products", sku: "",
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
    get("line-caption").textContent = [
      metric === "weight" ? "Net weight in pounds" : metric === "units" ? "Inventory units handled" : "Product quantity",
      direction === "both" ? (bars ? "Inbound solid · Outbound outlined" : "Inbound solid · Outbound dashed") : "",
      view === "daily" ? `${dateLabel(periods[0].date)} – ${dateLabel(periods.at(-1).date)}` : "",
      "Zero is shown for elapsed periods with no recorded movement"
    ].filter(Boolean).join(" · ");
    chart.replaceChildren();
    get("values").replaceChildren();
    get("exact-table").replaceChildren();
    get("point-label").hidden = !series.length;
    chartState = null;
    if (!series.length) {
      chart.textContent = products.length ? "Select at least one product to draw the chart." : "No inbound or outbound movement to chart.";
      return;
    }

    const groups = bars ? periods.map((_, index) =>
      series.filter(line => line.values[index] > 0)) : [];
    const widestGroup = Math.max(0, ...groups.map(group => group.length));
    const periodGap = view === "weekly" ? 32 : 20;
    const plotWidth = bars
      ? Math.max(815, periods.length * (Math.max(36, widestGroup * 10 + 4) + periodGap))
      : 815;
    const plot = {left: 75, top: 20, width: plotWidth, height: 264};
    const imageWidth = plotWidth + 100;
    const band = plot.width / periods.length;
    const groupBand = band - periodGap;
    const rounded = Math.max(0, ...series.map(line => Math.max(...line.values))) || 1;
    const power = 10 ** Math.floor(Math.log10(rounded));
    const step = power * ([0.2, 0.25, 0.5, 1, 2].find(factor => power * factor * 5 >= rounded) || 2);
    const ceiling = step * 5;
    const x = index => {
      if (bars) return plot.left + (index + 0.5) * band;
      return periods.length === 1 ? plot.left + plot.width / 2
        : plot.left + index * plot.width / (periods.length - 1);
    };
    const y = value => plot.top + plot.height * (1 - value / ceiling);
    const image = svg("svg", {viewBox: `0 0 ${imageWidth} 354`, role: "img",
      "aria-label": `${view} product movement ${bars ? "bar" : "line"} chart. Exact values follow the chart.`});
    let highlight = null;
    if (bars) {
      image.style.minWidth = `${imageWidth}px`;
      for (let index = 0; index < periods.length; index++) {
        if (index % 2 === 0) {
          image.append(svg("rect", {x: x(index) - groupBand / 2, y: plot.top,
            width: groupBand, height: plot.height, rx: 4, class: "flow-period-band"}));
        }
      }
      highlight = svg("rect", {y: plot.top, width: groupBand, height: plot.height,
        rx: 4, class: "flow-period-highlight"});
      image.append(highlight);
    }

    for (let i = 0; i <= 5; i++) {
      const top = y(step * i);
      image.append(svg("line", {x1: plot.left, x2: plot.left + plot.width, y1: top, y2: top, class: "flow-grid"}));
      image.append(svg("text", {x: plot.left - 10, y: top + 4, "text-anchor": "end"}, format.format(step * i)));
    }
    const every = bars ? Math.max(1, Math.ceil(55 / band)) : Math.max(1, Math.ceil(periods.length / 8));
    periods.forEach((period, index) => {
      if (index % every === 0 || (index === periods.length - 1 && (index - 1) % every !== 0)) {
        image.append(svg("text", {x: x(index), y: 306, "text-anchor": "middle"}, dateLabel(period.date)));
      }
    });
    const guide = svg("line", {y1: plot.top, y2: plot.top + plot.height, class: "flow-guide"});
    image.append(guide);

    if (bars) {
      drawBars(image, groups, groupBand, x, y);
    } else {
      for (const line of series) {
        image.append(svg("polyline", {
          points: line.values.slice(0, latest + 1).map((value, index) => `${x(index)},${y(value)}`).join(" "),
          stroke: line.color, "stroke-dasharray": line.direction === "OUTBOUND" ? "7 5" : "",
          fill: "none", "stroke-width": 2.5, "vector-effect": "non-scaling-stroke"
        }));
      }
    }
    const markers = svg("g");
    image.append(markers);
    const dateMarker = svg("g", {class: "flow-date"});
    dateMarker.append(svg("rect", {x: -120, y: 319, width: 240, height: 26, rx: 6}));
    const dateText = svg("text", {y: 336, "text-anchor": "middle"});
    dateMarker.append(dateText);
    image.append(dateMarker);
    chart.append(image);
    const point = get("point");
    point.replaceChildren(...periods.map((period, index) => new Option(periodLabel(period, view, index), String(index))));
    renderExactTable(series, periods, view);
    chartState = {series, x, y, guide, markers, periods, view, dateMarker, dateText, bars, imageWidth, image, highlight, groupBand};
    const previousIndex = periods.findIndex(period => period.date === previousPeriod);
    inspect(previousIndex < 0 ? latest : previousIndex, true);

    image.addEventListener("pointermove", event => {
      const bounds = image.getBoundingClientRect();
      const plotX = (event.clientX - bounds.left) * imageWidth / bounds.width;
      if (plotX < plot.left || plotX > plot.left + plot.width) return;
      const index = bars ? Math.min(periods.length - 1, Math.floor((plotX - plot.left) / band))
        : Math.round((plotX - plot.left) / plot.width * (periods.length - 1));
      if (index >= 0 && index < periods.length && Number(point.value) !== index) inspect(index);
    });
  }

  function drawBars(image, groups, band, x, y) {
    const gap = 2;
    const baseline = y(0);
    groups.forEach((group, index) => {
      if (!group.length) return;
      const width = Math.min(28, (band - 4 + gap) / group.length - gap);
      const groupWidth = group.length * (width + gap) - gap;
      group.forEach((line, column) => {
        const value = line.values[index];
        const top = y(value);
        const outbound = line.direction === "OUTBOUND";
        const bar = svg("rect", {
          x: x(index) - groupWidth / 2 + column * (width + gap),
          y: top, width, height: baseline - top, rx: 1.5, class: "flow-bar",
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
    const {series, x, y, guide, markers, periods, view, dateMarker, dateText, bars, imageWidth, image, highlight, groupBand} = chartState;
    get("point").value = String(index);
    guide.setAttribute("x1", x(index));
    guide.setAttribute("x2", x(index));
    if (highlight) highlight.setAttribute("x", x(index) - groupBand / 2);
    const period = periods[index];
    const first = new Date(period.date + "T00:00:00Z");
    const last = new Date(period.end + "T00:00:00Z");
    const upcoming = period.date > report.today;
    const suffix = upcoming ? " (upcoming)" : view === "weekly" && index === periods.length - 1 ? " (to date)" : "";
    dateText.textContent = inspectDateFormat.formatRange(first, last) + suffix;
    dateMarker.setAttribute("transform", `translate(${Math.max(126, Math.min(imageWidth - 126, x(index)))}, 0)`);
    if (reveal && bars) {
      const container = get("line");
      container.scrollLeft = x(index) / imageWidth * image.clientWidth - container.clientWidth / 2;
    }
    markers.replaceChildren();
    if (upcoming) {
      get("values").textContent = "This date is upcoming in the reporting timezone.";
      return;
    }
    const cards = [];
    for (const line of series) {
      if (!bars) {
        markers.append(svg("circle", {cx: x(index), cy: y(line.values[index]), r: 4,
          fill: line.color, class: "flow-marker"}));
      }
      const value = document.createElement("div");
      value.style.setProperty("--series-color", line.color);
      const name = document.createElement("span");
      name.textContent = `${line.name} · ${line.direction === "INBOUND" ? "Inbound" : "Outbound"}`;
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
      card.className = "card";
      const title = document.createElement("div");
      title.className = "stat-top";
      title.textContent = name;
      const value = document.createElement("strong");
      value.className = "stat-value";
      value.textContent = `${format.format(count)} units`;
      const foot = document.createElement("div");
      foot.className = "stat-foot";
      foot.textContent = `Last week at this time: ${format.format(prior)}`;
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
      const upcoming = period.date > report.today;
      value.textContent = upcoming ? "Upcoming" : `${format.format(line.values[index])} ${line.unit}`;
      value.dataset.sortValue = upcoming ? "" : line.values[index];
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
