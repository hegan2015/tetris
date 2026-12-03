# 俄罗斯方块 · 架构文档

版本：v1.0
上游：`01-requirements.md`
下游：`03-interaction-prototype.md`、`04-detailed-design.md`

---

## 1. 总体结构

一条单向依赖链，内核是叶子节点：

```
                    ┌─────────────────────────────────────────────┐
                    │  TetrisGame.java      窗口 / 装配 / 生命周期 │
                    │  GamePanel.java       Java2D 自绘棋盘与 HUD  │
                    │  SettingsPanel.java   FlatLaf 设置与统计面板 │
                    │  Theme.java           配色 / 字体 / 方块外观 │
                    │  AudioLoader.java     素材 → PCM（解码/裁剪）│
                    │  SoundPlayer.java     PCM 播放（音效）       │
                    │  Sfx.java             音效事件 → 文件/时长/增益│
                    │  MusicPlayer.java     背景音乐整曲流式循环播放│
                    └───────────────┬─────────────────────────────┘
                                    │ 调用（单向，内核不反向依赖）
                                    ▼
        ┌───────────────────────────────────────────────────────┐
        │                    game/（纯逻辑内核）                 │
        │  GameState.java   局面 + 状态机 + 计分              │
        │  Board.java       10×20 网格、碰撞、消行             │
        │  Piece.java       形状 / 位置 / 朝向                │
        │  PieceType.java   7 种骨牌定义                       │
        │  SRS.java         旋转 + 踢墙表                      │
        │  BagRandomizer.java 7-bag                            │
        │  Scoring.java     计分 / T-Spin / B2B / Combo        │
        │  Gravity.java     等级 → 下落间隔                    │
        └───────────────────────────────────────────────────────┘
                                    ▲
                                    │ 只依赖内核
        ┌───────────────────────────────────────────────────────┐
        │  game.SelfTest.java   无头自测（不 import 任何 awt） │
        └───────────────────────────────────────────────────────┘
```

**依赖规则（可 grep 断言）**：

- `game/` 下所有文件**禁止** `import java.awt.*`、`javax.swing.*`。
- `audio/AudioLoader` **禁止**打开任何音频设备（`SourceDataLine` 之类）——它只做
  "文件 → `short[]`"，所以解码质量（前导静音裁剪、时长上限、响度平衡）能在无头环境
  用数值断言验证；出声只发生在 `SoundPlayer` / `MusicPlayer`。
- `game.SelfTest` 禁止 `import java.awt.*`。

这条规则是整套架构的地基：违反它，规则细节就无法无头验证。

---

## 2. 关键架构决策

### 决策 A：内核与 UI 彻底分离

`GameState` 是**唯一真相来源**。UI 每帧只做两件事：把输入事件翻译成内核方法调用、
把内核状态读出来画。

```
键盘事件 ──► 输入层（DAS/ARR 计时）──► GameState.moveLeft() 等
                                              │
                    每帧：GameState.tick(ms) ─┘
                                              ▼
                        绘制层 read-only 读取 board/piece/queue
```

**理由**：俄罗斯方块的规则地狱在 T-Spin 和踢墙。要测"T 块在某个凹槽里逆时针旋转后
是否构成 T-Spin Triple"，用 UI 手动构造几乎不可能。内核分离后就是一个纯函数调用 + 断言。

**代价**：UI 不能"偷懒"直接改棋盘数据，必须走内核方法。这是纪律，不是负担。

### 决策 B：时间驱动用"累加器"，而非按帧数

主循环由 Swing Timer 以 ~60Hz 唤醒，但**逻辑推进按毫秒累加**：

```java
void tick(long nowMs) {
    long dt = nowMs - lastMs; lastMs = nowMs;
    gravityAccum += dt;
    while (gravityAccum >= gravityIntervalMs) {
        gravityAccum -= gravityIntervalMs;
        stepDown();
    }
    lockTimer += dt;  // 触底后累计
}
```

**理由**：Timer 的实际唤醒间隔会抖动（GC、系统调度）。若按"每次 tick 落一格"，
高等级下会因抖动出现忽快忽慢。按毫秒累加让游戏速度与真实时间挂钩，且与帧率解耦。

**风险与对策**：若窗口被拖动/系统休眠，`dt` 可能巨大，导致 `while` 一次循环几百次
（瞬间落下很多东西、甚至卡死）。对策：**`dt` 上限钳制 100ms**，超出的部分丢弃，
游戏"慢一拍"而不是"炸掉"。

