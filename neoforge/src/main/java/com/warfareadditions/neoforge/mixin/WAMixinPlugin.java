package com.warfareadditions.neoforge.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Applies SBW-version-specific mixins only when their target methods exist. It reads the target's bytecode, so it
 * works for any SBW version without hardcoding version numbers. A missing optional target is logged and skipped
 * (fail soft) instead of crashing the game.
 */
public class WAMixinPlugin implements IMixinConfigPlugin {
    private static final String VEHICLE_SHOOT = "vehicleShoot";
    private static final Map<String, String[]> REQUIRED = Map.of(
            "VehicleShootFinalMixin", new String[]{
                    "(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;)V"},
            "VehicleShoot0892Mixin", new String[]{
                    "(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;Lnet/minecraft/world/phys/Vec3;)V",
                    "(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;Ljava/util/UUID;Lnet/minecraft/world/phys/Vec3;)V"});

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        String[] descriptors = REQUIRED.get(simple);
        if (descriptors == null) return true;
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(targetClassName.replace('.', '/'));
            for (String desc : descriptors) {
                if (!hasMethod(node, VEHICLE_SHOOT, desc)) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (m.name.equals(name) && m.desc.equals(desc)) return true;
        }
        return false;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
