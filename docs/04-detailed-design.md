# 俄罗斯方块 · 详细设计

版本：v1.0
上游：`01-requirements.md`、`02-architecture.md`、`03-interaction-prototype.md`
用途：实现阶段的直接依据。本文档中的表与算法即代码契约。

---

## 0. 约定

### 0.1 坐标系

- 棋盘 `Board`：`x` 向右 0..9，`y` **向下** 0..19。
- **SRS 官方表的 y 向上为正**，因此本项目所有踢墙偏移在查表后 **dy 取反**。
  这是唯一一处符号转换，集中写在 `SRS` 里，其他地方一律用 y 向下。

```
y 向下（本项目）              y 向上（SRS 原始表）
  0 ──────────► x               y
  │                              ▲
  │                              │
  ▼ y                            └────► x
```

### 0.2 方块朝向编号

`0`（初始） → `R`（顺时针 90°） → `2`（180°） → `L`（逆时针 90°）

编号映射：`rot ∈ {0,1,2,3}` 对应 `{0, R, 2, L}`。

---

## 1. 数据结构

### 1.1 PieceType

```java
public enum PieceType {
    I, O, T, S, Z, J, L;
}
```

每种类型的 4 个朝向，用 `int[4][4][2]`（朝向 → 4 个方块 → {dx,dy}），
以**方块自身的包围盒左上角**为原点。

**I**（4×4 包围盒）：

| 朝向 | 格子 (dx,dy) |
| --- | --- |
| 0 | (0,1) (1,1) (2,1) (3,1) |
| R | (2,0) (2,1) (2,2) (2,3) |
| 2 | (0,2) (1,2) (2,2) (3,2) |
| L | (1,0) (1,1) (1,2) (1,3) |

**O**（4×4，四个朝向相同）：

| 朝向 | 格子 |
| --- | --- |
| 全部 | (1,0) (2,0) (1,1) (2,1) |

**T**（3×3）：

| 朝向 | 格子 |
| --- | --- |
| 0 | (0,1) (1,1) (2,1) (1,0) |
| R | (1,0) (1,1) (1,2) (2,1) |
| 2 | (0,1) (1,1) (2,1) (1,2) |
| L | (1,0) (1,1) (1,2) (0,1) |

**S**（3×3）：

| 朝向 | 格子 |
| --- | --- |
| 0 | (1,0) (2,0) (0,1) (1,1) |
| R | (1,0) (1,1) (2,1) (2,2) |
| 2 | (1,1) (2,1) (0,2) (1,2) |
| L | (0,0) (0,1) (1,1) (1,2) |

**Z**（3×3）：

| 朝向 | 格子 |
| --- | --- |
| 0 | (0,0) (1,0) (1,1) (2,1) |
| R | (2,0) (1,1) (2,1) (1,2) |
| 2 | (0,1) (1,1) (1,2) (2,2) |
| L | (1,0) (0,1) (1,1) (0,2) |

**J**（3×3）：

| 朝向 | 格子 |
| --- | --- |
| 0 | (0,0) (0,1) (1,1) (2,1) |
| R | (1,0) (2,0) (1,1) (1,2) |
| 2 | (0,1) (1,1) (2,1) (2,2) |
| L | (1,0) (1,1) (0,2) (1,2) |

**L**（3×3）：

| 朝向 | 格子 |
| --- | --- |
| 0 | (2,0) (0,1) (1,1) (2,1) |
| R | (1,0) (1,1) (1,2) (2,2) |
| 2 | (0,1) (1,1) (2,1) (0,2) |
| L | (0,0) (1,0) (1,1) (1,2) |

### 1.2 Piece

```java
public final class Piece {
    public final PieceType type;
    public final int rot;    // 0..3
    public final int x, y;   // 包围盒左上角在棋盘中的位置
}
```

**不可变**。每次移动/旋转返回新实例。理由：状态快照零成本（预览、Ghost 计算、
自测构造都受益），且避免"某处偷偷改了当前方块导致状态不一致"。

### 1.3 Board

