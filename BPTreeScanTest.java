import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import common.Const;
import key.KeyCodec;
import page.InternalPage;
import page.LeafPage;
import page.Pager;
import page.SlottedPage;
import testutil.TestKeys;

// 範囲検索（BPTree.scan）。キーは int（KeyCodec.INT）
// どのテストも、入れたあと Pager を閉じて開き直してから scan する（次の葉のリンクの書き戻し忘れを見つけるため）
class BPTreeScanTest {

    static final int SMALL_PAGE_SIZE = 64;
    static final int BIG_PAGE_SIZE = 4096;
    static final int SMALL_N = 3000;
    static final int BIG_N = 10000;

    @TempDir
    Path tempDir;

    // keys の順に入れて閉じ、開き直した Pager を返す（呼んだ側で閉じる）
    Pager buildAndReopen(String name, int pageSize, List<Integer> keys) throws IOException {
        Path file = tempDir.resolve(name + ".db");
        Pager pager = new Pager(file, pageSize);
        BPTree<Integer> tree = new BPTree<>(pager, KeyCodec.INT);
        for (int k : keys) {
            tree.insert(k, k * 10);
        }
        pager.close();
        return new Pager(file, pageSize);
    }

    static BPTree<Integer> open(Pager pager) throws IOException {
        return new BPTree<>(pager, KeyCodec.INT);
    }

    // 1〜n が入った木で、scan(from, to) が キー max(from,1)〜min(to,n) を順に全部、値はキー×10 で返すか
    static void assertScan(BPTree<Integer> tree, int from, int to, int n) throws IOException {
        List<BPTree.Entry<Integer>> result = tree.scan(from, to);
        long lo = Math.max(from, 1);
        long hi = Math.min(to, n);
        String where = "scan(" + from + ", " + to + ")";
        if (lo > hi) {
            assertTrue(result.isEmpty(), where + " は空のはず。実際は " + result.size() + " 件");
            return;
        }
        assertEquals(hi - lo + 1, result.size(), where + " の件数");
        for (int i = 0; i < result.size(); i++) {
            int k = (int) lo + i;
            assertEquals(new BPTree.Entry<>(k, k * 10), result.get(i), where + " の " + i + " 件目");
        }
    }

    // 子をたどって（リンクを使わずに）、葉のページ番号を左から順に集める
    static void collectLeafPageNums(Pager pager, int pageNum, List<Integer> out) throws IOException {
        ByteBuffer bb = pager.read(pageNum);
        if (SlottedPage.isLeaf(bb)) {
            out.add(pageNum);
            return;
        }
        InternalPage internal = new InternalPage(bb);
        for (int i = 0; i <= internal.getKeyCount(); i++) {
            collectLeafPageNums(pager, internal.getChildPageNum(i), out);
        }
    }

    // 1：空の木の scan は空
    @Test
    void emptyTree() throws IOException {
        Pager pager = buildAndReopen("empty", SMALL_PAGE_SIZE, List.of());
        assertTrue(open(pager).scan(Integer.MIN_VALUE, Integer.MAX_VALUE).isEmpty());
        pager.close();
    }

    // 2：from・to を乱数で何通りも選ぶ（リンクの張り方の誤り）
    @Test
    void randomRanges() throws IOException {
        Pager pager = buildAndReopen("random", SMALL_PAGE_SIZE, TestKeys.shuffled(SMALL_N));
        BPTree<Integer> tree = open(pager);
        Random rnd = new Random(20);
        for (int t = 0; t < 500; t++) {
            int from = rnd.nextInt(SMALL_N + 20) - 10;
            int to = from + rnd.nextInt(100);
            assertScan(tree, from, to, SMALL_N);
        }
        pager.close();
    }

    // 3：葉の境目をまたぐ範囲（葉の終わりの判定、次の葉の読み始め）
    @Test
    void rangesAcrossLeafBoundaries() throws IOException {
        Pager pager = buildAndReopen("boundary", SMALL_PAGE_SIZE, TestKeys.shuffled(SMALL_N));
        BPTree<Integer> tree = open(pager);

        List<Integer> leafPageNums = new ArrayList<>();
        collectLeafPageNums(pager, tree.getRootPageNum(), leafPageNums);
        assertTrue(leafPageNums.size() > 100, "葉がたくさんあるはず");

        for (int idx = 1; idx < leafPageNums.size(); idx++) {
            int first = KeyCodec.INT.decode(new LeafPage(pager.read(leafPageNums.get(idx))).getKey(0));
            assertScan(tree, first - 1, first, SMALL_N);
            assertScan(tree, first, first, SMALL_N);
            assertScan(tree, first - 1, first - 1, SMALL_N);
            assertScan(tree, first - 3, first + 3, SMALL_N);
        }
        pager.close();
    }

