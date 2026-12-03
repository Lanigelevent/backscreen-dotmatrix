package com.amoo.backscreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 体感俄罗斯方块游戏引擎：纯 Java，无 Android 依赖。
 * 由 FrameService 在游戏模式下驱动，背屏直接显示游戏画面。
 *
 * 操控方式（手机平放，背屏朝上）：
 *   左右倾斜 → 方块左右移动
 *   前倾（顶部向下压）→ 顺时针旋转
 *   后仰（顶部向上抬）→ 逆时针旋转
 */
public class TetrisGame {

    /** 游戏逻辑格子宽高（每格渲染为 CELL×CELL 点阵块） */
    public static final int BW = 8, BH = 10;
    /** 每个游戏格对应的点阵边长 */
    public static final int CELL = 2;
    /** 边界线所在的点阵行 */
    public static final int BORDER_Y = BH * CELL;
    /** 点阵屏物理尺寸 */
    static final int MW = 17, MH = 23;

    /** 7 种方块 × 4 旋转态（SRS 风格全旋转），O 四态同形 */
    static final int[][][] SH = {
        // I
        {{0,1},{1,1},{2,1},{3,1}}, {{2,0},{2,1},{2,2},{2,3}}, {{0,2},{1,2},{2,2},{3,2}}, {{1,0},{1,1},{1,2},{1,3}},
        // O
        {{1,0},{2,0},{1,1},{2,1}}, {{1,0},{2,0},{1,1},{2,1}}, {{1,0},{2,0},{1,1},{2,1}}, {{1,0},{2,0},{1,1},{2,1}},
        // T
        {{1,0},{0,1},{1,1},{2,1}}, {{1,0},{1,1},{2,1},{1,2}}, {{0,1},{1,1},{2,1},{1,2}}, {{1,0},{0,1},{1,1},{1,2}},
        // L
        {{0,0},{0,1},{0,2},{1,2}}, {{0,0},{1,0},{2,0},{0,1}}, {{0,0},{1,0},{1,1},{1,2}}, {{2,0},{0,1},{1,1},{2,1}},
        // J
        {{1,0},{1,1},{0,2},{1,2}}, {{0,0},{0,1},{1,1},{2,1}}, {{0,0},{1,0},{0,1},{0,2}}, {{0,0},{1,0},{2,0},{2,1}},
        // S
        {{1,0},{2,0},{0,1},{1,1}}, {{0,0},{0,1},{1,1},{1,2}}, {{1,1},{2,1},{0,2},{1,2}}, {{0,0},{1,0},{1,1},{2,1}},
        // Z
        {{0,0},{1,0},{1,1},{2,1}}, {{1,0},{0,1},{1,1},{0,2}}, {{0,1},{1,1},{1,2},{2,2}}, {{2,0},{1,1},{2,1},{1,2}},
    };

    /** 各类型亮度（最亮 200 < 边界 255，确保边界和方块有明显明暗区分） */
    static final int[] TYPE_BRIGHT = {200, 180, 160, 140, 120, 100, 80};
    /** 落点预测虚影（ghost）亮度：低于最暗锁定块(80)，在 MiniLED 上读作暗淡轮廓 */
    static final int GHOST_BRIGHT = 50;
    /** 锁延迟预警亮度：方块落底等待锁定期间闪烁（255↔LOCK_WARN_BRIGHT），低于最暗锁定块(80)以作区分 */
    static final int LOCK_WARN_BRIGHT = 70;

    /** 3×5 像素数字字体 0-9（每行 3 位 bitmask） */
    public static final int[][] DIGIT_FONT = {
        {7, 5, 5, 5, 7}, {2, 6, 2, 2, 7}, {7, 1, 7, 4, 7},
        {7, 1, 7, 1, 7}, {5, 5, 7, 1, 1}, {7, 4, 7, 1, 7},
        {7, 4, 7, 5, 7}, {7, 1, 2, 2, 2}, {7, 5, 7, 5, 7}, {7, 5, 7, 1, 7},
    };

    public int[][] board;          // BH × BW，0=空，>0=锁定块（值=亮度）
    public int curType, curRot, curX, curY;
    public boolean over;
    public int lines, score, level;
    public int bestScore = 0;          // 历史最高分（每局开局由 FrameService 从 Prefs 载入）
    public boolean newRecord = false;  // 本局是否刷新了最高分
    public int fallInterval;
    /** 消行闪烁：>0 时渲染闪烁帧，递减到 0 时真正坍缩 */
    public int flashTimer = 0;
    private List<Integer> pendingClear = new ArrayList<Integer>();
    public int nextType;
    public int tickCount = 0;          // 节拍计数器：锁延迟闪烁的相位基准（render 读取）