```java
public final class Board {
    public static final int COLS = 10, ROWS = 20;
    private final PieceType[] cells;   // ROWS*COLS，null 表示空

    public boolean isOccupied(int x, int y);
    public PieceType at(int x, int y);
    public boolean fits(Piece p);      // 所有格子越界或占用则 false
    public void place(Piece p);
    public int clearLines();           // 返回消除行数
    public void reset();
    public boolean isEmpty();          // 用于 Perfect Clear 判定

    public void seedGarbage(int rows, java.util.Random rnd);           // 每行 1 洞的便捷重载
    public void seedGarbage(int[] holesPerRow, java.util.Random rnd);  // 残局预置堆叠（可多洞）
    public int garbageRows();          // 含垃圾格的行数（残局通关判定）
    public boolean isGarbage(int x, int y);
    public boolean riseGarbageLine(int holeCol);              // 垃圾行上升挑战
}
```

`fits` 的边界规则：`x < 0 || x >= COLS || y >= ROWS` 为越界；`y < 0` **允许**
（方块生成时可能在可见区上方），只要 `y >= 0` 的格子不冲突。

### 1.4 GameState

```java
public final class GameState {
    public enum Phase { READY, RUNNING, PAUSED, OVER }

    private final Board board;
    private final BagRandomizer bag;
    private final Scoring scoring;
    private Piece current;
    private final ArrayDeque<PieceType> next;   // 预览，长度 ≥ 5
    private PieceType hold;                     // null = 空
    private boolean holdUsed;
    private Phase phase;

    // 计时
    private long gravityAccumMs;
    private long lockTimerMs;
    private int lockResets;
    private long softDropAccumMs;
    private long lastActionMs;                  // 最后旋转/移动时间（T-Spin 用）

    public void start();
    public void tick(long nowMs);
    public boolean moveLeft();  public boolean moveRight();
    public boolean softDrop();  public void hardDrop();
    public boolean rotateCW();  public boolean rotateCCW();
    public void hold();
    public void pause();        public void resume();
    public void reset();
}
```

### 1.5 Scoring

```java
public final class Scoring {
    public int score, level, lines, combo;
    public boolean backToBack;
    public int lastClearLines;         // 0..4，供 UI 动画
    public boolean lastWasTSpin;
    public int lastTSpinLines;         // 0..3
    public int lastScoreDelta;
}
```

---

## 2. SRS 旋转与踢墙

### 2.1 旋转流程

```
rotateCW():
  if type == O: rot 变化但位置不变，返回 true
  from = rot
  to   = (rot + 1) % 4
  offsets = SRS.offsets(type, from, to)   // 5 个候选
  for (dx, dy) in offsets:
      Piece test = new Piece(type, to, x + dx, y + dy)
      if board.fits(test):
          current = test
          lastAction = ROTATE
          onSuccessfulMove()          // 重置锁定延迟（受上限）
          return true
  return false
```

`rotateCCW` 同理，`to = (rot + 3) % 4`。

### 2.2 踢墙表（已转换为 y 向下）

**表按「原朝向 → 新朝向」索引，共 8 组。** 查表顺序即尝试顺序，第一个通过者生效。

#### JLSTZ 表

| 转移 | 偏移（dy 已取反，y 向下） |
| --- | --- |
| 0→R | (0,0) (-1,0) (-1,-1) (0,2) (-1,2) |
| R→0 | (0,0) (1,0) (1,1) (0,-2) (1,-2) |
| R→2 | (0,0) (1,0) (1,1) (0,-2) (1,-2) |
| 2→R | (0,0) (-1,0) (-1,-1) (0,2) (-1,2) |
| 2→L | (0,0) (1,0) (1,-1) (0,2) (1,2) |
| L→2 | (0,0) (-1,0) (-1,1) (0,-2) (-1,-2) |
| L→0 | (0,0) (-1,0) (-1,1) (0,-2) (-1,-2) |
| 0→L | (0,0) (1,0) (1,-1) (0,2) (1,2) |

#### I 表

