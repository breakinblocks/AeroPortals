package com.breakinblocks.aeroportals.warp;

import io.netty.buffer.Unpooled;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.BitSet;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

public final class ViewSnapshot {
    private static final int MAX_BYTES = 1 << 26;
    private static final int MAX_WIDTH = 13;
    private static final int MAX_HEIGHT = 7;
    private static final int SMALLEST_SECTION = 8;

    public final int chunkX;
    public final int sectionY;
    public final int chunkZ;
    public final int width;
    public final int height;
    public final int fogColour;
    public final int skyColour;
    public final float skyBrightness;
    public final float ambient;
    public final LevelChunkSection[] sections;
    public final DataLayer[] sky;
    public final DataLayer[] block;

    private ViewSnapshot(int chunkX, int sectionY, int chunkZ, int width, int height, int fogColour, int skyColour,
                         float skyBrightness, float ambient) {
        this.chunkX = chunkX;
        this.sectionY = sectionY;
        this.chunkZ = chunkZ;
        this.width = width;
        this.height = height;
        this.fogColour = fogColour;
        this.skyColour = skyColour;
        this.skyBrightness = skyBrightness;
        this.ambient = ambient;
        sections = new LevelChunkSection[width * width * height];
        sky = new DataLayer[sections.length];
        block = new DataLayer[sections.length];
    }

