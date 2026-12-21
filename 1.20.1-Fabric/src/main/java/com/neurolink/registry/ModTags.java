package com.neurolink.registry;

import com.neurolink.NeuroLinkMod;
import net.minecraft.block.Block;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.util.Identifier;

/**
 * Datapack TagKeys controlling consciousness projection, projectile tracking, and remote block interaction.
 */
public final class ModTags {
    private ModTags() {
    }

    public static final class EntityTypes {
        public static final TagKey<EntityType<?>> PROJECTION_BLACKLIST = register("projection_blacklist");
        public static final TagKey<EntityType<?>> LIGHT_LINK_EXTRA = register("light_link_extra");
        public static final TagKey<EntityType<?>> ASSAULT_HIJACK_EXTRA = register("assault_hijack_extra");
        public static final TagKey<EntityType<?>> PROJECTILE_TRACKING_BLACKLIST = register("projectile_tracking_blacklist");

        private EntityTypes() {
        }

        private static TagKey<EntityType<?>> register(String path) {
            return TagKey.of(RegistryKeys.ENTITY_TYPE, new Identifier(NeuroLinkMod.MOD_ID, path));
        }
    }

    public static final class Blocks {
        public static final TagKey<Block> REMOTE_INTERACT_BLACKLIST = register("remote_interact_blacklist");
        public static final TagKey<Block> REMOTE_INTERACT_EXTRA = register("remote_interact_extra");

        private Blocks() {
        }

        private static TagKey<Block> register(String path) {
            return TagKey.of(RegistryKeys.BLOCK, new Identifier(NeuroLinkMod.MOD_ID, path));
        }
    }
}