| 转移 | 偏移（dy 已取反） |
| --- | --- |
| 0→R | (0,0) (-2,0) (1,0) (-2,1) (1,-2) |
| R→0 | (0,0) (2,0) (-1,0) (2,-1) (-1,2) |
| R→2 | (0,0) (-1,0) (2,0) (-1,-2) (2,1) |
| 2→R | (0,0) (1,0) (-2,0) (1,2) (-2,-1) |
| 2→L | (0,0) (2,0) (-1,0) (2,-1) (-1,2) |
| L→2 | (0,0) (-2,0) (1,0) (-2,1) (1,-2) |
| L→0 | (0,0) (1,0) (-2,0) (1,2) (-2,-1) |
| 0→L | (0,0) (-1,0) (2,0) (-1,-2) (2,1) |

**自测必须覆盖**：
- I 块贴左墙，0→R 应使用第 3 个偏移 (-2,1) 成功（前两个失败）。
- T 块在"T 槽"中 0→R 的踢墙。
- 表的所有 8 组，偏移数量必须恰为 5，且第一项必须是 (0,0)。

### 2.3 SRS 类接口

```java
public final class SRS {
    public static int[][] offsets(PieceType type, int from, int to);
    static final int[][][] JLSTZ_TABLE;   // [8][5][2]
    static final int[][][] I_TABLE;       // [8][5][2]
    static int transitionIndex(int from, int to);  // 0..7
}
```

`transitionIndex` 映射：

| from→to | index |
| --- | --- |
| 0→1 | 0 |
| 1→0 | 1 |
| 1→2 | 2 |
| 2→1 | 3 |
| 2→3 | 4 |
| 3→2 | 5 |
| 3→0 | 6 |
| 0→3 | 7 |

---

## 3. 重力与等级

### 3.1 重力公式

```
intervalMs(level) = (0.8 - (level-1) × 0.007)^(level-1) × 1000
```

等级 1 起始，每消 10 行升 1 级，上限 20。

### 3.2 速度表（由公式计算，已核实）

| 等级 | 间隔 | 速度（格/秒） |
| --- | --- | --- |
| 1 | 1000 ms | 1.0 |
| 2 | 793 ms | 1.3 |
| 3 | 618 ms | 1.6 |
| 4 | 473 ms | 2.1 |
| 5 | 355 ms | 2.8 |
| 6 | 262 ms | 3.8 |
| 7 | 190 ms | 5.3 |
| 8 | 135 ms | 7.4 |
| 9 | 94 ms | 10.7 |
| 10 | 64 ms | 15.6 |
| 11 | 43 ms | 23.3 |
| 12 | 28 ms | 35.4 |
| 13 | 18 ms | 55.1 |
| 14 | 11 ms | 87.4 |
| 15 | 7 ms | 141.7 |
| 16 | 4 ms | 234.5 |
| 17 | 3 ms | 396.8 |
| 18 | 1 ms | 686.3 |
| 19 | 1 ms | 1213.7 |
| 20 | 0 ms | 2195.9 |

**实现约束**：`intervalMs` 最小值钳制为 **16ms**（一帧）。等级 19/20 的公式值
小于 1ms，若不钳制会导致单帧内 `while` 循环上千次，直接卡死。钳制后等级 20
表现为"每帧落一格"，符合"瞬落"的预期且不卡。

### 3.3 重力推进

```java
void tick(long nowMs) {
    if (phase != RUNNING) { lastMs = nowMs; return; }
    long dt = nowMs - lastMs;
    lastMs = nowMs;
    if (dt > 100) dt = 100;          // 钳制：休眠/拖动窗口后不跳帧

    gravityAccumMs += dt;
    long interval = Gravity.intervalMs(level);
    while (gravityAccumMs >= interval) {
        gravityAccumMs -= interval;
        if (!tryStepDown()) break;   // 落不动就停，剩余时间保留
    }

    if (isGrounded()) {
        lockTimerMs += dt;
        if (lockTimerMs >= lockDelayMs) lockPiece();
    } else {
        lockTimerMs = 0;
    }
}
```

**注意**：`dt` 钳制必须在累加**之前**。若先累加再钳制，等式不成立会越积越多。

---

## 4. 计分

### 4.1 计分表（× level）

