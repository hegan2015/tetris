package ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 偏好设置与最高分的持久化。
 *
 * <p>两个文件都落在 {@code -Dtetris.home} 指定的目录（默认当前目录），
 * 不污染用户主目录——换台机器或换个目录复制项目，存档自然跟着走。
 *
 * <p>写文件走"临时文件 + 原子替换"，避免写到一半断电留下半截 JSON/key-value
 * 导致下次启动解析失败。读文件一律容错：任何异常都退回默认值，绝不抛给 UI。
 */
public final class Settings {

    private static final String HIGHSCORE_FILE = ".highscore";
    /** 按模式分开的最高分（每行 MODE=score）。旧 .highscore 只作为马拉松的兼容回退。 */
    private static final String HIGHSCORES_FILE = ".highscores";
    private static final String SETTINGS_FILE = ".settings";

    // ---- 可配置项（默认值即需求文档 §6 的推荐值）----
    public int dasMs = 167;
    public int arrMs = 33;
    public int lockDelayMs = 500;
    public boolean ghost = true;
    public boolean sound = true;
    public int volume = 70;
    public boolean shake = false;
    /**
     * 背景音乐开关。与 {@link #sound}（音效）相互独立：有人要音效不要音乐，
     * 也有人反过来，合成一个开关两头不讨好。
     *
     * <p>默认<b>开启</b>：{@code korobeiniki} 这类本曲就是俄罗斯方块的听觉标识，
     * 默认不放会让新玩家以为"这游戏没音乐"，氛围也少一大半。想安静的人在设置
     * 面板或工具栏关掉即可，偏好会落盘，下次启动仍尊重玩家的选择。
     *
     * <p>改的只是<b>出厂初值</b>：已有 {@code .settings} 的旧存档会被原样读回，
     * 不会因为这次改动就把玩家已经关掉的音乐又打开。
     */
    public boolean music = true;
    /** 背景音乐曲目 id（对应 {@code assets/audio/<id>.mp3}）。空串或未知 id 由
     *  {@code AudioLoader.loadMusic} 兜底为默认曲目。 */
    public String musicTrack = "";
    /** 垃圾行上升挑战：开启后按间隔从底部推入垃圾行。默认关闭。 */
    public boolean garbage = false;
    /** 垃圾行上升间隔（毫秒）。 */
    public int garbageIntervalMs = 20_000;

    /** 每个操作当前绑定的键列表（Swing KeyStroke 文本）。构造时填出厂值。 */
    private final Map<KeyBindings.Action, List<String>> keys =
            new java.util.EnumMap<>(KeyBindings.Action.class);

    private final Path home;

    public Settings() {
        String dir = System.getProperty("tetris.home");
        this.home = Paths.get(dir != null && !dir.isBlank() ? dir : ".");
        resetKeys();
    }

    // ================================================================ 键位

    /** 把全部键位恢复为出厂值。 */
    public void resetKeys() {
        keys.clear();
        for (KeyBindings.Action a : KeyBindings.Action.values()) {
            keys.put(a, a.defaultKeys());
        }
    }

    /** 某操作当前绑定的键（只读副本，调用方改它不会影响设置）。 */
    public List<String> keys(KeyBindings.Action a) {
        return List.copyOf(keys.getOrDefault(a, a.defaultKeys()));
    }

    /** 把某操作重绑为单个键；空串表示忽略（不改）。 */
    public void bindKey(KeyBindings.Action a, String key) {
        if (key == null || key.isBlank()) return;
        keys.put(a, new java.util.ArrayList<>(List.of(key.trim())));
    }

    // ================================================================ 设置读写

