Mi'mar CAD (مِعمار) — third-party notices
==========================================

GNU LibreDWG 0.15
-----------------
This application bundles GNU LibreDWG 0.15 (the DWG reading engine in
libmimar_dwg.so, arm64-v8a), Copyright (C) the Free Software Foundation,
Inc. and the LibreDWG contributors.

GNU LibreDWG is free software: you can redistribute it and/or modify it
under the terms of the GNU General Public License as published by the
Free Software Foundation, either version 3 of the License, or (at your
option) any later version. It is distributed in the hope that it will be
useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General
Public License for more details.

Upstream: https://www.gnu.org/software/libredwg/
Source used for this build: libredwg-0.15.tar.xz from ftp.gnu.org
(sha256 0be320387464f1ef272cd0fdfe89ef3cebe2f9e01de53371a98e4baf6e7784ac),
built with --disable-write --disable-json --disable-bindings, plus the
Mi'mar JNI bridge (android/app/src/main/cpp/mimar_dwg.c), which reads
DWG entities directly through the LibreDWG API (no intermediate DXF).

Mi'mar CAD itself is licensed GPL-3.0-or-later; see LICENSE. The full
corresponding source of this application, including the bridge and the
build scripts (android/build-manual.sh,
android/app/src/main/cpp/build-native.sh), accompanies the project
repository. No other third-party libraries are bundled; the Kotlin
standard library (Apache License 2.0, JetBrains) is included in the DEX.
