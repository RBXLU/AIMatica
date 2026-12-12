package dev.aimatica.client;

import dev.aimatica.build.Structure;
import dev.aimatica.net.PlacePayload;
import dev.aimatica.net.UndoPayload;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class Placer {
    private static final Deque<String> COMMANDS = new ArrayDeque<>();
    private static Map<BlockPos, BlockState> commandUndo;

    public static void place(Structure structure, BlockPos origin, boolean clearArea) {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        structure.blocks().forEach((p, s) -> blocks.put(origin.offset(p), s));
        if (clearArea) {
            BlockState air = Blocks.AIR.defaultBlockState();
            for (BlockPos p : BlockPos.betweenClosed(structure.min(), structure.max())) blocks.putIfAbsent(origin.offset(p), air);
        }
        if (blocks.size() > PlacePayload.MAX_BLOCKS) {
            AIMaticaClient.say(Component.translatable("aimatica.msg.too_big", PlacePayload.MAX_BLOCKS).withStyle(ChatFormatting.RED));
            return;
        }
        if (ClientPlayNetworking.canSend(PlacePayload.TYPE)) {
            long[] positions = new long[blocks.size()];
            int[] states = new int[blocks.size()];
            int i = 0;
            for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
                positions[i] = e.getKey().asLong();
                states[i++] = Block.getId(e.getValue());
            }
            ClientPlayNetworking.send(new PlacePayload(positions, states));
            return;
        }
        Map<BlockPos, BlockState> undo = new LinkedHashMap<>();
        blocks.keySet().forEach(p -> undo.put(p, Minecraft.getInstance().level.getBlockState(p)));
        commandUndo = undo;
        enqueue(blocks);
        AIMaticaClient.say(Component.translatable("aimatica.msg.commands", COMMANDS.size()).withStyle(ChatFormatting.YELLOW));
    }

    public static void undo() {
        if (ClientPlayNetworking.canSend(UndoPayload.TYPE)) {
            ClientPlayNetworking.send(new UndoPayload());
        } else if (commandUndo != null) {
            enqueue(commandUndo);
            commandUndo = null;
        } else {
            AIMaticaClient.say(Component.translatable("aimatica.server.nothing_to_undo").withStyle(ChatFormatting.YELLOW));
        }
    }

    public static void tick(Minecraft mc) {
        if (mc.getConnection() == null) {
            COMMANDS.clear();
            return;
        }
        for (int i = 0; i < ClientConfig.get().commandsPerTick && !COMMANDS.isEmpty(); i++) mc.getConnection().sendCommand(COMMANDS.poll());
    }

    public static int pendingCommands() {
        return COMMANDS.size();
    }

    private static void enqueue(Map<BlockPos, BlockState> blocks) {
        List<Map.Entry<BlockPos, BlockState>> sorted = new ArrayList<>(blocks.entrySet());
        sorted.sort(Comparator.comparingInt((Map.Entry<BlockPos, BlockState> e) -> e.getKey().getY()).thenComparingInt(e -> e.getKey().getZ()).thenComparingInt(e -> e.getKey().getX()));
        for (int i = 0; i < sorted.size(); ) {
            BlockPos start = sorted.get(i).getKey();
            BlockState state = sorted.get(i).getValue();
            int j = i + 1;
            while (j < sorted.size() && sorted.get(j).getValue() == state && sorted.get(j).getKey().equals(start.offset(j - i, 0, 0))) j++;
            BlockPos end = sorted.get(j - 1).getKey();
            String s = BlockStateParser.serialize(state);
            COMMANDS.add(j - i == 1
                ? "setblock %d %d %d %s".formatted(start.getX(), start.getY(), start.getZ(), s)
                : "fill %d %d %d %d %d %d %s".formatted(start.getX(), start.getY(), start.getZ(), end.getX(), end.getY(), end.getZ(), s));
            i = j;
        }
    }

    public static BlockPos originFor(Structure structure) {
        Player player = Minecraft.getInstance().player;
        HitResult hit = player.pick(160, 1f, false);
        BlockPos ground = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
            ? block.getBlockPos()
            : BlockPos.containing(player.getEyePosition().add(player.getLookAngle().scale(16))).below();
        return ground.offset(-structure.min().getX() - structure.size().getX() / 2, 1, -structure.min().getZ() - structure.size().getZ() / 2);
    }

    public static Rotation facingPlayer() {
        return switch (Minecraft.getInstance().player.getDirection()) {
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }
}
