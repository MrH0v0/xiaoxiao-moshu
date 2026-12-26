package dev.cleavetime.client;

import org.joml.Vector3f;

/** Per-vertex colors and the precise normal of a VaultMetal face. */
public interface VaultFacet {
    void cleavetime$setFacet(int[] colors, Vector3f normal);
    int[] cleavetime$colors();
    Vector3f cleavetime$normal();
}
