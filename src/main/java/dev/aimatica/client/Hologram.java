package dev.aimatica.client;

import dev.aimatica.build.Structure;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

public final class Hologram {
    private static Hologram current;

    public final Structure base;
    public Rotation rotation;
    public Mirror mirror = Mirror.NONE;
    public BlockPos origin;
    public boolean follow = true;
    public int version;
    private Structure view;

    private Hologram(Structure base, Rotation rotation) {
        this.base = base;
        this.rotation = rotation;
        this.origin = Placer.originFor(view());
    }

    public static Hologram get() {
        return current;
    }

    public static void show(Structure structure) {
        current = new Hologram(structure, Placer.facingPlayer());
    }

    public static void clear() {
        current = null;
    }

    public Structure view() {
        if (view == null) view = base.transform(rotation, mirror);
        return view;
    }

    public void rotate() {
        rotation = rotation.getRotated(Rotation.CLOCKWISE_90);
        changed();
    }

    public void mirror() {
        mirror = Mirror.values()[(mirror.ordinal() + 1) % Mirror.values().length];
        changed();
    }

    public void toggleFollow() {
        follow = !follow;
        version++;
    }

    public void move(int forward, int right, int up) {
        Direction facing = Minecraft.getInstance().player.getDirection();
        origin = origin.relative(facing, forward).relative(facing.getClockWise(), right).above(up);
        follow = false;
        version++;
    }

    public void tick() {
        if (follow) origin = Placer.originFor(view());
    }

    public void paste() {
        Placer.place(view(), origin, ClientConfig.get().build.clearArea);
        clear();
    }

    private void changed() {
        view = null;
        version++;
        if (follow) origin = Placer.originFor(view());
    }
}