### 决策 C：输入用 DAS/ARR 状态机，而非 KeyEvent 直接响应

操作系统的按键重复不可控（不同平台初始延迟和频率都不同），所以：

- 按下方向键：先立即移动一格，然后进入 **DAS 计时**（延迟，默认 167ms）。
- DAS 到点后进入 **ARR 计时**（连发间隔，默认 33ms），每到一个间隔移动一格。
- 松开：清除计时，停止移动。

```
keyDown → 立即移 1 格 → [DAS 167ms] → 连发 [每 ARR 33ms] 一格
keyUp   → 停止
```

**理由**：DAS/ARR 是硬核玩家的核心手感参数，必须可调（设置项）。直接响应 KeyEvent
则参数不可控、平台不一致。

### 决策 D：锁定延迟独立于重力计时

触底后启动 `lockTimer`；重力仍在跑（若上方有空位会继续下落）。成功移动/旋转时
`lockTimer` 归零并 `lockResetCount++`，`lockResetCount > 15` 后不再归零。

**理由**：这是 Guideline 的 "move reset" 规则。若不限制次数，玩家可以无限旋转拖延；
若不允许重置，微调手感会非常僵硬。15 次是行业标准。

### 决策 E：SRS 踢墙表用数据表，不用 if-else 分支

两张表（JLSTZ / I），每张 8 个方向转移 × 5 个偏移。用 `int[8][5][2]` 常量表表达，
旋转算法变成"查表 + 逐个试"。

**理由**：踢墙表是**规格数据**，不是逻辑。写成 if-else 既不可读也不可校验；
数据表可以逐行对照 Guideline 文档，也能在自测里直接遍历验证。

---

## 3. 分层职责

### 3.1 game/ —— 纯逻辑内核

| 类 | 职责 | 不做什么 |
| --- | --- | --- |
| `PieceType` | 7 种骨牌的 4 个朝向的格子坐标 | 不知道颜色（颜色在 Theme） |
| `Piece` | 类型 + 位置 + 朝向，可生成格子坐标 | 不做碰撞判断 |
| `Board` | 10×20 网格、`isOccupied`、`place`、`clearLines` | 不知道当前方块 |
| `SRS` | 旋转转移 + 踢墙偏移查询 | 不修改 Board |
| `BagRandomizer` | 7-bag 出块 | 不知道预览队列长度 |
| `Scoring` | 消行分数、T-Spin、B2B、Combo | 不知道 UI |
| `Gravity` | 等级 → 毫秒间隔 | 不持有计时器 |
| `GameState` | 把上面组合起来：状态机、当前块、预览、Hold、计分、锁定 | 不知道像素 |

### 3.2 UI 层

| 类 | 职责 |
| --- | --- |
| `TetrisGame` | 窗口、Swing Timer、键位绑定、把输入翻译成内核调用、装配面板 |
| `GamePanel` | Java2D 绘制棋盘/方块/Ghost/预览/Hold/统计；`paintComponent` 只读内核 |
| `SettingsPanel` | FlatLaf 控件：DAS/ARR/锁定延迟/Ghost/音量/静音/背景音乐与曲目 |
| `Theme` | 7 种方块颜色 + 色盲区分图案 + 字体 + 网格 |
| `Sfx` | 音效事件 → 素材文件名 / 时长上限 / 响度平衡（纯数据，可单测） |
| `AudioLoader` | 音频文件 → PCM：MP3 解码、声道下混、重采样、前导静音裁剪、时长上限、缓存 |
| `SoundPlayer` | PCM → 声卡，异步，不阻塞 EDT |
| `MusicPlayer` | 整曲 PCM → 声卡，按 1024 样本分块流式写并循环回绕，可即时停止 |

### 3.3 自测

`game.SelfTest`：`main` 里跑全部用例，失败打印 `✗ 用例名: 期望 X 实际 Y`，
退出码 0/1。无头、无窗口、毫秒级。

音频的素材契约检查在 `ui.UiSelfTest` 里（`testAudioAssets` / `testMusicAsset` /
`testLockSfxSelection` / `testWinSound`）：14 种事件都有素材文件、都能解码、都非空、
都 ≤ 设定的时长上限、都既不削波也可闻；落地音与硬降音、胜利音与失败音必须指向
不同素材；未知曲目 id 必须降级到默认曲目而不是静音。

