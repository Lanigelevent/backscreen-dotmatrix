package com.amoo.backscreen;

/**
 * 体感输入融合：加速度计倾角 + 陀螺仪角速度，采用互补滤波（complementary filter）。
 *
 * 设计要点（v9.30 重写，针对加速度计与陀螺仪算法做完整优化）：
 *  1) 互补滤波：fused = a*(fused + gyro*dt) + (1-a)*accelAngle。
 *     - accelAngle 由三轴加速度归一化得到（ax/gMag、ay/gMag），对设备量程/线性加速度更鲁棒；
 *     - gyro 角速度积分提供快速瞬态响应且不受线性加速度干扰；accel 项长期校正陀螺漂移。
 *     - 二者经 *G(9.8) 统一到原 m/s² 量级，因此沿用 v9.29 已真机验证的阈值（1.0 / ±2.5）。
 *  2) 速率无关：融合用真实 dt（事件时间戳），不同采样率下行为一致，不受 SENSOR_DELAY 波动影响。
 *  3) 陀螺仪静止偏置自动校准（逐轴独立）：仅当某一轴自身处于静止（|g|<REST）时才缓慢估计并扣除该轴 bias。
 *     体感游玩时滚转轴(gyY)几乎一直在动，旧版要求"两轴同时静止"导致滚转偏置整局从未被重新校准、零漂累积；
 *     逐轴独立后，玩家主动滚转时俯仰轴(gx)仍可自我修正，更稳。
 *  4) 离群值钳制：单样本相对上一估计的最大跳变受限，防止掉落/撞击尖峰污染（EMA 之后仍可能残留）。
 *  8) 线程安全：加速度计与陀螺仪是两个独立传感器线程，共享 fused/bias/dgy/moveDir 等状态；所有变更入口
 *     (onAccel/onGyro/driveMove/tryRotate/reset) 均 synchronized，杜绝双线程撕裂读/竞态误移。
 *  5) 移动方向死区 + 迟滞：|roll| 落在 [复位, 阈值] 区间保持上一方向，避免阈值附近翻向抖动。
 *  6) 自适应连发：倾角越大连发越快（200ms→70ms），提升大幅倾斜时的跟手度。
 *  7) 纯 Java、无 Android 依赖，可在 PC 上直接单测（见 GameInputTest）。
 *  9) 数值健壮性（v9.35）：① 融合结果限幅 [-G, G]——纯重力倾斜不可能让垂直分量超过 G（90° 恰为 G），
 *     防止传感器尖峰把方块驱动到误判方向；② 动态加速度剔除——|总加速度−重力| 超 0.3g 偏差（剧烈甩动/掉落）
 *     时净加速度方向不可信，本步保留上一可信加速度项、仅靠陀螺仪积分，避免把"甩动方向"误判成"倾角"致方块乱飞。
 *
 * 轴约定（沿用旧版、真机验证）：
 *   手机平放背屏朝上；ax=左右倾斜(右倾为正→右移)，ay=前后倾斜(前倾为负→顺时针)，
 *   gyY=绕 Y 轴角速度(右滚为正→右移，GYRO_ROLL_SIGN=+1 与 ax 一致)，
 *   gyX=绕 X 轴角速度(俯仰，用于旋转融合；GYRO_PITCH_SIGN 为最佳物理猜测，真机确认方向，若旋转反了翻为 -1)。
 */
public class GameInput {

    // ===== 互补滤波系数 =====
    /** 陀螺仪权重：取 0.7 兼顾跟手度与抗噪——倾角估计 ~3 步收敛(≈50ms@15ms)，陀螺仍提供瞬态增益与抗线性加速度。
     *  注：取更大值(如 0.96)虽更抗漂移，但静态倾角识别滞后到 ~250ms，体感操控会明显迟钝，故不用。 */
    private static final float ROLL_ALPHA = 0.7f;
    private static final float PITCH_ALPHA = 0.7f;
    /** 重力标称，把归一化角度换算回 m/s² 量级，使旧阈值体系继续有效。 */
    private static final float G = 9.8f;

    // ===== 离群值钳制 =====
    private static final float MAX_ACC_DELTA = 12.0f;   // m/s²：一次采样相对上一估计的最大跳变（允许正常满倾角，拒掉落尖峰）
    private static final float MAX_GYRO_DELTA = 12.0f;  // rad/s

    // ===== 数值健壮性 =====
    /** 动态加速度阈值：|总加速度−重力| 超过此值（约 0.3g 偏差）视为剧烈甩动/掉落，本次加速度项不可信，
     *  保留上一估计、仅靠陀螺仪积分，避免把"甩动方向的净加速度"误判成"倾角"导致方块乱飞。 */
    private static final float DYN_ACC_DEV = 3.0f;
    /** 融合倾角物理上限：纯重力倾斜不可能让垂直分量超过 G（90° 时恰为 G），限幅防传感器尖峰致误移。 */
    private static final float FUSED_MAX = 9.8f;

