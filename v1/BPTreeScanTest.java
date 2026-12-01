package v1;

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

// 背骨5：範囲検索（HANDOFF 7.3）
// どのテストも、入れたあと Pager を閉じて開き直してから scan する（7.3 の5：リンクの書き戻し忘れ）
class BPTreeScanTest {

    // 小さいページ（葉 6 件）。葉がたくさんでき、リンクを何度もたどる
    static final int SMALL_PAGE_SIZE = 64;
    static final int SMALL_N = 3000;
    // 4096 バイトのページ
    static final int BIG_N = 10000;

    @TempDir
    Path tempDir;

    static List<Integer> shuffledKeys(int n) {
        List<Integer> keys = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            keys.add(k);
        }
        Collections.shuffle(keys, new Random(10));
        return keys;
    }

    static List<Integer> ascendingKeys(int n) {
        List<Integer> keys = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            keys.add(k);
        }
        return keys;
    }

    static List<Integer> descendingKeys(int n) {
        List<Integer> keys = ascendingKeys(n);
        Collections.reverse(keys);
        return keys;
    }

    // keys の順に入れて閉じ、開き直した木を返す（Pager は呼んだ側で閉じる）
    Pager buildAndReopen(String name, int pageSize, List<Integer> keys) throws IOException {
        Path file = tempDir.resolve(name + ".db");
        Pager pager = new Pager(file, pageSize);
        BPTree tree = new BPTree(pager);
        for (int k : keys) {
            tree.insert(k, k * 10);
        }
        pager.close();
        return new Pager(file, pageSize);
    }

    // scan(from, to) の結果が、キー max(from,1)〜min(to,n) を順に全部、値はキー×10 になっているか
    static void assertScan(BPTree tree, int from, int to, int n) throws IOException {
        List<BPTree.Entry> result = tree.scan(from, to);
        int lo = Math.max(from, 1);
        int hi = Math.min(to, n);
        String where = "scan(" + from + ", " + to + ")";
        if (lo > hi) {
            assertTrue(result.isEmpty(), where + " は空のはず。実際は " + result.size() + " 件");
            return;
        }
        assertEquals(hi - lo + 1, result.size(), where + " の件数");
        for (int i = 0; i < result.size(); i++) {
            int k = lo + i;
            assertEquals(new BPTree.Entry(k, k * 10), result.get(i), where + " の " + i + " 件目");
        }
    }

    // 子をたどって（リンクを使わずに）、葉のページ番号を左から順に集める
    static void collectLeafPageNums(Pager pager, int pageNum, List<Integer> out) throws IOException {
        ByteBuffer bb = pager.read(pageNum);
        if (bb.getInt(Const.TYPE_OFFSET) == Const.TYPE_LEAF) {
            out.add(pageNum);
            return;
        }
        InternalPage internal = new InternalPage(bb);
        for (int i = 0; i <= internal.getKeyCount(); i++) {
            collectLeafPageNums(pager, internal.getChildPageNum(i), out);
        }
    }

    // 1：from・to を seed 固定の乱数で何通りも選ぶ
    // リンクの張り方の誤り（分割の順によっては、葉が飛ばされる）
    @Test
    void randomRanges() throws IOException {
        Pager pager = buildAndReopen("random", SMALL_PAGE_SIZE, shuffledKeys(SMALL_N));
        BPTree tree = new BPTree(pager);
        Random rnd = new Random(20);
        for (int t = 0; t < 500; t++) {
            // 1〜N の少し外側も含めて選ぶ
            int from = rnd.nextInt(SMALL_N + 20) - 10;
            int to = from + rnd.nextInt(100);
            assertScan(tree, from, to, SMALL_N);
        }
        pager.close();
    }

    // 2：葉の境目をまたぐ範囲。境目の手前・ちょうど・先の組み合わせ
    // 葉の終わりの判定、次の葉の読み始め（i = 0）
    @Test
    void rangesAcrossLeafBoundaries() throws IOException {
        Pager pager = buildAndReopen("boundary", SMALL_PAGE_SIZE, shuffledKeys(SMALL_N));
        BPTree tree = new BPTree(pager);

        List<Integer> leafPageNums = new ArrayList<>();
        collectLeafPageNums(pager, tree.getRootPageNum(), leafPageNums);
        assertTrue(leafPageNums.size() > 100, "葉がたくさんあるはず");

        // 2枚目以降の葉の先頭のキー＝境目
        for (int idx = 1; idx < leafPageNums.size(); idx++) {
            int first = new LeafPage(pager.read(leafPageNums.get(idx))).getKey(0);
            assertScan(tree, first - 1, first, SMALL_N); // 前の葉の最後と、この葉の先頭
            assertScan(tree, first, first, SMALL_N); // 境目のキーだけ（from が葉の先頭）
            assertScan(tree, first - 1, first - 1, SMALL_N); // 前の葉の最後だけ（to が葉の最後）
            assertScan(tree, first - 3, first + 3, SMALL_N); // またぐ
        }
        pager.close();
    }

    // 3：from > to、範囲がすべて 1〜N の外、片側だけ外
    // 終わりの判定
    @Test
    void emptyAndOutsideRanges() throws IOException {
        Pager pager = buildAndReopen("outside", SMALL_PAGE_SIZE, shuffledKeys(SMALL_N));
        BPTree tree = new BPTree(pager);
        assertScan(tree, 10, 5, SMALL_N); // from > to
        assertScan(tree, -100, 0, SMALL_N); // 全部左の外
        assertScan(tree, SMALL_N + 1, SMALL_N + 100, SMALL_N); // 全部右の外
        assertScan(tree, -100, 5, SMALL_N); // 左だけ外
        assertScan(tree, SMALL_N - 5, SMALL_N + 100, SMALL_N); // 右だけ外
        assertScan(tree, 7, 7, SMALL_N); // 1件だけ
        pager.close();
    }

    // 4：scan(1, N) で全部。小さいページ（葉がたくさん）と 4096 バイトのページ
    // リンクが途中で切れている誤り
    @Test
    void scanAll() throws IOException {
        Pager small = buildAndReopen("all-small", SMALL_PAGE_SIZE, shuffledKeys(SMALL_N));
        assertScan(new BPTree(small), 1, SMALL_N, SMALL_N);
        small.close();

        Pager big = buildAndReopen("all-big", Pager.DEFAULT_PAGE_SIZE, shuffledKeys(BIG_N));
        assertScan(new BPTree(big), 1, BIG_N, BIG_N);
        assertScan(new BPTree(big), Integer.MIN_VALUE, Integer.MAX_VALUE, BIG_N);
        big.close();
    }

    // 4：小さい順・大きい順に入れる
    // 小さい順：いつも右端の葉が割れる（右の葉の「次」が −1 になる場合）
    // 大きい順：いつも左端の葉が割れる（左の葉の「次」を、新しい右の葉に付け替える場合）
    @Test
    void scanAllAscendingAndDescending() throws IOException {
        Pager asc = buildAndReopen("asc", SMALL_PAGE_SIZE, ascendingKeys(SMALL_N));
        assertScan(new BPTree(asc), 1, SMALL_N, SMALL_N);
        asc.close();

        Pager desc = buildAndReopen("desc", SMALL_PAGE_SIZE, descendingKeys(SMALL_N));
        assertScan(new BPTree(desc), 1, SMALL_N, SMALL_N);
        desc.close();
    }

    // リンクをたどった葉の並びが、子をたどった葉の並びと同じ。いちばん右の葉の「次」は −1
    // 葉が飛ばされる・順番が入れ替わる・リンクが輪になる誤りを、scan を通さずに直接見る
    @Test
    void linksMatchTreeOrder() throws IOException {
        Pager pager = buildAndReopen("links", SMALL_PAGE_SIZE, shuffledKeys(SMALL_N));
        BPTree tree = new BPTree(pager);

        List<Integer> byChildren = new ArrayList<>();
        collectLeafPageNums(pager, tree.getRootPageNum(), byChildren);

        List<Integer> byLinks = new ArrayList<>();
        int pageNum = byChildren.get(0);
        while (pageNum != Const.NO_PAGE) {
            byLinks.add(pageNum);
            assertTrue(byLinks.size() <= byChildren.size(), "リンクが輪になっている");
            pageNum = new LeafPage(pager.read(pageNum)).getNextLeafPageNum();
        }
        assertEquals(byChildren, byLinks);
        pager.close();
    }
}
