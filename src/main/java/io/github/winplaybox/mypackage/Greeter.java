package io.github.winplaybox.mypackage;

/** Replace this class with the package's real API. */
public final class Greeter {
    private Greeter() {}

    /**
     * Returns a greeting for {@code name}.
     *
     * @param name who to greet
     * @return the greeting
     * @throws IllegalArgumentException if {@code name} is blank
     */
    public static String greet(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be empty");
        }
        return "Hello, " + name + "!";
    }
}
