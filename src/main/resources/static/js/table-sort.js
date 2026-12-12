const tableCollator = new Intl.Collator(undefined, {numeric: true, sensitivity: "base"});

function sortableTable(table, state = {}, onSort) {
  if (!table?.tHead) return;
  const headers = Array.from(table.tHead.rows[0].cells);
  const buttons = headers.map((header, index) => {
    if (header.hasAttribute("data-no-sort") || !header.textContent.trim()) return null;
    let button = header.querySelector(".table-sort");
    if (!button) {
      button = document.createElement("button");
      button.type = "button";
      button.className = "table-sort";
      const arrow = document.createElement("span");
      arrow.setAttribute("aria-hidden", "true");
      button.append(header.textContent.trim(), arrow);
      header.replaceChildren(button);
    }
    const key = header.dataset.sortKey ?? String(index);
    button.onclick = () => {
      state.key = key;
      state.direction = header.getAttribute("aria-sort") === "ascending" ? "descending" : "ascending";
      apply();
      onSort?.();
    };
    return {button, header, index, key};
  }).filter(Boolean);

  function apply() {
    for (const {button, header, key} of buttons) {
      if (key === state.key) header.setAttribute("aria-sort", state.direction);
      else header.removeAttribute("aria-sort");
      button.lastElementChild.textContent = key !== state.key ? ""
        : state.direction === "ascending" ? " ▲" : " ▼";
    }
    const active = buttons.find(entry => entry.key === state.key);
    if (!active || onSort) return;
    const sign = state.direction === "ascending" ? 1 : -1;
    for (const body of table.tBodies) {
      const rows = Array.from(body.rows);
      if (rows.length < 2) continue;
      const read = row => {
        const cell = row.cells[active.index];
        return cell?.dataset.sortValue ?? cell?.textContent.trim() ?? "";
      };
      rows.sort((first, second) => {
        const a = read(first);
        const b = read(second);
        if (active.header.dataset.sortType === "number") {
          if (a === "" || b === "") return Number(a === "") - Number(b === "");
          return sign * (Number(a) - Number(b));
        }
        return sign * tableCollator.compare(a, b);
      });
      body.append(...rows);
    }
  }

  apply();
}