> 注意：`run.sh --test` 给自测的 classpath 必须带 `lib/*`，否则 MP3 解不出来，
> 这些断言会因"素材缺失"而假红。

---

## 4. 关键实现机制

### 4.1 主循环

```
Swing Timer(16ms, EDT)
   │
   ├─ 读取当前时间 now
   ├─ game.tick(now)          ← 内核推进（重力、锁定、计时）
   ├─ pollInput(now)          ← DAS/ARR 连发
   └─ repaint()               ← 标记脏区

paintComponent(g)
   ├─ 背景
   ├─ 已锁定格子
   ├─ Ghost
   ├─ 当前方块
   ├─ 网格线 / 边框
   └─ 侧栏：Hold / Next×5 / 分数 / 等级 / 行数 / 连击
```

**为什么 Timer 16ms 而不是 60fps 精确调度**：Swing Timer 不保证精确，但配合
累加器逻辑（决策 B），抖动不影响游戏速度，只影响绘制平滑度。16ms 在人类感知下足够。

### 4.2 旋转流程

```
rotate(dir):
  ├─ 若 dir==CW： newRot = (rot+1) % 4
  ├─ 若 dir==CCW：newRot = (rot+3) % 4
  ├─ 查表 offsets = SRS.offsets(type, rot, newRot)   // 5 个候选
  ├─ for each (dx, dy) in offsets:
  │     if board.fits(piece.x+dx, piece.y+dy, newRot):
  │         apply; lastAction = ROTATE; return true
  └─ return false
```

**注意 y 轴约定**：本作 Board 的 y 向下为正（第 0 行在顶部）。SRS 官方表的 y 是
向上为正，所以查表后需要**取反 dy**。这个符号错误是经典坑，详细设计里会给出
转换后的完整表，自测里会断言具体用例。

### 4.3 消行

```
clearLines():
  for row from bottom to top:
    if 该行满:
       删除该行，上方整体下移
       计数++
  返回消除行数
```

用"读索引/写索引"双指针原地压缩，避免每次 `System.arraycopy` 和对象分配。

### 4.4 T-Spin 判定

T-Spin 的条件（Guideline 简化版，采用 3 角规则）：

1. 当前方块是 T。
2. 最后一次成功操作是**旋转**（不是移动/下落）。
3. 旋转后，T 的中心周围 4 个对角格子中，**至少 3 个**被占用（墙/地面/已锁定格子）。
4. 若满足 3 个角且某些角为"前角"（朝向 T 尖的部分）不足 → 判定为 Mini。

判定在**锁定瞬间**做一次，结果与消行数组合查计分表。

### 4.5 7-bag

```
bag = [I,O,T,S,Z,J,L] 打乱
取 1 个；袋空则重新装袋打乱
```

用 `java.util.Collections.shuffle`（Fisher-Yates），**每袋独立打乱**。
不用"纯随机 + 防止连续 3 次同形状"这类补丁——那是治标，7-bag 才是标准。

### 4.6 输入层

状态：`leftDown / rightDown` 布尔 + `dasTimer / arrTimer`。

```
每帧：
  if (leftDown || rightDown):
     timer += dt
     if (timer >= das) {  // DAS 已到
        while (timer >= das + arr) { move(dir); timer -= arr; }
     }
```

实际实现更简单：`dasTimer` 累计，`>= das` 后每 `arr` 发一次。注意左右同时按时
以**最后按下**的方向为准（不抵消、不双移）。

### 4.7 持久化

两个文件，都落在 `-Dtetris.home` 指定目录：

| 文件 | 内容 |
| --- | --- |
| `.highscore` | 单行整数 |
| `.settings` | `key=value` 行格式 |

**原子写**：写 `.tmp` → `Files.move(..., ATOMIC_MOVE)`，防止写一半断电损坏。
**容错**：解析失败一律回退默认值，绝不抛异常到 UI。

### 4.8 绘制

- 棋盘区域按可用空间**等比**计算格子边长（取 min(宽/10, 高/20)），居中。
- 方块渲染：圆角矩形 + 顶部高光 + 底部暗边（伪 3D），颜色来自 Theme。
- **色盲区分**：不同形状叠加不同数量的内部小点（I=0、O=1、T=2...），即使灰度也能区分。
- Ghost：半透明描边。
- 抗锯齿开启（`RenderingHints.VALUE_ANTIALIAS_ON`）。