| 消除类型 | 分数 |
| --- | --- |
| Single | 100 |
| Double | 300 |
| Triple | 500 |
| Tetris（四消） | 800 |
| T-Spin（无消） | 400 |
| T-Spin Mini（无消） | 100 |
| T-Spin Single | 800 |
| T-Spin Mini Single | 200 |
| T-Spin Double | 1200 |
| T-Spin Triple | 1600 |

### 4.2 加成

| 加成 | 计算 |
| --- | --- |
| Back-to-Back | 若本次是 Tetris 或含消行的 T-Spin，且上一次也是，则 ×1.5（向下取整） |
| Combo | 连续消行时，第 n 连（n≥2）额外 `50 × (n-1) × level` |
| Perfect Clear | 消行后棋盘全空：单消 800 / 双消 1200 / 三消 1800 / 四消 2000（× level） |
| 软降 | 每格 +1（不乘等级） |
| 硬降 | 每格 +2（不乘等级） |

### 4.3 计分顺序（必须严格按此顺序）

```
1. 计算基础分 base（查表，×level）
2. 若 B2B 成立：base = base × 3 / 2
3. 若 combo >= 2：score += 50 × (combo-1) × level
4. 若 Perfect Clear：score += PC 奖励
5. score += base
6. 更新 B2B 状态：本次是否为"高难度消除"
```

**Combo 定义**：本次有消行且上次也有消行，则 `combo++`；否则 `combo = 1`（有消行）
或 `combo = 0`（无消行）。UI 显示 `combo >= 2` 时才显示。

**B2B 状态更新**：本次是 Tetris 或 T-Spin 且有消行 → `backToBack = true`；
本次有消行但非高难度 → `backToBack = false`；本次无消行 → 状态不变。

### 4.4 T-Spin 判定

```java
boolean isTSpin(Piece p, boolean lastWasRotate) {
    if (p.type != T || !lastWasRotate) return false;
    // T 的中心 = 包围盒 (1,1)
    int cx = p.x + 1, cy = p.y + 1;
    // 四个对角
    boolean tl = blocked(cx-1, cy-1);
    boolean tr = blocked(cx+1, cy-1);
    boolean bl = blocked(cx-1, cy+1);
    boolean br = blocked(cx+1, cy+1);
    int corners = (tl?1:0)+(tr?1:0)+(bl?1:0)+(br?1:0);
    if (corners < 3) return false;
    // Mini 判定：T 的"两个前角"是否至少有一个被占
    // 前角 = 朝向 T 尖端的两个对角
    return true; // 具体 Mini 见下
}
```

**前角定义**（T 的尖端方向）：

| 朝向 | 尖端方向 | 前角 |
| --- | --- | --- |
| 0 | 上 | 左上、右上 |
| R | 右 | 右上、右下 |
| 2 | 下 | 左下、右下 |
| L | 左 | 左上、左下 |

**Mini 判定规则**（简化 3 角规则，已写入需求 Q-1）：

- `corners >= 3` 且 **两个前角都被占** → 普通 T-Spin。
- `corners >= 3` 但 **前角只有 1 个被占** → T-Spin Mini。
- `corners < 3` → 不是 T-Spin。

> 说明：完整 Guideline 的 Mini 判定还区分"踢墙与否"，这里采用 3 角简化版，
> 行为可预测、可自测。差异已在 `02-architecture.md §8` 声明。

`blocked(x,y)`：越界（含上方 y<0 视为墙）或已占用 → true。

### 4.5 计分与消行的组合

```
lockPiece():
  record lastAction（是否旋转）
  ts = isTSpin(current, lastWasRotate)
  place(current)
  int cleared = board.clearLines()
  scoring.apply(cleared, ts.isTSpin, ts.isMini)
  board 全空 && cleared > 0 → Perfect Clear 加成
  spawnNext()
```

**T-Spin 的判定必须在消行之前**（要用旋转后的位置判角点），消行结果决定分值档位。

---

## 5. 7-bag 随机器

```java
public final class BagRandomizer {
    private final PieceType[] bag = new PieceType[7];
    private int index = 7;      // 7 表示需要重新装袋
    private final Random rnd;

    public PieceType next() {
        if (index >= 7) refill();
        return bag[index++];
    }
    private void refill() {
        // 填充 7 种，Fisher-Yates 打乱，index = 0
    }
}
```

