# Third-party notices

sbuff bundles or uses these third-party components:

- **PRoot** (`app/src/main/jniLibs/arm64-v8a/libproot.so` and `libproot-loader.so`):
  GPL-2.0. Built from the `termux/proot` fork, using the portable Android build from
  `skirsten/proot-portable-android-binaries` (talloc statically linked).
  Source: https://github.com/termux/proot and https://github.com/skirsten/proot-portable-android-binaries
- **Alpine Linux mini root filesystem** (`app/src/main/assets/alpine-minirootfs.tgz`):
  Alpine 3.22.8 aarch64 (apk-tools 2.x, which works under proot), from https://alpinelinux.org.
  Each package inside keeps its own license.
- **talloc**: LGPL-3.0-or-later, statically linked into `libproot.so`.
- **Freebuff CLI**: MIT, not bundled. Installed at runtime inside Alpine from npm (`npm install -g freebuff`).
