#!/bin/sh
# Build Seda for Windows x64 from Linux.
# Needs: rustup target x86_64-pc-windows-gnu, zig on PATH, cargo-zigbuild, llvm-rc (for seda.res)
set -e
cd "$(dirname "$0")"
export RUSTUP_HOME="${RUSTUP_HOME:-$HOME/workspace/tinyasr-app/toolchain/rustup}"
export CARGO_HOME="${CARGO_HOME:-$HOME/workspace/tinyasr-app/toolchain/cargo}"
export PATH="$HOME/workspace/tinyasr-app/toolchain/pylibs/bin:$HOME/workspace/tinyasr-app/toolchain/zig:$CARGO_HOME/bin:$PATH"
[ -f seda.res ] || /usr/lib/llvm-23/bin/llvm-rc /fo seda.res seda.rc
cargo zigbuild --release --target x86_64-pc-windows-gnu -j 2
mkdir -p ../windows/Seda/models
cp target/x86_64-pc-windows-gnu/release/seda.exe ../windows/Seda/Seda.exe
cp ../app/src/main/assets/models/*.gz ../windows/Seda/models/
cd ../windows && rm -f Seda-Windows.zip && python3 -c "
import zipfile,os
z=zipfile.ZipFile('Seda-Windows.zip','w',zipfile.ZIP_DEFLATED)
for root,_,files in os.walk('Seda'):
    for f in files:
        p=os.path.join(root,f); z.write(p,p)
z.close()"
echo "OK: ../windows/Seda-Windows.zip"
