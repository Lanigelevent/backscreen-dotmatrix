package com.amoo.backscreen;
public class Debug1 {
    static void dump(TetrisGame g, String tag) {
        System.out.println("--- " + tag + " ---");
        for (int y = 0; y < g.BH; y++) {
            StringBuilder sb = new StringBuilder();
            for (int x = 0; x < g.BW; x++) sb.append(g.board[y][x] == 0 ? '.' : (g.board[y][x] > 9 ? '#' : g.board[y][x]));
            System.out.println(y + ": " + sb);
        }
    }
    public static void main(String[] a) {
        TetrisGame g = new TetrisGame();
        g.board = new int[TetrisGame.BH][TetrisGame.BW];
        for (int x = 0; x < g.BW; x++) { g.board[3][x] = g.TYPE_BRIGHT[0]; g.board[7][x] = g.TYPE_BRIGHT[0]; }
        g.board[1][4] = 77; g.board[5][0] = 99;
        dump(g, "initial");
        int cleared = g.detectLines();
        g.lines += cleared; g.score += cleared*100;
        g.findPendingClear();
        g.flashTimer = 2; g.spawn();
        g.tick(); dump(g, "after tick1");
        g.tick(); dump(g, "after tick2");
        System.out.println("cleared=" + cleared + " score=" + g.score + " detectLines=" + g.detectLines());
        System.out.println("board[3][4]=" + g.board[3][4] + " board[6][0]=" + g.board[6][0]);
    }
}
