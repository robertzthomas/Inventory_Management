function mountAccount(root, {request, writable, onProfileSaved}) {
  root.innerHTML = `
    <div class="page-head"><div><h1>Account</h1></div>
      <form method="post" action="/logout" data-sign-out>
        <button class="btn" type="submit">Sign out</button>
      </form>
    </div>
    <p role="status" data-loading>Loading account…</p>
    <div class="grid two-col account-grid" data-account-details hidden>
      <section class="card" aria-labelledby="profile-heading">
        <div class="card-head"><h2 id="profile-heading">Profile</h2></div>
        <form data-profile>
          <fieldset>
            <div class="form-grid">
              <div class="field"><label for="accountFirstName">First name</label>
                <input id="accountFirstName" name="firstName" maxlength="100" autocomplete="given-name" required ${writable ? "" : "readonly"}>
              </div>
              <div class="field"><label for="accountLastName">Last name</label>
                <input id="accountLastName" name="lastName" maxlength="100" autocomplete="family-name" required ${writable ? "" : "readonly"}>
              </div>
            </div>
            <dl class="account-identity">
              <dt>Sign-in name</dt><dd data-sign-in></dd>
              <dt>Organization</dt><dd data-organization></dd>
              <dt>Role</dt><dd data-role></dd>
            </dl>
            <p class="negative catalog-error" data-profile-error role="alert" hidden></p>
            <p class="subtle" data-profile-status role="status" hidden></p>
            ${writable ? '<div class="form-actions"><button class="btn primary" type="submit">Save profile</button></div>' : ""}
          </fieldset>
        </form>
      </section>
      <section class="card" aria-labelledby="password-heading" ${writable ? "" : "hidden"}>
        <div class="card-head"><h2 id="password-heading">Change password</h2></div>
        <form data-password>
          <fieldset>
            <p class="subtle" id="accountPasswordRules">Use at least 12 characters, including a letter, a number, and a special character such as ! or #. Changing your password signs you out of all sessions.</p>
            <input name="username" autocomplete="username" hidden readonly>
            <div class="form-grid">
              <div class="field full"><label for="accountCurrentPassword">Current password</label>
                <input id="accountCurrentPassword" name="currentPassword" type="password" autocomplete="current-password" maxlength="72" required>
              </div>
              <div class="field"><label for="accountNewPassword">New password</label>
                <input id="accountNewPassword" name="newPassword" aria-describedby="accountPasswordRules" type="password" autocomplete="new-password" minlength="12" maxlength="72" required>
              </div>
              <div class="field"><label for="accountConfirmPassword">Confirm new password</label>
                <input id="accountConfirmPassword" name="confirmPassword" type="password" autocomplete="new-password" minlength="12" maxlength="72" required>
              </div>
            </div>
            <p class="negative catalog-error" data-password-error role="alert" hidden></p>
            <div class="form-actions"><button class="btn primary" type="submit">Change password</button></div>
          </fieldset>
        </form>
      </section>
    </div>`;

  const get = name => root.querySelector(`[data-${name}]`);
  const profile = get("profile");
  const password = get("password");
  bindPasswordPolicy(password.elements.newPassword);
  const csrf = document.querySelector('meta[name="_csrf"]')?.content;
  if (csrf) {
    const token = document.createElement("input");
    token.type = "hidden";
    token.name = "_csrf";
    token.value = csrf;
    get("sign-out").append(token);
  } else {
    get("sign-out").querySelector("button").disabled = true;
  }

  function feedback(target, message = "") {
    const element = get(target);
    element.textContent = message;
    element.hidden = !message;
  }

  function showProfile(account) {
    profile.elements.firstName.value = account.firstName || "";
    profile.elements.lastName.value = account.lastName || "";
    password.elements.username.value = account.signIn;
    get("sign-in").textContent = account.signIn;
    get("organization").textContent = account.organization;
    get("role").textContent = account.role;
  }

  async function perform(kind, operation) {
    const fieldset = get(kind).querySelector("fieldset");
    if (fieldset.disabled) return;
    feedback(kind + "-error");
    fieldset.disabled = true;
    try {
      await operation();
    } catch (error) {
      feedback(kind + "-error", error.message);
    } finally {
      fieldset.disabled = false;
    }
  }

  profile.onsubmit = event => {
    event.preventDefault();
    const values = {
      firstName: profile.elements.firstName.value.trim(),
      lastName: profile.elements.lastName.value.trim()
    };
    feedback("profile-status");
    perform("profile", async () => {
      const saved = await request("/api/account", "PUT", values);
      showProfile(saved);
      onProfileSaved(saved);
      feedback("profile-status", "Profile saved.");
    });
  };

  password.onsubmit = event => {
    event.preventDefault();
    const values = Object.fromEntries(new FormData(password));
    delete values.username;
    if (values.newPassword !== values.confirmPassword) {
      feedback("password-error", "New passwords must match.");
      password.elements.confirmPassword.focus();
      return;
    }
    perform("password", async () => {
      await request("/api/account/password", "POST", values);
      password.reset();
      window.location.assign("/login?passwordChanged");
    });
  };

  request("/api/account").then(account => {
    showProfile(account);
    get("loading").hidden = true;
    get("account-details").hidden = false;
  }).catch(error => { get("loading").textContent = error.message; });
}
