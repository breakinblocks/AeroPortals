package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.registry.ModDataComponents;
import com.breakinblocks.aeroportals.registry.ModRecipes;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

public final class ControllerUpgradeRecipe extends ShapedRecipe {
    private ControllerUpgradeRecipe(ShapedRecipe base) {
        super(base.getGroup(), base.category(), base.pattern, base.getResultItem(RegistryAccess.EMPTY), base.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        ItemStack result = super.assemble(input, registries);
        for (ItemStack stack : input.items()) {
            var stored = stack.get(ModDataComponents.STORED_POWER.get());
            if (stored != null) result.set(ModDataComponents.STORED_POWER.get(), stored);
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.CONTROLLER_UPGRADE_SERIALIZER.get();
    }

    public static final class Serializer implements RecipeSerializer<ControllerUpgradeRecipe> {
        private static final MapCodec<ControllerUpgradeRecipe> CODEC = ShapedRecipe.Serializer.CODEC.xmap(ControllerUpgradeRecipe::new, recipe -> recipe);
        private static final StreamCodec<RegistryFriendlyByteBuf, ControllerUpgradeRecipe> STREAM_CODEC =
                ShapedRecipe.Serializer.STREAM_CODEC.map(ControllerUpgradeRecipe::new, recipe -> recipe);

        @Override
        public MapCodec<ControllerUpgradeRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ControllerUpgradeRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
