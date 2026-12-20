package com.yulemokuai.game;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import androidx.appcompat.app.AlertDialog;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.yulemokuai.game.RingEngine.*;
import static com.yulemokuai.game.UiUtil.*;

/** Native star chart. Practice positions never touch the match or its undo stack. */
final class RingView extends View {
    private static final String[] STEPS = {"复制","跳跃","翻转","小测"};
    private static final long[] BLUE = {bits(23),bits(22),bits(23),bits(29,37)};
    private static final long[] ORANGE = {bits(33),bits(40),bits(17,18,25,31),bits(15,17,18,25,32)};
    private static final String[] PICK = {"点亮起的蓝棋，准备落子。","选中蓝棋，试试跳远一点。","点蓝棋，把周围橙棋翻成蓝。","自由选点，一步翻转至少 3 枚橙棋。"};
    private static final String[] DROP = {"点实心点复制，原棋保留。","跳入空心圈，原位会腾空。","落子后，周围一圈橙棋都会变蓝。","挑一个能翻转至少 3 枚橙棋的位置。"};
    private static final String RULES = "你执蓝棋先手。近一格复制，远两格跳跃，斜向也可以。落点周围八格的对方棋子都会翻转。\n\n无路可走自动让行。消灭对手或双方无路时，多子者胜。局面重复三次或满 160 手和棋。";
    private final GamePrefs prefs;
    private final GameAudio audio;
    private final GameHaptics haptics;
    private final Runnable home;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint paper = new Paint();
    private final Bitmap blueStone, orangeStone, emblem;
    private final RectF grid = new RectF(), box = new RectF();
    private final RectF[] buttons = new RectF[6];
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Future<?> thinking;
    private int epoch;
    private RingEngine match = new RingEngine();
    private int selected=-1, previousSelection=-1, down=-1, step=-1;
    private boolean replay, showHint, active, hard, dialogOpen;
    private long practiceBlue, practiceOrange;
    private String message="";
    private float topInset, bottomInset, dp, cell, top, left, width;
    private int from=-1, to=-1, mover, duration;
    private long flips, started;
    private Runnable afterMove;

    RingView(Context context, GamePrefs prefs, GameAudio audio, GameHaptics haptics, Runnable home) {
        super(context);
        this.home=home;
        this.prefs=prefs;
        this.audio=audio;
        this.haptics=haptics;
        hard=prefs.ringHard();
        paper.setShader(loadPattern(context,R.drawable.tex_xuan_paper));
        blueStone=BitmapFactory.decodeResource(getResources(),R.drawable.ring_blue);
        orangeStone=BitmapFactory.decodeResource(getResources(),R.drawable.ring_orange);
        emblem=BitmapFactory.decodeResource(getResources(),R.drawable.emblem_ring);
        for (int i=0;i<buttons.length;i++) buttons[i]=new RectF();
        setContentDescription("星环棋，蓝方先手");
        if (!prefs.ringTrained()) guide(0);
    }
    private boolean teaching(){ return step>=0; }
    private long blue(){ return teaching()?practiceBlue:match.blue; }
    private long orange(){ return teaching()?practiceOrange:match.orange; }

