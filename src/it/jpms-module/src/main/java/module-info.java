module demo.jpms {
    exports demo.api;
    uses demo.api.Codec;
    provides demo.api.Codec with demo.impl.Gzip, demo.impl.Factory;
}
