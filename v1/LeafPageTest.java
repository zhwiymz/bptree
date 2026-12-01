package v1;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LeafPageTest {

    // 4096 バイトのページに入る件数。紙の計算：(4096 - 12) / 8 = 510
    static final int FULL = 510;

    LeafPage page;
    int acceptedInsert;

    // Each test starts from a page filled with keys 1..FULL (exactly full),
    // inserted
    // in shuffled order.
    @BeforeEach
    void fillPage() {
        page = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        List<Integer> cases = new ArrayList<>();
        for (int i = 1; i <= FULL; ++i) {
            cases.add(i);
        }
        int seed = 10;
        Collections.shuffle(cases, new Random(seed));
        acceptedInsert = 0;
        for (int number : cases) {
            if (page.insert(number, number * 10)) {
                acceptedInsert++;
            }
        }
    }

    @Test
    void allKeysAreInsertedUntilFull() {
        assertEquals(FULL, acceptedInsert);
    }

    @Test
    void searchFindsEveryInsertedKey() {
        for (int q = 1; q <= FULL; ++q) {
            assertEquals(q * 10, page.search(q), "key " + q);
        }
    }

    @Test
    void searchReturnsNullJustOutsideRange() {
        assertNull(page.search(0));
        assertNull(page.search(FULL + 1));
    }

    @Test
    void insertFailsWhenFull() {
        assertFalse(page.insert(FULL + 1, (FULL + 1) * 10));
        for (int q = 1; q <= FULL; ++q) {
            assertEquals(q * 10, page.search(q), "key " + q);
        }
        assertEquals(FULL, page.getKeyCount());
    }

    @Test
    void overwriteSucceedsWhenFull() {
        assertTrue(page.insert(100, 999));
        assertEquals(999, page.search(100));
        assertEquals(FULL, page.getKeyCount());
    }

    @Test
    void searchOnEmptyPageReturnsNull() {
        LeafPage empty = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        assertNull(empty.search(1));
    }

    @Test
    void keyIsSorted() {
        for (int i = 0; i < page.getKeyCount() - 1; i++) {
            assertTrue(page.getKey(i) < page.getKey(i + 1));
        }
    }

    // 新しいページのヘッダ：種類＝葉(1)、キーの数＝0、次の葉＝無し(-1)
    // 初期値の書き忘れ（全部 0 のまま）と、位置の取り違えを見つける
    @Test
    void newPageHasLeafHeader() {
        LeafPage empty = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        assertEquals(1, empty.getByteBuffer().getInt(0));
        assertEquals(0, empty.getKeyCount());
        assertEquals(0, empty.getByteBuffer().getInt(4));
        assertEquals(-1, empty.getByteBuffer().getInt(8));
    }

    // 1件目は、ヘッダ 12 バイトの直後（位置 12）に書かれる
    // offsetOf がまだ古いヘッダの大きさ（4）を使っている誤りを見つける
    @Test
    void firstRecordStartsAfterHeader() {
        LeafPage one = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        one.insert(7, 70);
        assertEquals(7, one.getByteBuffer().getInt(12));
        assertEquals(70, one.getByteBuffer().getInt(16));
        assertEquals(-1, one.getByteBuffer().getInt(8));
    }
}
