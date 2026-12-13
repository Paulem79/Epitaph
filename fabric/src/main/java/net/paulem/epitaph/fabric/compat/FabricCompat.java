package net.paulem.epitaph.fabric.compat;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.item.component.SwingAnimation;

public final class FabricCompat {
    private FabricCompat() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> requireOp(LiteralArgumentBuilder<CommandSourceStack> command) {
        return command.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
    }

    public static void destroyBlock(ServerLevel level, BlockPos pos, Entity breaker) {
        level.destroyBlock(pos, false, breaker, 512);
    }

    public static boolean isSwinging(LivingEntity entity) {
        return entity.isSwinging();
    }

    public static void swing(LivingEntity entity, boolean offHand) {
        entity.swing(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
    }

    public static boolean hasTag(Entity entity, String tag) {
        return entity.entityTags().contains(tag);
    }

    public static long chunkKey(int chunkX, int chunkZ) {
        return ChunkPos.pack(chunkX, chunkZ);
    }
}
