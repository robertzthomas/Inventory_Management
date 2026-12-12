function createUserManagement({ request, currentUserId, canWriteInScope, notify }) {
  const roles = {
    ADMIN: "Organization Administrator",
    MANAGER: "Warehouse Manager",
    OPERATOR: "Warehouse Operator",
    VIEWER: "Viewer"
  };

  return function mount(container) {
    const writable = canWriteInScope();
    container.innerHTML = `
      <div class="page-head"><div><h1>Users</h1></div>
        <div class="head-actions">
          <label><input type="checkbox" data-show-removed> Show removed users</label>
          <button type="button" class="btn" data-refresh>Refresh</button>
        </div>
      </div>
      <p class="negative catalog-error" role="alert" hidden></p>
      <div class="card table-wrap">
        <p data-status role="status">Loading users…</p>
        <table aria-label="Organization users" hidden>
          <thead><tr>
            <th scope="col">Name</th><th scope="col">Email</th><th scope="col">Role</th>
            <th scope="col">Membership</th><th scope="col">Account</th><th scope="col">Actions</th>
          </tr></thead>
          <tbody></tbody>
        </table>
      </div>
      <section class="card" style="margin-top:16px" aria-labelledby="invite-heading">
        ${writable ? `<h2>Invite a user</h2>
        <form data-invite>
          <div class="form-grid">
            <label class="field"><span>Email</span>
              <input type="email" name="email" maxlength="255" autocomplete="off" required>
            </label>
            <label class="field"><span>Role</span>
              <select name="role">${Object.entries(roles).reverse().map(([key, label]) =>
                `<option value="${key}">${label}</option>`).join("")}</select>
            </label>
          </div>
          <div class="form-actions"><button type="submit" class="btn primary">Send invitation</button></div>
        </form>` : ""}
        <h3 id="invite-heading">Invitations</h3>
        <div data-invitations></div>
      </section>`;
    const table = container.querySelector("table");
    const body = table.querySelector("tbody");
    const status = container.querySelector("[data-status]");
    const errorBox = container.querySelector('[role="alert"]');
    const refresh = container.querySelector("[data-refresh]");
    const showRemoved = container.querySelector("[data-show-removed]");
    const inviteForm = container.querySelector("[data-invite]");
    const inviteList = container.querySelector("[data-invitations]");
    let busy = false;
    let users = [];
    const sort = {};

    inviteForm?.addEventListener("submit", event => {
      event.preventDefault();
      const payload = Object.fromEntries(new FormData(inviteForm));
      payload.email = payload.email.trim();
      perform(async () => {
        try {
          await request("/api/users/invitations", "POST", payload);
          inviteForm.reset();
          notify("Invitation sent.");
        } finally {
          await loadInvitations();
        }
      });
    });
    refresh.addEventListener("click", load);
    showRemoved.addEventListener("change", renderUsers);
    load();

    async function load() {
      if (busy) return;
      await perform(async () => {
        users = await request("/api/users");
        renderUsers();
        await loadInvitations();
      });
      if (!errorBox.hidden && table.hidden) status.hidden = true;
    }

    async function loadInvitations() {
      try {
        const invitations = await request("/api/users/invitations");
        const items = document.createElement("ul");
        for (const invitation of invitations) {
          const item = document.createElement("li");
          item.style.marginBottom = "8px";
          const expires = new Date(invitation.expiresAt).toLocaleString();
          const info = document.createElement("span");
          info.textContent = `${invitation.email} · ${invitation.role} · ${invitation.status}`
            + (invitation.status === "Pending" ? ` · Expires ${expires}` : "");
          item.append(info);
          if (writable && invitation.status === "Pending") {
            const revoke = makeButton("Revoke");
            revoke.style.marginInlineStart = "8px";
            revoke.onclick = () => perform(async () => {
              await request(`/api/users/invitations/${invitation.id}/revoke`, "PATCH");
              await loadInvitations();
              notify("Invitation revoked.");
            });
            item.append(revoke);
          }
          items.append(item);
        }
        inviteList.replaceChildren();
        if (invitations.length) inviteList.append(items);
        else inviteList.textContent = "No invitations yet.";
      } catch {
        inviteList.textContent = "Unable to load invitations. Use Refresh to try again.";
      }
    }

    function renderUsers() {
      const visible = users.filter(user => showRemoved.checked || !user.removedAt);
      body.replaceChildren(...visible.map(renderUser));
      status.textContent = visible.length ? "" : "No organization users found.";
      status.hidden = visible.length > 0;
      table.hidden = !visible.length;
      sortableTable(table, sort);
    }

    function renderUser(user) {
      const row = document.createElement("tr");
      const self = user.id === currentUserId;
      const removed = Boolean(user.removedAt);
      const name = [user.firstName, user.lastName].filter(Boolean).join(" ");
      row.insertCell().textContent = self ? `${name} (you)` : name;
      row.insertCell().textContent = user.email;

      const roleCell = row.insertCell();
      roleCell.dataset.sortValue = user.role;
      if (!writable || self || removed) {
        roleCell.textContent = user.role;
      } else {
        const select = document.createElement("select");
        select.setAttribute("aria-label", `Role for ${user.email}`);
        const currentRole = Object.keys(roles).find(key => roles[key] === user.role);
        if (!currentRole) select.add(new Option(user.role, ""));
        for (const [key, label] of Object.entries(roles)) select.add(new Option(label, key));
        select.value = currentRole || "";

        const save = makeButton("Save role");
        save.disabled = true;
        select.onchange = () => { save.disabled = !select.value || select.value === currentRole; };
        save.onclick = () => change(row, user.id, "role", { role: select.value }, "Role updated.");
        const controls = document.createElement("div");
        controls.className = "filters";
        controls.append(select, save);
        roleCell.append(controls);
      }

      row.insertCell().textContent = removed ? "Removed" : (user.membershipActive ? "Active" : "Inactive");
      row.insertCell().textContent = user.accountEnabled ? "Enabled" : "Disabled";
      const actions = row.insertCell();
      if (!writable || self || removed) {
        actions.textContent = "—";
      } else {
        const toggle = makeButton(user.membershipActive ? "Deactivate" : "Activate");
        toggle.disabled = !user.membershipActive && !user.accountEnabled;
        toggle.onclick = () => change(row, user.id,
          user.membershipActive ? "deactivate" : "activate", undefined,
          user.membershipActive ? "Membership deactivated." : "Membership activated.");
        const remove = makeButton("Remove user");
        remove.classList.add("negative");
        remove.onclick = async () => {
          if (!window.confirm(`Remove ${user.email} from this organization? Their access will end and their activity history will be kept.`)) return;
          await perform(async () => {
            const updated = await request(`/api/users/${user.id}`, "DELETE");
            saveUser(updated);
            renderUsers();
            notify("User removed from the organization.");
          });
          if (!remove.isConnected) showRemoved.focus();
        };
        const controls = document.createElement("div");
        controls.className = "filters";
        controls.append(toggle, remove);
        actions.append(controls);
      }
      return row;
    }

    function makeButton(label) {
      const button = document.createElement("button");
      button.className = "btn";
      button.type = "button";
      button.textContent = label;
      return button;
    }

    function saveUser(updated) {
      users = users.map(user => user.id === updated.id ? updated : user);
    }

    function change(row, userId, action, payload, message) {
      return perform(async () => {
        const updated = await request(`/api/users/${userId}/${action}`, "PATCH", payload);
        saveUser(updated);
        const replacement = renderUser(updated);
        row.replaceWith(replacement);
        sortableTable(table, sort);
        replacement.querySelector("select")?.focus();
        notify(message);
      });
    }

    async function perform(operation) {
      if (busy) return;
      busy = true;
      const enabled = [...container.querySelectorAll("button:enabled, select:enabled, input:enabled")];
      for (const control of enabled) control.disabled = true;
      errorBox.textContent = "";
      errorBox.hidden = true;
      try {
        await operation();
      } catch (error) {
        errorBox.textContent = error.message;
        errorBox.hidden = false;
      } finally {
        for (const control of enabled) control.disabled = false;
        busy = false;
      }
    }
  };
}
