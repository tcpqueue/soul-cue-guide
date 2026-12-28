package local.cue;

import android.content.Context;
import android.os.*;
import android.widget.Toast;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;

/** The analysis thread owns the gate, a separate single thread owns the codec and MediaStore. */
final class AutoRecorder {
    interface Status {void change(String s);}
    private final CapturePlan plan;
    private final HandlerThread thread=new HandlerThread("cue-mp4");
    private final Handler encoder,frames,main=new Handler(Looper.getMainLooper());
    private final Context app;
    private final ArrayBlockingQueue<ByteBuffer> pool=new ArrayBlockingQueue<>(3);
    private final Status status;
    private Movie movie;
    private volatile boolean failed;
    volatile int frameRate=30;
    private boolean closed,missing;
    private long began;
    private final Runnable timeout=()->{
        missing=false;
        if(!closed&&planReset())endSegment();
    };
    private boolean planReset(){return plan.reset();}
    AutoRecorder(Context ctx,Handler frames,int mode,int w,int h,Status status){
        app=ctx.getApplicationContext();this.frames=frames;this.status=status;
        plan=new CapturePlan(mode,w,h);
        for(int i=0;i<3;i++)pool.add(CapturePlan.allocate(plan.w,plan.h));
        thread.start();encoder=new Handler(thread.getLooper());
    }
    boolean enabled(){return !failed&&!closed;}
    private void report(String s){main.post(()->{if(!failed||"录制失败".equals(s))status.change(s);});}
    private void message(String s){main.post(()->Toast.makeText(app,s,Toast.LENGTH_LONG).show());}
    private void problem(Exception e){
        if(failed)return;
        failed=true;
        if(movie!=null){
            Movie m=movie;movie=null;
            try{m.finish();}catch(Exception ignored){}
        }
        report("录制失败");
        String reason=e instanceof IOException&&e.getMessage()!=null&&e.getMessage().contains("200 MB")?
            "空间不足 200 MB":"请检查可用空间和视频编码支持";
        message("自动录制已停止，"+reason);
    }
    private void save()throws IOException{
        if(movie==null)return;
        Movie m=movie;movie=null;
        if(m.finish())message("已保存到 Movies/CueGuide");
    }
    private void endSegment(){
        prev="";report("待录");
        encoder.post(()->{try{save();}catch(Exception e){problem(e);}});
    }
    void accept(Vision.Table t,int[] pixels,long timeNs){
        if(!enabled())return;
        long ms=timeNs/1000000;
        int action=plan.step(t,ms);
        if(t!=null&&missing){frames.removeCallbacks(timeout);missing=false;}
        if(action==CapturePlan.FINISH){frames.removeCallbacks(timeout);missing=false;endSegment();return;}
        if(action==CapturePlan.IGNORE){
            if(plan.active()&&!missing){missing=true;prev="";frames.postDelayed(timeout,CapturePlan.LOST_MS);report("暂停录制");}
            return;
        }
        if(action==CapturePlan.BEGIN||action==CapturePlan.ROLL){
            began=ms;
            encoder.post(()->{
                if(failed)return;
                try{save();}catch(Exception e){problem(e);}
            });
        }
        long sec=(ms-began)/1000;
        String s="● 录 "+(sec/60)+":"+(sec%60<10?"0":"")+(sec%60);
        if(!s.equals(prev)){prev=s;report(s);}
        ByteBuffer frame=pool.poll();
        if(frame==null)return; // bounded latency even if the encoder cannot keep up
        plan.copy(pixels,frame);
        encoder.post(()->{
            try{
                if(failed)return;
                if(movie==null){
                    Movie m=new Movie(app);
                    try{m.start(plan,timeNs);frameRate=m.frameRate;movie=m;}catch(Exception e){m.release();throw e;}
                }
                movie.write(frame,timeNs);
            }catch(Exception e){problem(e);}
            finally{pool.offer(frame);}
        });
    }
    private String prev="";
    void close(Runnable finished){
        if(closed)return;
        closed=true;frames.removeCallbacks(timeout);plan.reset();
        encoder.post(()->{
            try{save();}catch(Exception e){problem(e);}
            finally{thread.quitSafely();main.post(finished);}
        });
    }
}