    public void load() {
        Path f = home.resolve(SETTINGS_FILE);
        if (!Files.isReadable(f)) return;
        try {
            Map<String, String> kv = parse(Files.readString(f, StandardCharsets.UTF_8));
            dasMs = intOr(kv, "das", dasMs, 0, 1000);
            arrMs = intOr(kv, "arr", arrMs, 0, 1000);
            lockDelayMs = intOr(kv, "lockDelay", lockDelayMs, 0, 5000);
            ghost = boolOr(kv, "ghost", ghost);
            sound = boolOr(kv, "sound", sound);
            volume = intOr(kv, "volume", volume, 0, 100);
            shake = boolOr(kv, "shake", shake);
            music = boolOr(kv, "music", music);
            String mt = kv.get("musicTrack");
            if (mt != null) musicTrack = mt.trim();
            garbage = boolOr(kv, "garbage", garbage);
            garbageIntervalMs = intOr(kv, "garbageInterval", garbageIntervalMs, 1000, 120_000);
            // 键位：缺项保持出厂值；显式空值视为"恢复该项默认"
            for (KeyBindings.Action a : KeyBindings.Action.values()) {
                String v = kv.get(KeyBindings.settingKey(a));
                if (v == null || v.isBlank()) continue;
                List<String> parsed = new java.util.ArrayList<>();
                for (String s : v.split(",")) {
                    String t = s.trim();
                    if (!t.isEmpty()) parsed.add(t);
                }
                if (!parsed.isEmpty()) keys.put(a, parsed);
            }
        } catch (IOException | RuntimeException e) {
            // 文件损坏/权限不足：保持默认值。不能让一个坏文件阻止游戏启动。
        }
    }

