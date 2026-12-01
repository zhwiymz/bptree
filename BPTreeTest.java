import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import key.KeyCodec;
import page.InternalPage;
import page.LeafPage;
import page.Pager;
import page.SlottedPage;
import testutil.TestKeys;

// 初めての分割（高さ 2 まで）。キーは int（KeyCodec.INT）、ページは 4096 バイト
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

    static BPTree<Integer> open(Pager pager) throws IOException {
        return new BPTree<>(pager, KeyCodec.INT);
    }

    // keys の順に入れて閉じる。値はキー×10
    void buildAndClose(List<Integer> keys) throws IOException {
        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        for (int k : keys) {
            tree.insert(k, k * 10);
        }
        pager.close();
    }

    // 根から、全部の葉を左から順に読み、キーを並べる（高さ 2 まで）。葉ごとのキーの数を leafSizes に入れる
    static List<Integer> readAllLeafKeys(Pager pager, int rootPageNum, List<Integer> leafSizes)
            throws IOException {
        List<Integer> leafPageNums = new ArrayList<>();
        ByteBuffer rootBb = pager.read(rootPageNum);
        if (SlottedPage.isLeaf(rootBb)) {
            leafPageNums.add(rootPageNum);
        } else {
            InternalPage root = new InternalPage(rootBb);
            for (int i = 0; i <= root.getKeyCount(); i++) {
                leafPageNums.add(root.getChildPageNum(i));
            }
        }
        List<Integer> result = new ArrayList<>();
        for (int leafPageNum : leafPageNums) {
            ByteBuffer bb = pager.read(leafPageNum);
            assertTrue(SlottedPage.isLeaf(bb), "ページ " + leafPageNum + " は葉のはず（高さ 2 まで）");
            LeafPage leaf = new LeafPage(bb);
            leafSizes.add(leaf.getKeyCount());
            for (int i = 0; i < leaf.getKeyCount(); i++) {
                result.add(KeyCodec.INT.decode(leaf.getKey(i)));
            }
        }
        return result;
    }

    static void assertOneToN(List<Integer> keys, int n) {
        assertEquals(n, keys.size(), "キーの数");
        for (int i = 0; i < n; i++) {
            assertEquals(i + 1, keys.get(i), "左から " + i + " 番目");
        }
    }

    // 0：空の木。ページは台帳(0)と根の葉(1)の2枚。根は葉で、何も見つからない。開き直しても同じ
    @Test
    void emptyTreeHasLeafRoot() throws IOException {
        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        assertEquals(2, pager.pageCount());
        assertEquals(1, tree.getRootPageNum());
        assertEquals(1, pager.read(0).getInt(0), "台帳の根");
        assertTrue(SlottedPage.isLeaf(pager.read(1)));
        assertNull(tree.search(1));
        pager.close();

        Pager reopened = new Pager(file);
        BPTree<Integer> again = open(reopened);
        assertEquals(2, reopened.pageCount(), "開き直してもページは増えない");
        assertEquals(1, again.getRootPageNum());
        assertNull(again.search(1));
        reopened.close();
    }

    // 1：分割しない件数なら、根は葉のまま
    @Test
    void fewKeysStayInRootLeaf() throws IOException {
        buildAndClose(TestKeys.shuffled(100));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        assertEquals(1, tree.getRootPageNum());
        assertEquals(2, pager.pageCount());
        for (int k = 1; k <= 100; k++) {
            assertEquals(k * 10, tree.search(k), "key " + k);
        }
        pager.close();
    }

    // 2：1〜N を入れ、開き直して全部探す
    @Test
    void allKeysFoundAfterReopen() throws IOException {
        buildAndClose(TestKeys.shuffled(N));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        assertNotEquals(1, tree.getRootPageNum(), "分割で根が変わっているはず");
        for (int k = 1; k <= N; k++) {
            assertEquals(k * 10, tree.search(k), "key " + k);
        }
        pager.close();
    }

    // 3：0 と N+1、負の数は見つからない
    @Test
    void keysOutsideRangeAreNotFound() throws IOException {
        buildAndClose(TestKeys.shuffled(N));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        assertNull(tree.search(0));
        assertNull(tree.search(N + 1));
        assertNull(tree.search(-1));
        assertNull(tree.search(Integer.MIN_VALUE));
        assertNull(tree.search(Integer.MAX_VALUE));
        pager.close();
    }

    // 4：根のセパレータのキーそのものを探すと見つかる（「同じキーは右」の約束）
    @Test
    void separatorKeysAreFound() throws IOException {
        buildAndClose(TestKeys.shuffled(N));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        InternalPage root = new InternalPage(pager.read(tree.getRootPageNum()));
        assertTrue(root.getKeyCount() > 0);
        for (int i = 0; i < root.getKeyCount(); i++) {
            int sep = KeyCodec.INT.decode(root.getKey(i));
            assertEquals(sep * 10, tree.search(sep), "separator " + sep);
        }
        pager.close();
    }

    // 5：全部の葉を左から順に読むと、1〜N が抜けも重複もなく並ぶ
    @Test
    void leavesFromLeftToRightHoldOneToN() throws IOException {
        buildAndClose(TestKeys.shuffled(N));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        assertOneToN(readAllLeafKeys(pager, tree.getRootPageNum(), new ArrayList<>()), N);
        pager.close();
    }

    // 6：分割のあとに上書きする。値が変わり、全体の件数は変わらない
    @Test
    void overwriteAfterSplitKeepsCount() throws IOException {
        buildAndClose(TestKeys.shuffled(N));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        int pagesBefore = pager.pageCount();
        for (int k = 7; k <= N; k += 7) {
            tree.insert(k, -k);
        }
        assertEquals(pagesBefore, pager.pageCount(), "上書きではページは増えない");
        pager.close();

        Pager reopened = new Pager(file);
        BPTree<Integer> again = open(reopened);
        for (int k = 1; k <= N; k++) {
            int expected = (k % 7 == 0) ? -k : k * 10;
            assertEquals(expected, again.search(k), "key " + k);
        }
        assertOneToN(readAllLeafKeys(reopened, again.getRootPageNum(), new ArrayList<>()), N);
        reopened.close();
    }

    // 7：小さい順・大きい順に入れる。空の葉はできない
    @Test
    void ascendingAndDescendingOrders() throws IOException {
        for (List<Integer> order : List.of(TestKeys.ascending(N), TestKeys.descending(N))) {
            file = tempDir.resolve("tree-" + order.get(0) + ".db");
            buildAndClose(order);

            Pager pager = new Pager(file);
            BPTree<Integer> tree = open(pager);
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

    // 8：最初の分割の直後。根はセパレータ1個、葉は2枚、左 171 件・右 170 件
    // 紙の計算：葉は 340 件で満杯。341 件（1件 12 バイト、合計 4092）を割る。
    // 171 件目で左 2052、170 件目で左 2040。半分 2046 からの距離はどちらも 6 なので、左が多い 171
    // ページは台帳・左の葉・右の葉・新しい根の 4 枚。根はページ 3
    @Test
    void firstSplitMakesTwoBalancedLeaves() throws IOException {
        int full = TestKeys.entriesPerEmptyPage(4096, 4);
        assertEquals(340, full);
        buildAndClose(TestKeys.shuffled(full + 1));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = open(pager);
        assertEquals(4, pager.pageCount());
        assertEquals(3, tree.getRootPageNum());
        InternalPage root = new InternalPage(pager.read(tree.getRootPageNum()));
        assertEquals(1, root.getKeyCount());
        assertEquals(1, root.getChildPageNum(0), "左の葉は元の番号");
        assertEquals(2, root.getChildPageNum(1), "右の葉は末尾に足した番号");
        assertEquals(172, KeyCodec.INT.decode(root.getKey(0)), "セパレータは右の葉の先頭");

        List<Integer> sizes = new ArrayList<>();
        assertOneToN(readAllLeafKeys(pager, tree.getRootPageNum(), sizes), full + 1);
        assertEquals(List.of(171, 170), sizes);
        pager.close();
    }

    // 9：台帳にキーの型が書いてある。int で作ったファイルを String の木として開くと例外
    // （BPTree のコンストラクタの TODO を実装するまでは失敗する）
    @Test
    void openingWithAnotherKeyTypeFails() throws IOException {
        buildAndClose(TestKeys.shuffled(100));

        Pager pager = new Pager(file);
        assertEquals(1, pager.read(0).getInt(4), "台帳のキーの型（int）");
        assertThrows(IllegalStateException.class, () -> new BPTree<>(pager, KeyCodec.STRING));
        pager.close();
    }
}
