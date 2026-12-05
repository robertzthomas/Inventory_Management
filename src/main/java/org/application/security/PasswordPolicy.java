package org.application.security;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public final class PasswordPolicy {

    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    private static final Pattern NUMBER = Pattern.compile("\\p{Nd}");
    private static final Pattern SPECIAL = Pattern.compile("[\\p{P}\\p{S}]");

    private PasswordPolicy() {
    }

    public static void validate(String password) {
        if (password == null || password.codePointCount(0, password.length()) < 12
                || !LETTER.matcher(password).find() || !NUMBER.matcher(password).find()
                || !SPECIAL.matcher(password).find()) {
            throw new IllegalArgumentException(
                    "Use at least 12 characters, including a letter, a number, and a special character");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must be no longer than 72 UTF-8 bytes");
        }
    }
}
