# dwg2dxf.exe — Windows x64 (bundled)

- GNU LibreDWG 0.15 `dwg2dxf`, cross-compiled 2026-12-27 from
  `~/workspace/dwg-android-app/.native-work/libredwg-0.15` with
  zig 0.13.0 `zig cc -target x86_64-windows-gnu` (mingw-w64 ABI).
- Configure: `--host=x86_64-w64-mingw32 --disable-shared --enable-static
  --disable-bindings --disable-docs --disable-python --disable-json
  --enable-check-less CFLAGS=-O2 LDFLAGS=-static`.
  Build logs/wrappers: `~/workspace/dwg-android-app/.native-work/win-build/`.
- `file`: PE32+ executable (console) x86-64, for MS Windows.
- DLL imports only: `KERNEL32.dll` + `api-ms-win-crt-*.dll` (UCRT,
  built into Windows 10/11). No libgcc/libwinpthread/libiconv DLL needed.
- SHA-256: 1f426e68690eb72dbba4635e724936475e6d0489357f886ff981e2b5544a6c3c
- License: GPL-3.0-or-later (GNU LibreDWG), same family as Mi'mar;
  corresponding source is the libredwg-0.15 tree above.
- Not yet run on a real Windows machine (no Wine here); first run on
  Hamza's Windows is the runtime gate. Built without libiconv
  (LibreDWG internal codepage tables used) — verify Arabic text in a
  real DWG.
