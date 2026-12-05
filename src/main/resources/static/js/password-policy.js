function bindPasswordPolicy(input) {
  const validate = () => {
    const password = input.value;
    let message = "";
    if (password && ([...password].length < 12
        || !/\p{L}/u.test(password) || !/\p{Nd}/u.test(password) || !/[\p{P}\p{S}]/u.test(password))) {
      message = "Use at least 12 characters, including a letter, a number, and a special character.";
    } else if (new TextEncoder().encode(password).length > 72) {
      message = "Password must be no longer than 72 UTF-8 bytes.";
    }
    input.setCustomValidity(message);
  };

  input.addEventListener("input", validate);
  input.addEventListener("change", validate);
  validate();
}
