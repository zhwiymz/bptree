import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import common.Const;
import key.KeyCodec;
import page.InternalPage;
import page.LeafPage;
import page.Pager;
import page.SlottedPage;

public class BPTree<K> {

    public record Entry<K>(K key, int value) {
    }

    private final Pager pager;
    private final KeyCodec<K> codec;
    private final int maxKeyLength;
    private int rootPageNum;

    public BPTree(Pager pager, KeyCodec<K> codec) throws IOException {
        this.pager = pager;
        this.codec = codec;
        this.maxKeyLength = SlottedPage.maxKeyLength(pager.getPageSize());

        if (pager.pageCount() == 0) {
            writeLedger(1);
            // root page作成
            int rootNum = pager.allocatePageNum();
            LeafPage rootLeaf = new LeafPage(pager.getPageSize());
            pager.write(rootNum, rootLeaf.getByteBuffer());
        } else {
            ByteBuffer ledger = pager.read(Const.LEDGER_PAGENUM);
            // TODO:keyTypeに関する例外処理
            // キーの型(コード)を取得
            // int keyType = ledger.getInt(Const.LEDGER_KEY_TYPE_OFFSET);
            rootPageNum = ledger.getInt(Const.LEDGER_ROOT_OFFSET);
        }
    }

    public int getRootPageNum() {
        return rootPageNum;
    }

    public int getMaxKeyLength() {
        return maxKeyLength;
    }

    private void writeLedger(int newRootPageNum) throws IOException {
        rootPageNum = newRootPageNum;
        ByteBuffer bb = ByteBuffer.allocate(pager.getPageSize());
        bb.putInt(Const.LEDGER_ROOT_OFFSET, rootPageNum);
        bb.putInt(Const.LEDGER_KEY_TYPE_OFFSET, codec.keyType());
        pager.write(Const.LEDGER_PAGENUM, bb);
    }

    // キーに対応する値を探す。
    public Integer search(K key) throws IOException {

        byte[] k = codec.encode(key);
        // root page
        ByteBuffer bb = pager.read(rootPageNum);

        while (!SlottedPage.isLeaf(bb)) {
            InternalPage internal = new InternalPage(bb);
            int childPageNum = internal.findChildPageNum(k);
            bb = pager.read(childPageNum);
        }

        LeafPage leaf = new LeafPage(bb);

        return leaf.search(k);

    }

    public void insert(K key, int value) throws IOException {

        byte[] k = codec.encode(key);
        if (k.length > maxKeyLength) {
            throw new IllegalArgumentException("キーが長すぎる：" + k.length);
        }
        // 根から葉まで
        // 下りている途中は「今いるページ」、抜けたあとは「入れる葉」のページ番号
        int currentPageNum = rootPageNum;
        // パンくずリスト
        List<Integer> path = new ArrayList<>();
        ByteBuffer bb = pager.read(currentPageNum);
        while (!SlottedPage.isLeaf(bb)) {
            path.add(currentPageNum);
            currentPageNum = new InternalPage(bb).findChildPageNum(k);
            bb = pager.read(currentPageNum);
        }
        int leafPageNum = currentPageNum;
        LeafPage leaf = new LeafPage(bb);
        if (leaf.insert(k, value)) {
            pager.write(leafPageNum, bb);
            return;
        }

        splitLeaf(leafPageNum, leaf, path, k, value);
    }

    private void splitLeaf(int leftPageNum, LeafPage full, List<Integer> path, byte[] key, int value)
            throws IOException {
        // 葉の全件と新しいキーを、小さい順に配列へ並べる
        int n = full.getKeyCount();
        List<byte[]> keys = new ArrayList<>(n + 1);
        List<Integer> values = new ArrayList<>(n + 1);
        for (int i = 0; i < n; i++) {
            keys.add(full.getKey(i));
            values.add(full.getValue(i));
        }
        int lb = full.lowerBound(key);
        keys.add(lb, key);
        values.add(lb, value);

        int cap = pager.getPageSize() - Const.HEADER_SIZE;

        // 左の葉に残す数
        int leftCount = chooseLeafSplit(keys, cap);

        // 右の葉のページ作成
        int rightPageNum = pager.allocatePageNum();
        LeafPage left = new LeafPage(pager.getPageSize());
        LeafPage right = new LeafPage(pager.getPageSize());

        left.setNextLeafPageNum(rightPageNum);
        right.setNextLeafPageNum(full.getNextLeafPageNum());

        for (int i = 0; i < keys.size(); i++) {
            LeafPage to = (i < leftCount) ? left : right;
            if (!to.insert(keys.get(i), values.get(i))) {
                throw new IllegalStateException();
            }
        }

        // 左は元の番号に右は末尾に
        pager.write(leftPageNum, left.getByteBuffer());
        pager.write(rightPageNum, right.getByteBuffer());

        // セパレータは右の葉の先頭のキー
        byte[] separator = right.getKey(0);

        // 親に入れる
        insertIntoParent(path, leftPageNum, separator, rightPageNum);

    }

