function initializeCoreMod() {
    return {
        areas_hint_worldgen_mobs: {
            target: {type: 'CLASS', name: 'net.minecraft.world.gen.WorldGenRegion'},
            transformer: function (node) {
                var asm = Java.type('org.objectweb.asm.Opcodes');
                var lists = Java.type('org.objectweb.asm.tree.InsnList');
                var label = Java.type('org.objectweb.asm.tree.LabelNode');
                var variable = Java.type('org.objectweb.asm.tree.VarInsnNode');
                var call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
                var jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
                var instruction = Java.type('org.objectweb.asm.tree.InsnNode');
                var frame = Java.type('org.objectweb.asm.tree.FrameNode');
                for (var i = 0; i < node.methods.size(); i++) {
                    var method = node.methods.get(i);
                    // 两个发行版均使用相同的 SRG 方法，开发环境映射为 addEntity。
                    if ((method.name == 'func_217376_c' || method.name == 'addEntity')
                            && method.desc == '(Lnet/minecraft/entity/Entity;)Z') {
                        var allow = new label();
                        var guard = new lists();
                        guard.add(new variable(asm.ALOAD, 1));
                        guard.add(new call(asm.INVOKESTATIC, 'areahint/classic/fml/ClassicForgeMod',
                            'blocksWorldGenSpawn', '(Lnet/minecraft/entity/Entity;)Z', false));
                        guard.add(new jump(asm.IFEQ, allow));
                        guard.add(new instruction(asm.ICONST_0));
                        guard.add(new instruction(asm.IRETURN));
                        guard.add(allow);
                        guard.add(new frame(asm.F_SAME, 0, null, 0, null));
                        method.instructions.insert(guard);
                        return node;
                    }
                }
                throw new Error('WorldGenRegion.addEntity(Entity) missing');
            }
        }
    };
}
