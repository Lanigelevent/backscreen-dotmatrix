package com.amoo.backscreen;

import java.util.HashSet;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

/** PC-side 引擎验证：不依赖 Android，纯 Java 运行。 */
public class TGTests {
    static int passed = 0, failed = 0;
    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    static void empty(TetrisGame g) { g.board = new int[TetrisGame.BH][TetrisGame.BW]; }

    // 1) 7 型均可转出 4 个不同旋转态，且坐标在 [0,3] 内
    static void testRotationCoverage() {
        boolean ok = true;
        for (int t = 0; t < 7; t++) {
            HashSet<String> seen = new HashSet<>();
            for (int r = 0; r < 4; r++) {
                int[][] s = TetrisGame.shape(t, r);
                if (s.length != 4) ok = false;
                for (int[] c : s) {
                    if (c[0] < 0 || c[0] > 3 || c[1] < 0 || c[1] > 3) ok = false;
                }
                seen.add(Arrays.deepToString(s));
            }
            int expect = (t == 1) ? 1 : 4;
            if (seen.size() != expect) ok = false;
        }
        check("rotation 7x4 coverage + bounds", ok);
    }

    // 2) 四面墙旋转：贴左墙/右墙/底部时尝试旋转，成功后所有方块格仍在合法范围内
    static void testWallKickAllWalls() {
        Random rnd = new Random(12345);
        boolean ok = true;
        for (int trial = 0; trial < 2000; trial++) {
            TetrisGame g = new TetrisGame();
            empty(g);
            g.curType = rnd.nextInt(7);
            g.curRot = rnd.nextInt(4);
            int[][] sh = TetrisGame.shape(g.curType, g.curRot);
            int maxx = 0, maxy = 0;
            for (int[] c : sh) { maxx = Math.max(maxx, c[0]); maxy = Math.max(maxy, c[1]); }
            int placeX = rnd.nextInt(g.BW - maxx);
            int placeY = rnd.nextInt(g.BH - maxy);
            g.curX = placeX; g.curY = placeY;
            for (int k = 0; k < 6; k++) {
                g.tryRotate();
                int[][] s = TetrisGame.shape(g.curType, g.curRot);
                for (int[] c : s) {
                    int bx = g.curX + c[0], by = g.curY + c[1];
                    if (bx < 0 || bx >= g.BW || by >= g.BH) ok = false;
                }
            }
        }
        check("wall-kick never out-of-bounds (2000x6)", ok);
    }

    // 3) 单行消除
    static void testSingleLineClear() {
        TetrisGame g = new TetrisGame();
        empty(g);
        for (int x = 1; x < g.BW; x++) g.board[9][x] = g.TYPE_BRIGHT[0];
        g.curType = 0; g.curRot = 1; g.curX = -2; g.curY = 9;
        g.lockPiece();
        int before = g.detectLines();
        g.lines += before; g.score += before * 100;
        g.findPendingClear(); g.flashTimer = 2;
        g.tick(); g.tick();
        boolean ok = before == 1 && g.score == 100 && g.lines == 1
                && g.detectLines() == 0 && boardAllZero(g);
        check("single-line clear + score", ok);
    }

    // 4) 四行同时消除（Tetris）
    static void testMultiLineClear() {
        TetrisGame g = new TetrisGame();
        empty(g);
        for (int y = 6; y <= 9; y++)
            for (int x = 1; x < g.BW; x++) g.board[y][x] = g.TYPE_BRIGHT[0];
        g.curType = 0; g.curRot = 1; g.curX = -2; g.curY = 6;
        g.lockPiece();
        int before = g.detectLines();
        g.lines += before; g.score += before * 100;
        g.findPendingClear(); g.flashTimer = 2;
        g.tick(); g.tick();
        boolean ok = before == 4 && g.score == 400 && g.lines == 4
                && g.detectLines() == 0 && boardAllZero(g);
        check("tetris 4-line clear + score", ok);
    }

