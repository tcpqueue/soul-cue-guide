package local.cue;

import java.nio.*;
import static java.lang.Math.*;

/** Shared by capture and desktop replay. Only a positively located table may supply pixels. */
public final class CapturePlan {
    static final int OFF=0,FULL=1,TABLE=2;
    static final long LOST_MS=1500, SPLIT_MS=180_000;
    static final int IGNORE=0,WRITE=1,BEGIN=2,ROLL=3,FINISH=4;
    final int mode,w,h,sw,sh;
    private Vision.Table anchor;
    private boolean open;
    private int hits;
    private long lastValid=-1,start=-1;
    private final int[] row,columns;
    CapturePlan(int mode,int width,int height){
        this.mode=mode;sw=width;sh=height;
        w=mode==TABLE?512:width;h=mode==TABLE?928:height;
        row=new int[w];columns=new int[w];
    }
    boolean active(){return open;}
    int step(Vision.Table t,long ms){
        if(mode==OFF)return IGNORE;
        if(t==null){
            hits=0;
            if(open&&ms-lastValid>=LOST_MS){reset();return FINISH;}
            return IGNORE;
        }
        boolean stale=lastValid>=0&&ms-lastValid>=LOST_MS;
        if(stale&&!open)hits=0;
        lastValid=ms;
        if(open && (stale||ms-start>=SPLIT_MS)){
            start=ms;anchor=t;return ROLL;
        }
        if(!open){
            if(++hits<2)return IGNORE;
            open=true;start=ms;anchor=t;return BEGIN;
        }
        if(abs(anchor.x-t.x)>2||abs(anchor.y-t.y)>2||abs(anchor.sx-t.sx)>.006||abs(anchor.sy-t.sy)>.006)anchor=t;
        return WRITE;
    }
    boolean reset(){
        boolean had=open;open=false;hits=0;anchor=null;lastValid=-1;start=-1;return had;
    }
    static ByteBuffer allocate(int w,int h){
        return ByteBuffer.allocateDirect(w*h*4).order(ByteOrder.LITTLE_ENDIAN);
    }
    // ARGB ints become BGRA bytes. Never retain rows outside the selected rectangle.
    void copy(int[] argb,ByteBuffer dst){
        if(!open||anchor==null)throw new IllegalStateException("No active table");
        dst.clear();IntBuffer out=dst.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        if(mode==FULL){out.put(argb,0,w*h);return;}
        double cx=anchor.x+Vision.W*anchor.sx/2,cy=anchor.y+Vision.H*anchor.sy/2;
        int left=(int)round(cx-w/2.0),top=(int)round(cy-h/2.0);
        if(anchor.sx==1&&anchor.sy==1&&left>=0&&top>=0&&left+w<=sw&&top+h<=sh){
            for(int y=0;y<h;y++)out.put(argb,(top+y)*sw+left,w);
            return;
        }
        for(int x=0;x<w;x++)columns[x]=(int)round(cx+(x-w/2.0)*anchor.sx);
        for(int y=0;y<h;y++){
            int sy=(int)round(cy+(y-h/2.0)*anchor.sy);
            for(int x=0;x<w;x++){
                int sx=columns[x];
                row[x]=sy<0||sy>=sh||sx<0||sx>=sw?0xff000000:argb[sy*sw+sx];
            }
            out.put(row);
        }
    }
}
