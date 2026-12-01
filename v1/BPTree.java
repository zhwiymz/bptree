package v1;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * ページとノードは同じ区別なく使う
 * BPTree
 */
public class BPTree {

    private final Pager pager;
    private int rootPageNum;

    public BPTree(Pager pager) throws IOException {
        this.pager = pager;
        if (pager.pageCount() == 0) {
            /** 台帳作成 */
            // 台帳に記載するroot pageの場所
            writeLedger(1);
            /* root page作成 */
            LeafPage rootLeaf = new LeafPage(pager.getPageSize());
            pager.write(pager.allocatePageNum(), rootLeaf.getByteBuffer());
        } else {
            rootPageNum = pager.read(Const.LEDGER_PAGE).getInt(Const.ROOT_OFFSET);
        }
    }

    public record Entry(int key, int value) {

    }

    private void writeLedger(int newRootPageNum) throws IOException {
        rootPageNum = newRootPageNum;
        ByteBuffer bb = ByteBuffer.allocate(pager.getPageSize());
        bb.putInt(Const.ROOT_OFFSET, rootPageNum);
        pager.write(Const.LEDGER_PAGE, bb);
    }

    public int getRootPageNum() {
        return rootPageNum;
    }

    // キーに対応する値を探す。
    public Integer search(int key) throws IOException {
        // root page
        ByteBuffer bb = pager.read(rootPageNum);
        while (bb.getInt(Const.TYPE_OFFSET) == Const.TYPE_INTERNAL) {
            InternalPage internal = new InternalPage(bb);
            int childPageNum = internal.findChildPageNum(key);
            bb = pager.read(childPageNum);
        }
        LeafPage leaf = new LeafPage(bb);
        return leaf.search(key);

    }

    public void insert(int key, int value) throws IOException {
        // 根から葉まで
        // 下りている途中は「今いるページ」、抜けたあとは「入れる葉」のページ番号
        int currentPageNum = rootPageNum;
        // パンくずリスト
        List<Integer> path = new ArrayList<>();
        ByteBuffer bb = pager.read(currentPageNum);
        while (bb.getInt(Const.TYPE_OFFSET) == Const.TYPE_INTERNAL) {
            path.add(currentPageNum);
            currentPageNum = new InternalPage(bb).findChildPageNum(key);
            bb = pager.read(currentPageNum);
        }
        int leafPageNum = currentPageNum;
        LeafPage leaf = new LeafPage(bb);
        if (leaf.insert(key, value)) {
            pager.write(leafPageNum, bb);
            return;
        }

        splitLeaf(leafPageNum, leaf, path, key, value);
    }

    private void splitLeaf(int leftPageNum, LeafPage full, List<Integer> path, int key, int value)
            throws IOException {
        // 葉の全件と新しいキーを、小さい順に配列へ並べる
        int n = full.getKeyCount();
        int[] keys = new int[n + 1];
        int[] values = new int[n + 1];
        for (int i = 0; i < n; i++) {
            keys[i] = full.getKey(i);
            values[i] = full.getValue(i);
        }
        // 右シフト
        int j = n;
        while (j > 0 && key < keys[j - 1]) {
            keys[j] = keys[j - 1];
            values[j] = values[j - 1];
            j--;
        }
        keys[j] = key;
        values[j] = value;

        // 前半を左、後半を右の葉に入れる
        int total = n + 1;
        int leftCount = (total + 1) / 2; // e.g.,0,1,2,3,4 ←2.5 : j=3
        LeafPage left = new LeafPage(pager.getPageSize());
        LeafPage right = new LeafPage(pager.getPageSize());
        int rightPageNum = pager.allocatePageNum();
        left.setNextLeafPageNum(rightPageNum);
        right.setNextLeafPageNum(full.getNextLeafPageNum());

        for (int i = 0; i < leftCount; i++) {
            left.insert(keys[i], values[i]);
        }
        for (int i = leftCount; i < total; i++) {
            right.insert(keys[i], values[i]);
        }

        // 左は元の番号に右は末尾に
        pager.write(leftPageNum, left.getByteBuffer());
        pager.write(rightPageNum, right.getByteBuffer());

        // セパレータは右の葉の先頭のキー
        int separator = right.getKey(0);

        // 親に入れる
        insertIntoParent(path, leftPageNum, separator, rightPageNum);
        // if (path.isEmpty()) {
        // // 葉が根だった：新しい根を作り、台帳を書き直す
        // InternalPage newRoot = new InternalPage(pager.getPageSize(), leftPageNum);
        // newRoot.insert(separator, rightPageNum);
        // int newRootPageNum = pager.pageCount();
        // pager.write(newRootPageNum, newRoot.getByteBuffer());
        // rootPageNum = newRootPageNum;
        // writeLedger();
        // } else {
        // int parentPageNum = path.get(path.size() - 1);
        // InternalPage parent = new InternalPage(pager.read(parentPageNum));
        // if (!parent.insert(separator, rightPageNum)) {
        // throw new IllegalStateException("根が満杯");
        // }
        // pager.write(parentPageNum, parent.getByteBuffer());
        // }
    }

