package com.example.mahoragaswheels.boss;

/** Implemented by players on both sides, so the held pose also appears to multiplayer observers. */
public interface GrappleHold {
    interface Holder {
        boolean holds(net.minecraft.world.entity.player.Player player);
    }

    void mahoragaHold(Holder holder);
}
