// Stores recent block-change events in a fixed-size ring buffer.

package io.github.bosaifro.rewinding.core;

public final class BlockChangeRingBuffer {
    private final int capacity;
    private final int mask;
    private final long[] pos;
    private final int[] before;
    private final int[] after;
    private final long[] tick;
    private long writeCursor;
    private long dropCursor;

    public BlockChangeRingBuffer(int capacity) {
        if (Integer.bitCount(capacity) != 1) {
            throw new IllegalArgumentException("capacity must be a power of two: " + capacity);
        }
        this.capacity = capacity;
        this.mask = capacity - 1;
        this.pos = new long[capacity];
        this.before = new int[capacity];
        this.after = new int[capacity];
        this.tick = new long[capacity];
    }

    public void append(long packedPos, int beforeId, int afterId, long gameTick) {
        int i = (int) (writeCursor & mask);
        pos[i] = packedPos;
        before[i] = beforeId;
        after[i] = afterId;
        tick[i] = gameTick;
        writeCursor++;
        if (writeCursor - dropCursor > capacity) {
            dropCursor = writeCursor - capacity;
        }
    }

    public int size() {
        return (int) (writeCursor - dropCursor);
    }

    public int capacity() {
        return capacity;
    }

    public long oldestTick() {
        return size() == 0 ? -1 : tick[(int) (dropCursor & mask)];
    }

    public boolean popNewest(BlockChangeCursor out) {
        if (writeCursor == dropCursor) return false;
        writeCursor--;
        int i = (int) (writeCursor & mask);
        out.packedPos = pos[i];
        out.before = before[i];
        out.after = after[i];
        out.tick = tick[i];
        return true;
    }

    public boolean popNewestIf(long minTick, BlockChangeCursor out) {
        if (writeCursor == dropCursor) return false;
        int i = (int) ((writeCursor - 1) & mask);
        if (tick[i] < minTick) return false;
        return popNewest(out);
    }

    public void clear() {
        dropCursor = writeCursor;
    }
}
