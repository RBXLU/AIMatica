package dev.aimatica.server;

import dev.aimatica.net.PlacePayload;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class BuildQueue {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final List<Job> JOBS = new ArrayList<>();
    private static final Map<UUID, Deque<Job>> HISTORY = new HashMap<>();

    public static void submit(ServerPlayer player, PlacePayload payload) {
        ServerConfig config = ServerConfig.get();
        if (!canBuild(player, config)) return;
        if (payload.states().length > config.maxBlocks) {
            tell(player, Component.translatable("aimatica.server.too_big", config.maxBlocks).withStyle(ChatFormatting.RED));
            return;
        }
        ServerLevel level = player.level();
        BlockPos center = player.blockPosition();
        boolean gameMaster = player.canUseGameMasterBlocks();
        List<Entry> entries = new ArrayList<>(payload.states().length);
        for (int i = 0; i < payload.states().length; i++) {
            BlockPos pos = BlockPos.of(payload.positions()[i]);
            BlockState state = Block.stateById(payload.states()[i]);
            if (level.isOutsideBuildHeight(pos) || Math.max(Math.abs(pos.getX() - center.getX()), Math.abs(pos.getZ() - center.getZ())) > config.maxDistance) continue;
            if (!gameMaster && state.getBlock() instanceof GameMasterBlock) continue;
            entries.add(new Entry(pos, state));
        }
        entries.sort(Comparator.comparingInt((Entry e) -> e.pos.getY()).thenComparingInt(e -> e.pos.getX()).thenComparingInt(e -> e.pos.getZ()));
        JOBS.add(new Job(level, player.getUUID(), entries.stream().map(Entry::pos).toArray(BlockPos[]::new), entries.stream().map(Entry::state).toArray(BlockState[]::new), false));
        tell(player, Component.translatable("aimatica.server.started", entries.size()).withStyle(ChatFormatting.GRAY));
    }

    public static void undo(ServerPlayer player) {
        if (!canBuild(player, ServerConfig.get())) return;
        Deque<Job> history = HISTORY.get(player.getUUID());
        if (history == null || history.isEmpty()) {
            tell(player, Component.translatable("aimatica.server.nothing_to_undo").withStyle(ChatFormatting.YELLOW));
            return;
        }
        JOBS.add(history.pop().reversed());
    }

    public static void tick() {
        int budget = ServerConfig.get().blocksPerTick;
        for (Iterator<Job> it = JOBS.iterator(); budget > 0 && it.hasNext(); ) {
            Job job = it.next();
            budget -= job.run(budget);
            if (!job.done()) continue;
            it.remove();
            if (!job.undo) {
                Deque<Job> history = HISTORY.computeIfAbsent(job.owner, k -> new ArrayDeque<>());
                history.push(job);
                while (history.size() > ServerConfig.get().undoHistory) history.removeLast();
            }
            ServerPlayer owner = job.level.getServer().getPlayerList().getPlayer(job.owner);
            if (owner != null) tell(owner, Component.translatable(job.undo ? "aimatica.server.undone" : "aimatica.server.done", job.pos.length).withStyle(ChatFormatting.GREEN));
        }
    }

    public static void clear() {
        JOBS.clear();
        HISTORY.clear();
    }

    private static boolean canBuild(ServerPlayer player, ServerConfig config) {
        if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || config.allowCreativeNonOps && player.isCreative()) return true;
        tell(player, Component.translatable("aimatica.server.no_permission").withStyle(ChatFormatting.RED));
        return false;
    }

    private static void tell(ServerPlayer player, Component message) {
        player.sendSystemMessage(Component.literal("[AIMatica] ").withStyle(ChatFormatting.AQUA).append(message));
    }

    private record Entry(BlockPos pos, BlockState state) {}

    private static final class Job {
        final ServerLevel level;
        final UUID owner;
        final BlockPos[] pos;
        final BlockState[] states;
        final BlockState[] previous;
        final boolean undo;
        int cursor;
        boolean shaping;

        Job(ServerLevel level, UUID owner, BlockPos[] pos, BlockState[] states, boolean undo) {
            this.level = level;
            this.owner = owner;
            this.pos = pos;
            this.states = states;
            this.previous = new BlockState[pos.length];
            this.undo = undo;
        }

        int run(int budget) {
            int end = Math.min(pos.length, cursor + budget), count = end - cursor;
            for (; cursor < end; cursor++) {
                BlockPos p = pos[cursor];
                if (shaping) {
                    BlockState state = level.getBlockState(p), updated = Block.updateFromNeighbourShapes(state, level, p);
                    if (updated != state) level.setBlock(p, updated, FLAGS);
                } else {
                    previous[cursor] = level.getBlockState(p);
                    level.setBlock(p, states[cursor], FLAGS);
                }
            }
            if (cursor == pos.length && !shaping) {
                shaping = true;
                cursor = 0;
            }
            return Math.max(count, 1);
        }

        boolean done() {
            return shaping && cursor == pos.length;
        }

        Job reversed() {
            BlockPos[] p = pos.clone();
            BlockState[] s = previous.clone();
            for (int i = 0, j = p.length - 1; i < j; i++, j--) {
                BlockPos tp = p[i]; p[i] = p[j]; p[j] = tp;
                BlockState ts = s[i]; s[i] = s[j]; s[j] = ts;
            }
            return new Job(level, owner, p, s, true);
        }
    }
}
