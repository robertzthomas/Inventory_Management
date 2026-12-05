(() => {
  bindPasswordPolicy(document.getElementById("password"));
  const input = document.getElementById("inviteToken");
  const fragment = window.location.hash.slice(1);
  if (fragment) {
    history.replaceState(null, "", location.pathname);
    if (/^[A-Za-z0-9_-]{43}$/.test(fragment)) input.value = fragment;
  }
  if (/^[A-Za-z0-9_-]{43}$/.test(input.value)) {
    document.getElementById("acceptInvite").disabled = false;
    return;
  }

  const error = document.getElementById("invitationError");
  error.textContent ||= "Open the complete link from your email.";
  error.hidden = false;
  document.getElementById("inviteAcceptanceForm").hidden = true;
})();
