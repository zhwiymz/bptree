package v1;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// 背骨4：任意の高さ（HANDOFF 6.5）
class BPTreeHeightTest {

    // 小さいページ。葉 6 件、内部 6 個で満杯になる（紙の計算）
    static final int SMALL_PAGE_SIZE = 64;
    // 小さいページで入れる件数。分割が何段も上へ伝わる
    static final int SMALL_N = 3000;
    // 4096 バイトのページで入れる件数
    static final int BIG_N = 1_000_000;

    @TempDir
    Path tempDir;

    // 1〜n を seed 固定で shuffle した並び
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

    // keys の順に入れて閉じる。値はキー×10
    static void buildAndClose(Path file, int pageSize, List<Integer> keys) throws IOException {
        Pager pager = new Pager(file, pageSize);
        BPTree tree = new BPTree(pager);
        for (int k : keys) {
            tree.insert(k, k * 10);
        }
        pager.close();
    }

    static boolean isLeaf(ByteBuffer bb) {
        return bb.getInt(Const.TYPE_OFFSET) == Const.TYPE_LEAF;
    }

    // 根から子0 をたどって、葉までの段の数を数える（葉1枚だけなら 1）
    static int height(Pager pager, int rootPageNum) throws IOException {
        int h = 1;
        ByteBuffer bb = pager.read(rootPageNum);
        while (!isLeaf(bb)) {
            assertEquals(Const.TYPE_INTERNAL, bb.getInt(Const.TYPE_OFFSET), "種類");
            bb = pager.read(new InternalPage(bb).getChildPageNum(0));
            h++;
        }
        return h;
    }

    // 木全体をたどった結果
    static class Walk {
        List<Integer> leafKeys = new ArrayList<>(); // 葉を左から順に読んだキー
        List<Integer> leafDepths = new ArrayList<>(); // 各葉の深さ（根＝1）
        List<Integer> internalKeys = new ArrayList<>(); // 内部ページのキー全部
    }

