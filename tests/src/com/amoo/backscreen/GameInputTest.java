package com.amoo.backscreen;

import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

/** GameInput 融合逻辑 PC 单测：纯 Java，不依赖 Android。覆盖 v9.30 互补滤波 + 速率无关 + 偏置校准 + 死区/迟滞 + 自适应连发。 */
public class GameInputTest {
    static int passed = 0, failed = 0;
    static void check(String name, boolean cond) {
        if (cond) { passed++; System.out.println("  PASS  " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }

    static TetrisGame emptyGame() {
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        g.curType = 1; g.curRot = 0; g.curX = 3; g.curY = 0;  // O 块，居中
        return g;
    }

    /** 由 ax,ay 反推一个使 |g|≈9.8 的 az，模拟平放附近的三轴重力加速度。 */
    static float azFor(float ax, float ay) {
        float v = 9.8f * 9.8f - ax * ax - ay * ay;
        return (float) Math.sqrt(Math.max(0f, v));
    }

    // 1) 稳态右倾 -> 持续右移；稳态左倾 -> 持续左移；方向正确且无 NaN
    static void testSteadyTiltDirection() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        int rightMoves = 0;
        long t = 1000;
        for (int i = 0; i < 20; i++) {
            gi.onAccel(3.0f, 0f, azFor(3, 0), t);
            if (gi.driveMove(g, t)) rightMoves++;
            t += 200;
        }
        check("steady right tilt -> reaches right wall, no reverse", g.curX == 5 && rightMoves >= 2);
        check("smooth values finite (right)", Float.isFinite(gi.getSmoothAx()));

        gi.reset(); g = emptyGame();
        int startX = g.curX;
        long t2 = 1000;
        for (int i = 0; i < 20; i++) {
            gi.onAccel(-3.0f, 0f, azFor(-3, 0), t2);
            gi.driveMove(g, t2);
            t2 += 200;
        }
        check("steady left tilt -> moved left", g.curX < startX);
    }

    // 2) 自适应连发门控：<interval 不重复移动（interval 随倾角变化，但均 >50ms）
    static void testRepeatGate() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 900;
        // 预热：让融合倾角先收敛到 >1.0（首样本仅到 0.9，需 2~3 帧；真机持续采样本就如此）
        for (int i = 0; i < 3; i++) { gi.onAccel(3.0f, 0f, azFor(3, 0), t); t += 10; }
        boolean first = gi.driveMove(g, t);          // 第一次应成功
        boolean second = gi.driveMove(g, t + 50);    // 50ms 后不应再动（倾角3间隔≈113ms）
        boolean third = gi.driveMove(g, t + 200);    // 200ms 后应可再动
        check("repeat gate: first ok, <interval blocked, >interval ok", first && !second && third);
    }

