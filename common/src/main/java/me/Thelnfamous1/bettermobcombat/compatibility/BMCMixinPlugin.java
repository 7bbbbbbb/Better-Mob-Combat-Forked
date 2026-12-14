package me.Thelnfamous1.bettermobcombat.compatibility;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public class BMCMixinPlugin implements IMixinConfigPlugin {
    private static final String SPELL_ENGINE_MIXINS = ".mixin.compat.spellengine.";
    private static final String SPELL_ENGINE_ID = "spell_engine";
    private static final String SPELL_ENGINE_CLASS = "net/spell_engine/internals/casting/SpellCaster.class";

    private boolean spellEngineLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        this.spellEngineLoaded = isModPresent(SPELL_ENGINE_ID, SPELL_ENGINE_CLASS);
    }

    static boolean isModPresent(String modId, String classResource) {
        Boolean fabric = askFabric(modId);
        if (fabric != null) {
            return fabric;
        }
        Boolean neoForge = askNeoForge(modId);
        if (neoForge != null) {
            return neoForge;
        }
        // Unknown loader: look for a class of the mod instead
        ClassLoader loader = BMCMixinPlugin.class.getClassLoader();
        return loader != null && loader.getResource(classResource) != null;
    }

    private static Boolean askFabric(String modId) {
        try {
            Class<?> loaderClass = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object loader = loaderClass.getMethod("getInstance").invoke(null);
            return (Boolean) loaderClass.getMethod("isModLoaded", String.class).invoke(loader, modId);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static Boolean askNeoForge(String modId) {
        try {
            Class<?> listClass = Class.forName("net.neoforged.fml.loading.LoadingModList");
            Object list = listClass.getMethod("get").invoke(null);
            if (list == null) {
                return null;
            }
            return listClass.getMethod("getModFileById", String.class).invoke(list, modId) != null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.contains(SPELL_ENGINE_MIXINS)) {
            return this.spellEngineLoaded;
        }
        return true;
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
