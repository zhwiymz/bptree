package v1;

import java.nio.ByteBuffer;

public class InternalPage {

    /**
     * 内部頁クラス
     * 位置: 0 4 8 12 16 20 24
     * +------+------+------+------+------+------+------+---
     * | 種類=2 | キー数 | 子0 | key0 | 子1 | key1 | 子2 | ...
     * +------+------+------+------+------+------+------+---
     * 子：ページ番号
     */

    ByteBuffer bb;
    private final int maxKeys;

    public InternalPage(int pageSize, int firstChildPageNum) {
        this(ByteBuffer.allocate(pageSize));
        // type
        bb.putInt(Const.TYPE_OFFSET, Const.TYPE_INTERNAL);
        bb.putInt(Const.FIRST_CHILD_OFSET, firstChildPageNum);

    }

    public InternalPage(ByteBuffer bb) {
        this.bb = bb;
        this.maxKeys = (bb.capacity() - Const.INTERNAL_HEADER_SIZE - 4) / Const.RECORD_SIZE;
    }

    // i番目のデータ(子|キー)の位置
    public int offsetOf(int i) {
        return Const.INTERNAL_HEADER_SIZE + i * Const.RECORD_SIZE;
    }

    // キーの設定
    public int getKey(int i) {
        return bb.getInt(offsetOf(i) + Const.KEY_VALUE_OFFSET);
    }

    public void setKey(int i, int key) {
        bb.putInt(offsetOf(i) + Const.KEY_VALUE_OFFSET, key);
    }

    // i 番目の子のページ番号
    public int getChildPageNum(int i) {
        return bb.getInt(offsetOf(i));
    }

    // i 番目の子のページ番号を書く
    public void setChildPageNum(int i, int childPageNum) {
        bb.putInt(offsetOf(i), childPageNum);
    }

    public int getKeyCount() {
        return bb.getInt(Const.KEY_COUNT_OFFSET);
    }

    public void setKeyCount(int i) {
        bb.putInt(Const.KEY_COUNT_OFFSET, i);
    }

    public ByteBuffer getByteBuffer() {
        return this.bb;
    }

    // keyを探すときに下りる子の、ページ番号を返す
    public int findChildPageNum(int key) {
        int c = 0;
        while (c < getKeyCount() && getKey(c) <= key) {
            c++;
        }
        return getChildPageNum(c);
    }

    public boolean insert(int key, int rightChildPageNum) {
        int n = getKeyCount();
        if (n == maxKeys) {
            return false;
        }
        int j = n;
        for (int i = n - 1; i >= 0 && key <= getKey(i); i--) {
            setKey(i + 1, getKey(i));
            setChildPageNum(i + 2, getChildPageNum(i + 1));
            j = i;
        }
        setKey(j, key);
        setChildPageNum(j + 1, rightChildPageNum);
        setKeyCount(n + 1);
        return true;

    }

}
