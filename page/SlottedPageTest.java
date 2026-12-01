package page;

import static org.junit.jupiter.api.Assertions.*;
import static testutil.TestKeys.utf8;

import java.nio.ByteBuffer;

import org.junit.jupiter.api.Test;

// SlottedPage の共通部分（大きさの計算・比べ方・セルの位置）。SlottedPage は abstract なので LeafPage で作る
class SlottedPageTest {

    // 1：セルの大きさ ＝ 2 ＋ キー ＋ 4、1件の大きさ ＝ スロット2 ＋ セル
    @Test
    void sizes() {
        assertEquals(6, SlottedPage.cellSizeOf(0));
        assertEquals(9, SlottedPage.cellSizeOf(3));
        assertEquals(8, SlottedPage.entrySizeOf(0));
        assertEquals(11, SlottedPage.entrySizeOf(3));
    }

    // 2：キーの長さの上限 ＝ (pageSize − 14) / 2 − 8。4096 なら 2033、64 なら 17
    // 上限の長さの件が、空のページにちょうど 2 件入る（3 件は入らない）
    @Test
    void maxKeyLength() {
        assertEquals(2033, SlottedPage.maxKeyLength(4096));
        assertEquals(17, SlottedPage.maxKeyLength(64));

        for (int pageSize : new int[] { 64, 4096 }) {
            int max = SlottedPage.maxKeyLength(pageSize);
            LeafPage p = new LeafPage(pageSize);
            assertTrue(p.insert(utf8("a".repeat(max)), 1), pageSize + "：1件目");
            assertTrue(p.insert(utf8("b".repeat(max)), 2), pageSize + "：2件目");
            assertFalse(p.insert(utf8("c".repeat(max)), 3), pageSize + "：3件目は入らない");
        }
    }

    // 3：比べ方は符号なしのバイトの辞書順。0x80 は 0x7F より大きい。先頭が同じなら短いほうが前
    @Test
    void compareKeysIsUnsignedLexicographic() {
        assertTrue(SlottedPage.compareKeys(new byte[] { 0x7F }, new byte[] { (byte) 0x80 }) < 0);
        assertTrue(SlottedPage.compareKeys(utf8("ab"), utf8("abc")) < 0);
        assertTrue(SlottedPage.compareKeys(utf8(""), utf8("a")) < 0);
        assertEquals(0, SlottedPage.compareKeys(utf8("abc"), utf8("abc")));
        assertTrue(SlottedPage.compareKeys(utf8("b"), utf8("abc")) > 0);
    }

    // 4：isLeaf は、ヘッダの種類で葉か内部かを見分ける
    @Test
    void isLeafReadsPageType() {
        assertTrue(SlottedPage.isLeaf(new LeafPage(64).getByteBuffer()));
        assertFalse(SlottedPage.isLeaf(new InternalPage(64, 5).getByteBuffer()));
    }

    // 5：セルの中の位置。64 バイトのページに "cat"（値 30）を入れると、セルは 55 から
    // キーの長さは 55、キーは 57〜59、値は 60
    @Test
    void cellOffsets() {
        LeafPage p = new LeafPage(64);
        assertTrue(p.insert(utf8("cat"), 30));

        assertEquals(55, p.getSlot(0));
        assertEquals(55, p.cellOffsetOf(0));
        assertEquals(3, p.getIthKeyLength(0));
        assertEquals(57, p.getKeyOffset(0));
        assertEquals(60, p.getCellValueOffset(0));
        assertEquals(30, p.getCellValue(0));
        assertEquals(30, p.getByteBuffer().getInt(60));
    }

    // 6：keyEquals は、i がキーの数以上なら false（まだ無いスロットを読まない）
    // 空のページの空きは 0 で埋まっている。読んでしまうと、長さ 0 のキーと「同じ」になる
    @Test
    void keyEqualsOutOfRangeIsFalse() {
        LeafPage p = new LeafPage(64);
        assertFalse(p.keyEquals(new byte[0], 0));

        assertTrue(p.insert(utf8("a"), 1));
        assertTrue(p.keyEquals(utf8("a"), 0));
        assertFalse(p.keyEquals(utf8("b"), 0));
        assertFalse(p.keyEquals(new byte[0], 1));
    }

    // 7：空きの計算。空なら pageSize − 14。1件入れるごとに 1件の大きさだけ減る
    @Test
    void freeSpace() {
        LeafPage p = new LeafPage(64);
        assertEquals(64, p.getCellStart());
        assertEquals(50, p.getFreeSpace());
        assertTrue(p.insert(utf8("cat"), 30));
        assertEquals(50 - 11, p.getFreeSpace());
        assertTrue(p.insert(utf8("a"), 10));
        assertEquals(50 - 11 - 9, p.getFreeSpace());
    }

    // 8：空きがちょうど1件分なら入り、1バイト足りなければ入らない（境目の比べ方 < と <= の取り違え）
    // 64 バイトのページ：空き 50。長さ 17 のキー（1件 25）を 1 件入れると空き 25
    @Test
    void insertAtExactBoundary() {
        LeafPage exact = new LeafPage(64);
        assertTrue(exact.insert(utf8("a".repeat(17)), 1));
        assertEquals(25, exact.getFreeSpace());
        assertTrue(exact.insert(utf8("b".repeat(17)), 2), "空き 25 に 25 は入る");
        assertEquals(0, exact.getFreeSpace());

        LeafPage oneShort = new LeafPage(64);
        assertTrue(oneShort.insert(utf8("a".repeat(17)), 1));
        // 長さ 18 のキーは 1件 26。空き 25 には入らない
        ByteBuffer before = ByteBuffer.wrap(oneShort.getByteBuffer().array().clone());
        assertFalse(oneShort.insert(utf8("b".repeat(18)), 2));
        assertEquals(before, oneShort.getByteBuffer(), "入らなかったとき、ページは1バイトも変わらない");
    }
}
