package com.zurrtum.create.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.zurrtum.create.client.foundation.utility.ControlsUtil;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

import static com.zurrtum.create.Create.MOD_ID;

public class AllKeys {
    public static final List<KeyMapping> ALL = new ArrayList<>();
    public static final Category CATEGORY = Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "binding"));
    public static final KeyMapping TOOL_MENU = register("toolmenu", InputConstants.KEY_LALT);
    public static final KeyMapping TOOLBELT = register("toolbelt", InputConstants.KEY_LALT);
    public static final KeyMapping ROTATE_MENU = register("rotate_menu", InputConstants.UNKNOWN.getValue());

    // 26.3 dispatches shared keys to every mapping; modifiers never consume clicks.
    public static final KeyMapping SHIFT_MODIFIER = register("shift_modifier", InputConstants.KEY_LSHIFT);
    public static final KeyMapping CTRL_MODIFIER = register("ctrl_modifier", InputConstants.KEY_LCONTROL);
    public static final KeyMapping ALT_MODIFIER = register("alt_modifier", InputConstants.KEY_LALT);

    public static boolean shiftDown() {
        return modifierDown(SHIFT_MODIFIER);
    }

    public static boolean ctrlDown() {
        return modifierDown(CTRL_MODIFIER);
    }

    public static boolean altDown() {
        return modifierDown(ALT_MODIFIER);
    }

    private static boolean modifierDown(KeyMapping mapping) {
        // Screens release gameplay mappings, so poll the bound keyboard or mouse button directly.
        return !mapping.isUnbound() && ControlsUtil.isActuallyPressed(mapping);
    }

    private static KeyMapping register(String name, int code) {
        KeyMapping key = new KeyMapping("create.keyinfo." + name, code, CATEGORY);
        ALL.add(key);
        return key;
    }

    public static void register() {
    }
}
