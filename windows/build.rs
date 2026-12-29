fn main() {
    println!("cargo:rustc-link-lib=dylib=winmm");
    let res = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("seda.res");
    if res.exists() {
        println!("cargo:rustc-link-arg={}", res.display());
    }
    println!("cargo:rerun-if-changed=seda.res");
}
