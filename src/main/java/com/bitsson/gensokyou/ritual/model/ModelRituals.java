package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.Gensokyou;
import com.bitsson.gensokyou.block.RitualCoreBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import java.util.*;

/** One startup-frozen authority. Resource decoding cannot force DeferredHolder.get() or client loading. */
@EventBusSubscriber(modid = Gensokyou.MODID)
public final class ModelRituals {
    private static final class Holder {
        static final ModelRitualRegistry REGISTRY = create();
        private static ModelRitualRegistry create() {
            var registry = new ModelRitualRegistry(ModelRitualLayoutLoader::read);
            BuiltinModelRituals.definitions().forEach(registry::register);
            return registry.freeze();
        }
    }
    public static ModelRitualRegistry registry() { return Holder.REGISTRY; }
    static ModelRitualLayout current(String anchor, int level) { return Objects.requireNonNull(registry().at(ResourceLocation.parse(anchor), level), "Unsupported model level " + anchor + "/" + level); }

    @SubscribeEvent public static void setup(FMLCommonSetupEvent event) { event.enqueueWork(ModelRituals::validateRegisteredContent); }

    public static void validateRegisteredContent() {
        for (var definition : registry().definitions()) {
            for (var role : ModelRitualDefinition.Role.values()) {
                var id = definition.roles().block(role);
                if (!BuiltInRegistries.BLOCK.containsKey(id)) throw new IllegalStateException("Missing model block " + id + " for " + definition.id() + " from " + definition.source());
            }
            for (var layout : registry().layouts(definition.id())) {
                var state = BuiltInRegistries.BLOCK.get(definition.roles().anchor()).defaultBlockState();
                if (!state.hasProperty(RitualCoreBlock.TIER) || !RitualCoreBlock.TIER.getPossibleValues().contains(layout.level()))
                    throw new IllegalStateException("Invalid anchor tier " + layout.id() + " from " + definition.source());
                var item = registry().item(layout.id());
                if (!BuiltInRegistries.ITEM.containsKey(item)) throw new IllegalStateException("Missing model core item " + item + " for " + layout.id() + " from " + definition.source());
            }
        }
    }

    private ModelRituals() {}
}
