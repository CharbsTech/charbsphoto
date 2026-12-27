#!/usr/bin/env bash
set -euo pipefail
mkdir -p .tools
cd .tools
fetch() {
    if [[ ! -f "$1" ]]; then
        curl --retry 3 -fsSLO "https://dl.google.com/android/repository/$1"
    fi
    echo "$2  $1" | shasum -a 256 -c -
    unzip -qo "$1"
}
fetch platform-23_r03.zip 4b4bcddead3319708275c54c76294707bfaa953d767e34f1a5b599f3edd0076c
fetch build-tools_r35_macosx.zip 530cdbd1ec315e1477624d7ed2f0f2962108d69f36eddba5894cef9ea2cedb48