**可注入 seed**：`new BagRandomizer(long seed)` 供自测复现。

**验收断言**：连续 700 次 `next()`，按每 7 个切袋，每袋包含全部 7 种且各 1 次。

---

## 6. 输入层

### 6.1 状态

```java
boolean leftDown, rightDown, downDown;
int lastDir;          // -1 左, +1 右
long dasTimer, arrTimer;
```

### 6.2 DAS/ARR 推进

```java
void pollInput(long dt) {
    int dir = leftDown && rightDown ? lastDir
            : leftDown ? -1 : rightDown ? 1 : 0;
    if (dir == 0) { dasTimer = 0; arrTimer = 0; return; }
    dasTimer += dt;
    if (dasTimer < dasMs) return;
    arrTimer += dasTimer - dasMs;
    dasTimer = dasMs;               // 封顶，防止累加溢出
    while (arrTimer >= arrMs) {
        if (!move(dir)) break;
        arrTimer -= arrMs;
        if (++moves > 10) break;    // 单帧上限，防死循环
    }
}
```

**按键按下时**：立即执行一次移动（`move(dir)`），然后 `dasTimer = 0`；
若立即移动失败（撞墙），`dasTimer = dasMs`（让连发计时从 DAS 已满开始，
避免"贴墙后松开再按"的额外延迟感）。

**ARR = 0 的处理**：`arrMs` 取 `Math.max(1, arrMs)` 参与循环，且受 `moves > 10` 上限约束。

### 6.3 软降

独立于 DAS：按住 ↓ 时，`softDropAccum += dt`，每 `min(interval, 25ms)` 落一格。
软降**不重置锁定计时**（避免玩家靠软降无限拖延，见需求 Q-4）。

---

## 7. 锁定延迟

### 7.1 状态

```java
long lockTimerMs;
int lockResets;         // 已重置次数
boolean grounded;       // 上一步是否触底
```

### 7.2 规则

```
触底（isGrounded）：
  lockTimerMs += dt
  if (lockTimerMs >= lockDelayMs) lockPiece()
未触底：
  lockTimerMs = 0
  lockResets = 0

成功移动或旋转：
  if (isGrounded() && lockResets < 15):
      lockTimerMs = 0
      lockResets++
  // 注意：不重置 lockResets（累积计数，直到方块锁定才清零）
```

**关键细节**：`lockResets` 在**新方块生成时清零**，不是每次移动清零。否则
"移动 15 次后落地"和"移动 1 次后落地再移动"的计数语义会错。

**为什么不重置 `lockResets`**：Guideline 的 15 次是"这个方块生命周期内总共可重置
15 次"。若每次重置都清零，上限形同虚设。

---

## 8. 状态机与流程

### 8.1 转移表

| 当前 | 事件 | 下一状态 | 副作用 |
| --- | --- | --- | --- |
| READY | start / Enter / 空格 | RUNNING | 重置棋盘、计分、队列；生成第一块 |
| RUNNING | Esc / P | PAUSED | 冻结计时 |
| PAUSED | Esc / P | RUNNING | `lastMs = now`（重置时间基准） |
| RUNNING | Block Out / Lock Out | OVER | 停止计时，落盘最高分 |
| OVER | Enter | READY | 清空局面 |
| READY | — | — | 棋盘空，可显示标题 |

### 8.2 生成与结束判定

```
spawnNext():
  ensureQueue(5)
  Piece p = new Piece(queue.poll(), 0, 3, 0)   // I/O 用 x=3，其余 x=3
  if (!board.fits(p)):
      phase = OVER; return                    // Block Out
  current = p
  lockTimerMs = 0; lockResets = 0

lockPiece():
  if (current 的所有格子 y < 0):
      phase = OVER; return                    // Lock Out（完全在可见区上方）
  ... 正常锁定 ...
  if (mode == SPRINT  && lines >= goalLines): phase = OVER; won = true; return
  if (mode == ENDGAME && board.garbageRows() == 0):
      if 还有下一关: endgameStage++; reset(); 进入过场倒计时; return
      else:          phase = OVER; won = true; return
```

