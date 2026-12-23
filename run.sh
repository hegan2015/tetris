#!/usr/bin/env bash
# 俄罗斯方块：编译 + 自测 + 启动。
#
# 用法:
#   ./run.sh            编译并启动游戏
#   ./run.sh --test     只跑无头自测（内核规则 + UI 版面，不开窗口）
#   ./run.sh --build    只编译
#   ./run.sh --package  编译并打包到 dist/（等价 ./package.sh）
#   ./run.sh --mute     启动时静音
#   ./run.sh --help
#
# 依赖: JDK 17+。FlatLaf 首次运行会自动下载（约 900KB，Apache-2.0）。
# 下载失败不影响启动：界面退回系统 Look & Feel，功能不受影响。

set -euo pipefail

cd "$(dirname "$0")"
APP_DIR="$(pwd)"

FLATLAF_VER="3.5.4"
FLATLAF_JAR="lib/flatlaf-${FLATLAF_VER}.jar"
FLATLAF_URL="https://repo1.maven.org/maven2/com/formdev/flatlaf/${FLATLAF_VER}/flatlaf-${FLATLAF_VER}.jar"

MODE="run"
JAVA_ARGS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --test)  MODE="test"; shift ;;
    --build) MODE="build"; shift ;;
    --package) MODE="package"; shift ;;
    --mute)  JAVA_ARGS+=("-Dtetris.mute=true"); shift ;;
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数: $1（试试 --help）" >&2; exit 1 ;;
  esac
done

# ------------------------------------------------------------ JDK 检查
if ! command -v javac >/dev/null 2>&1; then
  echo "错误: 找不到 javac，请安装 JDK 17 或更高版本" >&2
  exit 1
fi

# ------------------------------------------------------------ 依赖：FlatLaf
# 已存在则跳过。下载后做 SHA1 校验，防止半截文件导致莫名 NoClassDefFoundError。
# 注意：FlatLaf 是"可选增强"，拿不到也继续——TetrisGame 会捕获 ClassNotFound 降级。
if [[ ! -f "$FLATLAF_JAR" ]]; then
  mkdir -p lib
  echo "首次运行，下载 FlatLaf ${FLATLAF_VER} ..."
  if curl -fL --retry 3 --retry-delay 2 -o "$FLATLAF_JAR" "$FLATLAF_URL" 2>/dev/null; then
    if [[ ! -f "$FLATLAF_JAR.sha1" ]]; then
      curl -fsSL --max-time 20 -o "$FLATLAF_JAR.sha1" "$FLATLAF_URL.sha1" 2>/dev/null || true
    fi
    if [[ -f "$FLATLAF_JAR.sha1" ]]; then
      EXPECTED="$(cut -d' ' -f1 < "$FLATLAF_JAR.sha1" | tr -d '\r\n')"
      ACTUAL="$(shasum -a 1 "$FLATLAF_JAR" | cut -d' ' -f1)"
      if [[ "$EXPECTED" != "$ACTUAL" ]]; then
        echo "警告: FlatLaf SHA1 校验不通过，已删除。将使用系统界面。" >&2
        rm -f "$FLATLAF_JAR"
      fi
    fi
  else
    echo "提示: FlatLaf 下载失败，将使用系统界面（不影响游玩）。" >&2
    rm -f "$FLATLAF_JAR"
  fi
fi

# 运行期 classpath：lib/* 必须全部在列。除了 FlatLaf，还包含 MP3 解码链
# （mp3spi + jlayer + tritonus-share）——少了它们 decodeToMono 解不出任何 mp3，
# 游戏会"静默无声"，而这一点靠界面完全看不出来。
CP="out:lib/*"

# ------------------------------------------------------------ 编译
compile() {
  rm -rf out
  mkdir -p out
  echo "编译中 ..."
  javac --release 17 -encoding UTF-8 -d out \
        src/game/*.java src/ui/*.java src/audio/*.java
  echo "编译完成。"
}

# ------------------------------------------------------------ 分派
case "$MODE" in
  build)
    compile
    ;;

  test)
    compile
    echo
    # 无头自测，不开窗口：
    #   1) game.SelfTest —— 规则内核（旋转/踢墙/消行/计分/随机）
    #   2) ui.UiSelfTest —— 版面几何、区域渲染、设置持久化容错、音频素材契约
    # 音频素材是 MP3，解码依赖 lib 下的 mp3spi/jlayer/tritonus，
    # 所以自测的 classpath 必须带上 lib/*（即 $CP），否则断言会因"解不出来"假红。
    # set -e 保证任一段失败即中止，退出码可直接给 CI。
    java -cp out game.SelfTest
    java -Djava.awt.headless=true -Dtetris.home="$APP_DIR" -cp "$CP" ui.UiSelfTest
    ;;

  run)
    compile
    echo "启动 ..."
    # -Xdock:icon / -Xdock:name：macOS 下直接从命令行跑 java 时，Dock 默认显示
    # Java 的 Duke 图标；显式指定后才会显示游戏自己的图标与名字。
    exec java -cp "$CP" \
         ${JAVA_ARGS[@]+"${JAVA_ARGS[@]}"} \
         -Xdock:icon="$APP_DIR/assets/tetris-icon.png" \
         -Xdock:name="俄罗斯方块" \
         -Dtetris.home="$APP_DIR" \
         ui.TetrisGame
    ;;

  package)
    # 复用 package.sh，保持单一路径
    exec bash "$APP_DIR/package.sh"
    ;;
esac