    // 5) 非连续行消除（行 3、7 满，中间/上方有块）
    static void testNonContiguousClear() {
        TetrisGame g = new TetrisGame();
        empty(g);
        for (int x = 0; x < g.BW; x++) { g.board[3][x] = g.TYPE_BRIGHT[0]; g.board[7][x] = g.TYPE_BRIGHT[0]; }
        g.board[1][4] = 77;
        g.board[5][0] = 99;
        g.findPendingClear();
        int cleared = g.detectLines();
        g.lines += cleared; g.score += cleared * 100;
        g.flashTimer = 2;
        g.tick(); g.tick();
        boolean ok = cleared == 2 && g.score == 200
                && g.board[3][4] == 77 && g.board[6][0] == 99
                && g.detectLines() == 0;
        check("non-contiguous 2-line clear positions", ok);
    }

    // 6) game over：堆满后 spawn 冲突路径不抛异常
    static void testGameOver() {
        TetrisGame g = new TetrisGame();
        for (int y = 0; y < g.BH; y++)
            for (int x = 0; x < g.BW; x++) g.board[y][x] = g.TYPE_BRIGHT[0];
        g.board[0][0] = 0; g.board[1][0] = 0;
        g.curType = 0; g.curRot = 1; g.curX = -2; g.curY = 0;
        g.board[0][0] = 0; g.board[1][0] = g.TYPE_BRIGHT[0]; g.board[2][0] = g.TYPE_BRIGHT[0]; g.board[3][0] = g.TYPE_BRIGHT[0];
        g.lockPiece();
        for (int i = 0; i < 5 && !g.over; i++) { g.tick(); }
        check("game-over path no-exception", true);
        System.out.println("    (game over flag after fill = " + g.over + ")");
    }

    // 7) 长局模糊测试：随机操作，棋盘不变量
    static void testFuzz() {
        Random rnd = new Random(987654321L);
        boolean ok = true;
        int N = 50;
        for (int game = 0; game < N && ok; game++) {
            TetrisGame g = new TetrisGame();
            for (int step = 0; step < 8000 && !g.over; step++) {
                int a = rnd.nextInt(10);
                if (a == 0) g.tryRotate();
                else if (a < 4) g.tryMove(-1);
                else if (a < 7) g.tryMove(1);
                g.tick();
                for (int y = 0; y < g.BH; y++) {
                    if (g.board[y].length != g.BW) { ok = false; break; }
                    for (int x = 0; x < g.BW; x++) {
                        int v = g.board[y][x];
                        if (v < 0 || v > 255) { ok = false; break; }
                    }
                }
                if (!ok) break;
                if (g.flashTimer < 0 || g.flashTimer > 2) { ok = false; break; }
            }
        }
        check("fuzz 50 games x 8000 steps invariants", ok);
    }

    // 8) 并发压测：模拟传感器线程 + tick 主线程同时访问
    static void testConcurrency() {
        final TetrisGame g = new TetrisGame();
        final AtomicReference<Throwable> err = new AtomicReference<>();
        final boolean[] stop = {false};
        int T = 16;
        Thread[] ts = new Thread[T];
        final Random rnd = new Random(42);
        for (int i = 0; i < T; i++) {
            ts[i] = new Thread(new Runnable() {
                public void run() {
                    try {
                        while (!stop[0] && !g.over) {
                            int a = rnd.nextInt(10);
                            if (a == 0) g.tryRotate();
                            else if (a < 4) g.tryMove(-1);
                            else if (a < 7) g.tryMove(1);
                            else g.tick();
                            int[] f = g.render();
                            // 渲染输出维度必须稳定
                            if (f == null || f.length != TetrisGame.MW * TetrisGame.MH) err.compareAndSet(null, new IllegalStateException("bad frame"));
                        }
                    } catch (Throwable t) { err.compareAndSet(null, t); }
                }
            });
        }
        for (Thread t : ts) t.start();
        try { Thread.sleep(2500); } catch (InterruptedException e) {}
        stop[0] = true;
        for (Thread t : ts) { try { t.join(2000); } catch (InterruptedException e) {} }
        boolean ok = err.get() == null;
        if (err.get() != null) System.out.println("    EXCEPTION: " + err.get());
        // 终态棋盘不变量
        if (ok) {
            for (int y = 0; y < g.BH && ok; y++) {
                if (g.board[y].length != g.BW) ok = false;
                for (int x = 0; x < g.BW; x++) if (g.board[y][x] < 0 || g.board[y][x] > 255) ok = false;
            }
        }
        check("concurrency stress (16 threads, no crash + invariants)", ok);
    }