**残局模式的开局预置与过关推进**：`start(ENDGAME)` 在 `spawnNext()` **之前**调用
`board.seedGarbage(GameMode.endgameHolesPerRow(stage), rnd)`，从底行往上按「每行洞数」铺，
同一行的多个洞取不同列、且与上一行洞列完全不重叠。必须在 spawn 之前，
否则第一块会按空盘算落点，视觉上先出现在空盘再被压上来。
预置只写可见区底部，不碰隐藏区，因此不可能触发 Block Out。

难度轴是**实测通关率**（真实棋盘 + 贪心随机方块，每配置 60 个种子），
不取空格总数——同一个空格数下难度最多差 38 个百分点，「空格多的更难」并不成立。
空格数只保证「单调不减」当可见的辅助指标。8 关由 `GameMode.ENDGAME_STAGE_HOLES` 定义：

```java
private static final int[][] ENDGAME_STAGE_HOLES = {
        {1, 1, 1},                       // 第 1 关：3 行 3 空格（60%）
        {1, 1, 1, 1},                    // 第 2 关：4 行 4 空格（51%）
        {1, 1, 1, 1, 1},                 // 第 3 关：5 行 5 空格（35%）
        {1, 1, 1, 1, 2},                 // 第 4 关：5 行 6 空格（30%）
        {1, 1, 2, 2},                    // 第 5 关：4 行 6 空格（23%）
        {1, 1, 1, 1, 1, 1},              // 第 6 关：6 行 6 空格（21%）
        {1, 1, 1, 1, 1, 1, 1},           // 第 7 关：7 行 7 空格（18%）
        {1, 1, 1, 1, 2, 2},              // 第 8 关：6 行 8 空格（11%）
};
```

内层数组下标 0 = 最底一行，长度＝本关行数（`endgameRows`），求和＝本关空格数
（`endgameHoles`）。加洞之所以能提难：一根竖直 I 只能填一列，2 洞行必须动用两块
甚至拼形状。选档判据：末关真实通关率不低于 10%，给人类留余量；更狠的
6 行含 2 个 2 洞行只有 5%、8 行全 1 洞只有 6%，都不做关卡。

两个反直觉之处（不是 bug）：①行数不逐关递增（第 5 关 4 行、第 8 关 6 行都比前一关矮），
靠双洞行密度变难，第 5 关 4 行里 2 行是双洞（50%，8 关最高）；若改成逐关加高，
末关会被推成 8 行全 1 洞（6%），回到劝退区。②空格数只是不减，第 4/5/6 关都是 6 空格；
纯行数轴在 6→7 行处塌陷（21%→18%），要插更细的档必须动洞数，一动洞数行数就保不住单调。

清完一关（`garbageRows() == 0`）后不立刻播种，而是置 `endgameAdvancePending = true`、
`endgameTransitionMs = GameMode.ENDGAME_TRANSITION_MS`（900ms）并清空盘面。
此时 `tick()` 只递减倒计时，不生成方块、不跑重力、不计入 `playTimeMs`；
归零时才 `reset + seedGarbage(下一关每行洞数) + spawnNext()`。最后一关清空直接 `OVER`。

**出生位置**：所有方块 `x = 3`（I 因包围盒 4 宽而视觉居中）。`y = 0`。
若出生即碰撞 → Block Out。

---

## 9. 绘制

### 9.1 布局计算

```java
void layout() {
    int availW = getWidth() - 2*PAD - 2*SIDEBAR_W - 2*GAP;
    int availH = getHeight() - TOPBAR_H - HINT_H - 2*PAD;
    cell = Math.max(12, Math.min(availW / 10, availH / 20));
    boardW = cell * 10; boardH = cell * 20;
    boardX = (getWidth() - boardW) / 2;
    boardY = TOPBAR_H + (availH - boardH) / 2;
}
```

**约束**：`cell` 必须是整数，否则格子边界会出现 1px 缝隙或重叠。

### 9.2 绘制顺序

