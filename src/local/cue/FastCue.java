package local.cue;
import java.nio.IntBuffer;
import static java.lang.Math.*;

/** Lightweight search on the predicted cue path while a full board analysis is busy.
 * Uses only neutral colours, so the same routine accepts native RGBA and packed ARGB. */
final class FastCue {
    static boolean neutral(int c){
        int a=c&255,b=(c>>8)&255,d=(c>>16)&255,low=min(a,min(b,d));
        return low>115&&max(a,max(b,d))-low<34;
    }
    static Vision.Dot find(IntBuffer pixels,int stride,int w,int h,Vision.Read aim){
        if(aim==null||aim.cue<0||aim.table==null||aim.ghost==null)return null;
        Vision.Table t=aim.table;Vision.Dot cue=aim.balls.get(aim.cue);
        double span=cue.dist(aim.ghost),ux=cos(aim.angle),uy=sin(aim.angle);
        if(span<55||t.sx<.46||t.sy<.46||span>950)return null;
        double x=t.x+t.sx*cue.x,y=t.y+t.sy*cue.y;
        int first=0,last=0,hits=0;
        for(int s=-16;s<=span+14;s+=3){
            int grey=0;
            for(int v=-10;v<=10;v+=5){
                int a=(int)round(x+t.sx*(s*ux-v*uy)),b=(int)round(y+t.sy*(s*uy+v*ux));
                if(a<0||a>=w||b<0||b>=h)return null;
                if(neutral(pixels.get(b*stride+a)))grey++;
            }
            if(grey<3)continue;
            if(hits==0||s-last>8){first=s;hits=0;}
            last=s;hits++;
            if(hits<8||last-first<21)continue;
            int cx=(int)round(x+t.sx*(first+15)*ux),cy=(int)round(y+t.sy*(first+15)*uy);
            int rx=(int)ceil(t.sx*22),ry=(int)ceil(t.sy*22);
            if(cx<rx||cx+rx>=w||cy<ry||cy+ry>=h)return null;
            int weight=0,sx=0,sy=0;
            for(int j=-ry;j<=ry;j++)for(int i=-rx;i<=rx;i++){
                if(!neutral(pixels.get((cy+j)*stride+cx+i)))continue;
                weight++;sx+=i;sy+=j;
            }
            double area=weight/(t.sx*t.sy);
            if(area<610||area>1120)return null;
            double px=(cx+sx/(double)weight-t.x)/t.sx,py=(cy+sy/(double)weight-t.y)/t.sy;
            double along=(px-cue.x)*ux+(py-cue.y)*uy;
            if(along<9||along>span-5||abs((px-cue.x)*uy-(py-cue.y)*ux)>3.5)return null;
            if(Coach.near(aim,new Vision.Dot(px,py),7))return null;
            return new Vision.Dot(px,py);
        }
        return null;
    }
}
