import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

/** 用 JDK 25 核对发布包直接引用的类、字段与方法，不启动 Minecraft。 */
public class CheckForgeLinks {
    private final List<String> prefixes;
    private final Map<String, JarFile> owners = new HashMap<>();
    private final Map<String, ClassModel> parsed = new HashMap<>();
    private final Set<String> checked = new HashSet<>();
    private final Set<String> missing = new TreeSet<>();
    private static final Pattern DESCRIPTOR_TYPE = Pattern.compile("L([^;]+);");

    private CheckForgeLinks(String prefixes) {
        this.prefixes = List.of(prefixes.split(","));
    }

    // 只解析实际用到的类；父类或接口可以来自其他命名空间的依赖。
    private ClassModel model(String name) throws IOException {
        if (parsed.containsKey(name)) return parsed.get(name);
        String path = name + ".class";
        JarFile owner = owners.get(path);
        try (var stream = owner == null ? ClassLoader.getPlatformClassLoader().getResourceAsStream(path)
                                        : owner.getInputStream(owner.getJarEntry(path))) {
            var model = stream == null ? null : ClassFile.of().parse(stream.readAllBytes());
            parsed.put(name, model);
            return model;
        }
    }

    private boolean scoped(String name) {
        return prefixes.stream().anyMatch(name::startsWith);
    }

    private void checkClass(String name) throws IOException {
        if (name.startsWith("[")) {
            checkDescriptor(name);
        } else if (scoped(name) && checked.add(name) && model(name) == null) {
            missing.add(name);
        }
    }

    private void checkDescriptor(String descriptor) throws IOException {
        var types = DESCRIPTOR_TYPE.matcher(descriptor);
        while (types.find()) checkClass(types.group(1));
    }

    private boolean declares(String owner, String name, String descriptor, Set<String> visited) throws IOException {
        if (!visited.add(owner)) return false;
        ClassModel type = model(owner);
        if (type == null) return false;
        if (descriptor.startsWith("(")) {
            for (var m : type.methods())
                if (m.methodName().equalsString(name) && m.methodType().equalsString(descriptor)) return true;
        } else {
            for (var f : type.fields())
                if (f.fieldName().equalsString(name) && f.fieldType().equalsString(descriptor)) return true;
        }
        if (name.equals("<init>")) return false;
        for (var iface : type.interfaces())
            if (declares(iface.asInternalName(), name, descriptor, visited)) return true;
        return type.superclass().isPresent()
                && declares(type.superclass().get().asInternalName(), name, descriptor, visited);
    }

    private void check(ClassModel type) throws IOException {
        for (var field : type.fields()) checkDescriptor(field.fieldType().stringValue());
        for (var method : type.methods()) checkDescriptor(method.methodType().stringValue());
        for (var entry : type.constantPool()) {
            if (entry instanceof ClassEntry c) checkClass(c.asInternalName());
            if (entry instanceof MemberRefEntry ref) {
                String owner = ref.owner().asInternalName();
                String name = ref.name().stringValue();
                String descriptor = ref.type().stringValue();
                checkDescriptor(descriptor);
                String id = owner + "." + name + ":" + descriptor;
                if (scoped(owner) && checked.add(id) && !declares(owner, name, descriptor, new HashSet<>()))
                    missing.add(id);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 3) throw new IllegalArgumentException(
                "java tools/CheckForgeLinks.java net/minecraftforge/,net/minecraft/ mod.jar target.jar [dependency.jar ...]");
        var checker = new CheckForgeLinks(args[0]);
        try (var mod = new JarFile(args[1])) {
            var jars = new ArrayList<JarFile>();
            try {
                for (int i = 2; i < args.length; i++) {
                    var jar = new JarFile(args[i]);
                    jars.add(jar);
                    jar.stream().filter(e -> e.getName().endsWith(".class"))
                            .forEach(e -> checker.owners.putIfAbsent(e.getName(), jar));
                }
                for (var entry : mod.stream().filter(e -> e.getName().startsWith("areahint/")
                        && e.getName().endsWith(".class")).toList()) {
                    try (var bytes = mod.getInputStream(entry)) {
                        checker.check(ClassFile.of().parse(bytes.readAllBytes()));
                    }
                }
            } finally {
                for (var jar : jars) jar.close();
            }
        }
        for (String item : checker.missing) System.err.println(item);
        System.out.printf("%s: %d references, %d unresolved%n", Path.of(args[1]).getFileName(),
                checker.checked.size(), checker.missing.size());
        if (checker.checked.isEmpty() || !checker.missing.isEmpty()) System.exit(1);
    }
}