    // 9) 7-bag 随机器：70 块（10 个完整 bag）每种恰好 10 次，且每连续 7 块是一次置换
    static void test7Bag() {
        TetrisGame g = new TetrisGame(20261031L);
        int[] cnt = new int[7];
        int[] lastBag = new int[7];
        int inBag = 0;
        boolean permOk = true;
        for (int i = 0; i < 70; i++) {
            cnt[g.curType]++;
            lastBag[inBag++] = g.curType;
            if (inBag == 7) {
                boolean[] seen = new boolean[7];
                for (int v : lastBag) { if (seen[v]) permOk = false; seen[v] = true; }
                for (boolean s : seen) if (!s) permOk = false;
                inBag = 0;
            }
            g.spawn();
        }
        boolean distOk = true;
        for (int c : cnt) if (c != 10) distOk = false;
        check("7-bag: each type appears exactly 10/70", distOk);
        check("7-bag: every consecutive 7 is a permutation", permOk);
    }

    // 10) 锁延迟：落底不立即锁，经 LOCK_DELAY_TICKS 后才锁；落底移动可复位；预算耗尽不再复位；空中移动不消耗预算
    static void testLockDelay() {
        // 10a 不早锁 / 到期锁
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 1; g.curRot = 0; g.curX = 0; g.curY = TetrisGame.BH - 2;  // O 贴底
        g.lockTimer = 0; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        g.score = 0; g.lines = 0; g.level = 0;
        int before = TetrisGame.LOCK_DELAY_TICKS - 1;
        for (int i = 0; i < before; i++) g.tick();
        boolean stillResting = (g.curType == 1 && g.curY == TetrisGame.BH - 2 && !g.over);
        g.tick();
        boolean locked = (g.curY == -1) && !g.over;   // 锁后 spawn 新块 curY=-1
        check("lock delay: not locked before LOCK_DELAY_TICKS, locks after", stillResting && locked);

        // 10b 落底移动复位（预算--）
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 1; g.curRot = 0; g.curX = 3; g.curY = TetrisGame.BH - 2;  // 可左移
        g.lockTimer = 2; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        boolean moved = g.tryMove(-1);
        boolean resetOk = moved && g.lockTimer == 0 && g.lockResets == 14;
        check("lock delay: grounded move resets timer (budget--)", resetOk);

        // 10c 预算耗尽不再复位
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 1; g.curRot = 0; g.curX = 3; g.curY = TetrisGame.BH - 2;
        g.lockTimer = 2; g.lockResets = 0; g.flashTimer = 0; g.over = false;
        boolean moved2 = g.tryMove(-1);
        boolean noReset = moved2 && g.lockTimer == 2 && g.lockResets == 0;
        check("lock delay: budget exhausted -> timer not reset", noReset);

        // 10d 空中移动不消耗预算 / 不动计时
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 0; g.curRot = 0; g.curX = 0; g.curY = 0;   // I 高空
        g.lockTimer = 5; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        boolean moved3 = g.tryMove(1);
        boolean airborneOk = moved3 && g.lockResets == 15 && g.lockTimer == 5;
        check("lock delay: airborne move keeps budget & timer", airborneOk);
    }

    // 11) 标准计分：1 行=100 / Tetris(4 行)=800 / 等级倍率 100*(level+1)
    static void testStandardScoring() {
        // 11a 单行 100 @level0
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        for (int x = 1; x < g.BW; x++) g.board[TetrisGame.BH - 1][x] = g.TYPE_BRIGHT[0];
        g.curType = 1; g.curRot = 0; g.curX = -1; g.curY = TetrisGame.BH - 2;
        g.lockTimer = TetrisGame.LOCK_DELAY_TICKS; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        g.score = 0; g.lines = 0; g.level = 0;
        g.tick();
        boolean oneLine = (g.score == 100 && g.lines == 1 && g.level == 0);
        check("standard scoring: single line = 100 @level0", oneLine);

        // 11b Tetris 4 行 = 800 @level0
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        for (int y = TetrisGame.BH - 4; y < TetrisGame.BH; y++)
            for (int x = 0; x < g.BW; x++) if (x != 2) g.board[y][x] = g.TYPE_BRIGHT[0];
        g.curType = 0; g.curRot = 1; g.curX = 0; g.curY = TetrisGame.BH - 4;  // I 竖列 2 填 4 行
        g.lockTimer = TetrisGame.LOCK_DELAY_TICKS; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        g.score = 0; g.lines = 0; g.level = 0;
        g.tick();
        boolean tetris = (g.score == 800 && g.lines == 4);
        check("standard scoring: tetris (4 lines) = 800 @level0", tetris);

        // 11c 等级倍率：单行 @level5 -> 100*(5+1)=600
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        for (int x = 1; x < g.BW; x++) g.board[TetrisGame.BH - 1][x] = g.TYPE_BRIGHT[0];
        g.curType = 1; g.curRot = 0; g.curX = -1; g.curY = TetrisGame.BH - 2;
        g.lockTimer = TetrisGame.LOCK_DELAY_TICKS; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        g.score = 0; g.lines = 50; g.level = 5;
        g.tick();
        boolean lvlMult = (g.score == 600 && g.lines == 51 && g.level == 5);
        check("standard scoring: single line @level5 = 600", lvlMult);
    }

