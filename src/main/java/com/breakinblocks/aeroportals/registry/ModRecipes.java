package com.breakinblocks.aeroportals.registry;

import com.breakinblocks.aeroportals.warp.ControllerUpgradeRecipe;
import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.warp.WarpFuelRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModRecipes {
    static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, AeroPortals.MOD_ID);
    static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS = DeferredRegister.create(Registries.RECIPE_SERIALIZER, AeroPortals.MOD_ID);

    public static final DeferredHolder<RecipeType<?>, RecipeType<WarpFuelRecipe>> WARP_FUEL =
            TYPES.register("warp_fuel", RecipeType::simple);
    public static final DeferredHolder<RecipeSerializer<?>, WarpFuelRecipe.Serializer> WARP_FUEL_SERIALIZER =
            SERIALIZERS.register("warp_fuel", WarpFuelRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, ControllerUpgradeRecipe.Serializer> CONTROLLER_UPGRADE_SERIALIZER =
            SERIALIZERS.register("controller_upgrade", ControllerUpgradeRecipe.Serializer::new);

    private ModRecipes() {}
}