```
1. 背景（深色）
2. 棋盘底（#0d0f14）
3. 网格线（#1c2130，1px）
4. 已锁定格子
5. Ghost（半透明描边）
6. 当前方块
7. 消行动画覆盖（闪白）
8. 侧栏：Hold / Next / 统计
9. 顶部：分数
10. 遮罩（READY / PAUSED / OVER）
```

### 9.3 单个格子渲染

```
drawCell(g, px, py, cell, type):
  color = Theme.color(type)
  roundRect(px+1, py+1, cell-2, cell-2, r = cell*0.12)  填充 color
  顶部高光：白色 alpha 0.35，高度 cell*0.16
  底部暗边：黑色 alpha 0.25，高度 cell*0.16
  色盲标记：PIPS[type] 个点，黑色 alpha 0.45，半径 cell*0.06
            按圆周均布于格子中心，半径 cell*0.18
```

### 9.4 侧栏

| 区域 | 尺寸 | 内容 |
| --- | --- | --- |
| Hold | 120×80 | 单个方块，居中；已用则 alpha 0.35 |
| Next | 120×260 | 5 个方块，纵向排列，首个最亮 |
| 等级 | — | 数字，26px 粗体 |
| 消行 | — | 数字，18px |
| 连击 | — | `combo >= 2` 才显示 |

### 9.5 抗锯齿

`g.setRenderingHint(ANTIALIASING, ON)`，`TEXT_ANTIALIASING, ON`。
绘制在 `paintComponent` 内完成，不缓存 BufferedImage（棋盘最多 200 格，
直接画足够快；缓存反而增加失效逻辑的复杂度）。

---

## 10. 持久化

### 10.1 文件格式

`.highscore`：单行整数。

`.settings`：`key=value` 行格式：

```
das=167
arr=33
lockDelay=500
ghost=true
sound=true
volume=70
```

### 10.2 原子写

```java
Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
Files.writeString(tmp, content);
Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING,
           StandardCopyOption.ATOMIC_MOVE);
```

`ATOMIC_MOVE` 不被支持时（跨文件系统）回退普通 `move`，并吞掉异常。

### 10.3 容错

- 文件不存在 → 默认值。
- 解析失败 / 值越界 → 该字段用默认值，其余字段照常。
- 目录只读 → 静默忽略写入失败，游戏继续。

---

## 11. 自测用例清单

`game.SelfTest` 至少包含以下用例（每个都是可断言的纯函数调用）：

### 11.1 7-bag

| 用例 | 断言 |
| --- | --- |
| 每袋 7 种各 1 次 | 连续 700 次出块，每 7 个一袋检查 |
| 固定 seed 可复现 | 同 seed 两次生成的序列相同 |

### 11.2 SRS

| 用例 | 断言 |
| --- | --- |
| 全部 8 组偏移数量 | 每组恰好 5 个，首项 (0,0) |
| I 块贴左墙旋转 | 构造局面，旋转成功且落点符合预期 |
| T 块旋转踢墙 | 构造"T 槽"，验证选择第 3 个偏移 |
| O 块旋转 | 位置不变，仅 rot 变化 |
| 空中旋转 | 返回 true，位置仅随偏移变化 |

### 11.3 消行

| 用例 | 断言 |
| --- | --- |
| 消 1 行 | 返回 1，上方下移，顶部补空行 |
| 同时消 4 行 | 返回 4 |
| 不连续的满行 | 全部消除，空行保留 |
| 无满行 | 返回 0 |

### 11.4 计分

| 用例 | 断言 |
| --- | --- |
| 单消 100×level | |
| 四消 800×level | |
| T-Spin Double 1200×level | |
| B2B 四消 ×1.5 | 连续两次 Tetris |
| Combo 第 2 连 | +50×1×level |
| Perfect Clear | 额外奖励 |

### 11.5 T-Spin

| 用例 | 断言 |
| --- | --- |
| 3 角 + 前角 2 个 | 普通 T-Spin |
| 3 角 + 前角 1 个 | Mini |
| 2 角 | 不是 T-Spin |
| 最后动作为移动 | 不是 T-Spin |
| 非 T 块 | 不是 T-Spin |

### 11.6 锁定延迟

