package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.registry.ModRecipes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import java.util.Optional;

public record WarpFuelRecipe(Optional<Ingredient> ingredient, Optional<SizedFluidIngredient> fluid, int units)
        implements Recipe<SingleRecipeInput> {
    public record Portion(int amount, int units) {}

    public static int unitsFor(Level level, ItemStack stack) {
        if (level == null || stack.isEmpty()) return 0;
        return level.getRecipeManager().getRecipeFor(ModRecipes.WARP_FUEL.get(), new SingleRecipeInput(stack), level)
                .map(holder -> holder.value().units()).orElse(0);
    }

    public static Portion portionFor(Level level, FluidStack stack) {
        if (level == null || stack.isEmpty()) return null;
        for (RecipeHolder<WarpFuelRecipe> holder : level.getRecipeManager().getAllRecipesFor(ModRecipes.WARP_FUEL.get())) {
            SizedFluidIngredient fluid = holder.value().fluid().orElse(null);
            if (fluid != null && fluid.ingredient().test(stack)) return new Portion(fluid.amount(), holder.value().units());
        }
        return null;
    }

    @Override
    public boolean matches(SingleRecipeInput input, Level level) {
        return this.ingredient.isPresent() && this.ingredient.get().test(input.item());
    }

    @Override
    public ItemStack assemble(SingleRecipeInput input, HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.WARP_FUEL_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return ModRecipes.WARP_FUEL.get();
    }

    public static final class Serializer implements RecipeSerializer<WarpFuelRecipe> {
        private static final MapCodec<WarpFuelRecipe> CODEC = RecordCodecBuilder.<WarpFuelRecipe>mapCodec(instance -> instance.group(
                Ingredient.CODEC_NONEMPTY.optionalFieldOf("ingredient").forGetter(WarpFuelRecipe::ingredient),
                SizedFluidIngredient.FLAT_CODEC.optionalFieldOf("fluid").forGetter(WarpFuelRecipe::fluid),
                ExtraCodecs.POSITIVE_INT.fieldOf("units").forGetter(WarpFuelRecipe::units)
        ).apply(instance, WarpFuelRecipe::new)).validate(recipe -> recipe.ingredient().isPresent() != recipe.fluid().isPresent()
                ? DataResult.success(recipe)
                : DataResult.error(() -> "A warp fuel needs either an ingredient or a fluid, not both"));

        private static final StreamCodec<RegistryFriendlyByteBuf, WarpFuelRecipe> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(Ingredient.CONTENTS_STREAM_CODEC), WarpFuelRecipe::ingredient,
                ByteBufCodecs.optional(SizedFluidIngredient.STREAM_CODEC), WarpFuelRecipe::fluid,
                ByteBufCodecs.VAR_INT, WarpFuelRecipe::units,
                WarpFuelRecipe::new);

        @Override
        public MapCodec<WarpFuelRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, WarpFuelRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