    /**
     * 
     * @param path         降りてきた道
     * @param leftPageNum  分割したページの左ページ番号
     * @param separator    親に追加するキー
     * @param rightPageNum 分割したページの右のページ番号
     */
    public void insertIntoParent(List<Integer> path, int leftPageNum, int separator, int rightPageNum)
            throws IOException {

        // 親に入れる
        if (path.isEmpty()) {
            // 葉が根だった：新しい根を作り、台帳を書き直す
            InternalPage newRoot = new InternalPage(pager.getPageSize(), leftPageNum);
            newRoot.insert(separator, rightPageNum);
            // pager.pageCount()って定数だよね？いいのか？
            int newRootPageNum = pager.allocatePageNum();
            pager.write(newRootPageNum, newRoot.getByteBuffer());
            writeLedger(newRootPageNum);
        } else {
            int parentPageNum = path.remove(path.size() - 1);
            InternalPage parent = new InternalPage(pager.read(parentPageNum));
            if (parent.insert(separator, rightPageNum)) {
                pager.write(parentPageNum, parent.getByteBuffer());
            } else {
                splitInternal(path, parentPageNum, parent, separator, rightPageNum);
            }
        }

    }

    /**
     * 
     * @param path
     * @param splitPageNum
     * @param full
     * @param key
     * @param rightChildPageNum
     */
    public void splitInternal(List<Integer> path, int splitPageNum, InternalPage full, int separator,
            int rightChildPageNum) throws IOException {

        // 子の全件と新しいキーを、小さい順に配列へ並べる
        int n = full.getKeyCount();
        int[] keys = new int[n + 1];
        int[] children = new int[n + 2];
        for (int i = 0; i < n; i++) {
            keys[i] = full.getKey(i);
        }
        for (int i = 0; i <= n; i++) {
            children[i] = full.getChildPageNum(i);
        }
        int j = n;
        while (j > 0 && separator < keys[j - 1]) {
            keys[j] = keys[j - 1];
            children[j + 1] = children[j];
            j--;
        }
        keys[j] = separator;
        children[j + 1] = rightChildPageNum;

        // centre
        int m = (n + 1) / 2;
        InternalPage left = new InternalPage(pager.getPageSize(), children[0]);
        for (int i = 0; i < m; ++i) {
            left.insert(keys[i], children[i + 1]);
        }
        InternalPage right = new InternalPage(pager.getPageSize(), children[m + 1]);
        for (int i = m + 1; i < n + 1; ++i) {
            right.insert(keys[i], children[i + 1]);
        }
        pager.write(splitPageNum, left.getByteBuffer());
        int rightPageNum = pager.allocatePageNum();
        pager.write(rightPageNum, right.getByteBuffer());

        insertIntoParent(path, splitPageNum, keys[m], rightPageNum);

    }

    /**
     * 区間[from,to]の探索
     * 
     * @param from
     * @param to
     * @return
     * @throws IOException
     */
    public List<Entry> scan(int from, int to) throws IOException {
        List<Entry> res = new ArrayList<>();

        ByteBuffer bb = pager.read(rootPageNum);
        while (bb.getInt(Const.TYPE_OFFSET) == Const.TYPE_INTERNAL) {
            InternalPage internal = new InternalPage(bb);
            int childPageNum = internal.findChildPageNum(from);
            bb = pager.read(childPageNum);
        }
        LeafPage leaf = new LeafPage(bb);

        int i = leaf.lowerBound(from);

        while (true) {
            while (i < leaf.getKeyCount()) {
                int k = leaf.getKey(i);
                if (to < k) {
                    return res;
                }
                res.add(new Entry(k, leaf.getValue(i)));
                i++;
            }
            // 次の葉を探索
            int nextLeafPageNum = leaf.getNextLeafPageNum();
            if (nextLeafPageNum == Const.NO_PAGE) {
                return res;
            }

            leaf = new LeafPage(pager.read(nextLeafPageNum));
            i = 0;

        }

    }

}
