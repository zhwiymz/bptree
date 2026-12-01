import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import key.KeyCodec;
import page.InternalPage;
import page.LeafPage;
import page.Pager;
import page.SlottedPage;
import testutil.TestKeys;

// 任意の高さ（内部ページの分割・根の作り直しの繰り返し）。キーは int（KeyCodec.INT）
class BPTreeHeightTest {

    // 小さいページ。int のキー（1件 12 バイト）なら、葉も内部も (64 − 14) ÷ 12 ＝ 4 件で満杯
    static final int SMALL_PAGE_SIZE = 64;
    static final int SMALL_N = 3000;
    static final int BIG_N = 1_000_000;

    @TempDir
    Path tempDir;

    static void buildAndClose(Path file, int pageSize, List<Integer> keys) throws IOException {
        Pager pager = new Pager(file, pageSize);
        BPTree<Integer> tree = new BPTree<>(pager, KeyCodec.INT);
        for (int k : keys) {
            tree.insert(k, k * 10);
        }
        pager.close();
    }

    static int keyOf(SlottedPage page, int i) {
        return KeyCodec.INT.decode(page.getKey(i));
    }

    // 根から子0 をたどって、葉までの段の数を数える（葉1枚だけなら 1）
    static int height(Pager pager, int rootPageNum) throws IOException {
        int h = 1;
        ByteBuffer bb = pager.read(rootPageNum);
        while (!SlottedPage.isLeaf(bb)) {
            bb = pager.read(new InternalPage(bb).getChildPageNum(0));
            h++;
        }
        return h;
    }

    static class Walk {
        List<Integer> leafKeys = new ArrayList<>();
        List<Integer> leafDepths = new ArrayList<>();
        List<Integer> internalKeys = new ArrayList<>();
    }

    // pageNum の下を左から順にたどる。このページの下のキーは lo 以上・hi より小さいはず（null は制限なし）
    static void walk(Pager pager, int pageNum, Integer lo, Integer hi, int depth, Walk w) throws IOException {
        ByteBuffer bb = pager.read(pageNum);
        if (SlottedPage.isLeaf(bb)) {
            LeafPage leaf = new LeafPage(bb);
            assertTrue(leaf.getKeyCount() > 0, "空の葉 " + pageNum);
            for (int i = 0; i < leaf.getKeyCount(); i++) {
                int k = keyOf(leaf, i);
                assertInRange(k, lo, hi, "葉 " + pageNum);
                w.leafKeys.add(k);
            }
            w.leafDepths.add(depth);
            return;
        }
        InternalPage internal = new InternalPage(bb);
        int n = internal.getKeyCount();
        assertTrue(n > 0, "キーが無い内部ページ " + pageNum);
        for (int i = 0; i < n; i++) {
            int k = keyOf(internal, i);
            assertInRange(k, lo, hi, "内部 " + pageNum);
            if (i > 0) {
                assertTrue(keyOf(internal, i - 1) < k, "内部 " + pageNum + " のキーが小さい順でない");
            }
            w.internalKeys.add(k);
        }
        // 子 i の下は [キー i−1, キー i)
        for (int i = 0; i <= n; i++) {
            Integer childLo = (i == 0) ? lo : Integer.valueOf(keyOf(internal, i - 1));
            Integer childHi = (i == n) ? hi : Integer.valueOf(keyOf(internal, i));
            walk(pager, internal.getChildPageNum(i), childLo, childHi, depth + 1, w);
        }
    }

    static void assertInRange(int k, Integer lo, Integer hi, String where) {
        if (lo != null) {
            assertTrue(lo <= k, where + "：キー " + k + " がセパレータ " + lo + " より小さい");
        }
        if (hi != null) {
            assertTrue(k < hi, where + "：キー " + k + " がセパレータ " + hi + " 以上");
        }
    }

    static void assertOneToN(List<Integer> keys, int n) {
        assertEquals(n, keys.size(), "キーの数");
        for (int i = 0; i < n; i++) {
            assertEquals(i + 1, keys.get(i), "左から " + i + " 番目");
        }
    }

