package key;

public interface KeyCodec<K> {

    int keyType();

    byte[] encode(K key);

    K decode(byte[] bytes);

    KeyCodec<Integer> INT = new IntKeyCodec();
    KeyCodec<String> STRING = new StringKeyCodec();
}
