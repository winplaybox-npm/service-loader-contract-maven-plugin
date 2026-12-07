package io.github.winplaybox.serviceloader.internal;

import java.util.List;
import org.objectweb.asm.Opcodes;

/**
 * What the analysis needs to know about one class, read from its class file only.
 *
 * @param name                 binary name
 * @param access               class access flags, with the InnerClasses flags for nested classes
 * @param superName            binary name of the superclass, or {@code null} for {@code java.lang.Object} and modules
 * @param interfaces           binary names of directly implemented interfaces
 * @param nested               whether the class is a member, local or anonymous class
 * @param staticNested         whether a nested class is a static member class
 * @param publicNoArgConstructor whether a public no-argument constructor is declared
 * @param providerMethodReturn return type of {@code public static provider()}, {@code ""} if it returns a
 *                             primitive or array, or {@code null} if there is no such method
 */
public record ClassModel(
        String name,
        int access,
        String superName,
        List<String> interfaces,
        boolean nested,
        boolean staticNested,
        boolean publicNoArgConstructor,
        String providerMethodReturn) {

    public boolean isPublic() {
        return (access & Opcodes.ACC_PUBLIC) != 0;
    }

    public boolean isInterface() {
        return (access & Opcodes.ACC_INTERFACE) != 0;
    }

    public boolean isAbstract() {
        return (access & Opcodes.ACC_ABSTRACT) != 0;
    }

    public boolean isEnum() {
        return (access & Opcodes.ACC_ENUM) != 0;
    }

    public boolean isTopLevelOrStaticNested() {
        return !nested || staticNested;
    }
}