    // 入れて閉じ、開き直して、次を確かめる
    // 高さが 4 以上、全部見つかる、葉を左から読むと 1〜N、葉の深さがそろう、
    // 各ページのキーが親のセパレータの範囲に収まる、内部ページのキー（セパレータ）も葉にある
    void checkSmallTree(List<Integer> order, String name) throws IOException {
        Path file = tempDir.resolve(name + ".db");
        buildAndClose(file, SMALL_PAGE_SIZE, order);

        Pager pager = new Pager(file, SMALL_PAGE_SIZE);
        BPTree<Integer> tree = new BPTree<>(pager, KeyCodec.INT);

        int h = height(pager, tree.getRootPageNum());
        assertTrue(h >= 4, name + "：高さ " + h);

        for (int k = 1; k <= SMALL_N; k++) {
            assertEquals(k * 10, tree.search(k), name + "：key " + k);
        }
        assertNull(tree.search(0));
        assertNull(tree.search(SMALL_N + 1));

        Walk w = new Walk();
        walk(pager, tree.getRootPageNum(), null, null, 1, w);
        assertOneToN(w.leafKeys, SMALL_N);
        for (int d : w.leafDepths) {
            assertEquals(h, d, name + "：葉の深さがそろっていない");
        }
        for (int k : w.internalKeys) {
            assertEquals(k * 10, tree.search(k), name + "：内部ページのキー " + k);
        }
        pager.close();
    }

    @Test
    void smallPagesShuffled() throws IOException {
        checkSmallTree(TestKeys.shuffled(SMALL_N), "shuffled");
    }

    @Test
    void smallPagesAscendingAndDescending() throws IOException {
        checkSmallTree(TestKeys.ascending(SMALL_N), "asc");
        checkSmallTree(TestKeys.descending(SMALL_N), "desc");
    }

    // 分割のあとに上書きしても、件数と並びは変わらない
    @Test
    void smallPagesOverwrite() throws IOException {
        Path file = tempDir.resolve("overwrite.db");
        buildAndClose(file, SMALL_PAGE_SIZE, TestKeys.shuffled(SMALL_N));

        Pager pager = new Pager(file, SMALL_PAGE_SIZE);
        BPTree<Integer> tree = new BPTree<>(pager, KeyCodec.INT);
        for (int k = 7; k <= SMALL_N; k += 7) {
            tree.insert(k, -k);
        }
        pager.close();

        Pager reopened = new Pager(file, SMALL_PAGE_SIZE);
        BPTree<Integer> again = new BPTree<>(reopened, KeyCodec.INT);
        for (int k = 1; k <= SMALL_N; k++) {
            int expected = (k % 7 == 0) ? -k : k * 10;
            assertEquals(expected, again.search(k), "key " + k);
        }
        Walk w = new Walk();
        walk(reopened, again.getRootPageNum(), null, null, 1, w);
        assertOneToN(w.leafKeys, SMALL_N);
        reopened.close();
    }

    // 4096 バイトのページで 100万件。int のキーは1件 12 バイトなので、葉も内部も 340 件で満杯
    // 紙の計算：全部満杯なら葉 2942 枚 → 内部 9 枚 → 根、全部半分なら葉 5883 枚 → 内部 35 枚 → 根。どちらも高さ 3
    // 時間がかかるので "slow" のタグを付けている
    @Tag("slow")
    @Test
    void millionKeys() throws IOException {
        Path file = tempDir.resolve("million.db");
        buildAndClose(file, 4096, TestKeys.shuffled(BIG_N));

        Pager pager = new Pager(file);
        BPTree<Integer> tree = new BPTree<>(pager, KeyCodec.INT);
        assertEquals(3, height(pager, tree.getRootPageNum()), "高さ");
        for (int k = 1; k <= BIG_N; k++) {
            assertEquals(k * 10, tree.search(k), "key " + k);
        }
        pager.close();
    }
}
