package com.breakinblocks.aeroportals.prototype;

import com.breakinblocks.aeroportals.AeroPortals;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

public final class ViewSnapshot {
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
        long started = System.nanoTime();
        int width = radius * 2 + 1;
        int chunkX = SectionPos.blockToSectionCoord(centre.getX()) - radius;
        int chunkZ = SectionPos.blockToSectionCoord(centre.getZ()) - radius;
        int middle = SectionPos.blockToSectionCoord(centre.getY());
        int bottom = Math.max(level.getMinSection(), middle - below);
        int top = Math.min(level.getMaxSection() - 1, middle + above);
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
                        LevelChunk chunk = level.getChunk(chunkX + x, chunkZ + z);
                        chunk.getSection(level.getSectionIndexFromSectionY(y)).write(buffer);
                        SectionPos pos = SectionPos.of(chunkX + x, y, chunkZ + z);
                        writeLight(buffer, level, LightLayer.SKY, pos);
                        writeLight(buffer, level, LightLayer.BLOCK, pos);
                    }
                }
            }
            byte[] raw = new byte[buffer.readableBytes()];
            buffer.readBytes(raw);
            ByteArrayOutputStream packed = new ByteArrayOutputStream(raw.length / 4);
            Deflater deflater = new Deflater(Deflater.BEST_SPEED);
            try (DeflaterOutputStream out = new DeflaterOutputStream(packed, deflater)) {
                out.write(raw);
            } finally {
                deflater.end();
            }
            AeroPortals.LOGGER.info("[AeroPortals/prototype] copied {} sections of {} in {} ms: {} KB raw, {} KB sent",
                    width * width * (top - bottom + 1), level.dimension().location(), (System.nanoTime() - started) / 1_000_000,
                    raw.length / 1024, packed.size() / 1024);
            byte[] body = packed.toByteArray();
            byte[] result = new byte[body.length + 4];
            for (int i = 0; i < 4; i++) result[i] = (byte) (raw.length >>> (24 - i * 8));
            System.arraycopy(body, 0, result, 4, body.length);
            return result;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } finally {
            buffer.release();
        }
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
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(raw));
        ViewSnapshot view = new ViewSnapshot(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readInt(), buffer.readInt(),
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
