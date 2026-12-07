package io.github.winplaybox.serviceloader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.ModuleVisitor;
import org.objectweb.asm.Opcodes;

/** Generates class files and JARs for tests. Generated classes are never loaded. */
final class Fixtures {
    static final String MARKER = "slc.fixture.initialized";

    private Fixtures() {
    }

    static String internal(String binary) {
        return binary.replace('.', '/');
    }

    static byte[] iface(String name, String... supers) {
        ClassWriter cw = new ClassWriter(0);
        String[] s = new String[supers.length];
        for (int i = 0; i < supers.length; i++) {
            s[i] = internal(supers[i]);
        }
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT, internal(name), null, "java/lang/Object", s);
        cw.visitEnd();
        return cw.toByteArray();
    }

    static Builder cls(String name) {
        return new Builder(name);
    }

    static final class Builder {
        final String name;
        int access = Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER;
        String superName = "java.lang.Object";
        String[] interfaces = new String[0];
        Integer ctorAccess = Opcodes.ACC_PUBLIC;
        String providerReturn;
        boolean clinit = true;
        String outer;
        int innerAccess = -1;

        Builder(String name) {
            this.name = name;
        }

        Builder implementing(String... names) {
            interfaces = names;
            return this;
        }

        Builder extending(String name) {
            superName = name;
            return this;
        }

        Builder access(int value) {
            access = value;
            return this;
        }

        Builder ctor(Integer value) {
            ctorAccess = value;
            return this;
        }

        Builder providerMethod(String returnBinaryName) {
            providerReturn = returnBinaryName;
            return this;
        }

        Builder nestedIn(String outerName, int flags) {
            outer = outerName;
            innerAccess = flags;
            return this;
        }

        byte[] bytes() {
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            String[] ifs = new String[interfaces.length];
            for (int i = 0; i < ifs.length; i++) {
                ifs[i] = internal(interfaces[i]);
            }
            cw.visit(Opcodes.V1_8, access, internal(name), null, internal(superName), ifs);
            if (outer != null) {
                cw.visitInnerClass(internal(name), internal(outer), name.substring(name.lastIndexOf('$') + 1), innerAccess);
            }
            if (ctorAccess != null) {
                MethodVisitor mv = cw.visitMethod(ctorAccess, "<init>", "()V", null, null);
                mv.visitCode();
                mv.visitVarInsn(Opcodes.ALOAD, 0);
                mv.visitMethodInsn(Opcodes.INVOKESPECIAL, internal(superName), "<init>", "()V", false);
                mv.visitInsn(Opcodes.RETURN);
                mv.visitMaxs(0, 0);
                mv.visitEnd();
            }
            if (providerReturn != null) {
                String desc = providerReturn.equals("int") ? "()I" : "()L" + internal(providerReturn) + ";";
                MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "provider", desc, null, null);
                mv.visitCode();
                if (providerReturn.equals("int")) {
                    mv.visitInsn(Opcodes.ICONST_0);
                    mv.visitInsn(Opcodes.IRETURN);
                } else {
                    mv.visitInsn(Opcodes.ACONST_NULL);
                    mv.visitInsn(Opcodes.ARETURN);
                }
                mv.visitMaxs(0, 0);
                mv.visitEnd();
            }
            if (clinit) {
                MethodVisitor mv = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
                mv.visitCode();
                mv.visitLdcInsn(MARKER);
                mv.visitLdcInsn(name);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/System", "setProperty", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false);
                mv.visitInsn(Opcodes.POP);
                mv.visitTypeInsn(Opcodes.NEW, "java/lang/IllegalStateException");
                mv.visitInsn(Opcodes.DUP);
                mv.visitLdcInsn("fixture static initializer must never run");
                mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V", false);
                mv.visitInsn(Opcodes.ATHROW);
                mv.visitMaxs(0, 0);
                mv.visitEnd();
            }
            cw.visitEnd();
            return cw.toByteArray();
        }
    }

    static byte[] module(String name, List<String> uses, Map<String, List<String>> provides) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V9, Opcodes.ACC_MODULE, "module-info", null, null, null);
        ModuleVisitor mv = cw.visitModule(name, 0, null);
        mv.visitRequire("java.base", Opcodes.ACC_MANDATED, null);
        for (String u : uses) {
            mv.visitUse(internal(u));
        }
        provides.forEach((s, ps) -> mv.visitProvide(internal(s), ps.stream().map(Fixtures::internal).toArray(String[]::new)));
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    static String classPath(String binary) {
        return internal(binary) + ".class";
    }

    static byte[] text(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    static Map<String, byte[]> entries() {
        return new LinkedHashMap<>();
    }

    static Path jar(Path file, Map<String, byte[]> entries) throws IOException {
        Files.write(file, zip(entries));
        return file;
    }

    static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                ZipEntry entry = new ZipEntry(e.getKey());
                entry.setTime(0);
                zip.putNextEntry(entry);
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    static void write(OutputStream out, byte[] data) throws IOException {
        out.write(data);
    }
}
