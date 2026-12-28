package local.cue;

import static java.lang.Math.*;

/** Shot-local meter latch and independent pre-contact velocity fit. Analysis thread only. */
final class Drive {
    static final int PREVIEW=78;
    final Strength model;
    final boolean learn;
    private Vision.Read ready,locked;
    private long aimTime,barTime,previous;
    private int pct,readings;
    private boolean down;
    private Track track;
    int revision,rateFrames;
    long rateStart;
    Drive(Strength s,boolean learn){model=s;this.learn=learn;}
    boolean tracking(){return down||track!=null;}
    boolean pulling(){return down;}
    boolean held(){return pct>0&&(down||previous-barTime<=170);}
    int percent(){return held()?pct:PREVIEW;}
    double run(){return model.speed(percent())/Strength.LOSS;}
    String label(){return (held()?"力度 ":"预览 ")+percent()+"%";}
    private void reset(){ready=locked=null;track=null;down=false;readings=pct=0;}
    // Called on every available image. Never called for a redraw of a previous image.
    void meter(int value,long ms){
        if(ms<=previous||ms-previous>280)reset();
        previous=ms;
        if(tracking())rateFrames++;
        if(value>0&&value<=100){
            if(!down){
                locked=ready!=null&&ms-aimTime<=260?ready:null;
                readings=0;track=null;rateStart=ms;rateFrames=0;
            }
            down=true;barTime=ms;pct=value;readings++;
        }else if(down){
            down=false;
            if(learn&&locked!=null&&ms-barTime<=150&&readings>=2)
                track=new Track(locked,pct,barTime);
            locked=null;readings=0;
        }
    }
    private static boolean sameTable(Vision.Read a,Vision.Read b){
        return a!=null&&b!=null&&a.table!=null&&b.table!=null&&abs(a.table.x-b.table.x)<=3
            &&abs(a.table.y-b.table.y)<=3&&abs(a.table.sx-b.table.sx)<.009&&abs(a.table.sy-b.table.sy)<.009;
    }
    // Use the last unoccluded board during a pull only while the original contact ring is still present.
    Vision.Read observe(Vision.Read r,long ms){
        if(r.table==null){reset();return r;}
        if(r.aim&&r.cue>=0&&r.ghost!=null&&r.quality>=.57&&r.ghost.dist(r.balls.get(r.cue))>10){
            ready=r;aimTime=ms;
        }
        if(down){
            if(!sameTable(locked,r)||r.ghost!=null&&locked.ghost.dist(r.ghost)>3.5)
                locked=ready==r?r:null;
            if(locked!=null&&r.ghost!=null&&locked.ghost.dist(r.ghost)<=3.5
                &&Coach.near(r,locked.balls.get(locked.cue),5))return locked;
        }
        if(track!=null){
            if(!sameTable(track.board,r)||ms-track.last>180||r.ghost!=null&&ms-track.start>185)track=null;
            else if(track.observe(r,ms))complete(ms);
        }
        return r;
    }
    void fast(Vision.Dot d,long ms){
        if(track==null)return;
        if(ms-track.last>180){track=null;return;}
        track.last=ms;
        if(ms-track.start>750||track.n==0&&ms-track.start>330||track.n>0&&ms-track.when[track.n-1]>130){
            complete(ms);return;
        }
        if(d==null)return;
        double dx=d.x-track.origin.x,dy=d.y-track.origin.y;
        double s=dx*track.ux+dy*track.uy;
        if(s>=8&&s<=track.limit&&abs(dx*track.uy-dy*track.ux)<=3.5&&track.add(s,ms))complete(ms);
    }
    private void complete(long ms){
        if(track.n>=2){
            model.lastHz=(int)min(240,round(rateFrames*1000./max(1,ms-rateStart)));
            model.lastPoints=track.n;model.finish(track.percent,track.fit());revision++;
        }
        track=null;ready=null;
    }
    /** Only the unimpeded white ball leading up to the original ghost is usable here. */
    static final class Track {
        final Vision.Read board;
        final int percent;
        final long start;
        long last;
        final double[] pos=new double[32];
        final long[] when=new long[32];
        final double ux,uy,limit;
        final Vision.Dot origin;
        int n;
        Track(Vision.Read b,int value,long time){
            board=b;percent=value;start=last=time;origin=b.balls.get(b.cue);
            ux=cos(b.angle);uy=sin(b.angle);limit=origin.dist(b.ghost)-4;
        }
        boolean observe(Vision.Read r,long ms){
            last=ms;
            if(ms-start>750||n==0&&ms-start>330||n>0&&ms-when[n-1]>130)return true;
            if(r.ghost!=null||Coach.near(r,origin,7))return false;
            double s=0;int possible=0;
            for(Vision.Dot d:r.balls){
                if(!Coach.white(d)||Coach.near(board,d,6))continue;
                double dx=d.x-origin.x,dy=d.y-origin.y,u=dx*ux+dy*uy;
                if(u<8||u>limit||abs(dy*ux-dx*uy)>max(3,u*.015))continue;
                possible++;s=u;
            }
            if(possible>1){n=0;return true;}
            if(possible==0)return false;
            return add(s,ms);
        }
        boolean add(double s,long ms){
            if(n>0&&s<pos[n-1]-4)return true;
            if(n>0&&s<=pos[n-1]+1.8)return false;
            when[n]=ms;pos[n++]=s;
            return n==pos.length||s>limit-3;
        }
        double fit(){
            if(n<3||pos[n-1]<65||pos[n-1]-pos[0]<42||when[n-1]-when[0]<48)return Double.NaN;
            // Video frames can straddle several simulation steps. Search for the initial
            // speed that explains all observed distances on a single decaying trajectory.
            double base=Strength.base(percent),best=Double.POSITIVE_INFINITY,speed=0;
            double q=1-Strength.LOSS,logq=log(q),elapsed=(when[n-1]-when[0])*.060;
            for(double v=base*.60;v<=base*1.40;v+=.015){
                int first=0,prev=0;double loss=0;
                for(int i=0;i<n;i++){
                    double f=1-pos[i]*Strength.LOSS/v;
                    if(f<=0){loss=1e8;break;}
                    int k=(int)round(log(f)/logq);
                    if(k<=prev||k>60){loss=1e8;break;}
                    if(i==0)first=k;
                    if(abs(k-first-(when[i]-when[0])*.06)>3.7){loss=1e8;break;}
                    prev=k;
                    double err=v*(1-pow(q,k))/Strength.LOSS-pos[i];
                    loss+=err*err;
                }
                double timing=prev-first-elapsed;
                double score=loss/n+.15*timing*timing+pow((v/base-1)*1.7,2);
                if(score<best){best=score;speed=v;}
            }
            return best<3.5?speed:Double.NaN;
        }
    }
}
