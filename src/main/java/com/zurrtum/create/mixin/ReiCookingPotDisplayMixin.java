package com.zurrtum.create.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.shedaniel.rei.api.common.entry.EntryIngredient;
import net.minecraft.world.item.ItemStackTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "vectorwing.farmersdelight.integration.rei.display.CookingPotDisplay")
public class ReiCookingPotDisplayMixin {
    // The second conversion is the optional container, absent for dumplings and cabbage rolls.
    @WrapOperation(
        method = "<init>(Lnet/minecraft/world/item/crafting/RecipeHolder;)V",
        at = @At(value = "INVOKE", ordinal = 1,
            target = "Lme/shedaniel/rei/api/common/util/EntryIngredients;of(Lnet/minecraft/world/item/ItemStackTemplate;)Lme/shedaniel/rei/api/common/entry/EntryIngredient;")
    )
    private static EntryIngredient create$optionalContainer(ItemStackTemplate container, Operation<EntryIngredient> of) {
        return container == null ? EntryIngredient.empty() : of.call(container);
    }
}
