package com.breakinblocks.aeroportals.compat.jei;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.registry.ModBlocks;
import com.breakinblocks.aeroportals.registry.ModRecipes;
import com.breakinblocks.aeroportals.warp.DimensionArtifacts;
import com.breakinblocks.aeroportals.warp.WarpFuelRecipe;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.breakinblocks.aeroportals.warp.WarpTrip;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@JeiPlugin
public final class AeroPortalsJeiPlugin implements IModPlugin {
    private static final int TEXT = 0xFF404040;
    private static final int WIDTH = 160;

    private static final RecipeType<WarpFuelRecipe> FUEL = RecipeType.create(AeroPortals.MOD_ID, "warp_fuel", WarpFuelRecipe.class);
    private static final RecipeType<ControllerPage> CONTROLLER = RecipeType.create(AeroPortals.MOD_ID, "portal_controller", ControllerPage.class);
    private static final RecipeType<StructurePage> STRUCTURE = RecipeType.create(AeroPortals.MOD_ID, "controller_structure", StructurePage.class);
    private static final RecipeType<DimensionArtifacts.Rule> ARTIFACT =
            RecipeType.create(AeroPortals.MOD_ID, "dimension_artifact", DimensionArtifacts.Rule.class);

    public record ControllerPage(WarpTier tier) {}

    public record StructurePage(WarpTier tier) {}

    private static Block core(WarpTier tier) {
        return tier == WarpTier.DIMENSIONAL ? ModBlocks.DIMENSIONAL_CORE.get() : ModBlocks.INTERDIMENSIONAL_CORE.get();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("jei.aeroportals." + key, args);
    }

    private static Component dimension(ResourceLocation id) {
        return WarpTrip.dimensionName(ResourceKey.create(Registries.DIMENSION, id));
    }

    private static List<WarpTier> enabledTiers() {
        return Arrays.stream(WarpTier.values()).filter(tier -> tier.config().enabled.get()).toList();
    }