    void resume() {
        active=true;
        if (afterMove!=null) post(finishAnimation);
        else schedule();
        invalidate();
    }
    void pause() {
        active=false;
        cancelAI();
        removeCallbacks(finishAnimation);
    }
    void release() { pause(); executor.shutdownNow(); }
    private void cancelAI() {
        epoch++;
        removeCallbacks(launchAI);
        if (thinking!=null) thinking.cancel(true);
        thinking=null;
    }
    private void schedule() {
        if (!active || teaching() || dialogOpen || afterMove!=null) return;
        if (match.finished) {
            int diff=Long.bitCount(match.blue)-Long.bitCount(match.orange);
            String title=match.draw||diff==0?"平局":diff>0?"蓝方胜利":"橙方胜利";
            dialogOpen=true;
            new AlertDialog.Builder(getContext()).setTitle(title)
                    .setMessage(counts()+"\n最高占子 "+prefs.getBest("ring")+" 枚")
                    .setCancelable(false)
                    .setPositiveButton("再来一局",(d,i)->{dialogOpen=false; reset();})
                    .setNegativeButton("返回大厅",(d,i)->home.run()).show();
        } else if (match.turn==2 && thinking==null) {
            removeCallbacks(launchAI);
            postDelayed(launchAI,190);
        }
    }
    private final Runnable launchAI = () -> {
        if (!active || teaching() || dialogOpen || match.finished || match.turn!=2) return;
        final int key=++epoch;
        final long own=match.orange, other=match.blue;
        final boolean expert=hard;
        thinking=executor.submit(()->{
            int move=choose(own,other,expert);
            post(()->{
                if (!active || epoch!=key) return;
                thinking=null;
                if (move>=0) play(move/N,move%N);
            });
        });
    };
    private final Runnable finishAnimation = () -> {
        if (!active || afterMove==null) return;
        Runnable next=afterMove;
        afterMove=null;
        next.run();
        invalidate();
    };
    private void cancelMotion(){
        removeCallbacks(finishAnimation);
        afterMove=null;
        down=-1;
    }
    private void reset(){
        cancelAI(); cancelMotion();
        selected=-1; message="";
        if (teaching()) guide(0);
        else match=new RingEngine();
        invalidate();
    }
    private void guide(int n) {
        cancelAI(); cancelMotion();
        step=n; selected=-1; showHint=false; message="";
        practiceBlue=BLUE[n]; practiceOrange=ORANGE[n];
        invalidate();
    }
    private void returnToMatch(){
        cancelMotion();
        prefs.markRingTrained();
        step=-1; selected=replay?previousSelection:-1;
        message=""; dialogOpen=false;
        invalidate(); schedule();
    }
    private void lessonResult(boolean success) {
        if (!success) {
            guide(3);
            message="还差一点。试试跳到橙棋之间，可点提示。";
        } else if (step<3) guide(step+1);
        else {
            dialogOpen=true;
            new AlertDialog.Builder(getContext()).setTitle("教学完成！").setMessage(RULES)
                    .setCancelable(false)
                    .setPositiveButton(replay?"返回对局":"开始对局",(d,i)->returnToMatch())
                    .setNegativeButton("再看一遍",(d,i)->{dialogOpen=false;guide(0);}).show();
        }
    }
    private void bad(String text){
        message=text; audio.invalid(); haptics.invalid(); invalidate();
    }
    private void select(int i){
        if (afterMove!=null || (!teaching() && (match.turn!=1 || match.finished))) return;
        message="";
        if ((blue() & 1L<<i)!=0) {
            selected=selected==i?-1:i;
            audio.select(); haptics.tap(); invalidate(); return;
        }
        if (!legal(blue(),orange(),selected,i)) {
            bad(selected<0?"先点自己的蓝棋。":"请选择亮起的空位。"); return;
        }
        if (teaching() && step<3 && i!=24) { bad("请点金色方框标记的落点。"); return; }
        play(selected,i);
    }
    private void play(int a,int b) {
        from=a; to=b; mover=teaching()?1:match.turn;
        flips=(mover==1?orange():blue()) & NEAR[b];
        if (teaching()) {
            practiceBlue=moved(practiceBlue,practiceOrange,a,b);
            practiceOrange &= ~practiceBlue;
            boolean success=step!=3 || Long.bitCount(flips)>=3;
            message=step==0?"复制成功！蓝棋多了一枚。":step==1?"跳跃成功！原位置已清空。":
                    "这一手翻转了 "+Long.bitCount(flips)+" 枚橙棋。";
            afterMove=()->lessonResult(success);
        } else {
            if (!match.play(a,b)) return;
            prefs.updateBest("ring",Long.bitCount(match.blue));
            message=match.passed&&!match.finished?(match.turn==1?"橙方无路，请继续落子。":"蓝方无路，橙方继续。"):"";
            afterMove=this::schedule;
        }
        selected=-1;
        audio.select(); haptics.pop();
        started=SystemClock.uptimeMillis();
        duration=Build.VERSION.SDK_INT>=26&&!ValueAnimator.areAnimatorsEnabled()?0:320+Long.bitCount(flips)*55;
        postDelayed(finishAnimation,duration+(teaching()?520:20));
        invalidate();
    }
    private void press(int id) {
        if (id>=10) {select(id-10); return;}
        audio.select(); haptics.tap();
        if (id==0) {home.run();return;}
        if (id==1) {reset();return;}
        if (teaching()) {
            if (id==2 && step>0) guide(step-1);
            if (id==3 && step==3 && afterMove==null) {
                showHint=true; selected=-1; message="试试用下方的蓝棋，跳到橙棋中间。";
            }
            if (id==5) returnToMatch();
        } else if (id==2 && match.canUndo()) {
            cancelAI();cancelMotion();match.undo();selected=-1;message="";
        } else if (id==3) {
            hard=!hard;prefs.ringHard(hard);
            cancelAI();schedule();
        } else if (id==4 && !match.finished) {
            cancelAI();dialogOpen=true;
            new AlertDialog.Builder(getContext()).setTitle("星环棋").setMessage(RULES)
                    .setPositiveButton("明白了",null).setOnDismissListener(d->{dialogOpen=false;schedule();}).show();
        } else if (id==5 && !match.finished) {
            replay=true; previousSelection=selected; guide(0);
        }
        invalidate();
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT>=30) {
            Insets sys=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            topInset=sys.top;bottomInset=sys.bottom;
        } else {
            topInset=insets.getSystemWindowInsetTop();bottomInset=insets.getSystemWindowInsetBottom();
        }
        invalidate();return super.onApplyWindowInsets(insets);
    }
    private void text(Canvas c,String label,float x,float y,float size,int color,float maxWidth){
        p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(size>=17?serifBold():sansBold());
        p.setTextSize(size*dp);
        float measured=p.measureText(label);
        if (measured>maxWidth) p.setTextSize(p.getTextSize()*maxWidth/measured);
        c.drawText(label,x,y-(p.ascent()+p.descent())/2,p);
    }
    private void button(Canvas c,int id,float x,float y,float w,String label,boolean enabled){
        buttons[id].set(x,y,x+w,y+40*dp);
        drawButton(c,buttons[id],label,enabled?(id==3?OCHRE_LIGHT:PAPER_CARD):PAPER_WARM,
                enabled?INK:INK_MUTED,1.7f*dp,3*dp,id==down?1:0,p,Math.min(13*dp,(w-9*dp)/label.length()));
    }
    private String counts(){
        return "蓝 "+Long.bitCount(blue())+"　对　橙 "+Long.bitCount(orange());
    }
    private String instruction(){
        if (!message.isEmpty()) return message;
        if (teaching()) return selected<0?PICK[step]:DROP[step];
        if (match.turn==2) return "橙方思考中…";
        return selected<0?"你执蓝棋，点一枚棋子，落子同化周围的橙棋。":"实心点复制，空心圈跳跃。再点蓝棋可改选。";
    }
    @Override protected void onDraw(Canvas c) {
        c.drawRect(0,0,getWidth(),getHeight(),paper);
        float h=getHeight()-topInset-bottomInset;
        dp=Math.min(getResources().getDisplayMetrics().density,Math.min(getWidth()/320f,h/570f));
        if (dp<=0) return;
        top=topInset+15*dp;
        width=Math.min(Math.min(480*dp,getWidth()-28*dp),h-270*dp);
        left=(getWidth()-width)/2;
        float mid=getWidth()/2f;
        for (RectF r:buttons) r.setEmpty();
        button(c,0,left,top,70*dp,"‹ 大厅",true);
        button(c,1,left+width-66*dp,top,66*dp,"重开",true);
        box.set(mid-51*dp,top+3*dp,mid-17*dp,top+37*dp);
        c.drawBitmap(emblem,null,box,p);
        text(c,"星环棋",mid+20*dp,top+20*dp,20,INK,70*dp);
        float y=top+56*dp;
        box.set(left,y,left+width,y+42*dp);
        drawPaperCard(c,box,12*dp,PAPER_CARD,INK,2*dp,3*dp,p);
        text(c,teaching()?"教学 "+(step+1)+"/4 · "+STEPS[step]:"蓝方 · 你　"+Long.bitCount(blue()),
                left+width*.25f,y+21*dp,14,INDIGO,width*.47f);
        text(c,teaching()?counts():"橙方 · 电脑　"+Long.bitCount(orange()),left+width*.75f,y+21*dp,14,0xff99441f,width*.47f);
        y+=57*dp;
        if (teaching()){
            box.set(left,y,left+width,y+32*dp);
            drawPaperCard(c,box,8*dp,0xffede2ca,0xffbba375,dp,0,p);
            for(int i=0;i<4;i++){
                p.setStyle(Paint.Style.FILL);p.setColor(i<step?INDIGO:i==step?OCHRE:0xfffbf5e8);
                c.drawCircle(left+(14+15*i)*dp,y+16*dp,4*dp,p);
            }
            text(c,STEPS[step]+" · "+(step==3?"自由选点":selected<0?"先选子":"选落点"),left+width*.52f,y+16*dp,13,INDIGO,width*.5f);
            text(c,(step+1)+" / 4",left+width-30*dp,y+16*dp,12,INDIGO,48*dp);
            y+=42*dp;
        }
        grid.set(left+8*dp,y+8*dp,left+width-8*dp,y+width-8*dp);
        cell=grid.width()/7;
        drawBoard(c);
        y+=width+14*dp;
        box.set(left,y,left+width,y+40*dp);
        if (teaching()) drawPaperCard(c,box,9*dp,PAPER_CARD,0xffc5aa7a,dp,0,p);
        text(c,instruction(),mid,y+20*dp,13,INK_SOFT,width-10*dp);
        y+=50*dp;
        float gap=6*dp;
        if (teaching()){
            float w=Math.min(94*dp,(width-2*gap)/3);
            float x=mid-(step==3?1.5f*w+gap:w+gap/2);
            button(c,2,x,y,w,"上一步",step>0);
            if(step==3)button(c,3,x+w+gap,y,w,"提示",!showHint);
            button(c,5,mid+(step==3?w/2+gap:gap/2),y,w,replay?"返回对局":"跳过教学",true);
        } else {
            float w=(width-3*gap)/4.6f;
            button(c,2,left,y,w,"悔棋",match.canUndo());
            button(c,3,left+w+gap,y,1.6f*w,hard?"难度 · 高手":"难度 · 休闲",true);
            button(c,4,left+2.6f*w+2*gap,y,w,"规则",true);
            button(c,5,left+3.6f*w+3*gap,y,w,"教学",true);
        }
    }

    private float cx(int i){return grid.left+(i%7+.5f)*cell;}
    private float cy(int i){return grid.top+(i/7+.5f)*cell;}
    private void stone(Canvas c,int side,float x,float y,float sx,float sy){
        float r=cell*.41f;
        box.set(x-r*sx,y-r*sy,x+r*sx,y+r*sy);
        p.setAlpha(255);c.drawBitmap(side==1?blueStone:orangeStone,null,box,p);
    }
    private void drawBoard(Canvas c){
        box.set(grid);box.inset(-8*dp,-8*dp);
        drawPaperCard(c,box,7*dp,0xffb99258,INK,2*dp,5*dp,p);
        long b=blue(), o=orange(), available=selected<0?0:REACH[selected]&~(b|o);
        long elapsed=SystemClock.uptimeMillis()-started;
        boolean moving=afterMove!=null && elapsed<duration;
        boolean jump=moving && (NEAR[from] & 1L<<to)==0;
        int pick=teaching()&&afterMove==null&&(step<3||showHint)?(step==3?37:Long.numberOfTrailingZeros(BLUE[step])):-1;
        int target=pick<0?-1:selected<0?pick:24;
        float half=cell/2-1.2f*dp;
        for(int i=0;i<N;i++){
            long bit=1L<<i;
            float x=cx(i),y=cy(i);
            box.set(x-half,y-half,x+half,y+half);
            p.setStyle(Paint.Style.FILL);p.setColor(i%2==0?0xff203853:0xff2a4966);
            c.drawRoundRect(box,3*dp,3*dp,p);
            if(i==target||i==selected){
                p.setColor(0xffffd372);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f*dp);
                c.drawRoundRect(box,4*dp,4*dp,p);
            }
            if((available&bit)!=0){
                p.setColor(0xff82e1e8);p.setStrokeWidth(2*dp);
                p.setStyle((NEAR[selected]&bit)!=0?Paint.Style.FILL:Paint.Style.STROKE);
                c.drawCircle(x,y,cell*.13f,p);
            }
            int side=(b&bit)!=0?1:(o&bit)!=0?2:0;
            if(side==0 || (moving && i==to && elapsed<230))continue;
            float scale=1;
            if(moving && (flips&bit)!=0){
                float phase=clamp01((elapsed-175-55*Long.bitCount(flips&(bit-1)))/145f);
                if(phase<.5f)side=3-side;
                scale=Math.abs(phase*2-1);
            }
            stone(c,side,x,y,scale,1);
            if(!teaching() && match.last==i){
                p.setColor(0xffffffff);p.setStyle(Paint.Style.FILL);
                c.drawCircle(x,y+cell*.3f,2*dp,p);
            }
        }
        if(moving){
            if(elapsed<230){
                float t=elapsed/230f, height=jump?cell*2*t*(1-t):0;
                float x=cx(from)+(cx(to)-cx(from))*t, y=cy(from)+(cy(to)-cy(from))*t-height;
                stone(c,mover,x,y,jump?1f:.35f+.65f*t,jump?1f:.35f+.65f*t);
            }
            postInvalidateOnAnimation();
        }
        if(target>=0){
            p.setStyle(Paint.Style.FILL);p.setColor(0xffffd372);
            float x=cx(target),y=cy(target)+half;
            Path marker=new Path();
            marker.moveTo(x,y-10*dp);marker.lineTo(x-7*dp,y+3*dp);marker.lineTo(x+7*dp,y+3*dp);marker.close();
            c.drawPath(marker,p);
        }
    }
    private int hit(float x,float y){
        for(int i=0;i<buttons.length;i++) if(buttons[i].contains(x,y))return i;
        if(!grid.contains(x,y))return -1;
        return 10+(int)((x-grid.left)/cell)+7*(int)((y-grid.top)/cell);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        int id=hit(e.getX(),e.getY());
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN: down=id;break;
            case MotionEvent.ACTION_MOVE: if(id!=down)down=-1;break;
            case MotionEvent.ACTION_UP:
                if(id>=0 && down==id)press(id);
                down=-1;break;
            case MotionEvent.ACTION_CANCEL: down=-1;break;
        }
        invalidate();return true;
    }
}