    // 4：from > to、範囲が全部外、片側だけ外、1件だけ（終わりの判定）
    @Test
    void emptyAndOutsideRanges() throws IOException {
        Pager pager = buildAndReopen("outside", SMALL_PAGE_SIZE, TestKeys.shuffled(SMALL_N));
        BPTree<Integer> tree = open(pager);
        assertScan(tree, 10, 5, SMALL_N);
        assertScan(tree, -100, 0, SMALL_N);
        assertScan(tree, SMALL_N + 1, SMALL_N + 100, SMALL_N);
        assertScan(tree, -100, 5, SMALL_N);
        assertScan(tree, SMALL_N - 5, SMALL_N + 100, SMALL_N);
        assertScan(tree, 7, 7, SMALL_N);
        pager.close();
    }

    // 5：scan で全部。小さいページと 4096 バイトのページ。int の最小〜最大でも
    @Test
    void scanAll() throws IOException {
        Pager small = buildAndReopen("all-small", SMALL_PAGE_SIZE, TestKeys.shuffled(SMALL_N));
        assertScan(open(small), 1, SMALL_N, SMALL_N);
        small.close();

        Pager big = buildAndReopen("all-big", BIG_PAGE_SIZE, TestKeys.shuffled(BIG_N));
        assertScan(open(big), 1, BIG_N, BIG_N);
        assertScan(open(big), Integer.MIN_VALUE, Integer.MAX_VALUE, BIG_N);
        big.close();
    }

    // 6：小さい順（いつも右端の葉が割れる）・大きい順（いつも左端の葉が割れる）
    @Test
    void scanAllAscendingAndDescending() throws IOException {
        Pager asc = buildAndReopen("asc", SMALL_PAGE_SIZE, TestKeys.ascending(SMALL_N));
        assertScan(open(asc), 1, SMALL_N, SMALL_N);
        asc.close();

        Pager desc = buildAndReopen("desc", SMALL_PAGE_SIZE, TestKeys.descending(SMALL_N));
        assertScan(open(desc), 1, SMALL_N, SMALL_N);
        desc.close();
    }

    // 7：リンクをたどった葉の並びが、子をたどった葉の並びと同じ。いちばん右の葉の「次」は −1
    @Test
    void linksMatchTreeOrder() throws IOException {
        Pager pager = buildAndReopen("links", SMALL_PAGE_SIZE, TestKeys.shuffled(SMALL_N));
        BPTree<Integer> tree = open(pager);

        List<Integer> byChildren = new ArrayList<>();
        collectLeafPageNums(pager, tree.getRootPageNum(), byChildren);

        List<Integer> byLinks = new ArrayList<>();
        int pageNum = byChildren.get(0);
        while (pageNum != Const.NOPAGE_PAGENUM) {
            byLinks.add(pageNum);
            assertTrue(byLinks.size() <= byChildren.size(), "リンクが輪になっている");
            pageNum = new LeafPage(pager.read(pageNum)).getNextLeafPageNum();
        }
        assertEquals(byChildren, byLinks);
        pager.close();
    }

    // 8：負のキーをまたぐ範囲。−500〜500 を入れて、0 の前後を読む（KeyCodec.INT の順序）
    @Test
    void negativeKeys() throws IOException {
        List<Integer> keys = new ArrayList<>();
        for (int k = -500; k <= 500; k++) {
            keys.add(k);
        }
        Collections.shuffle(keys, new Random(10));
        Pager pager = buildAndReopen("negative", SMALL_PAGE_SIZE, keys);
        BPTree<Integer> tree = open(pager);

        List<BPTree.Entry<Integer>> result = tree.scan(-10, 10);
        assertEquals(21, result.size());
        for (int i = 0; i < result.size(); i++) {
            int k = -10 + i;
            assertEquals(new BPTree.Entry<>(k, k * 10), result.get(i));
        }
        assertEquals(1001, tree.scan(Integer.MIN_VALUE, Integer.MAX_VALUE).size());
        pager.close();
    }
}