    @Override
    public ResourceLocation getPluginUid() {
        return AeroPortals.id("jei");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new FuelCategory(gui), new ControllerCategory(gui), new StructureCategory(gui), new ArtifactCategory(gui));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        if (!AeroPortalsConfig.SPEC.isLoaded() || Minecraft.getInstance().level == null) return;
        List<WarpTier> tiers = enabledTiers();
        registration.addRecipes(CONTROLLER, tiers.stream().map(ControllerPage::new).toList());
        registration.addRecipes(STRUCTURE, tiers.stream().map(StructurePage::new).toList());
        if (!tiers.isEmpty()) registration.addRecipes(ARTIFACT, DimensionArtifacts.receivedRules());
        if (tiers.stream().anyMatch(tier -> tier.config().fuelEnabled.get())) {
            registration.addRecipes(FUEL, Minecraft.getInstance().level.getRecipeManager().getAllRecipesFor(ModRecipes.WARP_FUEL.get())
                    .stream().map(holder -> holder.value()).filter(AeroPortalsJeiPlugin::hasFuel).toList());
        }
    }

    private static boolean hasFuel(WarpFuelRecipe recipe) {
        return recipe.ingredient().map(ingredient -> !ingredient.hasNoItems()).orElse(true)
                && recipe.fluid().map(fluid -> fluid.getFluids().length > 0).orElse(true);
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (WarpTier tier : WarpTier.values()) {
            registration.addRecipeCatalyst(new ItemStack(core(tier)), CONTROLLER, STRUCTURE, FUEL, ARTIFACT);
        }
    }

    private static void write(IRecipeExtrasBuilder builder, List<Component> lines, int x, int y, int width, int height) {
        builder.addText(new ArrayList<FormattedText>(lines), width, height).setPosition(x, y).setColor(TEXT).setLineSpacing(1);
    }

    private static final class FuelCategory extends AbstractRecipeCategory<WarpFuelRecipe> {
        private FuelCategory(IGuiHelper gui) {
            super(FUEL, text("fuel"), gui.createDrawableItemLike(net.minecraft.world.item.Items.ENDER_PEARL), WIDTH, 46);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, WarpFuelRecipe recipe, IFocusGroup focuses) {
            var slot = builder.addInputSlot(4, 12).setStandardSlotBackground();
            recipe.ingredient().ifPresent(slot::addIngredients);
            recipe.fluid().ifPresent(fluid -> {
                slot.setFluidRenderer(fluid.amount(), false, 16, 16);
                for (var stack : fluid.getFluids()) slot.addFluidStack(stack.getFluid(), fluid.amount(), stack.getComponentsPatch());
            });
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, WarpFuelRecipe recipe, IFocusGroup focuses) {
            WarpDriveConfig config = enabledTiers().stream().map(WarpTier::config).filter(tier -> tier.fuelEnabled.get()).findFirst()
                    .orElse(AeroPortalsConfig.DIMENSIONAL_DRIVE);
            long example = (long) Math.ceil(config.fuelPerLoad.get() * 1.5 * (1 + 1000 / config.distanceReference.get()));
            write(builder, List.of(text("fuel.units", recipe.units()), text("fuel.example", example)), 28, 2, WIDTH - 28, 44);
        }
    }

    private static final class ControllerCategory extends AbstractRecipeCategory<ControllerPage> {
        private ControllerCategory(IGuiHelper gui) {
            super(CONTROLLER, text("controller"), gui.createDrawableItemLike(core(WarpTier.DIMENSIONAL)), WIDTH, 128);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, ControllerPage page, IFocusGroup focuses) {
            builder.addSlot(RecipeIngredientRole.CATALYST, 1, 1).addItemStack(new ItemStack(core(page.tier())));
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, ControllerPage page, IFocusGroup focuses) {
            WarpDriveConfig config = page.tier().config();
            List<Component> lines = new ArrayList<>();
            if (page.tier() == WarpTier.DIMENSIONAL) lines.add(text("controller.same"));
            else lines.add(text(config.sameDimensionAllowed() ? "controller.both" : "controller.other"));
            if (config.rotationEnabled.get() && ModList.get().isLoaded("create")) {
                lines.add(text("controller.rotation", Math.round(config.minRpm.get()), Math.round(config.baseStress.get()),
                        Math.round(config.stressPerThousandMass.get())));
            }
            if (config.fuelEnabled.get()) lines.add(text("controller.fuel", config.fuelPerLoad.get(), config.fuelCapacity.get()));
            if (config.feEnabled.get()) lines.add(text("controller.fe", config.feCostPerLoad.get(), config.feCapacity.get()));
            if (config.coilsEnabled.get()) {
                lines.add(text("controller.coils", Math.round(config.baseMass.get()), Math.round(config.massPerCoil.get())));
            }
            if (config.maxDistance.get() > 0) lines.add(text("controller.range", config.maxDistance.get()));
            write(builder, lines, 22, 1, WIDTH - 22, 127);
        }
    }

    private static final class StructureCategory extends AbstractRecipeCategory<StructurePage> {
        private StructureCategory(IGuiHelper gui) {
            super(STRUCTURE, text("structure"), gui.createDrawableItemLike(ModBlocks.CASING.get()), WIDTH, 60);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, StructurePage page, IFocusGroup focuses) {
            for (int cell = 0; cell < 9; cell++) {
                ItemLike part = cell == 4 ? core(page.tier()) : ModBlocks.CASING.get();
                builder.addInputSlot(2 + cell % 3 * 18, 4 + cell / 3 * 18).setStandardSlotBackground().addItemStack(new ItemStack(part));
            }
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, StructurePage page, IFocusGroup focuses) {
            write(builder, List.of(text("structure.parts"), text("structure.above")), 62, 3, WIDTH - 62, 57);
        }
    }

    private static final class ArtifactCategory extends AbstractRecipeCategory<DimensionArtifacts.Rule> {
        private ArtifactCategory(IGuiHelper gui) {
            super(ARTIFACT, text("artifact"), gui.createDrawableItemLike(net.minecraft.world.item.Items.ENDER_EYE), WIDTH, 52);
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, DimensionArtifacts.Rule rule, IFocusGroup focuses) {
            builder.addInputSlot(4, 18).setStandardSlotBackground().addIngredients(rule.artifact());
        }

        @Override
        public void createRecipeExtras(IRecipeExtrasBuilder builder, DimensionArtifacts.Rule rule, IFocusGroup focuses) {
            List<Component> lines = new ArrayList<>();
            Component places = ComponentUtils.formatList(rule.to(), Component.literal(", "), AeroPortalsJeiPlugin::dimension);
            lines.add(text("artifact.to", places));
            rule.from().ifPresent(from -> lines.add(text("artifact.from", dimension(from))));
            lines.add(text("artifact." + rule.use().getSerializedName(), rule.amount()));
            write(builder, lines, 28, 2, WIDTH - 30, 50);
        }
    }
}