    public int index(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= width || z >= width || y >= height) return -1;
        return (y * width + z) * width + x;
    }

    public static byte[] capture(ServerLevel level, BlockPos centre, int radius, int below, int above) {
        int width = radius * 2 + 1;
        int chunkX = SectionPos.blockToSectionCoord(centre.getX()) - radius;
        int chunkZ = SectionPos.blockToSectionCoord(centre.getZ()) - radius;
        int middle = Math.clamp(SectionPos.blockToSectionCoord(centre.getY()), level.getMinSection(), level.getMaxSection() - 1);
        int bottom = Math.max(level.getMinSection(), middle - below);
        int top = Math.min(level.getMaxSection() - 1, middle + above);
        LevelChunkSection missing = new LevelChunkSection(biomes(level.registryAccess()));
        Biome biome = level.getBiome(centre).value();
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(1 << 20));
        try {
            buffer.writeVarInt(chunkX);
            buffer.writeVarInt(bottom);
            buffer.writeVarInt(chunkZ);
            buffer.writeVarInt(width);
            buffer.writeVarInt(top - bottom + 1);
            buffer.writeInt(biome.getFogColor());
            buffer.writeInt(biome.getSkyColor());
            boolean lit = level.dimensionType().hasSkyLight();
            buffer.writeFloat(lit ? 1f - level.getSkyDarken() / 11f * 0.8f : 0f);
            buffer.writeFloat(lit ? 0.03f : Math.max(0.25f, level.dimensionType().ambientLight()));
            for (int y = bottom; y <= top; y++) {
                for (int z = 0; z < width; z++) {
                    for (int x = 0; x < width; x++) {
                        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX + x, chunkZ + z);
                        (chunk == null ? missing : chunk.getSection(level.getSectionIndexFromSectionY(y))).write(buffer);
                        SectionPos pos = SectionPos.of(chunkX + x, y, chunkZ + z);
                        writeLight(buffer, level, LightLayer.SKY, pos);
                        writeLight(buffer, level, LightLayer.BLOCK, pos);
                    }
                }
            }
            byte[] raw = new byte[buffer.readableBytes()];
            buffer.readBytes(raw);
            return raw;
        } finally {
            buffer.release();
        }
    }

    public static Vec3 origin(Vec3 centre) {
        return Vec3.atLowerCornerOf(SectionPos.of(BlockPos.containing(centre)).origin());
    }

    public static byte[] hideBuried(byte[] raw, Registry<Biome> biomes) {
        return hideBuried(raw, biomes, Vec3.ZERO);
    }

    public static byte[] hideBuried(byte[] raw, Registry<Biome> biomes, Vec3 origin) {
        ViewSnapshot view = parse(raw, biomes);
        int wide = view.width * 16;
        int tall = view.height * 16;
        BitSet solid = new BitSet(wide * wide * tall);
        for (int y = 0; y < tall; y++) {
            for (int z = 0; z < wide; z++) {
                for (int x = 0; x < wide; x++) {
                    if (view.sections[view.index(x >> 4, y >> 4, z >> 4)].getBlockState(x & 15, y & 15, z & 15)
                            .isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) solid.set((y * wide + z) * wide + x);
                }
            }
        }
        BlockState filler = Blocks.STONE.defaultBlockState();
        int layer = wide * wide;
        for (int y = 0; y < tall; y++) {
            for (int z = 0; z < wide; z++) {
                for (int x = 0; x < wide; x++) {
                    int at = y * layer + z * wide + x;
                    if (solid.get(at) && (x == 0 || solid.get(at - 1)) && (x == wide - 1 || solid.get(at + 1))
                            && (z == 0 || solid.get(at - wide)) && (z == wide - 1 || solid.get(at + wide))
                            && (y == 0 || solid.get(at - layer)) && (y == tall - 1 || solid.get(at + layer))) {
                        view.sections[view.index(x >> 4, y >> 4, z >> 4)].setBlockState(x & 15, y & 15, z & 15, filler, false);
                    }
                }
            }
        }
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer(raw.length + 1024));
        for (int i = 0; i < view.sections.length; i++) view.sections[i] = withFreshPalette(view.sections[i]);
        view.write(buffer, SectionPos.of(BlockPos.containing(origin)));
        return Arrays.copyOf(buffer.array(), buffer.readableBytes());
    }

    private static LevelChunkSection withFreshPalette(LevelChunkSection section) {
        PalettedContainer<BlockState> states = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(),
                PalettedContainer.Strategy.SECTION_STATES);
        for (int i = 0; i < 4096; i++) states.set(i & 15, i >> 8, i >> 4 & 15, section.getBlockState(i & 15, i >> 8, i >> 4 & 15));
        return new LevelChunkSection(states, section.getBiomes());
    }

    private void write(FriendlyByteBuf buffer, SectionPos origin) {
        buffer.writeVarInt(chunkX - origin.x());
        buffer.writeVarInt(sectionY - origin.y());
        buffer.writeVarInt(chunkZ - origin.z());
        buffer.writeVarInt(width);
        buffer.writeVarInt(height);
        buffer.writeInt(fogColour);
        buffer.writeInt(skyColour);
        buffer.writeFloat(skyBrightness);
        buffer.writeFloat(ambient);
        for (int i = 0; i < sections.length; i++) {
            sections[i].write(buffer);
            for (DataLayer light : new DataLayer[]{sky[i], block[i]}) {
                if (light.isDefinitelyHomogenous()) {
                    buffer.writeByte(light.get(0, 0, 0));
                } else {
                    buffer.writeByte(16);
                    buffer.writeBytes(light.getData());
                }
            }
        }
    }

    public static byte[] compress(byte[] raw) {
        ByteArrayOutputStream packed = new ByteArrayOutputStream(raw.length / 4);
        for (int i = 0; i < 4; i++) packed.write(raw.length >>> (24 - i * 8));
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try (DeflaterOutputStream out = new DeflaterOutputStream(packed, deflater)) {
            out.write(raw);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } finally {
            deflater.end();
        }
        return packed.toByteArray();
    }

    private static void writeLight(FriendlyByteBuf buffer, ServerLevel level, LightLayer layer, SectionPos pos) {
        DataLayer data = level.getLightEngine().getLayerListener(layer).getDataLayerData(pos);
        if (data == null) {
            buffer.writeByte(level.getBrightness(layer, pos.center()));
        } else {
            buffer.writeByte(16);
            buffer.writeBytes(data.getData());
        }
    }

    private static DataLayer readLight(FriendlyByteBuf buffer) {
        int kind = buffer.readByte();
        if (kind < 16) return new DataLayer(kind);
        byte[] data = new byte[DataLayer.SIZE];
        buffer.readBytes(data);
        return new DataLayer(data);
    }

    public static ViewSnapshot read(byte[] data, Registry<Biome> biomes) {
        int size = 0;
        for (int i = 0; i < 4; i++) size = size << 8 | data[i] & 255;
        if (size < 0 || size > MAX_BYTES) throw new IllegalStateException("Destination copy is too large: " + size);
        byte[] raw = new byte[size];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(Arrays.copyOfRange(data, 4, data.length));
            int read = 0;
            while (read < size) {
                int count = inflater.inflate(raw, read, size - read);
                if (count == 0) throw new IllegalStateException("Destination copy ended early");
                read += count;
            }
        } catch (DataFormatException ex) {
            throw new IllegalStateException("Destination copy is damaged", ex);
        } finally {
            inflater.end();
        }
        return parse(raw, biomes);
    }

    private static ViewSnapshot parse(byte[] raw, Registry<Biome> biomes) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(raw));
        int chunkX = buffer.readVarInt();
        int sectionY = buffer.readVarInt();
        int chunkZ = buffer.readVarInt();
        int width = buffer.readVarInt();
        int height = buffer.readVarInt();
        if (width < 1 || width > MAX_WIDTH || height < 1 || height > MAX_HEIGHT || width * width * height * SMALLEST_SECTION > raw.length) {
            throw new IllegalStateException("Destination copy has a bad size: " + width + " x " + height);
        }
        ViewSnapshot view = new ViewSnapshot(chunkX, sectionY, chunkZ, width, height, buffer.readInt(), buffer.readInt(),
                buffer.readFloat(), buffer.readFloat());
        for (int i = 0; i < view.sections.length; i++) {
            LevelChunkSection section = new LevelChunkSection(biomes);
            section.read(buffer);
            view.sections[i] = section;
            view.sky[i] = readLight(buffer);
            view.block[i] = readLight(buffer);
        }
        return view;
    }

    public Holder<Biome> biome(BlockPos pos) {
        int i = index((pos.getX() >> 4) - chunkX, Math.clamp((pos.getY() >> 4) - sectionY, 0, height - 1), (pos.getZ() >> 4) - chunkZ);
        return i < 0 ? sections[0].getNoiseBiome(0, 0, 0)
                : sections[i].getNoiseBiome(pos.getX() >> 2 & 3, pos.getY() >> 2 & 3, pos.getZ() >> 2 & 3);
    }

    public static Registry<Biome> biomes(net.minecraft.core.RegistryAccess access) {
        return access.registryOrThrow(Registries.BIOME);
    }
}
