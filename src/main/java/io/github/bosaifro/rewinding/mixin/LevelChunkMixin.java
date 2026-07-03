// Captures server-side block state changes from level chunks.

package io.github.bosaifro.rewinding.mixin;

import io.github.bosaifro.rewinding.RewindingState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void rewinding$recordChange(BlockPos pos, BlockState newState, int flags,
                                         CallbackInfoReturnable<BlockState> cir) {
        BlockState old = cir.getReturnValue();
        if (old == null || old == newState) return;
        Level level = ((LevelChunk) (Object) this).getLevel();
        if (!(level instanceof ServerLevel serverLevel)) return;
        RewindingState st = RewindingState.get(serverLevel.getServer());
        if (st != null) st.log().record(serverLevel, pos.immutable(), old, newState);
    }
}