    // pageNum の下を左から順にたどる。
    // このページの下のキーは lo 以上・hi より小さいはず（null は端＝制限なし）。セパレータの約束（HANDOFF 5.3）
    static void walk(Pager pager, int pageNum, Integer lo, Integer hi, int depth, Walk w)
            throws IOException {
        ByteBuffer bb = pager.read(pageNum);
        if (isLeaf(bb)) {
            LeafPage leaf = new LeafPage(bb);
            assertTrue(leaf.getKeyCount() > 0, "空の葉 " + pageNum);
            for (int i = 0; i < leaf.getKeyCount(); i++) {
                int k = leaf.getKey(i);
                assertInRange(k, lo, hi, "葉 " + pageNum);
                w.leafKeys.add(k);
            }
            w.leafDepths.add(depth);
            return;
        }
        assertEquals(Const.TYPE_INTERNAL, bb.getInt(Const.TYPE_OFFSET), "ページ " + pageNum + " の種類");
        InternalPage internal = new InternalPage(bb);
        int n = internal.getKeyCount();
        assertTrue(n > 0, "キーが無い内部ページ " + pageNum);
        for (int i = 0; i < n; i++) {
            int k = internal.getKey(i);
            assertInRange(k, lo, hi, "内部 " + pageNum);
            if (i > 0) {
                assertTrue(internal.getKey(i - 1) < k, "内部 " + pageNum + " のキーが小さい順でない");
            }
            w.internalKeys.add(k);
        }
        // 子 i の下は [キー i−1, キー i)
        for (int i = 0; i <= n; i++) {
            Integer childLo = (i == 0) ? lo : Integer.valueOf(internal.getKey(i - 1));
            Integer childHi = (i == n) ? hi : Integer.valueOf(internal.getKey(i));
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

    // 1〜n がちょうど1回ずつ、小さい順に並んでいるか
    static void assertOneToN(List<Integer> keys, int n) {
        assertEquals(n, keys.size(), "キーの数");
        for (int i = 0; i < n; i++) {
            assertEquals(i + 1, keys.get(i), "左から " + i + " 番目");
        }
    }

    // 小さいページで入れ、開き直して確かめる（3 と 4 の中身）
    void checkSmallTree(List<Integer> order, String name) throws IOException {
        Path file = tempDir.resolve(name + ".db");
        buildAndClose(file, SMALL_PAGE_SIZE, order);

        Pager pager = new Pager(file, SMALL_PAGE_SIZE);
        BPTree tree = new BPTree(pager);

        // 3：高さが 4 以上
        int h = height(pager, tree.getRootPageNum());
        assertTrue(h >= 4, name + "：高さ " + h);

        // 3：全部探すと見つかる。0 と n+1 は見つからない
        for (int k = 1; k <= SMALL_N; k++) {
            assertEquals(k * 10, tree.search(k), name + "：key " + k);
        }
        assertNull(tree.search(0));
        assertNull(tree.search(SMALL_N + 1));

        // 3：全部の葉を左から順に読むと 1〜N。どの葉も同じ深さ。セパレータの約束が全部のページで成り立つ
        Walk w = new Walk();
        walk(pager, tree.getRootPageNum(), null, null, 1, w);
        assertOneToN(w.leafKeys, SMALL_N);
        for (int d : w.leafDepths) {
            assertEquals(h, d, name + "：葉の深さがそろっていない");
        }

        // 4：内部ページのキー（上に移したキーを含む）を探すと見つかる
        for (int k : w.internalKeys) {
            assertEquals(k * 10, tree.search(k), name + "：内部ページのキー " + k);
        }

        pager.close();
    }

    // 3・4：小さいページ、shuffle した順
    // 分割が何段も上へ伝わる場合。splitInternal の並べ方・m の取り方・親へ上げるキーの誤り
    @Test
    void smallPagesShuffled() throws IOException {
        checkSmallTree(shuffledKeys(SMALL_N), "shuffled");
    }

    // 3・4：小さいページ、小さい順・大きい順
    // 新しいキーが、いつも内部ページの配列のいちばん後ろ・いちばん前に入る場合
    @Test
    void smallPagesAscendingAndDescending() throws IOException {
        List<Integer> asc = ascendingKeys(SMALL_N);
        List<Integer> desc = new ArrayList<>(asc);
        Collections.reverse(desc);
        checkSmallTree(asc, "asc");
        checkSmallTree(desc, "desc");
    }

    // 小さいページで、分割のあとに上書きする。件数は変わらず、値が変わる
    // 何段も割れたあとで、間違った葉を書き換える誤り
    @Test
    void smallPagesOverwrite() throws IOException {
        Path file = tempDir.resolve("overwrite.db");
        buildAndClose(file, SMALL_PAGE_SIZE, shuffledKeys(SMALL_N));

        Pager pager = new Pager(file, SMALL_PAGE_SIZE);
        BPTree tree = new BPTree(pager);
        for (int k = 7; k <= SMALL_N; k += 7) {
            tree.insert(k, -k);
        }
        pager.close();

        Pager reopened = new Pager(file, SMALL_PAGE_SIZE);
        BPTree again = new BPTree(reopened);
        for (int k = 1; k <= SMALL_N; k++) {
            int expected = (k % 7 == 0) ? -k : k * 10;
            assertEquals(expected, again.search(k), "key " + k);
        }
        Walk w = new Walk();
        walk(reopened, again.getRootPageNum(), null, null, 1, w);
        assertOneToN(w.leafKeys, SMALL_N);
        reopened.close();
    }

    // 1・2：4096 バイトのページで 100万件。開き直して全部探す。高さは紙の計算と照らす
    // 分割の伝播・根の付け替え・書き戻し忘れ。計算量の理解（本の2.3節）
    // 時間がかかるので slow の印を付けている
    @Tag("slow")
    @Test
    void millionKeys() throws IOException {
        Path file = tempDir.resolve("million.db");
        buildAndClose(file, Pager.DEFAULT_PAGE_SIZE, shuffledKeys(BIG_N));

        Pager pager = new Pager(file);
        BPTree tree = new BPTree(pager);

        // 紙の計算：全部満杯のとき 3、全部半分のとき 3
        int h = height(pager, tree.getRootPageNum());
        assertEquals(3, h, "高さ");

        for (int k = 1; k <= BIG_N; k++) {
            assertEquals(k * 10, tree.search(k), "key " + k);
        }
        assertNull(tree.search(0));
        assertNull(tree.search(BIG_N + 1));
        pager.close();
    }
}