    public void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("das=").append(dasMs).append('\n');
        sb.append("arr=").append(arrMs).append('\n');
        sb.append("lockDelay=").append(lockDelayMs).append('\n');
        sb.append("ghost=").append(ghost).append('\n');
        sb.append("sound=").append(sound).append('\n');
        sb.append("volume=").append(volume).append('\n');
        sb.append("shake=").append(shake).append('\n');
        sb.append("music=").append(music).append('\n');
        sb.append("musicTrack=").append(musicTrack).append('\n');
        sb.append("garbage=").append(garbage).append('\n');
        sb.append("garbageInterval=").append(garbageIntervalMs).append('\n');
        for (KeyBindings.Action a : KeyBindings.Action.values()) {
            sb.append(KeyBindings.settingKey(a)).append('=')
              .append(String.join(",", keys(a))).append('\n');
        }
        writeAtomically(home.resolve(SETTINGS_FILE), sb.toString());
    }

    private static Map<String, String> parse(String text) {
        Map<String, String> kv = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            kv.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        return kv;
    }

    private static int intOr(Map<String, String> kv, String key, int def, int min, int max) {
        String v = kv.get(key);
        if (v == null) return def;
        try {
            int n = Integer.parseInt(v);
            if (n < min || n > max) return def;
            return n;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean boolOr(Map<String, String> kv, String key, boolean def) {
        String v = kv.get(key);
        if (v == null) return def;
        if (v.equalsIgnoreCase("true")) return true;
        if (v.equalsIgnoreCase("false")) return false;
        return def;
    }

    // ================================================================ 最高分

    /** 马拉松模式的最高分（等价于 {@code loadHighScore(GameMode.MARATHON)}）。 */
    public int loadHighScore() {
        return loadHighScore(game.GameMode.MARATHON);
    }

    /**
     * 某个模式的最高分。
     *
     * <p>旧版本只有一个 {@code .highscore} 文件、四个模式共用：跑分模式和限时
     * 模式的成绩会互相覆盖，玩家也看不出自己残局打到哪一关。现在按模式分开存
     * {@code .highscores}；旧文件仅作为马拉松的回退，老玩家成绩不丢。
     */
    public int loadHighScore(game.GameMode m) {
        game.GameMode mode = m == null ? game.GameMode.MARATHON : m;
        Integer v = readHighScores().get(mode.name());
        if (v != null) return v;
        if (mode == game.GameMode.MARATHON) return readLegacyHighScore();
        return 0;
    }

    /** @return 是否新纪录（马拉松模式） */
    public boolean saveHighScoreIfBetter(int score) {
        return saveHighScoreIfBetter(game.GameMode.MARATHON, score);
    }

    /** 按模式比较并写入最高分。@return 是否新纪录 */
    public boolean saveHighScoreIfBetter(game.GameMode m, int score) {
        game.GameMode mode = m == null ? game.GameMode.MARATHON : m;
        java.util.Map<String, Integer> all = readHighScores();
        int best = all.getOrDefault(mode.name(),
                mode == game.GameMode.MARATHON ? readLegacyHighScore() : 0);
        if (score <= best) return false;
        all.put(mode.name(), score);
        StringBuilder sb = new StringBuilder();
        for (game.GameMode g : game.GameMode.values()) {
            Integer v = all.get(g.name());
            if (v != null) sb.append(g.name()).append('=').append(v).append('\n');
        }
        writeAtomically(home.resolve(HIGHSCORES_FILE), sb.toString());
        return true;
    }

    private int readLegacyHighScore() {
        Path f = home.resolve(HIGHSCORE_FILE);
        if (!Files.isReadable(f)) return 0;
        try {
            return Math.max(0, Integer.parseInt(Files.readString(f, StandardCharsets.UTF_8).trim()));
        } catch (IOException | NumberFormatException e) {
            return 0;   // 损坏就当没有，不崩
        }
    }

    private java.util.Map<String, Integer> readHighScores() {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        Path f = home.resolve(HIGHSCORES_FILE);
        if (!Files.isReadable(f)) return out;
        try {
            for (String line : Files.readString(f, StandardCharsets.UTF_8).split("\n")) {
                int eq = line.indexOf('=');
                if (eq <= 0) continue;
                try {
                    out.put(line.substring(0, eq).trim(),
                            Math.max(0, Integer.parseInt(line.substring(eq + 1).trim())));
                } catch (NumberFormatException ignored) {
                    // 单行损坏只跳过该行，不拖垮整个文件
                }
            }
        } catch (IOException e) {
            // 读不到就当没有，不崩
        }
        return out;
    }

    // ================================================================ 原子写

    /**
     * 先写 .tmp 再原子替换。ATOMIC_MOVE 跨文件系统可能不支持，
     * 那时退化为普通 move（仍比直接覆写好：不会留下截断的旧文件）。
     */
    private static void writeAtomically(Path target, String content) {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            // 目录只读等：静默失败。设置丢失不应影响游戏可玩性。
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // 清理失败也无所谓
            }
        }
    }

    // ================================================================ 恢复默认

    public void resetToDefaults() {
        dasMs = 167;
        arrMs = 33;
        lockDelayMs = 500;
        ghost = true;
        sound = true;
        volume = 70;
        shake = false;
        music = true;
        musicTrack = "";
        garbage = false;
        garbageIntervalMs = 20_000;
        resetKeys();
    }

    public Path home() {
        return home;
    }

    /**
     * 解析出当前选中的曲目。
     *
     * <p>空串或未知 id 一律兜底为默认曲目：{@code .settings} 是用户可手改的纯文本，
     * 写错一个字母不该让游戏开局没有音乐，更不该抛异常。
     */
    public String musicTrackOrDefault() {
        String id = musicTrack == null ? "" : musicTrack.trim();
        if (id.isEmpty()) return audio.AudioLoader.DEFAULT_TRACK;
        // 素材被删掉后老存档里会留下不存在的 id：此时必须回落默认曲目，
        // 否则设置面板的下拉框没有任何一项被选中，显示为空白。
        for (String t : audio.AudioLoader.listMusicTracks()) {
            if (t.equals(id)) return id;
        }
        return audio.AudioLoader.DEFAULT_TRACK;
    }

    /**
     * 把某动作改绑为单个新主键。
     *
     * <p>只保留一个键而不是追加：玩家点「改键」的意图是"换成这个"，
     * 追加会留下旧键继续误触，反而更乱。
     */
    public void setPrimaryKey(KeyBindings.Action a, String key) {
        bindKey(a, key);
    }

    /** 找出已经占用该键的动作（用于改键时提示冲突），没有则返回 null。 */
    public KeyBindings.Action actionUsing(String key, KeyBindings.Action ignore) {
        for (KeyBindings.Action a : KeyBindings.Action.values()) {
            if (a == ignore) continue;
            if (keys(a).contains(key)) return a;
        }
        return null;
    }
}
