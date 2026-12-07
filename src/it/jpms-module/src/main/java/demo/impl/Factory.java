package demo.impl;

public final class Factory {
    private Factory() {
    }

    public static demo.api.Codec provider() {
        return new Gzip();
    }
}
