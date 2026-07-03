// Carries a single block-change event between ring buffer reads.

package io.github.bosaifro.rewinding.core;

public final class BlockChangeCursor {
    public long packedPos;
    public int before;
    public int after;
    public long tick;
}
