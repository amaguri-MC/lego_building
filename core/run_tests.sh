#!/bin/sh
# core を javac --release 21 でコンパイルし、テストと設計図の検査を走らせる。
set -e
cd "$(dirname "$0")"
OUT=out
rm -rf "$OUT"
mkdir -p "$OUT"
javac --release 21 -encoding UTF-8 -Xlint:all -d "$OUT" $(find src/main/java test -name '*.java')
java -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT" amaguri.lego.core.PhysicsTest

echo "--- Validate: 正しい見本(OK になるはず)"
java -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT" amaguri.lego.core.tools.Validate test/samples/sample_ok.json

echo "--- Validate: 悪い見本(NG になるはず)"
if java -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT" amaguri.lego.core.tools.Validate test/samples/sample_bad_order.json --quiet; then
    echo "NG: 悪い見本が通ってしまった"
    exit 1
fi
if java -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT" amaguri.lego.core.tools.Validate test/samples/sample_overlap.json --quiet; then
    echo "NG: 重なりのある見本が通ってしまった"
    exit 1
fi

# リポジトリの設計図をすべて検査（あれば）
BP=../src/main/resources/data/legobuild/blueprints
if [ -d "$BP" ]; then
    for f in "$BP"/*.json; do
        [ -e "$f" ] || continue
        echo "--- Validate: $f"
        java -Dstdout.encoding=UTF-8 -Dfile.encoding=UTF-8 -cp "$OUT" amaguri.lego.core.tools.Validate "$f" --quiet
    done
fi
echo "全部通った"
