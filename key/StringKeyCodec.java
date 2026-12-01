package key;

import java.nio.charset.StandardCharsets;

import common.Const;

/**
 * String のキー → UTF-8 のバイト列
 *
 * UTF-8 のバイトの辞書順は、文字コード（コードポイント）の順と同じ。
 * String.compareTo（UTF-16 の単位の順）とは、絵文字などで順が違うことがある（doc/slotted-page.md の5章）
 * ふだんの辞書に近い順（照合順序）は扱わない
 */
final class StringKeyCodec implements KeyCodec<String> {

    @Override
    public int keyType() {
        return Const.KEY_STRING_TYPE;
    }

    @Override
    public byte[] encode(String key) {
        return key.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String decode(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
