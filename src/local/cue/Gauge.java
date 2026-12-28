package local.cue;

import static java.lang.Math.*;
import java.nio.IntBuffer;

/** Colour fill on the left of the table. The grey right hand angle control is ignored. */
final class Gauge {
    private static int x(Vision.Table t,int dx){return (int)round(t.x+dx*t.sx);}
    private static int y(Vision.Table t,int dy){return (int)round(t.y+dy*t.sy);}
    static int read(int[] pixels,int w,int h,Vision.Table t){
        if(pixels==null||pixels.length<(long)w*h)return 0;
        return read(pixels,null,w,w,h,t);
    }
    static int rgba(IntBuffer rgba,int pitch,int w,int h,Vision.Table t){
        if(rgba==null||t==null||pitch<w||rgba.limit()<(long)(h-1)*pitch+w)return 0;
        return read(null,rgba,pitch,w,h,t);
    }
    private static int read(int[] pixels,IntBuffer rgba,int pitch,int w,int h,Vision.Table t){
        if(t==null||t.sx<.46||t.sy<.46)return 0;
        int cx=x(t,-89),half=max(3,(int)round(8*t.sx));
        if(cx-half<0||cx+half>=w||y(t,468)<0||y(t,760)>=h)return 0;
        int first=-1,bottom=0,hits=0,green=0,amber=0,hot=0;
        for(int row=469;row<=757;row++){
            int off=y(t,row)*pitch+cx,k=0,g0=0,a0=0,r0=0;
            for(int dx=-half;dx<=half;dx++){
                int c=rgba==null?pixels[off+dx]:rgba.get(off+dx);
                int r=rgba==null?(c>>16)&255:c&255,g=(c>>8)&255,b=rgba==null?c&255:(c>>16)&255;
                if(max(r,g)<155||max(r,g)-b<=85||r+g<205)continue;
                k++;
                if(g>r+15)g0++;
                if(g>120&&r>=g-35)a0++;
                if(r>g+45)r0++;
            }
            if(k>=(first<0?1.25:1.0)*half){
                if(first<0)first=row;
                hits++;bottom=row;
                if(row<522&&g0>=half)green++;
                if(row>=524&&row<=611&&a0>=half)amber++;
                if(row>617&&r0>=half)hot++;
            }else if(first>=0&&row-bottom>6)break;
            if(first<0&&row>495)return 0;
        }
        if(first<0||hits<7||green<5||hits<(bottom-first+1)*.80)return 0;
        if(bottom>564&&amber<15||bottom>656&&hot<10)return 0;
        return min(100,max(1,(int)round((bottom-477)*100./269)));
    }
}