    // ---- 7-bag 随机器：每个 bag 内 7 种方块各出现一次（洗牌），保证出块公平 ----
    private int[] bag = new int[7];
    private int bagIdx = 7;   // 初始置满 → 首次取用即 refill

    // ---- 锁延迟（lock delay）：方块落底后不立即锁定，给体感玩家滑动/旋转时间 ----
    static final int LOCK_DELAY_TICKS = 3;      // 落底后需再经 N 个节拍才锁定
    static final int LOCK_RESET_BUDGET = 15;    // 单次方块最多因移动/旋转重置锁延迟的次数
    int lockTimer = 0;
    int lockResets = LOCK_RESET_BUDGET;

    Random rnd;

    public TetrisGame() { this(System.nanoTime()); }

    public TetrisGame(long seed) {
        board = new int[BH][BW];
        rnd = new Random(seed);
        over = false;
        lines = 0;
        score = 0;
        level = 0;
        fallInterval = 600;
        nextType = bagNext();   // 预取"下一个"，spawn 时再取一个，序列连续
        spawn();
    }

    /** 重新填满并洗牌 bag（Fisher-Yates），保证每个 bag 内 7 种方块各一次 */
    private void refillBag() {
        for (int i = 0; i < 7; i++) bag[i] = i;
        for (int i = 6; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = bag[i]; bag[i] = bag[j]; bag[j] = t;
        }
        bagIdx = 0;
    }

    /** 取 bag 中的下一个方块类型（bag 用尽自动 refill） */
    private int bagNext() {
        if (bagIdx >= 7) refillBag();
        return bag[bagIdx++];
    }

    void spawn() {
        curType = nextType;
        nextType = bagNext();
        curRot = 0;
        lockTimer = 0;
        lockResets = LOCK_RESET_BUDGET;
        int[][] sh = shape();
        int maxDx = 0;
        for (int[] c : sh) maxDx = Math.max(maxDx, c[0]);
        curX = (BW - maxDx - 1) / 2;
        curY = -1;
        if (collides(curX, curY)) over = true;
    }

    int[][] shape() { return shape(curType, curRot); }

    static int[][] shape(int type, int rot) { return SH[type * 4 + (rot % 4)]; }

    /** 平移：dx = -1 左 / +1 右。返回是否成功。
     *  synchronized：体感模式下传感器线程与主控 tick 线程会并发访问棋盘状态，
     *  序列化所有公共读写入口，杜绝竞态（撕裂读 / 越界 / 丢失移动）。 */
    public synchronized boolean tryMove(int dx) {
        if (over) return false;
        if (!collides(curX + dx, curY)) { curX += dx; resetLockIfGrounded(); return true; }
        return false;
    }

    /** 旋转：切到下一个旋转态（0→1→2→3→0）。返回是否成功。 */
    public synchronized boolean tryRotate() {
        if (over) return false;
        int newRot = (curRot + 1) % 4;
        // wall kick：依次尝试原位 / 左右 1 格 / 上 1 格 / 左右 2 格
        int[][] kicks = {{0,0},{-1,0},{1,0},{0,-1},{-2,0},{2,0}};
        for (int[] k : kicks) {
            if (!collides(curX + k[0], curY + k[1], newRot)) {
                curX += k[0]; curY += k[1]; curRot = newRot;
                resetLockIfGrounded();
                return true;
            }
        }
        return false;
    }

    /** 成功移动/旋转后，若已落底则复位锁延迟计时（带次数预算，防止无限拖延）；空中移动不消耗预算。 */
    private void resetLockIfGrounded() {
        if (collides(curX, curY + 1)) {     // 已落底才享受锁延迟重置
            if (lockResets > 0) { lockTimer = 0; lockResets--; }
        }
    }

