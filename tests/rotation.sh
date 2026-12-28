#!/usr/bin/env bash
set -eu
mkdir -p build/rotation
javac -Xlint:-options --release 8 -d build/rotation src/photo/charbs/{PhotoSample,Rotation}.java tests/RotationTest.java
java -Xmx64m -cp build/rotation photo.charbs.RotationTest
