package io.github.winplaybox.serviceloader.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Reads class files with ASM. Classes are only parsed as data: they are never defined, loaded or
 * initialized, so no constructor or static initializer of the inspected code can run.
 */
public final class Bytecode {
    private static final int FLAGS = ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES;

    private Bytecode() {
    }

    /** Parses a class file; throws {@link IllegalArgumentException} for malformed or unsupported input. */
    public static ClassModel readClass(byte[] data) {
        try {
            ClassReader reader = new ClassReader(data);
            ClassCollector collector = new ClassCollector();
            reader.accept(collector, FLAGS);
            if (collector.name == null) {
                throw new IllegalArgumentException("class file has no name");
            }
            return collector.build();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("malformed class file (" + e.getClass().getSimpleName() + ")", e);
        }
    }

    /** Parses a {@code module-info.class}; throws {@link IllegalArgumentException} if it is not one. */
    public static ModuleModel readModule(byte[] data) {
        try {
            ClassReader reader = new ClassReader(data);
            ModuleCollector collector = new ModuleCollector();
            reader.accept(collector, FLAGS);
            if (collector.name == null) {
                throw new IllegalArgumentException("module-info.class has no Module attribute");
            }
            return new ModuleModel(collector.name, List.copyOf(collector.uses), collector.provides);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("malformed module-info.class (" + e.getClass().getSimpleName() + ")", e);
        }
    }

    private static final class ClassCollector extends ClassVisitor {
        String name;
        int access;
        String superName;
        List<String> interfaces = List.of();
        boolean nested;
        boolean staticNested;
        boolean ctor;
        String providerReturn;

        ClassCollector() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
            this.name = name;
            this.access = access;
            this.superName = superName;
            List<String> list = new ArrayList<>();
            if (interfaces != null) {
                for (String i : interfaces) {
                    list.add(BinaryNames.fromInternal(i));
                }
            }
            this.interfaces = List.copyOf(list);
        }

        @Override
        public void visitOuterClass(String owner, String methodName, String methodDescriptor) {
            nested = true;
        }

        @Override
        public void visitInnerClass(String innerName, String outerName, String simpleName, int innerAccess) {
            if (innerName.equals(name)) {
                nested = true;
                staticNested = outerName != null && simpleName != null && (innerAccess & Opcodes.ACC_STATIC) != 0;
                int keep = Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_ENUM | Opcodes.ACC_ANNOTATION;
                access = (access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED))
                        | (innerAccess & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED))
                        | (access & keep);
            }
        }

        @Override
        public MethodVisitor visitMethod(int access, String methodName, String descriptor, String signature, String[] exceptions) {
            boolean isPublic = (access & Opcodes.ACC_PUBLIC) != 0;
            if (isPublic && "<init>".equals(methodName) && "()V".equals(descriptor)) {
                ctor = true;
            } else if (isPublic && (access & Opcodes.ACC_STATIC) != 0 && "provider".equals(methodName) && descriptor.startsWith("()")) {
                Type ret = Type.getReturnType(descriptor);
                providerReturn = ret.getSort() == Type.OBJECT ? BinaryNames.fromInternal(ret.getInternalName()) : "";
            }
            return null;
        }

        ClassModel build() {
            return new ClassModel(
                    BinaryNames.fromInternal(name),
                    access,
                    superName == null ? null : BinaryNames.fromInternal(superName),
                    interfaces,
                    nested,
                    staticNested,
                    ctor,
                    providerReturn);
        }
    }

    private static final class ModuleCollector extends ClassVisitor {
        String name;
        final List<String> uses = new ArrayList<>();
        final Map<String, List<String>> provides = new LinkedHashMap<>();

        ModuleCollector() {
            super(Opcodes.ASM9);
        }

        @Override
        public ModuleVisitor visitModule(String moduleName, int access, String version) {
            this.name = moduleName;
            return new ModuleVisitor(Opcodes.ASM9) {
                @Override
                public void visitUse(String service) {
                    uses.add(BinaryNames.fromInternal(service));
                }

                @Override
                public void visitProvide(String service, String... providers) {
                    List<String> list = provides.computeIfAbsent(BinaryNames.fromInternal(service), k -> new ArrayList<>());
                    for (String p : providers) {
                        list.add(BinaryNames.fromInternal(p));
                    }
                }
            };
        }
    }
}