    /** 指定方向旋转：dir>0 顺时针(curRot+1)，dir<0 逆时针(curRot+3)。wall kick 与 tryRotate 一致。
     *  供体感双向旋转使用（前倾顺时针 / 后仰逆时针）。synchronized 见 tryRotate 注释。 */
    public synchronized boolean tryRotateDir(int dir) {
        if (over) return false;
        int newRot = (curRot + (dir > 0 ? 1 : 3)) % 4;
        int[][] kicks = {{0,0},{-1,0},{1,0},{0,-1},{-2,0},{2,0}};
        for (int[] k : kicks) {
            if (!collides(curX + k[0], curY + k[1], newRot)) {
                curX += k[0]; curY += k[1]; curRot = newRot;
                resetLockIfGrounded();
                return true;
            }
        }
        return false;
    }

    /** 结算：若本局得分超过历史最佳则更新 bestScore 并标记 newRecord。synchronized 见 tryMove 注释。 */
    public synchronized void commitBest() {
        newRecord = score > bestScore;
        if (newRecord) bestScore = score;
    }

    /** 游戏节拍。返回 false = game over。synchronized 见 tryMove 注释。 */
    public synchronized boolean tick() {
        if (over) return false;
        tickCount++;

        // 消行闪烁阶段：仅作高亮叠加层，当前方块照常下落；闪烁结束再真正消除 + 坍缩
        if (flashTimer > 0) {
            flashTimer--;
            if (!collides(curX, curY + 1)) {
                curY++;
            }
            if (flashTimer == 0) {
                for (int y : pendingClear)
                    for (int x = 0; x < BW; x++) board[y][x] = 0;
                collapseRows(pendingClear);
                pendingClear.clear();
            }
            return true;
        }

        if (!collides(curX, curY + 1)) {
            curY++;
            lockTimer = 0;          // 成功下落 → 复位锁延迟计时
            return true;
        }
        // 着陆：进入锁延迟，给玩家滑动/旋转时间，不再落底即锁
        lockTimer++;
        if (lockTimer < LOCK_DELAY_TICKS) {
            return true;            // 锁延迟未到，等待（期间玩家可移动/旋转）
        }
        // 锁延迟耗尽 → 锁定
        lockPiece();
        // 单次全盘扫描：统计已满行并收集到 pendingClear（不再 detectLines + findPendingClear 两遍扫）
        int cleared = scanFullRows();
        if (cleared > 0) {
            lines += cleared;
            // 标准消行计分：1/2/3/4 行 = 100/300/500/800 × (level+1)
            int[] LINE_BASE = {0, 100, 300, 500, 800};
            int lc = Math.min(cleared, 4);   // 单块最多消 4 行；防御性夹紧，异常棋盘不致越界崩溃
            score += LINE_BASE[lc] * (level + 1);
            level = lines / 10;     // 每消 10 行升一级
            fallInterval = Math.max(120, 600 - level * 35);  // 难度曲线：逐级加速，下限 120ms
            flashTimer = 2;          // 仅高亮，不再阻塞生成
            spawn();                 // 立即生成下一个方块，消除与下落解耦
            return true;
        }
        spawn();
        return !over;
    }

    /** 单次全盘扫描：把已满行加入 pendingClear 并返回其数量。tick 消行路径与 findPendingClear 共用，避免重复扫描。 */
    int scanFullRows() {
        pendingClear.clear();
        int cleared = 0;
        for (int y = BH - 1; y >= 0; y--) {
            boolean full = true;
            for (int x = 0; x < BW; x++) if (board[y][x] == 0) { full = false; break; }
            if (full) { pendingClear.add(y); cleared++; }
        }
        return cleared;
    }

    void collapseRows(List<Integer> rows) {
        for (int i = rows.size() - 1; i >= 0; i--) {
            int row = rows.get(i);
            for (int y = row; y > 0; y--) board[y] = board[y - 1];
            board[0] = new int[BW];
        }
    }

    /** 已填满待消除的行数（不修改其他状态；测试与 scanFullRows 分离以保持无副作用）。 */
    int detectLines() {
        int cleared = 0;
        for (int y = BH - 1; y >= 0; y--) {
            boolean full = true;
            for (int x = 0; x < BW; x++) if (board[y][x] == 0) { full = false; break; }
            if (full) cleared++;
        }
        return cleared;
    }

    /** 收集待消除行到 pendingClear（测试用；返回数量）。 */
    int findPendingClear() { return scanFullRows(); }

    void lockPiece() {
        int[][] sh = shape();
        for (int[] c : sh) {
            int bx = curX + c[0], by = curY + c[1];
            if (by >= 0 && by < BH && bx >= 0 && bx < BW)
                board[by][bx] = TYPE_BRIGHT[curType];
        }
    }

