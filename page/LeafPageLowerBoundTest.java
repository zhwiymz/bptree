package page;

import static org.junit.jupiter.api.Assertions.*;
import static testutil.TestKeys.padded;
import static testutil.TestKeys.utf8;

import org.junit.jupiter.api.Test;

// SlottedPage.lowerBound（q <= v となる最小の v の位置。全部 q より小さければキーの数）
class LeafPageLowerBoundTest {

    // キー "c", "e", "h" の葉
    static LeafPage leafCEH() {
        LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        assertTrue(leaf.insert(utf8("e"), 50));
        assertTrue(leaf.insert(utf8("h"), 80));
        assertTrue(leaf.insert(utf8("c"), 30));
        return leaf;
    }

    // 1：同じキーがあれば、その位置
    @Test
    void exactMatch() {
        LeafPage leaf = leafCEH();
        assertEquals(0, leaf.lowerBound(utf8("c")));
        assertEquals(1, leaf.lowerBound(utf8("e")));
        assertEquals(2, leaf.lowerBound(utf8("h")));
    }

    // 2：キーとキーの間なら、右隣の位置
    @Test
    void between() {
        LeafPage leaf = leafCEH();
        assertEquals(1, leaf.lowerBound(utf8("d")));
        assertEquals(2, leaf.lowerBound(utf8("f")));
    }

    // 3：全部より小さければ 0、全部より大きければキーの数
    @Test
    void outsideRange() {
        LeafPage leaf = leafCEH();
        assertEquals(0, leaf.lowerBound(utf8("")));
        assertEquals(0, leaf.lowerBound(utf8("a")));
        assertEquals(3, leaf.lowerBound(utf8("z")));
    }

    // 4：空の葉なら 0
    @Test
    void emptyLeaf() {
        assertEquals(0, new LeafPage(Pager.DEFAULT_PAGE_SIZE).lowerBound(utf8("e")));
    }

    // 5：先頭部分が同じキー。キーは "ab" < "abc" < "abd"
    // "a" < "ab"、"ab" < "abb" < "abc"、"abc" < "abcd" < "abd"、"abd" < "abe"
    @Test
    void prefixKeys() {
        LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        assertTrue(leaf.insert(utf8("abd"), 3));
        assertTrue(leaf.insert(utf8("ab"), 1));
        assertTrue(leaf.insert(utf8("abc"), 2));
        assertEquals(0, leaf.lowerBound(utf8("a")));
        assertEquals(0, leaf.lowerBound(utf8("ab")));
        assertEquals(1, leaf.lowerBound(utf8("abb")));
        assertEquals(1, leaf.lowerBound(utf8("abc")));
        assertEquals(2, leaf.lowerBound(utf8("abcd")));
        assertEquals(3, leaf.lowerBound(utf8("abe")));
    }

    // 6：満杯の葉で、全部の場所を確かめる。キーは "k0000010", "k0000020", …（二分探索の端の誤り）
    @Test
    void fullLeafEveryPosition() {
        LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        int i = 0;
        while (leaf.insert(utf8(padded((i + 1) * 10)), i)) {
            i++;
        }
        int n = leaf.getKeyCount();
        assertTrue(n > 0);
        for (int p = 0; p < n; p++) {
            int k = (p + 1) * 10;
            assertEquals(p, leaf.lowerBound(utf8(padded(k))), "一致 " + k);
            assertEquals(p, leaf.lowerBound(utf8(padded(k - 5))), "手前 " + (k - 5));
        }
        assertEquals(n, leaf.lowerBound(utf8(padded(n * 10 + 5))), "全部より大きい");
    }
}
