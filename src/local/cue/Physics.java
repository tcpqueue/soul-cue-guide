package local.cue;

import java.util.ArrayList;
import static java.lang.Math.*;

/** Equal masses, rolling deceleration and damped cushions. Units are table pixels. */
public final class Physics {
    static final double W=Vision.W,H=Vision.H,R=18.15,D=R*2;
    static final double[] RUN={850,1740,3150};
    public static final String[] POWER={"轻","中","重"};
    public static final String[] NAMES={"左上","右上","左中","右中","左下","右下"};
    public static final double[] PX={-2,W+2,-14,W+14,-2,W+2},PY={-2,-2,H/2,H/2,H+2,H+2};
    public static final int END=0,WALL=1,HIT=2,POT=3;
    public static final class Segment{
        public final int id,depth,event;
        public final double x,y,ex,ey;
        final int kind;
        final double sign,applied,heading;
        final Segment incoming;
        Segment(Ball b,int e){
            id=b.id;depth=b.depth;event=e;
            kind=b.role;sign=b.sign;applied=b.applied;heading=b.heading;incoming=b.incoming;
            x=b.startX;y=b.startY;ex=b.x;ey=b.y;
        }
    }
    public static final class Result{
        public final ArrayList<Segment> lines=new ArrayList<>();
        public int contacts,banks,first=-1,pocket=-1,ball=-1,scratch=-1,cue,pots;
        public boolean kick,uncertain,cut,possibleScratch,shortfall;
        boolean automatic;
        Calibration profile;
        public int candidate=-1,support,candidateBall=-1;
        public int agreement;
        public final int[] pocketByBall=new int[18]; // 0 means still on table, otherwise index + 1
        public double gx,gy;
        // Signed adjustment applied to the first clear flight for each role.
        final double[] direction=new double[3],rotation=new double[3],heading=new double[3];
        public String verdict(){
            if(shortfall)return "预计力度不足";
            if(scratch>=0&&pocket<0&&candidate<0)return "白球可能落"+NAMES[scratch]+"袋";
            if((scratch>=0||possibleScratch)&&pocket>=0)return NAMES[pocket]+"袋 · 防白球落袋";
            if(pocket>=0)return NAMES[pocket]+"袋"+(agreement==5&&!uncertain?" · 可进":" · 可能进");
            if(candidate>=0)return NAMES[candidate]+"袋 · 临界";
            if(possibleScratch)return "注意白球落袋";
            if(cut)return "仅显示前段";
            if(agreement>0)return "临界角度";
            return "未见进袋";
        }
        public String kind(){return kick?(contacts>0?"勾球":"碰库"):contacts>1?"连撞":first>=0?"直击":"走位";}
    }
    static final class Ball{
        double x,y,vx,vy,startX,startY;
        int id,depth,role=-1;
        Segment incoming,closed;
        double sign,applied,heading;
        boolean out;
        Ball(int id,Vision.Dot p){this.id=id;x=startX=p.x;y=startY=p.y;}
        double speed(){return sqrt(vx*vx+vy*vy);}
        void close(Result result,int event){
            closed=null;
            if(abs(x-startX)+abs(y-startY)>1.1){closed=new Segment(this,event);result.lines.add(closed);}
            role=-1;incoming=null;sign=applied=0;
            startX=x;startY=y;
        }
    }
    private static void later(Ball b,Result p,int role,double s,Segment from){
        if(b.depth<2||from==null||b.speed()<.00001)return;
        b.role=role;b.incoming=from;b.sign=s;
        b.applied=s==0||p.profile==null?0:p.profile.curves[role].bias;
        b.heading=atan2(b.vy,b.vx)+toRadians(b.applied*s);
        if(b.applied!=0){double v=b.speed();b.vx=v*cos(b.heading);b.vy=v*sin(b.heading);}
    }
    static boolean impact(Ball a,Ball b,double nx,double ny,Result p){
        double rel=(a.vx-b.vx)*nx+(a.vy-b.vy)*ny;
        if(rel<=.00001)return false;
        boolean aMoving=a.speed()>.0001,bMoving=b.speed()>.0001;
        double signed=(a.vy-b.vy)*nx-(a.vx-b.vx)*ny;
        double cut=signed/hypot(a.vx-b.vx,a.vy-b.vy);
        a.close(p,HIT);b.close(p,HIT);
        double j=.988*rel;
        a.vx-=nx*j;a.vy-=ny*j;b.vx+=nx*j;b.vy+=ny*j;
        if(p.first==-1)p.first=(a.id==p.cue?b.id:a.id);
        p.contacts++;
        int dep=max(a.depth,b.depth)+1;
        a.depth=b.depth=dep;
        if(dep>=2&&aMoving!=bMoving){
            Ball in=aMoving?a:b,out=aMoving?b:a;
            later(out,p,Calibration.RELAY,abs(cut)<.07?0:signum(cut),in.closed);
            later(in,p,Calibration.SEPARATE,abs(cut)<.16||abs(cut)>.98?0:signum(cut),in.closed);
        }
        return true;
    }
    static void bank(Ball b,double nx,double ny,double overlap,Result p){
        double v=b.vx*nx+b.vy*ny;
        if(v>=-1e-6)return;
        double extra=0;
        if(p.automatic&&overlap>0&&(abs(nx)<1e-8||abs(ny)<1e-8)&&overlap*b.speed()<=-1.16*v){
            extra=-overlap/v;b.x-=extra*b.vx;b.y-=extra*b.vy;
        }else{b.x+=overlap*nx;b.y+=overlap*ny;}
        b.close(p,WALL);
        if(p.contacts==0 && b.id==p.cue)p.kick=true;
        p.banks++;b.depth++;
        double bounce=p.automatic&&(abs(nx)<1e-8||abs(ny)<1e-8)?1.0:.82;
        b.vx=(b.vx-2*v*nx)*bounce;b.vy=(b.vy-2*v*ny)*bounce;
        if(b.depth>=2&&(abs(nx)<1e-8||abs(ny)<1e-8)){
            double side=(b.vy*nx-b.vx*ny)/b.speed();
            later(b,p,Calibration.REBOUND,abs(side)<.07||abs(side)>.985?0:signum(side),b.closed);
        }
        b.x+=extra*b.vx;b.y+=extra*b.vy;
    }
    static void edge(Ball b,Result p){
        boolean right=b.x>W/2,bottom=b.y>H/2;
        double x=right?W-b.x:b.x,y=bottom?H-b.y:b.y;
        double sx=right?-1:1,sy=bottom?-1:1;
        int pocket=-1;
        // Mouth capture zones and rounded cushion noses.
        if((x+2)*(x+2)+(y+2)*(y+2)<27*27) pocket=(bottom?4:0)+(right?1:0);
        else if((x+14)*(x+14)+(H/2-y)*(H/2-y)<27*27)pocket=2+(right?1:0);
        else if(x<-4||y<-4)pocket=(y>H/4?2:bottom?4:0)+(right?1:0);
        if(pocket>=0){
            b.close(p,POT);b.out=true;b.vx=b.vy=0;
            if(b.id==p.cue)p.scratch=pocket;
            else {
                if(p.pocket<0){p.pocket=pocket;p.ball=b.id;}
                p.pocketByBall[b.id]=pocket+1;p.pots++;
            }
            return;
        }
        if(x<R){
            double dy=y-max(31,min(H/2-43,y));
            double d=sqrt(x*x+dy*dy);
            if(d<R && d>0)bank(b,sx*x/d,sy*dy/d,R-d,p);
        }
        if(y<R){
            double dx=min(0,x-41);
            double d=sqrt(y*y+dx*dx);
            if(d<R && d>0)bank(b,sx*dx/d,sy*y/d,R-d,p);
        }
    }
    public static Result solve(Vision.Read r,int power){return solve(r,power,null);}
    static Result solve(Vision.Read r,int power,Calibration profile){
        return solveRun(r,RUN[max(0,min(2,power))],profile,false);
    }
    static Result solveRun(Vision.Read r,double run,Calibration profile,boolean automatic){
        if(!r.aim||r.balls.size()>18||r.cue<0||r.ghost==null||!Double.isFinite(run)||run<=0)return null;
        Result p=trace(r,run,0,profile,automatic);
        if(p==null)return null;
        p.uncertain=p.kick||p.contacts>1||p.banks>0||p.cut||r.quality<.68;
        if(p.pocket>=0)p.agreement=1;
        int[] votes=p.pocket<0&&!p.shortfall?new int[6*r.balls.size()]:null;
        int scans=votes==null?4:8;
        for(int k=0;k<scans;k++){
            double angle=(k<2?-.009:.009)*(r.target>=0?1:.48);
            if(k>=4)angle=(k%2==0?-1:1)*(k<6?.0045:.014)*(r.target>=0?1:.48);
            Result q=trace(r,run*(k>=4?1:k%2==0?.85:1.15),angle,profile,automatic);
            if(q==null)continue;
            if(votes!=null&&q.pocket>=0){
                int key=q.ball*6+q.pocket;
                if(++votes[key]>p.support){p.support=votes[key];p.candidate=q.pocket;p.candidateBall=q.ball;}
            }
            if(q.scratch>=0)p.possibleScratch=true;
            if(q.pocket>=0&&(p.pocket<0||q.pocket==p.pocket&&q.ball==p.ball))p.agreement++;
        }
        // Check the unadjusted line too. A per-device correction should not erase a viable route.
        if(automatic&&votes!=null&&profile!=null&&profile.revision>0){
            Result base=trace(r,run,0,null,true);
            if(base!=null&&base.pocket>=0){
                int key=base.ball*6+base.pocket;
                if(++votes[key]>p.support){p.support=votes[key];p.candidate=base.pocket;p.candidateBall=base.ball;}
            }
        }
        if(p.support<2){p.candidate=-1;p.candidateBall=-1;}
        if(p.possibleScratch)p.uncertain=true;
        return p;
    }
    private static void correct(Ball b,Result p,int type,double sign,Calibration profile){
        p.direction[type]=sign;
        double turn=profile==null||sign==0?0:profile.radians(type)*sign;
        p.rotation[type]=turn;p.heading[type]=atan2(b.vy,b.vx)+turn;
        if(turn==0)return;
        double u=b.vx,v=b.vy;
        b.vx=u*cos(turn)-v*sin(turn);b.vy=u*sin(turn)+v*cos(turn);
    }
    static Result trace(Vision.Read r,double run,double delta){return trace(r,run,delta,null);}
    static Result trace(Vision.Read r,double run,double delta,Calibration profile){
        return trace(r,run,delta,profile,false);
    }
    static Result trace(Vision.Read r,double run,double delta,Calibration profile,boolean automatic){
        Result p=new Result();p.automatic=automatic;p.profile=profile;p.cue=r.cue;p.gx=r.ghost.x;p.gy=r.ghost.y;
        int n=r.balls.size();Ball[] a=new Ball[n];
        for(int i=0;i<n;i++)a[i]=new Ball(i,r.balls.get(i));
        Ball c=a[r.cue];Vision.Dot g=r.ghost;
        double len=hypot(g.x-c.x,g.y-c.y);
        double angle=r.angle+(r.target<0?delta:0),speed=automatic?max(0,1-len/run):sqrt(max(0,1-len/run));
        if(len>=run-(automatic?3:0)){
            double dist=max(0,run-(automatic?3:0));p.shortfall=true;
            c.x+=dist*cos(angle);c.y+=dist*sin(angle);c.close(p,END);return p;
        }
        c.x=g.x;c.y=g.y;c.vx=cos(angle)*speed;c.vy=sin(angle)*speed;
        if(r.target>=0){
            double u=cos(r.normal+delta),v=sin(r.normal+delta);
            if(!impact(c,a[r.target],u,v,p))return null;
            double cut=sin(angle-r.normal-delta);
            double sign=abs(cut)<.055?0:signum(cut);
            correct(a[r.target],p,Calibration.OBJECT,sign,profile);
            correct(c,p,Calibration.CUE,abs(cut)<.16||abs(cut)>.98?0:sign,profile);
        }else{
            double dx=min(g.x,W-g.x),dy=min(g.y,H-g.y);
            if(min(dx,dy)>R+4)return null; // No confirmed first contact.
            boolean straight=true;
            if(dx<dy && dy>=41&&dy<=H/2-43){
                bank(c,c.x<W/2?1:-1,0,automatic?0:R-dx,p);
            }else if(dy<=dx&&dx>=41){
                bank(c,0,c.y<H/2?1:-1,automatic?0:R-dy,p);
            }else{
                straight=false;c.close(p,END);
                edge(c,p);
            }
            if(straight&&p.kick){
                double normal=dx<dy?(c.x<W/2?0:PI):(c.y<H/2?PI/2:-PI/2);
                double offset=sin(atan2(c.vy,c.vx)-normal);
                correct(c,p,Calibration.RAIL,abs(offset)<.06||abs(offset)>.985?0:signum(offset),profile);
            }
        }
        // Every centre travels <=1.15 reference pixels per integration step.
        double drag=.5/run,stop=automatic?3/run:.019;
        for(int step=0;step<4400;step++){
            double fastest=0;
            for(Ball b:a)fastest=max(fastest,b.speed());
            if(fastest<stop)break;
            if(p.contacts>=12||p.banks>=11||step==4399){p.cut=true;break;}
            double dt=1.15/fastest;
            for(Ball b:a){
                double s=b.speed();if(s==0)continue;
                // With geometric velocity decay, distance left is proportional to speed.
                double h=min(dt,s/drag),t=automatic?dt:h*(1-.5*h*drag/s);
                b.x+=t*b.vx;b.y+=t*b.vy;
                double k=automatic?max(0,1-dt/run):(s-dt*drag)/s;
                if(s*k<stop)k=0;
                b.vx*=k;b.vy*=k;
                if(b.x<R||b.x>W-R||b.y<R||b.y>H-R)edge(b,p);
            }
            for(int i=0;i<n;i++){
                Ball b=a[i];if(b.out)continue;
                for(int j=i+1;j<n;j++){
                    Ball d=a[j];if(d.out)continue;
                    if(b.vx==0&&b.vy==0&&d.vx==0&&d.vy==0)continue;
                    double x=d.x-b.x,y=d.y-b.y,l=x*x+y*y;
                    if(l>=D*D||l<.001)continue;
                    // Estimate the normal at first contact instead of at the end
                    // of a discrete step. This matters on thin second and third cuts.
                    double vx=b.vx-d.vx,vy=b.vy-d.vy,rr=vx*vx+vy*vy,h=x*vx+y*vy;
                    if(automatic&&rr>1e-9&&h>0){
                        double back=(D*D-l)/(sqrt(h*h+rr*(D*D-l))+h);
                        if(back<=dt*1.03){
                            b.x-=back*b.vx;b.y-=back*b.vy;d.x-=back*d.vx;d.y-=back*d.vy;
                            x=d.x-b.x;y=d.y-b.y;l=x*x+y*y;
                            impact(b,d,x/D,y/D,p);
                            b.x+=back*b.vx;b.y+=back*b.vy;d.x+=back*d.vx;d.y+=back*d.vy;
                            continue;
                        }
                    }
                    l=sqrt(l);x/=l;y/=l;
                    if(impact(b,d,x,y,p)){
                        double corr=(D-l+.001)/2;
                        b.x-=corr*x;b.y-=corr*y;d.x+=corr*x;d.y+=corr*y;
                    }
                }
            }
        }
        for(Ball b:a)if(!b.out)b.close(p,END);
        return p;
    }
}
