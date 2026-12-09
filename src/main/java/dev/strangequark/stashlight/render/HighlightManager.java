package dev.strangequark.stashlight.render;

import dev.strangequark.stashlight.model.HighlightPos;
import dev.strangequark.stashlight.model.IndexedItem;
import dev.strangequark.stashlight.util.Util;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public final class HighlightManager {
    private static final List<HighlightPos> highlights = new ArrayList<>();

    private HighlightManager() {
    }

    public static boolean tryHighlight(IndexedItem item) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return false;
        }

        String currentDim = Util.getDimensionName(client.level);
        if (!currentDim.equals(item.dimension())) {
            notifyWrongDimension(client.player);
            client.gui.setScreen(null);
            return false;
        }

        highlights.add(new HighlightPos(item.pos(), System.currentTimeMillis()));
        spawnParticleTrail(client.level, client.player, item.pos());
        return true;
    }

    private static void spawnParticleTrail(ClientLevel level, Player player, BlockPos target) {
        Vec3 start = player.getEyePosition().add(0, -0.25, 0);
        Vec3 end = Vec3.atCenterOf(target);
        Vec3 delta = end.subtract(start);
        double distance = delta.length();
        if (distance < 1.0) {
            return;
        }

        Vec3 stepDir = delta.normalize();
        double stepSize = 0.5;
        int maxParticles = 200;
        int count = Math.min(maxParticles, (int) (distance / stepSize));

        for (int i = 2; i <= count; i++) {
            Vec3 pos = start.add(stepDir.scale(i * stepSize));
            level.addParticle(ParticleTypes.END_ROD, true, true, pos.x, pos.y, pos.z, 0, 0, 0);
        }
    }

    public static void removeExpired() {
        long now = System.currentTimeMillis();
        highlights.removeIf(h -> HighlightEffect.isExpired(now - h.startTimeMillis()));
    }

    public static List<HighlightPos> getActiveHighlights() {
        long now = System.currentTimeMillis();
        List<HighlightPos> active = new ArrayList<>();
        for (HighlightPos h : highlights) {
            if (!HighlightEffect.isExpired(now - h.startTimeMillis())) {
                active.add(h);
            }
        }
        return active;
    }

    private static void notifyWrongDimension(@NotNull Player player) {
        player.sendOverlayMessage(Component.translatable("render.stashlight.highlight.incorrectDimension").withStyle(ChatFormatting.RED));
    }
}
