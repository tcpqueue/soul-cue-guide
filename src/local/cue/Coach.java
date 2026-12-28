package local.cue;

import java.util.*;
import static java.lang.Math.*;

/** Analysis-thread state machine. Retains centroids and colour statistics, never screen buffers. */
final class Coach {
    final Calibration profile;
    private Vision.Read armed,previous;
    private Physics.Result forecast;
    private long lastAim,since,depart,lastFrame,quiet;
    private boolean launched;
    private int evidence,missing;
    private final ArrayList<Flight> tracks=new ArrayList<>();
    final List<Calibration.Reading> last=new ArrayList<>();
    Coach(Calibration c){profile=c;}
    boolean watching(){return armed!=null&&forecast!=null;}
    boolean following(){return watching()&&depart!=0;}
    boolean moving(){return launched;}
    private static boolean tableMatches(Vision.Read a,Vision.Read b){
        if(a==null||b==null||a.table==null||b.table==null)return false;
        Vision.Table x=a.table,y=b.table;
        return abs(x.x-y.x)<=3&&abs(x.y-y.y)<=3&&abs(x.sx-y.sx)<.009&&abs(x.sy-y.sy)<.009;
    }
    private static boolean stable(Vision.Read a,Vision.Read b){
        if(!tableMatches(a,b)||a.cue<0||b.cue<0||a.ghost==null||b.ghost==null)return false;
        if(a.ghost.dist(b.ghost)>3.5||a.balls.get(a.cue).dist(b.balls.get(b.cue))>3.5)return false;
        if(cos(a.angle-b.angle)<.9992||(a.target<0)!=(b.target<0))return false;
        return a.target<0||a.balls.get(a.target).dist(b.balls.get(b.target))<3.5&&cos(a.normal-b.normal)>.996;
    }
    static boolean near(Vision.Read r,Vision.Dot point,double radius){
        for(Vision.Dot d:r.balls)if(abs(point.x-d.x)<radius&&point.dist(d)<radius)return true;
        return false;
    }
    static boolean white(Vision.Dot d){return d.white>.865&&d.chroma<.084&&d.score>80;}
    private void clear(){
        armed=previous=null;forecast=null;tracks.clear();
        depart=lastAim=since=lastFrame=quiet=0;launched=false;evidence=missing=0;
    }
    private void prepare(){
        tracks.clear();
        if(armed.balls.size()>18)return;
        for(Physics.Segment s:forecast.lines){
            if(hypot(s.ex-s.x,s.ey-s.y)<40)continue;
            if(s.depth>=2&&s.kind>=3&&s.incoming!=null){
                tracks.add(new Flight(armed,forecast,s,s.kind));continue;
            }
            if(s.depth!=1)continue;
            int kind=-1;
            if(s.id==armed.cue)kind=forecast.kick?Calibration.RAIL:Calibration.CUE;
            else if(s.id==armed.target)kind=Calibration.OBJECT;
            if(kind>=0&&forecast.direction[kind]!=0)tracks.add(new Flight(armed,forecast,s,kind));
        }
    }
    boolean finish(String reason){
        if(!launched){clear();return false;}
        last.clear();
        if(reason==null)for(Flight f:tracks){
            Calibration.Reading r=f.read();
            if(r!=null)last.add(r);
        }
        boolean multi=forecast.contacts>1||forecast.contacts+forecast.banks>=2;
        if(multi)profile.chainShots++;
        if(reason==null)reason=tracks.isEmpty()?"没有足够长的分段":multi?"连撞分段未能连续确认":"有效轨迹太短或不连续";
        profile.finish(last,reason);clear();return true;
    }
    // Call once per captured frame, never on a UI-only recomputation.
    boolean accept(Vision.Read observed,Vision.Read board,Physics.Result predicted,long ms){
        boolean done=false;
        if(observed.aim&&predicted!=null&&board!=null){
            if(launched)done=finish(ms-lastFrame>310?"采样中断":null);
            if(depart!=0)clear();
            boolean matches=ms>=lastAim&&ms-lastAim<=300&&stable(armed,board);
            if(!matches){since=ms;forecast=null;}
            armed=board;lastAim=ms;
            forecast=ms-since>=55&&board.quality>=.57?predicted:null;
            return done;
        }
        if(!watching()){if(armed!=null)clear();return false;}
        if(observed.table==null||!tableMatches(armed,observed)){
            if(++missing>=2||ms-lastAim>400)return finish("球桌丢失");
            return false;
        }
        if(observed.ghost!=null){
            if(ms-lastAim>260)return finish("瞄准点不清");
            return false;
        }
        if((lastFrame!=0&&ms-lastFrame>310)||(lastFrame==0&&ms-lastAim>320))return finish("采样中断");
        lastFrame=ms;missing=0;
        if(depart==0){depart=ms;prepare();}
        if(observed.balls.size()>18||observed.balls.isEmpty())return finish("画面遮挡");
        int fixed=0;
        for(int i=0;i<armed.balls.size();i++){
            if(i==armed.cue||i==armed.target)continue;
            if(near(observed,armed.balls.get(i),5))fixed++;
        }
        Vision.Dot cue=armed.balls.get(armed.cue);
        boolean left=!near(observed,cue,8);
        boolean cueSeen=false;
        for(Vision.Dot d:observed.balls)if(white(d)&&d.dist(cue)>9&&!near(armed,d,6)){
            double dx=d.x-cue.x,dy=d.y-cue.y;
            double along=dx*cos(armed.angle)+dy*sin(armed.angle);
            double off=abs(dx*sin(armed.angle)-dy*cos(armed.angle));
            if(along>5&&off<max(7,along*.055)||d.dist(armed.ghost)<170)cueSeen=true;
        }
        if(!launched&&fixed<max(0,(armed.balls.size()-3)/2))return finish("球局变化");
        boolean struck=false;
        if(left||launched)for(Flight f:tracks){
            int prior=f.count;
            if(f.count==0&&ms-depart>(f.type>=3?4100:1600))f.over=true;
            f.observe(observed,ms);
            if((f.type==Calibration.OBJECT||f.type==Calibration.RELAY)&&f.count>prior&&!near(observed,f.subject,9))struck=true;
        }
        if(!launched){
            if(ms-depart>620){clear();return false;}
            if(left&&(cueSeen||struck))evidence++;
            else if(!left)evidence=0;
            if(evidence>=2)launched=true;
        }
        boolean resting=previous!=null&&observed.balls.size()==previous.balls.size();
        if(resting)for(Vision.Dot d:observed.balls)if(!near(previous,d,2.3)){resting=false;break;}
        previous=observed;
        if(!resting||!launched)quiet=0;
        else if(quiet==0)quiet=ms;
        if(launched&&((quiet!=0&&ms-quiet>370)||ms-depart>=5600))return finish(null);
        return false;
    }
    private static final class Flight {
        final int type;
        final Vision.Dot subject;
        final Physics.Segment incoming;
        final boolean cue;
        long approach=-1000;
        final Vision.Read before;
        final double x,y,ux,uy,sign,applied,maxRange;
        final double[] along=new double[48],across=new double[48];
        int count,miss;
        double progress;
        boolean over,invalid;
        long lastMs;
        Flight(Vision.Read board,Physics.Result p,Physics.Segment s,int type){
            this.type=type;subject=board.balls.get(s.id);before=board;incoming=s.incoming;cue=s.id==board.cue;
            x=s.x;y=s.y;
            double span=hypot(s.ex-x,s.ey-y);
            // The drawn endpoint may be pushed out of the next rail by the integrator.
            double heading=type<3?p.heading[type]:s.heading;
            ux=cos(heading);uy=sin(heading);
            sign=type<3?p.direction[type]:s.sign;
            applied=type<3?toDegrees(p.rotation[type])*sign:s.applied;
            maxRange=min(320,s.event==Physics.END?max(span,210):span+6);
        }
        boolean sameBall(Vision.Dot d){
            if(cue)return white(d);
            if(subject.group==Teams.NONE||d.group!=subject.group||d.score<78)return false;
            if(subject.group==Teams.EIGHT)return true;
            return subject.chroma>.08&&d.chroma>.075&&cos(d.hue-subject.hue)>.944&&abs(d.brightness-subject.brightness)<68;
        }
        boolean incomingSeen(Vision.Read frame){
            if(incoming==null)return false;
            double a=incoming.ex-incoming.x,b=incoming.ey-incoming.y,l=hypot(a,b);
            if(l<1)return false;
            a/=l;b/=l;
            Vision.Dot from=before.balls.get(incoming.id);
            for(Vision.Dot d:frame.balls){
                if(incoming.id==before.cue?!white(d):from.group!=d.group||d.score<77||
                    (from.group!=Teams.EIGHT&&cos(d.hue-from.hue)<.93))continue;
                double u=incoming.ex-d.x,v=incoming.ey-d.y,t=u*a+v*b;
                if(t>=-4&&t<=min(121,l+3)&&abs(v*a-u*b)<7&&!near(before,d,6))return true;
            }
            return false;
        }
        void observe(Vision.Read frame,long ms){
            if(over||invalid)return;
            if(type>=3&&count==0){
                if(incomingSeen(frame))approach=ms;
                boolean departed=type==Calibration.RELAY&&hypot(subject.x-x,subject.y-y)<4
                      &&!near(frame,subject,8);
                if(!departed&&ms-approach>210)return;
            }
            double a=0,b=0;int possible=0;
            for(Vision.Dot d:frame.balls){
                if(!sameBall(d)||near(before,d,6.5))continue;
                double dx=d.x-x,dy=d.y-y;
                double u=dx*ux+dy*uy,v=dy*ux-dx*uy;
                if(u<9||u>maxRange||abs(v)>max(7,u*.235))continue;
                if(u<progress-4)continue;
                if(count==0&&u>(type>=3?116:164))continue;
                if(type>=3){
                    double ix=incoming.ex-incoming.x,iy=incoming.ey-incoming.y;
                    double cross=abs((d.y-incoming.ey)*ix-(d.x-incoming.ex)*iy)/hypot(ix,iy);
                    if(type!=Calibration.RELAY&&cross<4&&(d.x-incoming.ex)*ix+(d.y-incoming.ey)*iy<0)continue;
                }
                if(type==Calibration.RAIL){
                    // Whiteness alone cannot distinguish a ball still approaching the cushion.
                    double pre=dx*cos(before.angle)+dy*sin(before.angle);
                    double cross=dx*sin(before.angle)-dy*cos(before.angle);
                    if(pre<0&&abs(cross)<max(4,-pre*.035))continue;
                }
                a=u;b=v;possible++;
            }
            if(possible>1){invalid=true;return;}
            if(possible==0){if(count>0&&++miss>2)over=true;return;}
            if(a<progress+2.4)return;
            if(count>0&&(ms-lastMs>190||a-progress>160)){over=true;return;}
            // A second hit, rebound or identity change ends the straight interval.
            if(count>=2&&abs(b-across[count-1]*a/progress)>4.8){over=true;return;}
            along[count]=a;across[count]=b;progress=a;count++;lastMs=ms;miss=0;
            if(count==along.length||a>=maxRange-6)over=true;
        }
        Calibration.Reading read(){
            if(invalid||count<3||progress<(type<3?60:48)||progress-along[0]<(type<3?35:27))return null;
            double sum=0,den=0;
            for(int i=0;i<count;i++){sum+=along[i]*across[i];den+=along[i]*along[i];}
            double k=sum/den,squared=0;
            for(int i=0;i<count;i++){
                double err=across[i]-along[i]*k;
                if(abs(err)>3.3)return null;
                squared+=err*err;
            }
            if(squared/count>2.7)return null;
            double raw=applied+(sign==0?1:sign)*toDegrees(atan(k));
            if(abs(raw)>Calibration.REJECT[type])return null;
            return new Calibration.Reading(type,raw,applied,count,progress,sign!=0);
        }
    }
}
