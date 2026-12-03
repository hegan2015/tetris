package game;

import java.util.Random;

/**
 * 7-bag 随机器。
 *
 * <p>每袋装 7 种形状各一个，袋内 Fisher-Yates 打乱，取空再装。保证任意连续
 * 7 次出块包含全部 7 种——纯随机会出现"连续 5 个 S"的死亡序列，体感极差。
 *
 * <p>可注入 seed，自测靠它复现序列。
 */
public final class BagRandomizer {

    private final PieceType[] bag = new PieceType[7];
    private final Random rnd;
    private int index = 7;   // 7 表示需要重新装袋

    public BagRandomizer() {
        this(System.nanoTime());
    }

    public BagRandomizer(long seed) {
        this.rnd = new Random(seed);
    }

    public PieceType next() {
        if (index >= bag.length) refill();
        return bag[index++];
    }

    private void refill() {
        System.arraycopy(PieceType.values(), 0, bag, 0, bag.length);
        for (int i = bag.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            PieceType tmp = bag[i];
            bag[i] = bag[j];
            bag[j] = tmp;
        }
        index = 0;
    }
}
