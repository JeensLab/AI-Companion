package dev.aicompanion.client;

/**
 * The check of a provider key before it becomes an HTTP header. The JDK refuses a header value with a character such as a
 * zero-width space or a Cyrillic letter by throwing an exception that quotes the whole value: the key would go to the chat,
 * latest.log and the crash report.
 */
final class ProviderKey {
    private ProviderKey() { }

    /** For a service: none of them gives a key with a space, so a mistyped one sends neither the recording nor the text. */
    static boolean valid(String key) {
        return !key.isEmpty() && key.chars().allMatch(character -> character >= 33 && character <= 126);
    }

    /** For the player's own model server, which may be started with a key such as «not needed». */
    static boolean validForOwnServer(String key) { return valid(key.replace(' ', '_')); }

    /** Names the service only, never the key. */
    static IllegalStateException refused(String service) {
        return new IllegalStateException("Проверь ключ " + service
                + " в настройках мода: он пустой или в нём лишний символ, например пробел, русская буква или невидимый знак.");
    }
}
