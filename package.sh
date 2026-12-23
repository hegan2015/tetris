#!/usr/bin/env bash
# 打包：编译 + 生成 dist/tetris（可运行目录 + zip）与 dist/俄罗斯方块.app。
#
# 用法:
#   ./package.sh           编译并打包
#   ./package.sh --no-app  只产出目录与 zip（不生成 macOS .app）
#   ./package.sh --help
#
# 依赖: JDK 17+。macOS 上生成 .app 需要 iconutil（系统自带）。

set -euo pipefail

cd "$(dirname "$0")"
APP_DIR="$(pwd)"
MAKE_APP=1

while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-app) MAKE_APP=0; shift ;;
    -h|--help) sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数: $1（试试 --help）" >&2; exit 1 ;;
  esac
done

# ------------------------------------------------------------ 编译
echo "编译中 ..."
rm -rf out
mkdir -p out
javac --release 17 -encoding UTF-8 -d out \
      src/game/*.java src/ui/*.java src/audio/*.java
echo "编译完成。"

# ------------------------------------------------------------ 目录 + zip
DIST="$APP_DIR/dist"
STAGE="$DIST/tetris"
rm -rf "$STAGE"
mkdir -p "$STAGE/lib"

cp -R "$APP_DIR/assets" "$STAGE/assets"
for jar in "$APP_DIR"/lib/*.jar; do
  case "$(basename "$jar")" in
    flatlaf-*.jar|jlayer-*.jar|mp3spi-*.jar|tritonus-share-*.jar) cp "$jar" "$STAGE/lib/" ;;
  esac
done

cat > "$APP_DIR/.tmp-manifest.mf" <<MF
Manifest-Version: 1.0
Main-Class: ui.TetrisGame
Class-Path: lib/flatlaf-3.5.4.jar lib/jlayer-1.0.1.4.jar lib/mp3spi-1.9.5.4.jar lib/tritonus-share-0.3.7.4.jar
MF
jar cfm "$STAGE/tetris.jar" "$APP_DIR/.tmp-manifest.mf" -C out .
rm -f "$APP_DIR/.tmp-manifest.mf"

cat > "$STAGE/run.sh" <<'RUN'
#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
exec java -Xdock:icon="assets/tetris-icon.png" -Xdock:name="俄罗斯方块" \
     -Dtetris.home="$(pwd)" -cp "tetris.jar:lib/*" ui.TetrisGame "$@"
RUN
chmod +x "$STAGE/run.sh"

VERSION="$(git rev-parse --short HEAD 2>/dev/null || echo dev)"
(cd "$DIST" && rm -f "tetris-${VERSION}.zip" && zip -qr "tetris-${VERSION}.zip" tetris -x "*/.DS_Store")
echo "已输出目录: $STAGE"
echo "已输出压缩包: $DIST/tetris-${VERSION}.zip"

# ------------------------------------------------------------ macOS .app
if [[ "$MAKE_APP" == "1" && "$(uname)" == "Darwin" ]]; then
  APP="$DIST/俄罗斯方块.app"
  RES="$APP/Contents/Resources"
  rm -rf "$APP"
  mkdir -p "$APP/Contents/MacOS" "$RES/lib"
  cp "$STAGE/tetris.jar" "$RES/tetris.jar"
  cp "$STAGE/lib/"*.jar "$RES/lib/"
  cp -R "$APP_DIR/assets" "$RES/assets"
  rm -f "$RES/.settings" "$RES/.highscore"

  # 图标：用 AppIcon 现画各尺寸 PNG（ui.IconExport），再经 iconutil 生成 icns；
  # 没有 iconutil 或渲染失败就跳过图标，不影响打包。
  if command -v iconutil >/dev/null 2>&1; then
    ICONSET="$APP_DIR/.tmp.iconset"
    rm -rf "$ICONSET"
    if java -Djava.awt.headless=true -cp out ui.IconExport "$ICONSET" >/dev/null 2>&1 \
        && iconutil -c icns "$ICONSET" -o "$RES/tetris.icns" 2>/dev/null; then
      echo "已生成图标: $RES/tetris.icns"
    fi
    rm -rf "$ICONSET"
  fi

  cat > "$APP/Contents/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key>
  <string>俄罗斯方块</string>
  <key>CFBundleDisplayName</key>
  <string>俄罗斯方块</string>
  <key>CFBundleIdentifier</key>
  <string>local.tetris.app</string>
  <key>CFBundleVersion</key>
  <string>1.0</string>
  <key>CFBundleShortVersionString</key>
  <string>1.0</string>
  <key>CFBundlePackageType</key>
  <string>APPL</string>
  <key>CFBundleExecutable</key>
  <string>tetris</string>
  <key>CFBundleIconFile</key>
  <string>tetris.icns</string>
  <key>NSHighResolutionCapable</key>
  <true/>
  <key>LSMinimumSystemVersion</key>
  <string>11.0</string>
</dict>
</plist>
PLIST

  cat > "$APP/Contents/MacOS/tetris" <<'LAUNCH'
#!/usr/bin/env bash
set -euo pipefail
DIR="$(cd "$(dirname "$0")/.." && pwd)"
RES="$DIR/Resources"

JAVA=""
if [ -x /usr/libexec/java_home ]; then
  jh="$(/usr/libexec/java_home 2>/dev/null || true)"
  if [ -n "$jh" ] && [ -x "$jh/bin/java" ]; then JAVA="$jh/bin/java"; fi
fi
if [ -z "$JAVA" ]; then
  for cand in "$HOME/Library/Java/JavaVirtualMachines"/*/Contents/Home/bin/java \
              /opt/homebrew/bin/java /usr/local/bin/java /usr/bin/java; do
    if [ -x "$cand" ]; then JAVA="$cand"; break; fi
  done
fi
if [ -z "$JAVA" ]; then
  echo "找不到 Java 17+，请先安装 JDK" >&2
  exit 1
fi

exec "$JAVA" \
  -Xdock:icon="$RES/tetris.icns" \
  -Xdock:name="俄罗斯方块" \
  -Dtetris.home="$RES" \
  -cp "$RES/tetris.jar:$RES/lib/*" \
  ui.TetrisGame "$@"
LAUNCH
  chmod +x "$APP/Contents/MacOS/tetris"
  echo "已输出 .app: $APP"
fi

echo "打包完成。"
