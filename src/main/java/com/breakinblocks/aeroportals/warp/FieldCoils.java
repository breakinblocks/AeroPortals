package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.registry.ModBlocks;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.List;

public final class FieldCoils {
    private FieldCoils() {}

    public static List<BlockPos> on(ServerSubLevel ship) {
        List<BlockPos> coils = new ArrayList<>();
        for (var held : ship.getPlot().getLoadedChunks()) {
            var chunk = held.getChunk();
            LevelChunkSection[] sections = chunk.getSections();
            for (int index = 0; index < sections.length; index++) {
                LevelChunkSection section = sections[index];
                if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(ModBlocks.FIELD_COIL.get()))) continue;
                BlockPos corner = SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(index)).origin();
                for (int i = 0; i < 4096; i++) {
                    int x = i & 15;
                    int z = i >> 4 & 15;
                    int y = i >> 8;
                    if (section.getBlockState(x, y, z).is(ModBlocks.FIELD_COIL.get())) coils.add(corner.offset(x, y, z));
                }
            }
        }
        return coils;
    }
}
