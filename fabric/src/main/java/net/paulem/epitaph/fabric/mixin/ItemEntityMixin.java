package net.paulem.epitaph.fabric.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.paulem.epitaph.fabric.FabricEpitaph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No Fabric pickup event */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Unique
    private ItemStack epitaph$before;

    @Inject(method = "playerTouch", at = @At("HEAD"))
    private void epitaph$beforeTouch(Player player, CallbackInfo ci) {
        epitaph$before = ((ItemEntity) (Object) this).getItem().copy();
    }

    @Inject(method = "playerTouch", at = @At("RETURN"))
    private void epitaph$afterTouch(Player player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        // Full pickup: stack count restored
        int left = self.isRemoved() ? 0 : self.getItem().getCount();
        int picked = epitaph$before.getCount() - left;
        if (picked > 0 && player instanceof ServerPlayer serverPlayer) {
            FabricEpitaph.getInstance().onPickup(serverPlayer, epitaph$before.copyWithCount(picked));
        }
        epitaph$before = null;
    }
}