---

## 5. 状态机

```
        ┌─────────┐
        │  READY  │  ← 启动 / 重开
        └────┬────┘
             │ Enter / 空格 / 点击开始
             ▼
        ┌─────────┐    Esc
        │ RUNNING │◄──────────┐
        └────┬────┘           │
             │ Esc            │ Esc
             ▼                │
        ┌─────────┐           │
        │ PAUSED  │───────────┘
        └────┬────┘
             │ Block Out / Lock Out
             ▼
        ┌─────────┐
        │  OVER   │──── Enter ──► READY（重置）
        └─────────┘
```

**状态不变量**：

- `PAUSED` 时 `tick()` 不得推进重力/锁定计时（否则"暂停躲锁定"会生效）。
- `OVER` 时不再接受移动/旋转输入。
- `READY` 时棋盘为空，预览队列已初始化。

---

## 6. 测试策略

| 层 | 手段 | 覆盖 |
| --- | --- | --- |
| 内核 | `game.SelfTest` 断言 | 7-bag、SRS、踢墙、消行、计分、T-Spin、锁定、状态机 |
| 音效素材 | `UiSelfTest` 素材契约 | 14 种事件有文件、能解码、非空、≤ 时长上限、不削波且可闻 |
| 音效语义 | `UiSelfTest` 映射断言 | 落地≠硬降（更短更轻）、胜利≠失败 |
| 背景音乐 | `UiSelfTest` 素材契约 | 默认曲目可解码、> 30s、不削波；未知 id 降级到默认曲目 |
| 绘制 | 帧耗时探针 | p99 < 8ms |
| 持久化 | 故障注入 | 损坏文件、只读目录 |

**自测用例组织**：按主题分组（`testBag()`、`testSRS()`...），每组独立，
用 `check(条件, 描述)` 累计失败。任一失败 → 退出码 1。

---

## 7. 目录结构

```
tetris/
├── run.sh                  # 编译 / 启动 / 自测
├── README.md
├── docs/
│   ├── 01-requirements.md
│   ├── 02-architecture.md
│   ├── 03-interaction-prototype.md
│   ├── 04-detailed-design.md
│   └── prototype/          # 可点击 HTML 原型（设计验证用，非交付物）
├── src/
│   ├── game/               # 纯逻辑内核
│   │   ├── Board.java
│   │   ├── Piece.java
│   │   ├── PieceType.java
│   │   ├── SRS.java
│   │   ├── BagRandomizer.java
│   │   ├── Scoring.java
│   │   ├── Gravity.java
│   │   ├── GameMode.java
│   │   ├── GameState.java
│   │   └── SelfTest.java
│   ├── ui/                 # AWT/Swing + Java2D
│   │   ├── TetrisGame.java
│   │   ├── GamePanel.java
│   │   ├── SettingsPanel.java
│   │   ├── Settings.java
│   │   ├── Theme.java
│   │   ├── KeyBindings.java
│   │   ├── AppIcon.java
│   │   ├── RenderProbe.java
│   │   └── UiSelfTest.java
│   └── audio/              # 解码 / 播放分离
│       ├── AudioLoader.java    # 文件→PCM，不打开设备（可无头单测）
│       ├── Sfx.java            # 事件→文件名/时长上限/增益
│       ├── SoundPlayer.java    # 音效 PCM → 声卡
│       └── MusicPlayer.java    # 整曲 PCM 循环流式播放
├── assets/audio/           # 音效素材（sfx/*.mp3）与背景音乐（*.mp3）
├── tools/                  # 探针（不参与构建）
└── lib/                    # FlatLaf + mp3spi/jlayer/tritonus（MP3 解码）
```

---

## 8. 已知限制

| 限制 | 影响 | 缓解 |
| --- | --- | --- |
| 不支持 180° 旋转 | 部分现代技巧不可用 | 文档明确声明，不假装支持 |
| T-Spin Mini 用简化 3 角判定 | 边界情况可能与官方客户端不同 | 自测固定用例，行为可预测 |
| 无网络功能 | 无在线排行榜 | 只有本地最高分 |
| 音效素材为外部采样 | 音色由素材决定，非本项目可控 | 自测断言时长上限/不削波/可闻，素材缺失时静音降级 |
| 仅桌面 | 无触屏 | 明确定位为桌面游戏 |
