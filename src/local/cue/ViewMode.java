package local.cue;

import static java.lang.Math.*;

/** Uses only visible UI. Missing controls by themselves are not a spectator signal. */
final class ViewMode {
    static final int UNKNOWN=0,PLAYER=1,SPECTATOR=2;
    static final String WATCH_KEY="watchAngles14";
    int state;
    long lastTable;
    static int detect(int[] im,int w,int h,Vision.Table t,int[] col){
        if(t==null)return UNKNOWN;
        int letters=0,total=0;
        for(int x0=121;x0<239;x0+=39){
            int gold=0,glow=0;
            for(int x=x0;x<x0+39;x+=2)for(int y=723;y<773;y+=2){
                int c=col[Vision.at(x,y)],r=c>>16&255,g=c>>8&255,b=c&255;
                if(r>190&&g>143&&r-b>42&&r>=g-6)gold++;
                if(r>145&&r-g>36&&g>b+10)glow++;
            }
            if(gold>=24&&glow>=9)letters++;
            total+=gold;
        }
        if(letters>=3&&total>=130)return SPECTATOR;
        int grey=0,bright=0,dark=0;
        for(int row=490;row<=736;row+=4){
            int y=(int)round(t.y+t.sy*row);
            for(int j=-6;j<=6;j+=6){
                int x=(int)round(t.x+t.sx*(494+j));
                if(x<0||y<0||x>=w||y>=h)continue;
                int c=im[y*w+x],r=c>>16&255,g=c>>8&255,b=c&255;
                if(max(r,max(g,b))-min(r,min(g,b))<=20){
                    grey++;if(g>=98)bright++;if(g<72)dark++;
                }
            }
        }
        if(grey>133&&bright>=14&&dark>=38)return PLAYER;
        if(Gauge.read(im,w,h,t)>0)return PLAYER;
        return UNKNOWN;
    }
    int update(Vision.Read r,long ms){
        if(ms-lastTable>900)state=UNKNOWN;
        if(r.table!=null){
            lastTable=ms;
            if(r.view!=UNKNOWN)state=r.view;
        }
        return state;
    }
    static String group(int group){
        return group==Teams.SOLID?"全":group==Teams.STRIPE?"花":group==Teams.EIGHT?"八":"?";
    }
    static String side(int view,Vision.Read r,int choice){
        if(view==SPECTATOR)return "观战中\n左"+group(r.left)+" · 右"+group(r.right);
        if(view==PLAYER)return Teams.label(choice,r)+"\n对战 · 切换";
        return "视角待确认\n等待画面";
    }
}
