package com.yulemokuai.game;

import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import static java.lang.Long.bitCount;
import static java.lang.Long.numberOfTrailingZeros;

/** Two 49-bit masks. A move is from*49+to. No Android objects in the search thread. */
final class RingEngine {
    static final int N = 49;
    static final long ALL = (1L << N) - 1;
    static final long[] NEAR = new long[N], REACH = new long[N];
    static final long CORNERS = bits(0, 6, 42, 48);
    static {
        for (int a = 0; a < N; a++) for (int b = 0; b < N; b++) {
            int d = Math.max(Math.abs(a/7-b/7), Math.abs(a%7-b%7));
            if (d == 1) NEAR[a] |= 1L << b;
            if (d == 1 || d == 2) REACH[a] |= 1L << b;
        }
    }
    static long bits(int... positions) {
        long mask = 0;
        for (int i : positions) mask |= 1L << i;
        return mask;
    }
    static long targets(long pieces, long other) {
        long mask = 0;
        for (long p = pieces; p != 0; p &= p-1) mask |= REACH[numberOfTrailingZeros(p)];
        return mask & ~(pieces | other);
    }
    static boolean legal(long own, long other, int from, int to) {
        return from >= 0 && from < N && to >= 0 && to < N && (own & 1L<<from) != 0
                && (REACH[from] & ~(own|other) & 1L<<to) != 0;
    }
    static long moved(long own, long other, int from, int to) {
        if ((NEAR[from] & 1L<<to) == 0) own &= ~(1L<<from);
        return own | (1L<<to) | (other & NEAR[to]);
    }

    long blue = bits(0,48), orange = bits(6,42);
    int turn = 1, last = -1;
    boolean finished, draw, passed;
    private final ArrayList<Position> history = new ArrayList<>();

    private static final class Position {
        final long blue, orange;
        final int turn, last;
        Position(RingEngine e) {
            blue = e.blue; orange = e.orange; turn = e.turn; last = e.last;
        }
    }

    boolean play(int from, int to) {
        long own = turn == 1 ? blue : orange, other = turn == 1 ? orange : blue;
        if (finished || !legal(own,other,from,to)) return false;
        history.add(new Position(this));
        own = moved(own,other,from,to);
        other &= ~own;
        blue = turn == 1 ? own : other;
        orange = turn == 2 ? own : other;
        last = to;
        passed = targets(other,own) == 0;
        if (!passed) turn = 3-turn;
        int repeats = 1;
        // The initial layout is not counted as a played position on the web client.
        for (int n = 1; n < history.size(); n++) {
            Position p = history.get(n);
            if (p.blue==blue && p.orange==orange && p.turn==turn) repeats++;
        }
        draw = repeats >= 3 || history.size() >= 160;
        finished = draw || other == 0 || (passed && targets(own,other)==0);
        return true;
    }
    boolean canUndo() { return !history.isEmpty(); }
    void undo() {
        if (!canUndo()) return;
        Position p;
        do { p = history.remove(history.size()-1); }
        while (p.turn != 1 && !history.isEmpty());
        blue = p.blue; orange = p.orange; turn = p.turn; last = p.last;
        finished = draw = passed = false;
    }

    // Casual: noisy one-ply evaluation. Expert: iterative deepening with a time budget.
    static int choose(long own, long other, boolean hard) {
        if (own==0 || other==0 || targets(own,other)==0) return -1;
        Search search = new Search(hard);
        int first = numberOfTrailingZeros(targets(own,other));
        int result = numberOfTrailingZeros(REACH[first] & own)*N + first;
        for (int depth=1; depth <= (hard ? 7 : 1); depth++) {
            int value = search.run(own,other,depth,-1000000,1000000,true);
            if (search.stopped) break;
            result = search.best;
            if (Math.abs(value) >= 10000 || System.nanoTime() >= search.until) break;
        }
        return result;
    }
    private static final class Search {
        final long until = System.nanoTime() + 360_000_000L;
        final boolean hard;
        boolean stopped;
        int best = -1, visits;
        Search(boolean hard) { this.hard = hard; }

        int run(long us,long them,int depth,int alpha,int beta,boolean root) {
            if ((++visits & 127)==0 && (Thread.currentThread().isInterrupted() || System.nanoTime()>=until)) {
                stopped=true; return 0;
            }
            int balance = bitCount(us)-bitCount(them);
            if (us==0 || them==0 || (us|them)==ALL) return balance*10000;
            long open=targets(us,them);
            if (open==0) {
                if (targets(them,us)==0) return balance*10000;
                return -run(them,us,depth,-beta,-alpha,false);
            }
            if (depth==0) return balance*10 + (bitCount(us&CORNERS)-bitCount(them&CORNERS))*6
                    + 2*(bitCount(open)-bitCount(targets(them,us)));
            // All adjacent copies into the same square lead to the same board.
            long copies = 0;
            for (long sources=us; sources!=0; sources&=sources-1) {
                int a=numberOfTrailingZeros(sources);
                long dest=REACH[a] & open & ~(copies & NEAR[a]);
                copies |= NEAR[a];
                for (;dest!=0;dest&=dest-1) {
                    int b=numberOfTrailingZeros(dest);
                    long next=moved(us,them,a,b);
                    int value=-run(them & ~next,next,depth-1,-beta,-alpha,false);
                    if (stopped) return 0;
                    if (!hard) value+=ThreadLocalRandom.current().nextInt(13);
                    if (value>alpha) {
                        alpha=value;
                        if (root) best=a*N+b;
                        if (alpha>=beta) return alpha;
                    }
                }
            }
            return alpha;
        }
    }
}
