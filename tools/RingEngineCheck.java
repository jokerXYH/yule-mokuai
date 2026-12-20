package com.yulemokuai.game;

import static com.yulemokuai.game.RingEngine.*;

/** Plain JDK check, run with assertions enabled. */
public class RingEngineCheck {
    public static void main(String[] args) {
        RingEngine game = new RingEngine();
        assert !game.play(0,48);
        assert !game.play(0,3);
        assert game.play(0,8) && game.blue==bits(0,8,48);
        int move = choose(game.orange,game.blue,true);
        assert move>=0 && game.play(move/N, move%N);
        game.undo();
        assert game.blue==bits(0,48) && game.orange==bits(6,42);
        assert !game.canUndo() && game.turn==1 && game.last==-1;
        assert game.play(0,16) && game.blue==bits(16,48);
        game.undo();
        // Guided move #3 and the open quiz.
        assert moved(bits(23),bits(17,18,25,31),23,24)==bits(23,24,17,18,25,31);
        assert moved(bits(29,37),bits(15,17,18,25,32),37,24)==bits(29,24,17,18,25,32);
        game.blue=ALL^bits(0,48,46); game.orange=bits(0);
        assert game.play(47,48) && !game.finished && game.passed && game.turn==1;
        assert game.play(47,46) && game.finished;
        game.undo();
        assert !game.finished && game.turn==1 && game.last==48;
        game = new RingEngine();
        game.blue=bits(0);game.orange=bits(9);
        assert game.play(0,8) && game.finished && game.orange==0;
        game = new RingEngine();
        for (int i=0;i<2;i++){
            assert game.play(0,2) && game.play(6,4);
            assert game.play(2,0) && game.play(4,6);
        }
        assert game.play(0,2) && game.draw && game.finished;
        game.undo(); assert !game.finished && !game.draw;
        for (int n=0;n<50;n++){
            game=new RingEngine();
            int plies=0;
            while (!game.finished) {
                if (++plies>160) throw new AssertionError("move limit");
                long us=game.turn==1?game.blue:game.orange;
                long them=game.turn==1?game.orange:game.blue;
                int m=choose(us,them,false);
                if (m<0 || !game.play(m/N,m%N) || (game.blue&game.orange)!=0) throw new AssertionError("illegal move");
            }
        }
        System.out.println("Ring: moves, quiz, pass, terminal, repetition, undo and 50 complete games passed.");
    }
}
