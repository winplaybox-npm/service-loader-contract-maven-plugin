package io.github.winplaybox.serviceloader.internal;

/** Validation and conversion of Java binary names such as {@code com.acme.Outer$Inner}. */
public final class BinaryNames {
    private BinaryNames() {
    }

    /** Whether {@code name} is a dot-separated sequence of Java identifiers. */
    public static boolean isValid(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        int start = 0;
        while (true) {
            int dot = name.indexOf('.', start);
            int end = dot < 0 ? name.length() : dot;
            if (!isIdentifier(name, start, end)) {
                return false;
            }
            if (dot < 0) {
                return true;
            }
            start = dot + 1;
        }
    }

    private static boolean isIdentifier(String s, int start, int end) {
        if (start >= end) {
            return false;
        }
        int cp = s.codePointAt(start);
        if (!Character.isJavaIdentifierStart(cp)) {
            return false;
        }
        for (int i = start + Character.charCount(cp); i < end; i += Character.charCount(cp)) {
            cp = s.codePointAt(i);
            if (!Character.isJavaIdentifierPart(cp) || Character.isIdentifierIgnorable(cp)) {
                return false;
            }
        }
        return true;
    }

    /** {@code com/acme/Foo} to {@code com.acme.Foo}. */
    public static String fromInternal(String internal) {
        return internal.replace('/', '.');
    }

    /** {@code com.acme.Foo} to {@code com/acme/Foo}. */
    public static String toInternal(String binary) {
        return binary.replace('.', '/');
    }

    /** Package part of a binary name, or {@code ""} for the unnamed package. */
    public static String packageOf(String binary) {
        int dot = binary.lastIndexOf('.');
        return dot < 0 ? "" : binary.substring(0, dot);
    }

    /** Whether {@code binary} lives in {@code pkg} or one of its sub-packages. */
    public static boolean inPackage(String binary, String pkg) {
        String own = packageOf(binary);
        return own.equals(pkg) || own.startsWith(pkg + ".");
    }
}
