package com.zurrtum.create.mixin;

import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.plugin.common.displays.brewing.DefaultBrewingDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.UnaryOperator;

@Mixin(DefaultBrewingDisplay.class)
public class ReiBrewingDisplayMixin {
    private static final String INGREDIENT = "Lme/shedaniel/rei/api/common/entry/EntryIngredient;";

    // REI #2104: Fabric strips EntryStack.tooltip on dedicated servers. Copy the input,
    // reagent and output as usual; the client decorates them when decoding the display.
    @ModifyArg(
        method = "<init>(" + INGREDIENT + INGREDIENT + INGREDIENT + ")V",
        at = @At(value = "INVOKE", target = INGREDIENT + "map(Ljava/util/function/UnaryOperator;)" + INGREDIENT),
        require = 3
    )
    private UnaryOperator<EntryStack<?>> create$copyWithoutTooltip(UnaryOperator<EntryStack<?>> decorate) {
        return EntryStack::copy;
    }
}