    boolean collides(int px, int py) { return collides(px, py, curRot); }

    boolean collides(int px, int py, int rot) {
        int[][] sh = shape(curType, rot);
        for (int[] c : sh) {
            int bx = px + c[0], by = py + c[1];
            if (bx < 0 || bx >= BW || by >= BH) return true;
            if (by >= 0 && board[by][bx] > 0) return true;
        }
        return false;
    }

    /**
     * 落点预测（ghost）：当前方块在保持 curX / curRot 不变下，持续下落可到达的 resting Y。
     * 渲染层据此绘制暗淡虚影，帮助倾斜操控下预判落位（这是倾斜/陀螺仪控制最关键的精度补偿）。
     * 返回恒 >= curY；若已贴底则与 curY 相同（调用方据此跳过虚影）。synchronized 见 tryMove 注释。
     */
    public synchronized int ghostY() {
        if (over || collides(curX, curY)) return curY;
        int y = curY;
        while (!collides(curX, y + 1)) y++;
        return y;
    }

    /**
     * 下落方块当前应绘制的亮度。
     * 锁延迟窗口内（已落底且 lockTimer>0）闪烁预警：255↔LOCK_WARN_BRIGHT，给体感玩家明确的"即将锁定"信号；
     * 其余情况（下落中/空中）保持全亮 255。synchronized 见 tryMove 注释。
     */
    public synchronized int activeBrightness() {
        if (!over && collides(curX, curY + 1) && lockTimer > 0)
            return (tickCount & 1) == 0 ? 255 : LOCK_WARN_BRIGHT;
        return 255;
    }

    /** 将游戏格 (gx,gy) 渲染为 CELL×CELL 点阵块 */
    private void drawCell(int[] f, int gx, int gy, int bright) {
        for (int dy = 0; dy < CELL; dy++)
            for (int dx = 0; dx < CELL; dx++) {
                int mx = gx * CELL + dx, my = gy * CELL + dy;
                if (mx >= 0 && mx < MW && my >= 0 && my < MH)
                    f[my * MW + mx] = bright;
            }
    }

    /** 渲染当前画面到 17×23 点阵。synchronized：与 tick 互斥，避免读棋盘时恰遇坍缩/锁定写入。
     *  每个游戏格 = CELL×CELL 点阵块。
     *  底部边界线（y = BORDER_Y）亮度 255，与方块最亮 200 明显区分。 */
    public synchronized int[] render() {
        int[] f = new int[MW * MH];
        // 锁定块
        for (int gy = 0; gy < BH; gy++)
            for (int gx = 0; gx < BW; gx++)
                if (board[gy][gx] > 0) drawCell(f, gx, gy, board[gy][gx]);
        // 底部边界线：亮度 255
        for (int x = 0; x < MW; x++) f[BORDER_Y * MW + x] = 255;
        // 边界线以下全暗
        for (int y = BORDER_Y + 1; y < MH; y++)
            for (int x = 0; x < MW; x++) f[y * MW + x] = 0;
        // 下落方块（消行闪烁期间也照常显示，消除与下落解耦，画面不再冻结）
        if (!over) {
            int act = activeBrightness();   // 锁延迟窗口内闪烁预警
            int[][] sh = shape();
            for (int[] c : sh) {
                int bx = curX + c[0], by = curY + c[1];
                if (bx >= 0 && bx < BW && by >= 0 && by < BH)
                    drawCell(f, bx, by, act);
            }
        }
        // 落点预测虚影（ghost）：仅当落点低于当前方块时绘制暗淡轮廓，消除倾斜操控下的落位盲点
        if (!over) {
            int gy = ghostY();
            if (gy > curY) {
                int[][] sh = shape();
                for (int[] c : sh) {
                    int bx = curX + c[0], by = gy + c[1];
                    if (bx >= 0 && bx < BW && by >= 0 && by < BH)
                        drawCell(f, bx, by, GHOST_BRIGHT);
                }
            }
        }
        // 消行闪烁高亮（覆盖层）：把待消除行整行点亮
        if (flashTimer > 0) {
            for (int gy : pendingClear)
                for (int gx = 0; gx < BW; gx++)
                    drawCell(f, gx, gy, 255);
        }
        return f;
    }
}
