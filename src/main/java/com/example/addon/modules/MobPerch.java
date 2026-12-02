package com.example.addon.modules;

import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class MobPerch extends Module {
    private final SettingGroup sg = settings.getDefaultGroup();

    private final Setting<Set<EntityType<?>>> entities = sg.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Loại quái vật cần bay lên đầu và đứng trên.")
        .build());

    public enum Priority {
        LowestDistance, HighestDistance, LowestHealth, HighestHealth, ClosestAngle
    }

    private final Setting<Priority> priority = sg.add(new EnumSetting.Builder<Priority>()
        .name("priority")
        .description("Cách chọn con quái tiếp theo (giống Kill Aura).")
        .defaultValue(Priority.LowestDistance)
        .build());

    public enum Mode {
        Scan, Area
    }

    private final Setting<Mode> mode = sg.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Scan: quét quái quanh bạn. Area: chỉ săn quái trong vùng tâm + bán kính.")
        .defaultValue(Mode.Scan)
        .build());

    private final Setting<Double> centerX = sg.add(new DoubleSetting.Builder()
        .name("center-x").description("Tọa độ X của tâm vùng.")
        .defaultValue(0).noSlider()
        .visible(() -> mode.get() == Mode.Area)
        .build());

    private final Setting<Double> centerY = sg.add(new DoubleSetting.Builder()
        .name("center-y").description("Tọa độ Y của tâm vùng.")
        .defaultValue(64).noSlider()
        .visible(() -> mode.get() == Mode.Area)
        .build());

    private final Setting<Double> centerZ = sg.add(new DoubleSetting.Builder()
        .name("center-z").description("Tọa độ Z của tâm vùng.")
        .defaultValue(0).noSlider()
        .visible(() -> mode.get() == Mode.Area)
        .build());

    private final Setting<Boolean> setCenterHere = sg.add(new BoolSetting.Builder()
        .name("set-center-to-me")
        .description("Bật lên để lấy vị trí hiện tại của bạn làm tâm vùng (tự tắt sau khi lấy).")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.Area)
        .onChanged(v -> {
            if (v && mc.player != null) {
                this.centerX.set(Math.floor(mc.player.getX() * 10) / 10.0);
                this.centerY.set(Math.floor(mc.player.getY() * 10) / 10.0);
                this.centerZ.set(Math.floor(mc.player.getZ() * 10) / 10.0);
            }
            if (v) this.setCenterHere.set(false);
        })
        .build());

    private final Setting<Double> radius = sg.add(new DoubleSetting.Builder()
        .name("radius")
        .description("Bán kính vùng săn quanh tâm.")
        .defaultValue(20).min(1).sliderMax(100)
        .visible(() -> mode.get() == Mode.Area)
        .build());

    private final Setting<Boolean> ignoreHeight = sg.add(new BoolSetting.Builder()
        .name("ignore-height")
        .description("Chỉ tính bán kính theo chiều ngang (vùng hình trụ, bỏ qua độ cao).")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.Area)
        .build());

    private final Setting<Double> scanRange = sg.add(new DoubleSetting.Builder()
        .name("scan-range")
        .description("Phạm vi quét tìm quái mới.")
        .defaultValue(64).min(5).sliderMax(200)
        .visible(() -> mode.get() == Mode.Scan)
        .build());

    private final Setting<Double> hoverOffset = sg.add(new DoubleSetting.Builder()
        .name("hover-offset")
        .description("Khoảng cách chân bạn so với đỉnh đầu mob.")
        .defaultValue(1.5).min(0).sliderMax(6)
        .build());

    private final Setting<Double> speed = sg.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Tốc độ bay tối đa (block/tick).")
        .defaultValue(1.0).min(0.1).sliderMax(3)
        .build());

    private final Setting<Boolean> requireLos = sg.add(new BoolSetting.Builder()
        .name("require-line-of-sight")
        .description("Chỉ chọn quái không bị tường/khối chắn đường bay.")
        .defaultValue(true)
        .build());

    private final Setting<Integer> blockedTicks = sg.add(new IntSetting.Builder()
        .name("blocked-ticks")
        .description("Bị chắn hoặc kẹt bao nhiêu tick thì bỏ mục tiêu (20 tick = 1 giây).")
        .defaultValue(20).min(5).sliderMax(100)
        .build());

    private final Setting<Integer> skipSeconds = sg.add(new IntSetting.Builder()
        .name("skip-seconds")
        .description("Số giây bỏ qua con quái bị chắn trước khi tính lại.")
        .defaultValue(10).min(1).sliderMax(60)
        .build());

    private final Setting<Boolean> switchOnTeleport = sg.add(new BoolSetting.Builder()
        .name("switch-on-teleport")
        .description("Mục tiêu dịch chuyển tức thời (như Enderman) thì đổi sang con khác theo priority.")
        .defaultValue(true)
        .build());

    private final Setting<Double> teleportDistance = sg.add(new DoubleSetting.Builder()
        .name("teleport-distance")
        .description("Quái nhảy xa hơn số block này trong 1 tick thì tính là dịch chuyển.")
        .defaultValue(4).min(1.5).sliderMax(20)
        .build());

    private final Setting<Boolean> chat = sg.add(new BoolSetting.Builder()
        .name("chat-info")
        .description("Báo trong chat khi đổi mục tiêu.")
        .defaultValue(false)
        .build());

    private LivingEntity target;
    private Vec3 lastTargetPos;
    private final Map<Integer, Long> skipped = new HashMap<>();
    private long tick = 0;
    private int blockedCount = 0;
    private int stuckCount = 0;
    private double lastDist = Double.MAX_VALUE;

    public MobPerch() {
        super(Categories.Movement, "mob-perch", "Bay lên và lơ lửng trên đầu mob đã chọn, chết thì tự tìm con mới.");
    }

    @Override
    public void onDeactivate() {
        target = null;
        skipped.clear();
        resetCounters();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null) return;
        tick++;
        skipped.values().removeIf(expire -> expire <= tick);

        if (!isValid(target)) {
            switchTarget(false);
            if (target == null) return;
        }

        // Mục tiêu vừa dịch chuyển (Enderman...)? Đổi con khác theo priority.
        if (switchOnTeleport.get() && lastTargetPos != null
            && target.position().distanceTo(lastTargetPos) > teleportDistance.get()) {
            LivingEntity old = target;
            switchTarget(true);
            if (target == null) {
                // Không còn con nào khác: quay lại bám con vừa dịch chuyển
                skipped.remove(old.getId());
                target = old;
                resetCounters();
            }
        }
        lastTargetPos = target.position();

        Vec3 goal = goalOf(target);
        Vec3 diff = goal.subtract(mc.player.position());
        double dist = diff.length();

        // Đường bay bị khối chắn?
        if (!isClear(mc.player.getEyePosition(), goal)) blockedCount++;
        else blockedCount = 0;

        // Bị kẹt: không tiến gần thêm?
        if (dist > 1.5 && dist >= lastDist - 0.05) stuckCount++;
        else stuckCount = 0;
        lastDist = dist;

        if (blockedCount >= blockedTicks.get() || stuckCount >= blockedTicks.get()) {
            switchTarget(true);
            if (target == null) return;
            goal = goalOf(target);
            diff = goal.subtract(mc.player.position());
            dist = diff.length();
        }

        Vec3 move = dist > speed.get() ? diff.normalize().scale(speed.get()) : diff;
        mc.player.setDeltaMovement(move);
        mc.player.fallDistance = 0;
    }

    private void switchTarget(boolean skipCurrent) {
        if (skipCurrent && target != null) {
            skipped.put(target.getId(), tick + skipSeconds.get() * 20L);
        }
        target = findTarget();
        resetCounters();
        if (chat.get()) {
            if (target != null) info("Mục tiêu: " + target.getName().getString());
            else info("Không có mục tiêu phù hợp.");
        }
    }

    private void resetCounters() {
        blockedCount = 0;
        stuckCount = 0;
        lastDist = Double.MAX_VALUE;
        lastTargetPos = target != null ? target.position() : null;
    }

    private Vec3 goalOf(Entity e) {
        return new Vec3(e.getX(), e.getY() + e.getBbHeight() + hoverOffset.get(), e.getZ());
    }

    private boolean isClear(Vec3 from, Vec3 to) {
        HitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS;
    }

    // Quái có nằm trong vùng săn không? (slack: nới thêm để không bỏ con đang bám)
    private boolean inZone(Entity e, double slack) {
        if (mode.get() == Mode.Scan) {
            return e.distanceTo(mc.player) <= scanRange.get() + slack;
        }
        double dx = e.getX() - centerX.get();
        double dz = e.getZ() - centerZ.get();
        double dy = ignoreHeight.get() ? 0 : e.getY() - centerY.get();
        return Math.sqrt(dx * dx + dy * dy + dz * dz) <= radius.get();
    }

    private boolean isValid(LivingEntity e) {
        return e != null && e.isAlive() && !e.isRemoved()
            && inZone(e, 16)
            && !skipped.containsKey(e.getId());
    }

    private double score(LivingEntity le, double dist) {
        switch (priority.get()) {
            case HighestDistance: return -dist;
            case LowestHealth: return le.getHealth();
            case HighestHealth: return -le.getHealth();
            case ClosestAngle: {
                Vec3 look = mc.player.getLookAngle();
                Vec3 dir = le.getEyePosition().subtract(mc.player.getEyePosition()).normalize();
                return Math.acos(Math.max(-1, Math.min(1, look.dot(dir))));
            }
            default: return dist; // LowestDistance
        }
    }

    private LivingEntity findTarget() {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;

        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || e == mc.player) continue;
            if (!entities.get().contains(e.getType())) continue;
            if (!le.isAlive() || skipped.containsKey(e.getId())) continue;

            double d = e.distanceTo(mc.player);
            if (!inZone(e, 0)) continue;

            if (requireLos.get() && !isClear(mc.player.getEyePosition(), goalOf(le))) continue;

            double sc = score(le, d);
            if (sc >= bestScore) continue;

            best = le;
            bestScore = sc;
        }
        return best;
    }
}
