package page;

import java.nio.ByteBuffer;

import common.Const;

public class InternalPage extends SlottedPage {
    /**
     * 内部ページ。キー(セパレータ) K0 … Kn−1、子 C0 … Cn
     * - ヘッダの位置8にC0を配置
     * - i件目のセルはKiと、その右の子Ci+1
     *
     */
    // 空の内部ページを作る。子は firstChildPageNum の1つだけ
    public InternalPage(int pageSize, int firstChildPageNum) {
        super(pageSize, Const.PAGE_INTERNAL_TYPE);
        bb.putInt(Const.HEADER_FIRST_CHILD_OFFSET, firstChildPageNum);
    }

    // ファイルから読み込んだ内部頁を使用する場合
    public InternalPage(ByteBuffer bb) {
        super(bb);
    }

    public int getChildPageNum(int i) {
        if (i == 0) {
            return bb.getInt(Const.HEADER_FIRST_CHILD_OFFSET);
        }
        return getCellValue(i - 1);
    }

    /**
     * keyを探すときに下りる子のページ番号
     * 
     * @param key
     * @return 「key 以下のセパレータの数」番目の子
     */
    public int findChildPageNum(byte[] key) {
        int i = lowerBound(key);
        if (keyEquals(key, i)) {
            i++;
        }
        return getChildPageNum(i);
    }

    /**
     * セパレータ追加
     * 
     * @param key
     * @param rightChildPageNum
     * @return 空きが足りなければ false
     */
    public boolean insert(byte[] key, int rightChildPageNum) {
        return insertCellAt(lowerBound(key), key, rightChildPageNum);
    }

}