    /**
     * 
     * @param path         降りてきた道
     * @param leftPageNum  分割したページの左ページ番号
     * @param separator    親に追加するキー
     * @param rightPageNum 分割したページの右のページ番号
     */
    public void insertIntoParent(List<Integer> path, int leftPageNum, byte[] separator, int rightPageNum)
            throws IOException {

        // 親に入れる
        if (path.isEmpty()) {
            // 葉が根だった：新しい根を作り、台帳を書き直す
            InternalPage newRoot = new InternalPage(pager.getPageSize(), leftPageNum);
            newRoot.insert(separator, rightPageNum);
            int newRootPageNum = pager.allocatePageNum();
            pager.write(newRootPageNum, newRoot.getByteBuffer());
            writeLedger(newRootPageNum);
        } else {
            int parentPageNum = path.remove(path.size() - 1);
            InternalPage parent = new InternalPage(pager.read(parentPageNum));
            if (parent.insert(separator, rightPageNum)) {
                pager.write(parentPageNum, parent.getByteBuffer());
                return;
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
    public void splitInternal(List<Integer> path, int splitPageNum, InternalPage full, byte[] separator,
            int rightChildPageNum) throws IOException {

        // 子の全件と新しいキーを、小さい順に配列へ並べる
        int n = full.getKeyCount();
        List<byte[]> keys = new ArrayList<>(n + 1);
        List<Integer> children = new ArrayList<>(n + 2);
        for (int i = 0; i < n; i++) {
            keys.add(full.getKey(i));
        }
        for (int i = 0; i <= n; i++) {
            children.add(full.getChildPageNum(i));
        }

        int j = full.lowerBound(separator);
        keys.add(j, separator);
        children.add(j + 1, rightChildPageNum);

        // centre
        int m = choosePromoted(keys);
        InternalPage left = new InternalPage(pager.getPageSize(), children.get(0));
        for (int i = 0; i < m; ++i) {
            left.insert(keys.get(i), children.get(i + 1));
        }
        InternalPage right = new InternalPage(pager.getPageSize(), children.get(m + 1));
        for (int i = m + 1; i < n + 1; ++i) {
            right.insert(keys.get(i), children.get(i + 1));
        }
        pager.write(splitPageNum, left.getByteBuffer());
        int rightPageNum = pager.allocatePageNum();
        pager.write(rightPageNum, right.getByteBuffer());

        insertIntoParent(path, splitPageNum, keys.get(m), rightPageNum);

    }

    /**
     * 区間[from,to]の探索
     * 
     * @param from
     * @param to
     * @return
     * @throws IOException
     */
    public List<Entry<K>> scan(K from, K to) throws IOException {
        List<Entry<K>> res = new ArrayList<>();
        byte[] f = codec.encode(from);
        byte[] t = codec.encode(to);

        ByteBuffer bb = pager.read(rootPageNum);
        while (!SlottedPage.isLeaf(bb)) {
            InternalPage internal = new InternalPage(bb);
            int childPageNum = internal.findChildPageNum(f);
            bb = pager.read(childPageNum);
        }
        LeafPage leaf = new LeafPage(bb);

        int i = leaf.lowerBound(f);

        while (true) {
            while (i < leaf.getKeyCount()) {
                byte[] k = leaf.getKey(i);
                if (SlottedPage.compareKeys(t, k) < 0) {
                    return res;
                }
                res.add(new Entry<>(codec.decode(k), leaf.getValue(i)));
                i++;
            }
            // 次の葉を探索
            int nextLeafPageNum = leaf.getNextLeafPageNum();
            if (nextLeafPageNum == Const.NOPAGE_PAGENUM) {
                // 右端
                return res;
            }

            leaf = new LeafPage(pager.read(nextLeafPageNum));
            i = 0;

        }

    }

    /**
     * 左右に分割したときに、両方が1ページに入る分割方法を与える
     * 1. left <= capacity
     * 2. right = total - left <= capacity
     * 3. left.size > 0
     * 4. right.size > 0
     * さらに、
     * 分割した時に空いたスペースが最大になる方法：
     * min(C - Left, C - Right)が最大
     * 同じことだが
     * max(Left,Right)が最小
     * となるように分割する。
     * 
     */
    static int chooseLeafSplit(List<byte[]> keys, int capacity) {

        // キーの大きさを格納
        int[] sizes = new int[keys.size()];
        int total = 0;

        for (int i = 0; i < sizes.length; i++) {
            sizes[i] = SlottedPage.entrySizeOf(keys.get(i).length);
            total += sizes[i];
        }

        int k = 0;
        int leftsum = 0;
        while (2 * leftsum < total) {
            leftsum += sizes[k];
            k++;
        }
        int lleftsum = leftsum - sizes[k - 1];

        boolean clause_1 = k < sizes.length && leftsum <= capacity && total - leftsum <= capacity;
        boolean clause_2 = k - 1 >= 1 && lleftsum <= capacity && total - lleftsum <= capacity;

        if (clause_1 && clause_2) {
            int m1 = Math.max(leftsum, total - leftsum);
            int m2 = Math.max(lleftsum, total - lleftsum);
            if (m1 <= m2) {
                return k;
            }

            return k - 1;
        }
        if (clause_1) {
            return k;
        }
        if (clause_2) {
            return k - 1;
        }
        throw new IllegalStateException("どこで切っても左右のどちらかが入らない");
    }

    // 親に上げるキーを選ぶ
    static int choosePromoted(List<byte[]> keys) {

        // キーの大きさを格納
        int[] sizes = new int[keys.size()];
        int total = 0;

        for (int i = 0; i < sizes.length; i++) {
            sizes[i] = SlottedPage.entrySizeOf(keys.get(i).length);
            total += sizes[i];
        }

        int left = 0;
        for (int m = 0; m < sizes.length; m++) {
            left += sizes[m];
            if (2 * left >= total) {
                return m;
            }
        }
        throw new IllegalStateException("レコードが無い");
    }

}
