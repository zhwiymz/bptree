// import static org.junit.jupiter.api.Assertions.*;

// import java.nio.charset.StandardCharsets;

// import org.junit.jupiter.api.Test;

// // LeafPage.lowerBound（q <= v となる最小の v の位置）。キーは byte[]
// class LeafPageLowerBoundTest {

// static byte[] key(String s) {
// return s.getBytes(StandardCharsets.UTF_8);
// }

// // キー "c", "e", "h" の葉
// static LeafPage leafCEH() {
// LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
// leaf.insert(key("e"), 50);
// leaf.insert(key("h"), 80);
// leaf.insert(key("c"), 30);
// return leaf;
// }

// // ちょうど一致：そのキーの位置
// // < と <= の取り違え（一致したキーを飛ばしてしまう）
// @Test
// void exactMatch() {
// LeafPage leaf = leafCEH();
// assertEquals(0, leaf.lowerBound(key("c")));
// assertEquals(1, leaf.lowerBound(key("e")));
// assertEquals(2, leaf.lowerBound(key("h")));
// }

// // 間に入る：次に大きいキーの位置
// // scan(from, to) で from がその葉に無いときの読み始め
// // @Test
// // void between() {
// // LeafPage leaf = leafCEH();
// // assertEquals(1, leaf.lowerBound(key("d")));
// // assertEquals(2, leaf.lowerBound(key("f")));
// // }

// // 全部より小さい：0。全部より大きい：キーの数
// // 端での l・r の動き（範囲の外へはみ出す誤り）
// // @Test
// // void outsideRange() {
// // LeafPage leaf = leafCEH();
// // assertEquals(0, leaf.lowerBound(key("a")));
// // assertEquals(0, leaf.lowerBound(key("")));
// // assertEquals(3, leaf.lowerBound(key("z")));
// // }

// // 空の葉：0
// @Test
// void emptyLeaf() {
// LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
// assertEquals(0, leaf.lowerBound(key("e")));
// }

// 長さの違うキー。キーは "ab", "abc", "abd"
// // 先頭部分が同じとき、短いほうが前になるか（"abb" は "ab" より後ろ、"abc" より前）
// @Test
// void prefixKeys() {
// LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
// leaf.insert(key("abd"), 3);
// leaf.insert(key("ab"), 1);
// leaf.insert(key("abc"), 2);

// assertEquals(0, leaf.lowerBound(key("a")));
// assertEquals(0, leaf.lowerBound(key("ab")));
// assertEquals(1, leaf.lowerBound(key("abb")));
// assertEquals(1, leaf.lowerBound(key("abc")));
// assertEquals(2, leaf.lowerBound(key("abcd")));
// assertEquals(3, leaf.lowerBound(key("abe")));
// }

// // 満杯の葉で、全部の場所を確かめる。キーは "k0000010", "k0000020", …（間に隙間がある）
// // 件数が多いときにだけ出る、真ん中の取り方の誤り
// @Test
// void fullLeafEveryPosition() {
// LeafPage leaf = new LeafPage(Pager.DEFAULT_PAGE_SIZE);
// int i = 0;
// while (leaf.insert(key(String.format("k%07d", (i + 1) * 10)), i)) {
// i++;
// }
// int n = leaf.getKeyCount();
// assertTrue(n > 0);
// for (int p = 0; p < n; p++) {
// int k = (p + 1) * 10;
// assertEquals(p, leaf.lowerBound(key(String.format("k%07d", k))), "一致 " + k);
// assertEquals(p, leaf.lowerBound(key(String.format("k%07d", k - 5))), "手前 " +
// (k - 5));
// }
// assertEquals(n, leaf.lowerBound(key(String.format("k%07d", n * 10 + 5))),
// "全部より大きい");
// }
// }