    // 3) 平放（无倾斜）不误触发横移 / 旋转。背屏朝上平放游玩时 ay≈0（前倾为负、后仰为正）。
    static void testFlatNoSpurious() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        int startX = g.curX, startRot = g.curRot;
        long t = 1000;
        Random rnd = new Random(7);
        for (int i = 0; i < 100; i++) {
            float ax = (rnd.nextFloat() - 0.5f) * 0.6f;
            float ay = (rnd.nextFloat() - 0.5f) * 0.6f;
            gi.onAccel(ax, ay, azFor(ax, ay), t);
            gi.driveMove(g, t);
            gi.tryRotate(g);
            t += 200;
        }
        check("flat/near-flat no spurious move", g.curX == startX);
        check("flat/near-flat no spurious rotate", g.curRot == startRot);
    }

    // 4) 陀螺仪融合：无加速度倾斜但有滚转角速度 -> 按陀螺方向横移（去偏后 tie-breaker 驱动）
    static void testGyroFusion() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        int startX = g.curX;
        long t = 1000;
        for (int i = 0; i < 15; i++) {
            gi.onAccel(0f, 0f, 9.8f, t);            // 无倾斜
            gi.onGyro(0f, -1.5f, t);                // 负向滚转 -> 应左移（GYRO_ROLL_SIGN=+1 -> dgyY<0 -> dir -1）
            gi.driveMove(g, t);
            t += 200;
        }
        check("gyro roll drives move", g.curX != startX);
    }

    // 5) 抖动抗扰：均值 > 阈值方向上叠加高频噪声，方向仍稳定、不反向、无 NaN
    static void testJitterResistance() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        int startX = g.curX;
        long t = 1000;
        Random rnd = new Random(99);
        for (int i = 0; i < 40; i++) {
            float ax = 1.5f + (rnd.nextFloat() - 0.5f) * 2.4f;  // 主体右倾 +1.5，叠加 ±1.2 噪声
            gi.onAccel(ax, 0f, azFor(ax, 0), t);
            gi.driveMove(g, t);
            t += 200;
        }
        check("jittery right tilt still moves right (net)", g.curX > startX);
        check("no NaN after jitter", Float.isFinite(gi.getSmoothAx()) && Float.isFinite(gi.getSmoothGyY()));
    }

    // 6) NaN 输入被忽略，不污染平滑值；之后正常输入仍可驱动
    static void testNaNrobust() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        gi.onAccel(Float.NaN, Float.NaN, Float.NaN, 1000);
        gi.onGyro(Float.NaN, Float.NaN, 1000);
        check("NaN ignored, smooth stays finite", Float.isFinite(gi.getSmoothAx()));
        // 恢复：预热几帧让融合倾角收敛（首帧仅建时间戳，约 3 帧越过阈值），再驱动
        long t = 1000;
        gi.onAccel(3.0f, 0f, azFor(3, 0), t); t += 10;
        gi.onAccel(3.0f, 0f, azFor(3, 0), t); t += 10;
        gi.onAccel(3.0f, 0f, azFor(3, 0), t); t += 10;
        boolean acted = gi.driveMove(g, t);
        check("recovers after NaN input", acted);
    }

    // 7) 旋转单次触发门控：一次前倾只旋转一次，回正后才可再次旋转
    static void testRotateSingleFire() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        int rotates = 0;
        for (int i = 0; i < 12; i++) {
            gi.onAccel(0f, -5.0f, azFor(0, -5), t);
            if (gi.tryRotate(g)) rotates++;
            t += 50;
        }
        check("forward tilt rotates at most once (single-fire)", rotates == 1);
        // 回正预热：fusedPitch 回升到 > 回中门槛(-1.0)，解除门控
        for (int i = 0; i < 12; i++) { gi.onAccel(0f, 0f, 9.8f, t); gi.tryRotate(g); t += 50; }
        // 重新前倾（预热几帧让 fusedPitch 越过 -2.5），统计旋转次数
        int reRotates = 0;
        for (int i = 0; i < 6; i++) { gi.onAccel(0f, -5.0f, azFor(0, -5), t); if (gi.tryRotate(g)) reRotates++; t += 50; }
        check("rotate re-arms after reset", reRotates >= 1);
    }

    // 8) 双向旋转：前倾->顺时针(curRot+1)；后仰->逆时针(curRot-1)；各自回中门控；方向不串扰
    static void testBidirectionalRotation() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        for (int i = 0; i < 12; i++) { gi.onAccel(0f, -5.0f, azFor(0, -5), t); gi.tryRotate(g); t += 50; }
        int cwRot = g.curRot;
        boolean cwOnce = cwRot == 1;
        for (int i = 0; i < 12; i++) { gi.onAccel(0f, 0f, 9.8f, t); gi.tryRotate(g); t += 50; }
        long t2 = t + 1000;
        for (int i = 0; i < 12; i++) { gi.onAccel(0f, 5.0f, azFor(0, 5), t2); gi.tryRotate(g); t2 += 50; }
        boolean ccwOnce = g.curRot == 0;
        GameInput gi2 = new GameInput();
        TetrisGame g2 = emptyGame();
        long t3 = 1000;
        for (int i = 0; i < 12; i++) { gi2.onAccel(0f, 5.0f, azFor(0, 5), t3); gi2.tryRotate(g2); t3 += 50; }  // ->3
        for (int i = 0; i < 12; i++) { gi2.onAccel(0f, 0f, 9.8f, t3); gi2.tryRotate(g2); t3 += 50; }
        long t4 = t3 + 1000;
        for (int i = 0; i < 12; i++) { gi2.onAccel(0f, 5.0f, azFor(0, 5), t4); gi2.tryRotate(g2); t4 += 50; }  // ->2
        boolean ccwPure = g2.curRot == 2;
        check("bidirectional rotate: forward=CW(+1) single-fire, backward=CCW(-1), pure", cwOnce && ccwOnce && ccwPure);
    }

    // 9) 速率无关：同一静态倾角，不同采样步长下融合值收敛到同一量级（不随 SENSOR_DELAY 漂移）
    static void testRateIndependentTilt() {
        // 快采样：10ms 步长
        GameInput giFast = new GameInput();
        TetrisGame gFast = emptyGame();
        long tf = 0;
        for (int i = 0; i < 100; i++) { giFast.onAccel(4.0f, 0f, azFor(4, 0), tf); giFast.driveMove(gFast, tf); tf += 10; }
        // 慢采样：200ms 步长（相同墙钟 ~2s）
        GameInput giSlow = new GameInput();
        TetrisGame gSlow = emptyGame();
        long ts = 0;
        for (int i = 0; i < 10; i++) { giSlow.onAccel(4.0f, 0f, azFor(4, 0), ts); giSlow.driveMove(gSlow, ts); ts += 200; }
        float rf = giFast.getFusedRoll(), rs = giSlow.getFusedRoll();
        check("rate-independent: fast vs slow converge to same tilt", Math.abs(rf - rs) < 0.5f && rf > 3.5f && rs > 3.5f);
    }

    // 10) 陀螺仪静止偏置校准：持续小幅 gyY(<REST) 被估计并扣除，fusedRoll 不漂移、无误移
    static void testGyroBiasRejection() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        int startX = g.curX;
        long t = 1000;
        for (int i = 0; i < 200; i++) {
            gi.onAccel(0f, 0f, 9.8f, t);
            gi.onGyro(0f, 0.2f, t);          // 0.2 < GYRO_BIAS_REST(0.25)：视为静止，应被校准扣除
            gi.driveMove(g, t);
            t += 20;
        }
        check("bias learned from steady small gyro", Math.abs(gi.getBiasY()) > 0.1f);
        check("debiased gyro near zero (no drift)", Math.abs(gi.getDebiasedGyY()) < 0.1f);
        check("no spurious move under steady bias", g.curX == startX);
        check("fusedRoll stays small (no drift)", Math.abs(gi.getFusedRoll()) < 1.0f);
    }

    // 11) 离群值钳制：单次巨大加速度尖峰被钳制，不污染融合值，且随后可恢复
    static void testOutlierRejection() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        gi.onAccel(0f, 0f, 9.8f, t); t += 20;             // 正常 0
        gi.onAccel(50.0f, 0f, azFor(50, 0), t);           // 尖峰（掉落/撞击）
        check("spike clamped (|fusedRoll| bounded)", Math.abs(gi.getFusedRoll()) < 12.0f);
        for (int i = 0; i < 10; i++) { t += 20; gi.onAccel(0f, 0f, 9.8f, t); }  // 恢复
        check("recovers after spike", Math.abs(gi.getFusedRoll()) < 1.0f);
    }

    // 12) 死区/迟滞：倾角在阈值附近[0.6,1.3]反复波动但不低于复位值 -> 方向锁定、不翻向抖动
    static void testDeadzoneHysteresis() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        Random rnd = new Random(3);
        for (int i = 0; i < 60; i++) {
            // 交替给 ~0.9 与 ~1.3（均在阈值 1.0 之上，且 > 复位 0.6），模拟阈值附近噪声
            float ax = (i % 2 == 0) ? 0.9f : 1.3f;
            ax += (rnd.nextFloat() - 0.5f) * 0.1f;
            gi.onAccel(ax, 0f, azFor(ax, 0), t);
            gi.driveMove(g, t);
            t += 50;
        }
        check("hysteresis: latched right -> reaches right wall (no flip-flop)", g.curX == 5);
    }

    // 13) 自适应连发：倾角越大，连发间隔越短（直接验证 calcRepeat 间隔排序，避免棋盘到墙干扰）
    static void testAdaptiveRepeat() {
        GameInput gi = new GameInput();
        long maxI = gi.calcRepeat(1.0f);          // 阈值附近 -> 接近 REPEAT_MAX_TILT
        long midI = gi.calcRepeat(2.5f);
        long minI = gi.calcRepeat(4.0f);          // 满倾角 -> 接近 REPEAT_MIN_TILT
        check("adaptive repeat: max>=mid>=min interval", maxI >= midI && midI >= minI);
        check("adaptive repeat: max~REPEAT_MAX_TILT, min~REPEAT_MIN_TILT", maxI > 150L && minI < 100L);
        check("adaptive repeat: larger tilt strictly faster", maxI - minI > 50L);
    }

    // 14) 互补滤波陀螺积分：无加速度倾斜，仅靠持续陀螺角速度即可驱动融合值越阈（验证积分路径有效）
    static void testComplementaryGyroOnset() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        for (int i = 0; i < 12; i++) {
            gi.onAccel(0f, 0f, 9.8f, t);                   // 无加速度倾斜
            gi.onGyro(0f, 6.0f, t + 8);                    // 持续滚转（异时间戳使 dt>0，积分累积）
            gi.driveMove(g, t + 8);
            t += 16;
        }
        check("gyro integration drives fusedRoll through threshold", Math.abs(gi.getFusedRoll()) > 1.0f);
    }

    // 15) 逐轴独立偏置校准：一轴持续活动(>REST)、另一轴静止(<REST)时，仅静止轴学到偏置，活动轴不误跟（不累积零漂）
    static void testPerAxisBias() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        int startX = g.curX;
        long t = 1000;
        for (int i = 0; i < 200; i++) {
            gi.onAccel(0f, 0f, 9.8f, t);
            gi.onGyro(0.2f, 2.0f, t);          // gx=0.2 静止(<REST, 应学到 biasX)；gy=2.0 活动(>REST, 不应学 biasY，但驱动横移)
            gi.driveMove(g, t);
            t += 20;
        }
        check("per-axis bias: resting pitch axis learns its bias", Math.abs(gi.getBiasX()) > 0.1f);
        check("per-axis bias: active roll axis does NOT learn drift", Math.abs(gi.getBiasY()) < 0.05f);
        check("per-axis bias: active roll rate preserved (not eaten by bias)", Math.abs(gi.getDebiasedGyY()) > 1.5f);
        check("per-axis bias: active roll still drives horizontal move", g.curX != startX);
        check("per-axis bias: no NaN", Float.isFinite(gi.getFusedRoll()));
    }

    // 17) 融合值物理限幅：稳态不应被钳死，且大时间跳变(暂停后恢复)时 |fused| 不超过 G（90° 重力分量上限）
    static void testFusedClamp() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        // 持续滚转：dgyY 钳制到 ±12，稳态融合值约 4.4（在 G 以内），先确认已正常积分
        for (int i = 0; i < 12; i++) {
            gi.onGyro(0f, 12.0f, t);
            gi.driveMove(g, t);
            t += 16;
        }
        float steady = gi.getFusedRoll();
        check("fused clamp: integrated to normal range (not stuck at 0, under G)", Math.abs(steady) > 3.0f && Math.abs(steady) <= 9.81f);
        // 模拟暂停后恢复：一次大时间跳变(dt 被钳到 0.2)——不加限幅 fused 会冲过 G，加限幅应被压回 G 内
        t += 500;
        gi.onGyro(0f, 12.0f, t);
        check("fused clamp: big-dt step capped at G", Math.abs(gi.getFusedRoll()) <= 9.81f);
        check("fused clamp: finite", Float.isFinite(gi.getFusedRoll()));
    }

    // 18) 动态加速度剔除：剧烈甩动(|总加速度−重力|>0.3g)时，本次加速度项被拒，融合倾角不跟随垃圾方向跳变
    static void testDynamicAccelRejection() {
        GameInput gi = new GameInput();
        TetrisGame g = emptyGame();
        long t = 1000;
        // 先稳态右倾 3.0，让 fusedRoll 收敛到 ~3
        for (int i = 0; i < 15; i++) { gi.onAccel(3.0f, 0f, azFor(3, 0), t); t += 16; }
        float settled = gi.getFusedRoll();
        // 注入剧烈甩动尖峰：ax=30, az=0 -> m=30，dev≈20 > 阈值，应被剔除（保留上一估计）
        for (int i = 0; i < 6; i++) { gi.onAccel(30.0f, 0f, 0f, t); t += 16; }
        check("dynamic accel rejected: fusedRoll did NOT jump to tilt of spike", Math.abs(gi.getFusedRoll()) < 5.0f);
        check("dynamic accel rejected: stays near settled value", Math.abs(gi.getFusedRoll() - settled) < 2.0f);
        // 恢复：重新喂正常右倾，fusedRoll 应回到 ~3（未被尖峰永久污染）
        for (int i = 0; i < 15; i++) { gi.onAccel(3.0f, 0f, azFor(3, 0), t); t += 16; }
        check("dynamic accel rejected: recovers to normal tilt after spike", Math.abs(gi.getFusedRoll() - settled) < 1.0f);
    }

    // 16) 并发压测：模拟加速度计 + 陀螺仪两个传感器线程同时驱动 GameInput，验证无异常/无 NaN/棋盘不变量
    static void testConcurrency() {
        final GameInput gi = new GameInput();
        final TetrisGame g = emptyGame();
        final AtomicReference<Throwable> err = new AtomicReference<Throwable>();
        final boolean[] stop = {false};
        int T = 16;
        Thread[] ts = new Thread[T];
        final Random rnd = new Random(123);
        for (int i = 0; i < T; i++) {
            ts[i] = new Thread(new Runnable() {
                public void run() {
                    try {
                        long t = System.currentTimeMillis();
                        while (!stop[0] && !g.over) {
                            t += 15;
                            float ax = (rnd.nextFloat() - 0.5f) * 12f;
                            float ay = (rnd.nextFloat() - 0.5f) * 12f;
                            gi.onAccel(ax, ay, 9.8f, t);
                            gi.onGyro((rnd.nextFloat() - 0.5f) * 6f, (rnd.nextFloat() - 0.5f) * 6f, t);
                            gi.driveMove(g, t);
                            gi.tryRotate(g);
                            if (!Float.isFinite(gi.getFusedRoll()) || !Float.isFinite(gi.getFusedPitch())) {
                                err.compareAndSet(null, new IllegalStateException("NaN in fused state"));
                            }
                        }
                    } catch (Throwable th) { err.compareAndSet(null, th); }
                }
            });
        }
        for (Thread th : ts) th.start();
        try { Thread.sleep(2000); } catch (InterruptedException e) {}
        stop[0] = true;
        for (Thread th : ts) { try { th.join(2000); } catch (InterruptedException e) {} }
        boolean ok = err.get() == null;
        if (err.get() != null) System.out.println("    EXCEPTION: " + err.get());
        if (ok) {
            for (int y = 0; y < g.BH && ok; y++)
                for (int x = 0; x < g.BW; x++)
                    if (g.board[y][x] < 0 || g.board[y][x] > 255) ok = false;
        }
        check("GameInput concurrency (16 threads, no crash/NaN + invariants)", ok);
    }

    public static void main(String[] args) {
        System.out.println("=== GameInput PC tests ===");
        testSteadyTiltDirection();
        testRepeatGate();
        testFlatNoSpurious();
        testGyroFusion();
        testJitterResistance();
        testNaNrobust();
        testRotateSingleFire();
        testBidirectionalRotation();
        testRateIndependentTilt();
        testGyroBiasRejection();
        testOutlierRejection();
        testDeadzoneHysteresis();
        testAdaptiveRepeat();
        testComplementaryGyroOnset();
        testPerAxisBias();
        testFusedClamp();
        testDynamicAccelRejection();
        testConcurrency();
        System.out.println("=== RESULT: passed=" + passed + " failed=" + failed + " ===");
        if (failed > 0) System.exit(1);
    }
}