| 用例 | 断言 |
| --- | --- |
| 触底后 500ms 锁定 | 未到不锁，到了锁 |
| 移动重置计时 | 400ms 时移动，再等 200ms 仍未锁 |
| 重置 15 次后强制锁 | 移动 16 次后必须锁 |
| 悬空不锁 | 不触底时计时永远不累计 |

### 11.7 状态机

| 用例 | 断言 |
| --- | --- |
| 暂停不推进 | PAUSED 下多次 tick，棋盘与计时不变 |
| Block Out | 出生位被占 → OVER |
| Lock Out | 锁定在可见区上方 → OVER |
| 重开 | 分数、行数、等级归零 |

### 11.8 重力

| 用例 | 断言 |
| --- | --- |
| 单调递减 | level 1..19 的 interval 严格递减 |
| 钳制 | level 20 的 interval == 16ms |

---

## 12. 类清单与规模预估

| 文件 | 预估行数 | 说明 |
| --- | --- | --- |
| `game/PieceType.java` | 150 | 7 种 × 4 朝向坐标表 |
| `game/Piece.java` | 90 | 不可变值对象 |
| `game/Board.java` | 160 | 网格、碰撞、消行 |
| `game/SRS.java` | 130 | 两张踢墙表 + 查表 |
| `game/BagRandomizer.java` | 60 | 7-bag |
| `game/Scoring.java` | 180 | 计分、T-Spin、B2B、Combo |
| `game/Gravity.java` | 40 | 等级 → 间隔 |
| `game/GameState.java` | 694 | 组合、状态机、计时 |
| `Theme.java` | 108 | 配色、字体、色盲标记 |
| `GamePanel.java` | 886 | 绘制 + 输入 |
| `SettingsPanel.java` | 363 | FlatLaf 设置 |
| `TetrisGame.java` | 236 | 窗口、Timer、装配 |
| `AudioLoader.java` | 290 | 文件→PCM：解码/下混/重采样/前导静音裁剪/时长上限/缓存 |
| `Sfx.java` | 90 | 事件→文件名/时长上限/增益 |
| `SoundPlayer.java` | 141 | 音效 PCM → 声卡 |
| `MusicPlayer.java` | 192 | 整曲 PCM 循环流式播放 |
| `game/SelfTest.java` | 1067 | 规则内核全部用例 |
| `ui/UiSelfTest.java` | 833 | 版面/渲染/持久化/音频素材契约 |
| **合计** | **~6274** | |

---

## 13. 实现顺序（降低返工风险）

1. `PieceType` / `Piece` / `Board` —— 数据结构先立住。
2. `SRS` + 自测（踢墙表是最大风险点，先测通）。
3. `BagRandomizer` + `Gravity` + `Scoring` + 自测。
4. `GameState` + 自测（锁定延迟、状态机、T-Spin 判定）。
5. `Theme` + `GamePanel`（先用简单绘制验证能跑）。
6. `TetrisGame` 装配 + `run.sh`。
7. `SettingsPanel` + 持久化。
8. 音效。
9. 背景音乐（合成 → 流式循环播放 → 设置项与生命周期接线）。
10. 视觉打磨（动画、色盲标记）。
11. 全量自测 + 手工验收。

---

## 14. 风险与对策

| 风险 | 影响 | 对策 |
| --- | --- | --- |
| 踢墙表 y 符号写反 | 旋转行为整体错误，且难以肉眼发现 | 只在一处转换 + 自测固定用例 |
| 锁定延迟计时与重力耦合 | 暂停/软降时锁定行为异常 | 独立计时器 + 暂停时 `tick` 直接返回 |
| 高等级 gravity 值趋近 0 | 单帧无限循环卡死 | 钳制最小 16ms + 单帧移动上限 |
| 7-bag 在预览队列刷新时重复 | 预览与实际出块不一致 | 队列与 bag 单一数据源，`ensureQueue` 只从 bag 取 |
| 消行动画与逻辑不一致 | 动画期间输入错位 | 逻辑先消行，动画只影响绘制 |
| FlatLaf 加载失败 | 启动崩溃 | try-catch 回退系统 LAF |
