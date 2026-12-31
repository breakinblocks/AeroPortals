package com.breakinblocks.aeroportals.gametest;

import com.breakinblocks.aeroportals.AeroPortals;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

import java.lang.reflect.Field;
import java.util.List;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class GameTestShard {
    private GameTestShard() {}

    @SubscribeEvent
    @SuppressWarnings("unchecked")
    public static void onServerAboutToStart(ServerAboutToStartEvent event) throws ReflectiveOperationException {
        String shard = System.getProperty("aeroportals.testShard");
        if (shard == null || !(event.getServer() instanceof GameTestServer server)) return;
        int index = Integer.parseInt(shard.substring(0, shard.indexOf('/')));
        int count = Integer.parseInt(shard.substring(shard.indexOf('/') + 1));
        Field field = GameTestServer.class.getDeclaredField("testFunctions");
        field.setAccessible(true);
        List<TestFunction> tests = (List<TestFunction>) field.get(server);
        int all = tests.size();
        List<String> batches = tests.stream().map(TestFunction::batchName).distinct().sorted().toList();
        tests.removeIf(test -> batches.indexOf(test.batchName()) % count != index - 1);
        String only = System.getProperty("aeroportals.testOnly");
        if (only != null) tests.removeIf(test -> !test.testName().matches(only));
        AeroPortals.LOGGER.info("[AeroPortals/test] shard {} runs {} of {} tests", shard, tests.size(), all);
    }
}
