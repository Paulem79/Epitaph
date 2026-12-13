package net.paulem.epitaph.fabric.loop;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public record FabricBlockSnapshot(BlockState state, List<ItemStack> contents) {
}
