# Third-party notices

sbuff bundles or uses these third-party components:

- **PRoot** (`app/src/main/jniLibs/arm64-v8a/libproot.so` and `libproot-loader.so`):
  GPL-2.0-or-later. Built from source by `scripts/build-proot.sh` from `termux/proot`
  v5.1.107.107 (with `statx` support) with the Android NDK; talloc is linked statically.
  Source: https://github.com/termux/proot/tree/v5.1.107.107
- **Alpine Linux mini root filesystem** (`app/src/main/assets/alpine-minirootfs.tgz`):
  Alpine 3.22.8 aarch64 (apk-tools 2.x, which works under proot), from https://alpinelinux.org.
  Each package inside keeps its own license.
- **talloc** 2.5.0: LGPL-3.0-or-later, statically linked into `libproot.so`.
  Source: https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz
- **Freebuff CLI**: MIT, not bundled. Installed at runtime inside Alpine from npm (`npm install -g freebuff`).
