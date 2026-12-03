package dev.cleavetime.cleave;

import net.minecraft.world.phys.Vec3;

/** A world-oriented cut relative to the locked origin at the creature's feet. */
public record CutPlane(Vec3 point, Vec3 normal) {}

