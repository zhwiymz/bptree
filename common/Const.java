package common;

/**
 * 
 * Const
 * 命名規則ルール
 * ①定数の置き場所を接頭辞とする
 * 例 HEADER_, SLOT_
 * ②種別を接尾辞とする
 * 例 _OFFSET, _SIZE
 */
public final class Const {
    private Const() {
    }

    /* header */
    public static final int HEADER_TYPE_OFFSET = 0;
    public static final int HEADER_KEY_COUNT_OFFSET = 4;
    public static final int HEADER_NEXT_LEAF_OFFSET = 8;
    public static final int HEADER_FIRST_CHILD_OFFSET = 8;
    public static final int HEADER_CELL_START_OFFSET = 12;
    public static final int HEADER_SIZE = 14;

    /* type */
    public static final int PAGE_LEAF_TYPE = 1;
    public static final int PAGE_INTERNAL_TYPE = 2;

    /* slot */
    public static final int SLOT_SIZE = 2;

    /* cell */
    public static final int CELL_KEY_LENGTH_SIZE = 2;
    public static final int CELL_VALUE_SIZE = 4;

    /* ledger */
    public static final int LEDGER_PAGENUM = 0;
    public static final int LEDGER_ROOT_OFFSET = 0;
    public static final int LEDGER_KEY_TYPE_OFFSET = 4;

    /* page number */
    public static final int NOPAGE_PAGENUM = -1;

    /* key codec */
    public static final int KEY_INT_TYPE = 1;
    public static final int KEY_STRING_TYPE = 2;
}
