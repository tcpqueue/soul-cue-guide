package local.cue;

import java.util.*;
import static java.lang.Math.*;

/** Synthetic centroids generated independently of the corrected prediction. */
public final class CoachChecks {
    static int count;
    static void ok(boolean b,String detail){
        if(!b)throw new AssertionError(detail);count++;
    }
    static Vision.Read frame(){
        Vision.Read r=new Vision.Read();r.table=new Vision.Table(158,365,1,1);return r;
    }
    static Vision.Dot ball(double x,double y,boolean white){
        Vision.Dot d=new Vision.Dot(x,y);d.score=140;d.white=white?1:.11;
        d.group=white?Teams.NONE:Teams.SOLID;d.chroma=white?0:.9;d.hue=1;d.brightness=200;return d;
    }
    static Vision.Read aim(int side,boolean rail){
        Vision.Read r=frame();r.aim=true;r.quality=.97;r.cue=0;
        r.angle=rail?PI-side*PI/6:side*PI/6;
        r.ghost=new Vision.Dot(rail?Physics.R:160-Physics.D,300);
        r.balls.add(ball(r.ghost.x-96*cos(r.angle),300-96*sin(r.angle),true));
        if(!rail){r.target=1;r.balls.add(ball(160,300,false));}
        return r;
    }
    static Vision.Read rolling(int side,boolean rail,int index,double error,int glitch){
        Vision.Read r=frame();double t=15*min(index,9);
        if(rail){
            double angle=side*(PI/6+toRadians(error));
            r.balls.add(ball(Physics.R+t*cos(angle),300+t*sin(angle),true));
        }else{
            double angle=side*toRadians(error);
            Vision.Dot target=ball(160+t*cos(angle),300+t*sin(angle),false);
            if(glitch==1)target.hue+=PI;
            if(glitch==2)r.balls.add(ball(target.x+47,target.y+2,false));
            r.balls.add(target);
            // Cue tangent intentionally short, so the subject is the only accepted flight.
            r.balls.add(ball(160-Physics.D,300+side*(8+min(index,7)*4),true));
        }
        return r;
    }
    static class Run {
        Calibration c;Scene scene;Coach coach;long now=1000;
        Run(){this(new Calibration());}
        Run(Calibration p){c=p;scene=new Scene(c);coach=new Coach(c);}
        boolean feed(Vision.Read r,int dt){
            now+=dt;Physics.Result p=scene.update(r,1);
            return coach.accept(r,scene.board(),p,now);
        }
        void ready(int sign,boolean rail){
            for(int i=0;i<3;i++)feed(aim(sign,rail),95);
            if(!coach.watching())throw new AssertionError("failed to arm");
        }
        void fire(int sign,boolean rail,double angle,int glitch){
            ready(sign,rail);
            int ended=0;
            for(int i=1;i<=24;i++)if(feed(rolling(sign,rail,i,angle,glitch),40))ended++;
            if(ended!=1)throw new AssertionError("shot closed "+ended+" times");
        }
    }
    static Calibration.Reading point(int kind,double error,double used){
        return new Calibration.Reading(kind,error,used,5,140);
    }
    static void sample(Calibration c,int type,double deg){
        c.finish(Collections.singletonList(point(type,deg,c.curves[type].bias)),"skipped");
    }
    static double angle(Physics.Result p,int id){
        for(Physics.Segment s:p.lines)if(s.depth==1&&s.id==id)return atan2(s.ey-s.y,s.ex-s.x);
        throw new AssertionError("Missing first segment");
    }
    public static void main(String[] args){
        Run r=new Run();r.ready(1,false);
        for(int i=0;i<10;i++){
            Vision.Read lost=aim(1,false);lost.ghost=null;lost.aim=false;r.feed(lost,70);
        }
        ok(!r.coach.watching()&&r.c.shots==0,"stationary aim loss");
        r.ready(1,false);
        for(int i=0;i<12;i++){
            Vision.Read masked=frame();masked.balls.add(ball(300,520,false));
            r.feed(masked,70);
        }
        ok(r.c.shots==0&&!r.coach.moving(),"mere disappearance never counts as launch");
        r.ready(1,false);r.feed(rolling(1,false,1,1,0),40);r.feed(aim(1,false),40);
        ok(r.c.shots==0,"one-frame transient");
        r.ready(1,false);
        for(int i=1;i<=6;i++)r.feed(rolling(1,false,i,1,0),40);
        ok(r.coach.moving(),"launch");
        ok(r.feed(rolling(1,false,7,1,0),401)&&r.c.kept==0&&r.c.recent.contains("中断"),"gap rejects even a long flight");
        r.fire(1,false,1,1);ok(r.c.kept==0,"wrong colour");
        r.fire(1,false,1,2);ok(r.c.kept==0,"ambiguous identity");
        r.fire(-1,false,6,0);ok(r.c.kept==0,"angle outlier");
        r=new Run();
        for(int i=0;i<3;i++)r.fire(i%2==0?1:-1,false,1,0);
        ok(r.c.kept==3&&r.c.updates==0,"no early changes");
        r.fire(-1,false,1,0);
        ok(r.c.updates==1&&abs(r.c.curves[0].bias-.08)<.001,"mirroring and step limit");
        for(int i=0;i<6;i++)r.fire(i%2==0?1:-1,false,1,0);
        Calibration.Reading last=r.coach.last.get(0);
        ok(r.c.shots==10&&r.c.measured==10&&r.c.kept==10,"no double-count");
        ok(abs(last.raw-1)<.001&&abs(last.applied-.32)<.001,"feedback is removed from the residual");
        ok(r.c.totalError<r.c.unadjusted&&abs(last.raw-last.applied)<.69,"future shot error reduced");
        System.out.printf(Locale.ROOT,"Synthetic target offset +1.00 deg, corrected error on shot 10 = %.2f deg%n",abs(last.raw-last.applied));
        ok(r.c.adjusted==6&&r.c.adjustedError<r.c.adjustedBase,"compare only later predictions after learning");
        String encoded=r.c.encode();
        Calibration restored=Calibration.decode(encoded);
        ok(restored.encode().equals(encoded)&&restored.detail().equals(r.c.detail()),"restore after restart");
        ok(Calibration.decode("?!").shots==0&&Calibration.decode(encoded.substring(0,25)).shots==0,"damaged state");
        ok(Calibration.decode("").curves[0].bias==0,"reset");
        r=new Run(restored);r.fire(1,false,-1,0);r.fire(-1,false,-1,0);
        ok(r.c.curves[0].bias>0,"two poor shots do not reset");
        r.fire(1,false,-1,0);
        ok(r.c.curves[0].bias==0&&r.c.curves[0].used==0,"rollback and clear stale window");
        r=new Run(Calibration.decode(r.c.encode()));r.fire(1,false,-1,0);
        ok(r.c.curves[0].bias==0&&r.c.kept==14,"rollback persists");
        for(int i=0;i<10;i++)r.fire(i%2==0?1:-1,true,-1,0);
        ok(r.c.curves[2].seen==10&&abs(r.c.curves[2].bias+.15)<.001,"first bank learns symmetrically");
        Calibration c=new Calibration();Vision.Read a=aim(1,false);
        Scene scene=new Scene(c);Physics.Result base=scene.update(a,1);
        for(int i=0;i<40;i++)sample(c,1,6);
        Physics.Result tuned=scene.update(a,1);
        ok(tuned!=base&&scene.update(a,1)==tuned,"scene refresh after revision");
        ok(abs(toDegrees(angle(tuned,0)-angle(base,0))-1.40)<.01,"cue rotation and clamp");
        ok(abs(angle(tuned,1)-angle(base,1))<1e-8,"independent target angle");
        ok(abs(angle(new Scene().update(a,1),0)-angle(base,0))<1e-8,"disabled mode uses defaults");
        ok(c.curves[1].used==15&&Calibration.decode(c.encode()).curves[1].seen==40,"sliding window");
        c=new Calibration();
        for(int i=0;i<25;i++)sample(c,0,i%2==0?1:-1);
        ok(c.updates==0,"no correction for conflicting data");
        c.finish(Arrays.asList(point(0,Double.NaN,0),point(1,9,0),point(2,1,33)),"bad");
        ok(c.measured==25&&c.shots==26,"invalid samples skipped");
        c.finish(Arrays.asList(point(1,1,0),point(1,1,0)),"duplicate");
        ok(c.curves[1].seen==1,"at most one sample per role per shot");
        r=new Run();
        for(int shot=0;shot<9;shot++){
            int sign=shot%2==0?-1:1;r.ready(sign,false);
            double theta=sign*(atan2(.5,.012*cos(PI/6))+toRadians(1.5));
            for(int i=1;i<=24;i++){
                double t=15*min(i,9);
                Vision.Read f=frame();
                f.balls.add(ball(160-Physics.D+t*cos(theta),300+t*sin(theta),true));
                f.balls.add(ball(160+t,300,false));
                r.feed(f,40);
            }
        }
        ok(r.c.kept==9&&r.c.measured==18,"independent paired object and cue trajectories");
        ok(abs(r.c.curves[1].bias-1.23)<.001&&r.c.curves[0].bias==0,"mirrored cue separation converges independently");
        r.ready(-1,false);
        for(int i=1;i<=6;i++)r.feed(rolling(-1,false,i,0,0),40);
        ok(r.feed(aim(1,false),500)&&r.c.kept==9&&r.c.shots==10,"next aim after missing frames");
        Run stopped=new Run();stopped.ready(1,true);
        stopped.feed(rolling(1,true,1,1,0),40);stopped.feed(rolling(1,true,2,1,0),40);
        ok(!stopped.feed(new Vision.Read(),40)&&stopped.feed(new Vision.Read(),40)
            &&stopped.c.kept==0&&stopped.c.shots==1,"lost table does not update");
        System.out.println("CoachChecks passed: "+count);
    }
}