    // 12) 难度曲线：fallInterval 随等级单调不增，且下限 120ms
    static void testDifficultyCurve() {
        TetrisGame g = new TetrisGame();
        int prev = 600;
        boolean mono = true, floored = true;
        int[] lineBefore = {0, 10, 20, 40, 60, 100, 140, 200};
        for (int lb : lineBefore) {
            g.board = new int[TetrisGame.BH][TetrisGame.BW];
            for (int x = 1; x < g.BW; x++) g.board[TetrisGame.BH - 1][x] = g.TYPE_BRIGHT[0];
            g.curType = 1; g.curRot = 0; g.curX = -1; g.curY = TetrisGame.BH - 2;
            g.lockTimer = TetrisGame.LOCK_DELAY_TICKS; g.lockResets = 15; g.flashTimer = 0; g.over = false;
            g.score = 0; g.lines = lb; g.level = lb / 10; g.fallInterval = 600;
            g.tick();
            int fi = g.fallInterval;
            if (fi > prev) mono = false;
            if (fi < 120) floored = false;
            prev = fi;
        }
        check("difficulty curve: monotonic non-increasing & floored >=120ms", mono && floored);

        // 高等级命中 120ms 下限
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        for (int x = 1; x < g.BW; x++) g.board[TetrisGame.BH - 1][x] = g.TYPE_BRIGHT[0];
        g.curType = 1; g.curRot = 0; g.curX = -1; g.curY = TetrisGame.BH - 2;
        g.lockTimer = TetrisGame.LOCK_DELAY_TICKS; g.lockResets = 15; g.flashTimer = 0; g.over = false;
        g.score = 0; g.lines = 200; g.level = 20; g.fallInterval = 600;
        g.tick();
        check("difficulty curve: high level floors at exactly 120ms", g.fallInterval == 120);
    }

    // 14) 锁延迟闪烁预警：落底且 lockTimer>0 时 activeBrightness 随 tickCount 奇偶在 255↔LOCK_WARN_BRIGHT 切换；空中恒 255
    static void testLockDelayBlink() {
        // 14a 落底 + lockTimer>0 + 偶数 tickCount -> 全亮 255
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 1; g.curRot = 0; g.curX = 3; g.curY = TetrisGame.BH - 2;  // O 贴底
        g.lockTimer = 2; g.over = false; g.tickCount = 0;
        boolean even255 = g.activeBrightness() == 255;
        // 14b 奇数 tickCount -> 预警暗亮 LOCK_WARN_BRIGHT
        g.tickCount = 1;
        boolean oddWarn = g.activeBrightness() == TetrisGame.LOCK_WARN_BRIGHT;
        // 14c 空中（未落底）恒 255，不受 lockTimer/tickCount 影响
        TetrisGame g2 = new TetrisGame();
        g2.board = new int[TetrisGame.BH][TetrisGame.BW];
        g2.curType = 0; g2.curRot = 0; g2.curX = 0; g2.curY = 0;  // I 高空
        g2.lockTimer = 5; g2.tickCount = 1; g2.over = false;
        boolean airborne255 = g2.activeBrightness() == 255;
        // 14d 渲染集成：落底+奇数 tickCount 时画面含 LOCK_WARN_BRIGHT 像素（活跃块被降亮）
        int[] fr = g.render();   // g 仍 tickCount=1 -> 活跃块绘为 LOCK_WARN_BRIGHT
        boolean hasWarnPix = false;
        for (int v : fr) if (v == TetrisGame.LOCK_WARN_BRIGHT) { hasWarnPix = true; break; }
        check("lock-delay blink: grounded+odd -> LOCK_WARN_BRIGHT pixel in frame", hasWarnPix);
        check("lock-delay blink: grounded even=255 / odd=WARN / airborne=255", even255 && oddWarn && airborne255);
    }

