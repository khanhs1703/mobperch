package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

public class MobPerch extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Loại quái vật cần bay lên đầu và đứng trên.")
        .defaultValue(EntityType.ZOMBIE)
        .build());

    private final Setting<Double> scanRange = sg.add(new DoubleSetting.Builder()
        .name("scan-range")
        .description("Phạm vi quét tìm quái mới.")
        .defaultValue(64).min(5).sliderMax(200)
        .build());

    private final Setting<Double> hoverOffset = sg.add(new DoubleSetting.Builder()
        .name("hover-offset")
        .description("Khoảng cách chân bạn so với đỉnh đầu mob (giữ nhỏ để Kill Aura chạm tới).")
        .defaultValue(0.5).min(0).sliderMax(6)
        .build());

    private final Setting<Double> speed = sg.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Tốc độ bay tối đa (block/tick).")
        .defaultValue(1.0).min(0.1).sliderMax(3)
        .build());

    private final Setting<Boolean> chat = sg.add(new BoolSetting.Builder()
        .name("chat-info")
        .description("Báo trong chat khi tìm thấy mục tiêu mới.")
        .defaultValue(false)
        .build());

    private LivingEntity target;

    public MobPerch() {
        super(Categories.Movement, "mob-perch", "Bay lên và lơ lửng trên đầu mob đã chọn, chết thì tự tìm con mới.");
    }

    @Override
    public void onDeactivate() {
        target = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;

        if (!isValid(target)) {
            target = findTarget();
            if (target == null) return;
            if (chat.get()) info("Mục tiêu mới: " + target.getName().getString());
        }

        // Vị trí đứng: ngay trên đỉnh đầu mob
        Vec3 goal = new Vec3(target.getX(), target.getY() + target.getBbHeight() + hoverOffset.get(), target.getZ());
        Vec3 diff = goal.subtract(mc.player.position());
        double dist = diff.length();

        Vec3 move = dist > speed.get() ? diff.normalize().scale(speed.get()) : diff;
        mc.player.setDeltaMovement(move);
        mc.player.fallDistance = 0;
    }

    private boolean isValid(LivingEntity e) {
        return e != null && e.isAlive() && !e.isRemoved() && e.distanceTo(mc.player) <= scanRange.get() + 16;
    }

    private LivingEntity findTarget() {
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;

        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || e == mc.player) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (!le.isAlive()) continue;

            double d = e.distanceTo(mc.player);
            if (d > scanRange.get() || d >= bestDist) continue;

            best = le;
            bestDist = d;
        }
        return best;
    }
}
