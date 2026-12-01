package v1;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

// 背骨5：LeafPage.lowerBound（key 以上になる最初の位置）
class LeafPageLowerBoundTest {

    // キー 3, 5, 8 の葉
    static LeafPage leaf358() {
        LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        leaf.insert(5, 50);
        leaf.insert(8, 80);
        leaf.insert(3, 30);
        return leaf;
    }

    // ちょうど一致：そのキーの位置
    // < と <= の取り違え（一致したキーを飛ばしてしまう）
    @Test
    void exactMatch() {
        LeafPage leaf = leaf358();
        assertEquals(0, leaf.lowerBound(3));
        assertEquals(1, leaf.lowerBound(5));
        assertEquals(2, leaf.lowerBound(8));
    }

    // 間に入る：次に大きいキーの位置
    // scan(a, b) で a がその葉に無いときの読み始め
    @Test
    void between() {
        LeafPage leaf = leaf358();
        assertEquals(1, leaf.lowerBound(4));
        assertEquals(2, leaf.lowerBound(6));
    }

    // 全部より小さい：0。全部より大きい：キーの数
    // 端での l・r の動き（範囲の外へはみ出す誤り）
    @Test
    void outsideRange() {
        LeafPage leaf = leaf358();
        assertEquals(0, leaf.lowerBound(1));
        assertEquals(3, leaf.lowerBound(9));
    }

    // 空の葉：0
    @Test
    void emptyLeaf() {
        LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        assertEquals(0, leaf.lowerBound(5));
    }

    // 満杯の葉で、全部の場所を確かめる。キーは 10, 20, …（間に隙間がある）
    // 件数が多いときにだけ出る、真ん中の取り方の誤り
    @Test
    void fullLeafEveryPosition() {
        LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
        int i = 0;
        while (leaf.insert((i + 1) * 10, i)) {
            i++;
        }
        int n = leaf.getKeyCount();
        for (int p = 0; p < n; p++) {
            int k = (p + 1) * 10;
            assertEquals(p, leaf.lowerBound(k), "一致 " + k);
            assertEquals(p, leaf.lowerBound(k - 5), "手前 " + (k - 5));
        }
        assertEquals(n, leaf.lowerBound(n * 10 + 5), "全部より大きい");
    }
}
