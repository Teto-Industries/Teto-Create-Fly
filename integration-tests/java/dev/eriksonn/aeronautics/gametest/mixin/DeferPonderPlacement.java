package dev.eriksonn.aeronautics.gametest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.entity.TestInstanceBlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TestInstanceBlockEntity.class)
abstract class DeferPonderPlacement {
    // Vanilla reserves and loads the original bounds. Only snapshot tests place
    // their blocks later, once all intersecting chunks are ready to tick.
    @WrapOperation(
            method = "placeStructure(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplate;placeInWorld(Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructurePlaceSettings;Lnet/minecraft/util/RandomSource;I)Z")
    )
    private boolean teto$deferSnapshot(StructureTemplate template, ServerLevelAccessor level, BlockPos origin,
                                       BlockPos pivot, StructurePlaceSettings settings, RandomSource random,
                                       int flags, Operation<Boolean> original) {
        var test = ((TestInstanceBlockEntity) (Object) this).test();
        if (test.isPresent() && test.get().identifier().getNamespace().equals("aeronautics-gametest")
                && test.get().identifier().getPath().startsWith("generated_ponder_game_tests_ponder_")) {
            return true;
        }
        return original.call(template, level, origin, pivot, settings, random, flags);
    }
}
