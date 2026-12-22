package dev.aicompanion.client;

/**
 * The check of a provider key before it becomes an HTTP header. The JDK refuses a header value with a character such as a
 * zero-width space or a Cyrillic letter by throwing an exception that quotes the whole value: the key would go to the chat,
 * latest.log and the crash report.
 */
final class ProviderKey {
    private ProviderKey() { }

    static boolean valid(String key) {
        return !key.isEmpty() && key.chars().allMatch(character -> character >= 33 && character <= 126);
    }

    /** Names the service only, never the key. */
    static IllegalStateException refused(String service) {
        return new IllegalStateException("Проверь ключ " + service
                + " в настройках мода: он пустой или в нём лишний символ — пробел, русская буква, перенос строки.");
    }
}
