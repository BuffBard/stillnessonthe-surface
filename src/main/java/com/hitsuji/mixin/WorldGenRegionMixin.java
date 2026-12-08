package com.hitsuji.mixin;

import com.hitsuji.world.VoidWorldBoundary;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {

    @Inject(
            method = "setBlock",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stillness$preventOutsideBlockPlacement(
            BlockPos pos,
            BlockState blockState,
            int updateFlags,
            int updateLimit,
            CallbackInfoReturnable<Boolean> cir
    ) {
        WorldGenLevel level = (WorldGenLevel) (Object) this;

        if (!VoidWorldBoundary.isBlockInsidePlayableArea(pos,level)) {
            cir.setReturnValue(false);
        }
    }
}