    // ===== 陀螺仪静止偏置校准 =====
    private static final float GYRO_BIAS_REST = 0.25f;   // |gy|<此值视为静止，参与偏置估计
    private static final float GYRO_BIAS_ALPHA = 0.005f; // 偏置估计收敛速率（缓慢，避免误跟运动）

    // ===== 方向符号（真机验证后如需反向可调 -1）=====
    private static final int GYRO_ROLL_SIGN = 1;    // gyY>0 -> 右（与 ax 一致，已验证）
    private static final int GYRO_PITCH_SIGN = 1;   // gyX 符号：若旋转方向反了，翻为 -1

    // ===== 移动方向死区 / 迟滞 =====
    private static final float MOVE_RESET = 0.6f;    // |roll|<此值才解除锁定方向

    // ===== 触发阈值（沿用 v9.29 已验证值）=====
    private static final float ANGLE_THRESHOLD = 1.0f;
    private static final float GYRO_THRESHOLD = 0.8f;
    /** 旋转触发倾角阈值：前倾(顶部下压, ay 为负)触发顺时针 */
    private static final float ROTATE_THRESHOLD_CW = -2.5f;
    /** 顺时针回中门槛：前倾回落到此值以上才允许再次顺时针 */
    private static final float ROTATE_RESET_CW = -1.0f;
    /** 旋转触发倾角阈值：后仰(顶部上抬, ay 为正)触发逆时针 */
    private static final float ROTATE_THRESHOLD_CCW = 2.5f;
    /** 逆时针回中门槛：后仰回落到此值以下才允许再次逆时针 */
    private static final float ROTATE_RESET_CCW = 1.0f;

    // ===== 自适应连发 =====
    private static final long REPEAT_MAX_TILT = 200L;   // 阈值附近（倾角≈1.0）的连发间隔
    private static final long REPEAT_MIN_TILT = 70L;    // 大幅倾斜（倾角≥REPEAT_TILT_FULL）的最快间隔
    private static final float REPEAT_TILT_FULL = 4.0f; // 达到此倾角即最快连发

    // ===== 状态 =====
    private float fusedRoll = 0, fusedPitch = 0;     // 融合倾角（m/s² 量级）
    private float lastAccX = 0, lastAccY = 0;        // 归一化+钳制后的加速度估计
    private float biasX = 0, biasY = 0;              // 陀螺仪静止偏置估计
    private float dgyX = 0, dgyY = 0;                // 去偏+钳制后的角速度
    private long lastFuseTs = 0;                     // 上次融合时间戳（ms）
    private int moveDir = 0;                         // 锁定的移动方向（-1/0/+1）
    private long lastMove = 0;
    private boolean canRotCW = true, canRotCCW = true;

    /** 新一局/重新进入游戏时复位所有状态，避免上局残留值影响开局。 */
    synchronized void reset() {
        fusedRoll = 0; fusedPitch = 0;
        lastAccX = 0; lastAccY = 0;
        biasX = 0; biasY = 0;
        dgyX = 0; dgyY = 0;
        lastFuseTs = 0;
        moveDir = 0;
        lastMove = 0;
        canRotCW = true; canRotCCW = true;
    }

    /** 加速度计采样：ax=左右倾斜，ay=前后倾斜，az=垂直分量（用于三轴归一化）。NaN 直接忽略。 */
    synchronized void onAccel(float ax, float ay, float az, long now) {
        if (Float.isNaN(ax) || Float.isNaN(ay) || Float.isNaN(az)) return;
        double m = Math.sqrt(ax * ax + ay * ay + az * az);
        if (m < 1e-3) return;                       // 自由落体/无效，跳过 accel 项
        float nx = (float) (ax / m) * G;
        float ny = (float) (ay / m) * G;
        // 动态加速度剔除：|总加速度−重力| 过大（剧烈甩动/掉落）时，净加速度方向不可信，本步保留上一估计，仅靠陀螺仪积分；
        // 否则（重力主导）才按离群值钳制更新加速度项（防掉落/撞击尖峰）
        if (Math.abs(m - 9.8) <= DYN_ACC_DEV) {
            nx = clamp(nx, lastAccX - MAX_ACC_DELTA, lastAccX + MAX_ACC_DELTA);
            ny = clamp(ny, lastAccY - MAX_ACC_DELTA, lastAccY + MAX_ACC_DELTA);
            lastAccX = nx; lastAccY = ny;
        }
        // 动态段不更新 lastAccX/lastAccY：fuse 用上一可信加速度项，陀螺仪继续积分
        fuse(now);
    }

    /** 陀螺仪采样：gx=绕 X 轴(俯仰)，gy=绕 Y 轴(滚转)。NaN 直接忽略；静止时按轴独立自动校准偏置。 */
    synchronized void onGyro(float gx, float gy, long now) {
        if (Float.isNaN(gx) || Float.isNaN(gy)) return;
        // 逐轴独立偏置校准：仅当该轴自身静止(|g|<REST)才缓慢更新其偏置估计。
        // 玩家主动滚转(gyY 持续偏大)时，俯仰轴(gx)仍可自我修正，避免单轴零漂整局累积。
        if (Math.abs(gx) < GYRO_BIAS_REST) biasX += (gx - biasX) * GYRO_BIAS_ALPHA;
        if (Math.abs(gy) < GYRO_BIAS_REST) biasY += (gy - biasY) * GYRO_BIAS_ALPHA;
        dgyX = clamp(gx - biasX, -MAX_GYRO_DELTA, MAX_GYRO_DELTA);
        dgyY = clamp(gy - biasY, -MAX_GYRO_DELTA, MAX_GYRO_DELTA);
        fuse(now);
    }