    // 15) 最高分结算：首次 commitBest 取当前分；较低分不降；更高分刷新；平局不标记新纪录（严格大于）
    static void testBestScoreCommit() {
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.score = 1234; g.bestScore = 0; g.newRecord = false;
        g.commitBest();
        boolean firstRecord = g.newRecord && g.bestScore == 1234;
        g.score = 500; g.commitBest();
        boolean noDowngrade = !g.newRecord && g.bestScore == 1234;
        g.score = 2000; g.commitBest();
        boolean upgrade = g.newRecord && g.bestScore == 2000;
        g.score = 2000; g.commitBest();
        boolean tieNoRecord = !g.newRecord && g.bestScore == 2000;
        check("best score: first records / low no-downgrade / high upgrade / tie not record",
                firstRecord && noDowngrade && upgrade && tieNoRecord);
    }

    static boolean boardAllZero(TetrisGame g) {
        for (int y = 0; y < g.BH; y++)
            for (int x = 0; x < g.BW; x++)
                if (g.board[y][x] != 0) return false;
        return true;
    }

    // 13) 落点预测 ghost：空盘落底 / 贴堆落顶 / 2000 随机盘不变量（不越界、不压锁定块、Y>=curY）
    static void testGhostPiece() {
        // 13a 空盘：I 竖列(rot1)从顶部应落到底，且落点再下一格即碰撞
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 0; g.curRot = 1; g.curX = 0; g.curY = 0;  // I 竖列占 x=2, y=curY..curY+3
        int gy = g.ghostY();
        boolean restBottom = (gy == TetrisGame.BH - 4) && g.collides(g.curX, gy + 1) && !g.collides(g.curX, gy);
        check("ghost: empty board I drops to floor & rests", restBottom && gy >= g.curY);

        // 13b 贴堆：最底行 x=1..7 已填，O(rot0)在 x=0 应落在堆顶（落点再下一格碰撞）
        g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        for (int x = 1; x < g.BW; x++) g.board[TetrisGame.BH - 1][x] = g.TYPE_BRIGHT[0];
        g.curType = 1; g.curRot = 0; g.curX = 0; g.curY = 0;  // O 占 x=1,2
        int gy2 = g.ghostY();
        boolean restsOnStack = g.collides(g.curX, gy2 + 1) && !g.collides(g.curX, gy2);
        check("ghost: rests on top of stack (not through it)", restsOnStack && gy2 >= g.curY);

        // 13c 不变量：2000 个随机棋盘，ghost 始终不越界、不压锁定块、Y>=curY
        Random rnd = new Random(555);
        boolean ok = true;
        for (int i = 0; i < 2000 && ok; i++) {
            TetrisGame gg = new TetrisGame();
            for (int y = TetrisGame.BH - 1; y >= 0 && rnd.nextFloat() < 0.6; y--)
                for (int x = 0; x < TetrisGame.BW; x++)
                    if (rnd.nextFloat() < 0.5) gg.board[y][x] = gg.TYPE_BRIGHT[0];
            gg.curType = rnd.nextInt(7); gg.curRot = rnd.nextInt(4);
            gg.curX = rnd.nextInt(TetrisGame.BW); gg.curY = rnd.nextInt(3);
            if (gg.collides(gg.curX, gg.curY)) continue;  // 跳过非法起点
            int shy = gg.ghostY();
            if (shy < gg.curY) { ok = false; break; }
            int[][] sh = TetrisGame.shape(gg.curType, gg.curRot);
            for (int[] c : sh) {
                int bx = gg.curX + c[0], by = shy + c[1];
                if (bx < 0 || bx >= TetrisGame.BW || by < 0 || by >= TetrisGame.BH) { ok = false; break; }
                if (by >= 0 && gg.board[by][bx] > 0) { ok = false; break; }  // 不应落在锁定块上
            }
        }
        check("ghost: invariants over 2000 random boards (in-bounds, on-top, >=curY)", ok);

        // 13d 渲染集成：悬空方块 render() 含 ghost 像素；贴底(gy==curY)时不含 ghost 像素
        TetrisGame g2 = new TetrisGame();
        g2.board = new int[TetrisGame.BH][TetrisGame.BW];
        g2.curType = 1; g2.curRot = 0; g2.curX = 3; g2.curY = 0;  // O 高处悬空
        int[] fAir = g2.render();
        boolean hasGhost = false;
        for (int v : fAir) if (v == TetrisGame.GHOST_BRIGHT) { hasGhost = true; break; }
        check("ghost: render shows ghost when piece is airborne", hasGhost);

        TetrisGame g3 = new TetrisGame();
        g3.board = new int[TetrisGame.BH][TetrisGame.BW];
        g3.curType = 1; g3.curRot = 0; g3.curX = 3; g3.curY = TetrisGame.BH - 2; // O 贴底
        int[] fRest = g3.render();
        boolean noGhost = true;
        for (int v : fRest) if (v == TetrisGame.GHOST_BRIGHT) { noGhost = false; break; }
        check("ghost: render hides ghost when piece is grounded", noGhost);
    }

