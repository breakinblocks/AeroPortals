package com.breakinblocks.aeroportals.registry;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.WarpDriveMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, AeroPortals.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<WarpDriveMenu>> WARP_DRIVE =
            MENUS.register("portal_controller", () -> IMenuTypeExtension.create(WarpDriveMenu::new));

    private ModMenus() {}
}
