package audio;

/**
 * 游戏音效事件。
 *
 * <p>每个事件对应 {@code assets/audio/sfx/} 下的一个音频文件，
 * 文件名由 {@link #file()} 给出。加载与解码交给 {@link AudioLoader}，
 * 播放交给 {@link SoundPlayer}。
 */
public enum Sfx {
    MOVE("move"),
    ROTATE("rotate"),
    /** 方块落地（未消行）的闷响。 */
    LOCK("lock"),
    /** 软降的极短点击，音量压得很低——软降是高频事件。 */
    SOFT_DROP("soft_drop"),
    CLEAR_1("clear_1"),
    CLEAR_2("clear_2"),
    CLEAR_3("clear_3"),
    CLEAR_4("clear_4"),
    TSPIN("tspin"),
    LEVEL_UP("level_up"),
    HOLD("hold"),
    HARD_DROP("hard_drop"),
    /** 失败音。与 {@link #WIN} 严格区分。 */
    GAME_OVER("game_over"),
    /** 达成模式目标（Sprint 消满 / Ultra 到点）。 */
    WIN("win");

    private final String base;

    Sfx(String base) {
        this.base = base;
    }

    /** 不带扩展名的文件名，如 {@code "clear_4"}。 */
    public String file() {
        return base;
    }

    /**
     * 该音效最多播放多久（毫秒）。
     *
     * <p>原始素材是完整的游戏音效，时长 0.24~8.4 秒；直接播会让高频事件
     * （移动、软降）糊成一片。这里按"听到就是知道了"的原则裁剪，
     * 越高频的事件裁得越短。裁剪点之后会加淡出，不会有爆音。
     */
    public int maxMillis() {
        return switch (this) {
            case MOVE, SOFT_DROP -> 110;
            case ROTATE -> 140;
            case LOCK -> 200;
            case HOLD -> 220;
            case HARD_DROP -> 240;
            case CLEAR_1 -> 260;
            case CLEAR_2 -> 320;
            case CLEAR_3 -> 420;
            case CLEAR_4 -> 560;
            case TSPIN -> 520;
            case LEVEL_UP -> 460;
            case GAME_OVER -> 900;
            case WIN -> 900;
        };
    }

    /**
     * 该音效的相对音量（0~1），在素材自身音量之上再乘一次。
     *
     * <p>素材来自同一素材库但响度不一，这里做一次平衡：
     * 高频、信息量低的事件压低，低频、重要的事件抬高。
     */
    public double gain() {
        return switch (this) {
            case MOVE -> 0.35;
            case SOFT_DROP -> 0.25;
            case ROTATE -> 0.50;
            case LOCK -> 0.65;
            case HOLD -> 0.55;
            case HARD_DROP -> 0.80;
            case CLEAR_1 -> 0.70;
            case CLEAR_2 -> 0.75;
            case CLEAR_3 -> 0.80;
            case CLEAR_4 -> 0.85;
            case TSPIN -> 0.85;
            case LEVEL_UP -> 0.80;
            case GAME_OVER -> 0.85;
            case WIN -> 0.85;
        };
    }
}