    /** 互补滤波融合一步：用真实 dt 将陀螺仪积分与加速度角度互补；融合结果限幅到 [-G, G]（纯重力倾斜物理上限）。 */
    private void fuse(long now) {
        if (lastFuseTs == 0) { lastFuseTs = now; return; }
        float dt = (now - lastFuseTs) / 1000f;
        lastFuseTs = now;
        if (dt < 0) dt = 0;
        if (dt > 0.2f) dt = 0.2f;                   // 暂停/卡顿后防积分跳变
        float fr = ROLL_ALPHA * (fusedRoll + dgyY * GYRO_ROLL_SIGN * dt * G)
                 + (1 - ROLL_ALPHA) * lastAccX;
        float fp = PITCH_ALPHA * (fusedPitch + dgyX * GYRO_PITCH_SIGN * dt * G)
                 + (1 - PITCH_ALPHA) * lastAccY;
        // 限幅：纯重力倾斜不可能让垂直分量超过 G（90° 时恰为 G），防传感器尖峰把方块驱动到误判方向
        fusedRoll = clamp(fr, -FUSED_MAX, FUSED_MAX);
        fusedPitch = clamp(fp, -FUSED_MAX, FUSED_MAX);
    }

    /** 当前融合倾角/去偏角速度（供外部日志或调试）。 */
    float getSmoothAx() { return fusedRoll; }
    float getSmoothAy() { return fusedPitch; }
    float getSmoothGyY() { return dgyY; }
    float getFusedRoll() { return fusedRoll; }
    float getFusedPitch() { return fusedPitch; }
    float getDebiasedGyY() { return dgyY; }
    float getBiasX() { return biasX; }
    float getBiasY() { return biasY; }

    /** 自适应连发间隔：倾角越大越快（REPEAT_MAX_TILT → REPEAT_MIN_TILT）。包级可见以便单测。 */
    long calcRepeat(float tilt) {
        float frac = (tilt - ANGLE_THRESHOLD) / (REPEAT_TILT_FULL - ANGLE_THRESHOLD);
        if (frac < 0) frac = 0;
        if (frac > 1) frac = 1;
        return (long) (REPEAT_MAX_TILT - frac * (REPEAT_MAX_TILT - REPEAT_MIN_TILT));
    }

    /**
     * 横移驱动（加速度计角度 + 陀螺仪角速度融合）。
     * now 为调用时刻（毫秒），由外部传入以便 PC 测试确定性模拟。
     * 持续倾斜或主动滚转即按自适应节奏连发横移，返回是否成功移动一格。
     */
    synchronized boolean driveMove(TetrisGame game, long now) {
        if (game == null || game.over) return false;
        // 方向（含死区/迟滞）：|roll|>阈值设定方向；|roll|<复位才解除
        if (Math.abs(fusedRoll) > ANGLE_THRESHOLD) moveDir = (fusedRoll < 0) ? -1 : 1;
        else if (Math.abs(fusedRoll) < MOVE_RESET) moveDir = 0;
        // 陀螺仪兜底：小倾角但有明显滚转角速度也驱动
        boolean gyroWant = Math.abs(dgyY) > GYRO_THRESHOLD;
        if (moveDir == 0 && !gyroWant) return false;
        long interval = (moveDir != 0) ? calcRepeat(Math.abs(fusedRoll)) : REPEAT_MIN_TILT;
        if (now - lastMove < interval) return false;
        int dir = (moveDir != 0) ? moveDir : ((dgyY * GYRO_ROLL_SIGN) < 0 ? -1 : 1);
        if (game.tryMove(dir)) {
            lastMove = now;
            return true;
        }
        return false;
    }

    /**
     * 旋转驱动（双向）：前倾(顶部下压, fusedPitch 低于阈值) → 顺时针；后仰(顶部上抬, fusedPitch 高于阈值) → 逆时针。
     * 两个方向各自带回中门控，避免抖动导致旋转连发。
     */
    synchronized boolean tryRotate(TetrisGame game) {
        if (game == null || game.over) return false;
        boolean acted = false;
        if (fusedPitch < ROTATE_THRESHOLD_CW && canRotCW) {
            if (game.tryRotateDir(1)) acted = true;     // 顺时针
            canRotCW = false;
        }
        if (fusedPitch > ROTATE_THRESHOLD_CCW && canRotCCW) {
            if (game.tryRotateDir(-1)) acted = true;    // 逆时针
            canRotCCW = false;
        }
        if (fusedPitch > ROTATE_RESET_CW) canRotCW = true;
        if (fusedPitch < ROTATE_RESET_CCW) canRotCCW = true;
        return acted;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
