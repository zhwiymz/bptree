package key;

import java.nio.ByteBuffer;

import common.Const;

/**
 * int のキー → 4 バイト（大きい桁が先、符号のビットを反転）
 *
 * そのまま 4 バイトにすると、負の数の先頭のバイトは 0x80 以上なので、正の数より後ろに並ぶ
 * 符号のビットを反転すると、MIN_VALUE が 00 00 00 00、−1 が 7F FF FF FF、0 が 80 00 00 00、
 * MAX_VALUE が FF FF FF FF になり、符号なしのバイトの順が int の大小の順と一致する
 */
final class IntKeyCodec implements KeyCodec<Integer> {
    private static final int SIGN_BIT = 0x80000000;

    @Override
    public int keyType() {
        return Const.KEY_INT_TYPE;
    }

    @Override
    public byte[] encode(Integer key) {
        // ByteBuffer は大きい桁が先（ビッグエンディアン）で書く
        return ByteBuffer.allocate(4).putInt(key ^ SIGN_BIT).array();
    }

    @Override
    public Integer decode(byte[] bytes) {
        return ByteBuffer.wrap(bytes).getInt() ^ SIGN_BIT;
    }
}
