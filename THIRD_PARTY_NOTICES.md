# Third-party notices

sbuff bundles or uses these third-party components:

- **PRoot** (`app/src/main/jniLibs/arm64-v8a/libproot.so` and `libproot-loader.so`):
  GPL-2.0-or-later. Built from source by `scripts/build-proot.sh` from `termux/proot`
  v5.1.107.107 (with `statx` support) with the Android NDK; talloc is linked statically.
  Source: https://github.com/termux/proot/tree/v5.1.107.107
- **Ubuntu base root filesystem** (`app/src/main/assets/rootfs.tgz`):
  Ubuntu 24.04.5 LTS (Noble Numbat) arm64, from https://cdimage.ubuntu.com/ubuntu-base/.
  Each package inside keeps its own license.
- **talloc** 2.5.0: LGPL-3.0-or-later, statically linked into `libproot.so`.
  Source: https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz
- **Freebuff Desktop**: not bundled. Downloaded at runtime by the server setup inside Ubuntu
  from https://freebuff.com/api/desktop/download/linux-arm64 (an Electron app; each bundled
  component keeps its own license, see the licenses inside `/opt/Freebuff`).
