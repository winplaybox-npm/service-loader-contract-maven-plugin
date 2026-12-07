package demo;

public class Gzip implements Codec {
    static {
        if (true) {
            throw new IllegalStateException("must not be initialized");
        }
    }

    @Override
    public String name() {
        return "gzip";
    }
}
