package v1;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BPTreeTest {

    // 根（内部ページ）が満杯にならない件数。葉が何十枚かに分割される
    static final int N = 10000;

    @TempDir
    Path tempDir;

    Path file;

    @BeforeEach
    void setUp() {
        file = tempDir.resolve("tree.db");
    }

    // 1〜n を seed 固定で shuffle した並び
    static List<Integer> shuffledKeys(int n) {
        List<Integer> keys = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            keys.add(k);
        }
        Collections.shuffle(keys, new Random(10));
        return keys;
    }

    // keys の順に入れて閉じる。値はキー×10
    void buildAndClose(List<Integer> keys) throws IOException {
        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        for (int k : keys) {
            tree.insert(k, k * 10);
        }
        pager.close();
    }

    // 根から、全部の葉を左から順に読み、キーを並べる（高さ 2 まで）。
    // 葉の数も数えたいので、葉ごとのキーの数も leafSizes に入れる
    static List<Integer> readAllLeafKeys(Pager pager, int rootPageNum, List<Integer> leafSizes)
            throws IOException {
        List<Integer> result = new ArrayList<>();
        ByteBuffer rootBb = pager.read(rootPageNum);
        List<Integer> leafPageNums = new ArrayList<>();
        if (rootBb.getInt(0) == 1) {
            leafPageNums.add(rootPageNum);
        } else {
            assertEquals(2, rootBb.getInt(0), "根の種類");
            InternalPage root = new InternalPage(rootBb);
            for (int i = 0; i <= root.getKeyCount(); i++) {
                leafPageNums.add(root.getChildPageNum(i));
            }
        }
        for (int leafPageNum : leafPageNums) {
            ByteBuffer bb = pager.read(leafPageNum);
            assertEquals(1, bb.getInt(0), "ページ " + leafPageNum + " は葉のはず（高さ 2 まで）");
            LeafPage leaf = new LeafPage(bb);
            leafSizes.add(leaf.getKeyCount());
            for (int i = 0; i < leaf.getKeyCount(); i++) {
                result.add(leaf.getKey(i));
            }
        }
        return result;
    }

    // 1〜n がちょうど1回ずつ、小さい順に並んでいるか
    static void assertOneToN(List<Integer> keys, int n) {
        assertEquals(n, keys.size(), "キーの数");
        for (int i = 0; i < n; i++) {
            assertEquals(i + 1, keys.get(i), "左から " + i + " 番目");
        }
    }

    // 0：空の木。根は葉（ページ1）で、何も見つからない。開き直しても同じ
    // 台帳の書き方（コンストラクタの順番）の誤りを見つける
    @Test
    void emptyTreeHasLeafRoot() throws IOException {
        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        assertEquals(1, tree.getRootPageNum());
        assertNull(tree.search(1));
        pager.close();

        Pager reopened = new Pager(file);
        BPTree again = new BPTree(reopened);
        assertEquals(1, again.getRootPageNum());
        assertNull(again.search(1));
        reopened.close();
    }

    // 1：1〜N を入れ、開き直して全部探す
    // 分割・セパレータ・書き戻し忘れ・台帳の書き直し忘れ
    @Test
    void allKeysFoundAfterReopen() throws IOException {
        buildAndClose(shuffledKeys(N));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        assertNotEquals(1, tree.getRootPageNum(), "分割で根が変わっているはず");
        for (int k = 1; k <= N; k++) {
            assertEquals(k * 10, tree.search(k), "key " + k);
        }
        pager.close();
    }

    // 2：0 と N+1 は見つからない
    // 端の子の選び方
    @Test
    void keysOutsideRangeAreNotFound() throws IOException {
        buildAndClose(shuffledKeys(N));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        assertNull(tree.search(0));
        assertNull(tree.search(N + 1));
        pager.close();
    }

    // 3：根のセパレータのキーそのものを探すと見つかる
    // 「同じキーは右」の約束の誤り（findChild の < と <= の取り違え）
    @Test
    void separatorKeysAreFound() throws IOException {
        buildAndClose(shuffledKeys(N));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        InternalPage root = new InternalPage(pager.read(tree.getRootPageNum()));
        assertTrue(root.getKeyCount() > 0);
        for (int i = 0; i < root.getKeyCount(); i++) {
            int sep = root.getKey(i);
            assertEquals(sep * 10, tree.search(sep), "separator " + sep);
        }
        pager.close();
    }

    // 4：全部の葉を左から順に読むと、1〜N が抜けも重複もなく並ぶ
    // 分割でキーが消える・増える、左右の取り違え
    @Test
    void leavesFromLeftToRightHoldOneToN() throws IOException {
        buildAndClose(shuffledKeys(N));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        List<Integer> sizes = new ArrayList<>();
        assertOneToN(readAllLeafKeys(pager, tree.getRootPageNum(), sizes), N);
        pager.close();
    }

    // 5：分割のあとに、既にあるキーを上書きする。値が変わり、全体の件数は変わらない
    // 分割後の上書きで、間違った葉を書き換える誤り
    @Test
    void overwriteAfterSplitKeepsCount() throws IOException {
        buildAndClose(shuffledKeys(N));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        for (int k = 7; k <= N; k += 7) {
            tree.insert(k, -k);
        }
        pager.close();

        Pager reopened = new Pager(file);
        BPTree again = new BPTree(reopened);
        for (int k = 1; k <= N; k++) {
            int expected = (k % 7 == 0) ? -k : k * 10;
            assertEquals(expected, again.search(k), "key " + k);
        }
        List<Integer> sizes = new ArrayList<>();
        assertOneToN(readAllLeafKeys(reopened, again.getRootPageNum(), sizes), N);
        reopened.close();
    }

    // 6：小さい順・大きい順に入れる（新しいキーが、いつも配列のいちばん後ろ・いちばん前に入る）
    // splitLeaf の並べ方（keys[j - 1] との比べ方）と、左右の件数の決め方の誤り
    @Test
    void ascendingAndDescendingOrders() throws IOException {
        List<Integer> asc = new ArrayList<>();
        for (int k = 1; k <= N; k++) {
            asc.add(k);
        }
        List<Integer> desc = new ArrayList<>(asc);
        Collections.reverse(desc);

        for (List<Integer> order : List.of(asc, desc)) {
            file = tempDir.resolve("tree-" + order.get(0) + ".db");
            buildAndClose(order);

            Pager pager = new Pager(file);
            BPTree tree = new BPTree(pager);
            for (int k = 1; k <= N; k++) {
                assertEquals(k * 10, tree.search(k), "first=" + order.get(0) + " key " + k);
            }
            List<Integer> sizes = new ArrayList<>();
            assertOneToN(readAllLeafKeys(pager, tree.getRootPageNum(), sizes), N);
            for (int s : sizes) {
                assertTrue(s > 0, "空の葉がある");
            }
            pager.close();
        }
    }

    // 7：最初の分割の直後。根は内部ページでセパレータ1個、葉は2枚、
    // 左右の件数の差は 0 か 1（奇数なら左が1件多い）
    // 最初の分割（新しい根を作る側）の誤り
    @Test
    void firstSplitMakesTwoBalancedLeaves() throws IOException {
        int full = LeafPageTest.FULL;
        buildAndClose(shuffledKeys(full + 1));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);
        InternalPage root = new InternalPage(pager.read(tree.getRootPageNum()));
        assertEquals(1, root.getKeyCount());

        List<Integer> sizes = new ArrayList<>();
        assertOneToN(readAllLeafKeys(pager, tree.getRootPageNum(), sizes), full + 1);
        assertEquals(2, sizes.size());
        int diff = sizes.get(0) - sizes.get(1);
        assertTrue(diff == 0 || diff == 1, "左 " + sizes.get(0) + " 右 " + sizes.get(1));
        pager.close();
    }
}