    // 16) 消行坍缩不变式：被消除行之间夹有存活块时，各存活块按其下方被消行数下落，被消行彻底清空、不被错误重填
    static void testCollapseBetweenRows() {
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        // row1、row3 满（将被消）；row2 有存活块(77)；row0 顶部有存活块(88)
        for (int x = 0; x < g.BW; x++) { g.board[1][x] = g.TYPE_BRIGHT[0]; g.board[3][x] = g.TYPE_BRIGHT[0]; }
        g.board[2][0] = 77;   // 夹在两被消行之间的存活块
        g.board[0][0] = 88;   // 顶部存活块：下方有 2 个被消行 → 落 2 格到 row2
        int cleared = g.detectLines();
        g.findPendingClear();
        g.flashTimer = 2;
        g.tick(); g.tick();
        boolean ok = cleared == 2;
        ok = ok && g.board[2][0] == 88;   // 顶部块(88)落 2 格到底层（覆盖原 row2 的 77）
        ok = ok && g.board[3][0] == 77;   // 中间块(77)落 1 格（落入原被消的 row3）
        ok = ok && g.board[0][0] == 0 && g.board[1][0] == 0;  // 原顶部/次顶部已被重力下移清空
        ok = ok && g.detectLines() == 0;  // 无残留满行（被消行内容已彻底清除，未被错误重填）
        check("collapse: surviving blocks between cleared rows fall correctly & no stale full rows", ok);
    }

    // 17) 电量文本：未知(负)返回空串（不显示、不误导为 0%），正常 NN% / 100 / 钳顶
    static void testBatteryUnknown() {
        check("batteryText(-1) empty (unknown, not 0%)", Engine.batteryText(-1).isEmpty());
        check("batteryText(-5) empty", Engine.batteryText(-5).isEmpty());
        check("batteryText(0) = 0%", "0%".equals(Engine.batteryText(0)));
        check("batteryText(50) = 50%", "50%".equals(Engine.batteryText(50)));
        check("batteryText(100) = 100", "100".equals(Engine.batteryText(100)));
        check("batteryText(123) clamped to 100", "100".equals(Engine.batteryText(123)));
    }

    public static void main(String[] args) {
        System.out.println("=== TetrisGame PC tests ===");
        testRotationCoverage();
        testWallKickAllWalls();
        testSingleLineClear();
        testMultiLineClear();
        testNonContiguousClear();
        testGameOver();
        testFuzz();
        testConcurrency();
        test7Bag();
        testLockDelay();
        testStandardScoring();
        testDifficultyCurve();
        testGhostPiece();
        testLockDelayBlink();
        testBestScoreCommit();
        testCollapseBetweenRows();
        testBatteryUnknown();
        System.out.println("=== RESULT: passed=" + passed + " failed=" + failed + " ===");
        if (failed > 0) System.exit(1);
    }
}
