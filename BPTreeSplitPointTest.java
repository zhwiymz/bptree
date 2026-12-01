import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

// 割る位置の決め方（BPTree.chooseLeafSplit・BPTree.choosePromoted）
// どちらもキーの配列を受け取り、1件の大きさ（スロット2 ＋ キーの長さ2 ＋ キー ＋ 4 ＝ 8 ＋ キーの長さ）で数える
// そこで、1件の大きさ s を直接指定できるように、長さ s − 8 のキーを作って渡す（s は 8 以上）
class BPTreeSplitPointTest {

    // 1件の大きさが sizes[i] になるキーを並べる
    static List<byte[]> keysOfSizes(int... sizes) {
        List<byte[]> keys = new ArrayList<>();
        for (int s : sizes) {
            assertTrue(s >= 8, "1件の大きさは 8 以上");
            keys.add(new byte[s - 8]);
        }
        return keys;
    }

    // 1：大きさ 10×6、70×3（合計 270）、C = 200
    // 前から足して初めて 135 以上になるのは 8件目（左 200、右 70）。1件戻すと 7件目（左 130、右 140）
    // どちらも入る。半分（135）からの距離は 65 と 5 なので、7 件目で切る
    // （「左に入るだけ入れる」なら 8 件目になる。その誤りを見つける）
    @Test
    void picksTheCutNearerToHalf() {
        List<byte[]> keys = keysOfSizes(10, 10, 10, 10, 10, 10, 70, 70, 70);
        assertEquals(7, BPTree.chooseLeafSplit(keys, 200));
    }

    // 2：大きさ 29、40、40、31（合計 140）、C = 100
    // 初めて 70 以上になるのは 3件目（左 109）で、左が入らない。1件戻して 2件目（左 69、右 71）
    @Test
    void stepsBackWhenLeftOverflows() {
        List<byte[]> keys = keysOfSizes(29, 40, 40, 31);
        assertEquals(2, BPTree.chooseLeafSplit(keys, 100));
    }

    // 3：大きさ 50、51、50（合計 151）、C = 100。1件の大きさ 51 が C/2 を超えている
    // 1件目で切ると右 101、2件目で切ると左 101。どこで切っても片方が入らないので例外
    @Test
    void cannotSplitWhenEntryExceedsHalf() {
        List<byte[]> keys = keysOfSizes(50, 51, 50);
        assertThrows(IllegalStateException.class, () -> BPTree.chooseLeafSplit(keys, 100));
    }

    // 4：大きさがそろっていれば、件数の半分（奇数なら左が1件多い）
    // 12×5（合計 60）、C = 50：3件目（左 36）と 2件目（左 24）は半分 30 から同じ距離 6。同じなら k（左が多い）→ 3
    // 12×6（合計 72）、C = 50：3件目でちょうど半分 → 3
    @Test
    void equalSizesSplitInHalf() {
        assertEquals(3, BPTree.chooseLeafSplit(keysOfSizes(12, 12, 12, 12, 12), 50));
        assertEquals(3, BPTree.chooseLeafSplit(keysOfSizes(12, 12, 12, 12, 12, 12), 50));
    }

    // 5：右を空にしない。大きさ 10、10、10、70（合計 100）、C = 100
    // 初めて 50 以上になるのは 4件目（全部）で、右が 0 件になる。1件戻して 3件目（左 30、右 70）
    @Test
    void rightIsNeverEmpty() {
        assertEquals(3, BPTree.chooseLeafSplit(keysOfSizes(10, 10, 10, 70), 100));
    }

    // 6：左を空にしない。大きさ 70、10、10、10（合計 100）、C = 100
    // 初めて 50 以上になるのは 1件目（左 70、右 30）。1件戻すと左が 0 件になるので選ばない → 1
    @Test
    void leftIsNeverEmpty() {
        assertEquals(1, BPTree.chooseLeafSplit(keysOfSizes(70, 10, 10, 10), 100));
    }

    // 7：内部ページは、前から足して初めて半分以上になった件を上げる
    // 12×5（合計 60）：0,1,2 件目までで 36 ≥ 30 → 2（真ん中）
    // 10、40、10、10（合計 70）：1 件目までで 50 ≥ 35 → 1
    @Test
    void promotedIsTheEntryCrossingHalf() {
        assertEquals(2, BPTree.choosePromoted(keysOfSizes(12, 12, 12, 12, 12)));
        assertEquals(1, BPTree.choosePromoted(keysOfSizes(10, 40, 10, 10)));
    }
}
