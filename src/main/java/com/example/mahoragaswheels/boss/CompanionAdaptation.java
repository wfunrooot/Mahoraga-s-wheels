package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.MahoragasConfig;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

public final class CompanionAdaptation {
    public static final Identifier REQUEST = new Identifier(MahoragasWheels.MOD_ID, "companion_request");
    public static final Identifier SYNC = new Identifier(MahoragasWheels.MOD_ID, "companion_sync");
    public static final Identifier STAGE = new Identifier(MahoragasWheels.MOD_ID, "companion_stage");
    public static final Identifier HEIGHT = new Identifier(MahoragasWheels.MOD_ID, "companion_height");
    public static final int MIN_HEIGHT = 25;
    public static final int MAX_HEIGHT = 60;
    public static final int HEIGHT_STEP = 5;

    public enum Branch {
        MELEE, PROJECTILES, FIRE, EXPLOSIONS, MAGIC
    }

    public record Entry(Branch branch, int reached, int active, int resistance, int progress) {}
    public record View(boolean unlocked, int height, boolean blocked, List<Entry> entries) {}

    private static final Branch[] BRANCHES = Branch.values();
    private final int[] reached = new int[BRANCHES.length];
    private final int[] active = new int[BRANCHES.length];
    private final float[] progress = new float[BRANCHES.length];
    private int height = MIN_HEIGHT;
    private long nextWorldSlash;

    static Branch classify(DamageSource source) {
        DamageCategory.Result result = DamageCategory.classify(source);
        return result == null ? null : branchFor(result.category());
    }

    static Branch branchFor(DamageCategory damage) {
        return switch (damage) {
            case MOBS, PLAYERS -> Branch.MELEE;
            case MOB_PROJECTILES, PLAYER_PROJECTILES -> Branch.PROJECTILES;
            case FIRE -> Branch.FIRE;
            case EXPLOSIONS -> Branch.EXPLOSIONS;
            case POTIONS, MAGIC -> Branch.MAGIC;
            case DROWNING, FALL, FALLING_BLOCKS, HUNGER, BLOCKS, NATURE -> null;
        };
    }

    float resistance(Branch branch, MahoragasConfig config) {
        return config.resistance(active[branch.ordinal()]);
    }

    boolean gain(Branch branch, float lost, MahoragasConfig config) {
        int i = branch.ordinal();
        int stage = reached[i];
        if (!Float.isFinite(lost) || lost <= 0.0f || stage >= WheelData.MAX_STAGE
                || (active[i] < stage && !config.countProgressWhenLowered)) {
            return false;
        }
        float accumulated = progress[i] + lost;
        while (stage < WheelData.MAX_STAGE) {
            float requirement = requirement(stage, config);
            if (accumulated < requirement) {
                break;
            }
            accumulated -= requirement;
            stage++;
        }
        if (active[i] == reached[i]) {
            active[i] = stage;
        }
        reached[i] = stage;
        progress[i] = stage == WheelData.MAX_STAGE ? 0.0f : accumulated;
        return true;
    }

    void setActive(int branchIndex, int target) {
        active[branchIndex] = MathHelper.clamp(target, 0, reached[branchIndex]);
    }

    static boolean hasBranch(int branchIndex) {
        return branchIndex >= 0 && branchIndex < BRANCHES.length;
    }

    public static boolean validHeight(int value) {
        return value >= MIN_HEIGHT && value <= MAX_HEIGHT && (value - MIN_HEIGHT) % HEIGHT_STEP == 0;
    }

    int height() {
        return height;
    }

    void setHeight(int value) {
        height = value;
    }

    boolean hasCompletedAdaptation() {
        for (int stage : reached) {
            if (stage < WheelData.MAX_STAGE) {
                return false;
            }
        }
        return true;
    }

    long nextWorldSlash() {
        return nextWorldSlash;
    }

    void startWorldSlashCooldown(long now) {
        nextWorldSlash = now + WorldSlash.COOLDOWN_TICKS;
    }

    private static float requirement(int stage, MahoragasConfig config) {
        float configured = config.requirement(stage);
        return Float.isFinite(configured) ? Math.max(0.01f, configured) : Float.MAX_VALUE;
    }

    NbtCompound write() {
        var nbt = new NbtCompound();
        nbt.putInt("Height", height);
        nbt.putLong("NextWorldSlash", nextWorldSlash);
        for (Branch branch : BRANCHES) {
            int i = branch.ordinal();
            var entry = new NbtCompound();
            entry.putInt("Reached", reached[i]);
            entry.putInt("Active", active[i]);
            entry.putFloat("Progress", progress[i]);
            nbt.put(branch.name(), entry);
        }
        return nbt;
    }

    static CompanionAdaptation read(NbtCompound nbt) {
        var profile = new CompanionAdaptation();
        profile.nextWorldSlash = Math.max(0L, nbt.getLong("NextWorldSlash"));
        int storedHeight = nbt.getInt("Height");
        if (validHeight(storedHeight)) {
            profile.height = storedHeight;
        }
        for (Branch branch : BRANCHES) {
            int i = branch.ordinal();
            var entry = nbt.getCompound(branch.name());
            profile.reached[i] = MathHelper.clamp(entry.getInt("Reached"), 0, WheelData.MAX_STAGE);
            profile.active[i] = MathHelper.clamp(entry.getInt("Active"), 0, profile.reached[i]);
            float progress = entry.getFloat("Progress");
            profile.progress[i] = Float.isFinite(progress) ? Math.max(0.0f, progress) : 0.0f;
        }
        return profile;
    }

    void writeView(PacketByteBuf buf, MahoragasConfig config) {
        buf.writeByte(height);
        for (Branch branch : BRANCHES) {
            int i = branch.ordinal();
            int percent = reached[i] == WheelData.MAX_STAGE ? 100
                    : Math.min(99, (int) (progress[i] / requirement(reached[i], config) * 100.0f));
            buf.writeByte(reached[i]).writeByte(active[i])
                    .writeByte(Math.round(resistance(branch, config) * 100.0f)).writeByte(percent);
        }
    }

    public static View readView(PacketByteBuf buf) {
        boolean unlocked = buf.readBoolean();
        boolean blocked = buf.readBoolean();
        if (!unlocked) {
            return new View(false, MIN_HEIGHT, false, List.of());
        }
        int height = buf.readUnsignedByte();
        List<Entry> entries = new ArrayList<>(BRANCHES.length);
        for (Branch branch : BRANCHES) {
            entries.add(new Entry(branch, buf.readUnsignedByte(), buf.readUnsignedByte(),
                    buf.readUnsignedByte(), buf.readUnsignedByte()));
        }
        return new View(true, height, blocked, List.copyOf(entries));
    }
}
