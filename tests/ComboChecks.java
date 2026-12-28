package local.cue;

import java.util.*;
import static java.lang.Math.*;

public class ComboChecks {
    static int count;
    static void ok(boolean b,String why){if(!b)throw new AssertionError(why);count++;}
    static Vision.Dot ball(double x,double y,int group){
        Vision.Dot b=new Vision.Dot(x,y);
        b.group=group;b.score=155;b.brightness=175;
        if(group==0)b.white=.95;
        else {b.chroma=.8;b.hue=group;}
        return b;
    }
    static Vision.Read frame(double cue,double first,double second,double y){
        Vision.Read r=new Vision.Read();r.table=new Vision.Table(0,0,1,1);
        r.balls.add(ball(cue,406,0));
        r.balls.add(ball(first,406,Teams.SOLID));
        r.balls.add(ball(second,y,Teams.STRIPE));return r;
    }
    static Vision.Read board(){
        Vision.Read r=frame(65,185,260,415);
        r.quality=1;r.aim=true;r.cue=0;r.target=1;r.ghost=new Vision.Dot(185-Physics.D,406);return r;
    }
    static Physics.Segment relay(Physics.Result p){
        for(Physics.Segment s:p.lines)if(s.kind==Calibration.RELAY&&s.id==2)return s;
        throw new AssertionError("no relay");
    }
    static void follow(boolean ambiguous){
        Vision.Read r=board();Calibration cv=new Calibration();Coach c=new Coach(cv);
        Physics.Result p=Physics.solveRun(r,880,cv,true);Physics.Segment s=relay(p);
        ok(s.incoming!=null&&s.incoming.id==1&&s.depth==2&&s.sign!=0,"secondary contact");
        ok(abs(hypot(s.incoming.ex-s.x,s.incoming.ey-s.y)-Physics.D)<.001,"exact contact");
        p.cut=true;
        for(int i=1;i<=3;i++)c.accept(r,r,p,i*100);
        long ms=300;
        for(int x:new int[]{90,120,148})c.accept(frame(x,185,260,415),null,null,ms+=40);
        for(int x:new int[]{199,214,224})c.accept(frame(149,x,260,415),null,null,ms+=40);
        for(int d=15;d<=120;d+=15){
            double a=s.heading+toRadians(.6)*s.sign;
            Vision.Read f=frame(149,224,s.x+d*cos(a),s.y+d*sin(a));
            if(ambiguous)f.balls.add(ball(s.x+(d+38)*cos(a),s.y+(d+38)*sin(a),Teams.STRIPE));
            c.accept(f,null,null,ms+=40);
        }
        ok(c.moving()&&c.finish(null),"confirmed stroke");
        ok(cv.chainShots==1&&cv.chainSegments==(ambiguous?0:1),"track independently even on truncated trace");
        if(!ambiguous){
            ok(cv.curves[3].seen==1&&abs(cv.curves[3].ring[0]-.6)<.001,"signed relay residual");
            ok(cv.curves[0].seen==0,"separate initial and later impact");
        }
    }
    static void learn(){
        Calibration c=new Calibration();
        List<Calibration.Reading> d=new ArrayList<>();
        for(double v:new double[]{-3,.8,.9})d.add(new Calibration.Reading(3,v,0,5,80));
        d.add(new Calibration.Reading(4,2,0,4,31));
        d.add(new Calibration.Reading(5,1,0,4,70,false));
        for(int i=0;i<5;i++)c.finish(d,"");
        ok(c.curves[3].seen==5&&c.curves[3].bias==0&&abs(c.curves[3].ring[0]-.8)<1e-6,"one robust observation per stroke");
        c.finish(d,"");c=Calibration.decode(c.encode());
        ok(c.curves[3].seen==6&&c.curves[3].bias>0&&c.curves[3].bias<=.08,"six strokes before adjustment");
        ok(c.curves[4].seen==0&&c.curves[5].seen==0&&c.chainSegments==24,"ambiguous sign measured only");
        Physics.Segment base=relay(Physics.solveRun(board(),880,null,true));
        Physics.Segment tuned=relay(Physics.solveRun(board(),880,c,true));
        ok(abs(toDegrees(tuned.heading-base.heading)-base.sign*c.curves[3].bias)<.00001,"apply stored correction");
        ok(Calibration.decode("").curves[3].seen==0&&!ViewMode.WATCH_KEY.equals(Calibration.KEY),"separate profiles");
    }
    static void modes(){
        ViewMode m=new ViewMode();Vision.Read r=board();
        ok(m.update(r,2000)==ViewMode.UNKNOWN,"missing controls are inconclusive");
        r.view=ViewMode.PLAYER;ok(m.update(r,2100)==ViewMode.PLAYER,"player controls");
        r.view=0;ok(m.update(r,2400)==ViewMode.PLAYER,"opponent turn");
        r.view=ViewMode.SPECTATOR;r.left=Teams.SOLID;r.right=Teams.STRIPE;
        ok(m.update(r,2600)==ViewMode.SPECTATOR,"watch badge wins");
        ok(ViewMode.side(m.state,r,Teams.RIGHT).contains("左全 · 右花"),"both sides, no personal seat");
        ok(m.update(new Vision.Read(),3600)==ViewMode.UNKNOWN,"clear old table");
        ok(Vision.inPocket(8,3)&&Vision.inPocket(400,406)&&!Vision.inPocket(23,23),"false black at mouth");
        Physics.Result p=new Physics.Result();p.first=1;p.candidate=1;p.candidateBall=2;
        Teams t=new Teams(r,Teams.FIX_SOLID,p);
        ok(t.alert&&t.message.contains("对方球")&&t.message.contains("右上袋临界"),"opponent late pot");
        t=new Teams(r,Teams.UNSET,p);
        ok(!t.alert&&!t.message.contains("对方")&&!t.message.contains("我方"),"neutral spectator");
        p.scratch=5;
        ok(new Teams(r,Teams.UNSET,p).message.contains("右上袋临界")&&new Teams(r,Teams.UNSET,p).message.contains("防白球"),"keep pocket with scratch warning");
    }
    public static void main(String[] args){
        modes();learn();follow(false);follow(true);
        System.out.println("ComboChecks passed: "+count);
    }
}
